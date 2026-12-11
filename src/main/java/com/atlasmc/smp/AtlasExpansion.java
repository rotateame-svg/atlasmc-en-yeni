package com.atlasmc.smp;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

import java.util.Locale;

/**
 * PlaceholderAPI genişletmesi (TAB scoreboard vb. için).
 * %atlas_crystals%            -> 1500
 * %atlas_crystals_formatted%  -> 1,500
 * %atlas_balance%             -> 2500.5
 * %atlas_balance_formatted%   -> $2.5K
 */
public final class AtlasExpansion extends PlaceholderExpansion {

    private final AtlasSMP plugin;
    private final CrystalManager crystals;
    private final EconomyManager eco;

    public AtlasExpansion(AtlasSMP plugin, CrystalManager crystals, EconomyManager eco) {
        this.plugin = plugin;
        this.crystals = crystals;
        this.eco = eco;
    }

    @Override
    public String getIdentifier() { return "atlas"; }

    @Override
    public String getAuthor() { return "Atlas"; }

    @Override
    public String getVersion() { return plugin.getDescription().getVersion(); }

    @Override
    public boolean persist() { return true; }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        if (player == null) return "";
        switch (params.toLowerCase(Locale.ROOT)) {
            case "crystals":
                return String.valueOf(crystals.get(player.getUniqueId()));
            case "crystals_formatted":
                return CrystalManager.format(crystals.get(player.getUniqueId()));
            case "balance":
                return String.valueOf(eco.get(player.getUniqueId()));
            case "balance_formatted":
                return EconomyManager.format(eco.get(player.getUniqueId()));
            default:
                return null;
        }
    }
}
