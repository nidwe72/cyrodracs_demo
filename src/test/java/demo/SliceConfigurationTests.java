package demo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.DataForm;
import sciens.cyrodracs.appconfig.DataFormElement;
import sciens.cyrodracs.appconfig.DataFormData;
import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.appconfig.ElementState;
import sciens.cyrodracs.appconfig.Expression;
import sciens.cyrodracs.appconfig.ExpressionType;
import sciens.cyrodracs.appconfig.ValidityResult;
import sciens.cyrodracs.appconfig.ViewNode;
import sciens.cyrodracs.appconfig.ViewNodeType;
import sciens.cyrodracs.appconfig.service.ColumnFilterMetadataService;
import sciens.cyrodracs.appconfig.service.DataFormEvaluationService;
import sciens.cyrodracs.appconfig.service.DataFormPersistenceService;
import sciens.cyrodracs.appconfig.service.GridDataService;
import sciens.cyrodracs.appconfig.service.ViewDataService;
import sciens.cyrodracs.expression.CompileCheckService;
import sciens.cyrodracs.expression.CompileCheckService.CompileCheckResult;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The configuration of the slice "Contacts" (phase D1b, playground model v5
 * 2.1-2.5 and 4.8) as it comes from the dump: the integrity checker finds
 * nothing, every injectable expression compiles, and every list, form and
 * table of the slice opens. The records come from the seed of the dump
 * (phase D1c; its facts are in the dump's header).
 */
@SpringBootTest
class SliceConfigurationTests {

    static final List<String> FORMS = List.of("contactForm", "addressForm", "phoneNumberForm", "countryForm",
            "tagForm", "contactTagForm", "employmentForm");

    static final List<String> PROVIDERS = List.of("allContacts", "persons", "organisations", "newsletterReaders",
            "needsAttention", "atEmails", "oldOrganisations", "allAddresses", "germanSpeaking",
            "addressesOfEmployer", "allEmployments", "formerEmployments", "partTimeEmployments", "allCountries",
            "euCountries", "allTags");

    static final List<String> RENDERERS = List.of("contactName", "countryCaption", "tagName", "addressCaption");

    /** 12 snippets and 7 classes (model v5 2.3, the slice's part). */
    static final int SNIPPETS = 12;
    static final int CLASSES = 7;

    static final List<String> LISTS = List.of("contacts", "persons", "organisations", "addresses", "employments",
            "newsletter", "attention", "atEmails", "oldOrganisations", "germanSpeaking", "former", "partTime",
            "countries", "euCountries", "tags");

    @Autowired AppConfigStore store;
    @Autowired CompileCheckService compileCheck;
    @Autowired ViewDataService viewData;
    @Autowired ColumnFilterMetadataService columnFilters;
    @Autowired DataFormPersistenceService forms;
    @Autowired DataFormEvaluationService evaluation;
    @Autowired GridDataService grids;

    /** Seed records by entity type (dump header): Chess Club Linz, its address in Linz, Austria, the tag VIP. */
    static final Map<String, Long> SEED = Map.of("CONTACT", 2L, "ADDRESS", 3L, "COUNTRY", 14L, "TAG", 1L);

    @BeforeEach
    void reload() {
        store.reload();
    }

    private AppConfig config() {
        return store.getAppConfig();
    }

    @Test
    void theIntegrityCheckerFindsNothing() {
        assertEquals(List.of(), store.getIssues().stream()
                .map(i -> i.severity() + " " + i.code() + " " + i.nodeId() + ": " + i.message()).toList());
    }

    @Test
    void theSliceHasItsFormsProvidersAndRenderers() {
        assertEquals(FORMS, List.copyOf(config().getDataForms().keySet()));
        assertEquals(PROVIDERS, List.copyOf(config().getEntityProviders().keySet()));
        assertEquals(RENDERERS, List.copyOf(config().getEntityRenderers().keySet()));
        assertEquals(List.of("welcome", "limits", "grpContacts", "grpMasterData"),
                List.copyOf(config().getViewTree().keySet()));
        List<String> lists = new ArrayList<>();
        collectLists(config().getViewTree().values(), lists);
        assertEquals(LISTS, lists);
    }

    @Test
    void everyStoredExpressionCompiles() {
        List<String> failures = new ArrayList<>();
        int snippets = 0;
        int classes = 0;
        for (Expression e : config().getExpressions().values()) {
            if (e.getType() == ExpressionType.INJECTABLE_SNIPPET) snippets++;
            else if (e.getType() == ExpressionType.INJECTABLE_CLASS) classes++;
            else continue;
            CompileCheckResult r = compileCheck.check(e.getType(), e.getBaseClass(), e.getExpression(), null);
            if (!r.valid()) failures.add(e.getCode() + ": " + r.errors());
        }
        assertEquals(List.of(), failures, "expressions that do not compile");
        assertEquals(SNIPPETS, snippets, "snippets");
        assertEquals(CLASSES, classes, "classes");
        assertEquals(SNIPPETS + CLASSES, config().getExpressions().size(), "every expression is injectable");
    }

    @Test
    void everyListOpens() {
        for (String code : LISTS) {
            var page = assertDoesNotThrow(() -> viewData.getDataPaged(code, 0, 10), code);
            assertNotNull(page.items(), code);
            assertFalse(columnFilters.getMetadata(code, null, null).isEmpty(), code + ": column filters");
        }
        assertEquals(10L, (long) viewData.getDataPaged("organisations", 0, 10).totalCount(), "the seed's organisations");
        assertEquals(33L, (long) viewData.getDataPaged("germanSpeaking", 0, 10).totalCount(),
                "the seed's addresses in AT, DE, CH, LI");
    }

    @Test
    void everyFormOpensForANewRecord() {
        // the web app loads no values for a new record (model v5 gap 11), it only evaluates the form
        for (String code : FORMS) {
            Map<String, ElementState> states = assertDoesNotThrow(
                    () -> evaluation.evaluate(code, null, null, Map.of(), Set.of()), code);
            assertNotNull(states, code);
        }
        // a new contact is a person: the visibility snippets ran
        Map<String, ElementState> contact = evaluation.evaluate("contactForm", null, null, Map.of(), Set.of());
        assertTrue(contact.get("lastName").isVisible(), "lastName of a new contact");
        assertFalse(contact.get("organisation").isVisible(), "organisation of a new contact");
        assertTrue(contact.get("jobs").isVisible(), "jobs of a new contact");
        assertFalse(contact.get("staff").isVisible(), "staff of a new contact");
    }

    @Test
    void everyFormAndTableOpensForAStoredRecord() {
        Map<String, String> formOfType = Map.of("CONTACT", "contactForm", "ADDRESS", "addressForm",
                "COUNTRY", "countryForm", "TAG", "tagForm");
        for (var entry : formOfType.entrySet()) {
            String form = entry.getValue();
            Long id = SEED.get(entry.getKey());
            assertNotNull(assertDoesNotThrow(() -> forms.load(form, id), form), form);
            assertDoesNotThrow(() -> evaluation.evaluate(form, id, null, Map.of(), Set.of()), form);
            DataForm df = config().getDataForms().get(form);
            for (DataFormElement el : df.getElements().values()) {
                if (el.getType() != DataFormElementType.GRID) continue;
                var rows = assertDoesNotThrow(
                        () -> grids.getGridData(form, el.getCode(), id, Map.of(), 0, 50), form + "." + el.getCode());
                assertNotNull(rows, form + "." + el.getCode());
            }
        }
        // the organisation: its fields and tables show, the person fields do not
        Map<String, ElementState> org = evaluation.evaluate("contactForm", SEED.get("CONTACT"), null,
                Map.of(), Set.of());
        assertTrue(org.get("organisation").isVisible(), "organisation");
        assertFalse(org.get("lastName").isVisible(), "lastName");
        assertTrue(org.get("staff").isVisible(), "staff");
        assertTrue(org.get("members").isVisible(), "members");
        assertFalse(org.get("jobs").isVisible(), "jobs of an organisation without jobs");
        // the organisation's address (Hauptplatz 7, Linz) shows in its table
        assertEquals(1L, (long) grids.getGridData("contactForm", "addresses", SEED.get("CONTACT"), Map.of(), 0, 50)
                .totalCount());
    }

    @Test
    void theValidityRulesRunWithTheirMessages() {
        Long club = SEED.get("CONTACT");
        Map<String, String> contact = check("contactForm", club, Map.of("kind", "ORGANISATION",
                "organisation", "Chess Club Linz", "founded", "999", "email", "not-an-email", "partOf", club));
        assertEquals(Map.of(
                "founded", "The founding year must lie between 1000 and " + (java.time.Year.now().getValue() + 1) + ".",
                "email", "Enter an e-mail address like anna@example.org.",
                "partOf", "An organisation cannot be part of itself."), contact);
        assertEquals(Map.of(), check("contactForm", club, Map.of("kind", "ORGANISATION",
                "organisation", "Chess Club Linz", "founded", "1921", "email", "info@schach-linz.at")));
        Map<String, String> address = check("addressForm", SEED.get("ADDRESS"), Map.of("contact", club,
                "type", "WORK", "city", "Linz", "country", SEED.get("COUNTRY"), "from", "1910", "latitude", "91"));
        assertEquals(Map.of(
                "from", "Chess Club Linz was founded in 1921; the address cannot be older.",
                "latitude", "Invalid value"), address);
        Map<String, String> country = check("countryForm", null, Map.of("code", "at", "name", "Austria"));
        assertEquals(Map.of("code", "Invalid value"), country);
    }

    /** The messages of a form check without saving, by element. */
    private Map<String, String> check(String form, Long id, Map<String, Object> values) {
        DataFormData data = new DataFormData();
        data.setDataFormCode(form);
        data.setEntityId(id);
        data.setValues(new HashMap<>(values));
        Map<String, String> messages = new HashMap<>();
        for (ValidityResult r : forms.check(data)) messages.put(r.getElement(), r.getMessage());
        return messages;
    }

    private static void collectLists(Collection<ViewNode> nodes, List<String> lists) {
        for (ViewNode node : nodes) {
            if (node.getType() == ViewNodeType.ENTITY_LIST) lists.add(node.getCode());
            collectLists(node.getChildren(), lists);
        }
    }
}
