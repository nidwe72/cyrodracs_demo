package sciens.cyrodracs.appconfig;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.graphql.ExecutionGraphQlService;
import org.springframework.graphql.ResponseError;
import org.springframework.graphql.execution.ErrorType;
import org.springframework.graphql.support.DefaultExecutionGraphQlRequest;
import org.springframework.transaction.support.TransactionTemplate;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.appconfig.service.AppConfigChangeService;
import sciens.cyrodracs.appconfig.service.AppConfigMutationService;
import sciens.cyrodracs.appconfig.service.DataFormEvaluationService;
import sciens.cyrodracs.appconfig.service.DataFormPersistenceService;
import sciens.cyrodracs.appconfig.service.FilterExecutor;
import sciens.cyrodracs.appconfig.web.AddNodeRequest;
import sciens.cyrodracs.appconfig.web.ChildValue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Gaps found while updating the guides after the bug-fix plan (2026-12-12),
 * on the demo (playground phase D7a, moved from photracs): the test-only form
 * tFields on employments (src/test/resources/test-config.sql; element
 * tEmployer 100010, element tTitle 100040 bound to jobTitle; employment 1's
 * job title does not start with "ok") and the real GRID contactForm.addresses.
 * Rows built at runtime have codes starting with {@code gf} and are deleted
 * afterwards; changed values are put back.
 */
@SpringBootTest
class GuideFindingsTest {

    @Autowired AppConfigStore store;
    @Autowired AppConfigChangeService changes;
    @Autowired AppConfigMutationService mutations;
    @Autowired AppConfigObjectRepository objects;
    @Autowired DataFormPersistenceService persistence;
    @Autowired DataFormEvaluationService evaluation;
    @Autowired ExecutionGraphQlService graphQl;
    @Autowired TransactionTemplate tx;
    @Autowired FilterExecutor filterExecutor;

    /** tFields.tEmployer (ENTITY_SELECT employer) in the test-only configuration. */
    private static final long EMPLOYER = 100010L;
    /** tFields.tTitle (TEXTAREA jobTitle) in the test-only configuration. */
    private static final long TITLE = 100040L;

    private final List<Runnable> undo = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (int i = undo.size() - 1; i >= 0; i--) undo.get(i).run();
        undo.clear();
        store.reload();
    }

    private long idOf(String code) {
        return tx.execute(s -> objects.findAll().stream().filter(o -> code.equals(o.getCode()))
                .findFirst().orElseThrow().getId());
    }

    private void expression(String code, String baseClass, String body) {
        long root = store.getAppConfig().getId();
        changes.apply(() -> mutations.addNode(new AddNodeRequest(root, "Expression", code, null)));
        long id = idOf(code);
        undo.add(() -> changes.apply(() -> mutations.deleteNode(id)));
        changes.apply(() -> mutations.setChildValues(id, null, List.of(
                new ChildValue("ExpressionType", null, "INJECTABLE_SNIPPET"),
                new ChildValue("InjectableBaseClass", null, baseClass),
                new ChildValue("ExpressionBody", body, null))));
    }

    /** Sets a value of an element; the clean-up puts back {@code previous}. */
    private void elementValue(long elementId, String path, String value, String previous) {
        changes.apply(() -> mutations.setChildValues(elementId, null, List.of(new ChildValue(path, value, null))));
        undo.add(() -> changes.apply(() -> mutations.setChildValues(elementId, null,
                List.of(new ChildValue(path, previous, null)))));
    }

    private boolean hasIssue(String code) {
        return store.getIssues().stream().anyMatch(i -> i.code().equals(code));
    }

    @Test
    void aRuleMustNameABooleanExpression() {
        expression("gfScalar", "SCALAR_VALUE", "setResult(1);");
        elementValue(EMPLOYER, "VisibilityRule/VisibilityExpressionRef", "gfScalar", null);
        assertTrue(hasIssue("WRONG_EXPRESSION_KIND"), store.getIssues().toString());
    }

    @Test
    void aRefusedMutationIsABadRequest() {
        // An element under an element: wrong parent type
        var request = new DefaultExecutionGraphQlRequest(
                "mutation { addDataFormElement(input: {parentFormId: " + EMPLOYER + ", code: \"gfWrongParent\"}) { id } }",
                null, null, null, "gf1", Locale.ROOT);
        List<ResponseError> errors = graphQl.execute(request).block().getErrors();
        assertFalse(errors.isEmpty());
        assertEquals(ErrorType.BAD_REQUEST, errors.get(0).getErrorType(), errors.toString());
    }

    @Test
    void anEditabilityRuleSeesTheStoredRecordOrTheValuesOfANewOne() {
        expression("gfOkName", "BOOLEAN_VALUE",
                "demo.model.Employment e = (demo.model.Employment) getInjectionContext().getEditorEntity();"
                        + " setResult(e != null && e.getJobTitle() != null && e.getJobTitle().startsWith(\"ok\"));");
        elementValue(TITLE, "EditabilityRule/EditabilityExpressionRef", "gfOkName", null);

        // A new record (a pending grid row too): the typed values decide
        assertEquals(Boolean.TRUE, evaluation.evaluate("tFields", null, null, Map.of("jobTitle", "ok new"))
                .get("tTitle").getEditable());
        assertTrue(check(null, "ok new").containsKey("tTitle"));
        assertFalse(check(null, "no new").containsKey("tTitle"));

        // An existing record: as stored, typing "ok" does not unlock it
        assertEquals(Boolean.FALSE, evaluation.evaluate("tFields", 1L, null, Map.of("jobTitle", "ok typed"))
                .get("tTitle").getEditable());
        assertFalse(check(1L, "ok typed").containsKey("tTitle"));
    }

    private Map<String, Object> check(Long entityId, String jobTitle) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("tTitle", jobTitle);
        DataFormData data = new DataFormData();
        data.setDataFormCode("tFields");
        data.setEntityId(entityId);
        data.setValues(values);
        persistence.checkBeforeSave(data);
        return data.getValues();
    }

    @Test
    void aBrokenBindingIsMarkedAndNeverWritten() {
        elementValue(TITLE, "DataBinding", "noSuchAttribute", "jobTitle");
        DataFormElement el = store.getAppConfig().getDataForms().get("tFields").getElements().get("tTitle");
        assertNotNull(el.getBindingProblem());
        assertTrue(el.getBindingProblem().contains("noSuchAttribute"));
        assertFalse(el.canWrite());
    }

    @Test
    void columnsSortByTheTemplateWhenTheRendererHasNoSortFields() {
        EntityRenderer renderer = new EntityRenderer();
        renderer.setEntityType("ADDRESS");
        renderer.setTemplate("{{city}} ({{contact.nationality.name}}){{#city}}{{noSuch}}{{/city}}{{city}}");
        assertEquals(List.of("city", "contact.nationality.name"),
                filterExecutor.shownTextSortFields(renderer).stream().map(SortField::getField).toList());
    }

    @Test
    void anIncompleteContextBindingIsHinted() {
        // On the real table contactForm.addresses; bindings hang on the GRID
        // since G9c2
        long grid = store.getAppConfig().getDataForms().get("contactForm").getElements().get("addresses").getId();
        changes.apply(() -> mutations.addNode(new AddNodeRequest(grid, "ContextBinding", "gfBinding", null)));
        long binding = idOf("gfBinding");
        undo.add(() -> changes.apply(() -> mutations.deleteNode(binding)));
        assertTrue(hasIssue("INCOMPLETE_CONTEXT_BINDING"));
    }
}
