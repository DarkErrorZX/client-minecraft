package ro.mayacraft.client.cosmetic;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import ro.mayacraft.client.Host;
import ro.mayacraft.client.MayaCraftClient;
import ro.mayacraft.client.core.PanelClient.PanelException;
import ro.mayacraft.client.core.SkinApi;
import ro.mayacraft.client.core.SkinFile;

/** Skinul jucatorului de la acest calculator, gasit dupa contul lui, si colectia lui de skinuri. */
public final class Skins {
    /** Un skin din dosarul jucatorului. */
    public record Mine(String name, SkinFile file) {}

    /** O pelerina a contului; texture este gata de desenat. */
    public record Cape(String id, String name, ClientAsset.Texture texture, boolean active) {}

    private static final int MAX = 200;
    private static final Set<String> READY = new HashSet<>();
    private static boolean asked;
    private static Supplier<PlayerSkin> found;
    /** Ce a ales jucatorul acum; serverele il afla abia la urmatoarea intrare. */
    private static PlayerSkin chosen;
    private static List<Cape> capes;
    /** Doar pentru teste: Mojang fals si sesiunea lui. */
    public static volatile String test;
    public static volatile String testToken;

    private Skins() {}

    public static PlayerSkin own() {
        Minecraft mc = Minecraft.getInstance();
        if (!asked) {
            asked = true;
            // Profilul poate astepta dupa Mojang, deci nu pe firul care deseneaza.
            Thread.ofVirtual().name("MayaCraft skin").start(() -> {
                GameProfile p = mc.getGameProfile();
                String name = mc.getUser().getName();
                try {
                    if (!has(p) && name.matches("\\w{2,16}")) p = mc.services().profileResolver().fetchByName(name).filter(Skins::has).orElse(p);
                } catch (RuntimeException e) {
                    MayaCraftClient.LOG.info("Skinul nu s-a gasit dupa nume: {}", e.toString());
                }
                GameProfile use = p;
                mc.execute(() -> found = mc.getSkinManager().createLookup(use, false));
            });
        }
        return chosen != null ? chosen : found != null ? found.get() : DefaultPlayerSkin.get(mc.getUser().getProfileId());
    }

    private static boolean has(GameProfile p) {
        return p.properties().containsKey("textures");
    }

    /** Skinul tau in lume; null = cel dat de server. Un server fara verificare Mojang nu stie skinul nimanui. */
    public static PlayerSkin inWorld(GameProfile seen) {
        return chosen != null ? chosen : has(seen) ? null : own();
    }

    // ---------- colectia ----------

    public static Path folder() {
        return MayaCraftClient.configDir().resolve("mayacraft-skinuri");
    }

