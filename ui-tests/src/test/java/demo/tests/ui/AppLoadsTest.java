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
 * configuration's group nests 6 levels deep), the app bar and the browser tab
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

    /**
     * Every view node of the configuration at every depth, as the backend's flat list
     * ({@code viewNodes}: code, id and the parent's id; library gap B3 closed in BF5/BF6 of the bug run).
     */
    static JsonArray viewNodes() {
        return GraphQl.query("{ appConfig { viewNodes { id parentId code } } }", Map.of())
                .getAsJsonObject("appConfig").getAsJsonArray("viewNodes");
    }

    /** The codes of every view node. */
    static Set<String> menuCodes() {
        Set<String> codes = new LinkedHashSet<>();
        for (JsonElement v : viewNodes()) codes.add(v.getAsJsonObject().get("code").getAsString());
        return codes;
    }

    /** The level of a view node: 1 on the top level, its parent's level + 1 below. */
    static int level(JsonArray nodes, String code) {
        Map<Long, JsonObject> byId = new java.util.HashMap<>();
        JsonObject node = null;
        for (JsonElement v : nodes) {
            JsonObject o = v.getAsJsonObject();
            byId.put(o.get("id").getAsLong(), o);
            if (o.get("code").getAsString().equals(code)) node = o;
        }
        assertTrue(node != null, "no view node " + code);
        int level = 1;
        while (node.has("parentId") && !node.get("parentId").isJsonNull()) {
            node = byId.get(node.get("parentId").getAsLong());
            level++;
        }
        return level;
    }

    @Test
    @Order(1)
    void menuShowsEveryViewNode(Page page) {
        JsonArray views = viewNodes();
        assertTrue(views.size() > 0, "no view nodes in the configuration");
        int roots = 0;
        for (JsonElement v : views) {
            JsonObject view = v.getAsJsonObject();
            assertThat(FlutterUi.menuNode(page, view.get("code").getAsString())).isAttached();
            if (view.get("parentId").isJsonNull()) roots++;
        }
        assertTrue(views.size() > roots, "no view nodes below the root");
    }

    /**
     * The menu shows a view nested at any depth (library gap B3, demo gap 19, closed): the test
     * configuration's list tLevel5 (tTests > tMenu > tLevel2 > tLevel3 > tLevel4 > tLevel5) sits on level
     * 6; the web app read only 5 levels before 0.4.0. The library now builds the tree from the flat list.
     */
    @Test
    @Order(4)
    void deepMenuShowsEveryLevel(Page page) {
        assertEquals(6, level(viewNodes(), "tLevel5"), "tLevel5 sits on level 6 of the configuration");
        assertThat(FlutterUi.menuNode(page, "tLevel4")).isAttached();
        assertThat(FlutterUi.menuNode(page, "tLevel5")).isAttached();
    }

    /** A STATIC_PAGE shows its text: the limits page. */
    @Test
    @Order(5)
    void staticPageShowsItsText(Page page) {
        Locator node = FlutterUi.menuNode(page, "limits");
        FlutterUi.scrollMenuIntoWindow(node);
        FlutterUi.doubleTap(page, node);
        assertThat(FlutterUi.textOnPage(page, "These are known gaps")).isAttached();
        assertThat(FlutterUi.textOnPage(page, "17. The framework does not stop records")).isAttached();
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
