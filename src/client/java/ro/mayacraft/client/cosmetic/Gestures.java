package ro.mayacraft.client.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.PlayerModelPart;
import org.joml.Quaternionf;
import ro.mayacraft.client.core.Gesture;
import ro.mayacraft.client.core.Gesture.Bone;
import ro.mayacraft.client.core.Lang;

/**
 * Gesturile jucatorilor. Se trimit prin setarea vanilla a straturilor de skin, pe care orice server o da mai departe tuturor:
 * are 7 straturi si un bit nefolosit. Bitul liber inseamna "gest", ceilalti 7 sunt codul lui, pentru cateva tick-uri; apoi
 * straturile revin. Asa se vad pe orice server, fara plugin si fara site.
 */
public final class Gestures {
    /** Ce face jucatorul acum: gestul, secundele de la inceput, cat de tare se aplica si incotro priveste camera. */
    public record Now(Gesture gesture, float time, float weight, float camera) {}

    public static final RenderStateDataKey<Now> NOW = RenderStateDataKey.create(() -> "mayacraft:gest");
    public static final int FLAG = 0x80;
    private static final int PULSE_TICKS = 8;
    private static final float FADE = 0.2f;
    /** Cateva tick-uri in care ultima miscare de dinainte nu opreste gestul. */
    private static final int GRACE = 8;

    private static final class Play {
        final Gesture gesture;
        final long start = System.nanoTime();
        int ticks;
        double x;
        double z;
        /** secunda la care s-a oprit */
        float end;

        Play(Gesture g) {
            gesture = g;
            end = g.seconds();
        }

        float time() {
            return (System.nanoTime() - start) / 1e9f;
        }
    }

    private static final Map<UUID, Play> PLAYING = new ConcurrentHashMap<>();
    /** Straturile adevarate ale skinului cat se trimite un cod. */
    private static final Map<UUID, Byte> LAYERS = new ConcurrentHashMap<>();
    /** Octetul din tick-ul trecut: un gest incepe cand se schimba. */
    private static final Map<UUID, Byte> RAW = new ConcurrentHashMap<>();
    private static int pulse;
    private static int wait;
    /** Gestul cerut cat inca se trimitea cel dinainte. */
    private static Gesture next;
    private static boolean tellSkin;
    private static CameraType before;

    private Gestures() {}

    /** Porneste gestul jucatorului de la acest calculator. */
    public static void play(Minecraft mc, Gesture g) {
        if (mc.player == null) return;
        if (!calm(mc.player)) {
            mc.player.sendOverlayMessage(Component.literal(Lang.t("Stai în picioare, pe loc, ca să faci un gest.")));
            return;
        }
        if (wait > 0) {
            next = g;
            return;
        }
        PLAYING.put(mc.player.getUUID(), new Play(g));
        wait = PULSE_TICKS + 4;
        if (before == null && mc.options.getCameraType() == CameraType.FIRST_PERSON) {
            before = CameraType.FIRST_PERSON;
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }
        if (Cosmetics.progress().share()) {
            send(mc, FLAG | g.code());
            pulse = PULSE_TICKS;
        }
    }

    /** Le spune celor cu MayaCraft din jur sa caute din nou skinul tau. */
    public static void skinChanged() {
        tellSkin = true;
    }

    public static Gesture playing(UUID player) {
        Play p = PLAYING.get(player);
        return p == null || p.time() >= p.end ? null : p.gesture;
    }

    private static void send(Minecraft mc, int layers) {
        ClientInformation i = mc.options.buildPlayerInformation();
        if (layers >= 0) {
            i = new ClientInformation(i.language(), i.viewDistance(), i.chatVisibility(), i.chatColors(), layers, i.mainHand(), i.textFilteringEnabled(), i.allowsListing(), i.particleStatus());
        }
        mc.player.connection.send(new ServerboundClientInformationPacket(i));
    }

    private static boolean calm(AbstractClientPlayer p) {
        return p.isAlive() && !p.isPassenger() && !p.isFallFlying() && !p.isSpectator() && p.getPose() == Pose.STANDING;
    }

