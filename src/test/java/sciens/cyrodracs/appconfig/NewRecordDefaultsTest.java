package sciens.cyrodracs.appconfig;

import demo.model.Contact;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import sciens.cyrodracs.appconfig.service.DataFormSaveService;
import sciens.cyrodracs.appconfig.service.ViewDataService;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A new contact saved untouched is inactive (playground model v5 gap 11,
 * phase D6c). Pins gap 11: the web app loads no values for a new record and
 * starts a CHECKBOX or TOGGLE at false; it sends every field, so the
 * contact's {@code active} (entity default true) is saved false, and the new
 * contact shows up in the list "Needs attention" (inactive or without
 * e-mail). The backend keeps an entity default only for a field the client
 * does not send. When the web app shows the entity's defaults for a new
 * record, the first case of this test should save {@code active = true}.
 */
@SpringBootTest
class NewRecordDefaultsTest {

    @Autowired DataFormSaveService saveService;
    @Autowired ViewDataService viewData;
    @Autowired EntityManager entityManager;

    private final List<Long> created = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        created.forEach(id -> viewData.delete("contacts", id));
        created.clear();
    }

    @Test
    void aNewContactSavedUntouchedIsInactive_pinsGap11() {
        // what the web app sends when only kind and last name were filled in: the toggle and the checkbox as false
        Map<String, Object> sent = new HashMap<>();
        sent.put("kind", "PERSON");
        sent.put("lastName", "Untouched");
        sent.put("email", "untouched@example.org");
        sent.put("newsletter", false);
        sent.put("active", false);
        Long id = save(sent);
        Contact c = entityManager.find(Contact.class, id);
        assertEquals(Boolean.FALSE, c.getActive(), "active, as the untouched checkbox sent it (gap 11)");
        assertEquals(Boolean.FALSE, c.getNewsletter());
        assertTrue(listIds("attention").contains(id), "the new contact needs attention: it is inactive");
    }

    @Test
    void aFieldNotSentKeepsTheEntityDefault() {
        Long id = save(Map.of("kind", "PERSON", "lastName", "Defaulted", "email", "defaulted@example.org"));
        Contact c = entityManager.find(Contact.class, id);
        assertEquals(Boolean.TRUE, c.getActive(), "the entity's default");
        assertEquals(Boolean.FALSE, c.getNewsletter(), "the entity's default");
        assertFalse(listIds("attention").contains(id), "an active contact with an e-mail needs no attention");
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
