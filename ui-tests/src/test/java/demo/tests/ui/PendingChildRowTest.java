package demo.tests.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.microsoft.playwright.Page;
import cyrodracs.testkit.EntityForm;
import cyrodracs.testkit.EntityList;
import cyrodracs.testkit.FlutterUi;
import cyrodracs.testkit.FormGrid;
import cyrodracs.testkit.GraphQl;
import cyrodracs.testkit.UiTest;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A child row of an unsaved parent, added through a table and saved together
 * with it (widgetLibrary.md WG7 "editor stack ... child of an unsaved parent",
 * one demo UI test; phase WB4a-0, written on today's renderer before it is
 * restructured).
 *
 * <p>Demo configuration used (db/demo.sql, unchanged): the list {@code contacts}
 * opens {@code contactForm}; its table {@code phones} (parentReference
 * {@code contact}, columns type, number, country.callingCode, preferred) opens
 * {@code phoneNumberForm} (contact locked to the parent, type RADIO_GROUP,
 * number with the rule phoneNumberValid). A new person gets one phone number
 * as a pending row; saving the person saves both. The new records are deleted
 * at the end through the API, so the walk-through that follows sees the seed.
 */
@UiTest
@Order(55)
class PendingChildRowTest {

    private static final String LAST_NAME = "Pendingrow";
    private static final String NUMBER = "+43 732 5550-7";

    @Test
    void childOfAnUnsavedParentIsSavedWithIt(Page page) {
        FlutterUi.open(page);
        EntityForm person = EntityList.open(page, "contacts").add("contactForm");
        person.pick("kind", "PERSON");
        person.field("lastName").fill(LAST_NAME);

        FormGrid phones = person.grid("phones");
        EntityForm phone = phones.add("phoneNumberForm");
        phone.pick("type", "MOBILE");
        phone.field("number").fill(NUMBER);
        // The parent has no id: Save keeps the row as pending, nothing is saved yet
        person = phone.keepAsPending("contactForm");
        phones = person.grid("phones");
        assertEquals(List.of("0"), phones.pendingIds("number"), "one pending row");
        assertEquals(NUMBER, FlutterUi.text(page.getByTestId("grid.contactForm.phones.pending.0.number")));

        String body = person.save();
        assertFalse(body.contains("\"errors\""), "save refused: " + body);
        int personId = entityId(body);

        // Both are stored: the phone number belongs to the new person
        JsonArray rows = phonesOf(personId);
        assertEquals(1, rows.size(), "phone numbers of " + personId + ": " + rows);
        JsonObject row = rows.get(0).getAsJsonObject();
        assertEquals(NUMBER, row.get("number").getAsString());
        assertEquals("MOBILE", row.get("type").getAsString());

        // Back to the seed
        int phoneId = row.get("id").getAsInt();
        GraphQl.query("""
                mutation ($id: Int!) {
                  deleteGridEntity(dataFormCode: "contactForm", elementCode: "phones", entityId: $id)
                }""", Map.of("id", phoneId));
        GraphQl.query("""
                mutation ($id: Int!) { deleteViewEntity(viewNodeCode: "contacts", id: $id) }""",
                Map.of("id", personId));
        assertTrue(phonesOf(personId).isEmpty());
    }

    /** The rows of the table phones of a contact, as the form loads them. */
    private static JsonArray phonesOf(int contactId) {
        return GraphQl.query("""
                query ($id: Int!) {
                  gridData(input: {dataFormCode: "contactForm", elementCode: "phones", entityId: $id, formState: []}) {
                    items
                  }
                }""", Map.of("id", contactId))
                .getAsJsonObject("gridData").getAsJsonArray("items");
    }

    /** The id of the saved record in a SaveFormData response body. */
    private static int entityId(String body) {
        Matcher m = Pattern.compile("\"entityId\"\\s*:\\s*(\\d+)").matcher(body);
        assertTrue(m.find(), "no entityId in " + body);
        return Integer.parseInt(m.group(1));
    }
}
