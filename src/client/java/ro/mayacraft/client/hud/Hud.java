package ro.mayacraft.client.hud;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.Music;
import ro.mayacraft.client.core.Anim;
import ro.mayacraft.client.core.HudLayout;
import ro.mayacraft.client.core.Lang;
import ro.mayacraft.client.core.MayaFm;
import ro.mayacraft.client.core.Module;
import ro.mayacraft.client.ui.MusicScreen;
import ro.mayacraft.client.ui.Ui;

/** Masoara si deseneaza elementele HUD. In editor (preview) apar date de exemplu cand lipsesc cele reale. */
public final class Hud {
    /** Dreptunghiul de pe ecran, cu scara inclusa. */
    public record Box(int x, int y, int w, int h) {
        public boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND};
    private static final Anim[] KEYS = new Anim[7];
    private static final int BG = 0x90101420;

    static {
        for (int i = 0; i < KEYS.length; i++) KEYS[i] = new Anim(0, 22);
    }

    private Hud() {}

    public static void renderAll(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.hud.isHidden() || mc.getDebugOverlay().showDebugScreen() || mc.gui.screen() instanceof ro.mayacraft.client.ui.HudEditorScreen) return;
        for (Module m : Module.values()) {
            if (m.hud && MayaCraftClient.config().on(m)) draw(g, m, box(m, g.guiWidth(), g.guiHeight(), false), false);
        }
    }

    public static Box box(Module m, int sw, int sh, boolean preview) {
        var s = MayaCraftClient.config().get(m);
        int[] size = size(m, preview);
        int w = Math.round(size[0] * s.scale);
        int h = Math.round(size[1] * s.scale);
        return new Box(HudLayout.toPixels(s.x, sw, w), HudLayout.toPixels(s.y, sh, h), w, h);
    }

    private static Font font() {
        return Minecraft.getInstance().font;
    }

    private static int[] size(Module m, boolean preview) {
        return switch (m) {
            case COORDS -> {
                int w = 0;
                for (String l : coords()) w = Math.max(w, font().width(l));
                yield new int[] {w + 28, 34};
            }
            case KEYSTROKES -> new int[] {62, 76};
            case MUSIC -> song(preview) == null ? new int[] {0, 0} : new int[] {138, 30};
            case ARMOR -> {
                int n = armor(preview).size();
                yield n == 0 ? new int[] {0, 0} : new int[] {48, n * 17 + 3};
            }
            case EFFECTS -> {
                int n = effects(preview).size();
                yield n == 0 ? new int[] {0, 0} : new int[] {104, n * 22};
            }
            default -> {
                String t = text(m, preview);
                yield t.isEmpty() ? new int[] {0, 0} : new int[] {font().width(t) + 22, 15};
            }
        };
    }

    public static void draw(GuiGraphicsExtractor g, Module m, Box b, boolean preview) {
        if (b.w() == 0) return;
        float scale = MayaCraftClient.config().get(m).scale;
        g.pose().pushMatrix();
        g.pose().translate(b.x(), b.y());
        g.pose().scale(scale, scale);
        switch (m) {
            case COORDS -> drawCoords(g);
            case KEYSTROKES -> drawKeys(g);
            case MUSIC -> drawMusic(g, song(preview));
            case ARMOR -> drawArmor(g, armor(preview));
            case EFFECTS -> drawEffects(g, effects(preview));
            default -> {
                String t = text(m, preview);
                g.fill(0, 0, font().width(t) + 22, 15, BG);
                Ui.icon(g, m.id, 2, 1, 13);
                g.text(font(), t, 18, 4, Ui.WHITE);
            }
        }
        g.pose().popMatrix();
    }

    private static String text(Module m, boolean preview) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        return switch (m) {
            case FPS -> mc.getFps() + " FPS";
            case CPS -> MayaCraftClient.LEFT.count(now) + " | " + MayaCraftClient.RIGHT.count(now) + " CPS";
            case MEMORY -> {
                Runtime r = Runtime.getRuntime();
                long used = r.totalMemory() - r.freeMemory();
                yield used * 100 / r.maxMemory() + "% RAM";
            }
            case SPEED -> {
                LocalPlayer p = mc.player;
                double v = p == null ? 0 : Math.hypot(p.getX() - p.xo, p.getZ() - p.zo) * 20;
                yield String.format(java.util.Locale.ROOT, "%.1f b/s", v);
            }
            case DAY -> {
                long t = mc.level == null ? 0 : mc.level.getDefaultClockTime();
                long minutes = (t + 6000) % 24000 * 60 / 1000;
                yield Lang.t("Ziua {0}", t / 24000 + 1) + String.format("  %02d:%02d", minutes / 60, minutes % 60);
            }
            case CLOCK -> LocalTime.now().format(CLOCK);
            case PING -> {
                if (mc.player != null && mc.getConnection() != null && !mc.isLocalServer()) {
                    PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
                    if (info != null) yield info.getLatency() + " ms";
                }
                yield preview ? "24 ms" : "";
            }
            case SERVER -> MayaCraftClient.config().on(Module.STREAMER) ? Lang.t("Ascuns") : mc.getCurrentServer() != null ? mc.getCurrentServer().ip : preview ? "play.exemplu.ro" : "";
            default -> "";
        };
    }

    private static List<String> coords() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return List.of("128 / 64 / -256", Lang.t("Nord"), Lang.t("Junglă"));
        if (MayaCraftClient.config().on(Module.STREAMER)) return List.of(Lang.t("Ascuns"), dir(p.getYRot()), "");
        if (p.isReducedDebugInfo()) return List.of(Lang.t("Ascuns de server"), dir(p.getYRot()), "");
        BlockPos pos = p.blockPosition();
        String biome = mc.level.getBiome(pos).unwrapKey()
                .map(k -> Component.translatable(k.identifier().toLanguageKey("biome")).getString()).orElse("?");
        return List.of(pos.getX() + " / " + pos.getY() + " / " + pos.getZ(), dir(p.getYRot()), biome);
    }

    private static String dir(float yaw) {
        String[] names = {"Sud", "Sud-Vest", "Vest", "Nord-Vest", "Nord", "Nord-Est", "Est", "Sud-Est"};
        return Lang.t(names[Math.floorMod(Math.round(yaw / 45f), 8)]);
    }

    private static void drawCoords(GuiGraphicsExtractor g) {
        List<String> lines = coords();
        int w = 0;
        for (String l : lines) w = Math.max(w, font().width(l));
        g.fill(0, 0, w + 28, 34, BG);
        LocalPlayer p = Minecraft.getInstance().player;
        // Acul arata nordul, ca o busola adevarata.
        int frame = p == null ? (int) (Ui.seconds() * 6) : Math.round(-(p.getYRot() + 180) / 360f * 32);
        Ui.compass(g, frame, 3, 8, 18);
        for (int i = 0; i < lines.size(); i++) {
            g.text(font(), lines.get(i), 24, 3 + i * 10, i == 0 ? Ui.WHITE : i == 1 ? Ui.GOLD : Ui.GREEN);
        }
    }

    private static void drawKeys(GuiGraphicsExtractor g) {
        var o = Minecraft.getInstance().options;
        key(g, 0, o.keyUp, "W", 21, 0, 20, 20);
        key(g, 1, o.keyLeft, "A", 0, 21, 20, 20);
        key(g, 2, o.keyDown, "S", 21, 21, 20, 20);
        key(g, 3, o.keyRight, "D", 42, 21, 20, 20);
        key(g, 4, o.keyAttack, "LMB", 0, 42, 30, 18);
        key(g, 5, o.keyUse, "RMB", 32, 42, 30, 18);
        key(g, 6, o.keyJump, "", 0, 62, 62, 13);
    }

    private static void key(GuiGraphicsExtractor g, int i, KeyMapping k, String mouse, int x, int y, int w, int h) {
        KEYS[i].to(k.isDown() ? 1 : 0);
        float p = KEYS[i].get(System.nanoTime());
        g.fill(x, y, x + w, y + h, BG);
        // Culoarea creste din centru cat timp tasta e apasata.
        int ix = Math.round(w / 2f * (1 - p));
        int iy = Math.round(h / 2f * (1 - p));
        if (p > 0.02f) g.fill(x + ix, y + iy, x + w - ix, y + h - iy, Ui.alpha(0x28A87A, 0.85f * p));
        if (i == 6) {
            g.fill(x + 16, y + 6, x + w - 16, y + 7, Ui.WHITE);
            return;
        }
        String t = i == 4 || i == 5 ? mouse : k.getTranslatedKeyMessage().getString();
        t = font().width(t) > w - 2 ? mouse : t;
        g.text(font(), t, x + (w - font().width(t) + 1) / 2, y + (h - 7) / 2, Ui.WHITE);
    }

    private static MayaFm.Song song(boolean preview) {
        MayaFm.State s = Music.state();
        if (s != null && !s.song().title().isEmpty()) return s.song();
        return preview ? new MayaFm.Song("Sweden", "C418", "", 215) : null;
    }

    private static void drawMusic(GuiGraphicsExtractor g, MayaFm.Song song) {
        if (song == null) return;
        g.fill(0, 0, 138, 30, BG);
        Music.cover(g, song, 2, 2, 26);
        int room = 138 - 34;
        int over = font().width(song.title()) - room;
        // Titlul lung merge incet stanga-dreapta, cu o pauza la capete.
        double wave = Math.clamp(Math.sin(Ui.seconds() * 2 * Math.PI / 12) * 1.4, -1, 1);
        boolean on = Music.playing();
        g.enableScissor(32, 2, 32 + room, 13);
        g.text(font(), song.title(), 32 - (over > 0 ? (int) Math.round((wave + 1) / 2 * over) : 0), 3, on ? Ui.WHITE : Ui.MUTED);
        g.disableScissor();
        g.text(font(), Ui.fit(font(), song.artist(), room), 32, 14, on ? Ui.GOLD : Ui.MUTED);
        MusicScreen.bar(g, 32, 25, room, 2);
    }

    private static List<ItemStack> armor(boolean preview) {
        List<ItemStack> out = new ArrayList<>();
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) {
            for (EquipmentSlot s : SLOTS) {
                ItemStack i = p.getItemBySlot(s);
                if (!i.isEmpty()) out.add(i);
            }
        }
        if (out.isEmpty() && preview && p != null) {
            out.add(new ItemStack(Items.DIAMOND_HELMET));
            out.add(new ItemStack(Items.DIAMOND_CHESTPLATE));
            out.add(new ItemStack(Items.DIAMOND_SWORD));
        }
        return out;
    }

    private static void drawArmor(GuiGraphicsExtractor g, List<ItemStack> items) {
        g.fill(0, 0, 48, items.size() * 17 + 3, BG);
        for (int i = 0; i < items.size(); i++) {
            ItemStack s = items.get(i);
            int y = 2 + i * 17;
            g.item(s, 2, y);
            if (s.isDamageableItem()) {
                int left = s.getMaxDamage() - s.getDamageValue();
                float f = left / (float) s.getMaxDamage();
                g.text(font(), String.valueOf(left), 21, y + 4, f > 0.5f ? Ui.GREEN : f > 0.2f ? Ui.GOLD : Ui.RED);
            } else {
                g.text(font(), "x" + s.getCount(), 21, y + 4, Ui.WHITE);
            }
        }
    }

    private static List<MobEffectInstance> effects(boolean preview) {
        LocalPlayer p = Minecraft.getInstance().player;
        List<MobEffectInstance> out = new ArrayList<>();
        if (p != null) for (MobEffectInstance e : p.getActiveEffects()) if (e.showIcon()) out.add(e);
        out.sort((a, b) -> Integer.compare(b.getDuration(), a.getDuration()));
        if (out.isEmpty() && preview) out.add(new MobEffectInstance(MobEffects.SPEED, 1800, 1));
        return out;
    }

    private static void drawEffects(GuiGraphicsExtractor g, List<MobEffectInstance> list) {
        for (int i = 0; i < list.size(); i++) {
            MobEffectInstance e = list.get(i);
            int y = i * 22;
            g.fill(0, y, 104, y + 21, BG);
            Identifier sprite = net.minecraft.client.gui.Hud.getMobEffectSprite(e.getEffect());
            boolean ending = !e.isInfiniteDuration() && e.getDuration() < 200;
            float blink = ending ? 0.55f + 0.45f * (float) Math.sin(Ui.seconds() * 9) : 1f;
            g.blitSprite(GuiPipeline.TEXTURED, sprite, 2, y + 2, 17, 17, blink);
            String name = e.getEffect().value().getDisplayName().getString() + (e.getAmplifier() > 0 ? " " + (e.getAmplifier() + 1) : "");
            g.text(font(), Ui.fit(font(), name, 80), 22, y + 2, Ui.WHITE);
            int sec = e.getDuration() / 20;
            String time = e.isInfiniteDuration() ? Lang.t("infinit") : String.format("%d:%02d", sec / 60, sec % 60);
            g.text(font(), time, 22, y + 12, ending ? Ui.RED : Ui.MUTED);
        }
    }
}
