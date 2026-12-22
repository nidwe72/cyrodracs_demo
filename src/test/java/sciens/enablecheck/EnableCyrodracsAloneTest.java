package sciens.enablecheck;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import sciens.cyrodracs.EnableCyrodracs;
import sciens.cyrodracs.testsupport.FrameworkSwitchOnCheck;

/**
 * The framework switched on by {@link EnableCyrodracs} alone (separation phase
 * S4b1, R5-QA): the boot class lies outside the framework package and has no
 * component scan of its own, as an application's will. The annotation must
 * bring the framework's beans, its packages and the model package from the
 * setting (JPA entities, repositories, registry) and the framework's own
 * {@code DataSource} and {@code GraphQlSource}. A second Spring context in the
 * test run. In the demo since playground phase D6a (moved from photracs, model
 * v5 4.5), with the demo's counts for the check of the framework's test support.
 */
@SpringBootTest(classes = EnableCyrodracsAloneTest.AloneApp.class)
class EnableCyrodracsAloneTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @EnableCyrodracs
    static class AloneApp {
    }

    /** The demo's entity types (model package {@code demo.model}, model v5 section 1). */
    static final int ENTITY_TYPES = 10;
    /** Spring Data repositories: the framework's 3 (the demo has none of its own). */
    static final int REPOSITORIES = 3;

    @Autowired ApplicationContext context;

    @Test
    void annotationAloneSwitchesTheFrameworkOn() {
        FrameworkSwitchOnCheck.assertSwitchedOn(context, ENTITY_TYPES, REPOSITORIES);
    }
}
