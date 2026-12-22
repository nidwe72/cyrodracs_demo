package sciens.cyrodracs.appconfig.service;

import demo.model.Address;
import demo.model.PhoneNumber;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.DataForm;
import sciens.cyrodracs.appconfig.DataFormElement;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;

import static org.junit.jupiter.api.Assertions.*;

/**
 * One place decides a GRID's rows (`gridElement.md` G9.6; framework phase
 * G9a). On the demo (playground phase D7c, moved from photracs): the real
 * table contactForm.addresses (provider allAddresses) and contactForm.phones
 * (no provider: its rows come from its form phoneNumberForm).
 */
@SpringBootTest
class GridSurfaceResolverTest {

    @Autowired GridSurfaceResolver resolver;
    @Autowired AppConfigStore store;
    @Autowired EntityTypeRegistry entityTypes;

    @Test
    void theContactsAddressTableShowsAddressesThroughItsProvider() {
        GridSurfaceResolver.GridSurface s = resolver.resolve("contactForm", "addresses");
        assertEquals(Address.class, s.entityClass());
        assertEquals("allAddresses", s.provider().getCode());
        assertEquals("addresses", s.element().getCode());
        assertEquals("contactForm", s.form().getCode());
        assertFalse(s.noRows());

        // a table without provider: the entity of its row form
        GridSurfaceResolver.GridSurface phones = resolver.resolve("contactForm", "phones");
        assertEquals(PhoneNumber.class, phones.entityClass());
        assertFalse(phones.noRows());
    }

    @Test
    void wrongCodesAreRefusedWithTheirName() {
        assertEquals("DataForm not found: nope",
                assertThrows(IllegalArgumentException.class, () -> resolver.resolve("nope", "x")).getMessage());
        assertEquals("GRID element not found: kind",
                assertThrows(IllegalArgumentException.class, () -> resolver.resolve("contactForm", "kind")).getMessage());
        assertEquals("GRID element not found: nope",
                assertThrows(IllegalArgumentException.class, () -> resolver.resolve("contactForm", "nope")).getMessage());
    }

    @Test
    void theConfigCheckVariantGivesNullInsteadOfFailing() {
        AppConfig config = store.getAppConfig();
        DataForm form = config.getDataForms().get("contactForm");
        DataFormElement grid = form.getElements().get("addresses");
        assertNotNull(GridSurfaceResolver.resolveOrNull(config, form, grid, entityTypes));

        DataFormElement noProvider = new DataFormElement();
        noProvider.setCode("withoutProvider");
        assertNull(GridSurfaceResolver.resolveOrNull(config, form, noProvider, entityTypes));
    }
}