    public static void tick(Minecraft mc) {
        if (wait > 0) wait--;
        if (mc.level == null || mc.player == null) {
            next = null;
            tellSkin = false;
            PLAYING.clear();
            LAYERS.clear();
            RAW.clear();
            pulse = 0;
            camera(mc);
            return;
        }
        if (pulse > 0 && --pulse == 0) send(mc, -1);
        if (wait == 0 && next != null) {
            Gesture g = next;
            next = null;
            play(mc, g);
        } else if (wait == 0 && tellSkin) {
            tellSkin = false;
            send(mc, FLAG | Gesture.SKIN_CODE);
            pulse = PULSE_TICKS;
            wait = PULSE_TICKS + 4;
        }
        for (AbstractClientPlayer p : mc.level.players()) {
            UUID u = p.getUUID();
            byte raw = ((AvatarLayers) p).mayacraft$layers();
            Byte last = RAW.put(u, raw);
            if (raw >= 0) {
                LAYERS.put(u, raw);
            } else if (p == mc.player || last != null && last == raw) {
                // al meu sau deja pornit
            } else if ((raw & 0x7F) == Gesture.SKIN_CODE) {
                Skins.again(p.getGameProfile());
            } else if (Cosmetics.progress().share()) {
                Gesture g = Gesture.byCode(raw & 0x7F);
                if (g != null) PLAYING.put(u, new Play(g));
            }
            Play play = PLAYING.get(u);
            if (play == null) continue;
            play.ticks++;
            float t = play.time();
            if (t >= play.end) {
                PLAYING.remove(u, play);
                continue;
            }
            double moved = play.ticks == 1 ? 0 : Math.hypot(p.getX() - play.x, p.getZ() - play.z);
            play.x = p.getX();
            play.z = p.getZ();
            if (play.ticks > GRACE && (moved > 0.02 || p.isSwinging() || p.hurtTime > 0 || !calm(p))) play.end = Math.min(play.end, t + FADE);
            particles(mc, p, play, t);
        }
        if (LAYERS.size() > 1000) {
            LAYERS.keySet().removeIf(u -> mc.level.getPlayerByUUID(u) == null);
            RAW.keySet().removeIf(u -> mc.level.getPlayerByUUID(u) == null);
        }
        PLAYING.keySet().removeIf(u -> mc.level.getPlayerByUUID(u) == null);
        if (!PLAYING.containsKey(mc.player.getUUID())) camera(mc);
    }

    /** La sfarsit camera revine, daca jucatorul nu a schimbat-o intre timp. */
    private static void camera(Minecraft mc) {
        if (before == null) return;
        if (mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK) mc.options.setCameraType(before);
        before = null;
    }

    private static void particles(Minecraft mc, AbstractClientPlayer p, Play play, float t) {
        var r = p.getRandom();
        double x = p.getX() + (r.nextDouble() - 0.5) * 0.9;
        double z = p.getZ() + (r.nextDouble() - 0.5) * 0.9;
        if (play.gesture.id().equals("kiss") && t > 0.8f && play.ticks % 3 == 0) {
            double yaw = Math.toRadians(p.getYRot());
            mc.level.addParticle(ParticleTypes.HEART, p.getX() - Math.sin(yaw) * t * 0.8, p.getY() + 1.5, p.getZ() + Math.cos(yaw) * t * 0.8, 0, 0, 0);
        } else if (play.gesture.pageTitle().equals("Dansuri") && play.ticks % 14 == 0) {
            mc.level.addParticle(ParticleTypes.NOTE, x, p.getY() + 2.1, z, r.nextDouble(), 0, 0);
        }
    }

    // ---------- desenare ----------

