package me.smp.core;

import io.papermc.paper.event.player.AsyncChatEvent;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** TPA, blocking, private messages, public chat and settings. */
final class Social implements Listener {
    private record Request(UUID from, boolean here, long expires) {}

    private final Main plugin;
    /** target -> (sender -> request) */
    private final Map<UUID, Map<UUID, Request>> requests = new HashMap<>();
    private final Map<UUID, UUID> lastMsg = new HashMap<>();
    private final Map<UUID, String> regions = new ConcurrentHashMap<>();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    Social(Main plugin) {
        this.plugin = plugin;
        Bukkit.getOnlinePlayers().forEach(this::lookupRegion);
    }

    boolean blockedEither(Player a, Player b) {
        return plugin.data.get(a.getUniqueId()).blocked.contains(b.getUniqueId())
                || plugin.data.get(b.getUniqueId()).blocked.contains(a.getUniqueId());
    }

    private Player find(Player p, String[] args) {
        if (args.length == 0) {
            Main.fail(p, "Give a player name.");
            return null;
        }
        Player t = Bukkit.getPlayerExact(args[0]);
        if (t == null || !p.canSee(t)) Main.fail(p, "That player is not online.");
        else if (t.equals(p)) Main.fail(p, "You cannot target yourself.");
        else return t;
        return null;
    }

    // ---------- region ----------

    private void lookupRegion(Player p) {
        if (!plugin.getConfig().getBoolean("region-lookup", true) || p.getAddress() == null) return;
        var address = p.getAddress().getAddress();
        if (address.isLoopbackAddress() || address.isSiteLocalAddress()) return;
        UUID id = p.getUniqueId();
        var req = HttpRequest.newBuilder(URI.create("http://ip-api.com/json/" + address.getHostAddress()
                + "?fields=continent,country")).timeout(Duration.ofSeconds(5)).build();
        http.sendAsync(req, HttpResponse.BodyHandlers.ofString()).thenAccept(res -> {
            String continent = json(res.body(), "continent"), country = json(res.body(), "country");
            if (continent != null) regions.put(id, continent + " (" + country + ")");
        }).exceptionally(e -> null);
    }

    private static String json(String body, String key) {
        Matcher m = Pattern.compile("\"" + key + "\":\"([^\"]*)\"").matcher(body);
        return m.find() ? m.group(1) : null;
    }

    private List<DialogBody> card(Player t, String question) {
        ItemStack head = ItemStack.of(Material.PLAYER_HEAD);
        head.editMeta(SkullMeta.class, m -> m.setOwningPlayer(t));
        String dimension = switch (t.getWorld().getEnvironment()) {
            case NORMAL -> "Overworld";
            case NETHER -> "Nether";
            case THE_END -> "The End";
            default -> t.getWorld().getName();
        };
        return List.of(Ui.item(head, Main.text(t.getName(), NamedTextColor.YELLOW)),
                Ui.line(stat("Dimension", dimension)
                        .appendNewline().append(stat("Ping", t.getPing() + " ms"))
                        .appendNewline().append(stat("Region", regions.getOrDefault(t.getUniqueId(), "Unknown")))),
                Ui.line(Main.text(question)));
    }

    private static Component stat(String name, String value) {
        return Main.text(name + ": ", NamedTextColor.GRAY).append(Main.text(value, Ui.ACCENT));
    }

    // ---------- TPA ----------

    private boolean canRequest(Player p, Player t) {
        if (plugin.combat.tagged(p)) Main.fail(p, "You cannot do that in combat.");
        else if (blockedEither(p, t)) Main.fail(p, "You cannot send requests to this player.");
        else if (!plugin.data.get(t.getUniqueId()).tpa) Main.fail(p, t.getName() + " has TP requests disabled.");
        else return true;
        return false;
    }

    void request(Player p, String[] args, boolean here) {
        if (args.length == 0) {
            picker(p, here);
            return;
        }
        Player t = find(p, args);
        if (t == null || !canRequest(p, t)) return;
        String question = here ? "Ask " + t.getName() + " to teleport to you?"
                : "Are you sure you want to send a teleport request to " + t.getName() + "?";
        Ui.confirm(p, here ? "TPA HERE" : "TPA", card(t, question),
                Ui.button(plugin, Main.text("✔ Send", NamedTextColor.GREEN), 120, x -> send(p, t, here)),
                Ui.button(plugin, Main.text("✖ Cancel", NamedTextColor.RED), 120, x -> {}));
    }

