package me.smp.core;

import io.papermc.paper.connection.PlayerGameConnection;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

/** Handles the Close buttons and the HX SMP menu buttons. */
final class MenuClicks implements Listener {
    private final Main plugin;

    MenuClicks(Main plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onClick(PlayerCustomClickEvent e) {
        var key = e.getIdentifier();
        if (!key.namespace().equals("hxsmp") || !(e.getCommonConnection() instanceof PlayerGameConnection c)) return;
        Player p = c.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> Ui.click(p, () -> {
            if (!key.value().startsWith("cmd/")) return;
            // performCommand skips the combat command blocker, so check here
            if (plugin.combat.tagged(p)) Main.fail(p, "You cannot use the menu in combat.");
            else p.performCommand(key.value().substring(4));
        }));
    }
}
