package me.smp.core;

import io.papermc.paper.registry.data.dialog.body.DialogBody;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.*;
import java.util.function.ToIntFunction;

/** Shards, kills, deaths and the leaderboard. */
final class Stats implements Listener {
    private final Main plugin;
    private final Map<String, Long> paid = new HashMap<>();

    Stats(Main plugin) {
        this.plugin = plugin;
        plugin.getServer().getOnlinePlayers().forEach(this::remember);
    }

    private void remember(Player p) {
        plugin.data.get(p.getUniqueId()).name = p.getName();
        plugin.data.changed();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        remember(e.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getPlayer();
        plugin.data.get(victim.getUniqueId()).deaths++;
        plugin.data.changed();

        Player killerPlayer = victim.getKiller();
        // a combat logger's kill goes to the last opponent
        UUID killer = plugin.combat.logKiller(victim);
        if (killer == null && killerPlayer != null) killer = killerPlayer.getUniqueId();
        if (killer == null || killer.equals(victim.getUniqueId())) return;

        Data.Profile d = plugin.data.get(killer);
        d.kills++;
        long now = System.currentTimeMillis();
        String pair = killer + ":" + victim.getUniqueId();
        long wait = plugin.getConfig().getLong("repeat-kill-cooldown-seconds") * 1000;
        if (now - paid.getOrDefault(pair, 0L) < wait) return;
        paid.put(pair, now);
        int reward = plugin.getConfig().getInt("shards-per-kill", 10);
        d.shards += reward;
        Player online = plugin.getServer().getPlayer(killer);
        if (online != null) Main.ok(online, "+" + reward + " shards (" + d.shards + " total)");
    }

    void menu(Player p) {
        Ui.menu(p, "LEADERBOARD", List.of(Ui.line(Main.text("Choose a ranking"))),
                List.of(Ui.button(plugin, Main.text("◆ Shards", Ui.ACCENT), 160, x -> board(x, "SHARDS", d -> d.shards)),
                        Ui.button(plugin, Main.text("⚔ Kills", NamedTextColor.GREEN), 160, x -> board(x, "KILLS", d -> d.kills)),
                        Ui.button(plugin, Main.text("☠ Deaths", NamedTextColor.RED), 160, x -> board(x, "DEATHS", d -> d.deaths))), 1);
    }

    private void board(Player p, String title, ToIntFunction<Data.Profile> value) {
        List<Data.Profile> top = plugin.data.all().stream()
                .filter(d -> d.name != null && value.applyAsInt(d) > 0)
                .sorted(Comparator.comparingInt(value).reversed())
                .limit(10).toList();
        List<DialogBody> body = new ArrayList<>();
        for (int i = 0; i < top.size(); i++) {
            Data.Profile d = top.get(i);
            body.add(Ui.line(Main.text("#" + (i + 1) + "  ", NamedTextColor.GOLD)
                    .append(Main.text(d.name + "  ", NamedTextColor.WHITE))
                    .append(Main.text(String.valueOf(value.applyAsInt(d)), Ui.ACCENT))));
        }
        if (body.isEmpty()) body.add(Ui.line(Main.text("Nobody is ranked yet.")));
        Data.Profile mine = plugin.data.get(p.getUniqueId());
        body.add(Ui.line(Main.text("You: " + value.applyAsInt(mine), NamedTextColor.GRAY)));
        Ui.menu(p, "TOP " + title, body,
                List.of(Ui.button(plugin, Main.text("← Back"), 150, this::menu)), 1);
    }
}
