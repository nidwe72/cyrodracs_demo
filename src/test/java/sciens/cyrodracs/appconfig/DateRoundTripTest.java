package sciens.cyrodracs.appconfig;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import sciens.cyrodracs.appconfig.service.ColumnFilterMetadataService;
import sciens.cyrodracs.appconfig.service.DataFormPersistenceService;
import sciens.cyrodracs.appconfig.service.DataFormSaveService;
import sciens.cyrodracs.appconfig.service.ViewDataService;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A round trip of {@code LocalDate}, {@code LocalTime} and
 * {@code LocalDateTime} through form, list and filter (playground model v5
 * 1.3 and 6.1, phase D6c): the values are saved through the form as the web
 * app sends them (ISO text), stored as ISO text by the framework's
 * converters (decision QT = A), loaded back into the form, shown in the
 * lists, and found by list filters, whose values go through the same
 * converters, so ISO text compares and sorts like the dates themselves.
 * Records: a person with a birth date, an event with date and times, a
 * registration with a date-time; deleted afterwards.
 */
@SpringBootTest
class DateRoundTripTest {

    /** Seed (dump header): series 4 "Developer day" of organiser 9, address 9 of it, person 11 Anna Berger. */
    static final long SERIES = 4L;

    @Autowired DataFormSaveService saveService;
    @Autowired DataFormPersistenceService forms;
    @Autowired ViewDataService viewData;
    @Autowired ColumnFilterMetadataService columnFilters;
    @Autowired EntityManager entityManager;

    private final List<Runnable> cleanup = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        cleanup.forEach(Runnable::run);
        cleanup.clear();
    }

    @Test
    void datesAndTimesGoThroughFormListAndFilter() {
        Long person = save("contactForm", Map.of("kind", "PERSON", "lastName", "Roundtrip", "firstName", "Rita",
                "birthDate", "1977-03-04", "active", true));
        cleanup.add(0, () -> viewData.delete("contacts", person));
        Long event = save("eventForm", Map.of("series", SERIES, "year", "2023", "date", "2023-11-09",
                "start", "09:00", "end", "17:45:30", "priceKind", "FREE"));
        cleanup.add(0, () -> viewData.delete("events", event));
        Long registration = save("registrationForm", Map.of("event", event, "attendee", person,
                "registered", "2023-10-01T07:05:09"));
        cleanup.add(0, () -> viewData.delete("registrations", registration));

        // form: the values come back as the web app sent them (seconds only when not zero)
        assertEquals("1977-03-04", String.valueOf(forms.load("contactForm", person).getValues().get("birthDate")));
        Map<String, Object> e = forms.load("eventForm", event).getValues();
        assertEquals(List.of("2023-11-09", "09:00", "17:45:30"),
                List.of(String.valueOf(e.get("date")), String.valueOf(e.get("start")), String.valueOf(e.get("end"))));
        assertEquals("2023-10-01T07:05:09",
                String.valueOf(forms.load("registrationForm", registration).getValues().get("registered")));

        // list: the columns show the same ISO text
        Map<String, Object> personRow = row("persons", person);
        assertEquals("1977-03-04", String.valueOf(personRow.get("birthDate")));
        Map<String, Object> eventRow = row("events", event);
        assertEquals("2023-11-09", String.valueOf(eventRow.get("eventDate")));
        assertEquals("09:00", String.valueOf(eventRow.get("startTime")));
        assertEquals("2023-10-01T07:05:09", String.valueOf(row("registrations", registration).get("registeredAt")));

        // filter: the column filter types of the lists
        assertEquals("DATE", filterType("persons", "birthDate"));
        assertEquals("DATE", filterType("events", "eventDate"));
        assertEquals("DATETIME", filterType("registrations", "registeredAt"));

        // filter: equality and ranges find the records through the converters
        assertEquals(List.of(person), ids("persons", cmp("birthDate", FilterOperator.EQUALS, "1977-03-04")));
        assertEquals(List.of(event), ids("events", cmp("eventDate", FilterOperator.EQUALS, "2023-11-09")));
        assertEquals(List.of(event), ids("events", and(cmp("eventDate", FilterOperator.GREATER_THAN, "2023-11-08"),
                cmp("eventDate", FilterOperator.LESS_THAN, "2023-11-10"))));
        assertEquals(List.of(event), ids("events", and(cmp("series.id", FilterOperator.EQUALS, String.valueOf(SERIES)),
                cmp("startTime", FilterOperator.EQUALS, "09:00"))));
        assertEquals(List.of(registration),
                ids("registrations", cmp("registeredAt", FilterOperator.EQUALS, "2023-10-01T07:05:09")));
        assertEquals(List.of(registration), ids("registrations", and(
                cmp("registeredAt", FilterOperator.GREATER_THAN_OR_EQUAL, "2023-10-01T00:00"),
                cmp("registeredAt", FilterOperator.LESS_THAN, "2023-10-02T00:00"))));
        // ISO text sorts like the dates: the seed's events before 2025 (dump header: 3, 7 in 2024 with 3 dated)
        assertEquals(List.of(3L, event), ids("events", cmp("eventDate", FilterOperator.LESS_THAN, "2025-01-01")));
    }

    private Long save(String form, Map<String, Object> values) {
        DataFormData data = new DataFormData();
        data.setDataFormCode(form);
        data.setValues(new HashMap<>(values));
        Long id = saveService.save(data).getEntityId();
        assertNotNull(id, form);
        return id;
    }

    private Map<String, Object> row(String list, Long id) {
        var rows = viewData.getDataPaged(list, 0, 10, cmp("id", FilterOperator.EQUALS, String.valueOf(id)), null)
                .items();
        assertEquals(1, rows.size(), list + " row " + id);
        return rows.get(0);
    }

    private String filterType(String list, String column) {
        return columnFilters.getMetadata(list, null, null).stream().filter(m -> column.equals(m.getColumnKey()))
                .map(m -> String.valueOf(m.getFilterType())).findFirst().orElse("none");
    }

    private List<Long> ids(String list, FilterNode filter) {
        return viewData.getDataPaged(list, 0, 100, filter, null).items().stream()
                .map(r -> ((Number) r.get("id")).longValue()).sorted().toList();
    }

    private static FilterNode cmp(String field, FilterOperator op, String value) {
        FilterNode n = new FilterNode();
        n.setType(FilterNodeType.COMPARISON);
        n.setField(field);
        n.setOperator(op);
        n.setValue(value);
        return n;
    }

    private static FilterNode and(FilterNode... children) {
        FilterNode n = new FilterNode();
        n.setType(FilterNodeType.AND_GROUP);
        n.setChildren(new ArrayList<>(List.of(children)));
        return n;
    }
}
