package sciens.cyrodracs.appconfig;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.graphql.ExecutionGraphQlResponse;
import org.springframework.graphql.ExecutionGraphQlService;
import org.springframework.graphql.support.DefaultExecutionGraphQlRequest;
import sciens.cyrodracs.appconfig.service.ViewDataService;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Menus and filter groups of any depth (library gap B3, demo gap 19, closed in
 * the bug run's BF6; `appConfig.md` AC1): the backend serves the view tree and
 * each provider's filter also as flat lists, {@code viewNodes} and
 * {@code filterNodes}, every node with the id of its parent. The test
 * configuration nests the list tLevel5 on level 6 of the menu and the
 * condition of tDeepFilter below six groups. Through GraphQL, as the web app
 * reads it (the demo's tests use no Java API newer than the released
 * framework: the release check compiles them on it).
 */
@SpringBootTest
class DeepTreesTest {

    @Autowired ExecutionGraphQlService graphQl;
    @Autowired ViewDataService viewData;

    @SuppressWarnings("unchecked")
    private <T> T query(String document, String path) {
        var request = new DefaultExecutionGraphQlRequest(document, null, Map.of(), Map.of(), "deep-trees",
                Locale.ENGLISH);
        ExecutionGraphQlResponse response = graphQl.execute(request).block();
        assertNotNull(response);
        assertTrue(response.getErrors().isEmpty(), response.getErrors().toString());
        return (T) response.field(path).getValue();
    }

    /** The codes from a node up to the top level, through parentId. */
    private static List<String> path(List<Map<String, Object>> nodes, String code) {
        Map<Number, Map<String, Object>> byId = new HashMap<>();
        Map<String, Object> node = null;
        for (Map<String, Object> n : nodes) {
            byId.put(((Number) n.get("id")).longValue(), n);
            if (code.equals(n.get("code"))) node = n;
        }
        assertNotNull(node, code);
        List<String> path = new ArrayList<>();
        while (node != null) {
            path.add(0, (String) node.get("code"));
            Object parent = node.get("parentId");
            node = parent == null ? null : byId.get(((Number) parent).longValue());
        }
        return path;
    }

    @Test
    void theFlatViewListHoldsEveryLevel() {
        List<Map<String, Object>> nodes = query("{ appConfig { viewNodes { id parentId code } } }",
                "appConfig.viewNodes");
        assertEquals(List.of("tTests", "tMenu", "tLevel2", "tLevel3", "tLevel4", "tLevel5"),
                path(nodes, "tLevel5"), "tLevel5 on level 6");
        // a node comes before its children; the top level has no parent
        List<Object> seen = new ArrayList<>();
        for (Map<String, Object> n : nodes) {
            Object parent = n.get("parentId");
            assertTrue(parent == null || seen.contains(parent), n.get("code") + " after its parent");
            seen.add(n.get("id"));
        }
        // the nested tree is unchanged beside it (web apps on library 0.3.0)
        List<Map<String, Object>> top = query("{ appConfig { viewTree { code } } }", "appConfig.viewTree");
        assertEquals(nodes.stream().filter(n -> n.get("parentId") == null).map(n -> n.get("code")).toList(),
                top.stream().map(n -> n.get("code")).toList());
    }

    @Test
    @SuppressWarnings("unchecked")
    void aFilterSixGroupsDeepIsServedFlatAndWorks() {
        List<Map<String, Object>> providers = query(
                "{ appConfig { entityProviders { code filterNodes { id parentId code type } } } }",
                "appConfig.entityProviders");
        List<Map<String, Object>> nodes = (List<Map<String, Object>>) providers.stream()
                .filter(p -> "tDeepFilter".equals(p.get("code"))).findFirst().orElseThrow().get("filterNodes");
        assertEquals(List.of("tDeep1", "tDeep2", "tDeep3", "tDeep4", "tDeep5", "tDeep6", "isOrganisation"),
                path(nodes, "isOrganisation"));
        assertEquals("OR_GROUP", nodes.get(5).get("type"));
        // the backend runs the deep filter: the 10 organisations of the seed
        assertEquals(10L, (long) viewData.getDataPaged("tDeepFilterList", 0, 50).totalCount());
        // a provider without a filter has an empty list
        assertTrue(providers.stream().filter(p -> "allContacts".equals(p.get("code"))).findFirst().orElseThrow()
                .get("filterNodes").equals(List.of()));
    }
}
