package sciens.cyrodracs.appconfig;

import demo.model.Address;
import demo.model.Event;
import demo.model.PriceKind;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.graphql.ExecutionGraphQlService;
import org.springframework.graphql.support.DefaultExecutionGraphQlRequest;
import org.springframework.transaction.support.TransactionTemplate;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.appconfig.service.AppConfigChangeService;
import sciens.cyrodracs.appconfig.service.AppConfigMutationService;
import sciens.cyrodracs.appconfig.service.DataFormEvaluationService;
import sciens.cyrodracs.appconfig.service.DataFormPersistenceService;
import sciens.cyrodracs.appconfig.service.DataFormSaveService;
import sciens.cyrodracs.appconfig.web.AddNodeRequest;
import sciens.cyrodracs.appconfig.web.ChildValue;
import sciens.cyrodracs.expression.EditorEntityBuilder;

import java.math.BigDecimal;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Validity rules (FC1, `validity.md` VR) on the demo (playground phase D7b,
 * moved from photracs; model v5 section 3):
 * <ul>
 *   <li>the real addressForm: the year rule with its own message on
 *       {@code from} (addressFromYearValid, a class: 1900 .. next year, and
 *       not before the founding year of the address's contact, so it reads
 *       the parent), the cross-field rule on {@code to} (addressToYearValid,
 *       a snippet: the standard text), the range rule on {@code latitude};</li>
 *   <li>the real contactForm.addresses for the rows of a parent;</li>
 *   <li>the real eventForm for hidden fields: {@code price} (mandatory, shown
 *       for FIXED and RANGE) and {@code maxPrice} (mandatory, shown for RANGE,
 *       rule maxPriceNotBelowPrice);</li>
 *   <li>the test-only forms of src/test/resources/test-config.sql: tValidity
 *       on addresses (a rule on the dropdown tVType with its own message; the
 *       street rule that crashes or gives no answer; the street's visibility
 *       rule that crashes or gives no answer by city) and tLockedPrice on
 *       events (the locked tCapacity whose rule always fails).</li>
 * </ul>
 * Seed (dump header): address 11 is Anna Berger's (a person, from 2015, no
 * end year), address 25 runs 2010-2023; organisation 1 was founded 1920, 6
 * Hiking Group Salzburg 1955; event 1 is FREE, event 2 FIXED (capacity 120),
 * event 3 a RANGE 15-40. Changed records are put back afterwards.
 */
@SpringBootTest
class ValidityRuleTest {

    static final long ADDRESS = 11L;
    static final long ADDRESS_WITH_END = 25L;
    static final long ORGANISATION = 1L;
    static final long FOUNDED_1955 = 6L;
    static final long FREE_EVENT = 1L;
    static final long FIXED_EVENT = 2L;
    static final long RANGE_EVENT = 3L;
    /** tValidity.tVCity in the test-only configuration: an element without a rule. */
    static final long CITY_WITHOUT_RULE = 100220L;

    /** The message of addressFromYearValid for a year out of range. */
    static final String RANGE = "The year must lie between 1900 and " + (Year.now().getValue() + 1) + ".";

    @Autowired DataFormPersistenceService persistence;
    @Autowired DataFormSaveService saveService;
    @Autowired DataFormEvaluationService evaluation;
    @Autowired EditorEntityBuilder editorEntityBuilder;
    @Autowired EntityManager entityManager;
    @Autowired ExecutionGraphQlService graphQl;
    @Autowired TransactionTemplate tx;
    @Autowired AppConfigStore store;
    @Autowired AppConfigChangeService changes;
    @Autowired AppConfigMutationService mutations;
    @Autowired AppConfigObjectRepository objects;

