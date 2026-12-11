package com.atlasmc.smp;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Basit YAML veri dosyası: değişince "dirty" işaretlenir, periyodik olarak async yazılır. */
public final class DataFile {

    private final AtlasSMP plugin;
    private final File file;
    private final YamlConfiguration yaml;
    private boolean dirty;
    private long seq;
    private long written;

    public DataFile(AtlasSMP plugin, String name) {
        this.plugin = plugin;
        plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), name);
        this.yaml = YamlConfiguration.loadConfiguration(file);
    }

    public YamlConfiguration yaml() {
        return yaml;
    }

    public void markDirty() {
        dirty = true;
    }

    /** Ana thread'de çağrılır; serileştirme anlık, disk yazımı async. */
    public void flushAsync() {
        if (!dirty) return;
        dirty = false;
        final long s = ++seq;
        final String data = yaml.saveToString();
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> write(data, s));
    }

    public void flushNow() {
        if (!dirty) return;
        dirty = false;
        write(yaml.saveToString(), ++seq);
    }

    private synchronized void write(String data, long s) {
        if (s <= written) return; // eski veri yeni veriyi ezmesin
        written = s;
        try {
            Files.writeString(file.toPath(), data, StandardCharsets.UTF_8);
        } catch (IOException e) {
            plugin.getLogger().severe(file.getName() + " yazılamadı: " + e.getMessage());
        }
    }
}
