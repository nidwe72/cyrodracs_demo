package sciens.cyrodracs.appconfig;

import demo.model.Event;
import demo.model.EventSeries;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import sciens.cyrodracs.appconfig.service.DataFormSaveService;
import sciens.cyrodracs.appconfig.service.ViewDataService;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The save check of the unique rules of the demo model (playground model v5
 * 1.3, 6.1 "unique constraint at save"; phase D6c; FB4, `gridElement.md`
 * G9.8.6): Event (series_id, year), EventSeries (organiser_id, name),
 * Contact2Tag (contact_id, tag_id) as {@code @UniqueConstraint}s, Registration
 * (event_id, attendee_id) as a unique {@code @Index}. EventSeries' two columns
 * have no explicit names: the check maps the rule's column names through the
 * metamodel (gap 18 closed). A duplicate is refused through
 * {@link DataFormSaveService}, the path of the GraphQL save; a stored record
 * saved again with its own values is not a duplicate.
 *
 * <p>Pending rows: the check refuses two pending rows of one save that break
 * a rule together, because the pending rows are written one after the other
 * in the save's transaction (IDENTITY ids: each insert runs at once) and the
 * count of the second one sees the first; the whole save is rolled back.
 * Checked for a new parent (gap 16 of model v5 section 8, closed since DF3),
 * for a stored parent and for the unique-index rule (review F2 of the bug
 * run). Pending rows are always new records, so two edited rows cannot meet
 * in one save.
 */
@SpringBootTest
class UniqueConstraintSaveTest {

    /** Seed (dump header): series 1 "Summer party" of organiser 7 (Berger &amp; Söhne), its event 2 of 2026. */
    static final long SERIES = 1L;
    static final long ORGANISER = 7L;
    static final long EVENT = 2L;

    @Autowired DataFormSaveService saveService;
    @Autowired ViewDataService viewData;
    @Autowired EntityManager entityManager;

