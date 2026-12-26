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
import sciens.cyrodracs.appconfig.service.DataFormSaveService;
import sciens.cyrodracs.appconfig.service.EntitySelectService;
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
 * The configuration of the demo (playground model v5 2.1-2.5: the slice
 * "Contacts" of phase D1b, the events and the contact's dates of phase D4b) as
 * it comes from the dump: the integrity checker finds nothing, every injectable
 * expression compiles, every list, form and table opens, the rules give their
 * messages, and a new record of every event form saves. The records come from
 * the seed of the dump (phases D1c, D4b; its facts are in the dump's header).
 * The test database also holds the test-only configuration
 * (src/test/resources/test-config.sql, phase D6a): these tests leave its rows
 * out ({@link TestConfigurationTests#isTestRow}, {@link TestConfigurationTests#isTestCode});
 * {@link TestConfigurationTests} checks them.
 */
@SpringBootTest
class SliceConfigurationTests {

    static final List<String> FORMS = List.of("contactForm", "addressForm", "phoneNumberForm", "countryForm",
            "tagForm", "contactTagForm", "employmentForm", "eventSeriesForm", "eventForm", "registrationForm",
            "contactOverviewForm");

    static final List<String> PROVIDERS = List.of("allContacts", "persons", "organisations", "newsletterReaders",
            "needsAttention", "atEmails", "oldOrganisations", "allAddresses", "germanSpeaking",
            "addressesOfEmployer", "venuesOfOrganiser", "allEmployments", "formerEmployments",
            "partTimeEmployments", "allSeries", "allEvents", "eventsWithFee", "largeEvents", "allRegistrations",
            "allCountries", "euCountries", "allTags");

    static final List<String> RENDERERS = List.of("contactName", "countryCaption", "tagName", "addressCaption",
            "seriesCaption", "eventCaption", "eventWithOrganiser");

    /**
     * The 31 expressions of model v5 2.3 (23 snippets, 7 classes, the context path organiserIdOfEditor). The
     * venue select needs no workaround: an entity select hands the form to every provider that filters by
     * expression (FB10, fixed in 0.4.0).
     */
    static final int SNIPPETS = 23;
    static final int CLASSES = 7;
    static final int CONTEXT_PATHS = 1;

    static final List<String> LISTS = List.of("contacts", "persons", "organisations", "addresses", "employments",
            "newsletter", "attention", "atEmails", "oldOrganisations", "germanSpeaking", "former", "partTime",
            "contactOverview", "series", "events", "registrations", "withFee", "large", "countries", "euCountries", "tags");

    @Autowired AppConfigStore store;
    @Autowired CompileCheckService compileCheck;
    @Autowired ViewDataService viewData;
    @Autowired ColumnFilterMetadataService columnFilters;
    @Autowired DataFormPersistenceService forms;
    @Autowired org.springframework.graphql.ExecutionGraphQlService graphQl;
    @Autowired DataFormEvaluationService evaluation;
    @Autowired GridDataService grids;
    @Autowired EntitySelectService selects;
    @Autowired DataFormSaveService saveService;
    @Autowired jakarta.persistence.EntityManager entityManager;

    /**
     * Seed records by entity type (dump header): Chess Club Linz, its address in Linz, Austria, the tag VIP,
     * the series Summer party (Berger &amp; Söhne), its event of 2026 and a registration for it.
     */
    static final Map<String, Long> SEED = Map.of("CONTACT", 2L, "ADDRESS", 3L, "COUNTRY", 14L, "TAG", 1L,
            "EVENT_SERIES", 1L, "EVENT", 2L, "REGISTRATION", 6L);

    /** Anna Berger: a person with registrations (dump header). */
    static final long PERSON = 11L;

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
                .filter(i -> !TestConfigurationTests.isTestRow(i.nodeId()))
                .map(i -> i.severity() + " " + i.code() + " " + i.nodeId() + ": " + i.message()).toList());
    }

    @Test
    void theSliceHasItsFormsProvidersAndRenderers() {
        assertEquals(FORMS, dumpCodes(config().getDataForms().keySet()));
        assertEquals(PROVIDERS, dumpCodes(config().getEntityProviders().keySet()));
        assertEquals(RENDERERS, dumpCodes(config().getEntityRenderers().keySet()));
        assertEquals(List.of("welcome", "limits", "grpContacts", "grpEvents", "grpMasterData"),
                dumpCodes(config().getViewTree().keySet()));
        List<String> lists = new ArrayList<>();
        collectLists(config().getViewTree().values(), lists);
        assertEquals(LISTS, lists);
    }

    @Test
    void everyStoredExpressionCompiles() {
        List<String> failures = new ArrayList<>();
        int snippets = 0;
        int classes = 0;
        int contextPaths = 0;
        int all = 0;
        for (Expression e : config().getExpressions().values()) {
            if (TestConfigurationTests.isTestCode(e.getCode())) continue;
            all++;
            if (e.getType() == ExpressionType.INJECTABLE_SNIPPET) snippets++;
            else if (e.getType() == ExpressionType.INJECTABLE_CLASS) classes++;
            else {
                if (e.getType() == ExpressionType.CONTEXT_PATH) contextPaths++;
                continue;
            }
            CompileCheckResult r = compileCheck.check(e.getType(), e.getBaseClass(), e.getExpression(), null);
            if (!r.valid()) failures.add(e.getCode() + ": " + r.errors());
        }
        assertEquals(List.of(), failures, "expressions that do not compile");
        assertEquals(SNIPPETS, snippets, "snippets");
        assertEquals(CLASSES, classes, "classes");
        assertEquals(CONTEXT_PATHS, contextPaths, "context paths");
        assertEquals(SNIPPETS + CLASSES + CONTEXT_PATHS, all, "the 32 expressions");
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
        // the web app loads the entity's defaults for a new record (FB2), then evaluates the form
        for (String code : FORMS) {
            assertNotNull(sciens.cyrodracs.appconfig.NewRecordDefaultsTest.defaultsOf(graphQl, code), code);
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
                "COUNTRY", "countryForm", "TAG", "tagForm", "EVENT_SERIES", "eventSeriesForm", "EVENT", "eventForm",
                "REGISTRATION", "registrationForm");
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
        // a person: birth date and registrations show, the series do not
        Map<String, ElementState> person = evaluation.evaluate("contactForm", PERSON, null, Map.of(), Set.of());
        assertTrue(person.get("birthDate").isVisible(), "birthDate of a person");
        assertTrue(person.get("registrations").isVisible(), "registrations of a person");
        assertFalse(person.get("series").isVisible(), "series of a person");
        assertEquals(2L, (long) grids.getGridData("contactForm", "registrations", PERSON, Map.of(), 0, 50)
                .totalCount(), "Anna Berger's registrations");
        // three levels: the series' events, the event's registrations, the series' registrations (event.series)
        assertEquals(2L, (long) grids.getGridData("eventSeriesForm", "events", 1L, Map.of(), 0, 50).totalCount());
        assertEquals(7L, (long) grids.getGridData("eventForm", "registrations", 2L, Map.of(), 0, 50).totalCount());
        assertEquals(12L, (long) grids.getGridData("eventSeriesForm", "registrations", 1L, Map.of(), 0, 50)
                .totalCount(), "registrations of both summer parties");
        // the price fields follow the price kind (event 2: FIXED)
        Map<String, ElementState> event = evaluation.evaluate("eventForm", 2L, null, Map.of(), Set.of());
        assertTrue(event.get("price").isVisible(), "price of a FIXED event");
        assertFalse(event.get("maxPrice").isVisible(), "maxPrice of a FIXED event");
        // a past event can be rated
        assertEquals(Boolean.TRUE, evaluation.evaluate("registrationForm", SEED.get("REGISTRATION"), null, Map.of(), Set.of())
                .get("rating").getEditable(), "rating of a past event");
    }

    @Test
    void theEventRulesRunAndTheVenuesAreTheOrganisersAddresses() {
        Map<String, String> event = check("eventForm", null, Map.of("series", 1L, "year", "2025",
                "date", "2024-07-04", "start", "18:30", "end", "18:00", "capacity", "0", "priceKind", "RANGE",
                "price", "-1", "maxPrice", "-2"));
        assertEquals(Map.of("date", "Invalid value", "end", "Invalid value", "capacity", "Invalid value",
                "price", "Invalid value", "maxPrice", "Invalid value"), event);
        assertEquals(Map.of(), check("eventForm", null, Map.of("series", 1L, "year", "2025",
                "date", "2025-07-04", "start", "18:30", "end", "22:15:30", "priceKind", "RANGE",
                "price", "12.50", "maxPrice", "12.5")), "maxPrice equal to price in another scale");
        Map<String, String> future = check("eventForm", null, Map.of("series", 1L,
                "year", String.valueOf(java.time.Year.now().getValue() + 6), "priceKind", "FREE"));
        assertEquals(Map.of("year", "Invalid value"), future);
        Map<String, String> person = check("contactForm", PERSON, Map.of("kind", "PERSON", "lastName", "Berger",
                "birthDate", java.time.LocalDate.now().plusDays(1).toString()));
        assertEquals(Map.of("birthDate", "Invalid value"), person);
        // venuesOfOrganiser: editor.series.organiser.id -> the addresses of Berger & Söhne (7, 8)
        var venues = selects.candidatesFor("eventForm", "venue", null, Map.of("series", "1"), null, 50);
        assertEquals(2L, venues.getTotalCount(), "addresses of Berger & Söhne");
        var stored = selects.candidatesFor("eventForm", "venue", 8L, Map.of(), null, 50);
        assertEquals(2L, stored.getTotalCount(), "the addresses of Donau Software (Wien, Graz) for its developer day");
    }

    @Test
    void aNewRecordOfEveryNewFormSavesAndItsDatesComeBackAsIsoText() {
        List<Runnable> cleanup = new ArrayList<>();
        try {
            Long contact = save("contactForm", Map.of("kind", "PERSON", "lastName", "Datewise",
                    "birthDate", "1990-04-01", "active", true));
            cleanup.add(0, () -> viewData.delete("contacts", contact));
            Long series = save("eventSeriesForm", Map.of("organiser", 7L, "name", "Winter party"));
            cleanup.add(0, () -> viewData.delete("series", series));
            Long event = save("eventForm", Map.of("series", series, "year", "2025", "date", "2025-12-12",
                    "start", "18:30", "end", "22:15:30", "venue", 7L, "capacity", "40", "priceKind", "FIXED",
                    "price", "12.50"));
            cleanup.add(0, () -> viewData.delete("events", event));
            Long registration = save("registrationForm", Map.of("event", event, "attendee", contact,
                    "registered", "2025-11-30T09:05", "paid", true, "rating", 4));
            cleanup.add(0, () -> viewData.delete("registrations", registration));

            Map<String, Object> c = forms.load("contactForm", contact).getValues();
            assertEquals("1990-04-01", String.valueOf(c.get("birthDate")));
            // whole seconds: no fraction; ISO text drops ":00" seconds (like "18:30" below), so a
            // record created at second 0 has none (DF3: the gate went red once on that)
            assertTrue(String.valueOf(c.get("created")).matches("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d(:\\d\\d)?"),
                    "createdAt, whole seconds: " + c.get("created"));
            Map<String, Object> e = forms.load("eventForm", event).getValues();
            assertEquals("2025-12-12", String.valueOf(e.get("date")));
            assertEquals("18:30", String.valueOf(e.get("start")));
            assertEquals("22:15:30", String.valueOf(e.get("end")));
            // the price keeps its column's scale and reaches the client as text (FB7, gap 7 closed)
            assertEquals("12.50", e.get("price"), "price with its scale");
            Map<String, Object> r = forms.load("registrationForm", registration).getValues();
            // the form's JSON gives a date-time as LocalDateTime.toString (no ":00" seconds); stored with seconds
            assertEquals("2025-11-30T09:05", String.valueOf(r.get("registered")));
            assertEquals("2025-12-12", String.valueOf(r.get("date")), "the event's date, dotted");
            // what the database holds: the converters' ISO text (model v5 1.3)
            assertEquals(List.of("2025-12-12", "18:30", "22:15:30"), List.of(entityManager.createNativeQuery(
                    "select event_date, start_time, end_time from event where id = " + event).getSingleResult())
                    .stream().flatMap(o -> java.util.Arrays.stream((Object[]) o)).map(String::valueOf).toList());
            assertEquals("2025-11-30T09:05:00", String.valueOf(entityManager.createNativeQuery(
                    "select registered_at from registration where id = " + registration).getSingleResult()));
            assertEquals("1990-04-01", String.valueOf(entityManager.createNativeQuery(
                    "select birth_date from contact where id = " + contact).getSingleResult()));
        } finally {
            cleanup.forEach(Runnable::run);
        }
    }

    /** Saves a new record of a form and returns its id. */
    private Long save(String form, Map<String, Object> values) {
        DataFormData data = new DataFormData();
        data.setDataFormCode(form);
        data.setValues(new HashMap<>(values));
        Long id = saveService.save(data).getEntityId();
        assertNotNull(id, form);
        return id;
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
                "organisation", "Chess Club Linz", "founded", "1921", "email", "info@example.at")));
        Map<String, String> address = check("addressForm", SEED.get("ADDRESS"), Map.of("contact", club,
                "type", "WORK", "city", "Linz", "country", SEED.get("COUNTRY"), "from", "1910", "latitude", "91"));
        assertEquals(Map.of(
                "from", "Chess Club Linz was founded in 1921; the address cannot be older.",
                "latitude", "Invalid value"), address);
        Map<String, String> country = check("countryForm", null, Map.of("code", "at", "name", "Austria"));
        assertEquals(Map.of("code", "Invalid value"), country);
    }

    /**
     * partOfNoCycle (model v5 2.3, phase D6c) keeps reference circles out of the data (a data rule: since BF1
     * labels survive a circle, LabelRenderingTest; the framework itself does not stop circles, gap 17). Seed: 2 Chess Club Linz is part of 1 Austrian Chess
     * Federation; 6 Hiking Group Salzburg is part of 5, which is part of 4 Alpine Hiking Association.
     */
    @Test
    void partOfNoCycleRefusesACircle() {
        // A -> B -> A: the federation would become part of its own member
        assertEquals(Map.of("partOf", "This would make a circle: Chess Club Linz is already part of this organisation."),
                check("contactForm", 1L, Map.of("kind", "ORGANISATION", "organisation", "Austrian Chess Federation",
                        "partOf", 2L)));
        // A -> C -> B -> A over three steps
        assertEquals(Map.of("partOf", "This would make a circle: Hiking Group Salzburg is already part of this organisation."),
                check("contactForm", 4L, Map.of("kind", "ORGANISATION", "organisation", "Alpine Hiking Association",
                        "partOf", 6L)));
        // the save refuses it too, and nothing changes
        DataFormData data = new DataFormData();
        data.setDataFormCode("contactForm");
        data.setEntityId(1L);
        data.setValues(new HashMap<>(Map.of("kind", "ORGANISATION", "organisation", "Austrian Chess Federation",
                "partOf", 2L)));
        RuntimeException e = assertThrows(RuntimeException.class, () -> saveService.save(data));
        assertTrue(e.getMessage().contains("This would make a circle"), e.getMessage());
        entityManager.clear();
        assertNull(entityManager.find(demo.model.Contact.class, 1L).getPartOf(), "the federation is part of nothing");
        // no circle: Chess Club Graz may join the hiking chain, a new organisation may join anything
        assertEquals(Map.of(), check("contactForm", 3L, Map.of("kind", "ORGANISATION",
                "organisation", "Chess Club Graz", "partOf", 6L)));
        assertEquals(Map.of(), check("contactForm", null, Map.of("kind", "ORGANISATION",
                "organisation", "New club", "partOf", 2L)));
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

    /** The codes of the dump's configuration, in order (without the test-only configuration). */
    private static List<String> dumpCodes(Collection<String> codes) {
        return codes.stream().filter(c -> !TestConfigurationTests.isTestCode(c)).toList();
    }

    private static void collectLists(Collection<ViewNode> nodes, List<String> lists) {
        for (ViewNode node : nodes) {
            if (TestConfigurationTests.isTestCode(node.getCode())) continue;
            if (node.getType() == ViewNodeType.ENTITY_LIST) lists.add(node.getCode());
            collectLists(node.getChildren(), lists);
        }
    }
}
