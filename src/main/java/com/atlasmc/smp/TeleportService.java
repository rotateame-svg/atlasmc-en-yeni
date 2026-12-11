package com.atlasmc.smp;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Kıpırdamadan bekleme süreli ışınlanma. */
public final class TeleportService {

    private final AtlasSMP plugin;
    private final Messages msg;
    private final LocationStore store;
    private final Map<UUID, BukkitTask> pending = new HashMap<>();

    public TeleportService(AtlasSMP plugin, Messages msg, LocationStore store) {
        this.plugin = plugin;
        this.msg = msg;
        this.store = store;
    }

    public Location spawnLocation() {
        Location s = store.getSpawn();
        return s != null ? s : Bukkit.getWorlds().get(0).getSpawnLocation();
    }

    /** Bekleme süresi bitince action çalışır; oyuncu kıpırdarsa iptal olur. */
    public void warmup(Player p, Runnable action) {
        UUID id = p.getUniqueId();
        BukkitTask old = pending.remove(id);
        if (old != null) old.cancel();

        final int seconds = plugin.getConfig().getInt("teleport.warmup-seconds", 3);
        if (seconds <= 0 || p.hasPermission("atlas.bypass.warmup")) {
            action.run();
            return;
        }

        final Location start = p.getLocation();
        msg.send(p, "tp-warmup", "seconds", seconds);

        BukkitTask task = new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (!p.isOnline()) {
                    pending.remove(id);
                    cancel();
                    return;
                }
                Location now = p.getLocation();
                if (!now.getWorld().equals(start.getWorld())
                        || now.getBlockX() != start.getBlockX()
                        || now.getBlockY() != start.getBlockY()
                        || now.getBlockZ() != start.getBlockZ()) {
                    pending.remove(id);
                    cancel();
                    msg.send(p, "tp-cancelled");
                    return;
                }
                ticks += 5;
                if (ticks >= seconds * 20) {
                    pending.remove(id);
                    cancel();
                    action.run();
                }
            }
        }.runTaskTimer(plugin, 5L, 5L);
        pending.put(id, task);
    }
}
