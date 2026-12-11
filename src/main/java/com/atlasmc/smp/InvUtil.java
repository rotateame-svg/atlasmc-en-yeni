package com.atlasmc.smp;

import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Arrays;
import java.util.Locale;

public final class InvUtil {
    private InvUtil() {}

    /** Envantere bu stack sığar mı? */
    public static boolean canFit(Inventory inv, ItemStack stack) {
        int remaining = stack.getAmount();
        for (ItemStack s : inv.getStorageContents()) {
            if (s == null || s.getType().isAir()) {
                remaining -= stack.getMaxStackSize();
            } else if (s.isSimilar(stack)) {
                remaining -= Math.max(0, s.getMaxStackSize() - s.getAmount());
            }
            if (remaining <= 0) return true;
        }
        return false;
    }

    /** Envantere bu malzemeden toplam "amount" adet sığar mı? */
    public static boolean canFitAmount(Inventory inv, Material mat, int amount) {
        ItemStack probe = new ItemStack(mat);
        int max = mat.getMaxStackSize();
        int space = 0;
        for (ItemStack s : inv.getStorageContents()) {
            if (s == null || s.getType().isAir()) space += max;
            else if (s.isSimilar(probe)) space += Math.max(0, max - s.getAmount());
            if (space >= amount) return true;
        }
        return false;
    }

    public static String pretty(Material m) {
        String[] parts = m.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }

    public static String describe(ItemStack it) {
        return it.getAmount() + "x " + pretty(it.getType());
    }

    public static String duration(long ms) {
        long total = Math.max(0, ms / 60000);
        long d = total / 1440;
        long h = (total % 1440) / 60;
        long m = total % 60;
        if (d > 0) return d + "g " + h + "sa";
        if (h > 0) return h + "sa " + m + "dk";
        return m + "dk";
    }

    public static ItemStack button(Material mat, String name, String... lore) {
        ItemStack it = new ItemStack(mat);
        ItemMeta m = it.getItemMeta();
        m.displayName(Text.c(name));
        if (lore.length > 0) m.lore(Arrays.stream(lore).map(Text::c).toList());
        it.setItemMeta(m);
        return it;
    }
}
