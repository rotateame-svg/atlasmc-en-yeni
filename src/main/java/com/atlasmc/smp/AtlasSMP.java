package com.atlasmc.smp;

import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

public final class AtlasSMP extends JavaPlugin {

    private final List<DataFile> files = new ArrayList<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();

        Messages messages = new Messages(this);
        LocationStore locations = new LocationStore(this);
        EconomyManager economy = new EconomyManager(this);
        TeleportService teleports = new TeleportService(this, messages, locations);

        // AFK dünyası + arena (boş dünya, otomatik kurulur)
        AfkWorld afkWorld = new AfkWorld(this, locations);
        afkWorld.setup();
        EssentialsHook essentials = EssentialsHook.tryCreate(this);

        AuctionManager auctionManager = new AuctionManager(this, economy, messages);
        AuctionHouse auctionHouse = new AuctionHouse(this, auctionManager, messages);
        OrderManager orderManager = new OrderManager(this, economy, messages);
        OrderMenu orderMenu = new OrderMenu(this, orderManager, economy, messages);
        CrystalManager crystals = new CrystalManager(this);
        CrystalCommands crystalCommands = new CrystalCommands(crystals, economy, messages);
        CrystalMarket crystalMarket = new CrystalMarket(this, crystals, economy, messages);
        AfkManager afk = new AfkManager(this, locations, teleports, economy, crystals, essentials, messages);
        EconomyCommands economyCommands = new EconomyCommands(economy, messages);
        TeleportCommands teleportCommands = new TeleportCommands(this, teleports, locations, messages);

        register("ah", auctionHouse);
        register("order", orderMenu);
        register("afk", afk);
        register("kristal", crystalCommands);
        register("kristalmarket", crystalMarket);
        for (String c : new String[]{"balance", "pay", "baltop"}) register(c, economyCommands);
        for (String c : new String[]{"spawn", "setspawn", "rtp", "tpa", "tpaccept", "tpdeny", "home", "sethome", "delhome"}) {
            register(c, teleportCommands);
        }

        if (essentials != null) {
            essentials.onAutoAfk(afk::autoSend);
            // Essentials de /afk tanımlıyor; bizimki kazansın (Essentials'ınki /eafk olarak kalır)
            if (getConfig().getBoolean("afk.override-essentials-command", true)) {
                PluginCommand ours = getCommand("afk");
                if (ours != null) getServer().getCommandMap().getKnownCommands().put("afk", ours);
            }
            getLogger().info("Essentials bulundu, AFK entegrasyonu aktif.");
        }

        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            hookPlaceholderApi(crystals, economy);
        }

        getServer().getPluginManager().registerEvents(economy, this);
        getServer().getPluginManager().registerEvents(auctionHouse, this);
        getServer().getPluginManager().registerEvents(orderMenu, this);
        getServer().getPluginManager().registerEvents(afk, this);
        getServer().getPluginManager().registerEvents(afkWorld, this);
        getServer().getPluginManager().registerEvents(crystalMarket, this);

        // Verileri 30 saniyede bir diske yaz (sadece değişenleri)
        getServer().getScheduler().runTaskTimer(this, this::flushAll, 600L, 600L);
        getLogger().info("AtlasSMP aktif.");
    }

    @Override
    public void onDisable() {
        for (DataFile f : files) f.flushNow();
    }

    /** Veri dosyası oluşturur ve otomatik kaydedilecekler listesine ekler. */
    public DataFile dataFile(String name) {
        DataFile f = new DataFile(this, name);
        files.add(f);
        return f;
    }

    private void hookPlaceholderApi(CrystalManager crystals, EconomyManager economy) {
        new AtlasExpansion(this, crystals, economy).register();
        getLogger().info("PlaceholderAPI bulundu: %atlas_crystals% ve diğer placeholder'lar aktif.");
    }

    private void flushAll() {
        for (DataFile f : files) f.flushAsync();
    }

    private void register(String name, CommandExecutor executor) {
        PluginCommand cmd = getCommand(name);
        if (cmd == null) {
            getLogger().warning("plugin.yml içinde komut yok: " + name);
            return;
        }
        cmd.setExecutor(executor);
        if (executor instanceof TabCompleter tc) cmd.setTabCompleter(tc);
    }
}
