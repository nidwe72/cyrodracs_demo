package sciens.cyrodracs.appconfig;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.service.PickerCandidatesService;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end tests for the column-filter picker endpoint
 * ({@link PickerCandidatesService#getCandidates}) on the tables of a form:
 * CF3.4.3 (only the values the table's rows show), CF3.4.4 (pending rows)
 * and CF3.4.5 (RestrictByVisibleRows false). On the demo (playground phase
 * D7d, moved from photracs):
 * <ul>
 *   <li>contactForm.staff (provider allEmployments, parent reference
 *       employer): columns employee and workplace (ENTITY_REF, restricted),
 *       the dotted employee.nationality with RestrictByVisibleRows false,
 *       jobTitle (a string);</li>
 *   <li>contactForm.registrations (parent reference attendee): the column
 *       event.series.organiser, a dotted ENTITY_REF over two relations.</li>
 * </ul>
 * Seed (dump header and db/demo.sql): 9 Donau Software employs 13 Huber,
 * 16 Pichler (workplace 9 Wien), 18 Moser, 14 Gruber (workplace 10 Graz)
 * and 38 Horvat (no workplace; e-mail ana.horvat@example.hr, the only .hr
 * address); 249 countries; person 13 attends events of the organisers 1
 * Austrian Chess Federation and 7 Berger &amp; Söhne; event 3 is organised
 * by 1, event 8 by 9.
 */
@SpringBootTest
@Transactional(readOnly = true)
class PickerCandidatesEndToEndTest {

    static final long DONAU = 9L;
    static final long HUBER = 13L;

    @Autowired PickerCandidatesService pickerService;
    @Autowired AppConfigStore appConfigStore;

    @BeforeEach
    void reloadConfig() {
        appConfigStore.reload();
    }

    private PickerCandidatesPagedResult staff(String columnKey, String term, FilterNode userFilter, Long donau) {
        return pickerService.getCandidates(null, "contactForm", "staff", columnKey, term, 0, 20, userFilter, donau);
    }

    private static Set<String> labels(PickerCandidatesPagedResult result) {
        return result.getItems().stream().map(PickerCandidate::getLabel).collect(Collectors.toSet());
    }

    private static FilterNode and(String field, String value) {
        FilterNode comparison = new FilterNode();
        comparison.setType(FilterNodeType.COMPARISON);
        comparison.setField(field);
        comparison.setOperator(FilterOperator.EQUALS);
        comparison.setValue(value);
        FilterNode group = new FilterNode();
        group.setType(FilterNodeType.AND_GROUP);
        group.setChildren(List.of(comparison));
        return group;
    }

    /** I11 — the column key does not exist on the table → IllegalArgumentException. */
    @Test
    void rejectsUnknownColumnKey() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> staff("doesNotExist", null, null, DONAU));
        assertTrue(ex.getMessage().contains("doesNotExist"),
                "Error should name the offending column: " + ex.getMessage());
    }

    /**
     * I12 — the column exists but is not an ENTITY_REF (jobTitle, a string):
     * pickers exist only for ENTITY_REF columns (CF1.2), so the request is
     * a client-side defect and fails visibly.
     */
    @Test
    void rejectsNonEntityRefColumnKey() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> staff("jobTitle", null, null, DONAU));
        assertTrue(ex.getMessage().contains("not an entity reference"), ex.getMessage());
    }

    /** I1 — the employee picker on Donau's staff offers the 5 employees of its rows. */
    @Test
    void employeePickerOnDonauReturnsItsFiveEmployees() {
        var result = staff("employee", null, null, DONAU);
        assertEquals(5, result.getTotalCount());
        // renderer contactName, sorted by name
        assertEquals(List.of("Gruber, Tobias", "Horvat, Ana", "Huber, Lena", "Moser, Jonas", "Pichler, Felix"),
                result.getItems().stream().map(PickerCandidate::getLabel).toList());
    }

    /** I9 — another column's filter (workplace = 9 Wien) narrows the candidates. */
    @Test
    void employeePickerWithWorkplaceWien_narrowsToItsTwoEmployees() {
        var result = staff("employee", null, and("workplace.id", "9"), DONAU);
        assertEquals(2, result.getTotalCount(),
                "CF3.4.3 inner DISTINCT respects the other filters: Huber and Pichler work in Wien");
        assertEquals(Set.of("Huber, Lena", "Pichler, Felix"), labels(result));
    }

    /** I2 — the picker's own filter is left out, so the user can switch values. */
    @Test
    void employeePickerWithOwnFilterSet_stillReturnsAllFive() {
        var result = staff("employee", null, and("employee.id", String.valueOf(HUBER)), DONAU);
        assertEquals(5, result.getTotalCount(),
                "Picker's own filter MUST be stripped — user must be able to switch values");
    }

    /** I3 — the workplace picker offers only the workplaces Donau's rows show. */
    @Test
    void workplacePickerOnDonauReturnsWienAndGraz() {
        var result = staff("workplace", null, null, DONAU);
        assertEquals(Set.of("Donaulände 15, 1020 Wien (AT)", "Annenstraße 10, 8020 Graz (AT)"), labels(result));
        assertEquals(2, result.getTotalCount(), "Nordlicht's addresses are not offered");
    }

    /** I7 — typeahead matches via the name. */
    @Test
    void typeaheadByName_narrowsToHuber() {
        var result = staff("employee", "Hub", null, DONAU);
        assertEquals(1, result.getTotalCount());
        assertEquals("Huber, Lena", result.getItems().get(0).getLabel());
    }

    /**
     * I8 — typeahead matches via a search field that is not displayed: the
     * renderer contactName shows only the name but searches the e-mail too.
     */
    @Test
    void typeaheadByEmail_matchesHorvatViaNonDisplayedField() {
        var result = staff("employee", "example.hr", null, DONAU);
        assertEquals(1, result.getTotalCount(),
                "searchFields[email] should match Horvat even though the template only shows the name");
        assertEquals("Horvat, Ana", result.getItems().get(0).getLabel());
    }

    /**
     * A new (unsaved) organisation: no employment can reference it, so the
     * picker is empty, as the table itself (GridDataEndToEndTest
     * gridReturnsZeroRowsInCreateNewMode): with no record id the row
     * predicate is the never-true id IS NULL (gridElement.md G9.7).
     */
    @Test
    void employeePickerInCreateNewMode_returnsZeroCandidates() {
        var result = staff("employee", null, null, null);
        assertEquals(0, result.getTotalCount(), "Create-new mode: no rows yet, so the picker MUST be empty");
        assertTrue(result.getItems().isEmpty());
    }

    /**
     * CF3.4.5 — employee.nationality (a column over a relation) has
     * RestrictByVisibleRows false: the picker offers every country, also in
     * create-new mode, and only typing narrows.
     */
    @Test
    void unrestrictedDottedColumnOffersEveryCountry() {
        assertEquals(249, staff("employee.nationality", null, null, DONAU).getTotalCount());
        assertEquals(249, staff("employee.nationality", null, null, null).getTotalCount(),
                "not restricted, so not empty for a new organisation");
        var united = staff("employee.nationality", "united", null, DONAU);
        assertEquals(4, united.getTotalCount());
        assertTrue(labels(united).contains("United Kingdom (GB)"), labels(united).toString());
    }

    /** A dotted column over two relations: the organisers of the events person 13 attends. */
    @Test
    void organiserPickerOnARegistrationTableWalksTwoRelations() {
        var result = pickerService.getCandidates(null, "contactForm", "registrations",
                "event.series.organiser", null, 0, 20, null, HUBER);
        assertEquals(Set.of(1L, 7L), result.getItems().stream().map(PickerCandidate::getId).collect(Collectors.toSet()));
        assertEquals(2, result.getTotalCount());
    }

    // ─── CF3.4.4 — Pending Rows in the Picker Candidate Set ────────────────

    /** CF3.4.4 — direct column key, create-new mode: the pending ids are the candidates. */
    @Test
    void directColumn_pendingIdsBecomeCandidates_inCreateNewMode() {
        var result = pickerService.getCandidates(null, "contactForm", "staff", "employee", null, 0, 20,
                null, null, Map.of("employee", List.of(11L, 12L)));
        assertEquals(2, result.getTotalCount(), "Direct-column augmentation: 2 pending ids → 2 candidates");
        assertEquals(Set.of(11L, 12L), result.getItems().stream().map(PickerCandidate::getId)
                .collect(Collectors.toSet()));
    }

    /**
     * CF3.4.4 — dot-path column key, create-new mode: the backend walks the
     * remainder (series.organiser) over the pending events 3 and 8 to their
     * organisers.
     */
    @Test
    void dotPathColumn_pendingIdsResolveViaRemainder_inCreateNewMode() {
        var result = pickerService.getCandidates(null, "contactForm", "registrations",
                "event.series.organiser", null, 0, 20, null, null, Map.of("event", List.of(3L, 8L)));
        assertEquals(2, result.getTotalCount(), "Dot-path augmentation: the organisers of events 3 and 8");
        assertEquals(Set.of("Austrian Chess Federation", "Donau Software GmbH"), labels(result));
    }

    /** CF3.4.4 — an empty map of pending values reduces to CF3.4.3 (zero candidates when new). */
    @Test
    void emptyPendingValues_reducesToCF343_inCreateNewMode() {
        var result = pickerService.getCandidates(null, "contactForm", "staff", "employee", null, 0, 20,
                null, null, Map.of());
        assertEquals(0, result.getTotalCount());
    }

    /** CF3.4.4 — a pending field that is not the column's first segment is ignored. */
    @Test
    void unrelatedPendingFieldName_ignored_inCreateNewMode() {
        var result = pickerService.getCandidates(null, "contactForm", "staff", "employee", null, 0, 20,
                null, null, Map.of("fooBar", List.of(11L, 12L)));
        assertEquals(0, result.getTotalCount(), "Unrelated fieldName: ignored, the picker reduces to CF3.4.3");
    }
}