    /** Cele mai noi intai; fisierele care nu sunt skinuri se sar. */
    public static List<Mine> list() throws IOException {
        Files.createDirectories(folder());
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> d = Files.newDirectoryStream(folder(), f -> f.toString().toLowerCase(java.util.Locale.ROOT).endsWith(".png"))) {
            for (Path f : d) if (Files.isRegularFile(f)) files.add(f);
        }
        Map<Path, Long> when = new HashMap<>();
        for (Path f : files) when.put(f, Files.getLastModifiedTime(f).toMillis());
        files.sort(Comparator.comparing((Path f) -> -when.get(f)).thenComparing(Path::toString));
        List<Mine> out = new ArrayList<>();
        for (Path f : files.subList(0, Math.min(MAX, files.size()))) {
            try {
                String name = f.getFileName().toString();
                out.add(new Mine(name.substring(0, name.length() - 4), read(f)));
            } catch (IOException e) {
                MayaCraftClient.LOG.info("Nu este skin: {}", f.getFileName());
            }
        }
        return out;
    }

    private static SkinFile read(Path f) throws IOException {
        if (Files.size(f) > SkinFile.MAX_BYTES) throw new PanelException("Fișierul nu este o imagine PNG.");
        return SkinFile.read(Files.readAllBytes(f));
    }

    /** Copiaza un PNG in colectie; intoarce ce a adaugat. */
    public static SkinFile add(Path from) throws IOException {
        SkinFile s = read(from);
        for (Mine m : list()) if (m.file().id().equals(s.id())) return s;
        String name = from.getFileName().toString().replaceFirst("(?i)\\.png$", "").replaceAll("[^\\p{L}\\p{N} _-]", "").strip();
        if (name.isEmpty()) name = "skin";
        if (name.length() > 40) name = name.substring(0, 40).strip();
        Path to = folder().resolve(name + ".png");
        for (int i = 2; Files.exists(to); i++) to = folder().resolve(name + " " + i + ".png");
        Path tmp = Files.createTempFile(folder(), "nou", ".tmp");
        Files.write(tmp, s.png());
        Files.move(tmp, to, StandardCopyOption.REPLACE_EXISTING);
        return s;
    }

    public static PlayerSkin of(SkinFile f, boolean slim) {
        PlayerSkin now = own();
        return PlayerSkin.insecure(texture("skin/" + f.id(), f.shown()), now.cape(), now.elytra(), slim ? PlayerModelType.SLIM : PlayerModelType.WIDE);
    }

    /** null = fara pelerina. */
    public static PlayerSkin with(Cape c) {
        PlayerSkin now = own();
        return PlayerSkin.insecure(now.body(), c == null ? null : c.texture(), null, now.model());
    }

    /** Se cheama de pe firul jocului; aceeasi imagine se urca o singura data pe placa video. */
    private static ClientAsset.Texture texture(String name, byte[] png) {
        Identifier id = Identifier.fromNamespaceAndPath("mayacraft", name);
        if (READY.add(name)) {
            try (NativeImage image = NativeImage.read(png)) {
                Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(TextureResources.from2dImage(id::toString, image)));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
        return new ClientAsset.DownloadedTexture(id, "");
    }

    // ---------- Mojang ----------

    private static SkinApi api() throws PanelException {
        return new SkinApi(test != null ? testToken : Minecraft.getInstance().getUser().getAccessToken(), test);
    }

    /** Pelerinele contului sau null cat timp nu s-au citit. */
    public static List<Cape> capes() {
        return capes;
    }

    public static void loadCapes(Runnable done, Consumer<String> failed) {
        Host.async(() -> {
            SkinApi a = api();
            return images(a, a.profile());
        }, l -> {
            keep(l);
            done.run();
        }, failed);
    }

    public static void use(SkinFile f, boolean slim, Runnable done, Consumer<String> failed) {
        Host.async(() -> api().skin(f.png(), slim), p -> {
            chosen = of(f, slim);
            done.run();
        }, failed);
    }

    public static void use(Cape c, Runnable done, Consumer<String> failed) {
        Host.async(() -> api().cape(c == null ? "" : c.id()), p -> {
            chosen = with(c);
            if (capes != null) capes = capes.stream().map(o -> new Cape(o.id(), o.name(), o.texture(), c != null && o.id().equals(c.id()))).toList();
            done.run();
        }, failed);
    }

    private record Image(SkinApi.Cape cape, byte[] png) {}

    private static List<Image> images(SkinApi a, SkinApi.Profile p) throws InterruptedException {
        List<Image> out = new ArrayList<>();
        for (SkinApi.Cape c : p.capes()) {
            try {
                out.add(new Image(c, a.texture(c.texture())));
            } catch (IOException e) {
                MayaCraftClient.LOG.info("Pelerina {} nu s-a putut citi: {}", c.name(), e.getMessage());
            }
        }
        return out;
    }

    private static void keep(List<Image> images) {
        capes = images.stream().map(i -> new Cape(i.cape().id(), i.cape().name(), texture("cape/" + SkinFile.hash(i.png()), i.png()), i.cape().active())).toList();
    }
}
