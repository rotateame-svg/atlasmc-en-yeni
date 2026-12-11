package com.atlasmc.smp;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Alım siparişleri: oyuncu "X eşyasından N adet, adet fiyatı Y" siparişi verir, parası
 * baştan kesilir (emanet). Başkaları teslim eder ve parayı alır; sipariş sahibi eşyaları teslim alır.
 */
public final class OrderManager {

    public static final class Order {
        public final long id;
        public final UUID owner;
        public final String ownerName;
        public final Material material;
        public final double price;
        public final long created;
        public int amount;
        public int delivered;
        public int collected;

        Order(long id, UUID owner, String ownerName, Material material, double price, long created) {
            this.id = id;
            this.owner = owner;
            this.ownerName = ownerName;
            this.material = material;
            this.price = price;
            this.created = created;
        }

        public int remaining() { return amount - delivered; }

        public int collectable() { return delivered - collected; }
    }

    private final AtlasSMP plugin;
    private final EconomyManager eco;
    private final Messages msg;
    private final DataFile data;
    private final Map<Long, Order> orders = new LinkedHashMap<>();
    private long nextId = 1;

    public OrderManager(AtlasSMP plugin, EconomyManager eco, Messages msg) {
        this.plugin = plugin;
        this.eco = eco;
        this.msg = msg;
        this.data = plugin.dataFile("orders.yml");
        load();
    }

    private void load() {
        YamlConfiguration y = data.yaml();
        nextId = y.getLong("next-id", 1);
        ConfigurationSection sec = y.getConfigurationSection("orders");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            try {
                ConfigurationSection s = sec.getConfigurationSection(key);
                Material mat = Material.valueOf(s.getString("material", ""));
                long id = Long.parseLong(key);
                Order o = new Order(id, UUID.fromString(s.getString("owner", "")), s.getString("owner-name", "?"),
                        mat, s.getDouble("price"), s.getLong("created"));
                o.amount = s.getInt("amount");
                o.delivered = s.getInt("delivered");
                o.collected = s.getInt("collected");
                orders.put(id, o);
            } catch (Exception ex) {
                plugin.getLogger().warning("Sipariş " + key + " yüklenemedi: " + ex.getMessage());
            }
        }
    }

    private void persist() {
        YamlConfiguration y = data.yaml();
        y.set("next-id", nextId);
        y.set("orders", null);
        for (Order o : orders.values()) {
            String p = "orders." + o.id;
            y.set(p + ".owner", o.owner.toString());
            y.set(p + ".owner-name", o.ownerName);
            y.set(p + ".material", o.material.name());
            y.set(p + ".price", o.price);
            y.set(p + ".created", o.created);
            y.set(p + ".amount", o.amount);
            y.set(p + ".delivered", o.delivered);
            y.set(p + ".collected", o.collected);
        }
        data.markDirty();
    }

    public Order get(long id) { return orders.get(id); }

    public int countBy(UUID owner) {
        int n = 0;
        for (Order o : orders.values()) if (o.owner.equals(owner)) n++;
        return n;
    }

    /** Teslim bekleyen siparişler: en yüksek adet fiyatı en üstte. */
    public List<Order> open() {
        List<Order> out = orders.values().stream()
                .filter(o -> o.remaining() > 0)
                .collect(Collectors.toCollection(ArrayList::new));
        out.sort(Comparator.comparingDouble((Order o) -> o.price).reversed()
                .thenComparingLong(o -> o.created));
        return out;
    }

    public List<Order> mine(UUID owner) {
        List<Order> out = orders.values().stream()
                .filter(o -> o.owner.equals(owner))
                .collect(Collectors.toCollection(ArrayList::new));
        out.sort(Comparator.comparingLong((Order o) -> o.created).reversed());
        return out;
    }

    /** Parayı komut tarafı çekmiş olmalı; burada sadece siparişi kaydeder. */
    public Order create(Player owner, Material mat, int amount, double price) {
        Order o = new Order(nextId++, owner.getUniqueId(), owner.getName(), mat, price, System.currentTimeMillis());
        o.amount = amount;
        orders.put(o.id, o);
        persist();
        return o;
    }

    /** Oyuncunun envanterindeki düz (isimsiz/büyüsüz) eşyaları siparişe teslim eder. */
    public void fulfill(Player seller, long id) {
        Order o = orders.get(id);
        if (o == null || o.remaining() <= 0) { msg.send(seller, "order-gone"); return; }
        if (o.owner.equals(seller.getUniqueId())) { msg.send(seller, "order-own"); return; }

        PlayerInventory inv = seller.getInventory();
        ItemStack[] contents = inv.getStorageContents();
        int need = o.remaining();
        int taken = 0;
        for (int i = 0; i < contents.length && taken < need; i++) {
            ItemStack s = contents[i];
            if (s == null || s.getType() != o.material || s.hasItemMeta()) continue;
            int take = Math.min(s.getAmount(), need - taken);
            taken += take;
            if (take >= s.getAmount()) contents[i] = null;
            else s.setAmount(s.getAmount() - take);
        }
        if (taken == 0) { msg.send(seller, "order-nothing"); return; }
        inv.setStorageContents(contents);

        double pay = EconomyManager.round(taken * o.price);
        eco.deposit(seller.getUniqueId(), pay);
        o.delivered += taken;
        persist();

        String item = InvUtil.pretty(o.material);
        msg.send(seller, "order-fulfilled-self", "amount", taken, "item", item, "money", EconomyManager.format(pay));
        Player owner = Bukkit.getPlayer(o.owner);
        if (owner != null) {
            msg.send(owner, "order-fulfilled-owner", "player", seller.getName(), "amount", taken, "item", item);
        }
    }

    /** Teslim edilmiş eşyaları sipariş sahibine verir (sığdığı kadar). */
    public void collect(Player p, long id) {
        Order o = orders.get(id);
        if (o == null || !o.owner.equals(p.getUniqueId())) { msg.send(p, "order-gone"); return; }
        int avail = o.collectable();
        if (avail <= 0) { msg.send(p, "order-collect-none"); return; }

        int given = 0;
        while (given < avail) {
            int stack = Math.min(avail - given, o.material.getMaxStackSize());
            ItemStack is = new ItemStack(o.material, stack);
            if (!InvUtil.canFit(p.getInventory(), is)) break;
            p.getInventory().addItem(is);
            given += stack;
        }
        if (given == 0) { msg.send(p, "inventory-full"); return; }
        o.collected += given;
        if (o.remaining() == 0 && o.collected >= o.delivered) orders.remove(o.id);
        persist();
        msg.send(p, "order-collected", "amount", given, "item", InvUtil.pretty(o.material));
    }

    /** Kalan kısmı iptal eder, emanetteki parayı iade eder. */
    public void cancel(Player p, long id) {
        Order o = orders.get(id);
        if (o == null || !o.owner.equals(p.getUniqueId())) { msg.send(p, "order-gone"); return; }
        if (o.remaining() <= 0) { msg.send(p, "order-complete"); return; }
        double refund = EconomyManager.round(o.remaining() * o.price);
        eco.deposit(p.getUniqueId(), refund);
        o.amount = o.delivered;
        if (o.collected >= o.delivered) orders.remove(o.id);
        persist();
        msg.send(p, "order-cancelled", "amount", EconomyManager.format(refund));
    }
}
