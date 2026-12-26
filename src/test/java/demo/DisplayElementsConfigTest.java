package demo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.DataForm;
import sciens.cyrodracs.appconfig.DataFormElement;
import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.appconfig.DisplayTone;
import sciens.cyrodracs.appconfig.ElementState;
import sciens.cyrodracs.appconfig.service.DataFormEvaluationService;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The demo's display elements (widgetLibrary.md WG8.1, phase WB6): the form
 * contactOverviewForm, opened by the list "Contact overview" in the contacts
 * group, shows a contact with the five display types (note as ALERT WARNING,
 * kind as BADGE PRIMARY, active as STATUS_DOT SUCCESS, nationality.name as a
 * CHIP, name as a CARD) and one editable field (website). The configuration
 * loads with the tones, raises no issue, writes only website, and the
 * evaluation gives the dotted CHIP its value.
 */
@SpringBootTest
class DisplayElementsConfigTest {

    @Autowired AppConfigStore store;
    @Autowired DataFormEvaluationService evaluation;

    @BeforeEach
    void reload() {
        store.reload();
    }

    private DataForm form() {
        return store.getAppConfig().getDataForms().get("contactOverviewForm");
    }

    @Test
    void theFormHasTheFiveDisplayTypesWithTheirTones() {
        Map<String, DataFormElement> e = form().getElements();
        assertEquals(List.of("note", "kind", "active", "nationality", "name", "website"), List.copyOf(e.keySet()));
        assertEquals(DataFormElementType.ALERT, e.get("note").getType());
        assertEquals(DisplayTone.WARNING, e.get("note").getTone());
        assertEquals(DataFormElementType.BADGE, e.get("kind").getType());
        assertEquals(DisplayTone.PRIMARY, e.get("kind").getTone());
        assertEquals(DataFormElementType.STATUS_DOT, e.get("active").getType());
        assertEquals(DisplayTone.SUCCESS, e.get("active").getTone());
        assertEquals(DataFormElementType.CHIP, e.get("nationality").getType());
        assertNull(e.get("nationality").getTone(), "neutral");
        assertEquals(DataFormElementType.CARD, e.get("name").getType());
        assertEquals(List.of("website"), e.values().stream().filter(DataFormElement::canWrite)
                .map(DataFormElement::getCode).toList(), "display elements are never written");
    }

    @Test
    void itRaisesNoConfigIssue() {
        List<Long> ids = form().getElements().values().stream().map(DataFormElement::getId).toList();
        assertEquals(List.of(), store.getIssues().stream()
                .filter(i -> i.message().contains("contactOverview") || ids.contains(i.nodeId()))
                .map(i -> i.severity() + " " + i.code() + " " + i.message()).toList());
    }

    @Test
    void theEvaluationGivesTheDottedChipItsValue() {
        Map<String, ElementState> states = evaluation.evaluate("contactOverviewForm", 11L, null, Map.of());
        assertTrue(states.get("nationality").isHasValue());
        assertEquals("Austria", states.get("nationality").getValue());
    }
}
