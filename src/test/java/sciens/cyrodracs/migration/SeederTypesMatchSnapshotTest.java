package sciens.cyrodracs.migration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import sciens.cyrodracs.testsupport.Workspace;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The type seeder adds nothing the database built from the dump does not
 * already have (framework phase A1; in the demo the framework half of a
 * split class, playground phase D6b, model v5 4.5 and 5.6). The seeder only
 * makes sure the configuration types exist; a new type must also reach the
 * dump (and photracs' databases as a migration script). Compares a fresh
 * build of the dump ({@code db/demo-db.sh build}, in a temporary folder)
 * with the test database after the backend started, i.e. after the seeder
 * ran. photracs keeps the same check on its snapshot
 * ({@code photracs.guards.SeederTypesMatchSnapshotTest}).
 */
@SpringBootTest
class SeederTypesMatchSnapshotTest {

    private static final String TYPES =
            "SELECT t.code, coalesce(p.code, '-'), coalesce(t.field_name, '-'), t.is_collection, t.is_enum,"
                    + " coalesce(t.java_type, '-') FROM app_config_type t"
                    + " LEFT JOIN app_config_type p ON p.id = t.parent_type_id";

    @Autowired
    DataSource dataSource;

    @Test
    void theSeederAddsNoTypeTheDumpLacks(@TempDir Path tmp) throws Exception {
        Path built = tmp.resolve("fresh.db");
        Process p = new ProcessBuilder(Workspace.resolve("cyrodracs_demo/db/demo-db.sh").toString(),
                "build", built.toString()).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(p.waitFor(5, TimeUnit.MINUTES), out);
        assertEquals(0, p.exitValue(), out);

        Set<String> fromDump;
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:file:" + built + "?mode=ro")) {
            fromDump = types(c);
        }
        Set<String> afterSeeder;
        try (Connection c = dataSource.getConnection()) {
            afterSeeder = types(c);
        }
        assertTrue(fromDump.size() > 20, "types in the dump: " + fromDump);
        Set<String> added = new TreeSet<>(afterSeeder);
        added.removeAll(fromDump);
        assertEquals(Set.of(), added,
                "types the seeder created that the dump lacks: a migration script, then re-dump (db/demo-db.sh dump)");
    }

    private static Set<String> types(Connection c) throws SQLException {
        Set<String> out = new TreeSet<>();
        try (ResultSet rs = c.createStatement().executeQuery(TYPES)) {
            while (rs.next()) {
                out.add(String.join("|", rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getString(6)));
            }
        }
        return out;
    }
}
