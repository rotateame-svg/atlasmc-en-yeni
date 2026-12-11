package com.atlasmc.smp;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.function.Consumer;

/** EssentialsX ile yumuşak bağlantı. Reflection kullanır, derleme bağımlılığı gerektirmez. */
public final class EssentialsHook {

    private final AtlasSMP plugin;
    private final Plugin essentials;
    private boolean warned;

    private EssentialsHook(AtlasSMP plugin, Plugin essentials) {
        this.plugin = plugin;
        this.essentials = essentials;
    }

    /** Essentials yüklü ve aktifse hook döner, yoksa null. */
    public static EssentialsHook tryCreate(AtlasSMP plugin) {
        Plugin e = plugin.getServer().getPluginManager().getPlugin("Essentials");
        return (e != null && e.isEnabled()) ? new EssentialsHook(plugin, e) : null;
    }

    /** Oyuncunun Essentials AFK durumunu ayarlar. */
    public void setAfk(Player p, boolean afk) {
        try {
            Object user = essentials.getClass().getMethod("getUser", Player.class).invoke(essentials, p);
            if (user == null) return;
            user.getClass().getMethod("setAfk", boolean.class).invoke(user, afk);
        } catch (Exception ex) {
            if (!warned) {
                warned = true;
                plugin.getLogger().warning("Essentials AFK durumu ayarlanamadı: " + ex);
            }
        }
    }

    /** Essentials bir oyuncuyu AFK yaptığında (boşta kalma vb.) handler'ı çağırır. */
    @SuppressWarnings("unchecked")
    public void onAutoAfk(Consumer<Player> handler) {
        try {
            Class<? extends Event> cls = (Class<? extends Event>) essentials.getClass().getClassLoader()
                    .loadClass("net.ess3.api.events.AfkStatusChangeEvent");
            Method getAffected = cls.getMethod("getAffected");
            Method getValue = cls.getMethod("getValue");
            plugin.getServer().getPluginManager().registerEvent(cls, new Listener() {}, EventPriority.MONITOR,
                    (listener, event) -> {
                        try {
                            if (!cls.isInstance(event)) return;
                            if (!Boolean.TRUE.equals(getValue.invoke(event))) return;
                            Object affected = getAffected.invoke(event);
                            Object base = affected.getClass().getMethod("getBase").invoke(affected);
                            if (base instanceof Player p) {
                                plugin.getServer().getScheduler().runTask(plugin, () -> handler.accept(p));
                            }
                        } catch (Exception ex) {
                            if (!warned) {
                                warned = true;
                                plugin.getLogger().warning("Essentials AFK olayı okunamadı: " + ex);
                            }
                        }
                    }, plugin);
        } catch (ReflectiveOperationException ex) {
            plugin.getLogger().warning("Essentials AFK olayına bağlanılamadı: " + ex);
        }
    }
}
