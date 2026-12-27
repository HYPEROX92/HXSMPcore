package me.smp.core;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class Data {
    static final class Home {
        String name, icon, world;
        double x, y, z;
        float yaw, pitch;
    }

    static final class Profile {
        volatile boolean chat = true, tpa = true, pm = true;
        final Set<UUID> blocked = ConcurrentHashMap.newKeySet();
        final Home[] homes = new Home[5];
        int kits;
        long kitWindow;
        boolean combatLogged;
        String name;
        int shards, kills, deaths;
    }

    private final Main plugin;
    private final File file;
    private final Map<UUID, Profile> profiles = new ConcurrentHashMap<>();
    private boolean dirty;

    Data(Main plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
        load();
    }

    Profile get(UUID id) {
        return profiles.computeIfAbsent(id, k -> new Profile());
    }

    java.util.Collection<Profile> all() {
        return profiles.values();
    }

    void changed() {
        dirty = true;
    }

    void saveIfDirty() {
        if (dirty) save();
    }

    private void load() {
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String key : y.getKeys(false)) {
            ConfigurationSection s = y.getConfigurationSection(key);
            Profile p = get(UUID.fromString(key));
            p.chat = s.getBoolean("chat", true);
            p.tpa = s.getBoolean("tpa", true);
            p.pm = s.getBoolean("pm", true);
            s.getStringList("blocked").forEach(b -> p.blocked.add(UUID.fromString(b)));
            p.kits = s.getInt("kits");
            p.kitWindow = s.getLong("kitWindow");
            p.combatLogged = s.getBoolean("combatLogged");
            p.name = s.getString("name");
            p.shards = s.getInt("shards");
            p.kills = s.getInt("kills");
            p.deaths = s.getInt("deaths");
            for (int i = 0; i < 5; i++) {
                ConfigurationSection h = s.getConfigurationSection("homes." + i);
                if (h == null) continue;
                Home home = new Home();
                home.name = h.getString("name");
                home.icon = h.getString("icon");
                home.world = h.getString("world");
                home.x = h.getDouble("x");
                home.y = h.getDouble("y");
                home.z = h.getDouble("z");
                home.yaw = (float) h.getDouble("yaw");
                home.pitch = (float) h.getDouble("pitch");
                p.homes[i] = home;
            }
        }
    }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        profiles.forEach((id, p) -> {
            ConfigurationSection s = y.createSection(id.toString());
            s.set("chat", p.chat);
            s.set("tpa", p.tpa);
            s.set("pm", p.pm);
            s.set("blocked", p.blocked.stream().map(UUID::toString).toList());
            s.set("kits", p.kits);
            s.set("kitWindow", p.kitWindow);
            s.set("combatLogged", p.combatLogged);
            s.set("name", p.name);
            s.set("shards", p.shards);
            s.set("kills", p.kills);
            s.set("deaths", p.deaths);
            for (int i = 0; i < 5; i++) {
                Home h = p.homes[i];
                if (h == null) continue;
                ConfigurationSection hs = s.createSection("homes." + i);
                hs.set("name", h.name);
                hs.set("icon", h.icon);
                hs.set("world", h.world);
                hs.set("x", h.x);
                hs.set("y", h.y);
                hs.set("z", h.z);
                hs.set("yaw", h.yaw);
                hs.set("pitch", h.pitch);
            }
        });
        try {
            y.save(file);
            dirty = false;
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save data.yml: " + e.getMessage());
        }
    }
}
