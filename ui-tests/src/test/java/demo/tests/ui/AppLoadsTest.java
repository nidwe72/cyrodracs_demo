package demo.tests.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import cyrodracs.testkit.EntityList;
import cyrodracs.testkit.FlutterUi;
import cyrodracs.testkit.GraphQl;
import cyrodracs.testkit.UiTest;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The demo app loads (playground model v5 D9; photracs' AppLoadsTest on the
 * demo): the menu shows every view node of the configuration (the test
 * configuration's group nests 5 levels deep), the app bar and the browser tab
 * show the application's name, and the contact list shows the seed of the
 * dump (canary: the run built the right database).
 */
@UiTest
@Order(1)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AppLoadsTest {

    @BeforeAll
    void openApp(Page page) {
        FlutterUi.open(page);
    }

    /** How deep the web app reads the view tree (library, bug-fix plan B3: the levels are written out). */
    static final int LIBRARY_LEVELS = 5;

    /** The view tree down to {@code levels} levels. */
    static JsonArray viewTree(int levels) {
        String fields = "code";
        for (int i = 1; i < levels; i++) fields = "code children { " + fields + " }";
        return GraphQl.query("{ appConfig { viewTree { " + fields + " } } }", Map.of())
                .getAsJsonObject("appConfig").getAsJsonArray("viewTree");
    }

    /** The codes of the view tree down to {@code levels} levels. */
    static Set<String> menuCodes(int levels) {
        Set<String> codes = new LinkedHashSet<>();
        collect(viewTree(levels), codes);
        return codes;
    }

    private static void collect(JsonArray views, Set<String> codes) {
        for (JsonElement v : views) {
            JsonObject view = v.getAsJsonObject();
            codes.add(view.get("code").getAsString());
            if (view.has("children") && view.get("children").isJsonArray()) collect(view.getAsJsonArray("children"), codes);
        }
    }

    @Test
    @Order(1)
    void menuShowsEveryViewNode(Page page) {
        JsonArray views = viewTree(LIBRARY_LEVELS);
        assertTrue(views.size() > 0, "no view nodes in the configuration");
        assertTrue(assertMenuNodes(page, views) > views.size(), "no view nodes below the root");
    }

    /**
     * Pins a library gap: the web app reads the view tree only 5 levels deep, so the test configuration's
     * list tLevel5 (tTests > tMenu > tLevel2 > tLevel3 > tLevel4 > tLevel5, level 6) is in the configuration
     * but not in the menu, while its group tLevel4 (level 5) is. A known library gap (bug-fix plan B3),
     * fixed after the playground; the demo's limits page names it as gap 19. Until then tLevel5 stays
     * where it is in test-config.sql, so this test turns red when the library is fixed.
     */
    @Test
    @Order(4)
    void deepMenuShowsFiveLevels(Page page) {
        assertTrue(menuCodes(LIBRARY_LEVELS + 1).contains("tLevel5"), "tLevel5 is not on level 6 of the configuration");
        assertThat(FlutterUi.menuNode(page, "tLevel4")).isAttached();
        FlutterUi.nextFrames(page);
        assertEquals(0, page.getByTestId("menu.tLevel5").count(), "pins the 5-level limit: tLevel5 is shown now");
    }

    /**
     * A STATIC_PAGE shows its text: the limits page, whose last entry names the menu depth of
     * {@link #deepMenuShowsFiveLevels} (gap 19, since phase D9b).
     */
    @Test
    @Order(5)
    void staticPageShowsItsText(Page page) {
        Locator node = FlutterUi.menuNode(page, "limits");
        FlutterUi.scrollMenuIntoWindow(node);
        FlutterUi.doubleTap(page, node);
        assertThat(FlutterUi.textOnPage(page, "These are known gaps")).isAttached();
        assertThat(FlutterUi.textOnPage(page, "19. The menu shows five levels")).isAttached();
    }

    /** Asserts a menu node for every view in the tree; returns how many there are. */
    private static int assertMenuNodes(Page page, JsonArray views) {
        int count = 0;
        for (JsonElement v : views) {
            JsonObject view = v.getAsJsonObject();
            assertThat(FlutterUi.menuNode(page, view.get("code").getAsString())).isAttached();
            count++;
            if (view.has("children") && view.get("children").isJsonArray()) {
                count += assertMenuNodes(page, view.getAsJsonArray("children"));
            }
        }
        return count;
    }

    @Test
    @Order(2)
    void titleShowsTheAppName(Page page) {
        String name = GraphQl.query("{ appInfo { name } }", Map.of())
                .getAsJsonObject("appInfo").get("name").getAsString();
        assertEquals("cyrodracs demo", name);
        assertThat(FlutterUi.textOnPage(page, name)).isAttached();
        assertThat(page).hasTitle(name);
    }

    @Test
    @Order(3)
    void contactListShowsTheSeed(Page page) {
        JsonObject viewData = GraphQl.query("""
                query ($code: String!) {
                  viewData(viewNodeCode: $code, page: 0, size: 10) { items totalCount }
                }""", Map.of("code", "contacts")).getAsJsonObject("viewData");
        // the seed of the dump has 40 contacts (db/demo.sql header)
        assertEquals(40, viewData.get("totalCount").getAsInt(), "canary: not the seed of the dump, wrong DB?");
        JsonObject first = viewData.getAsJsonArray("items").get(0).getAsJsonObject();

        EntityList contacts = EntityList.open(page, "contacts");
        assertEquals(first.get("name").getAsString(), contacts.cellText(first.get("id").getAsInt(), "name"));
    }
}
