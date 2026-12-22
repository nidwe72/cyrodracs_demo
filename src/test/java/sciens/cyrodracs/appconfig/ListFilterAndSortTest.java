package sciens.cyrodracs.appconfig;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import sciens.cyrodracs.appconfig.service.FilterExecutor;
import sciens.cyrodracs.appconfig.service.ViewDataService;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * List filters and sorting (bug-fix plan B5: plain-text LIKE filters, related
 * columns sorted by the text they show). On the demo (playground phase D7e,
 * moved from photracs): the lists of the demo's menu, its filter examples
 * (every {@link FilterOperator}, AND_GROUP, OR_GROUP; model v5 2.2) and its
 * renderers (2 sort keys, none, a path over two relations; model v5 2.1).
 * Seed (dump header): 40 contacts, person 40 "a_b, Alex" (the only name with
 * "_"), no name with "%"; 25 employments, 8 events, 45 addresses.
 */
@SpringBootTest
class ListFilterAndSortTest {

    @Autowired ViewDataService viewData;
    @Autowired FilterExecutor filterExecutor;
    @Autowired AppConfigStore store;

    @BeforeEach
    void reload() {
        store.reload();
    }

    private long count(String list, FilterNode userFilter) {
        return viewData.getDataPaged(list, 0, 5, userFilter, null).totalCount();
    }

    @Test
    void percentAndUnderscoreArePlainText() {
        assertEquals("%50\\%%", FilterExecutor.containsPattern("50%"));
        assertEquals("%a\\_b%", FilterExecutor.containsPattern("a_b"));
        // No contact name contains a literal %: the filter finds nothing (before: every row)
        assertEquals(0, count("contacts", like("name", FilterExecutor.containsPattern("%"))));
        // "_" is no wildcard: only person 40 "a_b, Alex" (before: all 40 contacts)
        List<Map<String, Object>> underscore = viewData.getDataPaged("contacts", 0, 50,
                like("name", FilterExecutor.containsPattern("_")), null).items();
        assertEquals(List.of(40L), underscore.stream().map(r -> ((Number) r.get("id")).longValue()).toList());
        assertTrue(count("contacts", like("name", FilterExecutor.containsPattern("a"))) > 0);
    }

    @Test
    void theFilterExamplesUseEveryOperatorAndBothGroups() {
        assertEquals(16, count("newsletter", null), "AND_GROUP: newsletter, active, email IS_NOT_NULL");
        assertEquals(9, count("attention", null), "OR_GROUP: email IS_NULL or inactive");
        assertEquals(11, count("atEmails", null), "LIKE as written in the provider");
        assertEquals(4, count("oldOrganisations", null), "EQUALS and LESS_THAN 1900");
        assertEquals(33, count("germanSpeaking", null), "IN [AT, DE, CH, LI] over country.code");
        assertEquals(9, count("former", null), "IS_NOT_NULL on a YearMonth");
        assertEquals(16, count("partTime", null), "LESS_THAN 100");
        assertEquals(5, count("withFee", null), "NOT_EQUALS FREE on an enum");
        assertEquals(4, count("large", null), "GREATER_THAN 99");
        assertEquals(27, count("euCountries", null), "EQUALS true on a Boolean");
    }

    @Test
    void userFiltersCompareNumbersBothWays() {
        // the column filters' >= and <= (the two operators no provider uses)
        assertEquals(12, count("employments", comparison("workloadPercent", FilterOperator.GREATER_THAN_OR_EQUAL, "80")));
        assertEquals(11, count("employments", comparison("workloadPercent", FilterOperator.LESS_THAN_OR_EQUAL, "50")));
        // a user filter narrows the provider's own filter: of the 16 part-time ones, 11 are at most 50 %
        assertEquals(11, count("partTime", comparison("workloadPercent", FilterOperator.LESS_THAN_OR_EQUAL, "50")));
    }

    @Test
    void aRelatedColumnSortsByTheTextItShows() {
        // employments.employer: renderer contactName with sort field name;
        // registrations.event: renderer eventWithOrganiser without sort fields,
        // its template walks two relations (series.name, year, series.organiser.name)
        assertSortedByShownText("employments", "employer");
        assertSortedByShownText("registrations", "event");
    }

    private void assertSortedByShownText(String list, String column) {
        for (SortDirection direction : SortDirection.values()) {
            SortField sort = new SortField();
            sort.setField(column);
            sort.setDirection(direction);
            List<String> shown = new ArrayList<>();
            for (Map<String, Object> row : viewData.getDataPaged(list, 0, 50, null, List.of(sort)).items()) {
                shown.add(String.valueOf(row.get(column)));
            }
            List<String> sorted = new ArrayList<>(shown);
            Comparator<String> byText = String.CASE_INSENSITIVE_ORDER;
            sorted.sort(direction == SortDirection.ASC ? byText : byText.reversed());
            assertEquals(sorted, shown, list + "." + column + " " + direction.name());
        }
    }

    @Test
    void theShownTextIsSortedByTheRenderersSortFieldsElseItsTemplate() {
        Map<String, EntityRenderer> renderers = store.getAppConfig().getEntityRenderers();
        // two sort keys, the second descending
        assertEquals(List.of("series.name ASC", "year DESC"),
                names(filterExecutor.shownTextSortFields(renderers.get("eventCaption"))));
        // no sort keys: the template's attributes in order; the section tags
        // {{#country}} and {{^country}} (inverted) are skipped
        assertEquals(List.of("street ASC", "postalCode ASC", "city ASC", "country.code ASC"),
                names(filterExecutor.shownTextSortFields(renderers.get("addressCaption"))));
        // no sort keys, a path over two relations
        assertEquals(List.of("series.name ASC", "year ASC", "series.organiser.name ASC"),
                names(filterExecutor.shownTextSortFields(renderers.get("eventWithOrganiser"))));
    }

    private static List<String> names(List<SortField> fields) {
        return fields.stream().map(f -> f.getField() + " " + f.getDirection()).toList();
    }

    @Test
    void sortFieldsAreExpandedOnlyForColumnsWithRendererSortFields() {
        EntityRenderer renderer = new EntityRenderer();
        SortField byName = new SortField();
        byName.setField("name");
        byName.setDirection(SortDirection.ASC);
        renderer.setSortFields(List.of(byName));
        TableColumn employer = new TableColumn();
        employer.setKey("employer");
        employer.setEntityRendererRef("r");
        TableColumn jobTitle = new TableColumn();
        jobTitle.setKey("jobTitle");

        SortField user = new SortField();
        user.setField("employer");
        user.setDirection(SortDirection.DESC);
        SortField plain = new SortField();
        plain.setField("jobTitle");
        plain.setDirection(SortDirection.ASC);

        List<SortField> result = filterExecutor.sortByShownText(List.of(user, plain),
                List.of(employer, jobTitle), Map.of("r", renderer));
        assertEquals("employer.name", result.get(0).getField());
        assertEquals(SortDirection.DESC, result.get(0).getDirection());
        assertSame(plain, result.get(1));
    }

    private static FilterNode like(String field, String pattern) {
        return comparison(field, FilterOperator.LIKE, pattern);
    }

    private static FilterNode comparison(String field, FilterOperator operator, String value) {
        FilterNode n = new FilterNode();
        n.setType(FilterNodeType.COMPARISON);
        n.setField(field);
        n.setOperator(operator);
        n.setValue(value);
        return n;
    }
}
