package me.smp.core;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.*;

/** Combat tag, combat logging and the respawn kit. */
final class Combat implements Listener {
    private static final Set<String> ALLOWED = Set.of("msg", "tell", "w", "r", "reply");
    private static final long DAY = 86_400_000L;

    private final Main plugin;
    private final Map<UUID, Long> until = new HashMap<>();
    private final Map<UUID, UUID> opponent = new HashMap<>();
    private final Map<UUID, UUID> loggedTo = new HashMap<>();

    UUID logKiller(Player p) {
        return loggedTo.remove(p.getUniqueId());
    }

    Combat(Main plugin) {
        this.plugin = plugin;
    }

    boolean tagged(Player p) {
        return until.getOrDefault(p.getUniqueId(), 0L) > System.currentTimeMillis();
    }

    private void tag(Player p) {
        until.put(p.getUniqueId(), System.currentTimeMillis() + plugin.getConfig().getInt("combat-seconds", 20) * 1000L);
        plugin.tp.leaveQueue(p);
        show(p);
    }

    private void show(Player p) {
        long left = (until.get(p.getUniqueId()) - System.currentTimeMillis() + 999) / 1000;
        p.sendActionBar(Main.text("COMBAT:" + left, NamedTextColor.BLUE).decorate(TextDecoration.BOLD));
    }

    void tick() {
        for (UUID id : new ArrayList<>(until.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && tagged(p)) {
                show(p);
            } else {
                until.remove(id);
                if (p != null) p.sendActionBar(Main.text("You are out of combat.", NamedTextColor.GREEN));
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        if (!(e.getDamageSource().getCausingEntity() instanceof Player attacker) || attacker.equals(victim)) return;
        opponent.put(victim.getUniqueId(), attacker.getUniqueId());
        opponent.put(attacker.getUniqueId(), victim.getUniqueId());
        tag(victim);
        tag(attacker);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        String label = e.getMessage().substring(1).split(" ")[0].toLowerCase(Locale.ROOT);
        String base = label.substring(label.indexOf(':') + 1);
        // vanilla chat commands would bypass block and message settings
        boolean bypass = base.equals("me") || base.equals("teammsg") || base.equals("tm")
                || (label.startsWith("minecraft:") && ALLOWED.contains(base));
        if (bypass && !e.getPlayer().isOp()) {
            e.setCancelled(true);
            Main.fail(e.getPlayer(), "That command is disabled. Use /msg.");
        } else if (tagged(e.getPlayer()) && !ALLOWED.contains(label)) {
            e.setCancelled(true);
            Main.fail(e.getPlayer(), "You can only use /msg and /r in combat.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (!tagged(e.getPlayer())) return;
        TeleportCause c = e.getCause();
        if (c == TeleportCause.ENDER_PEARL) tag(e.getPlayer());
        else if (c != TeleportCause.DISMOUNT && c != TeleportCause.EXIT_BED && c != TeleportCause.UNKNOWN) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent e) {
        if (tagged(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        boolean punish = tagged(p) && !p.isDead() && !Bukkit.isStopping()
                && e.getReason() != PlayerQuitEvent.QuitReason.KICKED;
        until.remove(p.getUniqueId());
        if (!punish) return;
        plugin.data.get(p.getUniqueId()).combatLogged = true;
        UUID last = opponent.get(p.getUniqueId());
        if (last != null) loggedTo.put(p.getUniqueId(), last);
        p.setHealth(0);
        plugin.data.save();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Data.Profile data = plugin.data.get(p.getUniqueId());
        if (!data.combatLogged) return;
        data.combatLogged = false;
        plugin.data.changed();
        Bukkit.getScheduler().runTaskLater(plugin, () -> p.sendMessage(
                Main.text("YOU DIED BECAUSE OF LOGGING OUT IN COMBAT", NamedTextColor.RED).decorate(TextDecoration.BOLD)), 20L);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        until.remove(e.getPlayer().getUniqueId());
    }

    // ---------- kit ----------

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        if (e.getRespawnReason() != PlayerRespawnEvent.RespawnReason.DEATH) return;
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> giveKit(p));
    }

    private void giveKit(Player p) {
        Data.Profile d = plugin.data.get(p.getUniqueId());
        int limit = plugin.getConfig().getInt("kit-limit", 5);
        long now = System.currentTimeMillis();
        if (now - d.kitWindow >= DAY) d.kits = 0;
        if (d.kits >= limit) {
            long mins = (d.kitWindow + DAY - now) / 60_000;
            Main.fail(p, "Free kit limit reached. Back in " + mins / 60 + "h " + mins % 60 + "m.");
            return;
        }
        if (d.kits == 0) d.kitWindow = now;
        // the 24h lock starts when the last kit is used
        if (++d.kits == limit) d.kitWindow = now;
        plugin.data.changed();

        PlayerInventory inv = p.getInventory();
        if (inv.getHelmet() == null) inv.setHelmet(ItemStack.of(Material.CHAINMAIL_HELMET));
        else inv.addItem(ItemStack.of(Material.CHAINMAIL_HELMET));
        if (inv.getChestplate() == null) inv.setChestplate(ItemStack.of(Material.CHAINMAIL_CHESTPLATE));
        else inv.addItem(ItemStack.of(Material.CHAINMAIL_CHESTPLATE));
        if (inv.getLeggings() == null) inv.setLeggings(ItemStack.of(Material.CHAINMAIL_LEGGINGS));
        else inv.addItem(ItemStack.of(Material.CHAINMAIL_LEGGINGS));
        if (inv.getBoots() == null) inv.setBoots(ItemStack.of(Material.CHAINMAIL_BOOTS));
        else inv.addItem(ItemStack.of(Material.CHAINMAIL_BOOTS));
        inv.addItem(ItemStack.of(Material.STONE_SWORD), ItemStack.of(Material.STONE_PICKAXE),
                ItemStack.of(Material.COOKED_BEEF, 16));
        Main.ok(p, "Kit received (" + d.kits + "/" + limit + ").");
    }
}
