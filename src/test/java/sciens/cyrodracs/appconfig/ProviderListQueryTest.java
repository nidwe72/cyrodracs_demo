package sciens.cyrodracs.appconfig;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.graphql.ExecutionGraphQlResponse;
import org.springframework.graphql.ExecutionGraphQlService;
import org.springframework.graphql.support.DefaultExecutionGraphQlRequest;
import org.springframework.transaction.support.TransactionTemplate;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeRepository;
import sciens.cyrodracs.appconfig.service.ProviderListRefusedException;
import sciens.cyrodracs.appconfig.service.ProviderListService;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The generic list query on the demo's database (`widgetLibrary.md` WG5.2,
 * WG5.3, phase WB2): a list asked by provider and renderer code over the
 * whole table, search and page, the cap, the list-view filter rule B4
 * (fixed conditions only; a provider that filters by expression is
 * flagged), the renderer that must fit the provider, the built-in
 * {@code cy:} lists and the reserved prefix (checker RESERVED_PREFIX).
 * Seed (dump header): 249 countries, 45 addresses. The parts without a
 * database: {@code ProviderListServiceTest} in the framework.
 */
@SpringBootTest
class ProviderListQueryTest {

    /** Rows of this test, above the test-only configuration and ConfigIssueCodesTest's rows. */
    static final long FIRST_ID = 191000L;

    @Autowired ProviderListService lists;
    @Autowired ExecutionGraphQlService graphQl;
    @Autowired AppConfigStore store;
    @Autowired AppConfigTypeRepository types;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;

    @AfterEach
    void cleanUp() {
        tx.executeWithoutResult(s -> entityManager.createNativeQuery(
                "delete from app_config_object where id >= " + FIRST_ID).executeUpdate());
        store.reload();
    }

    @Test
    void theSearchRunsOverTheWholeTableAndThePageOnlyLimitsTheAnswer() {
        Map<String, Object> first = list("""
                {provider: "allCountries", renderer: "countryCaption", search: "united", size: 3}""");
        assertEquals(4, number(first, "totalCount"), "all matches over the whole table");
        assertEquals(3, items(first).size());
        assertEquals(0, number(first, "page"));
        assertEquals(3, number(first, "size"));
        assertEquals(false, first.get("formFiltered"));
        Map<String, Object> item = items(first).get(0);
        assertNotNull(item.get("id"), "a record carries its id");
        assertNull(item.get("code"));
        assertTrue(((String) item.get("label")).matches(".* \\([A-Z]{2,3}\\)"), item.toString());

        Map<String, Object> second = list("""
                {provider: "allCountries", renderer: "countryCaption", search: "united", page: 1, size: 3}""");
        assertEquals(1, items(second).size(), "the fourth match");
        assertEquals(4, number(second, "totalCount"));
    }

    @Test
    void thePageSizeIsCapped() {
        Map<String, Object> capped = list("{provider: \"allCountries\", renderer: \"countryCaption\", size: 1000}");
        assertEquals(ProviderListService.MAX_PAGE_SIZE, items(capped).size());
        assertEquals(ProviderListService.MAX_PAGE_SIZE, number(capped, "size"));
        assertEquals(249, number(capped, "totalCount"));

        Map<String, Object> standard = list("{provider: \"allCountries\", renderer: \"countryCaption\"}");
        assertEquals(ProviderListService.DEFAULT_PAGE_SIZE, items(standard).size());
    }

    @Test
    void aFixedFilterIsKept() {
        long eu = lists.list("euCountries", "countryCaption", null, 0, 50).getTotalCount();
        assertTrue(eu > 0 && eu < 249, "only the EU members: " + eu);
        assertFalse(lists.list("euCountries", "countryCaption", null, 0, 50).isFormFiltered());
    }

