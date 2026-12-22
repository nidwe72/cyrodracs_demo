package sciens.cyrodracs.testsupport;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The test run works on a fresh database built from the demo's dump with
 * the test configuration applied (model v5 5.2, 5.6): the demo side of the
 * framework's generic {@link TestDatabaseSession} (artifact
 * {@code cyrodracs-test-support}; its own tests, the statement splitter
 * among them, live in the framework's module). The framework half of a split
 * class (playground phase D6b, model v5 4.5); photracs checks its snapshot
 * copy with {@code photracs.guards.TestDatabaseSessionTest}.
 */
class TestDatabaseSessionTest {

    @Test
    void testsRunOnAFreshBuildWithTheTestConfiguration() throws Exception {
        TestDatabaseSession.prepare();
        assertTrue(System.getProperty(TestDatabaseSession.BUILD_PROPERTY, "").contains("demo-db.sh build"),
                "the demo builds its test database from the dump (pom.xml, test.db.build)");
        assertEquals(null, System.getProperty(TestDatabaseSession.SOURCE_PROPERTY), "no file to copy");
        String url = System.getProperty(TestDatabaseSession.DB_URL_PROPERTY);
        assertTrue(url != null && url.startsWith("jdbc:sqlite:"), "url: " + url);
        Path db = Path.of(url.substring("jdbc:sqlite:".length()));
        assertTrue(db.startsWith(Path.of(System.getProperty("java.io.tmpdir"))), "database in temp: " + db);
        assertTrue(Files.exists(db));
        assertNotEquals(Workspace.resolve("cyrodracs_db/demo.db"), db, "never the dev database");

        try (Connection c = DriverManager.getConnection(url);
             ResultSet rs = c.createStatement().executeQuery(
                     "select count(*) from app_config_object o join app_config_type t on t.id = o.type_id"
                             + " where o.code = 'tFields' and t.code = 'DataForm'")) {
            rs.next();
            assertEquals(1, rs.getInt(1), "test form tFields present");
        }
    }

    @Test
    void theDumpHoldsNoTestRows() throws Exception {
        // the test configuration goes into the built database only (ids from 100000), never into the dump
        String dump = Files.readString(Workspace.resolve("cyrodracs_demo/db/demo.sql"));
        assertFalse(dump.lines().anyMatch(l -> l.matches("INSERT INTO app_config_object VALUES\\(1\\d{5},.*")),
                "db/demo.sql holds test rows (ids from 100000)");
        assertFalse(dump.contains("'tFields'"), "db/demo.sql holds the test form tFields");
    }
}
