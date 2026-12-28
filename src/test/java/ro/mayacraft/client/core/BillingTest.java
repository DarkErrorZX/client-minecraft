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
}
