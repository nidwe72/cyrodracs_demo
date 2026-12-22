package sciens.cyrodracs.appconfig;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.service.DataFormEvaluationService;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end test of a BooleanInjectable visibility rule on the demo
 * (playground phase D7b, moved from photracs): the real employmentForm, whose
 * workplace (ENTITY_SELECT on the provider addressesOfEmployer, filtered by
 * the employer through the FILTER class addressesOfEmployerFilter) shows only
 * when an employer is chosen (visibility rule employerSelected). Seed (dump
 * header): organisation 9 Donau Software has two addresses.
 */
@SpringBootTest
class VisibilityEvaluationEndToEndTest {

    static final String DONAU = "9";

    @Autowired DataFormEvaluationService evaluationService;
    @Autowired AppConfigStore appConfigStore;

    @BeforeEach
    void reloadConfig() {
        appConfigStore.reload();
    }

    @Test
    @Transactional(readOnly = true) // expressions run only in read-only transactions (B4)
    void workplaceHiddenWhenNoEmployer() {
        Map<String, ElementState> result = evaluationService.evaluate(
                "employmentForm", null, "employer", Map.of());

        ElementState workplace = result.get("workplace");
        assertNotNull(workplace, "workplace element should be in evaluation result");
        assertFalse(workplace.isVisible(), "workplace should be hidden when no employer is selected");
    }

    @Test
    @Transactional(readOnly = true) // expressions run only in read-only transactions (B4)
    void workplaceVisibleWhenEmployerSelected() {
        Map<String, ElementState> result = evaluationService.evaluate(
                "employmentForm", null, "employer", Map.of("employer", DONAU));

        ElementState workplace = result.get("workplace");
        assertNotNull(workplace, "workplace element should be in evaluation result");
        assertTrue(workplace.isVisible(), "workplace should be visible when an employer is selected");
        assertNotNull(workplace.getOptions(), "workplace options should be populated");
        assertEquals(2, workplace.getOptions().size(), "the two addresses of Donau Software");
    }

    @Test
    @Transactional(readOnly = true) // expressions run only in read-only transactions (B4)
    void initialLoadEvaluatesAllElementsWithRules() {
        // changedElement = null → initial load
        Map<String, ElementState> result = evaluationService.evaluate(
                "employmentForm", null, null, Map.of("employer", DONAU));

        // Should include the workplace (has visibilityRule + entityProviderRef)
        assertTrue(result.containsKey("workplace"), "initial load should evaluate the workplace element");

        // Should include the employer element (has entityProviderRef)
        assertTrue(result.containsKey("employer"), "initial load should evaluate the employer element");
    }

    @Test
    @Transactional(readOnly = true) // expressions run only in read-only transactions (B4)
    void initialLoadWithEmptyFormStateHidesWorkplace() {
        Map<String, ElementState> result = evaluationService.evaluate(
                "employmentForm", null, null, Map.of());

        ElementState workplace = result.get("workplace");
        assertNotNull(workplace);
        assertFalse(workplace.isVisible(), "workplace should be hidden on initial load without employer");
    }
}
