package ro.mayacraft.client.desk;

import net.minecraft.client.gui.Font;

final class PanelTexts {
    private PanelTexts() {}

    /** Taie inceputul textului, nu sfarsitul. */
    static String end(Font font, String s, int width) {
        String clean = s.replaceAll("[\\p{Cntrl}\\p{Cf}\u00a7]", "");
        return font.width(clean) <= width ? clean : "..." + font.plainSubstrByWidth(clean, Math.max(0, width - font.width("...")), true);
    }
}
