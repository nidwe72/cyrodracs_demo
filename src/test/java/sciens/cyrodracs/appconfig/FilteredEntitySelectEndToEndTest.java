package sciens.cyrodracs.appconfig;

import demo.model.Employment;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;
import sciens.cyrodracs.appconfig.service.AppConfigChangeService;
import sciens.cyrodracs.appconfig.service.AppConfigMutationService;
import sciens.cyrodracs.appconfig.service.DataFormPersistenceService;
import sciens.cyrodracs.appconfig.web.ChildValue;
import sciens.cyrodracs.appconfig.service.DataFormSaveService;
import sciens.cyrodracs.appconfig.service.EntitySelectService;
import sciens.cyrodracs.appconfig.service.ViewDataService;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end test of filtered ENTITY_SELECTs. On the demo (playground phase
 * D7d, moved from photracs): the real employmentForm, whose employee and
 * employer selects use providers with a fixed filter (persons,
 * organisations) and whose workplace uses addressesOfEmployer, filtered by
 * the chosen employer through the FILTER class addressesOfEmployerFilter
 * (reloadOnChangeOf employer). Plus the filter values computed by expressions
 * of the test forms tFilterValues (a SCALAR_VALUE snippet) and tListValue (a
 * LIST_VALUE for IN), whose results today are pinned. Seed (dump header):
 * 9 Donau Software has the addresses 9 (Wien) and 10 (Graz); 10 Nordlicht
 * Media has 17 and 18; event 8 (Developer day) is organised by Donau; 30
 * persons, 10 organisations. Saves go through {@link DataFormSaveService};
 * new records are deleted afterwards.
 */
@SpringBootTest
class FilteredEntitySelectEndToEndTest {

    static final long DONAU = 9L;
    static final long NORDLICHT_ADDRESS = 17L;

    @Autowired EntitySelectService entitySelectService;
    @Autowired DataFormPersistenceService persistence;
    @Autowired DataFormSaveService saveService;
    @Autowired AppConfigStore appConfigStore;
    @Autowired ViewDataService viewData;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;
    @Autowired AppConfigChangeService changes;
    @Autowired AppConfigMutationService mutations;

    private final List<Runnable> undo = new ArrayList<>();

    @BeforeEach
    void reloadConfig() {
        appConfigStore.reload();
    }

    @AfterEach
    void cleanUp() {
        for (int i = undo.size() - 1; i >= 0; i--) undo.get(i).run();
        undo.clear();
    }

    private static DataFormData employment(Map<String, Object> values) {
        DataFormData data = new DataFormData();
        data.setDataFormCode("employmentForm");
        data.setValues(new LinkedHashMap<>(values));
        return data;
    }

