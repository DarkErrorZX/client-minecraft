package ro.mayacraft.client.core;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import ro.mayacraft.mock.MockBilling;

class BillingTest {
    @Test void linksThenReads() throws Exception {
        try (MockBilling m = new MockBilling()) {
            BillingClient guest = new BillingClient(m.url() + "/", "");
            var s = guest.start("Ana & Bob - Linux");
            assertEquals("BCDF-GH23", s.code());
            assertEquals(m.url() + "/index.php?m=mayaclient&cod=BCDF-GH23", s.page().toString());
            assertEquals("POST start name=Ana+%26+Bob+-+Linux", m.requests.getFirst());
            assertEquals("pending", guest.poll(s).state());
            m.state = "ok";
            BillingClient c = new BillingClient(m.url(), guest.poll(s).token());
            assertEquals("MayaCraft", c.account().site());
            assertEquals("srv0", c.services().getFirst().panel());
            assertTrue(c.renew(1).credit());
            assertTrue(c.pay(7).paid());
            assertEquals(0, c.invoices().size());
            assertEquals("offline", c.status(1).state());
            assertEquals(-1, c.status(1).online());
            c.power(1, "start");
            assertEquals("POST power id=1&signal=start", m.requests.getLast());
            assertEquals(3, c.status(1).online());
            assertEquals(new BillingClient.Info("123456789012345678", "https://mayacraft.biz/intra", ""), guest.info());
            assertEquals(new BillingClient.Ai("Claude", 9), c.assistant());
            m.ai.add("Salut & <read path=\"/a\"/>");
            assertEquals(new BillingClient.Said("Salut & <read path=\"/a\"/>", false, 7), c.ai(java.util.List.of(new BillingClient.Message(true, "a&b=\"ș\""))));
            assertTrue(java.net.URLDecoder.decode(m.requests.getLast(), java.nio.charset.StandardCharsets.UTF_8).endsWith("messages=[{\"role\":\"user\",\"text\":\"a&b=\\\"ș\\\"\"}]".replace("&", m.requests.getLast().contains("u0026") ? "\\u0026" : "&").replace("=\\", m.requests.getLast().contains("u003d") ? "\\u003d\\" : "=\\")), m.requests.getLast());
            var p = c.shop().get(1);
            assertEquals(m.url() + "/store/configure/2?cycle=annually", p.page(p.cycles().get(1)).toString());
            assertEquals("91.99.10.5:25565", c.move(1, 60).address());
            assertEquals("noul-meu.joaca.test", c.rename(1, "noul-meu", 2));
            assertEquals("noul-meu.joaca.test", c.address(1).name());
        }
    }

    @Test void refusesBadAnswers() throws Exception {
        assertThrows(IOException.class, () -> new BillingClient("http://mayacraft.biz", ""));
        assertThrows(IOException.class, () -> new BillingClient("https://a@mayacraft.biz", ""));
        try (MockBilling m = new MockBilling()) {
            BillingClient c = new BillingClient(m.url(), MockBilling.TOKEN);
            m.linked = false;
            assertThrows(BillingClient.Unlinked.class, c::account);
            m.broken = "<html>404</html>";
            assertTrue(assertThrows(IOException.class, c::account).getMessage().contains("MayaClient"));
            // O pagina spre alt site nu se deschide.
            for (String page : new String[] {"https://rau.ro", "//rau.ro", "/x", "../x", "a//b", "javascript:x"}) {
                m.broken = "{\"ok\":true,\"data\":[{\"id\":7,\"number\":\"1\",\"due\":\"\",\"left\":\"\",\"text\":\"\",\"credit\":false,\"page\":\"" + page + "\"}]}";
                assertThrows(IOException.class, c::invoices, page);
            }
            m.broken = "{\"ok\":true,\"data\":[{\"id\":7}]}";
            assertThrows(IOException.class, c::invoices);
        }
    }

    @Test void cosmeticsOfOthers() throws Exception {
        try (MockBilling m = new MockBilling()) {
            BillingClient c = new BillingClient(m.url(), "");
            java.util.UUID a = java.util.UUID.randomUUID(), b = java.util.UUID.randomUUID();
            var got = c.cosmetics(java.util.List.of(a, b));
            assertEquals("coroana", got.get(a).get("hat"));
            assertNull(got.get(b));
            assertEquals(1, Cosmetic.look(got.get(a)).size());
            assertEquals(40, c.proof("x").length());
            assertNotEquals(c.proof("x"), new BillingClient("https://alt.site", "").proof("x"));
            assertEquals(new BillingClient("https://www.Maya.test", "").proof("x"), new BillingClient("https://maya.test/a", "").proof("x"));
            assertEquals("ab".repeat(32), c.cosmeticsPublish("Ana", "x", java.util.Map.of("hat", "joben")));
            c.cosmeticsUpdate(a, "ab".repeat(32), java.util.Map.of());
            assertTrue(m.requests.getLast().endsWith("items=%7B%7D"), m.requests.getLast());
        }
    }
}
