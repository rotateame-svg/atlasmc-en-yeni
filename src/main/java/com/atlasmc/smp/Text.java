package com.atlasmc.smp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;

public final class Text {
    private static final MiniMessage MM = MiniMessage.miniMessage();

    private Text() {}

    /** Eşya adı / lore / başlık için (italik kapalı). */
    public static Component c(String mini) {
        return MM.deserialize("<!italic>" + mini);
    }

    public static Component raw(String mini) {
        return MM.deserialize(mini);
    }

    /** Oyuncudan gelen metni MiniMessage'a koymadan önce kaçır. */
    public static String escape(String s) {
        return MM.escapeTags(s);
    }
}
