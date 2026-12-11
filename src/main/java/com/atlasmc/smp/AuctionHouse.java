package com.atlasmc.smp;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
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

/** /ah menüsü, /ah sell komutu ve tıklama yönetimi. */
public final class AuctionHouse implements CommandExecutor, TabCompleter, Listener {

    private static final class AhHolder implements InventoryHolder {
        final boolean mine;
        final int page;
        final AuctionManager.Sort sort;
        final Map<Integer, Long> slots = new HashMap<>();
        Inventory inv;

        AhHolder(boolean mine, int page, AuctionManager.Sort sort) {
            this.mine = mine;
            this.page = page;
            this.sort = sort;
        }

        @Override
        public Inventory getInventory() { return inv; }
    }

    private static final class ConfirmHolder implements InventoryHolder {
        final long id;
        Inventory inv;

        ConfirmHolder(long id) { this.id = id; }

        @Override
        public Inventory getInventory() { return inv; }
    }

    private final AtlasSMP plugin;
    private final AuctionManager am;
    private final Messages msg;

    public AuctionHouse(AtlasSMP plugin, AuctionManager am, Messages msg) {
        this.plugin = plugin;
        this.am = am;
        this.msg = msg;
    }

    // ---------------- komut ----------------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            msg.send(sender, "players-only");
            return true;
        }
        if (args.length == 0) {
            open(p, false, 0, AuctionManager.Sort.NEWEST);
            return true;
        }
        if (args[0].equalsIgnoreCase("sell")) {
            sell(p, args);
            return true;
        }
        msg.send(p, "ah-usage");
        return true;
    }

    private void sell(Player p, String[] args) {
        if (args.length < 2) { msg.send(p, "ah-usage"); return; }
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) { msg.send(p, "ah-no-item"); return; }

        double price = EconomyManager.parse(args[1]);
        if (price < 0) { msg.send(p, "invalid-amount"); return; }
        double min = plugin.getConfig().getDouble("auction.min-price", 1);
        double max = plugin.getConfig().getDouble("auction.max-price", 1e12);
        if (price < min || price > max) {
            msg.send(p, "ah-price-range", "min", EconomyManager.format(min), "max", EconomyManager.format(max));
            return;
        }
        int maxListings = plugin.getConfig().getInt("auction.max-listings", 10);
        if (!p.hasPermission("atlas.bypass.limit") && am.countBy(p.getUniqueId()) >= maxListings) {
            msg.send(p, "ah-limit", "max", maxListings);
            return;
        }

        ItemStack copy = hand.clone();
        p.getInventory().setItemInMainHand(null);
        am.add(p, copy, price);
        msg.send(p, "ah-listed", "item", InvUtil.describe(copy), "price", EconomyManager.format(price));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1 && "sell".startsWith(args[0].toLowerCase())) return List.of("sell");
        return List.of();
    }

    // ---------------- menüler ----------------

    public void open(Player p, boolean mine, int page, AuctionManager.Sort sort) {
        List<AuctionManager.Listing> list = mine ? am.mine(p.getUniqueId()) : am.active(sort);
        int pages = Math.max(1, (list.size() + 44) / 45);
        int pg = Math.max(0, Math.min(page, pages - 1));

        AhHolder h = new AhHolder(mine, pg, sort);
        Inventory inv = Bukkit.createInventory(h, 54, Text.c(mine ? "<dark_gray>İlanların" : "<dark_gray>Açık Artırma"));
        h.inv = inv;

        for (int i = 0; i < 45; i++) {
            int idx = pg * 45 + i;
            if (idx >= list.size()) break;
            AuctionManager.Listing l = list.get(idx);
            inv.setItem(i, display(l, mine));
            h.slots.put(i, l.id());
        }

        ItemStack filler = InvUtil.button(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 45; i < 54; i++) inv.setItem(i, filler);
        if (pg > 0) inv.setItem(45, InvUtil.button(Material.ARROW, "<yellow>◀ Önceki sayfa"));
        if (pg < pages - 1) inv.setItem(53, InvUtil.button(Material.ARROW, "<yellow>Sonraki sayfa ▶"));
        inv.setItem(51, InvUtil.button(Material.PAPER, "<gray>Sayfa <white>" + (pg + 1) + "/" + pages));

        // alt sıradaki tabela: satış rehberi
        double tax = plugin.getConfig().getDouble("auction.tax-percent", 5);
        String taxStr = tax == Math.floor(tax) ? String.valueOf((long) tax) : String.valueOf(tax);
        inv.setItem(48, InvUtil.button(Material.OAK_SIGN, "<gold>Nasıl satış yaparım?",
                "<gray>Elindeki eşyayı satmak için:",
                "<white>/ah sell [fiyat]",
                "<gray>Örnek: <white>/ah sell 2.5k",
                " ",
                "<gray>Vergi: <white>%" + taxStr,
                "<gray>Maks. ilan: <white>" + plugin.getConfig().getInt("auction.max-listings", 10),
                "<gray>İlan süresi: <white>" + plugin.getConfig().getLong("auction.expire-hours", 48) + " saat",
                " ",
                "<yellow>Tıkla: komutu göster"));
        if (mine) {
            inv.setItem(49, InvUtil.button(Material.OAK_DOOR, "<yellow>Geri", "<gray>Açık artırmaya dön"));
        } else {
            inv.setItem(49, InvUtil.button(Material.CHEST, "<gold>İlanların", "<gray>Satıştaki eşyalarını yönet"));
            inv.setItem(47, InvUtil.button(Material.HOPPER, "<aqua>Sıralama: <white>" + sort.label, "<gray>Değiştirmek için tıkla"));
        }
        p.openInventory(inv);
    }

    private void openConfirm(Player p, long id) {
        AuctionManager.Listing l = am.get(id);
        if (l == null || am.isExpired(l)) { msg.send(p, "ah-gone"); return; }
        ConfirmHolder h = new ConfirmHolder(id);
        Inventory inv = Bukkit.createInventory(h, 27, Text.c("<dark_gray>Satın almayı onayla"));
        h.inv = inv;
        ItemStack filler = InvUtil.button(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 27; i++) inv.setItem(i, filler);
        inv.setItem(11, InvUtil.button(Material.LIME_CONCRETE, "<green>Onayla", "<gray>Fiyat: <green>" + EconomyManager.format(l.price())));
        inv.setItem(13, display(l, false));
        inv.setItem(15, InvUtil.button(Material.RED_CONCRETE, "<red>İptal"));
        p.openInventory(inv);
    }

    private ItemStack display(AuctionManager.Listing l, boolean mine) {
        ItemStack it = l.item().clone();
        ItemMeta m = it.getItemMeta();
        List<Component> lore = new ArrayList<>();
        if (m.lore() != null) lore.addAll(m.lore());
        lore.add(Component.empty());
        lore.add(Text.c("<gray>Fiyat: <green>" + EconomyManager.format(l.price())));
        lore.add(Text.c("<gray>Satıcı: <white>" + l.sellerName()));
        lore.add(Text.c(am.isExpired(l) ? "<red>Süresi doldu" : "<gray>Kalan süre: <white>" + InvUtil.duration(am.expiresIn(l))));
        lore.add(Component.empty());
        lore.add(Text.c(mine ? "<yellow>Tıkla: ilanı kaldır / eşyayı geri al" : "<yellow>Tıkla: satın al"));
        m.lore(lore);
        it.setItemMeta(m);
        return it;
    }

    // ---------------- tıklama ----------------

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        InventoryHolder holder = top.getHolder(false);
        if (!(holder instanceof AhHolder) && !(holder instanceof ConfirmHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() == null || e.getClickedInventory() != top) return;

        int slot = e.getSlot();
        if (holder instanceof AhHolder h) {
            handleMenu(p, h, slot, e.getCurrentItem());
        } else if (holder instanceof ConfirmHolder c) {
            handleConfirm(p, c, slot);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        InventoryHolder holder = e.getView().getTopInventory().getHolder(false);
        if (holder instanceof AhHolder || holder instanceof ConfirmHolder) e.setCancelled(true);
    }

    private void handleMenu(Player p, AhHolder h, int slot, ItemStack clicked) {
        Long id = h.slots.get(slot);
        if (id != null) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (h.mine) {
                    am.claim(p, id);
                    open(p, true, h.page, h.sort);
                } else {
                    openConfirm(p, id);
                }
            });
            return;
        }
        boolean arrow = clicked != null && clicked.getType() == Material.ARROW;
        Bukkit.getScheduler().runTask(plugin, () -> {
            switch (slot) {
                case 45 -> { if (arrow) open(p, h.mine, h.page - 1, h.sort); }
                case 53 -> { if (arrow) open(p, h.mine, h.page + 1, h.sort); }
                case 48 -> { p.closeInventory(); msg.send(p, "ah-usage"); }
                case 49 -> open(p, !h.mine, 0, h.sort);
                case 47 -> { if (!h.mine) open(p, false, 0, h.sort.next()); }
                default -> { }
            }
        });
    }

    private void handleConfirm(Player p, ConfirmHolder c, int slot) {
        if (slot != 11 && slot != 15) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (slot == 11) am.buy(p, c.id);
            open(p, false, 0, AuctionManager.Sort.NEWEST);
        });
    }
}
