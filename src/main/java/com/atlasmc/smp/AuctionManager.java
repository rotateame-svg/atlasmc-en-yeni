package com.atlasmc.smp;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

public final class AuctionManager {

    public record Listing(long id, UUID seller, String sellerName, ItemStack item, double price, long created) {}

    public enum Sort {
        NEWEST("En yeni"), PRICE_LOW("Fiyat: artan"), PRICE_HIGH("Fiyat: azalan");

        public final String label;

        Sort(String label) { this.label = label; }

        public Sort next() { return values()[(ordinal() + 1) % values().length]; }
    }

    private final AtlasSMP plugin;
    private final EconomyManager eco;
    private final Messages msg;
    private final DataFile data;
    private final Map<Long, Listing> listings = new LinkedHashMap<>();
    private long nextId = 1;

    public AuctionManager(AtlasSMP plugin, EconomyManager eco, Messages msg) {
        this.plugin = plugin;
        this.eco = eco;
        this.msg = msg;
        this.data = plugin.dataFile("auction.yml");
        load();
    }

    private void load() {
        YamlConfiguration y = data.yaml();
        nextId = y.getLong("next-id", 1);
        ConfigurationSection sec = y.getConfigurationSection("listings");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            try {
                ConfigurationSection s = sec.getConfigurationSection(key);
                ItemStack item = ItemStack.deserializeBytes(Base64.getDecoder().decode(s.getString("item", "")));
                long id = Long.parseLong(key);
                listings.put(id, new Listing(id, UUID.fromString(s.getString("seller", "")),
                        s.getString("seller-name", "?"), item, s.getDouble("price"), s.getLong("created")));
            } catch (Exception ex) {
                plugin.getLogger().warning("İlan " + key + " yüklenemedi: " + ex.getMessage());
            }
        }
    }

    private void persist() {
        YamlConfiguration y = data.yaml();
        y.set("next-id", nextId);
        y.set("listings", null);
        for (Listing l : listings.values()) {
            String p = "listings." + l.id();
            y.set(p + ".seller", l.seller().toString());
            y.set(p + ".seller-name", l.sellerName());
            y.set(p + ".price", l.price());
            y.set(p + ".created", l.created());
            y.set(p + ".item", Base64.getEncoder().encodeToString(l.item().serializeAsBytes()));
        }
        data.markDirty();
    }

    private long expireMs() {
        return plugin.getConfig().getLong("auction.expire-hours", 48) * 3_600_000L;
    }

    public boolean isExpired(Listing l) {
        return System.currentTimeMillis() - l.created() > expireMs();
    }

    public long expiresIn(Listing l) {
        return l.created() + expireMs() - System.currentTimeMillis();
    }

    public Listing get(long id) { return listings.get(id); }

    public int countBy(UUID seller) {
        int n = 0;
        for (Listing l : listings.values()) if (l.seller().equals(seller)) n++;
        return n;
    }

    public List<Listing> active(Sort sort) {
        List<Listing> out = listings.values().stream()
                .filter(l -> !isExpired(l))
                .collect(Collectors.toCollection(ArrayList::new));
        switch (sort) {
            case NEWEST -> out.sort(Comparator.comparingLong(Listing::created).reversed());
            case PRICE_LOW -> out.sort(Comparator.comparingDouble(Listing::price));
            case PRICE_HIGH -> out.sort(Comparator.comparingDouble(Listing::price).reversed());
        }
        return out;
    }

    public List<Listing> mine(UUID seller) {
        List<Listing> out = listings.values().stream()
                .filter(l -> l.seller().equals(seller))
                .collect(Collectors.toCollection(ArrayList::new));
        out.sort(Comparator.comparingLong(Listing::created).reversed());
        return out;
    }

    public Listing add(Player seller, ItemStack item, double price) {
        Listing l = new Listing(nextId++, seller.getUniqueId(), seller.getName(), item, price, System.currentTimeMillis());
        listings.put(l.id(), l);
        persist();
        return l;
    }

    public void buy(Player buyer, long id) {
        Listing l = listings.get(id);
        if (l == null || isExpired(l)) { msg.send(buyer, "ah-gone"); return; }
        if (l.seller().equals(buyer.getUniqueId())) { msg.send(buyer, "ah-own"); return; }
        if (!eco.has(buyer.getUniqueId(), l.price())) {
            msg.send(buyer, "not-enough-money", "amount", EconomyManager.format(l.price()));
            return;
        }
        if (!InvUtil.canFit(buyer.getInventory(), l.item())) { msg.send(buyer, "inventory-full"); return; }

        eco.withdraw(buyer.getUniqueId(), l.price());
        double tax = EconomyManager.round(l.price() * plugin.getConfig().getDouble("auction.tax-percent", 5) / 100.0);
        double net = l.price() - tax;
        eco.deposit(l.seller(), net);

        listings.remove(id);
        persist();
        buyer.getInventory().addItem(l.item().clone());

        String desc = InvUtil.describe(l.item());
        msg.send(buyer, "ah-bought", "item", desc, "price", EconomyManager.format(l.price()));
        Player seller = Bukkit.getPlayer(l.seller());
        if (seller != null) {
            msg.send(seller, "ah-sold", "player", buyer.getName(), "item", desc, "amount", EconomyManager.format(net));
        }
    }

    /** Kendi ilanını kaldırır / süresi dolmuş ilanın eşyasını geri alır. */
    public void claim(Player p, long id) {
        Listing l = listings.get(id);
        if (l == null || !l.seller().equals(p.getUniqueId())) { msg.send(p, "ah-gone"); return; }
        if (!InvUtil.canFit(p.getInventory(), l.item())) { msg.send(p, "inventory-full"); return; }
        listings.remove(id);
        persist();
        p.getInventory().addItem(l.item().clone());
        msg.send(p, "ah-cancelled");
    }
}