    private final List<Runnable> cleanup = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        cleanup.forEach(Runnable::run);
        cleanup.clear();
    }

    @Test
    void aDuplicateEventIsRefused() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> save("eventForm", null,
                Map.of("series", SERIES, "year", "2026", "priceKind", "FREE")));
        assertEquals("Duplicate: an entry with the same series and year already exists", e.getMessage());
        // the same series in another year is fine
        Long other = save("eventForm", null, Map.of("series", SERIES, "year", "2023", "priceKind", "FREE"));
        cleanup.add(() -> viewData.delete("events", other));
    }

    @Test
    void aDuplicateEventSeriesIsRefused() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> save("eventSeriesForm",
                null, Map.of("organiser", ORGANISER, "name", "Summer party")));
        assertEquals("Duplicate: an entry with the same organiser and name already exists", e.getMessage());
        // the same name for another organiser is fine
        Long other = save("eventSeriesForm", null, Map.of("organiser", 9L, "name", "Summer party"));
        cleanup.add(() -> viewData.delete("series", other));
    }

    @Test
    void aDuplicateRegistrationIsRefused() {
        Object[] pair = pair("select event_id, attendee_id from registration where id = 1");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> save("registrationForm",
                null, Map.of("event", pair[0], "attendee", pair[1])));
        assertEquals("Duplicate: an entry with the same event and attendee already exists", e.getMessage());
    }

    @Test
    void aDuplicateContactTagIsRefused() {
        Object[] pair = pair("select contact_id, tag_id from contact_2_tag where id = 1");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> save("contactTagForm",
                null, Map.of("contact", pair[0], "tag", pair[1])));
        assertEquals("Duplicate: an entry with the same contact and tag already exists", e.getMessage());
    }

    @Test
    void aStoredRecordSavedWithItsOwnValuesIsNoDuplicate() {
        assertEquals(EVENT, save("eventForm", EVENT, Map.of("series", SERIES, "year", "2026")));
        assertEquals(SERIES, save("eventSeriesForm", SERIES, Map.of("organiser", ORGANISER, "name", "Summer party")));
    }

    @Test
    void anEditThatMakesADuplicateIsRefused() {
        // event 1 is the summer party of 2025 (4 July); moving it to 2026 clashes with event 2
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> save("eventForm", 1L,
                Map.of("series", SERIES, "year", "2026", "date", "2026-07-04")));
        assertEquals("Duplicate: an entry with the same series and year already exists", e.getMessage());
        entityManager.clear();
        assertEquals(2025, entityManager.find(Event.class, 1L).getYear(), "event 1 unchanged");
    }

    /**
     * Gap 16, checked: two pending events of a new series with the same year. The save check counts with flush
     * mode COMMIT, but the first pending event is already inserted (IDENTITY id) in the save's transaction when
     * the second one is checked, so the count sees it and the check refuses the second with its own message.
     * The save fails as a whole: neither the series nor its first event is stored.
     */
    @Test
    void twoPendingEventsOfOneSeriesWithTheSameYearAreRefused_gap16() {
        long seriesBefore = count("select count(*) from event_series");
        long eventsBefore = count("select count(*) from event");
        DataFormData data = form("eventSeriesForm", Map.of("organiser", ORGANISER, "name", "Pending party"));
        data.getPendingChildren().add(child("eventForm", "events", Map.of("year", "2025", "priceKind", "FREE")));
        data.getPendingChildren().add(child("eventForm", "events", Map.of("year", "2025", "priceKind", "FREE")));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> saveService.save(data));
        assertEquals("Duplicate: an entry with the same series and year already exists", e.getMessage(),
                causes(e));
        assertEquals(seriesBefore, count("select count(*) from event_series"), "no series stored");
        assertEquals(eventsBefore, count("select count(*) from event"), "no event stored");

        // two pending events in different years save
        DataFormData ok = form("eventSeriesForm", Map.of("organiser", ORGANISER, "name", "Pending party"));
        ok.getPendingChildren().add(child("eventForm", "events", Map.of("year", "2024", "priceKind", "FREE")));
        ok.getPendingChildren().add(child("eventForm", "events", Map.of("year", "2025", "priceKind", "FREE")));
        Long series = saveService.save(ok).getEntityId();
        cleanup.add(() -> {
            // no cascade (gap 12): the events first
            for (Object id : entityManager.createNativeQuery("select id from event where series_id = " + series)
                    .getResultList()) viewData.delete("events", ((Number) id).longValue());
            viewData.delete("series", series);
        });
        assertEquals(2L, count("select count(*) from event where series_id = " + series));
        assertEquals("Pending party", entityManager.find(EventSeries.class, series).getName());
    }

    /** A rule without explicit column names (EventSeries: organiser, name) is checked (FB4, gap 18 closed). */
    @Test
    void aRuleWithoutExplicitColumnNamesIsChecked() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> save("eventSeriesForm",
                null, Map.of("organiser", ORGANISER, "name", "Summer party")));
        assertEquals("Duplicate: an entry with the same organiser and name already exists", e.getMessage());
        assertEquals(List.of("organiser_id", "name"), columns("event_series", "uk_event_series_organiser_name"),
                "the default names are the physical ones");
    }

    /** Two pending events of a stored series with the same year, and one that clashes with a stored event. */
    @Test
    void pendingEventsOfAStoredSeriesThatClashAreRefused() {
        long eventsBefore = count("select count(*) from event");
        DataFormData twice = form("eventSeriesForm", Map.of("organiser", ORGANISER, "name", "Summer party"));
        twice.setEntityId(SERIES);
        twice.getPendingChildren().add(child("eventForm", "events", Map.of("year", "2031", "priceKind", "FREE")));
        twice.getPendingChildren().add(child("eventForm", "events", Map.of("year", "2031", "priceKind", "FREE")));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> saveService.save(twice));
        assertEquals("Duplicate: an entry with the same series and year already exists", e.getMessage(),
                causes(e));

        DataFormData stored = form("eventSeriesForm", Map.of("organiser", ORGANISER, "name", "Summer party"));
        stored.setEntityId(SERIES);
        stored.getPendingChildren().add(child("eventForm", "events", Map.of("year", "2026", "priceKind", "FREE")));
        e = assertThrows(IllegalArgumentException.class, () -> saveService.save(stored));
        assertEquals("Duplicate: an entry with the same series and year already exists", e.getMessage(),
                causes(e));
        assertEquals(eventsBefore, count("select count(*) from event"), "no event stored");
    }

    /** The unique-index rule (Registration) over two pending rows of a stored event. */
    @Test
    void twoPendingRegistrationsOfOnePersonAreRefusedByTheUniqueIndexRule() {
        long registrationsBefore = count("select count(*) from registration");
        long person = count("select min(id) from contact where kind = 'PERSON' and id not in"
                + " (select attendee_id from registration where event_id = " + EVENT + ")");
        Map<String, Object> eventValues = Map.of("series", SERIES, "year", "2026");
        DataFormData data = form("eventForm", eventValues);
        data.setEntityId(EVENT);
        data.getPendingChildren().add(child("registrationForm", "registrations", Map.of("attendee", person)));
        data.getPendingChildren().add(child("registrationForm", "registrations", Map.of("attendee", person)));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> saveService.save(data));
        assertEquals("Duplicate: an entry with the same event and attendee already exists", e.getMessage(),
                causes(e));
        assertEquals(registrationsBefore, count("select count(*) from registration"), "no registration stored");
    }

    /** Saves a form (new record when {@code id} is null) and returns the record's id. */
    private Long save(String form, Long id, Map<String, Object> values) {
        DataFormData data = form(form, values);
        data.setEntityId(id);
        Long saved = saveService.save(data).getEntityId();
        assertNotNull(saved, form);
        return saved;
    }

    private static DataFormData form(String code, Map<String, Object> values) {
        DataFormData d = new DataFormData();
        d.setDataFormCode(code);
        d.setValues(new LinkedHashMap<>(values));
        d.setPendingChildren(new ArrayList<>());
        return d;
    }

    private static PendingChild child(String form, String table, Map<String, Object> values) {
        PendingChild c = new PendingChild();
        c.setDataFormCode(form);
        c.setSourceElementCode(table);
        c.setValues(new LinkedHashMap<>(values));
        return c;
    }

    private Object[] pair(String sql) {
        Object[] row = (Object[]) entityManager.createNativeQuery(sql).getSingleResult();
        return new Object[]{((Number) row[0]).longValue(), ((Number) row[1]).longValue()};
    }

    /** The columns of a unique index in the database, in order. */
    @SuppressWarnings("unchecked")
    private List<String> columns(String table, String index) {
        List<Object[]> rows = entityManager.createNativeQuery("select seqno, name from pragma_index_info('" + index
                + "')").getResultList();
        assertFalse(rows.isEmpty(), "index " + index + " of " + table);
        return rows.stream().map(r -> String.valueOf(r[1])).toList();
    }

    private long count(String sql) {
        return ((Number) entityManager.createNativeQuery(sql).getSingleResult()).longValue();
    }

    /** The messages of an exception and its causes, one per line. */
    private static String causes(Throwable e) {
        StringBuilder sb = new StringBuilder();
        for (Throwable t = e; t != null; t = t.getCause()) sb.append(t.getClass().getSimpleName()).append(": ")
                .append(t.getMessage()).append('\n');
        return sb.toString();
    }
}
