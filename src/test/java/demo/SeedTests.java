package demo;

import demo.model.Contact;
import demo.model.Country;
import demo.model.Employment;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.ViewNode;
import sciens.cyrodracs.appconfig.service.ViewDataService;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The hand-written seed of the dump (phase D1c, playground model v5 2.6). The
 * numbers here are the facts listed in the header of {@code db/demo.sql}:
 * change both together.
 */
@SpringBootTest
class SeedTests {

    @Autowired AppConfigStore store;
    @Autowired ViewDataService viewData;
    @Autowired EntityManager entityManager;

    /** Rows per list of the menu (main lists and filter examples). */
    static final Map<String, Long> ROWS = rows(
            "contacts", 40, "persons", 30, "organisations", 10, "addresses", 45, "employments", 25,
            "newsletter", 16, "attention", 9, "atEmails", 11, "oldOrganisations", 4, "germanSpeaking", 33,
            "former", 9, "partTime", 16, "countries", 249, "euCountries", 27, "tags", 6);

    @Test
    void everyListShowsTheSeedRows() {
        Map<String, Long> actual = new LinkedHashMap<>();
        for (String list : ROWS.keySet()) {
            actual.put(list, viewData.getDataPaged(list, 0, 10).totalCount());
        }
        assertEquals(ROWS, actual);
    }

    @Test
    void theDeleteGuardRefusesAustriaAndNamesMoreThanFiveAddresses() {
        Country austria = entityManager.find(Country.class, 14L);
        assertEquals("AT", austria.getCode());
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> viewData.delete("countries", 14L));
        assertEquals("Cannot delete Country 14: still referenced by 21 Address (1, 2, 3, 4, 5, …), "
                + "10 Contact (11, 12, 13, 14, 15, …) and 15 PhoneNumber (1, 2, 3, 4, 5, …).", e.getMessage());
        entityManager.clear();
        assertNotNull(entityManager.find(Country.class, 14L), "Austria is still there");
    }

    @Test
    void theSeedReadsThroughTheEntities() {
        List<Contact> contacts = entityManager.createQuery("select c from Contact c", Contact.class).getResultList();
        assertEquals(40, contacts.size());
        for (Contact c : contacts) {
            // the stored name is what the entity would write
            assertEquals(c.displayName(), c.getName(), "name of contact " + c.getId());
            // no partOf circle (model v5 gap 17): every chain ends within a few steps
            Contact up = c.getPartOf();
            for (int i = 0; up != null; i++) {
                assertTrue(i < 5 && !Objects.equals(up.getId(), c.getId()), "partOf circle at contact " + c.getId());
                up = up.getPartOf();
            }
        }
        for (Employment e : entityManager.createQuery("select e from Employment e", Employment.class).getResultList()) {
            assertNotNull(e.getFromMonth(), "from month of employment " + e.getId());
            assertTrue(e.getToMonth() == null || !e.getToMonth().isBefore(e.getFromMonth()), "employment " + e.getId());
        }
        assertEquals("O'Neill, Seán", entityManager.find(Contact.class, 29L).getName());
        assertEquals("a_b, Alex", entityManager.find(Contact.class, 40L).getName());
    }

    @Test
    void theWelcomeAndLimitsPagesHaveTheirTexts() {
        Map<String, ViewNode> tree = store.getAppConfig().getViewTree();
        String welcome = tree.get("welcome").getContent();
        String limits = tree.get("limits").getContent();
        assertTrue(welcome.contains("A tour in three steps"), welcome);
        assertTrue(welcome.contains("tick Active on a new contact"), welcome);
        assertTrue(welcome.contains("a reset brings the example back"), welcome);
        List<String> numbered = new ArrayList<>();
        for (String line : limits.split("\n")) {
            if (line.matches("\\d+\\. .*")) numbered.add(line.substring(0, line.indexOf('.')));
        }
        assertEquals(18, numbered.size(), "the 18 gaps of model v5 section 8");
        assertFalse(welcome.contains("phase D1c") || limits.contains("phase D1c"), "placeholder texts left");
    }

    private static Map<String, Long> rows(Object... pairs) {
        Map<String, Long> m = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) m.put((String) pairs[i], ((Integer) pairs[i + 1]).longValue());
        return m;
    }
}
