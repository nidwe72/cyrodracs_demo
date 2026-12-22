package sciens.cyrodracs.appconfig;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import sciens.cyrodracs.appconfig.service.AppConfigChangeService;
import sciens.cyrodracs.appconfig.service.AppConfigMutationService;
import sciens.cyrodracs.appconfig.service.GridDataService;
import sciens.cyrodracs.appconfig.web.ChildValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A table names the form of its rows (`gridElement.md` G9.6; framework
 * phase G9c1): {@code dataFormRef}, {@code allowAdd}, and the form's
 * {@code label}. On the demo's real forms (playground phase D7c, moved from
 * photracs): contactForm.phones and eventSeriesForm.events have no provider
 * (their rows come from the row form's entity), contactForm.members has
 * {@code GridAllowAdd} false, contactForm.registrations has no row form.
 * Seed (dump header): contact 1 has the phone numbers 1 and 2; series 3
 * (Autumn hike) has the events 7 (2024) and 6 (2025). The config changes
 * (element phones, id 552) are put back after each test.
 */
@SpringBootTest
class GridRowFormTest {

    static final long PHONES = 552L;

    @Autowired GridDataService grids;
    @Autowired AppConfigStore store;
    @Autowired AppConfigChangeService changes;
    @Autowired AppConfigMutationService mutations;

    private final List<Runnable> undo = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (int i = undo.size() - 1; i >= 0; i--) undo.get(i).run();
        undo.clear();
        store.reload();
    }

    private void set(long elementId, String type, String value, String previous) {
        changes.apply(() -> mutations.setChildValues(elementId, null, List.of(new ChildValue(type, value, null))));
        undo.add(() -> changes.apply(() -> mutations.setChildValues(elementId, null,
                List.of(new ChildValue(type, previous, null)))));
    }

    private boolean hasIssue(String code) {
        return store.getIssues().stream().anyMatch(i -> i.code().equals(code));
    }

    private DataFormElement element(String form, String code) {
        return store.getAppConfig().getDataForms().get(form).getElements().get(code);
    }

    @Test
    void settingsAreRead() {
        DataFormElement members = element("contactForm", "members");
        assertEquals("contactForm", members.getDataFormRef());
        assertFalse(members.isAllowAdd());
        assertNull(members.getEntityProviderRef());
        DataFormElement phones = element("contactForm", "phones");
        assertTrue(phones.isAllowAdd(), "no row: \"+\" is shown");
        assertNull(phones.getEntityProviderRef());
        assertNull(element("contactForm", "registrations").getDataFormRef(), "a table without row form");
        assertEquals("Phone number", store.getAppConfig().getDataForms().get("phoneNumberForm").getLabel());
    }

    @Test
    void theStaffTableNamesItsForm() {
        DataFormElement grid = element("contactForm", "staff");
        assertEquals("employmentForm", grid.getDataFormRef());
        assertEquals("Employment", store.getAppConfig().getDataForms().get("employmentForm").getLabel());
    }

    @Test
    void aTableWithoutProviderShowsTheRowsOfItsFormsEntitySortedById() {
        GridDataService.GridPagedResult phones = grids.getGridData("contactForm", "phones", 1L, Map.of(), 0, 50);
        assertEquals(List.of(1L, 2L), phones.items().stream().map(r -> r.get("id")).toList());
        assertEquals(2, phones.totalCount());
        GridDataService.GridPagedResult events = grids.getGridData("eventSeriesForm", "events", 3L, Map.of(), 0, 50);
        assertEquals(List.of(6L, 7L), events.items().stream().map(r -> r.get("id")).toList(),
                "by id, not by year (7 is 2024, 6 is 2025)");
        assertEquals(2, events.totalCount());
    }

    @Test
    void theDemoConfigurationHasNoRowFormFindings() {
        assertFalse(hasIssue("GRID_WITHOUT_ROWS"), store.getIssues().toString());
        assertFalse(hasIssue("GRID_FORM_TYPE_MISMATCH"), store.getIssues().toString());
    }

    @Test
    void aProviderOfAnotherTypeThanTheRowFormIsAWarning() {
        set(PHONES, "EntityProviderRef", "allCountries", null);
        assertTrue(hasIssue("GRID_FORM_TYPE_MISMATCH"));
    }

    @Test
    void aTableWithNeitherProviderNorFormIsAWarning() {
        set(PHONES, "GridDataFormRef", null, "phoneNumberForm");
        assertTrue(hasIssue("GRID_WITHOUT_ROWS"));
    }
}
