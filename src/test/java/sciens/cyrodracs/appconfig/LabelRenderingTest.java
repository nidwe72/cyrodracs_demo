package sciens.cyrodracs.appconfig;

import demo.model.Contact;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.service.EntitySelectService;
import sciens.cyrodracs.appconfig.service.GridDataService;
import sciens.cyrodracs.appconfig.service.PendingDotPathResolverService;
import sciens.cyrodracs.appconfig.service.PendingDotPathResolverService.DirectFieldValue;
import sciens.cyrodracs.appconfig.service.PendingDotPathResolverService.DotPathColumn;
import sciens.cyrodracs.appconfig.service.PickerCandidatesService;
import sciens.cyrodracs.appconfig.service.ViewDataService;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * One label template gives the same text in every place that shows a record
 * (bug-fix phase BF1: framework bugs FB1, FB3, FB6, FB12; the shared
 * {@code LabelRenderer}): the list column (test list tLabelList), the table
 * column (form tLabels, table tLabelStaff), the select and its shown value
 * ({@code renderOne}), the column picker and pending rows. The test
 * configuration's renderer tLabel (src/test/resources/test-config.sql) is
 * set to one template per case.
 *
 * <p>Before BF1 (pinned 24.12.): the list, the table and the select built a
 * text copy of the record, the picker and pending rows ran the template on the
 * record; every place escaped for HTML ("Berger &amp;amp; Söhne"); in the
 * copy {@code false} was the text "false" (a section showed), a method like
 * {@code displayName} and {@code id} were unknown (the label threw), and a
 * reference circle ran out of stack. A null value in a variable tag threw in
 * every place, before and after (jmustache's default, kept on purpose: the
 * pin below); a section over a null value is empty.
 *
 * <p>Seed (dump header and db/demo.sql): 7 Berger &amp; Söhne (no newsletter,
 * a website, part of nothing), 8 O'Neill Consulting (newsletter), 3 Chess
 * Club Graz (no website), 2 Chess Club Linz is part of 1 Austrian Chess
 * Federation; each of them employs someone.
 */
@SpringBootTest
@Transactional
class LabelRenderingTest {

    static final long FEDERATION = 1L;
    static final long LINZ = 2L;
    static final long GRAZ = 3L;
    static final long BERGER = 7L;
    static final long ONEILL = 8L;

    static final List<String> PLACES = List.of("list", "grid", "select", "renderOne", "picker", "pending");

    @Autowired ViewDataService viewData;
    @Autowired GridDataService gridData;
    @Autowired EntitySelectService select;
    @Autowired PickerCandidatesService picker;
    @Autowired PendingDotPathResolverService pending;
    @Autowired AppConfigStore store;
    @Autowired EntityManager entityManager;

    @BeforeEach
    void reloadConfig() {
        store.reload();
    }

    /** The label of contact {@code id} in every place with tLabel's template set to {@code template}. */
    private Map<String, String> everywhere(String template, long id) {
        if (template != null) store.getAppConfig().getEntityRenderers().get("tLabel").setTemplate(template);
        String name = entityManager.find(Contact.class, id).getName();
        Map<String, String> out = new LinkedHashMap<>();
        out.put("list", place(() -> viewData.getDataPaged("tLabelList", 0, 50, employerIs(id), null)
                .items().get(0).get("employer")));
        out.put("grid", place(() -> gridData.getGridData("tLabels", "tLabelStaff", id, null, 0, 50)
                .items().get(0).get("employer")));
        out.put("select", place(() -> select.candidates("allContacts", "tLabel", null, null, null, name, 50)
                .getItems().stream().filter(o -> o.getId() == id).findFirst().orElseThrow().getLabel()));
        out.put("renderOne", place(() -> select.renderOne("allContacts", "tLabel", id).orElseThrow()));
        out.put("picker", place(() -> picker.getCandidates("tLabelList", null, null, "employer", name, 0, 50)
                .getItems().stream().filter(c -> c.getId() == id).findFirst().orElseThrow().getLabel()));
        out.put("pending", place(() -> pending.resolve("EMPLOYMENT",
                List.of(new DirectFieldValue(0, "employer", id)),
                List.of(new DotPathColumn("employer", "tLabel"))).get(0).getDisplayValue()));
        System.out.println("LabelRenderingTest " + template + " #" + id + ": " + out);
        return out;
    }

    private interface Place { Object get(); }

