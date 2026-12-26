package demo.tests.ui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.WaitForSelectorState;
import cyrodracs.testkit.EntityForm;
import cyrodracs.testkit.FlutterUi;
import cyrodracs.testkit.GraphQl;
import cyrodracs.testkit.TestIds;
import cyrodracs.testkit.UiTest;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The config editor's sort field is drawn from a coded description
 * ({@code cyConfig_sortField}, widgetLibrary.md WG6, phase WB5b) by the
 * form renderer through a ConfigNodeDataSource, and the test kit's
 * {@code Field} drives it like an app form (WG10.5): values shown, the
 * direction from the built-in list {@code cy:enumValues:SortDirection}, a
 * completion of the field picked, Save by the form's "checking" marker.
 *
 * <p>Demo configuration used (db/demo.sql): the provider
 * {@code formerEmployments} (entity EMPLOYMENT) sorts by
 * {@code sortByToMonth} = toMonth DESC. The test changes it to fromMonth
 * ASC and back, so the tests after it see the seed.
 */
@UiTest
@Order(60)
class ConfigEditorCodedFormTest {

    private static final String FORM = "cyConfig_sortField";

    @Test
    void sortFieldIsDrawnFromItsCodedForm(Page page) {
        FlutterUi.open(page);
        FlutterUi.waitForGraphQlContaining(page, "appConfig {",
                () -> page.getByRole(AriaRole.TAB, new Page.GetByRoleOptions().setName("Admin")).click());
        expand(page, "default", 0);
        expand(page, "entityProviders", 1);
        expand(page, "formerEmployments", 2);
        expand(page, "sortFields", 3);

        EntityForm form = open(page);
        assertEquals("sortByToMonth", form.field("code").value());
        assertEquals("toMonth", form.field("field").value());
        assertEquals("DESC", form.field("direction").value());

        // A completion of the provider's entity, then the other direction
        form.field("field").fill("fromMo");
        FlutterUi.click(page.getByTestId(TestIds.field(FORM, "field") + ".completion.fromMonth"));
        form.field("direction").choose("ASC");
        save(page);
        assertEquals("fromMonth ASC", stored());

        // Shown again from the new tree, set back
        form = open(page);
        assertEquals("fromMonth", form.field("field").value());
        assertEquals("ASC", form.field("direction").value());
        form.field("field").fill("toMonth");
        form.field("direction").choose("DESC");
        save(page);
        assertEquals("toMonth DESC", stored());
    }

    /** Selects the sort field's tree row and opens it with Enter; waits for the form's first evaluation. */
    private static EntityForm open(Page page) {
        Locator row = page.getByTestId(TestIds.configTreeNode("sortByToMonth")).first();
        row.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        FlutterUi.click(row);
        FlutterUi.nextFrames(page);
        page.keyboard().press("Enter");
        FlutterUi.waitForFormChecked(page, FORM);
        return EntityForm.current(page, FORM);
    }

    /** Clicks Save; the check and the save are one check of the marker, then the panel closes. */
    private static void save(Page page) {
        Locator save = page.getByTestId(TestIds.form(FORM) + ".save");
        FlutterUi.waitForChecks(page, FORM, true, () -> FlutterUi.click(save));
        page.getByTestId(TestIds.form(FORM)).waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.DETACHED));
    }

    /** The stored field and direction of sortByToMonth, from the backend. */
    private static String stored() {
        JsonObject data = GraphQl.query("{ appConfig { entityProviders { code sortFields { code field direction } } } }",
                Map.of());
        for (JsonElement p : data.getAsJsonObject("appConfig").getAsJsonArray("entityProviders")) {
            if (!"formerEmployments".equals(p.getAsJsonObject().get("code").getAsString())) continue;
            for (JsonElement s : p.getAsJsonObject().getAsJsonArray("sortFields")) {
                JsonObject sort = s.getAsJsonObject();
                if ("sortByToMonth".equals(sort.get("code").getAsString())) {
                    return sort.get("field").getAsString() + " " + sort.get("direction").getAsString();
                }
            }
        }
        throw new AssertionError("sortByToMonth not found");
    }

    /** Opens a tree row with its chevron (left in the row, indented 16 px per level). */
    private static void expand(Page page, String code, int depth) {
        Locator row = page.getByTestId(TestIds.configTreeNode(code)).first();
        // rows that just appeared are drawn in the next frames
        FlutterUi.nextFrames(page);
        row.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        var box = row.boundingBox();
        row.click(new Locator.ClickOptions().setForce(true).setPosition(depth * 16 + 12, box.height / 2));
        FlutterUi.nextFrames(page);
    }
}
