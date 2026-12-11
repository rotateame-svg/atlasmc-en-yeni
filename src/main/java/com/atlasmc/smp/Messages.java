package com.atlasmc.smp;

import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;

public final class Messages {
    private final AtlasSMP plugin;

    public Messages(AtlasSMP plugin) {
        this.plugin = plugin;
    }

    /** send(sender, "anahtar", "yer1", deger1, "yer2", deger2 ...) */
    public void send(CommandSender to, String key, Object... kv) {
        to.sendMessage(build(key, kv));
    }

    public Component build(String key, Object... kv) {
        String raw = plugin.getConfig().getString("messages." + key, "<red>" + key);
        for (int i = 0; i + 1 < kv.length; i += 2) {
            raw = raw.replace("{" + kv[i] + "}", String.valueOf(kv[i + 1]));
        }
        return Text.raw(plugin.getConfig().getString("messages.prefix", "") + raw);
    }
}
