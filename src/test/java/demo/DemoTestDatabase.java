package demo;

import org.junit.platform.launcher.LauncherSession;
import org.junit.platform.launcher.LauncherSessionListener;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Gives every test run a fresh demo database built from the dump (playground
 * model v5 5.2, steps 1-2): once per JUnit launcher session, before any Spring
 * context starts, runs {@code db/demo-db.sh build} into a temporary folder and
 * points the tests at the new file through system properties. The dump and the
 * dev database are never written; the bootstrap database path points to a file
 * that does not exist yet, so the backend creates it for the new database.
 *
 * <p>A small test-local helper of the first slice (phase D1a); the framework's
 * generic {@code TestDatabaseSession} of {@code cyrodracs-test-support}
 * replaces it from framework 0.2.0 on (phase D4a). The temporary folder is
 * deleted when the JVM exits.
 */
public class DemoTestDatabase implements LauncherSessionListener {

    static final String DB_URL_PROPERTY = "app.default-db.url";
    static final String BOOTSTRAP_PROPERTY = "app.bootstrap.path";

    private static Path database;

    @Override
    public void launcherSessionOpened(LauncherSession session) {
        prepare();
    }

    /** The database of this test run (built on first use). */
    public static synchronized Path prepare() {
        if (database != null) return database;
        try {
            Path script = Path.of("db", "demo-db.sh").toAbsolutePath();
            if (!Files.isRegularFile(script)) {
                throw new IllegalStateException("db/demo-db.sh not found (tests run in the cyrodracs_demo folder): " + script);
            }
            Path dir = Files.createTempDirectory("cyrodracs-demo-test-db");
            Runtime.getRuntime().addShutdownHook(new Thread(() -> deleteRecursively(dir)));
            Path db = dir.resolve("demo.db");
            Path log = dir.resolve("demo-db.log");
            Process p = new ProcessBuilder(script.toString(), "build", db.toString())
                    .redirectErrorStream(true)
                    .redirectOutput(log.toFile())
                    .start();
            if (!p.waitFor(5, TimeUnit.MINUTES) || p.exitValue() != 0) {
                p.destroyForcibly();
                throw new IllegalStateException("db/demo-db.sh build failed:\n" + Files.readString(log));
            }
            System.setProperty(DB_URL_PROPERTY, "jdbc:sqlite:" + db);
            System.setProperty(BOOTSTRAP_PROPERTY, dir.resolve("bootstrap.db").toString());
            database = db;
            return db;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while building the test database", e);
        }
    }

    /** Deletes the temporary folder and everything in it; best effort at JVM exit. */
    static void deleteRecursively(Path dir) {
        if (!Files.exists(dir)) return;
        try (Stream<Path> paths = Files.walk(dir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // still open or already gone: nothing more to do at shutdown
                }
            });
        } catch (IOException ignored) {
            // folder vanished meanwhile
        }
    }
}
