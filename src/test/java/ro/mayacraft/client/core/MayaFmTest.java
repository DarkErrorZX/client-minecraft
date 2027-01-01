package ro.mayacraft.client.core;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.mayacraft.mock.MockMayaFm;

class MayaFmTest {
    @Test
    void readsAndCommands(@TempDir Path dir) throws Exception {
        try (MockMayaFm m = new MockMayaFm(dir)) {
            MayaFm a = new MayaFm(m.file, null);
            assertTrue(a.present());
            assertEquals(new MayaFm.Song("Sweden", "C418", "https://i.ytimg.com/vi/0/hqdefault.jpg", 215), a.state().song());
            assertEquals(0.8, a.state().volume());
            a.send("toggle", null);
            a.send("volume", 0.4);
            a.send("search", "ana \"x\"");
            a.send("play", 2);
            assertEquals(List.of("{\"do\":\"toggle\"}", "{\"do\":\"volume\",\"value\":0.4}", "{\"do\":\"search\",\"value\":\"ana \\\"x\\\"\"}", "{\"do\":\"play\",\"value\":2}"), m.commands);
            m.query = "ana";
            assertEquals(9, a.state().results().size());
            // Cheia veche, de la o pornire dinainte.
            m.write("f".repeat(64));
            assertThrows(IOException.class, a::state);
            assertEquals(1, m.refused);
            for (String bad : new String[] {"", "{}", "[]", "{\"port\":99999,\"token\":\"" + MockMayaFm.TOKEN + "\"}", "{\"port\":80,\"token\":\"a\\r\\nb\"}"}) {
                Files.writeString(m.file, bad);
                assertThrows(IOException.class, a::state, bad);
            }
        }
        MayaFm gone = new MayaFm(dir.resolve("minecraft.json"), null);
        assertFalse(gone.present());
        assertThrows(IOException.class, gone::state);
    }

    @Test
    void distrustsAnswers() throws Exception {
        var s = MayaFm.parse("{\"title\":\"\u00a7cRosu\\n" + "x".repeat(300) + "\",\"volume\":9,\"position\":-3,\"results\":[]}");
        assertTrue(s.song().title().startsWith("cRosux"));
        assertEquals(200, s.song().title().length());
        assertEquals(2, s.volume());
        assertEquals(0, s.position());
        for (String bad : new String[] {"", "[]", "{}", "{\"results\":[1]}", "{\"results\":[],\"title\":{}}"}) assertThrows(IOException.class, () -> MayaFm.parse(bad), bad);
    }

    @Test
    void coversOnlyFromKnownPlaces() {
        for (String ok : new String[] {"https://i.ytimg.com/vi/a/hqdefault.jpg", "https://i1.sndcdn.com/a-large.jpg", "https://lh3.googleusercontent.com/a", "https://yt3.ggpht.com/a"}) assertTrue(MayaFm.known(ok), ok);
        for (String bad : new String[] {"", "http://i.ytimg.com/a", "https://ytimg.com.rau.ro/a", "https://rauytimg.com/a", "https://i.ytimg.com:8080/a", "https://a@i.ytimg.com/a", "https://127.0.0.1/a", "file:///etc/passwd", "https://i.ytimg.com\\@rau.ro/"}) assertFalse(MayaFm.known(bad), bad);
    }

    @Test
    void cutsTheBlackBars() throws Exception {
        BufferedImage i = ImageIO.read(new ByteArrayInputStream(MayaFm.square(MockMayaFm.cover(1))));
        assertEquals(MayaFm.COVER, i.getWidth());
        assertEquals(MayaFm.COVER, i.getHeight());
        assertTrue((i.getRGB(48, 1) & 0xFFFFFF) > 0x303030, "a ramas banda neagra");
        assertThrows(IOException.class, () -> MayaFm.square("salut".getBytes()));
        ByteArrayOutputStream big = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2400, 10, BufferedImage.TYPE_INT_RGB), "png", big);
        assertThrows(IOException.class, () -> MayaFm.square(big.toByteArray()));
    }

    @Test
    void timeAndPlaces() {
        assertEquals("3:05", MayaFm.time(185.9));
        assertEquals("1:02:05", MayaFm.time(3725));
        assertEquals(Path.of("C:/r", "Maya FM", "minecraft.json"), MayaFm.file("Windows 11", "C:/u", "C:/r"));
        assertEquals(Path.of("/h/Library/Application Support/Maya FM/minecraft.json"), MayaFm.file("Mac OS X", "/h", null));
        assertEquals(Path.of("/h/.config/Maya FM/minecraft.json"), MayaFm.file("Linux", "/h", null));
    }
}
