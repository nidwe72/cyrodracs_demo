package demo;

import demo.model.Contact;
import demo.model.ContactKind;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import sciens.cyrodracs.CyrodracsConfiguration;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeRepository;
import sciens.cyrodracs.migration.MigrationLedger;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Smoke test of the demo (phase D1a): the backend starts on a database built
 * from the dump ({@link DemoTestDatabase}) without Hibernate changing the schema
 * ({@code ddl-auto=none}), the framework is switched on with the demo's model
 * package, the migration ledger matches the framework's V scripts, and every
 * entity type can be read with all its columns.
 */
@SpringBootTest
class DemoApplicationTests {

    /** The entity types of the slice "Contacts" (model v5 4.8). */
    static final List<String> SLICE_TYPES = List.of(
            "ADDRESS", "CONTACT", "CONTACT_2_TAG", "COUNTRY", "EMPLOYMENT", "PHONE_NUMBER", "TAG");

    @Autowired ApplicationContext context;
    @Autowired EntityTypeRegistry registry;
    @Autowired DataSource dataSource;
    @Autowired EntityManager entityManager;
    @Autowired AppConfigTypeRepository configTypes;

    @Test
    void runsOnTheDatabaseBuiltFromTheDump() {
        assertEquals("jdbc:sqlite:" + DemoTestDatabase.prepare(),
                context.getEnvironment().getProperty(DemoTestDatabase.DB_URL_PROPERTY));
    }

    @Test
    void frameworkIsSwitchedOnWithTheDemoModel() {
        assertEquals("demo.model", registry.modelPackage());
        List<String> packages = AutoConfigurationPackages.get(context.getAutowireCapableBeanFactory());
        assertTrue(packages.contains(CyrodracsConfiguration.FRAMEWORK_PACKAGE), packages.toString());
        assertTrue(packages.stream().anyMatch(p -> "demo.model".startsWith(p)), packages.toString());
        assertEquals(SLICE_TYPES, registry.names().stream().sorted().toList());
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
        for (String name : SLICE_TYPES) {
            Class<?> type = registry.classOf(name);
            assertDoesNotThrow(() -> entityManager.createQuery("select e from " + type.getSimpleName() + " e", type)
                    .setMaxResults(1).getResultList(), name);
        }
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
