package sciens.cyrodracs.appconfig;

import demo.model.Contact;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.graphql.ExecutionGraphQlResponse;
import org.springframework.graphql.ExecutionGraphQlService;
import org.springframework.graphql.support.DefaultExecutionGraphQlRequest;
import sciens.cyrodracs.appconfig.service.DataFormSaveService;
import sciens.cyrodracs.appconfig.service.ViewDataService;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A new record starts with the entity's own defaults and keeps them for
 * every field the user does not touch (FB2, `dataForms.md` DF1; closed
 * playground model v5 gap 11, pinned since phase D6c). The web app loads the
 * defaults with {@code dataFormDefaults} and sends only the fields the user
 * changed: a contact saved untouched is active ({@code Contact.active = true}),
 * a new employment starts at 100 % ({@code Employment.workloadPercent}).
 */
@SpringBootTest
public class NewRecordDefaultsTest {

    @Autowired DataFormSaveService saveService;
    @Autowired ExecutionGraphQlService graphQl;
    @Autowired ViewDataService viewData;
    @Autowired EntityManager entityManager;

    private final List<Long> created = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        created.forEach(id -> viewData.delete("contacts", id));
        created.clear();
    }

    @Test
    void theDefaultsOfANewRecordAreTheEntitys() {
        Map<String, Object> contact = defaultsOf(graphQl, "contactForm");
        assertEquals(Boolean.TRUE, contact.get("active"), "Contact.active = true");
        assertEquals(Boolean.FALSE, contact.get("newsletter"), "Contact.newsletter = false");
        assertTrue(contact.containsKey("lastName"), "a field without a default is there, empty");
        assertNull(contact.get("lastName"));
        assertFalse(contact.containsKey("jobs"), "a GRID has no value");

        Map<String, Object> employment = defaultsOf(graphQl, "employmentForm");
        assertEquals(100, ((Number) employment.get("workload")).intValue(), "Employment.workloadPercent = 100");
        assertNull(defaultsOf(graphQl, "registrationForm").get("rating"), "no rating yet");
    }

    @Test
    void aNewContactSavedUntouchedIsActive() {
        // what the web app sends when only kind, last name and e-mail were filled in: the
        // untouched toggle and checkbox are not sent (FB2, gap 11 closed)
        Map<String, Object> sent = new HashMap<>();
        sent.put("kind", "PERSON");
        sent.put("lastName", "Untouched");
        sent.put("email", "untouched@example.org");
        Long id = save(sent);
        Contact c = entityManager.find(Contact.class, id);
        assertEquals(Boolean.TRUE, c.getActive(), "the entity default, the checkbox was not touched");
        assertEquals(Boolean.FALSE, c.getNewsletter());
        assertFalse(listIds("attention").contains(id), "an active contact with an e-mail needs no attention");
    }

    @Test
    void anUntickedCheckboxIsSavedFalse() {
        Long id = save(Map.of("kind", "PERSON", "lastName", "Unticked", "email", "unticked@example.org",
                "active", false));
        assertEquals(Boolean.FALSE, entityManager.find(Contact.class, id).getActive(), "the user's answer");
        assertTrue(listIds("attention").contains(id), "an inactive contact needs attention");
    }

    @Test
    void aFieldNotSentKeepsTheEntityDefault() {
        Long id = save(Map.of("kind", "PERSON", "lastName", "Defaulted", "email", "defaulted@example.org"));
        Contact c = entityManager.find(Contact.class, id);
        assertEquals(Boolean.TRUE, c.getActive(), "the entity's default");
        assertEquals(Boolean.FALSE, c.getNewsletter(), "the entity's default");
        assertFalse(listIds("attention").contains(id), "an active contact with an e-mail needs no attention");
    }

    /**
     * The values a new record of the form starts with, through the query the
     * web app sends ({@code dataFormDefaults}, FB2). Through GraphQL rather than
     * the service method, so the demo's tests still compile on the released
     * framework 0.3.0 (the release check builds them without the switch).
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> defaultsOf(ExecutionGraphQlService graphQl, String form) {
        var request = new DefaultExecutionGraphQlRequest(
                "query ($f: String!) { dataFormDefaults(dataFormCode: $f) { entityId values } }",
                null, Map.of("f", form), null, "defaults-" + form, Locale.ROOT);
        ExecutionGraphQlResponse response = graphQl.execute(request).block();
        assertNotNull(response, form);
        assertTrue(response.getErrors().isEmpty(), form + ": " + response.getErrors());
        Map<String, Object> data = (Map<String, Object>) ((Map<String, Object>) response.getData()).get("dataFormDefaults");
        assertNull(data.get("entityId"), form + ": a new record has no id");
        return (Map<String, Object>) data.get("values");
    }

    private Long save(Map<String, Object> values) {
        DataFormData data = new DataFormData();
        data.setDataFormCode("contactForm");
        data.setValues(new HashMap<>(values));
        Long id = saveService.save(data).getEntityId();
        assertNotNull(id);
        created.add(id);
        return id;
    }

    private List<Long> listIds(String list) {
        return viewData.getDataPaged(list, 0, 1000).items().stream()
                .map(r -> ((Number) r.get("id")).longValue()).toList();
    }
}
