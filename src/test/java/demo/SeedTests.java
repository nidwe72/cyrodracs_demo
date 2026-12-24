package demo;

import demo.model.Contact;
import demo.model.Country;
import demo.model.ContactKind;
import demo.model.Employment;
import demo.model.Event;
import demo.model.Registration;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.ViewNode;
import sciens.cyrodracs.appconfig.service.ViewDataService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The hand-written seed of the dump (phases D1c and D4b, playground model v5 2.6). The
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
            "former", 9, "partTime", 16, "series", 4, "events", 8, "registrations", 40, "withFee", 5, "large", 4,
            "countries", 249, "euCountries", 27, "tags", 6);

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
            // no partOf circle (the demo's data rule partOfNoCycle, gap 17): every chain ends within a few steps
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

    /** The stored text of each date converter of the framework (model v5 1.3; dump with 'T', never a space). */
    static final Map<String, String> ISO_FORMAT = Map.of(
            "LocalDateConverter", "\\d{4}-\\d{2}-\\d{2}",
            "LocalTimeConverter", "\\d{2}:\\d{2}(:\\d{2})?",
            "LocalDateTimeConverter", "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}",
            "YearMonthConverter", "\\d{4}-\\d{2}");

    /**
     * The seed format (model v5 1.3, phase D6c): every column of a converted date or time attribute (found on
     * the entities, {@code @Convert}) holds text in the converter's ISO form or NULL - a date-time with a
     * space instead of the 'T' could not be read and would break the whole list - and every row of every
     * entity type reads through the entities.
     */
    @Test
    void theSeedFormatOfEveryDateColumnIsIsoText() throws Exception {
        List<String> columns = new ArrayList<>();
        List<String> wrong = new ArrayList<>();
        for (var type : entityManager.getMetamodel().getEntities()) {
            Class<?> cls = type.getJavaType();
            String table = cls.getAnnotation(jakarta.persistence.Table.class).name();
            for (java.lang.reflect.Field f : cls.getDeclaredFields()) {
                jakarta.persistence.Convert convert = f.getAnnotation(jakarta.persistence.Convert.class);
                if (convert == null) continue;
                String format = ISO_FORMAT.get(convert.converter().getSimpleName());
                assertNotNull(format, cls.getSimpleName() + "." + f.getName() + ": converter "
                        + convert.converter().getSimpleName());
                String column = f.getAnnotation(jakarta.persistence.Column.class).name();
                columns.add(table.toLowerCase() + "." + column);
                for (Object o : entityManager.createNativeQuery("select id || ' ' || typeof(" + column + ") || ' ' || "
                        + column + " from " + table + " where " + column + " is not null").getResultList()) {
                    String[] parts = String.valueOf(o).split(" ", 3);
                    if (!"text".equals(parts[1]) || !parts[2].matches(format)) {
                        wrong.add(table + "." + column + " row " + parts[0] + ": " + parts[1] + " '" + parts[2] + "'");
                    }
                }
            }
            // every row reads through the entity (the converters parse every value)
            assertDoesNotThrow(() -> entityManager.createQuery("select e from " + cls.getSimpleName() + " e", cls)
                    .getResultList(), cls.getSimpleName());
        }
        assertEquals(List.of(), wrong, "date columns not in ISO text");
        assertEquals(List.of("contact.birth_date", "contact.created_at", "employment.from_month",
                "employment.to_month", "event.end_time", "event.event_date", "event.start_time",
                "registration.registered_at"), columns.stream().sorted().toList());
    }

    @Test
    void theEventSeedAndTheContactDatesReadThroughTheEntities() {
        LocalDate today = LocalDate.now();
        List<Contact> contacts = entityManager.createQuery("select c from Contact c", Contact.class).getResultList();
        long born = 0;
        for (Contact c : contacts) {
            assertNotNull(c.getCreatedAt(), "createdAt of contact " + c.getId());
            assertEquals(0, c.getCreatedAt().getNano(), "createdAt in whole seconds, contact " + c.getId());
            if (c.getBirthDate() != null) {
                born++;
                assertEquals(ContactKind.PERSON, c.getKind(), "a birth date only for persons");
            }
        }
        assertEquals(27, born, "persons with a birth date");
        assertEquals(LocalDate.of(1990, 4, 1), entityManager.find(Contact.class, 11L).getBirthDate());

        List<Event> events = entityManager.createQuery("select e from Event e", Event.class).getResultList();
        assertEquals(8, events.size());
        for (Event e : events) {
            if (e.getEventDate() != null) {
                assertTrue(e.getEventDate().isBefore(today), "event " + e.getId() + " lies in the past");
                assertEquals(e.getYear().intValue(), e.getEventDate().getYear(), "event " + e.getId());
            } else {
                assertTrue(e.getYear() < today.getYear(), "event " + e.getId() + " lies in the past");
            }
            if (e.getVenue() != null) {
                assertEquals(e.getSeries().getOrganiser().getId(), e.getVenue().getContact().getId(),
                        "the venue of event " + e.getId() + " is an address of the organiser");
            }
            if (e.getStartTime() != null && e.getEndTime() != null) {
                assertTrue(e.getEndTime().isAfter(e.getStartTime()), "event " + e.getId());
            }
        }
        Event party = entityManager.find(Event.class, 2L);
        assertEquals(LocalTime.of(22, 15, 30), party.getEndTime());
        assertEquals(LocalTime.of(18, 30), party.getStartTime());
        // stored as the number 12.5; loaded with its column's scale (FB7, gap 7 closed)
        assertEquals(new BigDecimal("12.50"), party.getPrice(), "12.50 with its scale");
        assertNull(entityManager.find(Event.class, 7L).getEventDate(), "event 7 has no date");

        List<Registration> registrations = entityManager
                .createQuery("select r from Registration r", Registration.class).getResultList();
        assertEquals(40, registrations.size());
        for (Registration r : registrations) {
            assertEquals(ContactKind.PERSON, r.getAttendee().getKind(), "attendee of registration " + r.getId());
            assertTrue(r.getRating() == null || (r.getRating() >= 1 && r.getRating() <= 5), "rating " + r.getId());
            assertTrue(r.getRegisteredAt() == null || r.getRegisteredAt().getNano() == 0, "registration " + r.getId());
        }
        assertEquals(12, registrations.stream().filter(r -> r.getRating() == null).count(), "not rated");
        assertNull(entityManager.find(Registration.class, 34L).getRegisteredAt());
    }

    @Test
    void theWelcomeAndLimitsPagesHaveTheirTexts() {
        Map<String, ViewNode> tree = store.getAppConfig().getViewTree();
        String welcome = tree.get("welcome").getContent();
        String limits = tree.get("limits").getContent();
        assertTrue(welcome.contains("A tour in three steps"), welcome);
        assertFalse(welcome.contains("tick Active on a new contact"), "gap 11 is closed (FB2): no hint left");
        assertTrue(welcome.contains("the events organisations run"), welcome);
        assertTrue(tree.get("grpEvents").getChildren().stream()
                .anyMatch(n -> "aboutEvents".equals(n.getCode()) && n.getContent().contains("bottom up")), "aboutEvents");
        assertTrue(welcome.contains("a reset brings the example back"), welcome);
        List<String> numbered = new ArrayList<>();
        for (String line : limits.split("\n")) {
            if (line.matches("\\d+\\. .*")) numbered.add(line.substring(0, line.indexOf('.')));
        }
        // the 18 gaps of model v5 section 8, since D9b the menu depth (the library reads 5 levels), since DF3
        // without gap 16 (it does not occur, UniqueConstraintSaveTest), since BF1 without gaps 1 and 13 (labels:
        // LabelRenderingTest), since BF3 without gaps 5 (IN with a list: FilteredEntitySelectEndToEndTest) and 15
        // (the runner's rule V0067: MigrationsAppliedTest), since BF4 without gap 11 (entity defaults on new
        // records: NewRecordDefaultsTest), since BF5 without gaps 7 (decimals keep their scale:
        // SliceConfigurationTests) and 18 (unique rules without column names: UniqueConstraintSaveTest), since
        // BF6 without gap 19 (the menu depth: DeepTreesTest, AppLoadsTest); the numbers stay
        assertEquals(10, numbered.size(),
                "the gaps of model v5 section 8, without 1, 5, 7, 11, 13, 15, 16, 18 and the menu depth 19");
        for (String closed : List.of("1", "5", "7", "11", "13", "15", "16", "18", "19")) {
            assertFalse(numbered.contains(closed), "gap " + closed + " is closed");
        }
        assertTrue(limits.contains("17. The framework does not stop records from pointing at each other"), limits);
        assertTrue(limits.contains("9. The slider and the rating have fixed ranges (0 to 100, 1 to 5).\n"),
                "gap 9 keeps only the fixed ranges: " + limits);
        assertFalse(welcome.contains("phase D1c") || limits.contains("phase D1c"), "placeholder texts left");
    }

    private static Map<String, Long> rows(Object... pairs) {
        Map<String, Long> m = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) m.put((String) pairs[i], ((Integer) pairs[i + 1]).longValue());
        return m;
    }
}
