package me.smp.core;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

final class Homes {
    private static final String[] ICONS = {"BLUE_BED", "RED_BED", "GRASS_BLOCK", "NETHERRACK", "END_STONE", "CHEST",
            "CRAFTING_TABLE", "FURNACE", "DIAMOND", "EMERALD", "GOLD_INGOT", "IRON_PICKAXE", "DIAMOND_SWORD", "BOW",
            "OAK_LOG", "WHEAT", "ENDER_PEARL", "BEACON"};

    private final Main plugin;

    Homes(Main plugin) {
        this.plugin = plugin;
    }

    private Data.Home home(Player p, int slot) {
        return plugin.data.get(p.getUniqueId()).homes[slot];
    }

    private static ItemStack icon(String name) {
        Material m = Material.matchMaterial(name);
        return ItemStack.of(m == null || !m.isItem() || m.isAir() ? Material.BLUE_BED : m);
    }

    private ActionButton button(String label, NamedTextColor color, int width, java.util.function.Consumer<Player> run) {
        return Ui.button(plugin, Main.text(label, color), width, run);
    }

    void open(Player p) {
        List<DialogBody> body = new ArrayList<>();
        List<ActionButton> buttons = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            final int slot = i;
            Data.Home h = home(p, i);
            String name = h == null ? "Empty slot " + (i + 1) : h.name;
            NamedTextColor color = h == null ? NamedTextColor.GRAY : NamedTextColor.AQUA;
            body.add(Ui.item(icon(h == null ? "BLUE_BED" : h.icon), Main.text((i + 1) + ". " + name, color)));
            buttons.add(button((h == null ? "+ " : "⌂ ") + name, color, 200, x -> {
                if (home(x, slot) == null) set(x, slot);
                else manage(x, slot);
            }));
        }
        Ui.menu(p, "YOUR HOMES", body, buttons, 1);
    }

    private void set(Player p, int slot) {
        if (plugin.combat.tagged(p)) return;
        Location l = p.getLocation();
        Data.Home h = new Data.Home();
        h.name = "Home " + (slot + 1);
        h.icon = "BLUE_BED";
        h.world = l.getWorld().getKey().toString();
        h.x = l.getX();
        h.y = l.getY();
        h.z = l.getZ();
        h.yaw = l.getYaw();
        h.pitch = l.getPitch();
        plugin.data.get(p.getUniqueId()).homes[slot] = h;
        plugin.data.changed();
        Main.ok(p, h.name + " set.");
        open(p);
    }

    private void manage(Player p, int slot) {
        Data.Home h = home(p, slot);
        if (h == null) return;
        Ui.menu(p, h.name.toUpperCase(), List.of(Ui.item(icon(h.icon),
                        Main.text((int) h.x + ", " + (int) h.y + ", " + (int) h.z))),
                List.of(button("➤ Teleport", NamedTextColor.GREEN, 150, x -> go(x, slot)),
                        button("✎ Rename", NamedTextColor.YELLOW, 150, x -> rename(x, slot)),
                        button("★ Change icon", NamedTextColor.AQUA, 150, x -> icons(x, slot)),
                        button("✖ Delete", NamedTextColor.RED, 150, x -> delete(x, slot)),
                        button("← Back", NamedTextColor.GRAY, 150, this::open)), 2);
    }

    private void go(Player p, int slot) {
        Data.Home h = home(p, slot);
        if (h == null) return;
        World w = Bukkit.getWorld(NamespacedKey.fromString(h.world));
        if (w == null) Main.fail(p, "That world no longer exists.");
        else plugin.tp.teleport(p, new Location(w, h.x, h.y, h.z, h.yaw, h.pitch));
    }

    private void rename(Player p, int slot) {
        Data.Home h = home(p, slot);
        if (h == null) return;
        Ui.ask(p, "RENAME", "New name", h.name,
                Ui.input(plugin, Main.text("Save", NamedTextColor.GREEN), 120, (x, value) -> {
                    if (value != null && !value.isBlank() && home(x, slot) == h) {
                        h.name = value.strip();
                        plugin.data.changed();
                    }
                    manage(x, slot);
                }),
                button("Back", NamedTextColor.GRAY, 120, x -> manage(x, slot)));
    }

    private void icons(Player p, int slot) {
        List<ActionButton> buttons = new ArrayList<>();
        for (String name : ICONS) {
            buttons.add(Ui.button(plugin, Main.text(name.replace('_', ' ')), 100,
                    x -> setIcon(x, slot, name)));
        }
        buttons.add(button("Use held item", NamedTextColor.GOLD, 100, x -> {
            Material held = x.getInventory().getItemInMainHand().getType();
            if (held.isAir()) manage(x, slot);
            else setIcon(x, slot, held.name());
        }));
        Ui.menu(p, "CHOOSE ICON", List.of(), buttons, 3);
    }

    private void setIcon(Player p, int slot, String name) {
        Data.Home h = home(p, slot);
        if (h == null) return;
        h.icon = name;
        plugin.data.changed();
        manage(p, slot);
    }

    private void delete(Player p, int slot) {
        Data.Home h = home(p, slot);
        if (h == null) return;
        Ui.confirm(p, "DELETE HOME", List.of(Ui.line(Main.text("Delete " + h.name + "?"))),
                button("Delete", NamedTextColor.RED, 120, x -> {
                    plugin.data.get(x.getUniqueId()).homes[slot] = null;
                    plugin.data.changed();
                    open(x);
                }),
                button("Keep", NamedTextColor.GREEN, 120, x -> manage(x, slot)));
    }
}
