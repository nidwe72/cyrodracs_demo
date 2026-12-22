package sciens.cyrodracs.appconfig;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.service.PendingDotPathResolverService;
import sciens.cyrodracs.appconfig.service.PendingDotPathResolverService.DirectFieldValue;
import sciens.cyrodracs.appconfig.service.PendingDotPathResolverService.DotPathColumn;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end tests for {@link PendingDotPathResolverService} per
 * gridElement.md G7.8. On the demo (playground phase D7e, moved from
 * photracs): the row entity of the table contactForm.staff
 * ({@code EMPLOYMENT}, its related column {@code employee.nationality},
 * model v5 2.4) and, for a path over two relations, the row entity of
 * contactForm.registrations ({@code REGISTRATION},
 * {@code event.series.organiser}). The CF3.4.4 picker tests live in
 * {@code PickerCandidatesEndToEndTest}. Seed (dump header): persons 11
 * "Berger, Anna" (Austria) and 34 "Smith, James" (United Kingdom); event 3
 * Chess open 2024 of 1 Austrian Chess Federation, event 8 Developer day 2026
 * of 9 Donau Software GmbH.
 */
@SpringBootTest
class PendingDotPathResolverServiceTest {

    private static final String EMPLOYMENT = "EMPLOYMENT";
    private static final long ANNA = 11L;
    private static final long JAMES = 34L;
    private static final long AUSTRIA = 14L;

    @Autowired PendingDotPathResolverService service;
    @Autowired AppConfigStore appConfigStore;

    @BeforeEach
    void reloadConfig() {
        appConfigStore.reload();
    }

    /**
     * G7.8: a direct column (no remainder) resolves the leaf id and renders
     * the display string with the column's renderer; leafId == directId.
     */
    @Test
    @Transactional(readOnly = true)
    void directColumn_returnsDirectIdAndRendersDisplay() {
        var results = service.resolve(EMPLOYMENT,
                List.of(new DirectFieldValue(0, "employee", ANNA)),
                List.of(new DotPathColumn("employee", "contactName")));

        assertEquals(1, results.size());
        var r = results.get(0);
        assertEquals(0, r.getPendingRowIndex());
        assertEquals("employee", r.getColumnKey());
        assertEquals(ANNA, r.getLeafId(), "direct column: leafId == directId");
        assertEquals("Berger, Anna", r.getDisplayValue(), "rendered via contactName");
    }

    /** G7.8: a single-segment dot path, the staff table's column employee.nationality. */
    @Test
    @Transactional(readOnly = true)
    void singleSegmentDotPath_resolvesAnnaToAustria() {
        var results = service.resolve(EMPLOYMENT,
                List.of(new DirectFieldValue(0, "employee", ANNA)),
                List.of(new DotPathColumn("employee.nationality", "countryCaption")));

        assertEquals(1, results.size());
        var r = results.get(0);
        assertEquals("employee.nationality", r.getColumnKey());
        assertEquals(AUSTRIA, r.getLeafId());
        assertEquals("Austria (AT)", r.getDisplayValue());
    }

    /** G7.8: a path over two relations (registrations' event.series.organiser). */
    @Test
    @Transactional(readOnly = true)
    void twoSegmentDotPath_resolvesTheEventsOrganiser() {
        var results = service.resolve("REGISTRATION",
                List.of(new DirectFieldValue(0, "event", 3L), new DirectFieldValue(1, "event", 8L)),
                List.of(new DotPathColumn("event.series.organiser", "contactName")));

        Map<Integer, ResolvedDotPathValue> byIndex = byIndex(results);
        assertEquals(1L, byIndex.get(0).getLeafId());
        assertEquals("Austrian Chess Federation", byIndex.get(0).getDisplayValue());
        assertEquals(9L, byIndex.get(1).getLeafId());
        assertEquals("Donau Software GmbH", byIndex.get(1).getDisplayValue());
    }

    /**
     * G7.8: a null direct id yields null leafId and displayValue (the
     * create-new case where the parent has no id yet).
     */
    @Test
    @Transactional(readOnly = true)
    void nullDirectId_yieldsNullLeafAndNullDisplay() {
        var results = service.resolve(EMPLOYMENT,
                List.of(new DirectFieldValue(0, "employer", null)),
                List.of(new DotPathColumn("employer", "contactName")));

        assertEquals(1, results.size());
        assertNull(results.get(0).getLeafId(), "null direct id: null leafId");
        assertNull(results.get(0).getDisplayValue(), "null direct id: null displayValue");
    }

    /**
     * G7.8: when no direct value matches the column's first segment, the
     * resolver still emits an entry for that (pendingRowIndex, columnKey)
     * with null leafId / displayValue (more diagnostic than leaving it out).
     */
    @Test
    @Transactional(readOnly = true)
    void missingFirstSegmentDirectValue_emitsNullResult() {
        // the pending row has an employer, the column starts with employee
        var results = service.resolve(EMPLOYMENT,
                List.of(new DirectFieldValue(0, "employer", 9L)),
                List.of(new DotPathColumn("employee.nationality", "countryCaption")));

        assertEquals(1, results.size(), "one entry per (pendingRowIndex, columnKey), even when unresolvable");
        var r = results.get(0);
        assertEquals(0, r.getPendingRowIndex());
        assertEquals("employee.nationality", r.getColumnKey());
        assertNull(r.getLeafId());
        assertNull(r.getDisplayValue());
    }

    /** G7.8: two pending rows times one dot-path column, each entry tagged with its row. */
    @Test
    @Transactional(readOnly = true)
    void multiplePendingRows_singleDotPathColumn_batchedResolution() {
        var results = service.resolve(EMPLOYMENT,
                List.of(new DirectFieldValue(0, "employee", ANNA), new DirectFieldValue(1, "employee", JAMES)),
                List.of(new DotPathColumn("employee.nationality", "countryCaption")));

        assertEquals(2, results.size(), "two pending rows x one dot-path column");
        Map<Integer, ResolvedDotPathValue> byIndex = byIndex(results);
        assertEquals("Austria (AT)", byIndex.get(0).getDisplayValue());
        assertEquals("United Kingdom (GB)", byIndex.get(1).getDisplayValue());
    }

    /**
     * G7.8: without a rendererRef the leaf id still resolves (the frontend
     * filters by it), the display value stays null.
     */
    @Test
    @Transactional(readOnly = true)
    void nullRendererRef_resolvesLeafIdButNoDisplay() {
        var results = service.resolve(EMPLOYMENT,
                List.of(new DirectFieldValue(0, "employee", ANNA)),
                List.of(new DotPathColumn("employee.nationality", null)));

        assertEquals(1, results.size());
        assertEquals(AUSTRIA, results.get(0).getLeafId());
        assertNull(results.get(0).getDisplayValue());
    }

    /** The scope overload finds the row entity through the table's provider (G9a). */
    @Test
    @Transactional(readOnly = true)
    void theTableScopeFindsTheRowEntity() {
        var results = service.resolve("contactForm", "staff",
                List.of(new DirectFieldValue(0, "employee", JAMES)),
                List.of(new DotPathColumn("employee.nationality", "countryCaption")));
        assertEquals("United Kingdom (GB)", results.get(0).getDisplayValue());
    }

    private static Map<Integer, ResolvedDotPathValue> byIndex(List<ResolvedDotPathValue> results) {
        Map<Integer, ResolvedDotPathValue> byIndex = new HashMap<>();
        for (var r : results) byIndex.put(r.getPendingRowIndex(), r);
        return byIndex;
    }
}
