package com.atlasmc.smp;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class EconomyManager implements Listener {

    private final AtlasSMP plugin;
    private final DataFile data;
    private final Map<UUID, Double> balances = new HashMap<>();
    private final Map<UUID, String> names = new HashMap<>();

    public EconomyManager(AtlasSMP plugin) {
        this.plugin = plugin;
        this.data = plugin.dataFile("balances.yml");
        ConfigurationSection b = data.yaml().getConfigurationSection("balances");
        if (b != null) {
            for (String k : b.getKeys(false)) {
                try {
                    balances.put(UUID.fromString(k), b.getDouble(k));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        ConfigurationSection n = data.yaml().getConfigurationSection("names");
        if (n != null) {
            for (String k : n.getKeys(false)) {
                try {
                    names.put(UUID.fromString(k), n.getString(k, "?"));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        if (!balances.containsKey(id)) {
            balances.put(id, plugin.getConfig().getDouble("economy.starting-balance", 1000));
            persist(id);
        }
        names.put(id, p.getName());
        data.yaml().set("names." + id, p.getName());
        data.markDirty();
    }

    private void persist(UUID id) {
        data.yaml().set("balances." + id, balances.get(id));
        data.markDirty();
    }

    public boolean hasAccount(UUID id) { return balances.containsKey(id); }

    public double get(UUID id) { return balances.getOrDefault(id, 0.0); }

    public boolean has(UUID id, double amount) { return get(id) + 0.0001 >= amount; }

    public void deposit(UUID id, double amount) {
        balances.put(id, round(get(id) + amount));
        persist(id);
    }

    public boolean withdraw(UUID id, double amount) {
        if (!has(id, amount)) return false;
        balances.put(id, Math.max(0, round(get(id) - amount)));
        persist(id);
        return true;
    }

    public String name(UUID id) { return names.getOrDefault(id, "?"); }

    /** İsimden UUID bulur (çevrimdışı oyuncular dahil, hesabı olanlar). */
    public UUID find(String name) {
        for (Map.Entry<UUID, String> e : names.entrySet()) {
            if (e.getValue().equalsIgnoreCase(name)) return e.getKey();
        }
        return null;
    }

    public List<Map.Entry<UUID, Double>> top(int n) {
        return balances.entrySet().stream()
                .sorted(Map.Entry.<UUID, Double>comparingByValue().reversed())
                .limit(n)
                .toList();
    }

    // ---------- yardımcılar ----------

    public static double round(double v) { return Math.round(v * 100.0) / 100.0; }

    /** 1500, 2.5k, 1m, 3b, 1t -> sayı. Geçersizse -1. */
    public static double parse(String in) {
        if (in == null) return -1;
        String s = in.toLowerCase(Locale.ROOT).replace(",", "").replace("$", "").trim();
        if (s.isEmpty()) return -1;
        double mult = 1;
        char last = s.charAt(s.length() - 1);
        switch (last) {
            case 'k' -> mult = 1e3;
            case 'm' -> mult = 1e6;
            case 'b' -> mult = 1e9;
            case 't' -> mult = 1e12;
            default -> { }
        }
        if (mult != 1) s = s.substring(0, s.length() - 1);
        if (!s.matches("\\d+(\\.\\d+)?")) return -1;
        try {
            double v = Double.parseDouble(s) * mult;
            if (Double.isNaN(v) || Double.isInfinite(v) || v <= 0) return -1;
            return round(v);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static String format(double v) {
        if (v >= 1e12) return "$" + trim(v / 1e12) + "T";
        if (v >= 1e9) return "$" + trim(v / 1e9) + "B";
        if (v >= 1e6) return "$" + trim(v / 1e6) + "M";
        if (v >= 1e3) return "$" + trim(v / 1e3) + "K";
        return "$" + trim(v);
    }

    private static String trim(double v) {
        String s = String.format(Locale.US, "%.2f", v);
        if (s.contains(".")) s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return s;
    }
}
