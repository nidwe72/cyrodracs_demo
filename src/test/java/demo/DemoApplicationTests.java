package demo;

import demo.model.Contact;
import demo.model.ContactKind;
import demo.model.Event;
import demo.model.EventSeries;
import demo.model.Registration;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.CyrodracsConfiguration;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeRepository;
import sciens.cyrodracs.migration.MigrationLedger;
import sciens.cyrodracs.testsupport.FrameworkSwitchOnCheck;
import sciens.cyrodracs.testsupport.TestDatabaseSession;

import javax.sql.DataSource;
import java.sql.Connection;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Smoke test of the demo (phase D1a; on the framework's test support since
 * D4a): the backend starts on a database built from the dump
 * ({@link TestDatabaseSession} with {@code test.db.build}) without Hibernate changing the schema
 * ({@code ddl-auto=none}), the framework is switched on with the demo's model
 * package, the migration ledger matches the framework's V scripts, and every
 * entity type can be read with all its columns.
 */
@SpringBootTest
class DemoApplicationTests {

    /** The entity types of model v5 (section 1): the slice "Contacts" and, since D4a, the events. */
    static final List<String> ENTITY_TYPES = List.of(
            "ADDRESS", "CONTACT", "CONTACT_2_TAG", "COUNTRY", "EMPLOYMENT", "EVENT", "EVENT_SERIES",
            "PHONE_NUMBER", "REGISTRATION", "TAG");

    /** Spring Data repositories in the demo's context: the framework's (the demo has none of its own). */
    static final int REPOSITORIES = 3;

    @Autowired ApplicationContext context;
    @Autowired EntityTypeRegistry registry;
    @Autowired DataSource dataSource;
    @Autowired EntityManager entityManager;
    @Autowired AppConfigTypeRepository configTypes;

    @Test
    void runsOnTheDatabaseBuiltFromTheDump() {
        String url = System.getProperty(TestDatabaseSession.DB_URL_PROPERTY);
        assertNotNull(url, "TestDatabaseSession did not run (listener not registered?)");
        assertTrue(url.startsWith("jdbc:sqlite:") && url.contains("cyrodracs-test-db"), url);
        assertEquals(url, context.getEnvironment().getProperty(TestDatabaseSession.DB_URL_PROPERTY));
    }

    @Test
    void frameworkIsSwitchedOnWithTheDemoModel() {
        assertEquals("demo.model", registry.modelPackage());
        List<String> packages = AutoConfigurationPackages.get(context.getAutowireCapableBeanFactory());
        assertTrue(packages.contains(CyrodracsConfiguration.FRAMEWORK_PACKAGE), packages.toString());
        assertTrue(packages.stream().anyMatch(p -> "demo.model".startsWith(p)), packages.toString());
        assertEquals(ENTITY_TYPES, registry.names().stream().sorted().toList());
    }

    @Test
    void frameworkSwitchOnCheckOfTheTestSupport() {
        FrameworkSwitchOnCheck.assertSwitchedOn(context, ENTITY_TYPES.size(), REPOSITORIES);
    }

    @Test
    void migrationLedgerMatchesTheFrameworkScripts() throws Exception {
        try (Connection c = dataSource.getConnection()) {
            assertEquals(List.of(), MigrationLedger.problems(c));
        }
    }

    @Test
    void configurationTypesAreSeeded() {
        assertTrue(configTypes.count() > 0, "no app_config_type rows in the dump");
    }

    @Test
    void everyEntityTypeCanBeRead() {
        // selecting the entity names every mapped column: a column missing in the dump fails here
        for (String name : ENTITY_TYPES) {
            Class<?> type = registry.classOf(name);
            assertDoesNotThrow(() -> entityManager.createQuery("select e from " + type.getSimpleName() + " e", type)
                    .setMaxResults(1).getResultList(), name);
        }
    }

    @Test
    void uniqueIndexesOfTheEntitiesAreInTheDump() throws Exception {
        // Hibernate's ddl-auto=update does not create them in SQLite: the dump carries them
        // (db/demo-db.sh add-column adds missing ones, model v5 1.3)
        List<String> want = List.of("uk_contact_2_tag_contact_tag", "uk_event_series_organiser_name",
                "uk_event_series_year", "uk_registration_event_attendee");
        List<String> have = new java.util.ArrayList<>();
        try (Connection c = dataSource.getConnection();
             var rs = c.createStatement().executeQuery(
                     "SELECT name FROM sqlite_master WHERE type = 'index' AND sql LIKE 'CREATE UNIQUE INDEX%' ORDER BY name")) {
            while (rs.next()) have.add(rs.getString(1));
        }
        assertEquals(want, have);
    }

    @Test
    @Transactional
    void datesAreStoredAsIsoText() {
        // the framework's converters (model v5 1.3, decision QT = A); rolled back after the test
        Contact person = entityManager.find(Contact.class, 11L);
        person.setBirthDate(LocalDate.of(1990, 4, 1));
        Contact organiser = entityManager.find(Contact.class, 1L);
        EventSeries series = new EventSeries();
        series.setOrganiser(organiser);
        series.setName("Smoke test party");
        entityManager.persist(series);
        Event event = new Event();
        event.setSeries(series);
        event.setYear(2026);
        event.setEventDate(LocalDate.of(2026, 6, 1));
        event.setStartTime(LocalTime.of(18, 30));
        event.setEndTime(LocalTime.of(22, 15, 30));
        entityManager.persist(event);
        Registration registration = new Registration();
        registration.setEvent(event);
        registration.setAttendee(person);
        registration.setRegisteredAt(LocalDateTime.of(2026, 6, 1, 18, 30));
        entityManager.persist(registration);
        Contact created = new Contact();
        created.setLastName("Smoke");
        entityManager.persist(created);
        entityManager.flush();

        assertEquals("1990-04-01", text("SELECT birth_date FROM contact WHERE id = 11"));
        assertEquals(List.of("2026-06-01", "18:30", "22:15:30"), List.of(
                text("SELECT event_date FROM event WHERE id = " + event.getId()),
                text("SELECT start_time FROM event WHERE id = " + event.getId()),
                text("SELECT end_time FROM event WHERE id = " + event.getId())));
        assertEquals("2026-06-01T18:30:00", text("SELECT registered_at FROM registration WHERE id = " + registration.getId()));
        String createdAt = text("SELECT created_at FROM contact WHERE id = " + created.getId());
        assertTrue(createdAt.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}"), createdAt);
        assertEquals(0, created.getCreatedAt().getNano());
    }

    private String text(String sql) {
        return (String) entityManager.createNativeQuery(sql).getSingleResult();
    }

    @Test
    void contactNameIsDerivedFromItsParts() {
        Contact person = new Contact();
        person.setFirstName("Anna");
        person.setLastName("Berger");
        assertEquals("Berger, Anna", person.displayName());
        Contact organisation = new Contact();
        organisation.setKind(ContactKind.ORGANISATION);
        organisation.setOrganisationName("Berger & Söhne");
        assertEquals("Berger & Söhne", organisation.displayName());
    }
}
