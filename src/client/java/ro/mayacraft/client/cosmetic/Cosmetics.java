package ro.mayacraft.client.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.ClientAsset;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.level.GameType;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.PanelStore;
import ro.mayacraft.client.core.BillingClient;
import ro.mayacraft.client.core.Cosmetic;
import ro.mayacraft.client.core.Cosmetic.Slot;
import ro.mayacraft.client.core.CosmeticProgress;

/** Cosmeticele: ce poarta fiecare jucator, cum se deseneaza, progresul si schimbul cu site-ul. */
public final class Cosmetics {
    public static final RenderStateDataKey<Map<Slot, Cosmetic>> LOOK = RenderStateDataKey.create(() -> "mayacraft:cosmetice");
    private static final Identifier MODELS = texture("modele");
    private static final Identifier OR = texture("or");
    private static final Identifier MODELS_3D = texture("modele3d");
    private static final Identifier EMOJI = texture("emoji");
    private static final String KEY_FILE = "mayacraft-cosmetice-SECRET.json";
    private static final int STILL_SECONDS = 180;
    private static final long REFRESH_MS = 60_000;

    private record Seen(Map<Slot, Cosmetic> look, long at) {}

    private static final Map<UUID, Seen> OTHERS = new ConcurrentHashMap<>();
    private static CosmeticProgress progress;
    private static Map<Slot, Cosmetic> own = Map.of();
    private static int ticks;
    private static int still;
    private static double moved;
    private static volatile boolean busy;
    /** Cititul si trimisul au pauze separate: cine nu poate trimite vede totusi cosmeticele celorlalti. */
    private static final Pause READ = new Pause();
    private static final Pause SEND = new Pause();
    private static volatile long publishAt;

    /** Dupa o eroare se asteapta 1, 2, 4... minute, cel mult 10. */
    private static final class Pause {
        private volatile long until;
        private volatile int failures;

        void failed() {
            until = System.currentTimeMillis() + Math.min(10 * 60_000L, 60_000L << failures);
            failures = Math.min(4, failures + 1);
        }

        void clear() {
            until = 0;
            failures = 0;
        }

        boolean over(long now) {
            return now >= until;
        }
    }

    private Cosmetics() {}

