package sciens.cyrodracs.appconfig;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.service.EnumValuesService;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end tests for {@link EnumValuesService} per columnFilters.md
 * CF3.4.5 + CF3.4.6. On the demo (playground phase D7e, moved from
 * photracs): the list employments and its ENUM column {@code type}
 * (EmploymentType, restricted to the visible rows; model v5 2.5). Seed
 * (dump header): types per employer: 9 Donau Software only EMPLOYEE,
 * 10 Nordlicht Media EMPLOYEE + FREELANCER, 1 Austrian Chess Federation all
 * four.
 */
@SpringBootTest
class EnumValuesServiceTest {

    static final long CHESS_FEDERATION = 1L;
    static final long DONAU = 9L;
    static final long NORDLICHT = 10L;

    @Autowired EnumValuesService service;
    @Autowired AppConfigStore appConfigStore;

    @BeforeEach
    void reloadConfig() {
        appConfigStore.reload();
    }

    private List<String> values(FilterNode userFilter, Map<String, List<String>> pending) {
        return service.getValues("employments", null, null, "type", userFilter, null, pending).getValues();
    }

    /** CF3.4.5: no filter, DISTINCT over all employments: the four constants in declaration order. */
    @Test
    @Transactional(readOnly = true)
    void noFilter_returnsAllFourTypesPresentInData() {
        assertEquals(List.of("EMPLOYEE", "FREELANCER", "INTERN", "VOLUNTEER"), values(null, null));
    }

    /** CF3.4.5 canonical asymmetry case: employer = Donau, the dropdown collapses to EMPLOYEE. */
    @Test
    @Transactional(readOnly = true)
    void donauEmployerFilter_collapsesToEmployeeOnly() {
        assertEquals(List.of("EMPLOYEE"), values(employer(DONAU), null));
    }

    /** CF3.4.5: employer = Nordlicht, two types in declaration order. */
    @Test
    @Transactional(readOnly = true)
    void nordlichtEmployerFilter_showsEmployeeAndFreelancer() {
        assertEquals(List.of("EMPLOYEE", "FREELANCER"), values(employer(NORDLICHT), null));
    }

    /** CF3.4.5: employer = the chess federation, all four. */
    @Test
    @Transactional(readOnly = true)
    void chessFederationEmployerFilter_showsAllFour() {
        assertEquals(List.of("EMPLOYEE", "FREELANCER", "INTERN", "VOLUNTEER"),
                values(employer(CHESS_FEDERATION), null));
    }

    /**
     * CF3.4.6: pending row values are unioned into the result even when the
     * committed rows don't contain them: Donau's EMPLOYEE plus a pending INTERN.
     */
    @Test
    @Transactional(readOnly = true)
    void pendingValues_unionedIntoRestrictedResult() {
        assertEquals(List.of("EMPLOYEE", "INTERN"),
                values(employer(DONAU), Map.of("type", List.of("INTERN"))));
    }

    /** CF3.4.6 edge case: a pending value that is no declared constant is dropped silently. */
    @Test
    @Transactional(readOnly = true)
    void pendingValueNotInDeclaredEnum_dropped() {
        assertEquals(List.of("EMPLOYEE", "INTERN"),
                values(employer(DONAU), Map.of("type", List.of("INTERN", "BOGUS_CONSTANT_NOT_IN_ENUM"))));
    }

    private static FilterNode employer(long id) {
        FilterNode n = new FilterNode();
        n.setType(FilterNodeType.COMPARISON);
        n.setField("employer.id");
        n.setOperator(FilterOperator.EQUALS);
        n.setValue(String.valueOf(id));
        return n;
    }
}
