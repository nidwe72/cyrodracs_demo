package sciens.cyrodracs.migration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import sciens.cyrodracs.testsupport.TestDatabaseSession;
import sciens.cyrodracs.testsupport.Workspace;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The framework half of a split class (playground phase D6b, model v5 4.5
 * and 5.6): the test database, built from the demo's dump by
 * {@code db/demo-db.sh build} (which applies the framework V scripts newer
 * than the dump), has every V script applied, unchanged (framework phase
 * A0b); the V folder follows the rules of separation phase S1 (V files only,
 * no number twice, side marker on every new script); and the runner
 * {@code tools/apply_migrations.py} reads the same {@code LAST_LEGACY},
 * agrees from any working directory without an app folder (the demo has no A
 * scripts) and refuses ledger rows without a file. photracs keeps the rules
 * of its A scripts ({@code photracs.guards.MigrationsAppliedTest}: one number
 * sequence over both folders, legacy rows, its wrapper).
 */
class MigrationsAppliedTest {

    /** The framework's V scripts in the workspace (the runner reads them from there). */
    private static final Path V_FOLDER = Workspace.resolve("cyrodracs/framework/src/main/resources/db/migrations");

    private static String testDb() {
        TestDatabaseSession.prepare();
        String url = System.getProperty(TestDatabaseSession.DB_URL_PROPERTY);
        return url.substring(url.indexOf(':', "jdbc:".length()) + 1);
    }

    @Test
    void theBuiltLedgerMatchesTheScripts() throws Exception {
        TestDatabaseSession.prepare();
        try (Connection c = DriverManager.getConnection(System.getProperty(TestDatabaseSession.DB_URL_PROPERTY))) {
            assertEquals(List.of(), MigrationLedger.problems(c), "db/demo-db.sh build applies the V scripts");
        }
    }

    @Test
    void scriptsAreFoundWithTheirChecksum() {
        var scripts = MigrationLedger.scripts();
        assertFalse(scripts.isEmpty());
        var first = scripts.values().iterator().next();
        assertEquals("V0000", first.version());
        assertEquals(64, first.sha256().length());
        // the demo has no A scripts: everything on its classpath is the framework's
        List<String> notFramework = scripts.values().stream()
                .filter(s -> !s.version().startsWith("V") || !s.folder().equals("db/migrations"))
                .map(MigrationLedger.Script::file).toList();
        assertEquals(List.of(), notFramework);
    }

    @Test
    void onlyWellFormedNamesCount() {
        assertTrue(MigrationLedger.FILE.matcher("V0012__add_lens_tables.sql").matches());
        assertTrue(MigrationLedger.FILE.matcher("A0013__lenses_data.py").matches());
        assertFalse(MigrationLedger.FILE.matcher("V12__x.sql").matches());
        assertFalse(MigrationLedger.FILE.matcher("V0012_x.sql").matches());
        assertFalse(MigrationLedger.FILE.matcher("B0012__x.sql").matches());
    }

    /** V files only in db/migrations, no number twice; the jar holds the same scripts as the folder. */
    @Test
    void theFrameworkFolderHoldsOnlyVScripts() throws IOException {
        List<String> wrong = new ArrayList<>();
        Set<String> numbers = new TreeSet<>();
        List<String> twice = new ArrayList<>();
        Set<String> inFolder = new TreeSet<>();
        for (Path p : files(V_FOLDER)) {
            String f = p.getFileName().toString();
            if (!f.matches("[A-Za-z]\\d{4}__.*")) continue;
            if (!MigrationLedger.FILE.matcher(f).matches() || !f.startsWith("V")) wrong.add(f);
            if (!numbers.add(f.substring(1, 5))) twice.add(f);
            inFolder.add(f.substring(0, f.lastIndexOf('.')));
        }
        assertEquals(List.of(), wrong, "only V scripts belong in the framework's db/migrations");
        assertEquals(List.of(), twice, "a number exists only once");
        Set<String> onClasspath = new TreeSet<>();
        MigrationLedger.scripts().values().forEach(s -> onClasspath.add(s.file()));
        assertEquals(inFolder, onClasspath, "the installed framework jar lags the working tree: tools/ensure-framework.sh");
    }

    /** Every V script above LAST_LEGACY states its side within its first 3 lines. */
    @Test
    void newScriptsStateTheirSide() throws IOException {
        List<String> wrong = new ArrayList<>();
        for (MigrationLedger.Script s : MigrationLedger.scripts().values()) {
            if (s.number() <= MigrationLedger.LAST_LEGACY) continue;
            Path p = files(V_FOLDER).stream()
                    .filter(f -> f.getFileName().toString().startsWith(s.file() + ".")).findFirst().orElseThrow();
            List<String> head = Files.readAllLines(p, StandardCharsets.UTF_8).stream().limit(3).toList();
            if (head.stream().noneMatch(l -> l.matches("\\s*(--|#)\\s*side:\\s*framework\\s*"))) {
                wrong.add(p.getFileName() + " (expected 'side: framework')");
            }
        }
        assertEquals(List.of(), wrong, "side marker within the first 3 lines: '-- side: framework' / '# side: framework'");
    }