    private void picker(Player p, boolean here) {
        var buttons = Bukkit.getOnlinePlayers().stream()
                .filter(t -> !t.equals(p) && p.canSee(t))
                .map(t -> Ui.button(plugin, Main.text(t.getName()), 120,
                        x -> request(x, new String[]{t.getName()}, here)))
                .toList();
        if (buttons.isEmpty()) Main.fail(p, "No other players are online.");
        else Ui.menu(p, "CHOOSE A PLAYER", List.of(), buttons, 2);
    }

    private void send(Player p, Player t, boolean here) {
        if (!t.isOnline() || !canRequest(p, t)) return;
        long life = plugin.getConfig().getInt("tpa-expire-seconds", 60) * 1000L;
        requests.computeIfAbsent(t.getUniqueId(), k -> new LinkedHashMap<>())
                .put(p.getUniqueId(), new Request(p.getUniqueId(), here, System.currentTimeMillis() + life));
        Main.ok(p, "Request sent to " + t.getName() + ".");
        t.sendMessage(Main.text(p.getName() + (here ? " wants you to teleport to them. " : " wants to teleport to you. "), Ui.ACCENT)
                .append(Main.text("[ACCEPT] ", NamedTextColor.GREEN).clickEvent(ClickEvent.runCommand("/tpaccept " + p.getName())))
                .append(Main.text("[DENY]", NamedTextColor.RED).clickEvent(ClickEvent.runCommand("/tpacancel " + p.getName()))));
    }

    /** The named request, or the newest one if no name is given. */
    private Request incoming(Player p, String[] args) {
        var map = requests.getOrDefault(p.getUniqueId(), new HashMap<>());
        map.values().removeIf(r -> r.expires() < System.currentTimeMillis());
        Request found = null;
        for (Request r : map.values()) {
            Player from = Bukkit.getPlayer(r.from());
            if (from == null) continue;
            if (args.length == 0 || from.getName().equalsIgnoreCase(args[0])) {
                if (found == null || r.expires() > found.expires()) found = r;
            }
        }
        return found;
    }

    void accept(Player p, String[] args) {
        Request r = incoming(p, args);
        if (r == null) {
            Main.fail(p, "No pending request.");
            return;
        }
        if (!r.here()) {
            finish(p, r);
            return;
        }
        Player from = Bukkit.getPlayer(r.from());
        Ui.confirm(p, "TPA HERE", card(from, "Teleport to " + from.getName() + "?"),
                Ui.button(plugin, Main.text("✔ Accept", NamedTextColor.GREEN), 120, x -> finish(p, r)),
                Ui.button(plugin, Main.text("✖ Deny", NamedTextColor.RED), 120, x -> {
                    if (remove(p, r)) Main.fail(p, "Request denied.");
                }));
    }

    private boolean remove(Player target, Request r) {
        var map = requests.get(target.getUniqueId());
        return map != null && map.remove(r.from(), r);
    }

    private void finish(Player target, Request r) {
        Player from = Bukkit.getPlayer(r.from());
        if (from == null || r.expires() < System.currentTimeMillis()) {
            Main.fail(target, "That request expired.");
            return;
        }
        if (blockedEither(target, from)) return;
        if (plugin.combat.tagged(target) || plugin.combat.tagged(from)) {
            Main.fail(target, "Nobody can teleport while in combat.");
            return;
        }
        if (!remove(target, r)) return;
        Player mover = r.here() ? target : from;
        Player stay = r.here() ? from : target;
        Main.ok(target, "Request accepted.");
        Main.ok(from, target.getName() + " accepted your request.");
        plugin.tp.teleport(mover, stay.getLocation());
    }

    void deny(Player p, String[] args) {
        Request r = incoming(p, args);
        if (r != null && remove(p, r)) {
            Main.ok(p, "Request denied.");
            Player from = Bukkit.getPlayer(r.from());
            if (from != null) Main.fail(from, p.getName() + " denied your request.");
            return;
        }
        boolean cancelled = false;
        for (var map : requests.values()) cancelled |= map.remove(p.getUniqueId()) != null;
        if (cancelled) Main.ok(p, "Your sent request was cancelled.");
        else Main.fail(p, "No pending request.");
    }

