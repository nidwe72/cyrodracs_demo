package sciens.cyrodracs.appconfig;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import sciens.cyrodracs.appconfig.service.FilterExecutor;
import sciens.cyrodracs.appconfig.service.ViewDataService;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Bug-fix plan B4 step 4: list views ignore expression filters, consistently.
 * On the demo (playground phase D7e, moved from photracs): the test list
 * tExpressionProviderList (test-config.sql) shows the provider
 * addressesOfEmployer, whose filter comes only from the class expression
 * addressesOfEmployerFilter (config warning LIST_VIEW_EXPRESSION_FILTER).
 * Seed (dump header): 45 addresses.
 */
@SpringBootTest
class ListViewExpressionFilterTest {

    @Autowired ViewDataService viewData;

    @Test
    void aListViewOnAnExpressionProviderShowsAllRowsOfTheFixedFilter() {
        // the provider has no fixed condition: the list shows every address
        ViewDataService.PagedResult result = viewData.getDataPaged("tExpressionProviderList", 0, 5);
        assertEquals(45, result.totalCount());
    }

    @Test
    void expressionConditionsAreLeftOutNotComparedWithNull() {
        // as venuesOfOrganiser: a fixed condition and one whose value comes from
        // the context path organiserIdOfEditor
        FilterNode fixed = comparison("kind", "ORGANISATION", null);
        FilterNode fromExpression = comparison("contact.id", null, "organiserIdOfEditor");
        FilterNode group = group(FilterNodeType.AND_GROUP, fixed, fromExpression);

        EntityProvider provider = new EntityProvider();
        provider.setFilter(group);
        FilterNode result = FilterExecutor.listViewFilter(provider);

        assertEquals(FilterNodeType.AND_GROUP, result.getType());
        assertEquals(List.of(fixed), result.getChildren());

        provider.setFilter(group(FilterNodeType.OR_GROUP, fromExpression));
        assertNull(FilterExecutor.listViewFilter(provider), "a group left empty disappears");

        provider.setFilter(fixed);
        assertSame(fixed, FilterExecutor.listViewFilter(provider));
    }

    private static FilterNode comparison(String field, String value, String expressionRef) {
        FilterNode n = new FilterNode();
        n.setType(FilterNodeType.COMPARISON);
        n.setField(field);
        n.setOperator(FilterOperator.EQUALS);
        n.setValue(value);
        n.setExpressionRef(expressionRef);
        return n;
    }

    private static FilterNode group(FilterNodeType type, FilterNode... children) {
        FilterNode n = new FilterNode();
        n.setType(type);
        n.setChildren(List.of(children));
        return n;
    }
}
