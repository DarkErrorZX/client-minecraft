package ro.mayacraft.client.ui;

import com.mojang.blaze3d.platform.NativeImage;
import java.time.LocalDate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import ro.mayacraft.client.core.Season;

/** Desenarea comuna: fundal animat, panouri, iconite. */
public final class Ui {
    public static final int WHITE = 0xFFFFFFFF;
    public static final int MUTED = 0xFFB4BECE;
    /** Maro inchis, pentru textul de pe PLAY. */
    public static final int INK = 0xFF3A1A08;
    public static final int GOLD = 0xFFFFCE6E;
    public static final int GREEN = 0xFF78E2AA;
    public static final int RED = 0xFFFF7A6E;
    private static final Season SEASON = Season.of(LocalDate.now());
    private static final float SLIDE = 12f; // secunde pe imagine; 3600 se imparte exact, deci bucla nu sare
    private static final float FADE = 2f;
    private static final Identifier[] PHOTOS = {gui("fundal_4"), gui("fundal_1"), gui("fundal_3"), gui("fundal_2")};
    private static final Identifier COMPASS = gui("icons/compass_strip");

    private Ui() {}

    public static Identifier gui(String name) {
        return Identifier.fromNamespaceAndPath("mayacraft", "textures/gui/" + name + ".png");
    }

    public static float seconds() {
        return (System.nanoTime() / 1_000_000L % 3_600_000L) / 1000f;
    }

    /** Filmul din meniu; cu FPS Boost pornit raman imaginile, care nu cer procesor. */
    public static void background(GuiGraphicsExtractor g, int w, int h, int mouseX, int mouseY) {
        float t = seconds();
        int slide = (int) (t / SLIDE);
        float into = t - slide * SLIDE;
        float mx = mouseX / (float) Math.max(1, w) - 0.5f;
        float my = mouseY / (float) Math.max(1, h) - 0.5f;
        if (!Clip.draw(g, w, h, mx, my)) {
            photo(g, slide, into, w, h, mx, my, 1f);
            float fade = (into - (SLIDE - FADE)) / FADE;
            if (fade > 0) photo(g, slide + 1, into - SLIDE, w, h, mx, my, fade * fade * (3 - 2 * fade));
        }
        if (SEASON == Season.VARA) fireflies(g, w, h, t);
        else falling(g, w, h, t);
    }

    private static void photo(GuiGraphicsExtractor g, int slide, float into, int w, int h, float mx, float my, float alpha) {
        float zoom = 1.05f + 0.07f * (into + FADE) / (SLIDE + FADE);
        float scale = Math.max(w / 1280f, h / 720f) * zoom;
        float side = slide % 2 == 0 ? 1 : -1;
        float slackX = (1280 * scale - w) / 2;
        float slackY = (720 * scale - h) / 2;
        float pan = Math.clamp(side * (into / SLIDE - 0.5f) * 0.7f - mx * 0.5f, -0.95f, 0.95f);
        g.pose().pushMatrix();
        g.pose().translate(-slackX + pan * slackX, -slackY - my * 0.9f * slackY);
        g.pose().scale(scale, scale);
        g.blit(GuiPipeline.TEXTURED, PHOTOS[Math.floorMod(slide, PHOTOS.length)], 0, 0, 0, 0, 1280, 720, 1280, 720, alpha(0xFFFFFF, alpha));
        g.pose().popMatrix();
    }

    /** Umbra care se stinge spre dreapta, ca textul sa se citeasca pe orice imagine. */
    public static void shadeLeft(GuiGraphicsExtractor g, int w, int h) {
        int steps = 48;
        for (int i = 0; i < steps; i++) {
            float k = 1 - i / (float) steps;
            g.fill(w * i / steps, 0, w * (i + 1) / steps, h, alpha(0x080A12, 0.80f * k * k * (3 - 2 * k)));
        }
    }

