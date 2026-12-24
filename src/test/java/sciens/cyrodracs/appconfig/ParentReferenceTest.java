package sciens.cyrodracs.appconfig;

import demo.model.EventSeries;
import demo.model.PhoneNumber;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.appconfig.service.AppConfigChangeService;
import sciens.cyrodracs.appconfig.service.AppConfigMutationService;
import sciens.cyrodracs.appconfig.service.DataFormSaveService;
import sciens.cyrodracs.appconfig.service.GridDataService;
import sciens.cyrodracs.appconfig.web.AddNodeRequest;
import sciens.cyrodracs.appconfig.web.ChildValue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A table by {@code parentReference} (`gridElement.md` G9; framework phase
 * G9b1). On the demo's real forms (playground phase D7c, moved from
 * photracs): plain (contactForm.phones, eventSeriesForm.events), two on one
 * form (contactForm.jobs by employee and contactForm.staff by employer), self
 * (contactForm.members by partOf), dotted (eventSeriesForm.registrations by
 * event.series) and nullable (addressForm.employees by workplace). Seed
 * (dump header): contact 1 has the phones 1 and 2, contact 5 none; 9 Donau
 * Software employs 1-5, person 11 has the jobs 15 and 21; 2 and 3 are part of
 * 1; series 4 has the registrations 36-40; address 9 is the workplace of the
 * employments 1 and 2, eight employments have no workplace. The config
 * changes (element phones 552, events 964) are put back after each test,
 * saved records deleted.
 */
@SpringBootTest
class ParentReferenceTest {

    static final long PHONES = 552L;
    static final long EVENTS = 964L;

    @Autowired GridDataService grids;
    @Autowired DataFormSaveService saveService;
    @Autowired AppConfigStore store;
    @Autowired AppConfigChangeService changes;
    @Autowired AppConfigMutationService mutations;
    @Autowired AppConfigObjectRepository objects;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;

