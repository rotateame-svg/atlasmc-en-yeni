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
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** /order menüsü ve komutları. */
public final class OrderMenu implements CommandExecutor, TabCompleter, Listener {

    private static final class OrderHolder implements InventoryHolder {
        final boolean mine;
        final int page;
        final Map<Integer, Long> slots = new HashMap<>();
        Inventory inv;

        OrderHolder(boolean mine, int page) {
            this.mine = mine;
            this.page = page;
        }

        @Override
        public Inventory getInventory() { return inv; }
    }

    private final AtlasSMP plugin;
    private final OrderManager om;
    private final EconomyManager eco;
    private final Messages msg;

    public OrderMenu(AtlasSMP plugin, OrderManager om, EconomyManager eco, Messages msg) {
        this.plugin = plugin;
        this.om = om;
        this.eco = eco;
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
            open(p, false, 0);
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "mine" -> open(p, true, 0);
            case "create" -> create(p, args);
            default -> msg.send(p, "order-usage");
        }
        return true;
    }

    private void create(Player p, String[] args) {
        if (args.length < 4) { msg.send(p, "order-usage"); return; }

        Material mat = Material.matchMaterial(args[1]);
        if (mat == null || !mat.isItem() || mat.isAir()) {
            msg.send(p, "invalid-item", "item", Text.escape(args[1]));
            return;
        }

        int maxAmount = plugin.getConfig().getInt("orders.max-amount", 10000);
        int amount;
        try {
            amount = Integer.parseInt(args[2]);
        } catch (NumberFormatException e) {
            msg.send(p, "invalid-number");
            return;
        }
        if (amount < 1 || amount > maxAmount) {
            msg.send(p, "order-amount-range", "max", maxAmount);
            return;
        }

        double price = EconomyManager.parse(args[3]);
        if (price < 0) { msg.send(p, "invalid-amount"); return; }
        double minPrice = plugin.getConfig().getDouble("orders.min-price-per-item", 0.01);
        if (price < minPrice) {
            msg.send(p, "order-price-low", "min", EconomyManager.format(minPrice));
            return;
        }

        int maxOrders = plugin.getConfig().getInt("orders.max-orders", 5);
        if (!p.hasPermission("atlas.bypass.limit") && om.countBy(p.getUniqueId()) >= maxOrders) {
            msg.send(p, "order-limit", "max", maxOrders);
            return;
        }

        double total = EconomyManager.round(amount * price);
        if (!eco.withdraw(p.getUniqueId(), total)) {
            msg.send(p, "not-enough-money", "amount", EconomyManager.format(total));
            return;
        }
        om.create(p, mat, amount, price);
        msg.send(p, "order-created", "amount", amount, "item", InvUtil.pretty(mat),
                "price", EconomyManager.format(price), "total", EconomyManager.format(total));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return List.of("create", "mine").stream().filter(s -> s.startsWith(prefix)).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("create")) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (Material m : Material.values()) {
                if (!m.isItem() || m.isAir()) continue;
                String n = m.name().toLowerCase(Locale.ROOT);
                if (n.startsWith(prefix)) out.add(n);
                if (out.size() >= 30) break;
            }
            return out;
        }
        return List.of();
    }

    // ---------------- menü ----------------

    public void open(Player p, boolean mine, int page) {
        UUID id = p.getUniqueId();
        List<OrderManager.Order> list = mine ? om.mine(id) : om.open();
        int pages = Math.max(1, (list.size() + 44) / 45);
        int pg = Math.max(0, Math.min(page, pages - 1));

        OrderHolder h = new OrderHolder(mine, pg);
        Inventory inv = Bukkit.createInventory(h, 54, Text.c(mine ? "<dark_gray>Siparişlerin" : "<dark_gray>Siparişler"));
        h.inv = inv;

        for (int i = 0; i < 45; i++) {
            int idx = pg * 45 + i;
            if (idx >= list.size()) break;
            OrderManager.Order o = list.get(idx);
            inv.setItem(i, display(o, mine));
            h.slots.put(i, o.id);
        }

        ItemStack filler = InvUtil.button(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 45; i < 54; i++) inv.setItem(i, filler);
        if (pg > 0) inv.setItem(45, InvUtil.button(Material.ARROW, "<yellow>◀ Önceki sayfa"));
        if (pg < pages - 1) inv.setItem(53, InvUtil.button(Material.ARROW, "<yellow>Sonraki sayfa ▶"));
        inv.setItem(51, InvUtil.button(Material.PAPER, "<gray>Sayfa <white>" + (pg + 1) + "/" + pages));
        if (mine) {
            inv.setItem(49, InvUtil.button(Material.OAK_DOOR, "<yellow>Geri", "<gray>Tüm siparişlere dön"));
        } else {
            inv.setItem(49, InvUtil.button(Material.CHEST, "<gold>Siparişlerin", "<gray>Teslim al / iptal et"));
            inv.setItem(47, InvUtil.button(Material.WRITABLE_BOOK, "<aqua>Sipariş oluştur",
                    "<gray>/order create [eşya] [miktar] [adet-fiyatı]"));
        }
        p.openInventory(inv);
    }

    private ItemStack display(OrderManager.Order o, boolean mine) {
        ItemStack it = new ItemStack(o.material);
        it.setAmount(Math.max(1, Math.min(o.remaining(), o.material.getMaxStackSize())));
        ItemMeta m = it.getItemMeta();
        List<Component> lore = new ArrayList<>();
        if (mine) {
            lore.add(Text.c("<gray>Adet fiyatı: <green>" + EconomyManager.format(o.price)));
            lore.add(Text.c("<gray>Teslim edilen: <white>" + o.delivered + " / " + o.amount));
            lore.add(Text.c("<gray>Alınmayı bekleyen: <white>" + o.collectable()));
            lore.add(Component.empty());
            lore.add(Text.c("<yellow>Sol tık: eşyaları teslim al"));
            if (o.remaining() > 0) {
                lore.add(Text.c("<red>Sağ tık: iptal et <gray>(iade " + EconomyManager.format(o.remaining() * o.price) + ")"));
            }
        } else {
            lore.add(Text.c("<gray>Sipariş veren: <white>" + o.ownerName));
            lore.add(Text.c("<gray>Adet fiyatı: <green>" + EconomyManager.format(o.price)));
            lore.add(Text.c("<gray>Kalan: <white>" + o.remaining() + " / " + o.amount));
            lore.add(Component.empty());
            lore.add(Text.c("<yellow>Tıkla: envanterindekileri teslim et"));
        }
        m.lore(lore);
        it.setItemMeta(m);
        return it;
    }

    // ---------------- tıklama ----------------

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder(false) instanceof OrderHolder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() == null || e.getClickedInventory() != top) return;

        int slot = e.getSlot();
        boolean left = e.isLeftClick();
        boolean right = e.isRightClick();
        boolean arrow = e.getCurrentItem() != null && e.getCurrentItem().getType() == Material.ARROW;

        Bukkit.getScheduler().runTask(plugin, () -> {
            Long id = h.slots.get(slot);
            if (id != null) {
                if (h.mine) {
                    if (left) om.collect(p, id);
                    else if (right) om.cancel(p, id);
                } else {
                    om.fulfill(p, id);
                }
                open(p, h.mine, h.page);
                return;
            }
            switch (slot) {
                case 45 -> { if (arrow) open(p, h.mine, h.page - 1); }
                case 53 -> { if (arrow) open(p, h.mine, h.page + 1); }
                case 49 -> open(p, !h.mine, 0);
                default -> { }
            }
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof OrderHolder) e.setCancelled(true);
    }
}
