package ro.mayacraft.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.core.Mjpeg;

/** Filmul din fundalul meniului. Cadrele se decodeaza pe alt fir, doar cat timp fundalul se vede. */
public final class Clip {
    private static final int W = 1280;
    private static final int H = 720;
    private static final double ONE_WAY = 9;
    private static final ExecutorService DECODER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "MayaCraft fundal");
        t.setDaemon(true);
        return t;
    });

    private record Frame(ByteBuffer pixels, int index) {}

    private static byte[] file;
    private static volatile List<int[]> frames = List.of();
    private static volatile Frame ready;
    private static volatile boolean busy;
    private static final int MAX_FAILS = 5;
    /** Un cadru gresit se sare; dupa cateva renuntam la film. */
    private static volatile int fails;
    private static GpuTexture texture;
    private static GpuTextureView view;
    private static long started;
    private static int shown = -1;
    private static int uploads;

    private Clip() {}

    /** False daca filmul nu poate fi redat; atunci raman imaginile. */
    static boolean draw(GuiGraphicsExtractor g, int w, int h, float mx, float my) {
        if (fails >= MAX_FAILS) return false;
        long now = System.nanoTime();
        if (started == 0) started = now;
        Frame f = ready;
        if (f != null) {
            upload(f);
            ready = null;
            busy = false;
        }
        int want = frames.isEmpty() ? 0 : Mjpeg.at((now - started) / 1e9, ONE_WAY, frames.size());
        if (!busy && want != shown || frames.isEmpty() && !busy) {
            busy = true;
            DECODER.execute(() -> decode(want));
        }
        if (view == null) {
            g.fill(0, 0, w, h, 0xFF07060A);
            return true;
        }
        float scale = Math.max(w / (float) W, h / (float) H) * 1.04f;
        g.pose().pushMatrix();
        g.pose().translate((w - W * scale) / 2 - mx * W * scale * 0.035f, (h - H * scale) / 2 - my * H * scale * 0.035f);
        g.pose().scale(scale, scale);
        g.blit(view, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR), 0, 0, W, H, 0, 1, 0, 1);
        g.pose().popMatrix();
        return true;
    }

    private static void decode(int want) {
        try {
            if (file == null) {
                try (InputStream in = Clip.class.getResourceAsStream("/assets/mayacraft/clip/meniu.mjpg")) {
                    if (in == null) throw new IOException("lipseste filmul");
                    file = in.readAllBytes();
                }
                frames = Mjpeg.frames(file);
                want = frames.size() - 1;
            }
            int[] at = frames.get(want);
            ByteBuffer jpeg = MemoryUtil.memAlloc(at[1]);
            try (MemoryStack stack = MemoryStack.stackPush()) {
                jpeg.put(file, at[0], at[1]).flip();
                var iw = stack.mallocInt(1);
                var ih = stack.mallocInt(1);
                ByteBuffer rgba = STBImage.stbi_load_from_memory(jpeg, iw, ih, stack.mallocInt(1), 4);
                if (rgba == null) throw new IOException(STBImage.stbi_failure_reason());
                if (iw.get(0) != W || ih.get(0) != H) {
                    STBImage.stbi_image_free(rgba);
                    throw new IOException("marime gresita");
                }
                ready = new Frame(rgba, want);
            } finally {
                MemoryUtil.memFree(jpeg);
            }
        } catch (IOException | RuntimeException | LinkageError | OutOfMemoryError e) {
            fails++;
            busy = false;
            MayaCraftClient.LOG.warn("Un cadru din fundalul animat nu poate fi redat ({} din {})", fails, MAX_FAILS, e);
        }
    }

    private static void upload(Frame f) {
        try {
            var device = RenderSystem.getDevice();
            if (texture == null) {
                texture = device.createTexture("MayaCraft fundal", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, W, H, 1, 1);
                view = device.createTextureView(texture);
            }
            device.createCommandEncoder().writeToTexture(texture, f.pixels(), 0, 0, 0, 0, W, H);
            shown = f.index();
            uploads++;
        } finally {
            STBImage.stbi_image_free(f.pixels());
        }
    }

    /** Pentru teste: cate cadre au ajuns pe ecran. */
    public static int uploads() {
        return uploads;
    }
}
