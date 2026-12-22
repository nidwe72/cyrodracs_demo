package sciens.cyrodracs;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import sciens.cyrodracs.testsupport.FrameworkSwitchOnCheck;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

/**
 * The framework switched on by {@link EnableCyrodracs} (separation phase
 * S4b1, R5-QA), in the framework tests' context: the test-only boot class
 * {@link CyrodracsTestApplication} in the framework package carries
 * {@code @EnableAutoConfiguration} and {@code @EnableCyrodracs}, so the
 * framework package is registered twice; that must give the same single
 * beans. The framework half of a split class (playground phase D6b, model v5
 * 4.5): in the demo with the demo's counts. photracs keeps its own switch-on
 * check in {@code photracs.PhotracsApplicationTests}; a boot class outside
 * both packages is checked by {@code sciens.enablecheck.EnableCyrodracsAloneTest}.
 */
@SpringBootTest
class EnableCyrodracsTest {

    /** The demo's entity types (model package {@code demo.model}, model v5 section 1). */
    static final int ENTITY_TYPES = 10;
    /** Spring Data repositories: the framework's 3 (the demo has none of its own). */
    static final int REPOSITORIES = 3;

    @Autowired ApplicationContext context;

    @Test
    void frameworkIsSwitchedOnOnce() {
        FrameworkSwitchOnCheck.assertSwitchedOn(context, ENTITY_TYPES, REPOSITORIES);
    }

    @Test
    void aPackageInsideAnotherIsLeftOut() {
        // a boot class in the framework package with the model package below it
        assertArrayEquals(new String[]{"sciens.cyrodracs"}, CyrodracsPackagesRegistrar.packagesToRegister(
                List.of("sciens.cyrodracs", "sciens.cyrodracs.model"),
                List.of("sciens.cyrodracs", "sciens.cyrodracs", "sciens.cyrodracs.model")));
        // an app whose boot class lies above its model package (as demo.DemoApplication above demo.model)
        assertArrayEquals(new String[]{"sciens.cyrodracs"}, CyrodracsPackagesRegistrar.packagesToRegister(
                List.of("sciens.cyrodracs", "demo.model"),
                List.of("demo", "sciens.cyrodracs", "demo.model")));
        // a boot class in the framework package, model elsewhere (as CyrodracsTestApplication)
        assertArrayEquals(new String[]{"sciens.cyrodracs", "demo.model"},
                CyrodracsPackagesRegistrar.packagesToRegister(
                        List.of("sciens.cyrodracs", "demo.model"),
                        List.of("sciens.cyrodracs", "sciens.cyrodracs", "demo.model")));
        // boot class elsewhere: both packages registered
        assertArrayEquals(new String[]{"sciens.cyrodracs", "demo.model"},
                CyrodracsPackagesRegistrar.packagesToRegister(
                        List.of("sciens.cyrodracs", "demo.model"),
                        List.of("org.boot", "sciens.cyrodracs", "demo.model")));
    }
}