    private final List<Runnable> undo = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (int i = undo.size() - 1; i >= 0; i--) undo.get(i).run();
        undo.clear();
    }

    private Address address(long id) {
        return tx.execute(s -> entityManager.find(Address.class, id));
    }

    private Event event(long id) {
        return tx.execute(s -> entityManager.find(Event.class, id));
    }

    /** Puts address {@code id} back as it is now, after the test. */
    private Address keepAddress(long id) {
        Address before = address(id);
        undo.add(() -> tx.executeWithoutResult(s -> {
            Address a = entityManager.find(Address.class, id);
            a.setType(before.getType());
            a.setStreet(before.getStreet());
            a.setCity(before.getCity());
            a.setFromYear(before.getFromYear());
            a.setToYear(before.getToYear());
            a.setLatitude(before.getLatitude());
        }));
        return before;
    }

    /** Puts event {@code id} back as it is now, after the test. */
    private Event keepEvent(long id) {
        Event before = event(id);
        undo.add(() -> tx.executeWithoutResult(s -> {
            Event e = entityManager.find(Event.class, id);
            e.setPriceKind(before.getPriceKind());
            e.setPrice(before.getPrice());
            e.setMaxPrice(before.getMaxPrice());
            e.setCapacity(before.getCapacity());
            e.setDescription(before.getDescription());
        }));
        return before;
    }

    private static DataFormData form(String code, Long id, Map<String, Object> values, PendingChild... children) {
        DataFormData d = new DataFormData();
        d.setDataFormCode(code);
        d.setEntityId(id);
        d.setValues(new LinkedHashMap<>(values));
        d.setPendingChildren(new ArrayList<>(List.of(children)));
        return d;
    }

    private static Map<String, Object> values(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    /** The messages of a check of {@code code}, one per element. */
    private Map<String, String> check(String code, Long id, Map<String, Object> values) {
        Map<String, String> out = new LinkedHashMap<>();
        for (ValidityResult r : persistence.check(form(code, id, values))) {
            assertNull(out.put(r.getElement(), r.getMessage()), "one message per element");
        }
        return out;
    }

    private Map<String, String> check(Long id, Map<String, Object> values) {
        return check("addressForm", id, values);
    }

    private String refusal(DataFormData data) {
        return assertThrows(IllegalArgumentException.class, () -> saveService.save(data)).getMessage();
    }

    // ── Messages ──────────────────────────────────────────────────────

    @Test
    void aRuleWithItsOwnMessageAndOneWithTheStandardText() {
        assertEquals(Map.of("from", RANGE), check(ADDRESS, values("from", 1800)));
        // A rule on a dropdown, a class with its own message
        assertEquals(Map.of("tVType", "Choose a type other than OTHER."),
                check("tValidity", ADDRESS, values("tVType", "OTHER")));
        // Cross-field: a snippet cannot override getMessage, so the standard text
        assertEquals(Map.of("to", "Invalid value"), check(ADDRESS, values("from", 2000, "to", 1990)));
        assertEquals(Map.of(), check(ADDRESS, values("from", 2000, "to", 2000)));
    }

    @Test
    void theCheckCollectsEveryMessageAndSeesTheStoredRecord() {
        // to (toYear) is not sent: the rule reads the stored 2023 against the new 2024
        assertEquals(Map.of("to", "Invalid value", "latitude", "Invalid value"),
                check(ADDRESS_WITH_END, values("from", 2024, "latitude", 95)));
        // A new record: only what the form sends
        assertEquals(Map.of("from", RANGE), check(null, values("city", "new", "from", 3000)));
    }

    @Test
    void theCheckWritesNothing() {
        Address before = keepAddress(ADDRESS);
        check(ADDRESS, values("from", 1600, "city", "changed by the check"));
        Address after = address(ADDRESS);
        assertEquals(before.getFromYear(), after.getFromYear());
        assertEquals(before.getCity(), after.getCity());
    }

    // ── Save ──────────────────────────────────────────────────────────

    @Test
    void saveRefusesARecordThatBreaksARuleAndStopsAtTheFirst() {
        Address before = keepAddress(ADDRESS);
        String message = refusal(form("addressForm", ADDRESS,
                values("from", 1600, "to", 1500, "city", "not saved")));
        assertEquals("Field 'from': " + RANGE, message);
        assertEquals(before.getCity(), address(ADDRESS).getCity());
    }

    @Test
    void saveAcceptsAValidRecord() {
        keepAddress(ADDRESS);
        saveService.save(form("addressForm", ADDRESS, values("from", 2014, "to", 2019)));
        Address a = address(ADDRESS);
        assertEquals(2014, a.getFromYear());
        assertEquals(2019, a.getToYear());
    }

    // ── Wrong kind of value (B4) ──────────────────────────────────────

    @Test
    void aDecimalInAWholeNumberFieldIsAMessageOfThatField() {
        // The year rule does not run on a value that could not be set
        assertEquals(Map.of("from", "whole number expected"), check(ADDRESS, values("from", 19.5)));
        assertEquals(Map.of("from", "whole number expected"), check(ADDRESS, values("from", "19.5")));
        assertEquals(Map.of("from", "number too large"), check(ADDRESS, values("from", "99999999999")));
        assertEquals(Map.of("latitude", "number too large"), check(ADDRESS, values("latitude", "1e400")));
        keepAddress(ADDRESS);
        assertEquals("Field 'from': whole number expected",
                refusal(form("addressForm", ADDRESS, values("from", 19.5))));
    }

    @Test
    void theFormEvaluationKeepsWorkingWithAWrongNumber() {
        // The record the expressions see leaves the year empty; the price kind still counts
        Map<String, ElementState> states = evaluation.evaluate("eventForm", FREE_EVENT, null,
                Map.of("year", "19.5", "priceKind", "RANGE"));
        assertTrue(states.get("maxPrice").isVisible());
        Address built = tx.execute(s -> editorEntityBuilder.buildFromFormState(Address.class, null,
                Map.of("fromYear", "19.5", "city", "x", "contact", "not a number")));
        assertNull(built.getFromYear());
        assertNull(built.getContact());
        assertEquals("x", built.getCity());
    }

    // ── Hidden and locked fields ─────────────────────────────────────

    @Test
    void aHiddenFieldIsSavedEmptyAndItsMandatoryAndRuleAreSkipped() {
        keepEvent(RANGE_EVENT);
        // The stored range becomes a fixed price: maxPrice is hidden; it is
        // mandatory and its value breaks its rule (5 < 15), yet Save succeeds
        assertEquals(Map.of(), check("eventForm", RANGE_EVENT, values("priceKind", "FIXED", "maxPrice", 5)));
        saveService.save(form("eventForm", RANGE_EVENT, values("priceKind", "FIXED", "maxPrice", 5)));
        Event e = event(RANGE_EVENT);
        assertEquals(PriceKind.FIXED, e.getPriceKind());
        assertEquals(0, new BigDecimal("15").compareTo(e.getPrice()), "the visible price stays");
        assertNull(e.getMaxPrice(), "a field that does not apply has no value");
    }

    @Test
    void aHiddenFieldIsEmptiedEvenWhenTheFormDoesNotSendIt() {
        keepEvent(RANGE_EVENT);
        saveService.save(form("eventForm", RANGE_EVENT, values("priceKind", "FREE")));
        Event e = event(RANGE_EVENT);
        assertNull(e.getPrice());
        assertNull(e.getMaxPrice());
    }

    @Test
    void aVisibleMandatoryFieldStillBlocks() {
        keepEvent(RANGE_EVENT);
        String message = refusal(form("eventForm", RANGE_EVENT, values("priceKind", "RANGE", "maxPrice", null)));
        assertEquals("Field 'maxPrice' is mandatory and must not be empty", message);
        assertEquals(Map.of("maxPrice", "Invalid value"),
                check("eventForm", RANGE_EVENT, values("price", 30, "maxPrice", 20)));
    }

    @Test
    void aLockedFieldKeepsItsStoredValueAndItsRuleIsSkipped() {
        Event before = keepEvent(FIXED_EVENT);
        // tCapacity is locked and its rule always fails
        assertEquals(Map.of(), check("tLockedPrice", FIXED_EVENT, values("tCapacity", 9)));
        saveService.save(form("tLockedPrice", FIXED_EVENT, values("tCapacity", 9, "tDescription", "locked test")));
        Event after = event(FIXED_EVENT);
        assertEquals(120, before.getCapacity());
        assertEquals(before.getCapacity(), after.getCapacity());
        assertEquals("locked test", after.getDescription());
    }

    // ── Rules that cannot decide ─────────────────────────────────────

    @Test
    void aRuleThatCrashesOrGivesNoAnswerBlocksWithAMessage() {
        assertEquals(Map.of("tVStreet", "Could not be checked"), check("tValidity", ADDRESS, values("tVStreet", "crash")));
        assertEquals(Map.of("tVStreet", "Could not be checked"), check("tValidity", ADDRESS, values("tVStreet", "none")));
        assertEquals(Map.of("tVStreet", "Street bad is not allowed."),
                check("tValidity", ADDRESS, values("tVStreet", "bad")));
        keepAddress(ADDRESS);
        assertEquals("Field 'tVStreet': Could not be checked",
                refusal(form("tValidity", ADDRESS, values("tVStreet", "crash"))));
    }

    @Test
    void aVisibilityRuleThatCannotDecideKeepsTheValueAndBlocksSave() {
        Address before = keepAddress(ADDRESS);
        assertEquals(Map.of("tVStreet", "Could not be checked"),
                check("tValidity", ADDRESS, values("tVCity", "visCrash 1")));
        assertEquals(Map.of("tVStreet", "Could not be checked"),
                check("tValidity", ADDRESS, values("tVCity", "visNone 1")));
        assertEquals("Field 'tVStreet': Could not be checked",
                refusal(form("tValidity", ADDRESS, values("tVCity", "visNone 1"))));
        Address after = address(ADDRESS);
        assertEquals(before.getStreet(), after.getStreet());
        assertEquals(before.getCity(), after.getCity());
    }

    // ── Pending rows ─────────────────────────────────────────────────

    private static PendingChild row(Map<String, Object> values) {
        PendingChild c = new PendingChild();
        c.setDataFormCode("addressForm");
        c.setSourceElementCode("addresses");
        c.setValues(new LinkedHashMap<>(values));
        return c;
    }

    private static Map<String, Object> addressRow(String city, int from) {
        return values("type", "HOME", "city", city, "country", 14L, "from", from);
    }

    private long addressCount() {
        return tx.execute(s -> entityManager.createQuery("select count(a) from Address a", Long.class)
                .getSingleResult());
    }

    @Test
    void aPendingRowThatBreaksARuleIsNamed() {
        long before = addressCount();
        DataFormData data = form("contactForm", ORGANISATION, values(),
                row(addressRow("vr-ok-" + System.nanoTime(), 2000)),
                row(addressRow("vr-bad-" + System.nanoTime(), 1500)));
        List<ValidityResult> results = persistence.check(data);
        assertEquals(1, results.size(), results.toString());
        assertEquals("addresses", results.get(0).getElement());
        assertEquals("Row 2: field 'from': " + RANGE, results.get(0).getMessage());
        assertEquals("Table 'addresses' row 2: field 'from': " + RANGE, refusal(data));
        assertEquals(before, addressCount(), "nothing saved");
    }

    @Test
    void aRowCheckedWithoutItsParentPasses() {
        // The row editor of an unsaved parent checks without a parent
        assertEquals(List.of(), persistence.check(form("addressForm", null, values("city", "row", "from", 1999))));
    }

    @Test
    void aRuleThatReadsTheParentFailsOnlyWithTheParent() {
        // addressFromYearValid: not before the founding year of the address's
        // contact (6 Hiking Group Salzburg: 1955). Without a parent (row editor
        // of an unsaved contact) it passes; as a pending row of contact 6 it is named.
        assertEquals(List.of(), persistence.check(form("addressForm", null, values("city", "row", "from", 1920))));
        List<ValidityResult> results = persistence.check(form("contactForm", FOUNDED_1955, values(),
                row(addressRow("vr-early-" + System.nanoTime(), 1920))));
        assertEquals(1, results.size(), results.toString());
        assertEquals("Row 1: field 'from': Hiking Group Salzburg was founded in 1955; the address cannot be older.",
                results.get(0).getMessage());
    }

    // ── GraphQL ──────────────────────────────────────────────────────

    @Test
    void theCheckIsAGraphQlQuery() {
        var request = new DefaultExecutionGraphQlRequest(
                "query { checkDataForm(input: {dataFormCode: \"addressForm\", entityId: " + ADDRESS + ","
                        + " values: {from: 1600, to: 2018}}) { element message } }",
                null, null, null, "vr1", Locale.ROOT);
        var response = graphQl.execute(request).block();
        assertTrue(response.getErrors().isEmpty(), response.getErrors().toString());
        Map<String, Object> data = response.getData();
        assertEquals(List.of(Map.of("element", "from", "message", RANGE)), data.get("checkDataForm"));
    }

    // ── Integrity ────────────────────────────────────────────────────

    private long idOf(String code) {
        return tx.execute(s -> objects.findAll().stream().filter(o -> code.equals(o.getCode()))
                .findFirst().orElseThrow().getId());
    }

    private boolean hasIssue(String code, String text) {
        return store.getIssues().stream().anyMatch(i -> i.code().equals(code) && i.message().contains(text));
    }

    @Test
    void theIntegrityCheckReportsAWrongOrMissingExpression() {
        undo.add(store::reload);
        long root = store.getAppConfig().getId();
        changes.apply(() -> mutations.addNode(new AddNodeRequest(root, "Expression", "vrScalar", null)));
        long scalar = idOf("vrScalar");
        undo.add(() -> changes.apply(() -> mutations.deleteNode(scalar)));
        changes.apply(() -> mutations.setChildValues(scalar, null, List.of(
                new ChildValue("ExpressionType", null, "INJECTABLE_SNIPPET"),
                new ChildValue("InjectableBaseClass", null, "SCALAR_VALUE"),
                new ChildValue("ExpressionBody", "setResult(\"1\");", null))));

        changes.apply(() -> mutations.setChildValues(CITY_WITHOUT_RULE, null,
                List.of(new ChildValue("ValidityRule/ValidityExpressionRef", "vrScalar", null))));
        undo.add(() -> changes.apply(() -> mutations.setChildValues(CITY_WITHOUT_RULE, null,
                List.of(new ChildValue("ValidityRule/ValidityExpressionRef", null, null)))));
        assertNotNull(store.getAppConfig().getDataForms().get("tValidity").getElements()
                .get("tVCity").getValidityRule());
        assertTrue(hasIssue("WRONG_EXPRESSION_KIND", "validity expression 'vrScalar'"), store.getIssues().toString());

        changes.apply(() -> mutations.setChildValues(CITY_WITHOUT_RULE, null,
                List.of(new ChildValue("ValidityRule/ValidityExpressionRef", "vrNoSuchExpression", null))));
        assertTrue(hasIssue("DANGLING_REFERENCE", "validity expression 'vrNoSuchExpression'"),
                store.getIssues().toString());
    }

    @Test
    void theFormsOfTheseRulesHaveNoIssue() {
        assertFalse(store.getIssues().stream().anyMatch(i -> List.of("tValidity", "tLockedPrice", "addressForm",
                        "eventForm", "tTypeNotOther", "tStreetCheck", "tStreetVisibleByCity", "tNeverEditable",
                        "tAlwaysInvalid").stream().anyMatch(i.message()::contains)),
                store.getIssues().toString());
    }
}
