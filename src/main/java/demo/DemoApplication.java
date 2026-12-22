package demo;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import sciens.cyrodracs.EnableCyrodracs;

/**
 * The cyrodracs demo (a contact book) on the cyrodracs framework.
 * {@code @SpringBootApplication} scans and registers this package, which holds
 * the model package {@code demo.model} (setting
 * {@code cyrodracs.app.model-package}); {@link EnableCyrodracs} switches the
 * framework on.
 */
@SpringBootApplication
@EnableCyrodracs
public class DemoApplication {

    public static void main(String[] args) {
        SpringApplication.run(DemoApplication.class, args);
    }

}
