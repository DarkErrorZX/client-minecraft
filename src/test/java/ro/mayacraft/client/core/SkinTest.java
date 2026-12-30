package ro.mayacraft.client.core;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import ro.mayacraft.client.core.PanelClient.PanelException;
import ro.mayacraft.mock.MockMojang;

class SkinTest {
    private static String why(org.junit.jupiter.api.function.Executable e) {
        return assertThrows(PanelException.class, e).getMessage();
    }

    @Test
    void readsSkins() throws Exception {
        SkinFile wide = SkinFile.read(MockMojang.skin(0.3f, false, 64));
        SkinFile slim = SkinFile.read(MockMojang.skin(0.3f, true, 64));
        assertFalse(wide.slim());
        assertTrue(slim.slim());
        assertNotEquals(wide.id(), slim.id());
        // Imaginea trimisa pastreaza bratul subtire, cea desenata este opaca.
        assertEquals(slim, SkinFile.read(slim.png()).slim() ? slim : null);
        BufferedImage shown = ImageIO.read(new ByteArrayInputStream(slim.shown()));
        assertEquals(255, shown.getRGB(54, 20) >>> 24);
        assertEquals(0, shown.getRGB(40, 4) >>> 24, "palaria ramane transparenta");
    }

    @Test
    void oldSkinsGetBothArms() throws Exception {
        SkinFile f = SkinFile.read(MockMojang.skin(0.3f, false, 32));
        BufferedImage i = ImageIO.read(new ByteArrayInputStream(f.png()));
        assertEquals(64, i.getHeight());
        assertFalse(f.slim());
        for (int x = 0; x < 4; x++) {
            assertEquals(i.getRGB(4 + x, 25), i.getRGB(23 - x, 57), "picior");
            assertEquals(i.getRGB(44 + x, 25), i.getRGB(39 - x, 57), "brat");
        }
    }

    @Test
    void refusesOtherFiles() {
        assertEquals("Fișierul nu este o imagine PNG.", why(() -> SkinFile.read("salut".repeat(20).getBytes())));
        assertEquals("Skinul trebuie să aibă 64x64 pixeli.", why(() -> SkinFile.read(MockMojang.png(new BufferedImage(128, 128, 2)))));
        // Un PNG care cere 60000x60000 pixeli se refuza dupa antet.
        byte[] bomb = MockMojang.skin(0.1f, false, 64);
        ByteBuffer.wrap(bomb).putInt(16, 60000).putInt(20, 60000);
        assertEquals("Skinul trebuie să aibă 64x64 pixeli.", why(() -> SkinFile.read(bomb)));
        byte[] torn = java.util.Arrays.copyOf(MockMojang.skin(0.1f, false, 64), 60);
        assertEquals("Fișierul nu este o imagine PNG.", why(() -> SkinFile.read(torn)));
        assertEquals("Pelerina nu se poate citi.", why(() -> SkinFile.cape(MockMojang.skin(0.1f, false, 64))));
    }

    @Test
    void talksToMojang() throws Exception {
        try (MockMojang m = new MockMojang()) {
            SkinApi a = new SkinApi(MockMojang.TOKEN, m.url());
            var p = a.profile();
            assertEquals(java.util.List.of("Migrator", "Vanilla"), p.capes().stream().map(SkinApi.Cape::name).toList(), "imaginile din alta parte se sar");
            assertTrue(a.texture(p.capes().getFirst().texture()).length > 50);
            assertFalse(m.requests.getLast().contains(MockMojang.TOKEN), "sesiunea nu se trimite la imagini");
            a.skin(MockMojang.skin(0.5f, true, 64), true);
            assertTrue(m.requests.getLast().startsWith("POST /minecraft/profile/skins Bearer ") && m.requests.getLast().contains("name=\"variant\"\r\n\r\nslim\r\n"));
            assertTrue(a.cape("cape-2").capes().get(1).active());
            assertTrue(a.cape("").capes().stream().noneMatch(SkinApi.Cape::active));
            for (int[] s : new int[][] {{401, 0}, {404, 1}, {429, 2}, {500, 3}}) {
                m.status = s[0];
                assertEquals(new String[] {"Sesiunea Minecraft a expirat. Repornește jocul din launcher.", "Skinul și pelerina se schimbă doar cu un cont Minecraft cumpărat.",
                        "Prea multe schimbări. Așteaptă un minut.", "Mojang nu răspunde. Încearcă mai târziu."}[s[1]], why(a::profile));
            }
        }
        assertEquals("Skinul și pelerina se schimbă doar cu un cont Minecraft cumpărat.", why(() -> new SkinApi("0", null)));
    }
}
