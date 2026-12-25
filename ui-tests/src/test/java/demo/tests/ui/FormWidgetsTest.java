package demo.tests.ui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.microsoft.playwright.Page;
import cyrodracs.testkit.EntityForm;
import cyrodracs.testkit.EntityList;
import cyrodracs.testkit.FlutterUi;
import cyrodracs.testkit.GraphQl;
import cyrodracs.testkit.UiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The form widgets of the coverage list that only a browser shows (playground
 * model v5 6.1, items marked "UI"; phase D9b): CHECKBOX and TOGGLE, SLIDER,
 * RATING, DATE_PICKER, TIME_PICKER, DATE_TIME_PICKER (also locked, as a dotted
 * value), and INPUT_EMAIL / INPUT_NUMBER / TEXTAREA on the way. Each test
 * changes a stored record of the seed in the browser, saves it and checks what
 * the backend stored ({@code dataFormData}, the values a form loads). The run's
 * database is built fresh from the dump, so nothing is put back.
 *
 * <p>Seed facts used (db/demo.sql header and rows): person 25 Mia Becker, born
 * 1990-12-31, newsletter and active ticked, no e-mail, created
 * 2026-01-11T09:55:25; employment 1 at 100 %; event 1 "Summer party" 2025 on
 * 2025-07-04, 18:30-23:00, capacity 80; registration 12 for the 2026 summer
 * party (2026-07-03), registered 2026-07-01T07:59:59, paid, not rated (the event
 * is over, so the rating is editable: rule eventIsOver).
 *
 * <p>The widgets are driven through the testkit's {@code Field} (its CHECKBOX, TOGGLE,
 * SLIDER, RATING and picker methods, framework 0.4.0, BF8/TK4) and saved with
 * {@code EntityForm.save}; until release 0.4.0 the demo had its own helper for them.
 */
