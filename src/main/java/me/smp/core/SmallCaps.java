package me.smp.core;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.command.UnknownCommandEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Small caps for chat and the server's own messages. */
final class SmallCaps implements Listener {
    private static Component convert(Component c, NamedTextColor color) {
        return Main.text(PlainTextComponentSerializer.plainText().serialize(c), color);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        e.message(convert(e.message(), NamedTextColor.WHITE));
        e.renderer((source, name, message, viewer) ->
                Main.text("<" + source.getName() + "> ", NamedTextColor.WHITE).append(message));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(PlayerJoinEvent e) {
        if (e.joinMessage() != null) e.joinMessage(convert(e.joinMessage(), NamedTextColor.YELLOW));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onQuit(PlayerQuitEvent e) {
        if (e.quitMessage() != null) e.quitMessage(convert(e.quitMessage(), NamedTextColor.YELLOW));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent e) {
        if (e.deathMessage() != null) e.deathMessage(convert(e.deathMessage(), NamedTextColor.WHITE));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onAdvancement(PlayerAdvancementDoneEvent e) {
        if (e.message() != null) e.message(convert(e.message(), NamedTextColor.GREEN));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUnknown(UnknownCommandEvent e) {
        e.message(Main.text("Unknown command.", NamedTextColor.RED));
    }
}