    /** The runner reads the same LAST_LEGACY (one source) and finds the built database up to date too. */
    @Test
    void theRunnerAgrees() throws Exception {
        assertEquals(String.valueOf(MigrationLedger.LAST_LEGACY), python("--print-last-legacy").strip());
        String out = python(testDb(), "--check");
        List<String> lines = out.strip().lines().toList();
        assertEquals("0 pending", lines.get(lines.size() - 1), out);
        assertEquals(MigrationLedger.scripts().size(), lines.stream().filter(l -> l.startsWith("applied")).count(), out);
    }

    /**
     * The wrapper runs from any working directory without an app folder
     * (separation phases S4c0, S4c1) and agrees; a ledger row that matches
     * no file (here an A row, as an application's ledger would hold) makes
     * it refuse before running anything (exit 4). Works on a copy.
     */
    @Test
    void theRunnerRunsFromAnyFolderAndRefusesRowsWithoutAFile(@TempDir Path tmp) throws Exception {
        Path wrapper = Workspace.resolve("cyrodracs/tools/apply-migrations.sh");
        Path db = Files.copy(Path.of(testDb()), tmp.resolve("copy.db"));

        Process ok = run(tmp, wrapper.toString(), db.toString(), "--check");
        String out = output(ok);
        assertEquals(0, ok.exitValue(), out);
        assertTrue(out.strip().endsWith("0 pending"), out);

        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db)) {
            c.createStatement().executeUpdate("INSERT INTO db_migration (version, name, sha256, applied_at)"
                    + " VALUES ('A9999', 'A9999__no_such_script', 'x', '2026-12-22T00:00:00')");
        }
        Process refused = run(tmp, wrapper.toString(), db.toString(), "--check");
        String why = output(refused);
        assertEquals(4, refused.exitValue(), why);
        assertTrue(why.contains("ledger rows that match no file"), why);
    }

    /**
     * Rule V0067 of the runner (bug fix FB5, 0.4.0): V0067 needs no application script 0066. On a copy
     * without its ledger row the runner applies it in both cases, with the file's sha256 in the ledger:
     * type rows still naming the old enum are changed, rows that already carry the new java type (the
     * type seeder did it) stay as they are.
     */
    @Test
    void theRunnerAppliesV0067WithoutTheApplicationScript0066(@TempDir Path tmp) throws Exception {
        String sha = MigrationLedger.scripts().values().stream().filter(sc -> sc.version().equals("V0067"))
                .findFirst().orElseThrow().sha256();
        for (boolean oldTypes : List.of(true, false)) {
            Path db = Files.copy(Path.of(testDb()), tmp.resolve("v0067-" + oldTypes + ".db"));
            try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db)) {
                assertFalse(c.createStatement().executeQuery(
                        "SELECT 1 FROM db_migration WHERE substr(version, 2) = '0066'").next(), "the demo has no 0066");
                c.createStatement().executeUpdate("DELETE FROM db_migration WHERE version = 'V0067'");
                if (oldTypes) {
                    c.createStatement().executeUpdate("UPDATE app_config_type SET java_type = '" + OLD_KIND_TYPE
                            + "' WHERE code IN " + KINDS);
                }
            }
            ProcessBuilder pb = new ProcessBuilder("python3",
                    Workspace.resolve("cyrodracs/tools/apply_migrations.py").toString(), db.toString())
                    .redirectErrorStream(true);
            pb.environment().put("BACKUPS", tmp.resolve("backups").toString());
            Process p = pb.start();
            String out = output(p);
            assertEquals(0, p.exitValue(), out);
            assertTrue(out.contains("changed " + (oldTypes ? 3 : 0) + " type rows"), out);
            try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db)) {
                var rs = c.createStatement().executeQuery("SELECT sha256 FROM db_migration WHERE version = 'V0067'");
                assertTrue(rs.next(), out);
                assertEquals(sha, rs.getString(1), "the ledger row carries the file's sha256");
                var kinds = c.createStatement().executeQuery("SELECT COUNT(*) FROM app_config_type WHERE code IN "
                        + KINDS + " AND java_type = 'java.lang.String'");
                assertEquals(3, kinds.getInt(1), "the three kinds store text");
                assertEquals(List.of(), MigrationLedger.problems(c), "the ledger fits the scripts again");
            }
        }
    }

    private static final String OLD_KIND_TYPE = "sciens.cyrodracs.appconfig.DataFormEntityType";
    private static final String KINDS = "('DataFormEntityType', 'EntityProviderEntityType', 'EntityRendererEntityType')";

    private static String python(String... args) throws Exception {
        List<String> cmd = new ArrayList<>(List.of("python3",
                Workspace.resolve("cyrodracs/tools/apply_migrations.py").toString()));
        cmd.addAll(List.of(args));
        Process p = run(null, cmd.toArray(String[]::new));
        String out = output(p);
        assertEquals(0, p.exitValue(), out);
        return out;
    }

    private static Process run(Path dir, String... cmd) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true);
        if (dir != null) {
            pb.directory(dir.toFile());
        }
        return pb.start();
    }

    private static String output(Process p) throws Exception {
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(p.waitFor(60, TimeUnit.SECONDS));
        return out;
    }

    private static List<Path> files(Path folder) throws IOException {
        try (Stream<Path> s = Files.list(folder)) {
            return s.sorted().toList();
        }
    }
}
