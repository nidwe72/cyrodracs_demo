package demo.tests.ui;

import com.microsoft.playwright.Page;
import cyrodracs.testkit.FieldValues;
import cyrodracs.testkit.FlutterUi;
import cyrodracs.testkit.KnownGaps;
import cyrodracs.testkit.ScreenConfig;
import cyrodracs.testkit.ScreenConfig.Grid;
import cyrodracs.testkit.ScreenConfig.View;
import cyrodracs.testkit.UiTest;
import cyrodracs.testkit.WalkThrough;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.extension.TestWatcher;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The walk-through of the demo (playground model v5 D9, testing.md T10 on the
 * demo): every list, its first record, "+" with a new record that is saved,
 * reopened and deleted, every table inside a form that a list opens, and the
 * read-only tables. What is walked comes from the configuration (testkit
 * {@link WalkThrough}); this class only adds the demo's value hints and its
 * known gaps. The test configuration's lists (menu group "Framework tests",
 * src/test/resources/test-config.sql) are walked too.
 *
 * <p>Left out, because the testkit's walker (framework 0.3.0) cannot do them
 * yet; each is named in the phase report as a testkit gap:
 * <ul>
 *   <li>views the web app does not show: the library reads the view tree 5
 *       levels deep (bug-fix plan B3), the test configuration's tLevel5 sits
 *       on level 6 ({@link AppLoadsTest#deepMenuShowsFiveLevels} pins it);</li>
 *   <li>creating a record (list "+" or GRID "+") on a form with a mandatory
 *       field behind a visibility rule: the walker fills no field with a
 *       visibility rule, so Submit is refused in the browser and no save is
 *       sent (contactForm: the person and organisation fields by kind);</li>
 *   <li>creating a record in a list where the walker cannot find it again
 *       ({@link #NOT_FOUND_AFTER_SAVE}).</li>
 * </ul>
 */
@UiTest
@Order(120)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class WalkThroughTest {

    /** Values for fields of the demo (key form.element); hinted fields are filled even when optional. */
    static final Map<String, String> HINTS = Map.of(
            // countryCodeValid: two capital letters; QQ is a user-assigned ISO code the seed does not use
            "countryForm.code", "QQ",
            // phoneNumberValid: digits, spaces and + / - only
            "phoneNumberForm.number", "+43 732 1234-5");

    /**
     * Checks known to fail, with the gap or bug that explains them (KnownGaps keys). The walker's lock
     * check knows editability rules but not a configured {@code Editable} false: contactForm.created
     * is locked on purpose (model v5 2.4), so every list that opens contactForm ends as skipped.
     */
    static final Map<String, String> KNOWN_GAPS = Map.of(
            "locked:contactForm.created", "testkit: the lock check ignores Editable false; created is read-only by design");

    private static final ScreenConfig CONFIG = ScreenConfig.load();
    private WalkThrough walk;

    @BeforeAll
    void openApp(Page page) {
        FlutterUi.open(page);
        walk = new WalkThrough(page, CONFIG, new FieldValues(HINTS), new KnownGaps(KNOWN_GAPS));
    }

    /**
     * A failed step can leave a form or the "Unsaved changes" dialog open, and every later test of the
     * class would then fail too; after a failure the next test starts on a freshly loaded app.
     */
    private boolean reload;

    @RegisterExtension
    final TestWatcher afterFailure = new TestWatcher() {
        @Override
        public void testFailed(ExtensionContext context, Throwable cause) {
            reload = true;
        }
    };

    @BeforeEach
    void reloadAfterFailure(Page page) {
        if (!reload) return;
        reload = false;
        FlutterUi.open(page);
    }

    /** The view codes the web app's menu shows (5 levels, see the class comment). */
    static final Set<String> SHOWN = AppLoadsTest.menuCodes(AppLoadsTest.LIBRARY_LEVELS);

    /** A form the walker can fill for a new record: no mandatory field behind a visibility rule. */
    static boolean fillable(String formCode) {
        return CONFIG.form(formCode).map(f -> f.elements().stream()
                .noneMatch(e -> !e.isGrid() && e.editable() && e.mandatory() && e.hasVisibilityRule()))
                .orElse(true);
    }

    static List<View> lists() {
        return CONFIG.entityLists().stream().filter(v -> SHOWN.contains(v.code())).toList();
    }

    /**
     * Lists where the walker cannot find a new record: it filters a column {@code <reference>.<key>} of a
     * chosen reference by the option's text, as if that column were a text of the referenced record.
     */
    static final Map<String, String> NOT_FOUND_AFTER_SAVE = Map.of(
            "registrations", "the column event.organiser is a reference itself: its filter offers organisations,"
                    + " the event's text matches none and no list query follows");

    static List<View> addableLists() {
        return lists().stream()
                .filter(v -> v.allowAdd() && v.dataFormRef() != null)
                .filter(v -> fillable(v.dataFormRef()))
                .filter(v -> !NOT_FOUND_AFTER_SAVE.containsKey(v.code()))
                .toList();
    }

    static List<Grid> grids() {
        return CONFIG.grids().stream()
                .filter(g -> !g.element().readOnly())
                .filter(g -> g.element().allowAdd() && g.element().dataFormRef() != null)
                .filter(g -> CONFIG.listOpening(g.form().code()).isPresent())
                // a table a visibility rule may hide is not walked (the first record may not show it)
                .filter(g -> !g.element().hasVisibilityRule())
                .filter(g -> fillable(g.element().dataFormRef()))
                .toList();
    }

    /** Read-only tables (gridElement.md G9.8.4: Editable false) of forms a list opens, without a visibility rule. */
    static List<Grid> readOnlyGrids() {
        return CONFIG.grids().stream()
                .filter(g -> g.element().readOnly())
                .filter(g -> CONFIG.listOpening(g.form().code()).isPresent())
                .filter(g -> !g.element().hasVisibilityRule())
                .toList();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("lists")
    @Order(1)
    void listAndFirstRecord(View view) {
        walk.openListAndFirstRecord(view);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("addableLists")
    @Order(2)
    void createReopenDelete(View view) {
        walk.createReopenDelete(view);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("grids")
    @Order(3)
    void gridRowAddAndDelete(Grid grid) {
        walk.addAndDeleteGridRow(grid);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("readOnlyGrids")
    @Order(4)
    void readOnlyGridHasNoActions(Grid grid) {
        walk.readOnlyGridHasNoActions(grid);
    }
}
