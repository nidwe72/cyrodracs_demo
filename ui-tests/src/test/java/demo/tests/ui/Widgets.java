package demo.tests.ui;

import com.google.gson.JsonObject;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Request;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.WaitForSelectorState;
import cyrodracs.testkit.EntityForm;
import cyrodracs.testkit.EntityList;
import cyrodracs.testkit.Field;
import cyrodracs.testkit.FlutterUi;
import cyrodracs.testkit.GraphQl;
import cyrodracs.testkit.TestIds;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Drives the form widgets the testkit's {@link Field} (framework 0.3.0) has no
 * methods for: CHECKBOX, TOGGLE, SLIDER, RATING and the dialogs of DATE_PICKER,
 * TIME_PICKER and DATE_TIME_PICKER (library basic/form_renderer_view.dart).
 * What they show on the web, read from the semantics tree:
 * <ul>
 *   <li>CHECKBOX / TOGGLE: a node with role checkbox / switch and aria-checked;</li>
 *   <li>SLIDER: an {@code input type=range} whose group is labelled
 *       "&lt;label&gt;: &lt;value&gt;"; Flutter's slider leaves 24 px at both ends of
 *       the input before its track starts;</li>
 *   <li>RATING: one button per star without a text (which stars are filled is
 *       not in the semantics tree: the saved value is checked instead);</li>
 *   <li>the pickers: a read-only text input that opens a dialog on a tap, and a
 *       clear button (✕) while it holds a value. DATE_PICKER opens the calendar
 *       of date_picker_plus (a tap on a day closes it), DATE_TIME_PICKER
 *       Material's date dialog (day, then OK) and then its time dialog, as
 *       TIME_PICKER does. The day buttons are labelled "15, Saturday, December
 *       15, 1990"; the time dialog is filled in its text mode.</li>
 * </ul>
 * The testkit's {@code Field} has these methods since framework 0.4.0 (BF8, TK4) and
 * {@link EntityForm#save} saves long forms fast (TK5); the tests move to them with the
 * release (phase BR), because until then they must compile on the released testkit 0.3.0.
 */
final class Widgets {
    private Widgets() {}

    private static final Locator.WaitForOptions ATTACHED =
            new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED);

    /** Opens a stored record: the list from the menu, the row found by a column filter, its form. */
    static EntityForm openRecord(Page page, String view, String filterColumn, String filterText, Object pk,
                                 String formCode) {
        EntityList list = EntityList.open(page, view);
        if (filterColumn != null) list.filter(filterColumn, filterText);
        return list.edit(pk, formCode);
    }

    /** The values the backend has stored for a record, as its form loads them (keys: element codes). */
    static JsonObject stored(String formCode, int id) {
        return GraphQl.query("""
                query ($form: String!, $id: Int!) {
                  dataFormData(dataFormCode: $form, entityId: $id) { values }
                }""", Map.of("form", formCode, "id", id))
                .getAsJsonObject("dataFormData").getAsJsonObject("values");
    }

    /** The field's node, wheeled into the window first (a click outside it misses). */
    static Locator shown(Page page, EntityForm form, String element) {
        Locator field = form.field(element).locator();
        field.waitFor(ATTACHED);
        FlutterUi.scrollIntoWindow(field, page.getByTestId(TestIds.form(form.code())));
        return field;
    }

    /**
     * The form's Submit button, wheeled into the window. {@link EntityForm#save} of testkit 0.3.0
     * cannot be used on a long form: it wheels over the middle of the form, where a table takes the wheel for
     * itself, and wants the button 60 px above the window's lower edge, which a button at the
     * very end of a long form never gets to; it wheels 3 x 20 times in vain (15 s) and then
     * clicks. Here the wheel turns beside the form until the button is inside the window or
     * stops moving (the form's end; the list builds its rows as they come near, so one big
     * turn is not enough).
     */
    static Locator submit(Page page, EntityForm form) {
        Locator save = page.getByTestId(TestIds.formSave(form.code()));
        save.waitFor(ATTACHED);
        var at = page.getByTestId(TestIds.form(form.code())).boundingBox();
        var size = page.viewportSize();
        page.mouse().move(Math.min(at.x + at.width + 40, size.width - 30), size.height / 2.0);
        double last = Double.NaN;
        for (int i = 0; i < 30; i++) {
            var box = save.boundingBox();
            if (box == null || box.y + box.height <= size.height) break;
            if (box.y == last) {
                // stopped moving: the form's end, unless the last turn is not drawn yet; one more look
                FlutterUi.nextFrames(page);
                box = save.boundingBox();
                if (box == null || box.y == last || box.y + box.height <= size.height) break;
            }
            last = box.y;
            page.mouse().wheel(0, 800);
            FlutterUi.nextFrames(page); // Flutter draws the scrolled form in its next frames (TK6)
        }
        return save;
    }

    /** Clicks Submit and waits for the save to reach the backend; returns the response body. */
    static String save(Page page, EntityForm form) {
        Locator save = submit(page, form);
        return FlutterUi.waitForGraphQl(page, "SaveFormData", () -> FlutterUi.click(save));
    }

    /**
     * Clicks Submit when the check must refuse the save (validity.md VR7.3, like
     * {@link EntityForm#saveBlocked}): waits for the check call and fails if a save request follows.
     */
    static void saveBlocked(Page page, EntityForm form) {
        Locator save = submit(page, form);
        List<String> saves = new ArrayList<>();
        Consumer<Request> watch = r -> {
            String body = r.postData();
            if (r.url().endsWith("/graphql") && body != null && body.contains("SaveFormData")) saves.add(body);
        };
        page.onRequest(watch);
        try {
            FlutterUi.waitForGraphQl(page, "CheckDataForm", () -> FlutterUi.click(save));
            // a save would be sent where the check's answer arrives: seen after the frames that draw it (TK6)
            FlutterUi.nextFrames(page);
            FlutterUi.nextFrames(page);
            if (!saves.isEmpty()) throw new AssertionError(form.code() + ": saved although the check refused: " + saves);
        } finally {
            page.offRequest(watch);
        }
    }

    // ── CHECKBOX, TOGGLE ──────────────────────────────────────────────────

    private static Locator box(Locator field) {
        Locator box = field.locator("flt-semantics[role='checkbox'], flt-semantics[role='switch']").first();
        box.waitFor(ATTACHED);
        return box;
    }

    /** Whether a CHECKBOX or TOGGLE is ticked. */
    static boolean checked(Page page, EntityForm form, String element) {
        return "true".equals(box(shown(page, form, element)).getAttribute("aria-checked"));
    }

    /** The role of the field's box: checkbox for CHECKBOX, switch for TOGGLE. */
    static String boxRole(Page page, EntityForm form, String element) {
        return box(shown(page, form, element)).getAttribute("role");
    }

    /** Clicks a CHECKBOX or TOGGLE and waits until it shows the other state; returns the new state. */
    static boolean toggle(Page page, EntityForm form, String element) {
        Locator box = box(shown(page, form, element));
        String before = box.getAttribute("aria-checked");
        FlutterUi.click(box);
        page.waitForCondition(() -> !before.equals(box.getAttribute("aria-checked")));
        return "true".equals(box.getAttribute("aria-checked"));
    }

    // ── SLIDER ────────────────────────────────────────────────────────────

    /** Flutter's slider: the track starts and ends this far inside the input (the thumb's overlay). */
    private static final double SLIDER_INSET = 24;

    private static final Pattern SLIDER_LABEL = Pattern.compile(":\\s*(-?\\d+)\\s*$");

    /** The value a SLIDER shows in its label ("workload: 25" gives 25). */
    static int sliderValue(Page page, EntityForm form, String element) {
        Locator group = shown(page, form, element).locator("flt-semantics[role='group']").first();
        group.waitFor(ATTACHED);
        String label = group.getAttribute("aria-label");
        Matcher m = SLIDER_LABEL.matcher(label == null ? "" : label);
        if (!m.find()) throw new AssertionError(element + ": no value in the slider's label '" + label + "'");
        return Integer.parseInt(m.group(1));
    }

    /**
     * Clicks a SLIDER's track at {@code percent} of its length (slider 0-100: the value
     * {@code percent}) and waits until the label shows the new value; returns it.
     */
    static int slideTo(Page page, EntityForm form, String element, int percent) {
        Locator input = shown(page, form, element).locator("input[type='range']").first();
        input.waitFor(ATTACHED);
        var box = input.boundingBox();
        double x = box.x + SLIDER_INSET + (box.width - 2 * SLIDER_INSET) * percent / 100.0;
        page.mouse().click(x, box.y + box.height / 2);
        page.waitForCondition(() -> sliderValue(page, form, element) == percent);
        FlutterUi.watchPause(page);
        return sliderValue(page, form, element);
    }

    // ── RATING ────────────────────────────────────────────────────────────

    /** The star buttons of a RATING. */
    static Locator stars(Page page, EntityForm form, String element) {
        Locator stars = shown(page, form, element).locator("flt-semantics[role='button']");
        stars.first().waitFor(ATTACHED);
        return stars;
    }

    /** Clicks the {@code n}-th star of a RATING (1-based). */
    static void rate(Page page, EntityForm form, String element, int n) {
        FlutterUi.click(stars(page, form, element).nth(n - 1));
    }

    // ── DATE_PICKER, TIME_PICKER, DATE_TIME_PICKER ────────────────────────

    /**
     * The text a picker field shows: "yyyy-MM-dd", "HH:mm" or "yyyy-MM-dd HH:mm", "" when empty.
     * Read like any text field (Flutter fills the input's value only while it has the focus,
     * testing.md T4.3): a focus is no tap, so the dialog stays closed.
     */
    static String pickerText(Page page, EntityForm form, String element) {
        shown(page, form, element);
        return form.field(element).value();
    }

    private static Locator dialog(Page page) {
        return page.locator("flt-semantics[role='dialog']");
    }

    private static Locator dialogButton(Page page, String name) {
        return dialog(page).last().getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName(name).setExact(true));
    }

    /** Taps a picker field: its dialog opens. */
    static void openPicker(Page page, EntityForm form, String element) {
        Locator input = shown(page, form, element).locator("input").first();
        FlutterUi.click(input);
        dialog(page).first().waitFor(ATTACHED);
        FlutterUi.nextFrames(page);
    }

    /** In an open calendar: taps the day {@code day} of the month it shows. */
    static void tapDay(Page page, int day) {
        Locator button = dialog(page).last().locator("flt-semantics[role='button']")
                .filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*" + day + ", ")));
        button.first().waitFor(ATTACHED);
        FlutterUi.click(button.first());
    }

    /** Clicks OK in the open dialog. */
    static void ok(Page page) {
        Locator ok = dialogButton(page, "OK");
        ok.waitFor(ATTACHED);
        FlutterUi.click(ok);
    }

    /** Waits until no dialog is open. */
    static void dialogClosed(Page page) {
        page.waitForCondition(() -> dialog(page).count() == 0);
        FlutterUi.nextFrames(page);
    }

    /** DATE_PICKER: picks the day {@code day} of the month the calendar opens on (the field's date). */
    static void pickDay(Page page, EntityForm form, String element, int day) {
        openPicker(page, form, element);
        tapDay(page, day);
        dialogClosed(page);
    }

    /**
     * In an open time dialog: switches to its text mode, types hour and minute and, when the
     * dialog has AM/PM (a 12-hour locale), picks the half of the day; then OK. The text mode
     * shows hour and minute as two boxes in a fixed layout that are not in the semantics tree:
     * they are clicked at their place inside the dialog's picker (280 x 216 px).
     */
    static void enterTime(Page page, int hour, int minute) {
        Locator textMode = dialogButton(page, "Switch to text input mode");
        textMode.waitFor(ATTACHED);
        FlutterUi.click(textMode);
        dialogButton(page, "Switch to dial picker mode").waitFor(ATTACHED);
        FlutterUi.nextFrames(page);
        Locator am = dialog(page).last().getByRole(AriaRole.RADIO,
                new Locator.GetByRoleOptions().setName("AM").setExact(true));
        boolean twelveHours = am.count() > 0;
        int shownHour = twelveHours ? (hour % 12 == 0 ? 12 : hour % 12) : hour;
        var picker = dialog(page).last().locator("flt-semantics[role='group']").first().boundingBox();
        typeAt(page, picker.x + 48, picker.y + 72, String.valueOf(shownHour));
        typeAt(page, picker.x + 168, picker.y + 72, String.format("%02d", minute));
        if (twelveHours) {
            FlutterUi.click(dialog(page).last().getByRole(AriaRole.RADIO,
                    new Locator.GetByRoleOptions().setName(hour < 12 ? "AM" : "PM").setExact(true)));
        }
        ok(page);
    }

    private static void typeAt(Page page, double x, double y, String text) {
        // wait until the focus is in another text box than before, then for the frames in which
        // Flutter starts editing it (TK6; the testkit's Field.typeAt does the same)
        page.evaluate("() => { window.__tkFocusBefore = document.activeElement; }");
        page.mouse().click(x, y);
        try {
            page.waitForFunction("() => { const a = document.activeElement;"
                    + " return !!a && (a.tagName === 'INPUT' || a.tagName === 'TEXTAREA') && a !== window.__tkFocusBefore; }",
                    null, new Page.WaitForFunctionOptions().setTimeout(2000));
        } catch (com.microsoft.playwright.TimeoutError ignored) {
            // the check of the time shown reports a miss
        }
        FlutterUi.nextFrames(page);
        FlutterUi.replaceText(page, text);
    }

    /** TIME_PICKER: sets the time through its dialog. */
    static void pickTime(Page page, EntityForm form, String element, int hour, int minute) {
        openPicker(page, form, element);
        enterTime(page, hour, minute);
        dialogClosed(page);
    }

    /** DATE_TIME_PICKER: the day of the month the calendar opens on (OK), then the time. */
    static void pickDayAndTime(Page page, EntityForm form, String element, int day, int hour, int minute) {
        openPicker(page, form, element);
        tapDay(page, day);
        ok(page);
        // the time dialog follows the date dialog
        dialogButton(page, "Switch to text input mode").waitFor(ATTACHED);
        enterTime(page, hour, minute);
        dialogClosed(page);
    }

    /** Clicks a picker's clear button (✕, shown while the field holds a value). */
    static void clearPicker(Page page, EntityForm form, String element) {
        Locator clear = shown(page, form, element).locator("flt-semantics[role='button']").first();
        clear.waitFor(ATTACHED);
        FlutterUi.click(clear);
        page.waitForCondition(() -> pickerText(page, form, element).isEmpty());
    }
}
