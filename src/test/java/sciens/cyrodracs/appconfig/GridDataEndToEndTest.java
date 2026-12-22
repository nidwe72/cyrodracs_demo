package sciens.cyrodracs.appconfig;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.service.GridDataService;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end: GridDataService on a table with a provider. On the demo
 * (playground phase D7c, moved from photracs): contactForm.staff (provider
 * allEmployments sorted by fromMonth descending, parentReference employer,
 * dotted column employee.nationality). Seed (dump header): 9 Donau Software
 * employs only EMPLOYEEs: the employments 1-5 (from 2019-09, 2016-04,
 * 2022-02, 2018-10, 2020-01).
 */
@SpringBootTest
class GridDataEndToEndTest {

    static final long DONAU = 9L;

    @Autowired GridDataService gridDataService;
    @Autowired AppConfigStore appConfigStore;

    @Test
    @Transactional(readOnly = true)
    void gridReturnsTheStaffOfDonauSortedByItsProvider() {
        appConfigStore.reload();
        // the contact form's state: its kind (staff reloads on a change of kind)
        GridDataService.GridPagedResult result = gridDataService.getGridData(
                "contactForm", "staff", DONAU, Map.of("kind", "ORGANISATION"), 0, 10);

        assertEquals(5, result.totalCount(), "Donau Software has 5 employments");
        assertEquals(5, result.items().size());
        assertEquals(List.of(3L, 5L, 1L, 4L, 2L), result.items().stream().map(r -> r.get("id")).toList(),
                "the provider's sort: fromMonth descending");

        for (var row : result.items()) {
            assertNotNull(row.get("id"), "Row should have id");
            assertNotNull(row.get("employee"), "Row should have the employee column");
            assertNotNull(row.get("employee.nationality"), "Row should have the dotted Nationality column");
            assertEquals("EMPLOYEE", String.valueOf(row.get("type")));
        }
        var titles = result.items().stream().map(row -> row.get("jobTitle").toString()).toList();
        assertEquals(List.of("Software developer", "UX designer", "Software developer", "Tester", "Product owner"),
                titles);
    }

    @Test
    @Transactional(readOnly = true)
    void gridReturnsZeroRowsInCreateNewMode() {
        appConfigStore.reload();
        // A new (unsaved) organisation: no employment can reference it. The
        // GRID's parentReference (employer) with an unsaved record: no rows,
        // without a query (gridElement.md G9.7).
        GridDataService.GridPagedResult result = gridDataService.getGridData(
                "contactForm", "staff", null, Map.of(), 0, 10);

        assertEquals(0, result.totalCount(),
                "Create-new mode must return zero rows: the new organisation has no staff yet");
    }
}
