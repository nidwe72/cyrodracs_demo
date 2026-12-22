package sciens.cyrodracs.appconfig;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * "+" switch on list views (`viewIntegration.md` V5): a ViewNodeAllowAdd
 * row "false" hides "+", no row means true. On the demo (playground phase
 * D7e, moved from photracs): the filtered lists (persons, organisations, the
 * filter examples, euCountries; model v5 2.5) hide "+", the main lists keep
 * it; persons and the filter examples sit two and three menu levels deep.
 */
@SpringBootTest
class ViewNodeAllowAddTest {

    @Autowired AppConfigStore store;

    private ViewNode view(String code) {
        return find(store.getAppConfig().getViewTree(), code);
    }

    private static ViewNode find(Map<String, ViewNode> nodes, String code) {
        for (ViewNode n : nodes.values()) {
            if (code.equals(n.getCode())) return n;
            for (ViewNode c : n.getChildren()) {
                ViewNode hit = find(Map.of(c.getCode(), c), code);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    @Test
    void filteredViewsHideAddOthersKeepIt() {
        for (String code : new String[]{"persons", "organisations", "newsletter", "germanSpeaking",
                "partTime", "withFee", "large", "euCountries"}) {
            assertFalse(view(code).isAllowAdd(), code);
            assertNotNull(view(code).getAllowAddNodeId(), code);
        }
        for (String code : new String[]{"contacts", "employments", "events", "countries", "tags"}) {
            assertTrue(view(code).isAllowAdd(), code);
            assertNull(view(code).getAllowAddNodeId(), code + ": no row, default true");
        }
    }
}
