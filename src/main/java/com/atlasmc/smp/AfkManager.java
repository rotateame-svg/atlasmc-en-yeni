package com.atlasmc.smp;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** /afk: AFK bölgesine gider, tekrar yazınca eski yerine döner. Bölgede kristal/para ödülü verir. */
public final class AfkManager implements CommandExecutor, Listener {

    private final AtlasSMP plugin;
    private final LocationStore store;
    private final TeleportService tp;
    private final EconomyManager eco;
    private final CrystalManager crystals;
    private final EssentialsHook essentials; // null olabilir
    private final Messages msg;
    private final Map<UUID, Integer> minutes = new HashMap<>();

    public AfkManager(AtlasSMP plugin, LocationStore store, TeleportService tp, EconomyManager eco,
                      CrystalManager crystals, EssentialsHook essentials, Messages msg) {
        this.plugin = plugin;
        this.store = store;
        this.tp = tp;
        this.eco = eco;
        this.crystals = crystals;
        this.essentials = essentials;
        this.msg = msg;
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 1200L, 1200L);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            msg.send(sender, "players-only");
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("set")) {
            if (!p.hasPermission("atlas.admin")) {
                msg.send(p, "no-permission");
                return true;
            }
            store.setAfk(p.getLocation());
            msg.send(p, "afk-set");
            return true;
        }

        UUID id = p.getUniqueId();
        if (store.hasReturn(id)) {
            leave(p);
            return true;
        }
        Location zone = store.getAfk();
        if (zone == null) {
            msg.send(p, "afk-not-set");
            return true;
        }
        tp.warmup(p, () -> enter(p, zone));
        return true;
    }

    /** Essentials oyuncuyu AFK yaptığında çağrılır (config: afk.essentials-auto-send). */
    public void autoSend(Player p) {
        if (!p.isOnline() || !plugin.getConfig().getBoolean("afk.essentials-auto-send", false)) return;
        if (p.hasPermission("atlas.afk.exempt")) return;
        if (store.hasReturn(p.getUniqueId())) return;
        Location zone = store.getAfk();
        if (zone == null) return;
        enter(p, zone);
    }

    private void enter(Player p, Location zone) {
        UUID id = p.getUniqueId();
        if (store.hasReturn(id)) return;
        store.setReturn(id, p.getLocation()); // önce işaretle: Essentials olayı tekrar tetiklese de döngü olmaz
        minutes.put(id, 0);
        p.teleportAsync(zone);
        if (essentials != null) essentials.setAfk(p, true);
        msg.send(p, "afk-enter");
    }

    private void leave(Player p) {
        UUID id = p.getUniqueId();
        Location back = store.getReturn(id);
        if (back == null) back = tp.spawnLocation();
        store.clearReturn(id);
        minutes.remove(id);
        p.teleportAsync(back);
        if (essentials != null) essentials.setAfk(p, false);
        msg.send(p, "afk-leave");
    }

    private void tick() {
        int every = plugin.getConfig().getInt("afk.reward-minutes", 5);
        double amount = plugin.getConfig().getDouble("afk.reward-amount", 500);
        long crystalAmount = plugin.getConfig().getLong("afk.reward-crystals", 1);
        if (every <= 0 || (amount <= 0 && crystalAmount <= 0)) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            if (!store.hasReturn(id)) {
                minutes.remove(id);
                continue;
            }
            int m = minutes.merge(id, 1, Integer::sum);
            if (m >= every) {
                minutes.put(id, 0);
                if (amount > 0) {
                    eco.deposit(id, amount);
                    msg.send(p, "afk-reward", "amount", EconomyManager.format(amount));
                }
                if (crystalAmount > 0) {
                    crystals.add(id, crystalAmount);
                    msg.send(p, "afk-reward-crystal", "amount", CrystalManager.format(crystalAmount));
                }
            }
        }
    }

    /** Ölürse AFK durumu biter (normal respawn olur). */
    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        UUID id = p.getUniqueId();
        if (store.hasReturn(id)) {
            store.clearReturn(id);
            if (essentials != null) essentials.setAfk(p, false);
        }
        minutes.remove(id);
    }
}
