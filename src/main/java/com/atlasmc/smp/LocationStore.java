package com.atlasmc.smp;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.Set;
import java.util.UUID;

/** spawn, afk bölgesi, afk dönüş noktaları ve evler. */
public final class LocationStore {

    private final DataFile data;
    private final YamlConfiguration y;

    public LocationStore(AtlasSMP plugin) {
        this.data = plugin.dataFile("locations.yml");
        this.y = data.yaml();
    }

    public static String ser(Location l) {
        return l.getWorld().getName() + ";" + l.getX() + ";" + l.getY() + ";" + l.getZ() + ";" + l.getYaw() + ";" + l.getPitch();
    }

    public static Location de(String s) {
        if (s == null) return null;
        String[] p = s.split(";");
        if (p.length != 6) return null;
        World w = Bukkit.getWorld(p[0]);
        if (w == null) return null;
        try {
            return new Location(w, Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                    Float.parseFloat(p[4]), Float.parseFloat(p[5]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // --- spawn ---
    public Location getSpawn() { return de(y.getString("spawn")); }

    public void setSpawn(Location l) {
        y.set("spawn", ser(l));
        data.markDirty();
    }

    // --- afk bölgesi ---
    public Location getAfk() { return de(y.getString("afk")); }

    public void setAfk(Location l) {
        y.set("afk", ser(l));
        data.markDirty();
    }

    // --- afk dönüş noktası (varsa oyuncu AFK bölgesinde demektir) ---
    public boolean hasReturn(UUID id) { return y.contains("returns." + id); }

    public Location getReturn(UUID id) { return de(y.getString("returns." + id)); }

    public void setReturn(UUID id, Location l) {
        y.set("returns." + id, ser(l));
        data.markDirty();
    }

    public void clearReturn(UUID id) {
        y.set("returns." + id, null);
        data.markDirty();
    }

    // --- evler ---
    public Location getHome(UUID id, String name) { return de(y.getString("homes." + id + "." + name)); }

    public void setHome(UUID id, String name, Location l) {
        y.set("homes." + id + "." + name, ser(l));
        data.markDirty();
    }

    public boolean delHome(UUID id, String name) {
        String path = "homes." + id + "." + name;
        if (!y.contains(path)) return false;
        y.set(path, null);
        data.markDirty();
        return true;
    }

    public Set<String> homeNames(UUID id) {
        ConfigurationSection s = y.getConfigurationSection("homes." + id);
        return s == null ? Set.of() : s.getKeys(false);
    }
}