    public static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("mayacraft", "textures/cosmetice/" + name + ".png");
    }

    public static CosmeticProgress progress() {
        return progress;
    }

    public static void start() {
        progress = new CosmeticProgress(MayaCraftClient.configDir().resolve("mayacraft-cosmetice.json"));
        own = progress.worn();
        // La fiecare pornire se trimite din nou ce porti: poate data trecuta site-ul nu raspundea.
        publishAt = System.currentTimeMillis() + 5000;
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer<?> r) helper.register(new Layer(r));
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> save());
    }

    /** Dupa orice schimbare din ecranul de cosmetice. */
    public static void changed() {
        own = progress.worn();
        save();
        SEND.clear();
        publishAt = System.currentTimeMillis() + 4000;
    }

    private static void save() {
        try {
            progress.save();
        } catch (IOException e) {
            MayaCraftClient.LOG.error("Nu am putut salva cosmeticele", e);
        }
    }

    // ---------- progres ----------

    public static void tick(Minecraft mc) {
        ticks++;
        if (mc.player != null && ticks % 20 == 0 && !mc.isPaused()) {
            var p = mc.player;
            double now = p.getX() + p.getY() * 3 + p.getZ() * 7 + p.getYRot() * 11 + p.getXRot() * 13;
            still = now == moved ? still + 1 : 0;
            moved = now;
            if (still < STILL_SECONDS) progress.second(LocalDate.now());
            GameType mode = mc.gameMode == null ? null : mc.gameMode.getPlayerMode();
            // In creativ nivelul si realizarile se pot da din comenzi, deci nu conteaza.
            if (mode == GameType.SURVIVAL || mode == GameType.ADVENTURE) {
                progress.level(p.experienceLevel);
                if (ticks % 100 == 0) progress.advancements(done(mc));
            }
            for (Cosmetic c : progress.fresh()) announce(mc, c);
            if (ticks % 1200 == 0) save();
        }
        if (ticks % 40 == 0) sync(mc);
    }

    public static void announce(Minecraft mc, Cosmetic c) {
        mc.gui.toastManager().addToast(new UnlockToast(c));
    }

    private static List<String> done(Minecraft mc) {
        List<String> out = new ArrayList<>();
        mc.player.connection.getAdvancements().progress().forEach((a, how) -> {
            if (how.isDone() && a.id().getNamespace().equals("minecraft") && a.value().display().isPresent()) out.add(a.id().getPath());
        });
        return out;
    }

    // ---------- ceilalti jucatori ----------

    public static Map<Slot, Cosmetic> look(UUID player) {
        Minecraft mc = Minecraft.getInstance();
        // Pe serverele fara verificare Mojang ai alt UUID decat cel al contului.
        if (player.equals(mc.getUser().getProfileId()) || mc.player != null && player.equals(mc.player.getUUID())) return own;
        Seen s = progress.share() ? OTHERS.get(player) : null;
        return s == null ? Map.of() : s.look();
    }

    private static String site() {
        String url = MayaCraftClient.setting("billing");
        return test != null ? test : url;
    }

    /** Doar pentru teste: site fals. */
    public static volatile String test;

    private static void sync(Minecraft mc) {
        long now = System.currentTimeMillis();
        String url = site();
        if (busy || url.isEmpty()) return;
        if (publishAt > 0 && now >= publishAt && SEND.over(now) && mc.gui.screen() == null | mc.player == null) {
            publishAt = 0;
            publish(mc, url);
            return;
        }
        if (!progress.share() || !READ.over(now) || mc.level == null || mc.player == null) return;
        UUID me = mc.player.getUUID();
        List<UUID> ask = new ArrayList<>();
        for (var p : mc.level.players()) {
            UUID u = p.getUUID();
            Seen s = OTHERS.get(u);
            // 4 = cont Minecraft, 3 = jucator pe un server fara verificare Mojang; restul sunt personaje ale serverului.
            if (!u.equals(me) && (u.version() == 4 || u.version() == 3) && (s == null || now - s.at() > REFRESH_MS) && ask.size() < 50) ask.add(u);
        }
        if (ask.isEmpty()) return;
        run(READ, () -> {
            var got = new BillingClient(url, "").cosmetics(ask);
            if (OTHERS.size() > 2000) OTHERS.clear();
            for (UUID u : ask) OTHERS.put(u, new Seen(Cosmetic.look(got.getOrDefault(u, Map.of())), System.currentTimeMillis()));
        });
    }

    private interface Job {
        void run() throws Exception;
    }

    /** Un singur apel odata. */
    private static void run(Pause pause, Job job) {
        busy = true;
        Thread.ofVirtual().name("MayaCraft cosmetice").start(() -> {
            try {
                job.run();
                pause.clear();
            } catch (Exception e) {
                pause.failed();
                // Ce nu s-a trimis se incearca din nou dupa pauza.
                if (pause == SEND && publishAt == 0) publishAt = System.currentTimeMillis();
                MayaCraftClient.LOG.info("Cosmeticele nu s-au putut {}: {}", pause == SEND ? "trimite" : "citi", e.getMessage());
            } finally {
                busy = false;
            }
        });
    }

    private static void publish(Minecraft mc, String url) {
        Map<String, String> worn = new HashMap<>();
        if (progress.share()) own.forEach((s, c) -> worn.put(s.id(), c.id()));
        UUID me = mc.getUser().getProfileId();
        String name = mc.getUser().getName();
        String session = mc.getUser().getAccessToken();
        var mojang = mc.services().sessionService();
        PanelStore.Login saved = PanelStore.load(KEY_FILE);
        // Nu a aparut niciodata pe site si nici nu vrea: nu trimitem nimic.
        if (worn.isEmpty() && saved == null) return;
        run(SEND, () -> {
            BillingClient site = new BillingClient(url, "");
            String owner = url + "#" + me + "#" + name;
            if (saved != null && saved.url().equals(owner)) {
                try {
                    site.cosmeticsUpdate(me, saved.key(), worn);
                    return;
                } catch (BillingClient.Unlinked e) {
                    PanelStore.clear(KEY_FILE);
                }
            }
            if (worn.isEmpty()) return;
            byte[] r = new byte[20];
            new SecureRandom().nextBytes(r);
            String nonce = HexFormat.of().formatHex(r);
            mojang.joinServer(me, session, site.proof(nonce));
            PanelStore.save(KEY_FILE, new PanelStore.Login(owner, site.cosmeticsPublish(name, nonce, worn)));
        });
    }

    // ---------- desenare ----------

    /** Pune ce poarta jucatorul in starea de desenare. Pelerina se schimba prin skin, deci se misca exact ca una obisnuita. */
    public static void dress(AvatarRenderState state, Map<Slot, Cosmetic> look) {
        state.setData(LOOK, look);
        if (look.isEmpty()) return;
        Cosmetic cape = look.get(Slot.CAPE);
        PlayerSkin s = state.skin;
        if (cape != null) {
            int frames = Integer.parseInt(cape.draw().get(1));
            String name = "pelerina_" + cape.draw().getFirst() + (frames > 1 ? "_" + (int) (state.ageInTicks / 2) % frames : "");
            ClientAsset.Texture t = new ClientAsset.ResourceTexture(Identifier.fromNamespaceAndPath("mayacraft", name), texture(name));
            state.skin = new PlayerSkin(s.body(), t, t, s.model(), s.secure());
            state.showCape = true;
        }
        Cosmetic back = look.get(Slot.BACK);
        if (back != null && back.kind().equals("or3d")) state.showCape = false;
    }

    private static final class Layer extends RenderLayer<AvatarRenderState, PlayerModel> {
        Layer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
            super(parent);
        }

        @Override
        public void submit(PoseStack pose, SubmitNodeCollector out, int light, AvatarRenderState state, float yRot, float xRot) {
            Map<Slot, Cosmetic> look = state.getDataOrDefault(LOOK, Map.of());
            Gestures.Now now = state.getDataOrDefault(Gestures.NOW, null);
            if (now != null && now.gesture().emoji() >= 0 && !state.isInvisible && !state.isSpectator) {
                out.submitCustomGeometry(pose, RenderTypes.entityCutout(EMOJI), (p, v) -> Gestures.emoji(now, state.bodyRot, new Brush(p, v, light)));
            }
            if (look.isEmpty() || state.isInvisible || state.isSpectator) return;
            float t = state.ageInTicks / 20f;
            boolean upright = !state.isVisuallySwimming && !state.isFallFlying && !state.hasPose(Pose.SLEEPING) && state.deathTime == 0;
            look.forEach((slot, c) -> {
                ModelPart at = null;
                switch (slot) {
                    case CAPE -> {
                        return;
                    }
                    case HAT -> {
                        if (!state.headEquipment.isEmpty() && !c.id().equals("aureola")) return;
                        at = getParentModel().head;
                    }
                    case BACK -> {
                        if (state.chestEquipment.has(DataComponents.GLIDER)) return;
                        at = getParentModel().body;
                    }
                    case HAND -> {
                        if (!state.leftHandItemState.isEmpty()) return;
                        at = getParentModel().leftArm;
                    }
                    default -> {
                        if (!upright) return;
                    }
                }
                pose.pushPose();
                if (at != null) at.translateAndRotate(pose);
                if (c.kind().equals("or3d")) {
                    Models.Model m = Models.of(c.draw().getFirst());
                    out.submitCustomGeometry(pose, RenderTypes.entityCutoutCull(MODELS_3D), (p, v) -> Shapes.model(m, m.solid(), slot, new Brush(p, v, light), t));
                    if (m.clear().length > 0) out.submitCustomGeometry(pose, RenderTypes.entityTranslucentCull(MODELS_3D), (p, v) -> Shapes.model(m, m.clear(), slot, new Brush(p, v, light), t));
                } else {
                    out.submitCustomGeometry(pose, RenderTypes.entityCutout(Shapes.usesModels(c) ? MODELS : OR), (p, v) -> Shapes.draw(c, new Brush(p, v, light), t));
                }
                if (slot == Slot.BALLOON) out.submitCustomGeometry(pose, RenderTypes.entityCutout(MODELS), (p, v) -> Shapes.string(c, new Brush(p, v, light), t));
                pose.popPose();
            });
        }
    }
}
