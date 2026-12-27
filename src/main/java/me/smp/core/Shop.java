package me.smp.core;

import io.papermc.paper.registry.data.dialog.ActionButton;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

final class Shop {
    private record Offer(String name, int price, Supplier<ItemStack> item) {}

    private final Main plugin;
    private final List<Offer> offers = List.of(
            new Offer("Netherite Helmet", 750, () -> named(armor(Material.NETHERITE_HELMET, TrimPattern.SILENCE,
                    Enchantment.PROTECTION, 4, Enchantment.RESPIRATION, 3, Enchantment.AQUA_AFFINITY, 1), "Netherite Helmet")),
            new Offer("Netherite Chestplate", 750, () -> named(armor(Material.NETHERITE_CHESTPLATE, TrimPattern.WARD,
                    Enchantment.PROTECTION, 4), "Netherite Chestplate")),
            new Offer("Netherite Leggings", 750, () -> named(armor(Material.NETHERITE_LEGGINGS, TrimPattern.FLOW,
                    Enchantment.PROTECTION, 4, Enchantment.SWIFT_SNEAK, 3), "Netherite Leggings")),
            new Offer("Netherite Boots", 750, () -> named(armor(Material.NETHERITE_BOOTS, TrimPattern.SNOUT,
                    Enchantment.PROTECTION, 4, Enchantment.FEATHER_FALLING, 4, Enchantment.DEPTH_STRIDER, 3,
                    Enchantment.SOUL_SPEED, 3), "Netherite Boots")),
            gear("Netherite Sword", 600, Material.NETHERITE_SWORD, Enchantment.SHARPNESS, 5,
                    Enchantment.LOOTING, 3, Enchantment.FIRE_ASPECT, 2, Enchantment.SWEEPING_EDGE, 3),
            gear("Netherite Pickaxe", 450, Material.NETHERITE_PICKAXE, Enchantment.EFFICIENCY, 5, Enchantment.FORTUNE, 3),
            gear("Netherite Axe", 450, Material.NETHERITE_AXE, Enchantment.EFFICIENCY, 5, Enchantment.SHARPNESS, 5),
            gear("Netherite Hoe", 400, Material.NETHERITE_HOE, Enchantment.EFFICIENCY, 5, Enchantment.FORTUNE, 3),
            gear("Netherite Shovel", 450, Material.NETHERITE_SHOVEL, Enchantment.EFFICIENCY, 5, Enchantment.FORTUNE, 3),
            gear("Density Mace", 800, Material.MACE, Enchantment.DENSITY, 5, Enchantment.WIND_BURST, 3,
                    Enchantment.FIRE_ASPECT, 2),
            gear("Netherite Spear", 750, Material.NETHERITE_SPEAR, Enchantment.SHARPNESS, 5, Enchantment.LUNGE, 3,
                    Enchantment.LOOTING, 3, Enchantment.FIRE_ASPECT, 2),
            gear("Riptide Trident", 800, Material.TRIDENT, Enchantment.RIPTIDE, 3, Enchantment.IMPALING, 5),
            gear("Channeling Trident", 800, Material.TRIDENT, Enchantment.CHANNELING, 1, Enchantment.LOYALTY, 3,
                    Enchantment.IMPALING, 5),
            gear("Elytra", 1200, Material.ELYTRA),
            new Offer("64 Rockets (Flight 3)", 200, () -> {
                ItemStack i = ItemStack.of(Material.FIREWORK_ROCKET, 64);
                i.editMeta(FireworkMeta.class, m -> m.setPower(3));
                return i;
            }),
            plain("Totem of Undying", 100, Material.TOTEM_OF_UNDYING, 1),
            plain("64 Wind Charges", 200, Material.WIND_CHARGE, 64),
            plain("64 Golden Apples", 200, Material.GOLDEN_APPLE, 64),
            plain("64 Golden Carrots", 150, Material.GOLDEN_CARROT, 64),
            plain("64 Steak", 50, Material.COOKED_BEEF, 64),
            plain("64 Ender Chests", 100, Material.ENDER_CHEST, 64),
            new Offer("64 Shulker Boxes", 150, () -> {
                ItemStack i = ItemStack.of(Material.SHULKER_BOX);
                i.editMeta(m -> m.setMaxStackSize(64));
                i.setAmount(64);
                return i;
            }));

    Shop(Main plugin) {
        this.plugin = plugin;
    }

    private static Offer plain(String name, int price, Material type, int amount) {
        return new Offer(name, price, () -> ItemStack.of(type, amount));
    }

    /** enchants are pairs of Enchantment, level. Unbreaking and Mending are always added. */
    private static Offer gear(String name, int price, Material type, Object... enchants) {
        return new Offer(name, price, () -> named(enchanted(type, enchants), name));
    }

    private static ItemStack named(ItemStack item, String name) {
        item.editMeta(m -> m.itemName(Main.text(name)));
        return item;
    }

    private static ItemStack enchanted(Material type, Object... enchants) {
        ItemStack item = ItemStack.of(type);
        for (int i = 0; i < enchants.length; i += 2) {
            item.addUnsafeEnchantment((Enchantment) enchants[i], (Integer) enchants[i + 1]);
        }
        item.addUnsafeEnchantment(Enchantment.UNBREAKING, 3);
        item.addUnsafeEnchantment(Enchantment.MENDING, 1);
        return item;
    }

    private static ItemStack armor(Material type, TrimPattern pattern, Object... enchants) {
        ItemStack item = enchanted(type, enchants);
        item.editMeta(ArmorMeta.class, m -> m.setTrim(new ArmorTrim(TrimMaterial.AMETHYST, pattern)));
        return item;
    }

    void open(Player p) {
        List<ActionButton> buttons = new ArrayList<>();
        for (Offer o : offers) {
            buttons.add(Ui.button(plugin, Main.text(o.name() + " ").append(Main.text("◆" + o.price(), Ui.ACCENT)),
                    190, x -> confirm(x, o)));
        }
        Ui.menu(p, "SHARD SHOP",
                List.of(Ui.line(Main.text("Your shards: " + plugin.data.get(p.getUniqueId()).shards, Ui.ACCENT))),
                buttons, 2);
    }

    private void confirm(Player p, Offer o) {
        Ui.confirm(p, "CONFIRM", List.of(Ui.item(o.item().get(), Main.text(o.name())),
                        Ui.line(Main.text("Buy for " + o.price() + " shards?"))),
                Ui.button(plugin, Main.text("✔ Buy", NamedTextColor.GREEN), 120, x -> buy(x, o)),
                Ui.button(plugin, Main.text("✖ Back", NamedTextColor.RED), 120, this::open));
    }

    private void buy(Player p, Offer o) {
        Data.Profile d = plugin.data.get(p.getUniqueId());
        if (plugin.combat.tagged(p)) Main.fail(p, "You cannot shop in combat.");
        else if (p.isDead()) return;
        else if (d.shards < o.price()) Main.fail(p, "You need " + (o.price() - d.shards) + " more shards.");
        else if (p.getInventory().firstEmpty() == -1) Main.fail(p, "Your inventory is full.");
        else {
            d.shards -= o.price();
            p.getInventory().addItem(o.item().get());
            plugin.data.save();
            Main.ok(p, "Bought " + o.name() + ". Shards left: " + d.shards);
        }
        if (!p.isDead() && !plugin.combat.tagged(p)) open(p);
    }
}