@UiTest
@Order(50)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FormWidgetsTest {

    /** Every test starts on a freshly loaded app (no form or dialog left open by the one before). */
    @BeforeEach
    void openApp(Page page) {
        FlutterUi.open(page);
    }

    /** Opens a stored record: the list from the menu, the row found by a column filter, its form. */
    private static EntityForm openRecord(Page page, String view, String filterColumn, String filterText, Object pk,
                                         String formCode) {
        EntityList list = EntityList.open(page, view);
        if (filterColumn != null) list.filter(filterColumn, filterText);
        return list.edit(pk, formCode);
    }

    /** The values the backend has stored for a record, as its form loads them (keys: element codes). */
    private static JsonObject stored(String formCode, int id) {
        return GraphQl.query("""
                query ($form: String!, $id: Int!) {
                  dataFormData(dataFormCode: $form, entityId: $id) { values }
                }""", Map.of("form", formCode, "id", id))
                .getAsJsonObject("dataFormData").getAsJsonObject("values");
    }

    private static String str(JsonObject values, String key) {
        JsonElement v = values.get(key);
        return v == null || v.isJsonNull() ? null : v.getAsString();
    }

    private static void saved(String body) {
        assertFalse(body.contains("\"errors\""), "save refused: " + body);
    }

    @Test
    @Order(1)
    void checkboxToggleDateAndLockedDateTimeOnAPerson(Page page) {
        JsonObject before = stored("contactForm", 25);
        assertEquals("Becker", str(before, "lastName"), "seed: contact 25");
        EntityForm form = openRecord(page, "persons", "lastName", "Becker", 25, "contactForm");

        // CHECKBOX and TOGGLE show the stored state
        assertEquals("checkbox", form.field("active").boxRole());
        assertEquals("switch", form.field("newsletter").boxRole());
        assertTrue(form.field("active").isChecked());
        assertTrue(form.field("newsletter").isChecked());
        // DATE_TIME_PICKER with Editable false: locked, shows the stored moment
        assertTrue(form.field("created").isLocked(), "created is locked (Editable false)");
        assertEquals(str(before, "created"), form.field("created").value());
        // DATE_PICKER (date_picker_plus calendar): opens on the stored month, a day closes it
        assertEquals("1990-12-31", form.field("birthDate").pickerText());
        form.field("birthDate").pickDay(15);
        assertEquals("1990-12-15", form.field("birthDate").pickerText());

        assertFalse(form.field("active").toggle());
        assertFalse(form.field("newsletter").toggle());
        form.field("email").fill("mia.becker@example.org");
        saved(form.save());

        JsonObject after = stored("contactForm", 25);
        assertEquals("1990-12-15", str(after, "birthDate"));
        assertFalse(after.get("active").getAsBoolean(), "active saved unticked");
        assertFalse(after.get("newsletter").getAsBoolean(), "newsletter saved off");
        assertEquals("mia.becker@example.org", str(after, "email"));
        assertEquals(str(before, "created"), str(after, "created"), "a locked field is not written");

        // and back on: ticked boxes are saved as true
        form = EntityList.current(page, "persons").edit(25, "contactForm");
        assertFalse(form.field("active").isChecked());
        assertTrue(form.field("active").toggle());
        assertTrue(form.field("newsletter").toggle());
        saved(form.save());
        JsonObject again = stored("contactForm", 25);
        assertTrue(again.get("active").getAsBoolean());
        assertTrue(again.get("newsletter").getAsBoolean());
    }

    @Test
    @Order(2)
    void clearedDateIsSavedEmpty(Page page) {
        // a person of the seed with a birth date, other than the one test 1 changes
        JsonObject persons = GraphQl.query("""
                { viewData(viewNodeCode: "persons", page: 0, size: 100) { items } }""", Map.of())
                .getAsJsonObject("viewData");
        JsonObject person = null;
        for (JsonElement e : persons.getAsJsonArray("items")) {
            JsonObject p = e.getAsJsonObject();
            if (p.get("id").getAsInt() != 25 && p.has("birthDate") && !p.get("birthDate").isJsonNull()) {
                person = p;
                break;
            }
        }
        assertNotNull(person, "seed: no other person with a birth date");
        int id = person.get("id").getAsInt();
        EntityForm form = openRecord(page, "persons", "lastName", person.get("lastName").getAsString(),
                id, "contactForm");
        assertFalse(form.field("birthDate").pickerText().isEmpty());
        form.field("birthDate").clearPicker();
        saved(form.save());
        assertEquals(null, str(stored("contactForm", id), "birthDate"), "cleared birth date of " + id);
    }

    @Test
    @Order(3)
    void sliderSavesTheValueItShows(Page page) {
        assertEquals(100, stored("employmentForm", 1).get("workload").getAsInt(), "seed: employment 1");
        EntityForm form = openRecord(page, "employments", null, null, 1, "employmentForm");
        assertEquals(100, form.field("workload").sliderValue());
        assertEquals(25, form.field("workload").slideTo(25));
        assertEquals(60, form.field("workload").slideTo(60));
        saved(form.save());
        assertEquals(60, stored("employmentForm", 1).get("workload").getAsInt());
    }

    @Test
    @Order(4)
    void ratingCheckboxAndDateTimeOnARegistration(Page page) {
        JsonObject before = stored("registrationForm", 12);
        assertTrue(before.get("rating").isJsonNull(), "seed: registration 12 not rated");
        assertTrue(before.get("paid").getAsBoolean(), "seed: registration 12 paid");
        EntityForm form = openRecord(page, "registrations", null, null, 12, "registrationForm");

        // the dotted DATE_PICKER event.eventDate is read-only and follows the event
        assertTrue(form.field("date").isLocked(), "date (event.eventDate) is locked");
        assertEquals(str(before, "date"), form.field("date").value());
        // RATING: five stars
        assertEquals(5, form.field("rating").stars().count());
        form.field("rating").rate(4);
        // CHECKBOX
        assertFalse(form.field("paid").toggle());
        // DATE_TIME_PICKER: Material's calendar on the stored month (July 2026), then the time
        assertEquals("2026-07-01 07:59", form.field("registered").pickerText());
        form.field("registered").pickDayAndTime(2, 9, 41);
        assertEquals("2026-07-02 09:41", form.field("registered").pickerText());
        form.field("comment").fill("Came late,\nleft early");
        saved(form.save());

        JsonObject after = stored("registrationForm", 12);
        assertEquals(4, after.get("rating").getAsInt());
        assertFalse(after.get("paid").getAsBoolean());
        assertTrue(str(after, "registered").startsWith("2026-07-02T09:41"), str(after, "registered"));
        assertEquals("Came late,\nleft early", str(after, "comment"), "TEXTAREA keeps the line break");
    }

    @Test
    @Order(5)
    void datePickerAndTimePickersOnAnEvent(Page page) {
        JsonObject before = stored("eventForm", 1);
        assertEquals("2025-07-04", str(before, "date"), "seed: event 1");
        EntityForm form = openRecord(page, "events", null, null, 1, "eventForm");

        assertEquals("18:30", form.field("start").pickerText());
        assertEquals("23:00", form.field("end").pickerText());
        form.field("date").pickDay(5);
        assertEquals("2025-07-05", form.field("date").pickerText());
        form.field("start").pickTime(9, 30);
        assertEquals("09:30", form.field("start").pickerText());
        // endTimeAfterStart: an end before the start blocks the save, with the rule's message
        form.field("end").pickTime(8, 15);
        assertEquals("08:15", form.field("end").pickerText());
        form.saveBlocked();
        assertFalse(form.field("end").message().isEmpty(), "endTimeAfterStart gives a message under end");
        form.field("end").pickTime(14, 45);
        assertEquals("14:45", form.field("end").pickerText());
        form.field("capacity").fill("120");
        saved(form.save());

        JsonObject after = stored("eventForm", 1);
        assertEquals("2025-07-05", str(after, "date"));
        assertTrue(str(after, "start").startsWith("09:30"), str(after, "start"));
        assertTrue(str(after, "end").startsWith("14:45"), str(after, "end"));
        assertEquals(120, after.get("capacity").getAsInt());
    }

    /**
     * A new form starts with the entity's own defaults (FB2, `dataForms.md` DF1; gap 11 of the
     * limits page, closed): Active ticked ({@code Contact.active = true}), Newsletter unticked
     * ({@code false}), the slider at 100 ({@code Employment.workloadPercent = 100}).
     */
    @Test
    @Order(6)
    void newFormStartsWithTheEntityDefaults(Page page) {
        EntityForm contact = EntityList.open(page, "contacts").add("contactForm");
        assertTrue(contact.field("active").isChecked(), "Active starts ticked: the entity's default");
        assertFalse(contact.field("newsletter").isChecked());
        contact.back(0);

        EntityForm employment = EntityList.open(page, "employments").add("employmentForm");
        assertEquals(100, employment.field("workload").sliderValue(), "the slider starts at 100");
        employment.back(0);
    }

    /** A tap on the current star clears the rating (FB2, `dataForms.md` DF1.3): saved empty. */
    @Test
    @Order(7)
    void aTapOnTheCurrentStarClearsTheRating(Page page) {
        EntityForm form = openRecord(page, "registrations", null, null, 12, "registrationForm");
        form.field("rating").rate(2);
        saved(form.save());
        assertEquals(2, stored("registrationForm", 12).get("rating").getAsInt());

        FlutterUi.open(page);
        form = openRecord(page, "registrations", null, null, 12, "registrationForm");
        form.field("rating").rate(2);
        saved(form.save());
        assertTrue(stored("registrationForm", 12).get("rating").isJsonNull(), "the rating is cleared");
    }

    /**
     * A decimal keeps its scale (FB7, `dataForms.md` DF2; gap 7 of the limits page, closed): event 2's
     * price is stored as the number 12.5 and shown as 12.50; the form is not changed by loading it.
     */
    @Test
    @Order(8)
    void aDecimalShowsWithItsScale(Page page) {
        assertEquals("12.50", str(stored("eventForm", 2), "price"), "the form loads the text 12.50");
        EntityForm form = openRecord(page, "events", null, null, 2, "eventForm");
        assertEquals("12.50", form.field("price").value());
        form.back(0);
    }
}
