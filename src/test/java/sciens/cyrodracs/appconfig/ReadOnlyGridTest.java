package sciens.cyrodracs.appconfig;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import sciens.cyrodracs.appconfig.service.DataFormSaveService;
import sciens.cyrodracs.appconfig.service.GridDataService;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Read-only tables (lens bug fix LB3, LQ1, LQ3; `gridElement.md` G9.8.4): a
 * GRID whose {@code Editable} is false only shows its rows. On the demo
 * (playground phase D7c, moved from photracs): five read-only tables
 * (contactForm.registrations, eventSeriesForm.registrations,
 * addressForm.employees, countryForm.addresses and countryForm.citizens).
 * The server refuses a delete of their rows and a row added through them
 * (pending or with a parent link); the frontend shows no "+", edit or delete
 * icon (grid_row_form_test.dart). Seed (dump header): person 11 Anna Berger
 * has the registrations 1 and 6. Nothing is changed here.
 */
@SpringBootTest
class ReadOnlyGridTest {

    static final long ANNA = 11L;
    static final String REFUSED = "Table 'registrations' of form 'contactForm' is read-only";

    @Autowired AppConfigStore store;
    @Autowired GridDataService grids;
    @Autowired DataFormSaveService saveService;

    private DataFormElement element(String form, String code) {
        return store.getAppConfig().getDataForms().get(form).getElements().get(code);
    }

    @Test
    void theFiveTablesAreReadOnlyAndTheOtherTablesAreNot() {
        for (String[] t : List.of(new String[]{"contactForm", "registrations"},
                new String[]{"eventSeriesForm", "registrations"}, new String[]{"addressForm", "employees"},
                new String[]{"countryForm", "addresses"}, new String[]{"countryForm", "citizens"})) {
            DataFormElement grid = element(t[0], t[1]);
            assertFalse(grid.isEditable(), t[0] + "." + t[1]);
            assertTrue(grid.readOnlyGrid(), t[0] + "." + t[1]);
        }
        assertFalse(element("contactForm", "addresses").readOnlyGrid(), "an editable table");
        assertFalse(element("eventForm", "registrations").readOnlyGrid(), "an editable table");
        assertFalse(element("contactForm", "kind").readOnlyGrid(), "not a table");
    }

    @Test
    void aRowOfAReadOnlyTableIsNotDeleted() {
        long registration = ((Number) grids.getGridData("contactForm", "registrations", ANNA, Map.of(), 0, 1)
                .items().get(0).get("id")).longValue();
        String message = assertThrows(IllegalArgumentException.class,
                () -> grids.deleteGridEntity("contactForm", "registrations", registration)).getMessage();
        assertEquals(REFUSED, message);
        assertEquals(1, grids.getGridData("contactForm", "registrations", ANNA, Map.of(), 0, 50).items().stream()
                .filter(r -> ((Number) r.get("id")).longValue() == registration).count());
    }

    @Test
    void noRowIsAddedThroughAReadOnlyTable() {
        PendingChild pending = new PendingChild();
        pending.setDataFormCode("registrationForm");
        pending.setSourceElementCode("registrations");
        pending.setValues(new LinkedHashMap<>(Map.of("event", 8L)));
        DataFormData contact = new DataFormData();
        contact.setDataFormCode("contactForm");
        contact.setEntityId(ANNA);
        contact.setValues(new LinkedHashMap<>());
        contact.setPendingChildren(List.of(pending));
        assertEquals(REFUSED,
                assertThrows(IllegalArgumentException.class, () -> saveService.save(contact)).getMessage());

        DataFormData row = new DataFormData();
        row.setDataFormCode("registrationForm");
        row.setValues(new LinkedHashMap<>(Map.of("event", 8L)));
        row.setParent(new ParentLink("contactForm", "registrations", ANNA));
        assertEquals(REFUSED,
                assertThrows(IllegalArgumentException.class, () -> saveService.save(row)).getMessage());
    }
}
