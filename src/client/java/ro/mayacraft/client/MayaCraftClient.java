package ro.mayacraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ro.mayacraft.client.core.Anim;
import ro.mayacraft.client.core.ClickCounter;
import ro.mayacraft.client.core.ClientConfig;
import ro.mayacraft.client.core.ModGuard;
import ro.mayacraft.client.core.Lang;
import ro.mayacraft.client.core.Module;
import ro.mayacraft.client.cosmetic.Cosmetics;
import ro.mayacraft.client.cosmetic.Gestures;
import ro.mayacraft.client.desk.Desk;
import ro.mayacraft.client.hud.Hud;
import ro.mayacraft.client.ui.GesturesScreen;
import ro.mayacraft.client.ui.ModulesScreen;
import ro.mayacraft.client.ui.MusicScreen;

public final class MayaCraftClient implements ClientModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("MayaCraft");
    public static final ClickCounter LEFT = new ClickCounter();
    public static final ClickCounter RIGHT = new ClickCounter();
    private static final Anim ZOOM = new Anim(1, 14);
    private static ClientConfig config;
    private static KeyMapping gesturesKey;
    private static KeyMapping menuKey;
    private static KeyMapping deskKey;
    private static KeyMapping zoomKey;
    private static KeyMapping freecamKey;
    private static KeyMapping musicKey;
    private static KeyMapping musicToggleKey;
    private static KeyMapping musicNextKey;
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

    public static ModGuard guard() {
        return guard;
    }

    /** Fisierul din care ruleaza clientul nostru; el nu este publicat pe Modrinth. */
    public static String ownFile() {
        var origin = FabricLoader.getInstance().getModContainer("mayacraft").orElseThrow().getOrigin();
        return origin.getKind() == net.fabricmc.loader.api.metadata.ModOrigin.Kind.PATH ? origin.getPaths().getFirst().getFileName().toString() : "";
    }

    private static void scanMods() throws IOException {
        mods = guard.scan();
    }

    public static boolean isGesturesKey(net.minecraft.client.input.KeyEvent e) {
        return gesturesKey.matches(e);
    }

    /** Cu cat se inmulteste FOV-ul in cadrul curent. */
    public static float zoomFactor() {
        return ZOOM.get(System.nanoTime());
    }

    public static void language(String code) {
        Lang.use(code);
        config.language = Lang.code();
        saveConfig();
    }

    @Override
    public void onInitializeClient() {
        config = ClientConfig.load(configDir().resolve("mayacraft.json"));
        Lang.use(config.language);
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
        menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mayacraft.menu", InputConstants.Type.KEYBOARD, InputConstants.KEY_RSHIFT, category));
        deskKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mayacraft.desk", InputConstants.Type.KEYBOARD, InputConstants.KEY_B, category));
        zoomKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mayacraft.zoom", InputConstants.Type.KEYBOARD, InputConstants.KEY_C, category));
        freecamKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mayacraft.freecam", InputConstants.Type.KEYBOARD, InputConstants.KEY_V, category));
        gesturesKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mayacraft.gestures", InputConstants.Type.KEYBOARD, InputConstants.KEY_H, category));
        musicKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mayacraft.music", InputConstants.Type.KEYBOARD, InputConstants.KEY_N, category));
        musicToggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mayacraft.music_toggle", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category));
        musicNextKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mayacraft.music_next", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category));
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath("mayacraft", "hud"), Hud::renderAll);
        HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath("mayacraft", "desk"), Desk::renderPinned);
        HudElementRegistry.replaceElement(VanillaHudElements.MOB_EFFECTS, vanilla -> g -> {
            if (!config.on(Module.EFFECTS)) vanilla.extractRenderState(g);
        });
        Reconnect.register();
        ro.mayacraft.client.ui.PauseStage.register();
        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> AnyVersion.useAutoDetect());
        Discord.start();
        Music.start();
        Cosmetics.start();
        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> Updates.check());
        ClientTickEvents.END_CLIENT_TICK.register(MayaCraftClient::tick);
    }

    private static void tick(Minecraft mc) {
        ServerStatus.tick();
        Host.tick(mc);
        Reconnect.tick(mc);
        Discord.tick(mc);
        Cosmetics.tick(mc);
        Friends.tick(mc);
        Gestures.tick(mc);
        ro.mayacraft.client.cosmetic.Skins.tick(mc);
        Music.tick(mc);
        while (musicKey.consumeClick()) {
            if (mc.gui.screen() == null) mc.gui.setScreen(new MusicScreen(null));
        }
        while (musicToggleKey.consumeClick()) Music.send("toggle", null);
        while (musicNextKey.consumeClick()) Music.send("next", null);
        while (gesturesKey.consumeClick()) {
            if (mc.gui.screen() == null) mc.gui.setScreen(new GesturesScreen(null));
        }
        while (menuKey.consumeClick()) {
            if (mc.gui.screen() == null) mc.gui.setScreen(new ModulesScreen(null));
        }
        while (deskKey.consumeClick()) {
            if (mc.gui.screen() == null) Desk.open(null, null);
        }
        Desk.tick();
        while (freecamKey.consumeClick()) Freecam.toggle(mc);
        Freecam.tick(mc);
        boolean sprint = config.on(Module.SPRINT) && mc.player != null && mc.gui.screen() == null;
        if (sprint) mc.options.keySprint.setDown(true);
        else if (holdingSprint) mc.options.keySprint.setDown(false);
        holdingSprint = sprint;

        boolean zoom = config.on(Module.ZOOM) && mc.player != null && mc.gui.screen() == null && zoomKey.isDown();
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
