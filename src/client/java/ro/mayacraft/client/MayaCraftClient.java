package ro.mayacraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ro.mayacraft.client.core.Anim;
import ro.mayacraft.client.core.ClickCounter;
import ro.mayacraft.client.core.ClientConfig;
import ro.mayacraft.client.core.ModGuard;
import ro.mayacraft.client.core.Module;
import ro.mayacraft.client.hud.Hud;
import ro.mayacraft.client.ui.ModulesScreen;

public final class MayaCraftClient implements ClientModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("MayaCraft");
    public static final ClickCounter LEFT = new ClickCounter();
    public static final ClickCounter RIGHT = new ClickCounter();
    private static final Anim ZOOM = new Anim(1, 14);
    private static ClientConfig config;
    private static KeyMapping menuKey;
    private static KeyMapping zoomKey;
    private static KeyMapping freecamKey;
    private static ModGuard guard;
    private static volatile List<ModGuard.Entry> mods = List.of();
    private static boolean holdingSprint;
    private static boolean zooming;
    private static boolean smoothBefore;

    public static ClientConfig config() {
        return config;
    }

    public static Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    public static String version() {
        return FabricLoader.getInstance().getModContainer("mayacraft").orElseThrow().getMetadata().getVersion().getFriendlyString();
    }

    /** Setarile puse in gradle.properties la construire: server, panel, discord... */
    public static String setting(String name) {
        return FabricLoader.getInstance().getModContainer("mayacraft").orElseThrow().getMetadata().getCustomValue("mayacraft:" + name).getAsString().strip();
    }

    public static void saveConfig() {
        try {
            config.save();
        } catch (IOException e) {
            LOG.error("Nu am putut salva setarile", e);
        }
    }

    public static List<ModGuard.Entry> mods() {
        return mods;
    }

    public static int modWarnings() {
        return (int) mods.stream().filter(e -> e.status() != ModGuard.Status.KNOWN).count();
    }

    public static void approveMods() throws IOException {
        guard.approve(mods);
        scanMods();
    }

    private static void scanMods() throws IOException {
        mods = guard.scan();
    }

    /** Cu cat se inmulteste FOV-ul in cadrul curent. */
    public static float zoomFactor() {
        return ZOOM.get(System.nanoTime());
    }

    @Override
    public void onInitializeClient() {
        config = ClientConfig.load(configDir().resolve("mayacraft.json"));
        if (config.serverAddress.isBlank()) {
            config.serverAddress = setting("server");
        }
        guard = new ModGuard(FabricLoader.getInstance().getGameDir().resolve("mods"), configDir().resolve("mayacraft-mods.json"));
        try {
            scanMods();
        } catch (IOException e) {
            LOG.error("Nu am putut verifica modurile", e);
        }
        ResourceLoader.registerBuiltinPack(Identifier.fromNamespaceAndPath("mayacraft", "mayacraft_ui"),
                FabricLoader.getInstance().getModContainer("mayacraft").orElseThrow(), Component.literal("MayaCraft UI"), PackActivationType.DEFAULT_ENABLED);
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("mayacraft", "main"));
        menuKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.mayacraft.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, category));
        zoomKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.mayacraft.zoom", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C, category));
        freecamKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.mayacraft.freecam", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, category));
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath("mayacraft", "hud"), (g, delta) -> Hud.renderAll(g));
        HudElementRegistry.replaceElement(VanillaHudElements.STATUS_EFFECTS, vanilla -> (g, delta) -> {
            if (!config.on(Module.EFFECTS)) vanilla.render(g, delta);
        });
        Reconnect.register();
        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> AnyVersion.useAutoDetect());
        Discord.start();
        ClientTickEvents.END_CLIENT_TICK.register(MayaCraftClient::tick);
    }

    private static void tick(Minecraft mc) {
        ServerStatus.tick();
        Host.tick(mc);
        Reconnect.tick(mc);
        Discord.tick(mc);
        while (menuKey.consumeClick()) {
            if (mc.screen == null) mc.setScreen(new ModulesScreen(null));
        }
        while (freecamKey.consumeClick()) Freecam.toggle(mc);
        Freecam.tick(mc);
        boolean sprint = config.on(Module.SPRINT) && mc.player != null && mc.screen == null;
        if (sprint) mc.options.keySprint.setDown(true);
        else if (holdingSprint) mc.options.keySprint.setDown(false);
        holdingSprint = sprint;

        boolean zoom = config.on(Module.ZOOM) && mc.player != null && mc.screen == null && zoomKey.isDown();
        if (zoom && !zooming) {
            smoothBefore = mc.options.smoothCamera;
            mc.options.smoothCamera = true;
        } else if (!zoom && zooming) {
            mc.options.smoothCamera = smoothBefore;
        }
        zooming = zoom;
        ZOOM.to(zoom ? 0.25 : 1);
    }
}
