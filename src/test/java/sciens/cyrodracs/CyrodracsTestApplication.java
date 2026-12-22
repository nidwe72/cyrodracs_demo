package sciens.cyrodracs;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;

/**
 * Test-only boot class of the framework tests in the demo (playground phase
 * D6a, model v5 4.5; the same class as in photracs since separation phase
 * S4b2): the framework tests below {@code sciens.cyrodracs} find it as their
 * {@code @SpringBootConfiguration}, since the demo's boot class
 * ({@code demo.DemoApplication}) lies in another package. Like an
 * application's, it switches the framework on with {@link EnableCyrodracs};
 * the model package comes from the setting {@code cyrodracs.app.model-package}
 * ({@code demo.model}). No component scan of its own:
 * {@code CyrodracsConfiguration} scans the framework and leaves this class out.
 */
@SpringBootConfiguration
@EnableAutoConfiguration
@EnableCyrodracs
public class CyrodracsTestApplication {
}
