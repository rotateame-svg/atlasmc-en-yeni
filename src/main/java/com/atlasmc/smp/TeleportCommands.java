package com.atlasmc.smp;

import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

/** /spawn /setspawn /rtp /tpa /tpaccept /tpdeny /home /sethome /delhome */
public final class TeleportCommands implements CommandExecutor, TabCompleter {

    private static final Pattern NAME = Pattern.compile("[a-z0-9_-]{1,16}");
    private static final Set<Material> UNSAFE = EnumSet.of(
            Material.LAVA, Material.WATER, Material.MAGMA_BLOCK, Material.CACTUS, Material.FIRE,
            Material.SOUL_FIRE, Material.CAMPFIRE, Material.SOUL_CAMPFIRE, Material.POWDER_SNOW,
            Material.SWEET_BERRY_BUSH, Material.WITHER_ROSE, Material.BEDROCK);

    private record Request(UUID from, long expires) {}

    private final AtlasSMP plugin;
    private final TeleportService tp;
    private final LocationStore store;
    private final Messages msg;
    private final Map<UUID, Request> requests = new HashMap<>(); // hedef -> istek
    private final Map<UUID, Long> rtpCooldown = new HashMap<>();

    public TeleportCommands(AtlasSMP plugin, TeleportService tp, LocationStore store, Messages msg) {
        this.plugin = plugin;
        this.tp = tp;
        this.store = store;
        this.msg = msg;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            msg.send(sender, "players-only");
            return true;
        }
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "spawn" -> tp.warmup(p, () -> p.teleportAsync(tp.spawnLocation()));
            case "setspawn" -> {
                store.setSpawn(p.getLocation());
                msg.send(p, "spawn-set");
            }
            case "rtp" -> rtp(p);
            case "tpa" -> tpa(p, args);
            case "tpaccept" -> tpaccept(p);
            case "tpdeny" -> tpdeny(p);
            case "home" -> home(p, args);
            case "sethome" -> sethome(p, args);
            case "delhome" -> delhome(p, args);
            default -> { return false; }
        }
        return true;
    }

    // ---------------- RTP ----------------

    private void rtp(Player p) {
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        long cd = plugin.getConfig().getLong("rtp.cooldown-seconds", 30) * 1000L;
        Long last = rtpCooldown.get(id);
        if (last != null && !p.hasPermission("atlas.bypass.cooldown") && now - last < cd) {
            msg.send(p, "rtp-cooldown", "seconds", (cd - (now - last) + 999) / 1000);
            return;
        }
        World w = Bukkit.getWorld(plugin.getConfig().getString("rtp.world", "world"));
        if (w == null || w.getEnvironment() != World.Environment.NORMAL) {
            msg.send(p, "rtp-world-missing");
            return;
        }
        tp.warmup(p, () -> {
            rtpCooldown.put(id, System.currentTimeMillis());
            msg.send(p, "rtp-searching");
            search(p, w, 0);
        });
    }

    private void search(Player p, World w, int attempt) {
        if (!p.isOnline()) return;
        if (attempt >= plugin.getConfig().getInt("rtp.max-attempts", 15)) {
            rtpCooldown.remove(p.getUniqueId());
            msg.send(p, "rtp-failed");
            return;
        }
        int min = plugin.getConfig().getInt("rtp.min-radius", 500);
        int max = Math.max(min + 1, plugin.getConfig().getInt("rtp.max-radius", 5000));
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double angle = r.nextDouble() * Math.PI * 2;
        double dist = min + r.nextDouble() * (max - min);
        Location center = w.getWorldBorder().getCenter();
        final int x = center.getBlockX() + (int) (Math.cos(angle) * dist);
        final int z = center.getBlockZ() + (int) (Math.sin(angle) * dist);

        w.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!p.isOnline()) return;
                    Block ground = w.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
                    Location dest = ground.getLocation().add(0.5, 1, 0.5);
                    if (isSafe(ground) && w.getWorldBorder().isInside(dest)) {
                        p.teleportAsync(dest);
                    } else {
                        search(p, w, attempt + 1);
                    }
                }));
    }

    private boolean isSafe(Block ground) {
        Material t = ground.getType();
        if (t.isAir() || ground.isLiquid() || UNSAFE.contains(t)) return false;
        Block a1 = ground.getRelative(0, 1, 0);
        Block a2 = ground.getRelative(0, 2, 0);
        return a1.isPassable() && !a1.isLiquid() && a2.isPassable() && !a2.isLiquid();
    }

    // ---------------- TPA ----------------

    private void tpa(Player p, String[] args) {
        if (args.length == 0) { msg.send(p, "tpa-usage"); return; }
        Player t = Bukkit.getPlayerExact(args[0]);
        if (t == null) { msg.send(p, "player-not-found"); return; }
        if (t.equals(p)) { msg.send(p, "tpa-self"); return; }
        long expire = plugin.getConfig().getLong("teleport.tpa-expire-seconds", 60) * 1000L;
        requests.put(t.getUniqueId(), new Request(p.getUniqueId(), System.currentTimeMillis() + expire));
        msg.send(p, "tpa-sent", "player", t.getName());
        msg.send(t, "tpa-received", "player", p.getName());
    }

    private void tpaccept(Player p) {
        Request r = requests.remove(p.getUniqueId());
        if (r == null || r.expires() < System.currentTimeMillis()) { msg.send(p, "tpa-none"); return; }
        Player from = Bukkit.getPlayer(r.from());
        if (from == null) { msg.send(p, "player-not-found"); return; }
        msg.send(p, "tpa-accepted");
        UUID target = p.getUniqueId();
        tp.warmup(from, () -> {
            Player t = Bukkit.getPlayer(target);
            if (t != null) from.teleportAsync(t.getLocation());
        });
    }

    private void tpdeny(Player p) {
        Request r = requests.remove(p.getUniqueId());
        if (r == null || r.expires() < System.currentTimeMillis()) { msg.send(p, "tpa-none"); return; }
        msg.send(p, "tpa-denied");
        Player from = Bukkit.getPlayer(r.from());
        if (from != null) msg.send(from, "tpa-denied-notify", "player", p.getName());
    }

    // ---------------- HOME ----------------

    private void home(Player p, String[] args) {
        UUID id = p.getUniqueId();
        String name = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "home";
        Location loc = store.getHome(id, name);
        if (loc == null) {
            Set<String> names = store.homeNames(id);
            if (names.isEmpty()) msg.send(p, "home-none");
            else if (args.length == 0) msg.send(p, "home-list", "homes", String.join(", ", names));
            else msg.send(p, "home-missing", "name", Text.escape(name));
            return;
        }
        tp.warmup(p, () -> p.teleportAsync(loc));
    }

    private void sethome(Player p, String[] args) {
        UUID id = p.getUniqueId();
        String name = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "home";
        if (!NAME.matcher(name).matches()) { msg.send(p, "home-invalid-name"); return; }
        int max = plugin.getConfig().getInt("teleport.max-homes", 3);
        boolean exists = store.getHome(id, name) != null;
        if (!exists && !p.hasPermission("atlas.homes.unlimited") && store.homeNames(id).size() >= max) {
            msg.send(p, "home-limit", "max", max);
            return;
        }
        store.setHome(id, name, p.getLocation());
        msg.send(p, "home-set", "name", name);
    }

    private void delhome(Player p, String[] args) {
        UUID id = p.getUniqueId();
        if (args.length == 0) {
            Set<String> names = store.homeNames(id);
            msg.send(p, names.isEmpty() ? "home-none" : "home-list", "homes", String.join(", ", names));
            return;
        }
        String name = args[0].toLowerCase(Locale.ROOT);
        if (store.delHome(id, name)) msg.send(p, "home-deleted", "name", Text.escape(name));
        else msg.send(p, "home-missing", "name", Text.escape(name));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1 || !(sender instanceof Player p)) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "tpa":
                return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                        .filter(s -> s.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
            case "home":
            case "delhome":
                return store.homeNames(p.getUniqueId()).stream().filter(s -> s.startsWith(prefix)).toList();
            default:
                return List.of();
        }
    }
}
