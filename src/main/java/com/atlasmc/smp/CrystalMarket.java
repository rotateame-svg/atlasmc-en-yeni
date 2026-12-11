package com.atlasmc.smp;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** /kristalmarket: kristalle config.yml'de tanımlı ürünleri satın alma menüsü. */
public final class CrystalMarket implements CommandExecutor, Listener {

    private static final class MarketHolder implements InventoryHolder {
        final Map<Integer, String> slots = new HashMap<>();
        Inventory inv;

        @Override
        public Inventory getInventory() { return inv; }
    }

    private final AtlasSMP plugin;
    private final CrystalManager crystals;
    private final EconomyManager eco;
    private final Messages msg;

    public CrystalMarket(AtlasSMP plugin, CrystalManager crystals, EconomyManager eco, Messages msg) {
        this.plugin = plugin;
        this.crystals = crystals;
        this.eco = eco;
        this.msg = msg;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            msg.send(sender, "players-only");
            return true;
        }
        open(p);
        return true;
    }

    private ConfigurationSection items() {
        return plugin.getConfig().getConfigurationSection("crystal.market.items");
    }

    public void open(Player p) {
        ConfigurationSection items = items();
        if (items == null || items.getKeys(false).isEmpty()) {
            msg.send(p, "market-empty");
            return;
        }
        int rows = Math.max(1, Math.min(6, plugin.getConfig().getInt("crystal.market.rows", 5)));
        int size = rows * 9;
        MarketHolder h = new MarketHolder();
        Inventory inv = Bukkit.createInventory(h, size,
                Text.c(plugin.getConfig().getString("crystal.market.title", "<dark_gray>Kristal Market")));
        h.inv = inv;

        ItemStack filler = InvUtil.button(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < size; i++) inv.setItem(i, filler);

        for (String key : items.getKeys(false)) {
            ConfigurationSection s = items.getConfigurationSection(key);
            if (s == null) continue;
            int slot = s.getInt("slot", -1);
            if (slot < 0 || slot >= size) {
                plugin.getLogger().warning("Kristal market: '" + key + "' için geçersiz slot.");
                continue;
            }
            inv.setItem(slot, display(s, key));
            h.slots.put(slot, key);
        }

        int infoSlot = size - 5;
        if (!h.slots.containsKey(infoSlot)) {
            inv.setItem(infoSlot, InvUtil.button(Material.NETHER_STAR, "<light_purple>Kristalin",
                    "<white>" + CrystalManager.format(crystals.get(p.getUniqueId())) + " <gray>kristal"));
        }
        p.openInventory(inv);
    }

    private ItemStack display(ConfigurationSection s, String key) {
        Material mat = Material.matchMaterial(s.getString("material", "STONE"));
        if (mat == null || !mat.isItem() || mat.isAir()) mat = Material.STONE;
        ItemStack it = new ItemStack(mat);
        int give = s.getInt("give-amount", 0);
        if (give > 1) it.setAmount(Math.min(give, mat.getMaxStackSize()));

        ItemMeta m = it.getItemMeta();
        m.displayName(Text.c(s.getString("name", key)));
        List<Component> lore = new ArrayList<>();
        for (String line : s.getStringList("lore")) lore.add(Text.c(line));
        if (!lore.isEmpty()) lore.add(Component.empty());
        lore.add(Text.c("<gray>Fiyat: <light_purple>" + CrystalManager.format(s.getLong("price")) + " kristal"));
        lore.add(Text.c("<yellow>Tıkla: satın al"));
        m.lore(lore);
        it.setItemMeta(m);
        return it;
    }

    private void buy(Player p, String key) {
        ConfigurationSection items = items();
        ConfigurationSection s = items == null ? null : items.getConfigurationSection(key);
        if (s == null) return;
        long price = s.getLong("price");
        if (price <= 0) return;

        Material mat = Material.matchMaterial(s.getString("material", ""));
        int give = s.getInt("give-amount", 0);
        boolean giveItems = give > 0 && mat != null && mat.isItem() && !mat.isAir();
        UUID id = p.getUniqueId();

        if (!crystals.has(id, price)) {
            msg.send(p, "not-enough-crystals", "amount", CrystalManager.format(price));
            return;
        }
        if (giveItems && !InvUtil.canFitAmount(p.getInventory(), mat, give)) {
            msg.send(p, "inventory-full");
            return;
        }

        crystals.take(id, price);

        if (giveItems) {
            int left = give;
            while (left > 0) {
                int stack = Math.min(left, mat.getMaxStackSize());
                p.getInventory().addItem(new ItemStack(mat, stack));
                left -= stack;
            }
        }
        double money = s.getDouble("money", 0);
        if (money > 0) eco.deposit(id, money);
        for (String cmd : s.getStringList("commands")) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("{player}", p.getName()));
        }
        msg.send(p, "market-bought", "item", s.getString("name", key), "price", CrystalManager.format(price));
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder(false) instanceof MarketHolder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() == null || e.getClickedInventory() != top) return;

        String key = h.slots.get(e.getSlot());
        if (key == null) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            buy(p, key);
            open(p); // bakiye yenilensin
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof MarketHolder) e.setCancelled(true);
    }
}
