package demo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.Expression;
import sciens.cyrodracs.appconfig.ExpressionType;
import sciens.cyrodracs.appconfig.ViewNode;
import sciens.cyrodracs.appconfig.ViewNodeType;
import sciens.cyrodracs.appconfig.service.DataFormEvaluationService;
import sciens.cyrodracs.appconfig.service.ViewDataService;
import sciens.cyrodracs.expression.CompileCheckService;
import sciens.cyrodracs.expression.CompileCheckService.CompileCheckResult;
import sciens.cyrodracs.testsupport.TestDatabaseSession;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The demo's test-only configuration (playground phase D6a, model v5 section
 * 3): src/test/resources/test-config.sql, applied by {@link TestDatabaseSession}
 * (surefire property {@code test.config.sql}) to the test database built from
 * the dump. Its rows have ids from {@link #FIRST_ID} on, its forms, providers,
 * renderers, expressions and views have codes starting with "t" and a capital
 * letter, and its lists sit under the menu group "Framework tests" (tTests),
 * last in the menu. The framework tests of phases D6b-D7 use these forms; this
 * class checks the rows themselves: present, only the intended config issues,
 * every expression compiles, every form evaluates and every list opens.
 */
@SpringBootTest
class TestConfigurationTests {

    /** First id of the test-only rows (test-config.sql deletes and inserts from here). */
    static final long FIRST_ID = 100000L;

    /** Rows of test-config.sql (its check line compares the same count; 247 since BF6 added the deep filter). */
    static final int ROWS = 247;

    static final List<String> FORMS = List.of("tFields", "tSearch", "tValidity", "tLockedPrice", "tFilterValues",
            "tListValue", "tLabels");
    static final List<String> PROVIDERS = List.of("tVenuesByScalar", "tTagsByListValue", "tDeepFilter");
    static final List<String> RENDERERS = List.of("tBareCountryCaption", "tLabel");
    static final List<String> EXPRESSIONS = List.of("tTypeNotOther", "tStreetCheck", "tStreetVisibleByCity",
            "tNeverEditable", "tAlwaysInvalid", "tOrganiserIdScalar", "tTagIdsList");
    static final List<String> LISTS = List.of("tFieldsList", "tLevel5", "tExpressionProviderList", "tLabelList",
            "tDeepFilterList");

    /**
     * The config issues the test rows are meant to raise (model v5 section 3), in the checker's order: the
     * searchable country select whose renderer has no search fields, and the list view on a provider with
     * an expression filter.
     */
    static final List<String> ISSUES = List.of(
            "HINT SEARCH_WITHOUT_SEARCH_FIELDS 100120",
            "WARNING LIST_VIEW_EXPRESSION_FILTER 100680");

    @Autowired AppConfigStore store;
    @Autowired DataSource dataSource;
    @Autowired CompileCheckService compileCheck;
    @Autowired DataFormEvaluationService evaluation;
    @Autowired ViewDataService viewData;

    /** A row of the test-only configuration (by id). */
    static boolean isTestRow(Long id) {
        return id != null && id >= FIRST_ID;
    }

    /** A code of the test-only configuration: "t" and a capital letter (tFields, tTests, ...). */
    static boolean isTestCode(String code) {
        return code != null && code.length() > 1 && code.charAt(0) == 't' && Character.isUpperCase(code.charAt(1));
    }

    @BeforeEach
    void reload() {
        store.reload();
    }

    private AppConfig config() {
        return store.getAppConfig();
    }

    @Test
    void theRowsAreInTheTestDatabase() throws Exception {
        assertNotNull(System.getProperty(TestDatabaseSession.CONFIG_SQL_PROPERTY), "test.config.sql not set");
        try (Connection c = dataSource.getConnection();
             ResultSet rs = c.createStatement().executeQuery(
                     "SELECT count(*) FROM app_config_object WHERE id >= " + FIRST_ID)) {
            assertTrue(rs.next());
            assertEquals(ROWS, rs.getInt(1));
        }
    }

    @Test
    void itsFormsProvidersRenderersAndExpressionsAreThere() {
        assertEquals(FORMS, testCodes(config().getDataForms().keySet()));
        assertEquals(PROVIDERS, testCodes(config().getEntityProviders().keySet()));
        assertEquals(RENDERERS, testCodes(config().getEntityRenderers().keySet()));
        assertEquals(EXPRESSIONS, testCodes(config().getExpressions().keySet()));
    }

    @Test
    void itRaisesOnlyTheIntendedConfigIssues() {
        assertEquals(ISSUES, store.getIssues().stream()
                .filter(i -> isTestRow(i.nodeId()))
                .map(i -> i.severity() + " " + i.code() + " " + i.nodeId()).toList());
    }

    @Test
    void everyTestExpressionCompiles() {
        List<String> failures = new ArrayList<>();
        for (String code : EXPRESSIONS) {
            Expression e = config().getExpressions().get(code);
            assertNotEquals(ExpressionType.CONTEXT_PATH, e.getType(), code);
            CompileCheckResult r = compileCheck.check(e.getType(), e.getBaseClass(), e.getExpression(), null);
            if (!r.valid()) failures.add(code + ": " + r.errors());
        }
        assertEquals(List.of(), failures, "test expressions that do not compile");
    }

    @Test
    void everyTestFormEvaluatesForANewRecord() {
        for (String form : FORMS) {
            assertNotNull(assertDoesNotThrow(() -> evaluation.evaluate(form, null, null, Map.of(), Set.of()), form),
                    form);
        }
    }

    @Test
    void theMenuGroupComesLastWithAFiveGroupDeepListAndEveryListOpens() {
        List<String> top = List.copyOf(config().getViewTree().keySet());
        assertEquals("tTests", top.get(top.size() - 1));
        ViewNode tests = config().getViewTree().get("tTests");
        assertEquals("Framework tests", tests.getLabel());
        List<String> lists = new ArrayList<>();
        collectLists(tests, 1, lists);
        assertEquals(List.of("tFieldsList", "tLevel5@5", "tExpressionProviderList", "tLabelList", "tDeepFilterList"),
                lists);
        for (String list : LISTS) {
            var page = assertDoesNotThrow(() -> viewData.getDataPaged(list, 0, 10), list);
            assertNotNull(page.items(), list);
        }
        assertEquals(249L, (long) viewData.getDataPaged("tLevel5", 0, 10).totalCount(), "all countries");
    }

    /** List codes below a group; a list deeper than one group carries "@" and the number of groups above it. */
    private static void collectLists(ViewNode group, int depth, List<String> lists) {
        for (ViewNode node : group.getChildren()) {
            if (node.getType() == ViewNodeType.ENTITY_LIST) lists.add(node.getCode() + (depth > 1 ? "@" + depth : ""));
            else collectLists(node, depth + 1, lists);
        }
    }

    private static List<String> testCodes(java.util.Collection<String> codes) {
        return codes.stream().filter(TestConfigurationTests::isTestCode).toList();
    }
}
