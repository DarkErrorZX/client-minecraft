package ro.mayacraft.client.core;

import java.time.LocalDate;

/** Anotimpul dupa data calculatorului; alege logo-ul si particulele din meniu. */
public enum Season {
    IARNA(0xFFFFFF, 0xCFE8FF),
    PRIMAVARA(0xFFB7D5, 0xFFFFFF),
    VARA(0xFFCE6E, 0xFFF0B0),
    TOAMNA(0xE8862E, 0xB8481E);

    public final int color;
    public final int accent;

    Season(int color, int accent) {
        this.color = color;
        this.accent = accent;
    }

    public static Season of(LocalDate d) {
        return values()[d.getMonthValue() % 12 / 3];
    }

    public String logo() {
        return "logo_" + name().toLowerCase(java.util.Locale.ROOT);
    }
}