    public static void extract(AbstractClientPlayer p, AvatarRenderState state) {
        UUID u = p.getUUID();
        if (((AvatarLayers) p).mayacraft$layers() < 0) {
            byte b = LAYERS.getOrDefault(u, (byte) 0x7F);
            state.showHat = shown(b, PlayerModelPart.HAT);
            state.showJacket = shown(b, PlayerModelPart.JACKET);
            state.showLeftPants = shown(b, PlayerModelPart.LEFT_PANTS_LEG);
            state.showRightPants = shown(b, PlayerModelPart.RIGHT_PANTS_LEG);
            state.showLeftSleeve = shown(b, PlayerModelPart.LEFT_SLEEVE);
            state.showRightSleeve = shown(b, PlayerModelPart.RIGHT_SLEEVE);
            state.showCape = shown(b, PlayerModelPart.CAPE);
        }
        Play play = PLAYING.get(u);
        Now now = null;
        if (play != null && calm(p)) {
            float t = play.time();
            float w = Math.min(t, play.end - t) / FADE;
            if (w > 0) now = new Now(play.gesture, t, Math.min(1, w), Minecraft.getInstance().gameRenderer.mainCamera().yRot());
        }
        state.setData(NOW, now);
    }

    private static boolean shown(byte layers, PlayerModelPart part) {
        return (layers & part.getMask()) != 0;
    }

    /** Corpul intreg: radacina si soldul din animatie, inainte de desenarea modelului, deci se misca si tot ce poarta. */
    public static void body(AvatarRenderState state, PoseStack pose) {
        Now n = state.getDataOrDefault(NOW, null);
        if (n == null || n.gesture().emoji() >= 0) return;
        whole(n, Bone.ROOT, 0, pose);
        whole(n, Bone.HIP, 11.25f / 16, pose);
    }

    private static void whole(Now n, Bone b, float pivot, PoseStack pose) {
        if (!n.gesture().moves(b)) return;
        float[] k = new float[6];
        n.gesture().sample(b, n.time(), k);
        float w = n.weight();
        // O tura completa nu se intoarce inapoi cand se stinge gestul.
        for (int i = 0; i < 3; i++) if (w < 1) k[i] -= 360 * Math.round(k[i] / 360);
        pose.translate(-k[3] * w / 16, k[4] * w / 16 + pivot, k[5] * w / 16);
        pose.rotate(new Quaternionf().rotationZYX(rad(k[2] * w), rad(-k[1] * w), rad(-k[0] * w)));
        pose.translate(0, -pivot, 0);
    }

    public static void limbs(PlayerModel m, AvatarRenderState state) {
        Now n = state.getDataOrDefault(NOW, null);
        if (n == null || n.gesture().emoji() >= 0) return;
        limb(n, Bone.HEAD, m.head, true);
        limb(n, Bone.RIGHT_ARM, m.rightArm, false);
        limb(n, Bone.LEFT_ARM, m.leftArm, false);
        limb(n, Bone.RIGHT_LEG, m.rightLeg, false);
        limb(n, Bone.LEFT_LEG, m.leftLeg, false);
    }

    /** Capul se aduna la privire; mainile si picioarele trec cu totul la animatie. */
    private static void limb(Now n, Bone b, ModelPart p, boolean add) {
        if (!n.gesture().moves(b)) return;
        float[] k = new float[6];
        n.gesture().sample(b, n.time(), k);
        float w = n.weight();
        float keep = add ? 1 : 1 - w;
        p.xRot = p.xRot * keep + rad(k[0]) * w;
        p.yRot = p.yRot * keep + rad(k[1]) * w;
        p.zRot = p.zRot * keep + rad(k[2]) * w;
        float s = w / 0.9375f;
        p.x += k[3] * s;
        p.y -= k[4] * s;
        p.z += k[5] * s;
    }

    private static float rad(float deg) {
        return (float) Math.toRadians(deg);
    }

    /** Emoji-ul de deasupra capului (si a numelui), mereu cu fata la camera. */
    static void emoji(Now n, float bodyRot, boolean named, Brush b) {
        float t = n.time();
        double grow = t < 0.3 ? 1 + 0.35 * Math.sin(t / 0.3 * Math.PI) : 1;
        double size = 14 * n.weight() * grow;
        b.push().move(0, (named ? -28 : -21) - 0.8 * Math.sin(t * 3), 0).ry(180 - bodyRot + n.camera()).rz(6 * Math.sin(t * 5));
        b.picture(size, n.gesture().emoji() % 8 * 12 + 1, n.gesture().emoji() / 8 * 12 + 1, 10, 96, 48).pop();
    }
}