    /** The text a place gives, or "ERROR" and the error's class when it throws (also StackOverflowError). */
    private static String place(Place place) {
        try {
            return String.valueOf(place.get());
        } catch (Throwable t) {
            return "ERROR " + t.getClass().getSimpleName();
        }
    }

    private static FilterNode employerIs(long id) {
        FilterNode comparison = new FilterNode();
        comparison.setType(FilterNodeType.COMPARISON);
        comparison.setField("employer.id");
        comparison.setOperator(FilterOperator.EQUALS);
        comparison.setValue(String.valueOf(id));
        FilterNode group = new FilterNode();
        group.setType(FilterNodeType.AND_GROUP);
        group.setChildren(List.of(comparison));
        return group;
    }

    private static Map<String, String> all(String text) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String place : PLACES) out.put(place, text);
        return out;
    }

    /** FB1/FB12: no HTML escaping, & and ' show as they are. */
    @Test
    void ampersandAndApostropheShowAsTheyAre() {
        assertEquals(all("Berger & Söhne"), everywhere("{{name}}", BERGER));
        assertEquals(all("O'Neill Consulting"), everywhere("{{name}}", ONEILL));
    }

    /** FB6: false hides a section, true shows it, in every place. */
    @Test
    void falseHidesASection() {
        assertEquals(all("Berger & Söhne"), everywhere("{{name}}{{#newsletter}} ★{{/newsletter}}", BERGER));
        assertEquals(all("O'Neill Consulting ★"), everywhere("{{name}}{{#newsletter}} ★{{/newsletter}}", ONEILL));
    }

    /** FB6: a method of the entity ({@code Contact.displayName()}) and the id work in every place. */
    @Test
    void aMethodAndTheIdWorkEverywhere() {
        assertEquals(all("Berger & Söhne #7"), everywhere("{{displayName}} #{{id}}", BERGER));
    }

    /** FB6: the stored template (all of the above at once) gives the same text everywhere. */
    @Test
    void theStoredTemplateGivesTheSameTextEverywhere() {
        assertEquals(all("O'Neill Consulting ★ · O'Neill Consulting · #8"), everywhere(null, ONEILL));
        assertEquals(all("Berger & Söhne · Berger & Söhne · #7"), everywhere(null, BERGER));
    }

    /**
     * The null behaviour, the same in every place before and after BF1 (jmustache's default compiler
     * settings for null): a null value in a variable tag throws, also behind a null reference; a section
     * over a null value is empty, and an inverted section shows.
     */
    @Test
    void aNullValueThrowsInAVariableAndIsEmptyInASection() {
        assertEquals(all("ERROR"), errorsOnly(everywhere("{{name}}: {{website}}", GRAZ)), "null attribute");
        assertEquals(all("ERROR"), errorsOnly(everywhere("{{name}} ({{partOf.name}})", BERGER)), "null reference");
        assertEquals(all("Berger & Söhne (part of nothing)"),
                everywhere("{{name}}{{#partOf}} (part of {{name}}){{/partOf}}{{^partOf}} (part of nothing){{/partOf}}",
                        BERGER), "sections over a null reference");
        assertEquals(all("Chess Club Graz (part of Austrian Chess Federation)"),
                everywhere("{{name}}{{#partOf}} (part of {{name}}){{/partOf}}{{^partOf}} (part of nothing){{/partOf}}",
                        GRAZ), "a section over a reference renders on that record");
    }

    private static Map<String, String> errorsOnly(Map<String, String> labels) {
        Map<String, String> out = new LinkedHashMap<>();
        labels.forEach((place, text) -> out.put(place, text.startsWith("ERROR") ? "ERROR" : text));
        return out;
    }

    /**
     * FB3: two records that point at each other in a circle (1 part of 2, 2 part of 1; the demo's rule
     * partOfNoCycle keeps such data out, so the test writes it directly and rolls back) show their labels
     * in every place, also a template that follows the circle a few steps.
     */
    @Test
    void aReferenceCircleDoesNotBreakLabels() {
        Contact federation = entityManager.find(Contact.class, FEDERATION);
        federation.setPartOf(entityManager.find(Contact.class, LINZ));
        entityManager.flush();
        assertEquals(all("Chess Club Linz ★ · Chess Club Linz · #2"), everywhere(null, LINZ));
        assertEquals(all("Austrian Chess Federation ★ · Austrian Chess Federation · #1"),
                everywhere(null, FEDERATION));
        assertEquals(all("Chess Club Linz < Austrian Chess Federation < Chess Club Linz"),
                everywhere("{{name}} < {{partOf.name}} < {{partOf.partOf.name}}", LINZ));
    }
}
