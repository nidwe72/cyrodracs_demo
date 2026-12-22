package sciens.cyrodracs.appconfig;

import demo.model.Address;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.graphql.ExecutionGraphQlResponse;
import org.springframework.graphql.ExecutionGraphQlService;
import org.springframework.graphql.support.DefaultExecutionGraphQlRequest;
import org.springframework.transaction.support.TransactionTemplate;
import sciens.cyrodracs.appconfig.service.DataFormPersistenceService;
import sciens.cyrodracs.appconfig.service.DataFormSaveService;

import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The element type YEAR_PICKER (FC3, `dataForms.md`) on the demo (playground
 * phase D7b, moved from photracs): the real addressForm's {@code from}
 * (fromYear, rule addressFromYearValid: 1900 .. next year). The type is read
 * from the configuration and sent to the frontend; the picker has no range
 * of its own (only the rule gives a message) and its value is a whole
 * number. Seed (dump header): address 11 is Anna Berger's (a person, so no
 * founding year limits it), from 2015.
 */
@SpringBootTest
class YearPickerTypeTest {

    static final long ADDRESS = 11L;
    static final int NEXT_YEAR = Year.now().getValue() + 1;
    static final String RANGE = "The year must lie between 1900 and " + NEXT_YEAR + ".";

    @Autowired AppConfigStore store;
    @Autowired ExecutionGraphQlService graphQl;
    @Autowired DataFormPersistenceService persistence;
    @Autowired DataFormSaveService saveService;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;

    private static DataFormData form(Map<String, Object> values) {
        DataFormData d = new DataFormData();
        d.setDataFormCode("addressForm");
        d.setEntityId(ADDRESS);
        d.setValues(new LinkedHashMap<>(values));
        return d;
    }

    /** The message of the year field ("" for none). */
    private String check(Object year) {
        for (ValidityResult r : persistence.check(form(Map.of("from", year)))) {
            if ("from".equals(r.getElement())) return r.getMessage();
        }
        return "";
    }

    private Integer fromYear() {
        return tx.execute(s -> entityManager.find(Address.class, ADDRESS).getFromYear());
    }

    @Test
    void theTypeIsReadAndHasNoProblem() {
        DataFormElement year = store.getAppConfig().getDataForms().get("addressForm").getElements().get("from");
        assertEquals(DataFormElementType.YEAR_PICKER, year.getType());
        assertNull(year.getBindingProblem());
        assertTrue(store.getIssues().stream().noneMatch(i -> i.toString().contains("addressForm")),
                store.getIssues().toString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void theTypeIsAFieldOfTheConfigurationQuery() {
        var request = new DefaultExecutionGraphQlRequest(
                "{ appConfig { dataForms { code elements { code type } } } }",
                null, Map.of(), Map.of(), "year-picker", Locale.ENGLISH);
        ExecutionGraphQlResponse response = graphQl.execute(request).block();
        assertNotNull(response);
        assertTrue(response.getErrors().isEmpty(), response.getErrors().toString());
        List<Map<String, Object>> forms = response.field("appConfig.dataForms").getValue();
        Map<String, Object> f = forms.stream().filter(x -> "addressForm".equals(x.get("code"))).findFirst().orElseThrow();
        Map<String, Object> year = ((List<Map<String, Object>>) f.get("elements")).stream()
                .filter(e -> "from".equals(e.get("code"))).findFirst().orElseThrow();
        assertEquals("YEAR_PICKER", year.get("type"));
    }

    @Test
    void noRangeOfItsOwnOnlyTheRuleGivesAMessage() {
        assertEquals("", check(1900), "the rule's first year");
        assertEquals("", check(NEXT_YEAR));
        assertEquals(RANGE, check(1899));
        assertEquals(RANGE, check(NEXT_YEAR + 1));
        assertEquals("whole number expected", check("1999.5"));
    }

    @Test
    void aYearIsSavedAsAWholeNumber() {
        Integer before = fromYear();
        try {
            saveService.save(form(Map.of("from", 2016)));
            assertEquals(2016, fromYear());
        } finally {
            tx.executeWithoutResult(s -> entityManager.find(Address.class, ADDRESS).setFromYear(before));
        }
    }
}
