package com.atlasmc.smp;

import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Biome;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;

import java.util.List;
import java.util.Random;

/**
 * Boş (void) bir "afk" dünyası oluşturur, içine lobi tarzı bir arena kurar ve AFK noktasını
 * otomatik ayarlar. Dünyada kırma/koyma, hasar ve açlık kapalıdır.
 */
public final class AfkWorld implements Listener {

    private static final int Y = 100;

    private final AtlasSMP plugin;
    private final LocationStore store;
    private World world;

    public AfkWorld(AtlasSMP plugin, LocationStore store) {
        this.plugin = plugin;
        this.store = store;
    }

    /** Boş dünya üreticisi. */
    private static final class VoidGenerator extends ChunkGenerator {
        @Override
        public Location getFixedSpawnLocation(World world, Random random) {
            return new Location(world, 0.5, Y + 1, 0.5);
        }

        @Override
        public BiomeProvider getDefaultBiomeProvider(WorldInfo info) {
            return new BiomeProvider() {
                @Override
                public Biome getBiome(WorldInfo wi, int x, int y, int z) { return Biome.PLAINS; }

                @Override
                public List<Biome> getBiomes(WorldInfo wi) { return List.of(Biome.PLAINS); }
            };
        }
    }

    public void setup() {
        if (!plugin.getConfig().getBoolean("afk.world.enabled", true)) return;
        String name = plugin.getConfig().getString("afk.world.name", "afk");

        world = Bukkit.getWorld(name);
        if (world == null) {
            world = new WorldCreator(name).generator(new VoidGenerator()).generateStructures(false).createWorld();
        }
        if (world == null) {
            plugin.getLogger().warning("AFK dünyası oluşturulamadı: " + name);
            return;
        }

        world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        world.setGameRule(GameRule.DO_FIRE_TICK, false);
        world.setGameRule(GameRule.MOB_GRIEFING, false);
        world.setDifficulty(Difficulty.PEACEFUL);
        world.setPVP(false);
        world.setTime(6000);
        world.setStorm(false);
        world.setThundering(false);
        world.setSpawnLocation(0, Y + 1, 0);

        if (plugin.getConfig().getBoolean("afk.world.build-arena", true)
                && world.getBlockAt(0, Y, 0).getType().isAir()) {
            buildArena(world);
            plugin.getLogger().info("AFK arenası kuruldu.");
        }

        // Yönetici daha önce /afk set ile başka bir yer seçmediyse arenayı AFK noktası yap
        if (store.getAfk() == null) {
            store.setAfk(spawn());
            plugin.getLogger().info("AFK noktası arenaya ayarlandı.");
        }
    }

    public Location spawn() {
        return new Location(world, 0.5, Y + 1, 0.5, 0f, 0f);
    }

    // ---------------- arena ----------------

    private void buildArena(World w) {
        final int r = 14;
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d > 13.5) continue;
                w.getBlockAt(x, Y, z).setType(floor(d, x, z), false);
                if (d > 12.5) {
                    // çevre duvarı: 3 blok tuğla + üstte fener/slab
                    for (int y = Y + 1; y <= Y + 3; y++) {
                        w.getBlockAt(x, y, z).setType(Material.POLISHED_BLACKSTONE_BRICKS, false);
                    }
                    w.getBlockAt(x, Y + 4, z).setType(
                            ((x + z) & 3) == 0 ? Material.SEA_LANTERN : Material.POLISHED_BLACKSTONE_BRICK_SLAB, false);
                }
            }
        }
        // köşe sütunları
        int[][] pts = {{8, 8}, {-8, 8}, {8, -8}, {-8, -8}};
        for (int[] p : pts) {
            for (int y = Y + 1; y <= Y + 5; y++) {
                w.getBlockAt(p[0], y, p[1]).setType(Material.QUARTZ_PILLAR, false);
            }
            w.getBlockAt(p[0], Y + 6, p[1]).setType(Material.SEA_LANTERN, false);
        }
    }

    private Material floor(double d, int x, int z) {
        if (d <= 2.5) return Material.SEA_LANTERN;
        if (d <= 3.5) return Material.PRISMARINE_BRICKS;
        if (d <= 11.5) return ((x + z) & 1) == 0 ? Material.SMOOTH_QUARTZ : Material.CALCITE;
        return Material.POLISHED_BLACKSTONE_BRICKS;
    }

    // ---------------- koruma ----------------

    private boolean inAfk(World w) {
        return world != null && w.equals(world);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (inAfk(e.getBlock().getWorld()) && !e.getPlayer().hasPermission("atlas.admin")) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (inAfk(e.getBlock().getWorld()) && !e.getPlayer().hasPermission("atlas.admin")) e.setCancelled(true);
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (!inAfk(p.getWorld())) return;
        e.setCancelled(true);
        if (e.getCause() == EntityDamageEvent.DamageCause.VOID) p.teleportAsync(spawn());
    }

    @EventHandler
    public void onFood(FoodLevelChangeEvent e) {
        if (e.getEntity() instanceof Player p && inAfk(p.getWorld())) e.setCancelled(true);
    }
}