    @Test
    void anExpressionFilterIsLeftOutAndFlagged() {
        long all = lists.list("allAddresses", "addressCaption", null, 0, 1).getTotalCount();
        assertEquals(45, all);
        // a filter class (FilterInjectableRef addressesOfEmployerFilter): not run without a form
        ProviderListPage injected = lists.list("addressesOfEmployer", "addressCaption", null, 0, 1);
        assertEquals(all, injected.getTotalCount(), "B4: the filter expression does not run");
        assertTrue(injected.isFormFiltered());
        // a condition whose value comes from an expression (organiserIdOfEditor): left out, not "= null"
        ProviderListPage condition = lists.list("venuesOfOrganiser", "addressCaption", null, 0, 1);
        assertEquals(all, condition.getTotalCount(), "B4: the expression condition is left out");
        assertTrue(condition.isFormFiltered());
    }

    @Test
    void aRendererThatDoesNotFitTheProviderIsRefused() {
        ExecutionGraphQlResponse response = execute("""
                { providerList(input: {provider: "persons", renderer: "countryCaption"}) { totalCount } }""");
        assertEquals(1, response.getErrors().size(), response.getErrors().toString());
        assertEquals("BAD_REQUEST", response.getErrors().get(0).getErrorType().toString());
        assertEquals("Renderer 'countryCaption' does not fit provider 'persons': it draws COUNTRY,"
                + " the provider lists CONTACT", response.getErrors().get(0).getMessage());

        assertEquals(1, lists.list("persons", "contactName", null, 0, 1).getItems().size(), "its own renderer fits");
    }

    @Test
    void theBuiltInListsOverGraphQl() {
        Map<String, Object> types = list("{provider: \"cy:elementTypes\", renderer: \"elementType\", search: \"grid\"}");
        assertEquals(List.of(Map.of("code", "GRID", "label", "Grid")),
                items(types).stream().map(i -> Map.of("code", i.get("code"), "label", i.get("label"))).toList());
        assertNull(items(types).get(0).get("id"));

        Map<String, Object> directions = list("{provider: \"cy:enumValues:SortDirection\", renderer: \"code\"}");
        assertEquals(List.of("ASC", "DESC"), items(directions).stream().map(i -> i.get("code")).toList());
    }

    @Test
    void anApplicationProviderWithTheReservedPrefixIsWarnedAndNeverListed() {
        insert(FIRST_ID, "cy:people", null, store.getAppConfig().getId(), type("EntityProvider"));
        insert(FIRST_ID + 1, "CONTACT", "CONTACT", FIRST_ID, type("EntityProviderEntityType"));
        store.reload();
        assertTrue(store.getAppConfig().getEntityProviders().containsKey("cy:people"), "the provider is loaded");
        assertTrue(store.getIssues().stream().anyMatch(i -> "RESERVED_PREFIX".equals(i.code())
                        && Long.valueOf(FIRST_ID).equals(i.nodeId()) && "WARNING".equals(i.severity())),
                store.getIssues().toString());
        assertThrows(ProviderListRefusedException.class, () -> lists.list("cy:people", "contactName", null, 0, 5));
    }

    // ── helpers ──────────────────────────────────────────────────────

    private Map<String, Object> list(String input) {
        ExecutionGraphQlResponse response = execute("{ providerList(input: " + input
                + ") { totalCount page size formFiltered items { id code label } } }");
        assertTrue(response.getErrors().isEmpty(), response.getErrors().toString());
        return response.field("providerList").getValue();
    }

    private ExecutionGraphQlResponse execute(String document) {
        return graphQl.execute(new DefaultExecutionGraphQlRequest(document, null, null, null, "pl1", Locale.ROOT))
                .block();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> items(Map<String, Object> page) {
        return (List<Map<String, Object>>) page.get("items");
    }

    private static int number(Map<String, Object> page, String key) {
        return ((Number) page.get(key)).intValue();
    }

    private long type(String code) {
        return types.findByCode(code).orElseThrow().getId();
    }

    private void insert(long id, String code, String enumValue, Long parent, long typeId) {
        tx.executeWithoutResult(s -> entityManager.createNativeQuery(
                        "insert into app_config_object (id, code, enum_value, parent_object_id, type_id) values (?, ?, ?, ?, ?)")
                .setParameter(1, id).setParameter(2, code).setParameter(3, enumValue).setParameter(4, parent)
                .setParameter(5, typeId).executeUpdate());
    }
}