    private static Map<String, Object> valid() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("employee", 11L);
        values.put("employer", DONAU);
        values.put("jobTitle", "D7d filtered select");
        values.put("type", "EMPLOYEE");
        values.put("from", "2021-07");
        return values;
    }

    @Test
    // No write transaction around it: expressions run only in read-only ones (B4)
    void filteredOptionsAreTheAddressesOfTheEmployer() {
        List<EntityOption> options = entitySelectService.getOptions(
                "addressesOfEmployer", "addressCaption",
                "employmentForm", null, Map.of("employer", String.valueOf(DONAU)));

        // renderer addressCaption, sorted by city (provider)
        assertEquals(List.of("Annenstraße 10, 8020 Graz (AT)", "Donaulände 15, 1020 Wien (AT)"),
                options.stream().map(EntityOption::getLabel).toList());
    }

    @Test
    void filteredOptionsAreEmptyWithoutEmployer() {
        // No employer: the filter class asks for addresses without contact, and there are none
        List<EntityOption> options = entitySelectService.getOptions(
                "addressesOfEmployer", "addressCaption",
                "employmentForm", null, Map.of());
        assertEquals(List.of(), options);
    }

    @Test
    void fixedFiltersGiveThePersonsAndTheOrganisations() {
        assertEquals(30, entitySelectService.candidatesFor("employmentForm", "employee", null, Map.of(), null, null)
                .getTotalCount(), "provider persons: kind EQUALS PERSON");
        assertEquals(10, entitySelectService.candidatesFor("employmentForm", "employer", null, Map.of(), null, null)
                .getTotalCount(), "provider organisations: kind EQUALS ORGANISATION");
    }

    @Test
    void savesEmploymentWithValidWorkplace() {
        Map<String, Object> values = valid();
        values.put("workplace", 10L);

        // The filter expression runs in the check before the save, in its own
        // read-only transaction (B4); the save itself runs no expression.
        Long id = saveService.save(employment(values)).getEntityId();
        assertNotNull(id, "Employment should be persisted with an ID");
        undo.add(() -> viewData.delete("employments", id));
        assertEquals(Long.valueOf(10L), tx.execute(s -> entityManager.find(Employment.class, id).getWorkplace().getId()));
    }

    @Test
    void savesEmploymentWithoutWorkplace() {
        Long id = saveService.save(employment(valid())).getEntityId();
        assertNotNull(id, "an employment without workplace saves");
        undo.add(() -> viewData.delete("employments", id));
        assertNull(tx.execute(s -> entityManager.find(Employment.class, id).getWorkplace()));
    }

    @Test
    void rejectsEmploymentWithAWorkplaceOfAnotherEmployer() {
        // an address of Nordlicht Media for an employment at Donau Software
        Map<String, Object> values = valid();
        values.put("workplace", NORDLICHT_ADDRESS);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> saveService.save(employment(values)));
        assertTrue(ex.getMessage().contains("workplace"), "Error should reference the field: " + ex.getMessage());
    }

    @Test
    void rejectsEmploymentWithMissingMandatoryJobTitle() {
        Map<String, Object> values = valid();
        values.remove("jobTitle");

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> saveService.save(employment(values)));
        assertTrue(ex.getMessage().contains("jobTitle") && ex.getMessage().contains("mandatory"),
                "Error should mention the mandatory job title: " + ex.getMessage());
    }

    @Test
    void rejectsEmploymentWithMissingMandatoryEmployer() {
        Map<String, Object> values = valid();
        values.remove("employer");

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> saveService.save(employment(values)));
        assertTrue(ex.getMessage().contains("employer") && ex.getMessage().contains("mandatory"),
                "Error should mention the mandatory employer: " + ex.getMessage());
    }

    @Test
    void aScalarValueFilterSeesTheEditorWithoutAnInjectableFilter() {
        // tVenuesByScalar compares the address's contact with the SCALAR_VALUE
        // snippet tOrganiserIdScalar (the organiser of the event's series).
        // The provider has no FilterInjectableRef, only the expression in its
        // condition; the select still hands it the form (FB10, fixed in 0.4.0):
        // event 8's series is organised by Donau Software, which has 2 addresses.
        var venues = entitySelectService.candidatesFor("tFilterValues", "tVenueScalar", 8L, Map.of(), null, 50);
        assertEquals(2L, venues.getTotalCount(), "Donau Software's addresses");
    }

    @Test
    void aListValueForInGivesItsList() {
        // tTagsByListValue: id IN the LIST_VALUE snippet tTagIdsList (tags 1 and 2):
        // the list goes into IN's values (FB8, fixed in 0.4.0; was model v5 gap 5)
        var tags = entitySelectService.candidatesFor("tListValue", "tTagsByList", null, Map.of(), null, 50);
        assertEquals(List.of("Press", "VIP"), labels(tags));
        assertTrue(appConfigStore.getIssues().stream().noneMatch(i -> i.code().equals("LIST_VALUE_WITHOUT_IN")
                || i.code().equals("IN_WITHOUT_LIST_VALUE")), "the matching pairs give no warning");
    }

    @Test
    void anEmptyOrNullListForInGivesNoRows() {
        // FB8: no "in ()": an empty list (and null, which a list snippet turns into one) matches no row
        for (String body : List.of("setResult(new ArrayList());", "setResult(null);")) {
            setChild(TAG_IDS_LIST, "ExpressionBody", body, null, TAG_IDS_BODY, null);
            var tags = entitySelectService.candidatesFor("tListValue", "tTagsByList", null, Map.of(), null, 50);
            assertEquals(0L, tags.getTotalCount(), body);
        }
    }

    @Test
    void aListValueOnAnotherOperatorIsAWarning() {
        setChild(ID_IN_LIST, "FilterOperator", "EQUALS", "EQUALS", "IN", "IN");
        assertEquals(List.of("WARNING LIST_VALUE_WITHOUT_IN " + ID_IN_LIST), listIssues());
    }

    @Test
    void aSingleValueOnInIsAWarningAndActsAsAListOfOne() {
        setChild(OF_ORGANISER, "FilterOperator", "IN", "IN", "EQUALS", "EQUALS");
        assertEquals(List.of("WARNING IN_WITHOUT_LIST_VALUE " + OF_ORGANISER), listIssues());
        var venues = entitySelectService.candidatesFor("tFilterValues", "tVenueScalar", 8L, Map.of(), null, 50);
        assertEquals(2L, venues.getTotalCount(), "IN with the one organiser id: Donau Software's addresses");
    }

    /** Test configuration rows (test-config.sql): the filter nodes and the list snippet. */
    static final long OF_ORGANISER = 100452L;
    static final long ID_IN_LIST = 100462L;
    static final long TAG_IDS_LIST = 100560L;
    static final String TAG_IDS_BODY =
            "List ids = new ArrayList(); ids.add(Long.valueOf(1)); ids.add(Long.valueOf(2)); setResult(ids);";

    private void setChild(long node, String type, String code, String enumValue, String oldCode, String oldEnum) {
        changes.apply(() -> mutations.setChildValues(node, null, List.of(new ChildValue(type, code, enumValue))));
        undo.add(() -> changes.apply(() -> mutations.setChildValues(node, null,
                List.of(new ChildValue(type, oldCode, oldEnum)))));
    }

    private List<String> listIssues() {
        return appConfigStore.getIssues().stream()
                .filter(i -> i.code().equals("LIST_VALUE_WITHOUT_IN") || i.code().equals("IN_WITHOUT_LIST_VALUE"))
                .map(i -> i.severity() + " " + i.code() + " " + i.nodeId()).toList();
    }

    private static List<String> labels(EntitySelectCandidates c) {
        return c.getItems().stream().map(o -> o.getLabel()).sorted().toList();
    }
}
