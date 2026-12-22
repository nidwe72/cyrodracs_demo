package sciens.cyrodracs.appconfig;

import jakarta.persistence.Table;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The entity-type registry (separation phase S2a1) on the demo's model: the
 * framework half of a split class (playground phase D6b, model v5 4.5).
 * Includes the link entity with a digit in its name ({@code Contact2Tag},
 * model v5 6.1). photracs keeps a guard on its own model
 * ({@code photracs.guards.EntityTypeRegistryTest}: its 45 types, table names
 * equal type names).
 */
@SpringBootTest
class EntityTypeRegistryTest {

    /** The demo's entity types (model v5 section 1). */
    static final List<String> NAMES = List.of(
            "ADDRESS", "CONTACT", "CONTACT_2_TAG", "COUNTRY", "EMPLOYMENT", "EVENT", "EVENT_SERIES",
            "PHONE_NUMBER", "REGISTRATION", "TAG");

    @Autowired EntityTypeRegistry registry;

    @Test
    void registryHoldsTheAppsEntityTypes() {
        assertEquals(NAMES, registry.names());
        assertEquals("demo.model", registry.modelPackage());
    }

    @Test
    void namesAreSortedAlphabetically() {
        List<String> names = registry.names();
        assertEquals(names.stream().sorted().toList(), names);
    }

    @Test
    void everyNameMapsToAClassAndBack() {
        for (String name : registry.names()) {
            Class<?> type = registry.classOf(name);
            assertEquals(name, registry.nameOf(type), name);
            assertTrue(registry.isEntityType(type), name);
            assertEquals(name, registry.requireKnown(name));
        }
    }

    @Test
    void derivedNameEqualsTheTableName() {
        for (String name : registry.names()) {
            Table table = registry.classOf(name).getAnnotation(Table.class);
            assertNotNull(table, name + " has no @Table");
            assertEquals(table.name(), name, registry.classOf(name).getName());
        }
    }

    @Test
    void frameworkEntitiesAreNotEntityTypes() {
        assertFalse(registry.contains("APP_CONFIG_OBJECT"));
        assertFalse(registry.contains("USER"));
        assertFalse(registry.contains(null));
        assertThrows(EntityTypeRegistry.UnknownEntityTypeException.class, () -> registry.classOf("NO_SUCH_TYPE"));
        assertThrows(EntityTypeRegistry.UnknownEntityTypeException.class, () -> registry.requireKnown(null));
        assertThrows(IllegalArgumentException.class,
                () -> registry.nameOf(sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity.class));
    }

    @Test
    void nameRuleSplitsAtCaseAndDigitBoundaries() {
        assertEquals("CONTACT_2_TAG", EntityTypeRegistry.nameFor("Contact2Tag"));
        assertEquals("EVENT_SERIES", EntityTypeRegistry.nameFor("EventSeries"));
        assertEquals("CONTACT", EntityTypeRegistry.nameFor("Contact"));
        assertEquals("CAMERA_LENS_MOUNT_2_CAMERA_PRODUCER", EntityTypeRegistry.nameFor("CameraLensMount2CameraProducer"));
        assertEquals("A_2_B", EntityTypeRegistry.nameFor("A2B"));
    }
}
