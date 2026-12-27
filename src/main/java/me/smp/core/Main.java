package me.smp.core;

import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Collection;
import java.util.List;
import java.util.function.BiConsumer;

public final class Main extends JavaPlugin {
    Data data;
    Teleports tp;
    Combat combat;
    Social social;
    Homes homes;
    Stats stats;
    Shop shop;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        data = new Data(this);
        tp = new Teleports(this);
        combat = new Combat(this);
        social = new Social(this);
        homes = new Homes(this);
        stats = new Stats(this);
        shop = new Shop(this);
        for (var l : List.of(tp, combat, social, stats, new MenuClicks(this), new SmallCaps())) Bukkit.getPluginManager().registerEvents(l, this);
        registerCommands();
        Bukkit.getScheduler().runTaskTimer(this, combat::tick, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(this, data::saveIfDirty, 600L, 600L);
        Bukkit.getScheduler().runTaskTimer(this, tp::fillPools, 100L, 100L);
    }

    @Override
    public void onDisable() {
        if (data != null) data.save();
    }

    private void registerCommands() {
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            var r = event.registrar();
            r.register("rtp", "Random teleport", cmd(false, tp::rtpCommand));
            r.register("rtpq", "2 player RTP queue", cmd(false, (p, a) -> tp.queueCommand(p)));
            r.register("tpa", "Request to teleport to a player", cmd(true, (p, a) -> social.request(p, a, false)));
            r.register("tpahere", "Ask a player to come to you", cmd(true, (p, a) -> social.request(p, a, true)));
            r.register("tpaccept", "Accept a request", cmd(true, social::accept));
            r.register("tpacancel", "Deny or cancel a request", List.of("tpdeny"), cmd(true, social::deny));
            r.register("block", "Block a player", List.of("ignore"), cmd(true, (p, a) -> social.block(p, a, true)));
            r.register("unblock", "Unblock a player", List.of("unignore"), cmd(true, (p, a) -> social.block(p, a, false)));
            r.register("msg", "Private message", List.of("tell", "w"), cmd(true, social::msg));
            r.register("r", "Reply", List.of("reply"), cmd(false, social::reply));
            r.register("home", "Your homes", List.of("homes"), cmd(false, (p, a) -> homes.open(p)));
            r.register("settings", "Your settings", cmd(false, (p, a) -> social.settings(p)));
            r.register("ping", "Show your ping", cmd(false, (p, a) -> ok(p, "Your ping: " + p.getPing() + " ms")));
            r.register("leaderboard", "Top players", cmd(false, (p, a) -> stats.menu(p)));
            r.register("shardshop", "Spend shards", cmd(false, (p, a) -> shop.open(p)));
        });
    }

    private BasicCommand cmd(boolean playerArg, BiConsumer<Player, String[]> run) {
        return new BasicCommand() {
            @Override
            public void execute(CommandSourceStack stack, String[] args) {
                if (stack.getSender() instanceof Player p) run.accept(p, args);
                else stack.getSender().sendMessage("Players only.");
            }

            @Override
            public Collection<String> suggest(CommandSourceStack stack, String[] args) {
                if (!playerArg || args.length > 1) return List.of();
                String start = args.length == 0 ? "" : args[0].toLowerCase();
                return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                        .filter(n -> n.toLowerCase().startsWith(start)).toList();
            }
        };
    }

    private static final String SMALL = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ";

    static String small(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            char lower = Character.toLowerCase(c);
            out.append(lower >= 'a' && lower <= 'z' ? SMALL.charAt(lower - 'a') : c);
        }
        return out.toString();
    }

    static Component text(String s) {
        return Component.text(small(s));
    }

    static Component text(String s, TextColor color) {
        return Component.text(small(s), color);
    }

    static void ok(Player p, String s) {
        p.sendMessage(text(s, NamedTextColor.GREEN));
    }

    static void fail(Player p, String s) {
        p.sendMessage(text(s, NamedTextColor.RED));
    }
}
