package sciens.cyrodracs.expression;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.Expression;
import sciens.cyrodracs.appconfig.ExpressionType;
import sciens.cyrodracs.expression.CompileCheckService.CompileCheckResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Safety net (lenses.md L18.19, phase P1) in the demo: the framework half of
 * a split class (playground phase D6b, model v5 4.5). A getter that a model
 * change moves or renames must fail this test, not a form the user opens.
 *
 * <p>Every stored injectable expression body, the demo's (ids below 100000,
 * from the dump) and those of {@code test-config.sql} (ids from 100000), goes
 * through {@link CompileCheckService#check}. The configuration integrity
 * checker reports nothing but the two issues the test configuration raises
 * on purpose (model v5 section 3). photracs keeps the same check on its own
 * configuration ({@code photracs.guards.StoredExpressionsCompileTest}).
 */
@SpringBootTest
class StoredExpressionsCompileTest {

    private static final long FIRST_TEST_CONFIG_ID = 100000L;

    /**
     * The only configuration issues known today, code and node id: the
     * searchable country select of tSearch whose renderer has no search
     * fields, and the list view tExpressionProviderList on a provider with an
     * expression filter.
     */
    private static final List<String> KNOWN_ISSUES = List.of(
            "HINT SEARCH_WITHOUT_SEARCH_FIELDS 100120",
            "WARNING LIST_VIEW_EXPRESSION_FILTER 100680");

    @Autowired AppConfigStore store;
    @Autowired CompileCheckService compileCheck;

    @BeforeEach
    void reload() {
        store.reload();
    }

    private static boolean injectable(Expression e) {
        return e.getType() == ExpressionType.INJECTABLE_CLASS || e.getType() == ExpressionType.INJECTABLE_SNIPPET;
    }

    @Test
    void everyStoredExpressionBodyCompiles() {
        List<String> failures = new ArrayList<>();
        Map<String, Integer> counted = new TreeMap<>();
        for (Expression e : store.getAppConfig().getExpressions().values()) {
            if (!injectable(e)) continue;
            String part = e.getId() < FIRST_TEST_CONFIG_ID ? "app" : "test";
            counted.merge(part + " " + e.getType(), 1, Integer::sum);
            CompileCheckResult r = compileCheck.check(e.getType(), e.getBaseClass(), e.getExpression(), null);
            if (!r.valid()) failures.add(e.getCode() + " (" + e.getId() + "): " + r.errors());
        }
        assertEquals(List.of(), failures, "stored expression bodies that do not compile");
        // the demo's configuration (model v5 2.3 plus formContextOn) and the test configuration (section 3)
        assertEquals(Map.of("app INJECTABLE_CLASS", 7, "app INJECTABLE_SNIPPET", 24,
                "test INJECTABLE_CLASS", 2, "test INJECTABLE_SNIPPET", 5), withZeros(counted), counted.toString());
    }

    private static Map<String, Integer> withZeros(Map<String, Integer> counted) {
        Map<String, Integer> out = new TreeMap<>(counted);
        for (String part : List.of("app", "test")) {
            for (ExpressionType t : List.of(ExpressionType.INJECTABLE_CLASS, ExpressionType.INJECTABLE_SNIPPET)) {
                out.putIfAbsent(part + " " + t, 0);
            }
        }
        return out;
    }

    /** The check this test relies on: an unknown getter in a stored body does not compile. */
    @Test
    void aBodyWithAnUnknownGetterFails() {
        Expression e = store.getAppConfig().getExpressions().get("isOrganisation");
        assertTrue(compileCheck.check(e.getType(), e.getBaseClass(), e.getExpression(), null).valid());
        String broken = e.getExpression().replace("c.getKind()", "c.getNoSuchKind()");
        assertNotEquals(e.getExpression(), broken);
        assertFalse(compileCheck.check(e.getType(), e.getBaseClass(), broken, null).valid());
    }

    @Test
    void theIntegrityCheckerReportsOnlyTheKnownIssues() {
        List<String> issues = store.getIssues().stream()
                .map(i -> i.severity() + " " + i.code() + " " + i.nodeId())
                .sorted().toList();
        assertEquals(KNOWN_ISSUES, issues,
                store.getIssues().stream().map(ConfigIssue::message).toList().toString());
    }
}
