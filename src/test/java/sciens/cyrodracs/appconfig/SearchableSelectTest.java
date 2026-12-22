package sciens.cyrodracs.appconfig;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.graphql.ExecutionGraphQlResponse;
import org.springframework.graphql.ExecutionGraphQlService;
import org.springframework.graphql.support.DefaultExecutionGraphQlRequest;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.service.AppConfigChangeService;
import sciens.cyrodracs.appconfig.service.AppConfigMutationService;
import sciens.cyrodracs.appconfig.service.DataFormEvaluationService;
import sciens.cyrodracs.appconfig.service.EntitySelectService;
import sciens.cyrodracs.appconfig.web.ChildValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A reference field with many candidates is searched by typing
 * (`filteredEntitySelect.md` F9). On the demo (playground phase D7d, moved
 * from photracs): the test form tSearch (src/test/resources/test-config.sql)
 * has a select over all 249 countries (tAnyCountry, renderer countryCaption
 * searching name and code), the same select with the renderer
 * tBareCountryCaption without search fields (tCountryBare: hint
 * SEARCH_WITHOUT_SEARCH_FIELDS) and one over the 6 tags (tAnyTag), which
 * keeps its plain list. The unsaved form values filter on the real
 * employmentForm.workplace. Seed (dump header): 9 Donau Software has two
 * addresses.
 */
@SpringBootTest
class SearchableSelectTest {

    /** The element tCountryBare (test-config.sql). */
    static final long COUNTRY_BARE = 100120L;

    @Autowired DataFormEvaluationService evaluation;
    @Autowired EntitySelectService selects;
    @Autowired ExecutionGraphQlService graphQl;
    @Autowired AppConfigStore store;
    @Autowired AppConfigChangeService changes;
    @Autowired AppConfigMutationService mutations;

    private final List<Runnable> undo = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (int i = undo.size() - 1; i >= 0; i--) undo.get(i).run();
        undo.clear();
        store.reload();
    }

    @Test
    @Transactional(readOnly = true)
    void aLongSelectIsSearchableAndASmallOneKeepsItsList() {
        Map<String, ElementState> states = evaluation.evaluate("tSearch", null, null, Map.of());

        ElementState countries = states.get("tAnyCountry");
        assertTrue(countries.isSearchable());
        assertEquals(249L, countries.getTotalCount());
        assertNull(countries.getOptions(), "a searchable field gets no options");

        ElementState tags = states.get("tAnyTag");
        assertFalse(tags.isSearchable());
        assertNull(tags.getTotalCount());
        // renderer tagName, sorted by name
        assertEquals(List.of("Board", "Member", "Partner", "Press", "Supplier", "VIP"),
                tags.getOptions().stream().map(EntityOption::getLabel).toList());
    }

    @Test
    void typingNarrowsAndTheCountSaysHowManyMatch() {
        var all = selects.candidatesFor("tSearch", "tAnyCountry", null, Map.of(), null, null);
        assertEquals(249, all.getTotalCount());
        assertEquals(EntitySelectService.SEARCH_THRESHOLD, all.getItems().size());

        var an = selects.candidatesFor("tSearch", "tAnyCountry", null, Map.of(), "AN", null);
        assertEquals(87, an.getTotalCount(), "contains, any case, in the name or the code");
        assertEquals(EntitySelectService.SEARCH_THRESHOLD, an.getItems().size());

        var united = selects.candidatesFor("tSearch", "tAnyCountry", null, Map.of(), " united ", null);
        assertEquals(4, united.getTotalCount(), "the term is trimmed");
        assertEquals(List.of("United Arab Emirates (AE)", "United Kingdom (GB)", "United States (US)",
                        "United States Minor Outlying Islands (UM)"),
                united.getItems().stream().map(EntityOption::getLabel).toList());

        var none = selects.candidatesFor("tSearch", "tAnyCountry", null, Map.of(), "50%_", null);
        assertEquals(0, none.getTotalCount(), "% and _ are matched literally");
    }

    @Test
    void theSizeIsCappedAtTheThreshold() {
        assertEquals(5, selects.candidatesFor("tSearch", "tAnyCountry", null, Map.of(), null, 5)
                .getItems().size());
        assertEquals(EntitySelectService.SEARCH_THRESHOLD,
                selects.candidatesFor("tSearch", "tAnyCountry", null, Map.of(), null, 1000).getItems().size());
    }

    @Test
    @Transactional(readOnly = true) // the filter expression runs only in a read-only transaction (B4)
    void theUnsavedFormValuesFilterTheCandidates() {
        // employmentForm.workplace (provider addressesOfEmployer) depends on
        // the employer chosen in the form (reloadOnChangeOf, F3)
        var forDonau = selects.candidatesFor("employmentForm", "workplace", null,
                Map.of("employer", "9"), null, null);
        assertEquals(2, forDonau.getTotalCount());
        assertEquals(2, forDonau.getItems().size());
    }

    @Test
    void theQueryIsReachableOverGraphQl() {
        var request = new DefaultExecutionGraphQlRequest("""
                { entitySelectCandidates(input: {dataFormCode: "tSearch", elementCode: "tAnyCountry",
                    term: "united", size: 3}) { totalCount items { id label } } }""",
                null, null, null, "ss1", Locale.ROOT);
        ExecutionGraphQlResponse response = graphQl.execute(request).block();
        assertTrue(response.getErrors().isEmpty(), response.getErrors().toString());
        Map<String, Object> result = response.field("entitySelectCandidates").getValue();
        assertEquals(4, ((Number) result.get("totalCount")).intValue());
        assertEquals(3, ((List<?>) result.get("items")).size());
    }

    @Test
    void aLongSelectWhoseRendererCannotSearchIsHinted() {
        // tCountryBare uses tBareCountryCaption (no search fields) over 249 countries
        assertEquals(1, bareHints().size(), store.getIssues().toString());
        assertTrue(bareHints().get(0).message().contains("tBareCountryCaption"), bareHints().toString());

        // with a renderer that searches, the hint is gone
        changes.apply(() -> mutations.setChildValues(COUNTRY_BARE, null,
                List.of(new ChildValue("EntityRendererRef", "countryCaption", null))));
        undo.add(() -> changes.apply(() -> mutations.setChildValues(COUNTRY_BARE, null,
                List.of(new ChildValue("EntityRendererRef", "tBareCountryCaption", null)))));
        assertTrue(bareHints().isEmpty(), store.getIssues().toString());
    }

    private List<ConfigIssue> bareHints() {
        return store.getIssues().stream().filter(i -> i.code().equals("SEARCH_WITHOUT_SEARCH_FIELDS")).toList();
    }
}
