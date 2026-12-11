package com.atlasmc.smp;

import org.bukkit.configuration.ConfigurationSection;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Kristal (DonutSMP'deki shard) bakiyeleri. Tam sayı, ayrı bir para birimi. */
public final class CrystalManager {

    private final DataFile data;
    private final Map<UUID, Long> balances = new HashMap<>();

    public CrystalManager(AtlasSMP plugin) {
        this.data = plugin.dataFile("crystals.yml");
        ConfigurationSection sec = data.yaml().getConfigurationSection("crystals");
        if (sec != null) {
            for (String k : sec.getKeys(false)) {
                try {
                    balances.put(UUID.fromString(k), sec.getLong(k));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }

    private void persist(UUID id) {
        data.yaml().set("crystals." + id, balances.get(id));
        data.markDirty();
    }

    public long get(UUID id) { return balances.getOrDefault(id, 0L); }

    public boolean has(UUID id, long amount) { return get(id) >= amount; }

    public void set(UUID id, long amount) {
        balances.put(id, Math.max(0, amount));
        persist(id);
    }

    public void add(UUID id, long amount) { set(id, get(id) + amount); }

    public boolean take(UUID id, long amount) {
        if (!has(id, amount)) return false;
        set(id, get(id) - amount);
        return true;
    }

    /** 50, 2k, 1m -> tam sayı. Geçersizse -1. */
    public static long parse(String in) {
        double d = EconomyManager.parse(in);
        if (d < 1 || d != Math.floor(d) || d > 1e15) return -1;
        return (long) d;
    }

    public static String format(long n) {
        return String.format(Locale.US, "%,d", n);
    }
}
