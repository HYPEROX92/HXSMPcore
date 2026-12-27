package me.smp.core;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.inventory.ItemStack;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

final class Teleports implements Listener {
    private static final Set<Material> UNSAFE = Set.of(Material.LAVA, Material.WATER, Material.MAGMA_BLOCK,
            Material.CACTUS, Material.FIRE, Material.SOUL_FIRE, Material.CAMPFIRE, Material.SOUL_CAMPFIRE,
            Material.POWDER_SNOW, Material.BEDROCK);

    private final Main plugin;
    private final Map<String, Integer> tickets = new HashMap<>();
    private final Map<World, Deque<Location>> pools = new HashMap<>();
    private final Set<World> filling = new HashSet<>();
    private final Set<UUID> busy = new HashSet<>();
    private final Set<UUID> queue = new LinkedHashSet<>();

    Teleports(Main plugin) {
        this.plugin = plugin;
    }

    // ---------- chunk preloading ----------

    /** Generates and holds the chunks around a location. Call release() afterwards. */
    CompletableFuture<Void> hold(Location loc) {
        World w = loc.getWorld();
        int r = plugin.getConfig().getInt("preload-radius", 3);
        int cx = loc.getBlockX() >> 4, cz = loc.getBlockZ() >> 4;
        List<CompletableFuture<?>> jobs = new ArrayList<>();
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
                final int fx = x, fz = z;
                if (tickets.merge(w.getName() + ":" + x + ":" + z, 1, Integer::sum) == 1) w.addPluginChunkTicket(x, z, plugin);
                jobs.add(w.getChunkAtAsync(fx, fz, true));
            }
        }
        return CompletableFuture.allOf(jobs.toArray(CompletableFuture[]::new));
    }

    void release(Location loc) {
        World w = loc.getWorld();
        int r = plugin.getConfig().getInt("preload-radius", 3);
        int cx = loc.getBlockX() >> 4, cz = loc.getBlockZ() >> 4;
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
                final int fx = x, fz = z;
                tickets.computeIfPresent(w.getName() + ":" + x + ":" + z, (k, n) -> {
                    if (n > 1) return n - 1;
                    w.removePluginChunkTicket(fx, fz, plugin);
                    return null;
                });
            }
        }
    }

    private void sync(Runnable run) {
        if (Bukkit.isPrimaryThread()) run.run();
        else Bukkit.getScheduler().runTask(plugin, run);
    }

    /** Teleport with ender pearl sounds. The destination must already be held. */
    private void arrive(Player p, Location to) {
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ENDER_PEARL_THROW, 1f, 0.6f);
        p.leaveVehicle();
        p.teleportAsync(to, TeleportCause.PLUGIN).thenAccept(done -> sync(() -> {
            if (done) p.getWorld().playSound(to, Sound.ENTITY_PLAYER_TELEPORT, 1f, 1f);
            else Main.fail(p, "Teleport was blocked.");
        }));
    }

    /** Preload, then teleport. Used by homes and TPA. */
    void teleport(Player p, Location to) {
        if (plugin.combat.tagged(p)) {
            Main.fail(p, "You cannot teleport in combat.");
            return;
        }
        if (!busy.add(p.getUniqueId())) return;
        hold(to).whenComplete((v, error) -> sync(() -> {
            busy.remove(p.getUniqueId());
            if (error == null && p.isOnline() && !p.isDead() && !plugin.combat.tagged(p)) arrive(p, to);
            Bukkit.getScheduler().runTaskLater(plugin, () -> release(to), 100L);
        }));
    }

    // ---------- random locations ----------

    private static World world(World.Environment env) {
        return Bukkit.getWorlds().stream().filter(w -> w.getEnvironment() == env).findFirst().orElse(null);
    }

    private boolean safe(Location l) {
        Block feet = l.getBlock();
        Block ground = feet.getRelative(0, -1, 0);
        Block head = feet.getRelative(0, 1, 0);
        return l.getWorld().getWorldBorder().isInside(l)
                && ground.getType().isSolid() && !UNSAFE.contains(ground.getType())
                && feet.isPassable() && head.isPassable() && !feet.isLiquid() && !head.isLiquid()
                && !UNSAFE.contains(feet.getType());
    }

    /** The chunk must be loaded. */
    private Location surface(World w, int x, int z) {
        if (w.getEnvironment() == World.Environment.NETHER) {
            for (int y = 110; y > 32; y--) {
                Location l = new Location(w, x + 0.5, y, z + 0.5);
                if (safe(l)) return l;
            }
            return null;
        }
        Block top = w.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        Location l = new Location(w, x + 0.5, top.getY() + 1, z + 0.5);
        return top.getY() > w.getMinHeight() && safe(l) ? l : null;
    }

    /** Finds a safe spot inside the world border and returns it with its chunks held. */
    private void search(World w, int attempts, Consumer<Location> done) {
        if (attempts <= 0 || !plugin.isEnabled()) {
            done.accept(null);
            return;
        }
        WorldBorder b = w.getWorldBorder();
        double radius = Math.max(1, Math.min(b.getSize() / 2 - 16, 29_999_900));
        var rnd = ThreadLocalRandom.current();
        int x = (int) Math.floor(b.getCenter().getX() + rnd.nextDouble(-radius, radius));
        int z = (int) Math.floor(b.getCenter().getZ() + rnd.nextDouble(-radius, radius));
        // keep the point away from chunk edges so the queue partner has room
        x = (x & ~15) + Math.clamp(x & 15, 3, 10);
        final int fx = x, fz = z;
        w.getChunkAtAsync(fx >> 4, fz >> 4, true).whenComplete((chunk, error) -> sync(() -> {
            Location l = error == null ? surface(w, fx, fz) : null;
            if (l == null) {
                Bukkit.getScheduler().runTaskLater(plugin, () -> search(w, attempts - 1, done), 1L);
                return;
            }
            hold(l).whenComplete((v, e) -> sync(() -> done.accept(l)));
        }));
    }

    void fillPools() {
        for (World w : Bukkit.getWorlds()) {
            Deque<Location> pool = pools.computeIfAbsent(w, k -> new ArrayDeque<>());
            if (pool.size() >= plugin.getConfig().getInt("rtp-pool-size", 2) || !filling.add(w)) continue;
            search(w, 100, l -> {
                filling.remove(w);
                if (l != null) pool.add(l);
            });
        }
    }

    /** Instant if a spot is ready, otherwise searches for one. */
    private void take(World w, Consumer<Location> use) {
        Deque<Location> pool = pools.computeIfAbsent(w, k -> new ArrayDeque<>());
        Location l;
        while ((l = pool.poll()) != null) {
            if (safe(l)) {
                use.accept(l);
                return;
            }
            release(l);
        }
        search(w, 100, use);
    }

    // ---------- /rtp ----------

    void rtpCommand(Player p, String[] args) {
        if (args.length == 0) {
            openRtp(p);
            return;
        }
        switch (args[0].toLowerCase()) {
            case "overworld" -> rtp(p, World.Environment.NORMAL);
            case "nether" -> rtp(p, World.Environment.NETHER);
            case "end" -> rtp(p, World.Environment.THE_END);
            default -> Main.fail(p, "Use /rtp [overworld|nether|end]");
        }
    }

    private void openRtp(Player p) {
        Ui.menu(p, "RANDOM TELEPORT",
                List.of(Ui.item(ItemStack.of(Material.GRASS_BLOCK), Main.text("Overworld", NamedTextColor.GREEN)),
                        Ui.item(ItemStack.of(Material.NETHERRACK), Main.text("Nether", NamedTextColor.RED)),
                        Ui.item(ItemStack.of(Material.END_STONE), Main.text("The End", NamedTextColor.LIGHT_PURPLE))),
                List.of(worldButton("grass_block_side", " Overworld", World.Environment.NORMAL),
                        worldButton("netherrack", " Nether", World.Environment.NETHER),
                        worldButton("end_stone", " End", World.Environment.THE_END)), 3);
    }

    private io.papermc.paper.registry.data.dialog.ActionButton worldButton(String icon, String name, World.Environment env) {
        return Ui.button(plugin, Ui.sprite(icon).append(Main.text(name)), 100, p -> rtp(p, env));
    }

    private void rtp(Player p, World.Environment env) {
        World w = world(env);
        if (w == null) {
            Main.fail(p, "That dimension is disabled.");
            return;
        }
        if (plugin.combat.tagged(p)) {
            Main.fail(p, "You cannot teleport in combat.");
            return;
        }
        if (!busy.add(p.getUniqueId())) return;
        p.sendActionBar(Main.text("Teleporting...", Ui.ACCENT));
        take(w, l -> {
            busy.remove(p.getUniqueId());
            if (l == null) {
                Main.fail(p, "No safe spot found, try again.");
                return;
            }
            if (p.isOnline() && !p.isDead() && !plugin.combat.tagged(p)) arrive(p, l);
            Bukkit.getScheduler().runTaskLater(plugin, () -> release(l), 100L);
        });
    }

    // ---------- /rtpq ----------

    void queueCommand(Player p) {
        if (queue.contains(p.getUniqueId())) {
            leaveQueue(p);
            Main.ok(p, "You left the queue.");
            return;
        }
        Ui.confirm(p, "RTP QUEUE",
                List.of(Ui.line(Main.text("Are you sure you want to randomly teleport with another player?"))),
                Ui.button(plugin, Main.text("✔ Yes", NamedTextColor.GREEN), 120, this::join),
                Ui.button(plugin, Main.text("✖ No", NamedTextColor.RED), 120, x -> {}));
    }

    private void join(Player p) {
        if (plugin.combat.tagged(p) || !queue.add(p.getUniqueId())) return;
        p.sendMessage(Main.text("ʏᴏᴜ ᴀʀᴇ ᴀᴅᴅᴇᴅ ᴛᴏ ᴛʜᴇ ǫᴜᴇᴜᴇ", Ui.ACCENT));
        p.playSound(p, Sound.MUSIC_DISC_OTHERSIDE, SoundCategory.RECORDS, 1f, 1f);
        match(p);
    }

    private void match(Player p) {
        for (UUID id : queue) {
            Player other = Bukkit.getPlayer(id);
            if (other == null || other.equals(p) || plugin.social.blockedEither(p, other)) continue;
            World w = world(World.Environment.NORMAL);
            if (w == null) return;
            leaveQueue(p);
            leaveQueue(other);
            busy.add(p.getUniqueId());
            busy.add(other.getUniqueId());
            take(w, l -> {
                busy.remove(p.getUniqueId());
                busy.remove(other.getUniqueId());
                if (l == null) {
                    Main.fail(p, "No safe spot found, run /rtpq again.");
                    Main.fail(other, "No safe spot found, run /rtpq again.");
                    return;
                }
                if (p.isOnline() && other.isOnline() && !p.isDead() && !other.isDead()
                        && !plugin.combat.tagged(p) && !plugin.combat.tagged(other)) {
                    Location second = surface(w, l.getBlockX() + 4, l.getBlockZ());
                    if (second == null) second = l.clone();
                    Location first = l.clone();
                    first.setYaw(-90);
                    second.setYaw(90);
                    arrive(p, first);
                    arrive(other, second);
                } else {
                    Main.fail(p, "Match cancelled, run /rtpq again.");
                    Main.fail(other, "Match cancelled, run /rtpq again.");
                }
                Bukkit.getScheduler().runTaskLater(plugin, () -> release(l), 100L);
            });
            return;
        }
    }

    void leaveQueue(Player p) {
        if (queue.remove(p.getUniqueId())) p.stopSound(Sound.MUSIC_DISC_OTHERSIDE, SoundCategory.RECORDS);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        leaveQueue(e.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        leaveQueue(e.getPlayer());
    }
}