    private final List<Runnable> undo = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (int i = undo.size() - 1; i >= 0; i--) undo.get(i).run();
        undo.clear();
        store.reload();
    }

    private Set<Object> rowIds(String form, String grid, Long parentId) {
        GridDataService.GridPagedResult result = grids.getGridData(form, grid, parentId, Map.of(), 0, 50);
        assertEquals(result.items().size(), result.totalCount());
        return result.items().stream().map(r -> r.get("id")).collect(Collectors.toSet());
    }

    private long count(String entity) {
        return tx.execute(s -> entityManager.createQuery("select count(x) from " + entity + " x", Long.class)
                .getSingleResult());
    }

    @Test
    void theTableShowsOnlyTheEditedRecordsChildren() {
        assertEquals(Set.of(1L, 2L), rowIds("contactForm", "phones", 1L));
        assertEquals(Set.of(), rowIds("contactForm", "phones", 5L)); // Hiking Group Innsbruck: none
        // two parent references to CONTACT on one form
        assertEquals(Set.of(1L, 2L, 3L, 4L, 5L), rowIds("contactForm", "staff", 9L));
        assertEquals(Set.of(), rowIds("contactForm", "jobs", 9L));
        assertEquals(Set.of(15L, 21L), rowIds("contactForm", "jobs", 11L));
        assertEquals(Set.of(), rowIds("contactForm", "staff", 11L));
        // a reference to the form's own type, and a dotted one
        assertEquals(Set.of(2L, 3L), rowIds("contactForm", "members", 1L));
        assertEquals(Set.of(36L, 37L, 38L, 39L, 40L), rowIds("eventSeriesForm", "registrations", 4L));
    }

    @Test
    void anUnsavedRecordHasNoRows() {
        GridDataService.GridPagedResult result = grids.getGridData("contactForm", "phones", null, Map.of(), 0, 50);
        assertEquals(0, result.totalCount());
        assertTrue(result.items().isEmpty());
    }

    @Test
    void aNullableReferenceNeverShowsRecordsWithoutOne() {
        assertEquals(Set.of(1L, 2L), rowIds("addressForm", "employees", 9L));
        // an unsaved address would otherwise match the 8 employments without a workplace
        assertEquals(Set.of(), rowIds("addressForm", "employees", null));
    }

    private Long contactOf(long phoneId) {
        return tx.execute(s -> {
            PhoneNumber p = entityManager.find(PhoneNumber.class, phoneId);
            return p.getContact() == null ? null : p.getContact().getId();
        });
    }

    @Test
    void aNewRowGetsItsParentFromTheServerAndAForgedValueIsIgnored() {
        DataFormData data = new DataFormData();
        data.setDataFormCode("phoneNumberForm");
        // contact names 8: forged, the table belongs to contact 5
        data.setValues(new LinkedHashMap<>(Map.of("type", "MOBILE", "number", "0660 100 200", "contact", 8)));
        data.setParent(new ParentLink("contactForm", "phones", 5L));
        long id = saveService.save(data).getEntityId();
        undo.add(() -> tx.executeWithoutResult(s -> entityManager.remove(entityManager.find(PhoneNumber.class, id))));
        assertEquals(5L, contactOf(id));
    }

    private static DataFormData newSeries(String name, PendingChild... events) {
        DataFormData data = new DataFormData();
        data.setDataFormCode("eventSeriesForm");
        data.setValues(new LinkedHashMap<>(Map.of("organiser", 7, "name", name)));
        data.setPendingChildren(new ArrayList<>(List.of(events)));
        return data;
    }

    private static PendingChild pendingEvent(int year) {
        PendingChild child = new PendingChild();
        child.setDataFormCode("eventForm");
        child.setSourceElementCode("events");
        child.setValues(new LinkedHashMap<>(Map.of("year", year, "priceKind", "FREE")));
        return child;
    }

    private void deleteSeriesAfterwards(long series) {
        undo.add(() -> tx.executeWithoutResult(s -> {
            entityManager.createQuery("delete from Event e where e.series.id = :s").setParameter("s", series)
                    .executeUpdate();
            entityManager.remove(entityManager.find(EventSeries.class, series));
        }));
    }

    @Test
    void pendingRowsGetTheNewParent() {
        DataFormData saved = saveService.save(newSeries("pr-" + System.nanoTime(), pendingEvent(2025)));
        long series = saved.getEntityId();
        deleteSeriesAfterwards(series);
        assertEquals(1, rowIds("eventSeriesForm", "events", series).size());
    }

    // ── configuration checks ──────────────────────────────────────

    private boolean hasIssue(String code) {
        return store.getIssues().stream().anyMatch(i -> i.code().equals(code));
    }

    private void parentReference(long grid, String value, String previous) {
        changes.apply(() -> mutations.setChildValues(grid, null,
                List.of(new ChildValue("ParentReference", value, null))));
        undo.add(() -> changes.apply(() -> mutations.setChildValues(grid, null,
                List.of(new ChildValue("ParentReference", previous, null)))));
    }

    private void phonesReference(String value) {
        parentReference(PHONES, value, "contact");
    }

    @Test
    void theDemoConfigurationHasNoParentReferenceFindings() {
        // also not for the dotted eventSeriesForm.registrations: it has no row form
        assertTrue(store.getIssues().stream().noneMatch(i -> i.code().startsWith("PARENT_REFERENCE")
                || i.message().contains("parent reference")), store.getIssues().toString());
    }

    @Test
    void aReferenceToAnotherTypeIsAWarning() {
        phonesReference("country");
        assertTrue(hasIssue("PARENT_REFERENCE_WRONG_TYPE"));
    }

    @Test
    void anUnknownReferenceIsAWarning() {
        phonesReference("nope");
        assertTrue(store.getIssues().stream().anyMatch(i -> i.code().equals("UNKNOWN_ATTRIBUTE")
                && i.message().contains("parent reference")));
    }

    @Test
    void aDottedReferenceWithPlusIsAWarning() {
        phonesReference("contact.partOf");
        assertTrue(hasIssue("PARENT_REFERENCE_DOTTED_WITH_ADD"));
        assertFalse(hasIssue("PARENT_REFERENCE_WRONG_TYPE"));
    }

    @Test
    void aReadOnlyDottedTableWithARowFormGetsNoPlusWarning() {
        // FB9: a table with Editable false has no '+' (G9.8.4), even with a row form and AllowAdd
        phonesReference("contact.partOf");
        changes.apply(() -> mutations.setChildValues(PHONES, null, List.of(new ChildValue("Editable", "false", null))));
        undo.add(() -> changes.apply(() -> mutations.setChildValues(PHONES, null,
                List.of(new ChildValue("Editable", "true", null)))));
        assertNotNull(store.getAppConfig().getDataForms().get("contactForm").getElements().get("phones")
                .getDataFormRef(), "the row form stays");
        assertFalse(hasIssue("PARENT_REFERENCE_DOTTED_WITH_ADD"), store.getIssues().toString());
    }

    @Test
    void aBindingOnTheParentReferenceIsHinted() {
        changes.apply(() -> mutations.addNode(new AddNodeRequest(PHONES, "ContextBinding", "prBinding", null)));
        long binding = tx.execute(s -> objects.findAll().stream()
                .filter(o -> "prBinding".equals(o.getCode())).findFirst().orElseThrow().getId());
        undo.add(() -> changes.apply(() -> mutations.deleteNode(binding)));
        changes.apply(() -> mutations.setChildValues(binding, null, List.of(
                new ChildValue("ContextBindingTarget", "contact", null),
                new ChildValue("ContextBindingSource", "ENTITY", null))));
        assertTrue(hasIssue("PARENT_REFERENCE_ALSO_BOUND"));
        // A binding from ENTITY no longer does anything (G9b2)
        assertTrue(hasIssue("CONTEXT_BINDING_ENTITY_UNUSED"));
    }

    @Test
    void aPendingRowOfATableWithoutParentReferenceIsRefusedBeforeAnythingIsSaved() {
        parentReference(EVENTS, "", "series");
        long seriesBefore = count("EventSeries");
        long eventsBefore = count("Event");
        DataFormData data = newSeries("pr-none-" + System.nanoTime(), pendingEvent(2025));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> saveService.save(data));
        assertTrue(ex.getMessage().contains("has no parent reference"), ex.getMessage());
        assertEquals(seriesBefore, count("EventSeries"));
        assertEquals(eventsBefore, count("Event"));
    }
}
