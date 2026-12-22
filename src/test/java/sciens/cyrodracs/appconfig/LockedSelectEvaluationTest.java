package sciens.cyrodracs.appconfig;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.service.DataFormEvaluationService;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A locked reference field is shown as text and loads no option list
 * (`filteredEntitySelect.md` F8). On the demo (playground phase D7d, moved
 * from photracs): the real employmentForm as opened from an organisation's
 * table contactForm.staff, whose parent reference binds the employer to the
 * organisation and locks it. Seed (dump header): 9 Donau Software GmbH with
 * two addresses; employment 6 works for 10 Nordlicht Media AG; 30 persons,
 * 10 organisations.
 */
@SpringBootTest
@Transactional(readOnly = true) // expressions run only in read-only transactions (B4)
class LockedSelectEvaluationTest {

    private static final String FORM = "employmentForm";

    @Autowired DataFormEvaluationService evaluation;
    @Autowired AppConfigStore store;

    @BeforeEach
    void reload() {
        store.reload();
    }

    private Map<String, ElementState> evaluate(Long entityId, Map<String, String> formState) {
        return evaluation.evaluate(FORM, entityId, null, formState, Set.of("employer"));
    }

    @Test
    void theLockedEmployerGetsItsTextAndNoOptions() {
        Map<String, ElementState> states = evaluate(null, Map.of("employer", "9"));
        ElementState employer = states.get("employer");
        assertNull(employer.getOptions(), "no option list for the locked employer");
        assertEquals("Donau Software GmbH", employer.getLabel());
        assertFalse(employer.isMissing());
        // the open employee select is still evaluated: the 30 persons, a plain
        // list (not more than 50 candidates, F9)
        ElementState employee = states.get("employee");
        assertFalse(employee.isSearchable(), "the open employee select stays a plain list");
        assertEquals(30, employee.getOptions().size());
        assertNull(employee.getLabel());
        // the locked value feeds the workplace's filter: Donau's two addresses
        assertEquals(2, states.get("workplace").getOptions().size());
    }

    @Test
    void aStoredRecordShowsItsStoredValue() {
        // employment 6 works for Nordlicht Media; nothing sent: the stored employer is shown
        ElementState employer = evaluate(6L, Map.of()).get("employer");
        assertNull(employer.getOptions());
        assertEquals("Nordlicht Media AG", employer.getLabel());
    }

    @Test
    void aMissingRecordIsMarkedNotAnError() {
        ElementState employer = evaluate(null, Map.of("employer", "999999")).get("employer");
        assertNull(employer.getOptions());
        assertNull(employer.getLabel());
        assertTrue(employer.isMissing());
    }

    @Test
    void noValueIsEmptyText() {
        ElementState employer = evaluate(null, Map.of()).get("employer");
        assertNull(employer.getOptions());
        assertNull(employer.getLabel());
        assertFalse(employer.isMissing());
    }

    @Test
    void withoutTheLockTheEmployerGetsOptionsAsBefore() {
        ElementState employer = evaluation.evaluate(FORM, null, null, Map.of("employer", "9"))
                .get("employer");
        assertEquals(10, employer.getOptions().size(), "the 10 organisations");
        assertNull(employer.getLabel());
    }
}