    /** Ninsoare, petale sau frunze, dupa anotimp. */
    private static void falling(GuiGraphicsExtractor g, int w, int h, float t) {
        for (int i = 0; i < 70; i++) {
            float r1 = (float) (Math.sin(i * 12.9898) * 43758.547 % 1 + 1) % 1;
            float r2 = (float) (Math.sin(i * 78.233) * 12543.123 % 1 + 1) % 1;
            float speed = 9 + 16 * r2;
            float y = (r1 * h * 7 + t * speed) % (h + 8) - 4;
            float x = r2 * 977 % 1 * w + (float) Math.sin(t * (0.5 + r1) + i) * (6 + 8 * r1);
            int size = i % 5 == 0 ? 2 : 1;
            int color = i % 3 == 0 ? SEASON.accent : SEASON.color;
            g.fill((int) x, (int) y, (int) x + size, (int) y + size, (110 + (int) (r1 * 130)) << 24 | color);
        }
    }

    private static void fireflies(GuiGraphicsExtractor g, int w, int h, float t) {
        for (int i = 0; i < 26; i++) {
            float seed = i * 12.9898f;
            float x = (float) ((Math.sin(seed) * 0.5 + 0.5) * w + Math.sin(t * 0.35 + seed) * 18);
            float y = (float) (h * (0.55 + 0.35 * (Math.sin(seed * 3.7) * 0.5 + 0.5)) + Math.cos(t * 0.5 + seed * 2) * 9);
            int a = (int) (Math.max(0, Math.sin(t * 1.3 + seed * 5)) * 210);
            if (a < 8) continue;
            g.fill((int) x - 1, (int) y - 1, (int) x + 2, (int) y + 2, a / 4 << 24 | 0xFFCE6E);
            g.fill((int) x, (int) y, (int) x + 1, (int) y + 1, a << 24 | 0xFFF0B0);
        }
    }

    /** Panou 9-slice din textura de 24x24 cu colturi de 4. */
    public static void slice(GuiGraphicsExtractor g, Identifier id, int x, int y, int w, int h, int color) {
        int c = 4;
        int m = 24 - 2 * c;
        int[] dx = {x, x + c, x + w - c};
        int[] dy = {y, y + c, y + h - c};
        int[] dw = {c, w - 2 * c, c};
        int[] dh = {c, h - 2 * c, c};
        int[] s = {0, c, 24 - c};
        int[] sw = {c, m, c};
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                if (dw[i] > 0 && dh[j] > 0) {
                    g.blit(GuiPipeline.TEXTURED, id, dx[i], dy[j], s[i], s[j], dw[i], dh[j], sw[i], sw[j], 24, 24, color);
                }
            }
        }
    }

    public static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        slice(g, gui("panel"), x, y, w, h, WHITE);
    }

    /** "item/..." si "block/..." sunt texturile jocului, deci arata ca in pachetul de texturi al jucatorului. */
    public static void icon(GuiGraphicsExtractor g, String name, int x, int y, int size) {
        if (name.indexOf('/') > 0) image(g, Identifier.withDefaultNamespace("textures/" + name + ".png"), x, y, size, size, 16, 16);
        else g.blit(GuiPipeline.TEXTURED, gui("icons/" + name), x, y, 0, 0, size, size, 32, 32, 32, 32);
    }

    /** Busola cu 32 de cadre; frame = directia sau timpul. */
    public static void compass(GuiGraphicsExtractor g, int frame, int x, int y, int size) {
        g.blit(GuiPipeline.TEXTURED, COMPASS, x, y, 0, Math.floorMod(frame, 32) * 32, size, size, 32, 32, 32, 1024);
    }

    /** Urca pe placa video o imagine facuta in joc; doar de pe firul jocului. */
    public static void upload(Identifier id, NativeImage image) {
        Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(TextureResources.from2dImage(id::toString, image)));
    }

    public static void image(GuiGraphicsExtractor g, Identifier id, int x, int y, int w, int h, int tw, int th) {
        g.blit(GuiPipeline.TEXTURED, id, x, y, 0, 0, w, h, tw, th, tw, th);
    }

    public static String fit(Font font, String text, int width) {
        if (font.width(text) <= width) return text;
        return font.plainSubstrByWidth(text, Math.max(0, width - font.width("..."))) + "...";
    }

    public static int alpha(int rgb, float a) {
        return (int) (Math.clamp(a, 0f, 1f) * 255) << 24 | rgb & 0xFFFFFF;
    }
}
