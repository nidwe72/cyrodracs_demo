package sciens.cyrodracs.appconfig;

import demo.model.Event;
import demo.model.EventSeries;
import demo.model.Registration;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;
import sciens.cyrodracs.appconfig.service.DataFormSaveService;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Saving a new record together with its pending child rows, as the form
 * does when "+" was used before the parent had an id (framework phase T,
 * then parent–child step G9). Goes through {@link DataFormSaveService}, the
 * path of the GraphQL save: {@code checkBeforeSave}, then
 * {@code saveWithChildren}. On the demo's real forms (playground phase D7c,
 * moved from photracs): a new event series (eventSeriesForm) with pending
 * events (table events, parentReference series), each with pending
 * registrations (eventForm's table registrations, parentReference event):
 * three levels. Seed (dump header): organiser 7 Berger &amp; Söhne has the
 * addresses 7 and 8; address 9 belongs to 9 Donau Software; 11 is the person
 * Anna Berger. Created records are deleted afterwards.
 */
@SpringBootTest
class PendingChildrenSaveTest {

    static final long BERGER_SOEHNE = 7L;
    static final long DONAU_ADDRESS = 9L;
    static final long ANNA = 11L;

    @Autowired DataFormSaveService saveService;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;

    private final String name = "pc-" + System.nanoTime();
    private final List<Long> createdSeries = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        tx.executeWithoutResult(s -> {
            for (Long id : createdSeries) {
                entityManager.createQuery("delete from Registration r where r.event.id in "
                        + "(select e.id from Event e where e.series.id = :s)").setParameter("s", id).executeUpdate();
                entityManager.createQuery("delete from Event e where e.series.id = :s").setParameter("s", id)
                        .executeUpdate();
                entityManager.remove(entityManager.find(EventSeries.class, id));
            }
        });
    }

    private static DataFormData form(String code, Map<String, Object> values, PendingChild... children) {
        DataFormData d = new DataFormData();
        d.setDataFormCode(code);
        d.setValues(new LinkedHashMap<>(values));
        d.setPendingChildren(new ArrayList<>(List.of(children)));
        return d;
    }

    private static PendingChild child(String form, String table, Map<String, Object> values,
                                      PendingChild... children) {
        PendingChild c = new PendingChild();
        c.setDataFormCode(form);
        c.setSourceElementCode(table);
        c.setValues(new LinkedHashMap<>(values));
        c.setPendingChildren(new ArrayList<>(List.of(children)));
        return c;
    }

    private static Map<String, Object> event(int year) {
        return Map.of("year", year, "priceKind", "FREE");
    }

    private List<Event> eventsOf(long series) {
        return entityManager.createQuery("select e from Event e where e.series.id = :s order by e.year", Event.class)
                .setParameter("s", series).getResultList();
    }

    private long count(String entity) {
        return tx.execute(s -> entityManager.createQuery("select count(x) from " + entity + " x", Long.class)
                .getSingleResult());
    }

    @Test
    void aNewSeriesIsSavedWithBothPendingEvents() {
        DataFormData saved = saveService.save(form("eventSeriesForm",
                Map.of("organiser", BERGER_SOEHNE, "name", name),
                child("eventForm", "events", event(2025)),
                child("eventForm", "events", event(2026))));
        assertNotNull(saved.getEntityId());
        createdSeries.add(saved.getEntityId());
        tx.executeWithoutResult(s -> {
            EventSeries series = entityManager.find(EventSeries.class, saved.getEntityId());
            assertEquals(BERGER_SOEHNE, series.getOrganiser().getId(), "the new series' organiser");
            assertEquals(List.of(2025, 2026), eventsOf(series.getId()).stream().map(Event::getYear).toList(),
                    "both children got the new series through the table's parentReference");
        });
    }

    @Test
    void nestedPendingChildrenGetTheIdOfTheirOwnParent() {
        // series → new event (table events, parentReference "series") →
        // registration of Anna for that event (table registrations,
        // parentReference "event")
        DataFormData saved = saveService.save(form("eventSeriesForm",
                Map.of("organiser", BERGER_SOEHNE, "name", name),
                child("eventForm", "events", event(2025),
                        child("registrationForm", "registrations", Map.of("attendee", ANNA)))));
        createdSeries.add(saved.getEntityId());

        tx.executeWithoutResult(s -> {
            List<Event> events = eventsOf(saved.getEntityId());
            assertEquals(1, events.size(), "the event belongs to the new series");
            List<Registration> ofEvent = entityManager.createQuery(
                    "select r from Registration r where r.event.id = :e", Registration.class)
                    .setParameter("e", events.get(0).getId()).getResultList();
            assertEquals(1, ofEvent.size());
            assertEquals(ANNA, ofEvent.get(0).getAttendee().getId());
        });
    }

    @Test
    void checkBeforeSaveTestsPendingChildrenAgainstTheUnsavedParentAndWritesNothing() {
        // A pending event of the new series picks Donau Software's address as
        // its venue: the event form's venue select (provider venuesOfOrganiser)
        // only offers the addresses of the series' organiser, here Berger & Söhne
        // of the unsaved series.
        long seriesBefore = count("EventSeries");
        long eventsBefore = count("Event");

        Map<String, Object> event = new LinkedHashMap<>(event(2025));
        event.put("venue", DONAU_ADDRESS);
        DataFormData data = form("eventSeriesForm", Map.of("organiser", BERGER_SOEHNE, "name", name),
                child("eventForm", "events", event));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> saveService.save(data));
        assertTrue(ex.getMessage().contains("venue"), ex.getMessage());
        assertEquals(seriesBefore, count("EventSeries"), "the parent was not saved");
        assertEquals(eventsBefore, count("Event"), "the child was not saved");
    }
}