    // ---------- block ----------

    @SuppressWarnings("deprecation")
    void block(Player p, String[] args, boolean add) {
        if (args.length == 0) {
            Main.fail(p, "Give a player name.");
            return;
        }
        OfflinePlayer t = Bukkit.getPlayerExact(args[0]);
        if (t == null) t = Bukkit.getOfflinePlayerIfCached(args[0]);
        if (t == null || t.getUniqueId().equals(p.getUniqueId())) {
            Main.fail(p, "Player not found.");
            return;
        }
        Set<UUID> set = plugin.data.get(p.getUniqueId()).blocked;
        if (add) {
            set.add(t.getUniqueId());
            var mine = requests.get(p.getUniqueId());
            if (mine != null) mine.remove(t.getUniqueId());
        } else {
            set.remove(t.getUniqueId());
        }
        plugin.data.changed();
        Main.ok(p, (add ? "Blocked " : "Unblocked ") + t.getName() + ".");
    }

    // ---------- messages and chat ----------

    void msg(Player p, String[] args) {
        Player t = find(p, args);
        if (t == null) return;
        if (args.length < 2) Main.fail(p, "Use /msg <player> <message>");
        else deliver(p, t, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
    }

    void reply(Player p, String[] args) {
        UUID id = lastMsg.get(p.getUniqueId());
        Player t = id == null ? null : Bukkit.getPlayer(id);
        if (t == null) Main.fail(p, "Nobody to reply to.");
        else if (args.length == 0) Main.fail(p, "Use /r <message>");
        else deliver(p, t, String.join(" ", args));
    }

    private void deliver(Player p, Player t, String message) {
        if (blockedEither(p, t)) Main.fail(p, "You cannot message this player.");
        else if (!plugin.data.get(p.getUniqueId()).pm) Main.fail(p, "Enable private messages in /settings first.");
        else if (!plugin.data.get(t.getUniqueId()).pm) Main.fail(p, t.getName() + " has private messages disabled.");
        else {
            p.sendMessage(Main.text("[me → " + t.getName() + "] ", NamedTextColor.GRAY).append(Main.text(message, NamedTextColor.WHITE)));
            t.sendMessage(Main.text("[" + p.getName() + " → me] ", Ui.ACCENT).append(Main.text(message, NamedTextColor.WHITE)));
            lastMsg.put(p.getUniqueId(), t.getUniqueId());
            lastMsg.put(t.getUniqueId(), p.getUniqueId());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        UUID sender = e.getPlayer().getUniqueId();
        if (!plugin.data.get(sender).chat) {
            e.setCancelled(true);
            Main.fail(e.getPlayer(), "Enable public chat in /settings first.");
            return;
        }
        e.viewers().removeIf(v -> {
            if (!(v instanceof Player p) || p.getUniqueId().equals(sender)) return false;
            Data.Profile d = plugin.data.get(p.getUniqueId());
            return !d.chat || d.blocked.contains(sender);
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        lookupRegion(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        requests.remove(id);
        requests.values().forEach(m -> m.remove(id));
        regions.remove(id);
    }

    // ---------- settings ----------

    void settings(Player p) {
        Data.Profile d = plugin.data.get(p.getUniqueId());
        Ui.menu(p, "SETTINGS", List.of(Ui.line(Main.text("Click a setting to switch it."))),
                List.of(toggle("Public Chat", d.chat, () -> d.chat = !d.chat),
                        toggle("TP Requests", d.tpa, () -> d.tpa = !d.tpa),
                        toggle("Private Messages", d.pm, () -> d.pm = !d.pm)), 1);
    }

    private io.papermc.paper.registry.data.dialog.ActionButton toggle(String name, boolean on, Runnable flip) {
        Component label = Main.text(name + ": ").append(on
                ? Main.text("ENABLED", NamedTextColor.GREEN) : Main.text("DISABLED", NamedTextColor.RED));
        return Ui.button(plugin, label, 220, p -> {
            flip.run();
            plugin.data.changed();
            settings(p);
        });
    }
}
