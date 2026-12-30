package ro.mayacraft.client.ui;

import static ro.mayacraft.client.core.Lang.t;

import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.PlayerSkin;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import ro.mayacraft.client.core.Anim;
import ro.mayacraft.client.core.Cosmetic;
import ro.mayacraft.client.core.Cosmetic.Slot;
import ro.mayacraft.client.core.CosmeticProgress;
import ro.mayacraft.client.cosmetic.Cosmetics;
import ro.mayacraft.client.cosmetic.Gestures;
import ro.mayacraft.client.cosmetic.Sprites;

/** Dulapul cu cosmetice: jucatorul in stanga, rafturile in dreapta. */
public final class CosmeticsScreen extends MayaScreen {
    private static final int LEFT = 112;
    private static Slot tab = Slot.HAT;
    private int row;
    private int rows;
    private int cols;
    private int gridY;
    private float yaw = 25;
    private float turned;
    private float size = 40;
    private float middle = 1.05f;
    private boolean dragging;
    private Cosmetic hovered;

    public CosmeticsScreen(Screen parent) {
        super("Cosmetice", parent);
    }

    public static void show(Slot slot) {
        tab = slot;
    }

    private static CosmeticProgress progress() {
        return Cosmetics.progress();
    }

    @Override
    protected void init() {
        layout(480, 300);
        int gx = px + LEFT + 8;
        int gw = pw - LEFT - 18;
        Slot[] slots = Slot.values();
        int tw = (gw - 6 * 3) / 7;
        for (int i = 0; i < slots.length; i++) addRenderableWidget(new Tab(slots[i], gx + i * (tw + 3), py + 27, tw, 24));
        gridY = py + 55;
        List<Cosmetic> all = Cosmetic.in(tab);
        cols = Math.max(2, (gw - 6) / 68);
        int cw = (gw - 6 - (cols - 1) * 4) / cols;
        int room = py + ph - 32 - gridY;
        int show = Math.max(1, room / 62);
        int ch = room / show - 4;
        rows = (all.size() + cols - 1) / cols - show;
        row = Math.clamp(row, 0, Math.max(0, rows));
        for (int i = row * cols; i < Math.min(all.size(), (row + show) * cols); i++) {
            int n = i - row * cols;
            addRenderableWidget(new Card(all.get(i), gx + n % cols * (cw + 4), gridY + n / cols * (ch + 4), cw, ch));
        }
        int half = (gw - 8) / 3;
        addRenderableWidget(new MayaButton(gx + 2 * (half + 4), py + ph - 27, half, 20, "Gesturi", "players", MayaButton.Style.DARK, () -> minecraft.gui.setScreen(new GesturesScreen(this))));
        addRenderableWidget(new MayaButton(gx, py + ph - 27, half, 20, "Scoate tot", "restart", MayaButton.Style.DARK, () -> {
            progress().takeOff();
            Cosmetics.changed();
        }));
        MayaButton share = new MayaButton(gx + half + 4, py + ph - 27, half, 20, progress().share() ? "Se văd: da" : "Se văd: nu", progress().share() ? "on" : "off", MayaButton.Style.DARK, () -> {
            progress().share(!progress().share());
            Cosmetics.changed();
            rebuildWidgets();
        });
        share.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(t("Ceilalți cu MayaCraft îți văd cosmeticele și tu pe ale lor. Site-ul MayaCraft primește ID-urile Minecraft ale jucătorilor de lângă tine."))));
        addRenderableWidget(share);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        Ui.slice(g, Cosmetics.texture("dulap"), px, py, pw, ph, Ui.WHITE);
        g.text(font, t("Cosmetice"), px + 10, py + 10, Ui.GOLD);
        String count = progress().unlockedCount() + "/" + Cosmetic.all().size();
        g.text(font, count, px + 14 + font.width(t("Cosmetice")), py + 10, 0xFFE9C9A6);
        List<Cosmetic> in = Cosmetic.in(tab);
        String here = t(tab.title) + "  " + in.stream().filter(progress()::unlocked).count() + "/" + in.size();
        g.text(font, here, Math.max(px + LEFT + 9, px + 24 + font.width(t("Cosmetice")) + font.width(count)), py + 10, Ui.GOLD);
        Ui.slice(g, Cosmetics.texture("raft"), px + 8, py + 27, LEFT - 6, ph - 34, Ui.WHITE);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        hovered = null;
        super.extractRenderState(g);
        int x = px + 11;
        int w = LEFT - 12;
        int statsY = py + ph - 58;
        // Ce este sub mouse se probeaza pe jucator, chiar daca este inca blocat.
        Map<Slot, Cosmetic> look = new java.util.EnumMap<>(Slot.class);
        look.putAll(progress().worn());
        if (hovered != null) look.put(hovered.slot(), hovered);
        boolean behind = hovered != null ? back(hovered.slot()) : !dragging && back(tab);
        turned += ((behind ? 180 : 0) - turned) * 0.12f;
        int bottom = statsY - 2;
        boolean wide = look.containsKey(Slot.AURA);
        boolean tall = look.containsKey(Slot.BALLOON);
        size += (Math.min(w / (wide ? 2.1f : tall || look.containsKey(Slot.PET) ? 1.9f : 1.25f), (bottom - py - 34) / (tall ? 3.0f : 2.35f)) - size) * 0.15f;
        middle += ((tall ? 1.4f : 1.05f) - middle) * 0.15f;
        player(g, look, yaw + turned, size, new Vector3f(0, middle, 0), x, py + 30, x + w, bottom);
        long minutes = progress().seconds() / 60;
        String[][] stats = {{"item/clock_00", minutes < 60 ? t("{0} min", minutes) : t("{0} ore", minutes / 60)}, {"item/experience_bottle", t("Nivel {0}", progress().level())},
                {"item/nether_star", t("{0} realizări", progress().advancements())}, {"item/writable_book", progress().days() == 1 ? t("1 zi jucată") : t("{0} zile jucate", progress().days())}};
        for (int i = 0; i < stats.length; i++) {
            Ui.icon(g, stats[i][0], x + 3, statsY + i * 12, 10);
            g.text(font, Ui.fit(font, stats[i][1], w - 20), x + 17, statsY + 1 + i * 12, 0xFFF3E3CF);
        }
        if (rows > 0) {
            int sx = px + pw - 13;
            int sh = py + ph - 36 - gridY;
            g.fill(sx, gridY, sx + 4, gridY + sh, 0xFF36180F);
            int kh = Math.max(12, sh * (Cosmetic.in(tab).size() / cols + 1 - rows) / (Cosmetic.in(tab).size() / cols + 1));
            int ky = gridY + (sh - kh) * row / rows;
            g.fill(sx + 1, ky, sx + 3, ky + kh, Ui.GOLD);
        }
    }

    private static boolean back(Slot s) {
        return s == Slot.CAPE || s == Slot.BACK;
    }

    /** Un jucator desenat fara sa existe intr-o lume, deci merge si din meniul principal. focus = punctul din mijloc, in blocuri. */
    private static void player(GuiGraphicsExtractor g, Map<Slot, Cosmetic> look, float yaw, float scale, Vector3f focus, int x0, int y0, int x1, int y1) {
        player(g, look, null, yaw, scale, focus, x0, y0, x1, y1);
    }

    static void player(GuiGraphicsExtractor g, Map<Slot, Cosmetic> look, Gestures.Now now, float yaw, float scale, Vector3f focus, int x0, int y0, int x1, int y1) {
        AvatarRenderState s = new AvatarRenderState();
        s.entityType = EntityTypes.PLAYER;
        s.skin = skin();
        s.lightCoords = LightCoordsUtil.FULL_BRIGHT;
        s.boundingBoxWidth = 0.6f;
        s.boundingBoxHeight = 1.8f;
        s.eyeHeight = 1.62f;
        s.scale = 1;
        s.ageScale = 1;
        s.ageInTicks = Ui.seconds() * 20;
        s.bodyRot = 180 + yaw;
        s.showHat = s.showJacket = s.showLeftPants = s.showRightPants = s.showLeftSleeve = s.showRightSleeve = s.showCape = true;
        s.capeLean = 14 + 4 * (float) Math.sin(Ui.seconds() * 1.4);
        s.setData(Gestures.NOW, now);
        Cosmetics.dress(s, look);
        g.entity(s, scale, focus, new Quaternionf().rotateZ((float) Math.PI).rotateX(-0.12f), null, x0, y0, x1, y1);
    }

    private static java.util.function.Supplier<PlayerSkin> ownSkin;

    private static PlayerSkin skin() {
        if (ownSkin == null) {
            Minecraft mc = Minecraft.getInstance();
            ownSkin = mc.getSkinManager().createLookup(mc.getGameProfile(), false);
        }
        return ownSkin.get();
    }

    /** Jetonul OR al locului, in culoarea raritatii. */
    public static void badge(GuiGraphicsExtractor g, Cosmetic c, int x, int y, int size) {
        String kind = switch (c.slot()) {
            case HAT -> "hat";
            case CAPE, BACK -> "back";
            case HAND -> "hand";
            case BALLOON -> "balloon";
            case AURA, PET -> "gesture";
        };
        sprite(g, c.rarity().name().toLowerCase(java.util.Locale.ROOT) + "_" + kind + "_token", x, y, size);
    }

    private static void sprite(GuiGraphicsExtractor g, String name, int x, int y, int size) {
        Sprites.Sprite s = Sprites.of(name);
        g.blit(GuiPipeline.TEXTURED, Cosmetics.texture("or"), x, y, s.u(), s.v(), size, size, 16, 16, Sprites.SHEET, Sprites.SHEET);
    }

    /** Scris la doua treimi, sau mai mic daca nu incape, pe mijlocul cardului. */
    static void small(net.minecraft.client.gui.Font font, GuiGraphicsExtractor g, String text, int x, int y, int w, int color) {
        float k = Math.clamp((w - 6f) / font.width(text), 0.5f, 2 / 3f);
        String s = Ui.fit(font, text, Math.round((w - 6) / k));
        g.pose().pushMatrix();
        g.pose().translate(x + (w - font.width(s) * k) / 2, y);
        g.pose().scale(k, k);
        g.text(font, s, 0, 0, color);
        g.pose().popMatrix();
    }

    /** Ce trebuie facut ca sa se deblocheze. */
    private static String need(Cosmetic c) {
        int n = c.rule().amount();
        return switch (c.rule().need()) {
            case FREE -> t("Gratuit");
            case HOURS -> n == 1 ? t("Joacă o oră") : t("Joacă {0} ore", n);
            case LEVEL -> t("Ajungi la nivelul {0}", n);
            case ADVANCEMENTS -> t("Fă {0} realizări", n);
            case DAYS -> t("Joacă în {0} zile", n);
            case ADVANCEMENT -> t("Realizarea: {0}", Component.translatable("advancements." + c.rule().advancement().replace('/', '.') + ".title").getString());
        };
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        int to = Math.clamp(row - (int) Math.signum(sy), 0, Math.max(0, rows));
        if (to == row) return super.mouseScrolled(mx, my, sx, sy);
        row = to;
        rebuildWidgets();
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        dragging = e.x() < px + LEFT && e.y() > py + 27;
        return super.mouseClicked(e, twice) || dragging;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (!dragging) return super.mouseDragged(e, dx, dy);
        yaw -= (float) dx * 1.6f;
        return true;
    }

    private final class Tab extends AbstractButton {
        private final Slot slot;

        Tab(Slot slot, int x, int y, int w, int h) {
            super(x, y, w, h, Component.literal(t(slot.title)));
            this.slot = slot;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            tab = slot;
            row = 0;
            yaw = 25;
            dragging = false;
            rebuildWidgets();
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g) {
            boolean on = tab == slot;
            boolean hot = isHovered() || isFocused();
            Ui.slice(g, Cosmetics.texture(on ? "raft_ales" : hot ? "raft_sub" : "raft"), getX(), getY(), getWidth(), getHeight(), Ui.WHITE);
            int cx = getX() + getWidth() / 2;
            int y = getY() + 4 - (hot ? 1 : 0);
            switch (slot) {
                case CAPE -> g.blit(GuiPipeline.TEXTURED, Cosmetics.texture("pelerina_regala"), cx - 5, y, 2, 2, 10, 16, 20, 32, 128, 64);
                case HAT -> sprite(g, "legendary_hat_token", cx - 8, y, 16);
                case BACK -> sprite(g, "legendary_sword", cx - 8, y, 16);
                case HAND -> sprite(g, "popsicle", cx - 8, y, 16);
                case BALLOON -> sprite(g, "legendary_balloon_token", cx - 8, y, 16);
                case AURA -> sprite(g, "purple_crystal_shard", cx - 8, y, 16);
                case PET -> sprite(g, "fox", cx - 8, y, 16);
            }
            if (isHovered()) g.setTooltipForNextFrame(font, getMessage(), g.mouseX(), g.mouseY());
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    private final class Card extends AbstractButton {
        private final Cosmetic c;
        private final Anim hover = new Anim(0, 14);

        Card(Cosmetic c, int x, int y, int w, int h) {
            super(x, y, w, h, Component.literal(t(c.title())));
            this.c = c;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            if (progress().toggle(c)) Cosmetics.changed();
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g) {
            boolean hot = isHovered() || isFocused();
            if (hot) hovered = c;
            hover.to(hot ? 1 : 0);
            float k = hover.get(System.nanoTime());
            boolean open = progress().unlocked(c);
            boolean worn = progress().worn().get(c.slot()) == c;
            int x = getX();
            int y = getY();
            int w = getWidth();
            int h = getHeight();
            int color = c.rarity().color;
            Ui.slice(g, Cosmetics.texture(worn ? "raft_ales" : hot ? "raft_sub" : "raft"), x, y, w, h, Ui.WHITE);
            int top = y + 3;
            int bottom = y + h - 18;
            g.fillGradient(x + 3, top, x + w - 3, bottom, Ui.alpha(color, 0.05f), Ui.alpha(color, 0.30f + 0.15f * k));
            float room = bottom - top;
            float spin = 8 * (float) Math.sin(Ui.seconds() * 0.8 + c.id().hashCode() % 7) + 30 * k;
            float scale = switch (c.slot()) {
                case HAT -> room / 1.15f;
                case CAPE -> room / 1.7f;
                case HAND -> room / 1.3f;
                case BACK -> room / 1.75f;
                case BALLOON -> room / 1.5f;
                case AURA -> Math.min(room / 2.1f, (w - 6) / 2.05f);
                case PET -> room / 1.5f;
            };
            float focus = switch (c.slot()) {
                case HAT -> 1.95f;
                case CAPE -> 1.05f;
                case HAND -> 0.85f;
                case BACK -> 1.15f;
                case BALLOON -> 2.55f;
                case AURA -> 1.0f;
                case PET -> 1.55f;
            };
            player(g, Map.of(c.slot(), c), (back(c.slot()) ? 200 : 22) + spin, scale * (1 + 0.06f * k), new Vector3f(c.slot() == Slot.BALLOON ? 0.5f : c.slot() == Slot.PET ? -0.42f : c.slot() == Slot.HAND ? -0.25f : 0, focus, 0), x + 3, top, x + w - 3, bottom);
            if (!open) g.fill(x + 3, top, x + w - 3, bottom, Ui.alpha(0x1A0C08, 0.55f - 0.35f * k));
            badge(g, c, x + 4, y + 4, 12);
            if (c.animated()) g.blit(GuiPipeline.TEXTURED, Cosmetics.texture("modele"), x + w - 15, y + 4, 112, 16, 11, 11, 16, 16, 128, 128, Ui.alpha(0xFFE27A, 0.6f + 0.4f * (float) Math.sin(Ui.seconds() * 4)));
            small(font, g, t(c.title()), x, y + h - 16, w, 0xFF000000 | color);
            if (open) {
                small(font, g, worn ? t("Echipat") : t(c.rarity().title), x, y + h - 9, w, worn ? Ui.GREEN : 0xFFCBAA8A);
            } else {
                int bw = w - 12;
                g.fill(x + 6, y + h - 8, x + 6 + bw, y + h - 4, 0xFF2A120B);
                g.fill(x + 6, y + h - 8, x + 6 + Math.round(bw * progress().part(c)), y + h - 4, 0xFF000000 | color);
            }
            if (isHovered()) g.setTooltipForNextFrame(font, Component.literal(t(c.title()) + " - " + t(c.rarity().title) + ". " + (open ? worn ? t("Apasă ca să îl scoți") : t("Apasă ca să îl pui") : need(c))), g.mouseX(), g.mouseY());
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }
}
