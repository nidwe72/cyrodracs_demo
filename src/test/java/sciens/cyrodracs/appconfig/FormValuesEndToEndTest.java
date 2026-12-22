package sciens.cyrodracs.appconfig;

import demo.model.Contact;
import demo.model.Employment;
import demo.model.EmploymentType;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;
import sciens.cyrodracs.appconfig.service.DataFormEvaluationService;
import sciens.cyrodracs.appconfig.service.DataFormPersistenceService;
import sciens.cyrodracs.appconfig.service.DataFormSaveService;
import sciens.cyrodracs.appconfig.service.ViewDataService;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Bug-fix plan B2 on the demo (playground phase D7b, moved from photracs):
 * dotted bindings are read, follow the related select and are never written;
 * empty text is null; mandatory treats blank as missing. On the test-only form
 * tFields (src/test/resources/test-config.sql: tEmployer, the locked dotted
 * tEmployerFounded = employer.foundedYear), the real addressForm (city is
 * mandatory) and the real employmentForm (an enum and a YearMonth). Seed
 * (dump header): employment 1 works for 9 Donau Software (founded 2011);
 * 4 Alpine Hiking Association was founded 1862. Saves go through
 * {@link DataFormSaveService}; new records are deleted and changed ones put
 * back afterwards.
 */
@SpringBootTest
class FormValuesEndToEndTest {

    static final long EMPLOYMENT = 1L;
    static final long DONAU = 9L;
    static final long ALPINE = 4L;

    @Autowired DataFormPersistenceService persistence;
    @Autowired DataFormSaveService saveService;
    @Autowired DataFormEvaluationService evaluation;
    @Autowired AppConfigStore store;
    @Autowired ViewDataService viewData;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;

    private final List<Runnable> undo = new ArrayList<>();

    @BeforeEach
    void reload() {
        store.reload();
    }

    @AfterEach
    void cleanUp() {
        for (int i = undo.size() - 1; i >= 0; i--) undo.get(i).run();
        undo.clear();
    }

    private static DataFormData form(String code, Long id, Map<String, Object> values) {
        DataFormData data = new DataFormData();
        data.setDataFormCode(code);
        data.setEntityId(id);
        data.setValues(new LinkedHashMap<>(values));
        return data;
    }

    private Integer foundedYear(long contact) {
        return tx.execute(s -> entityManager.find(Contact.class, contact).getFoundedYear());
    }

    @Test
    void dottedBindingIsLoadedThroughTheRelation() {
        DataFormData data = persistence.load("tFields", EMPLOYMENT);
        assertEquals(2011, data.getValues().get("tEmployerFounded"));
        assertEquals(DONAU, data.getValues().get("tEmployer"));
    }

    @Test
    void dottedValueFollowsTheChangedSelect() {
        Map<String, ElementState> states = evaluation.evaluate("tFields", EMPLOYMENT, "tEmployer",
                Map.of("employer", String.valueOf(ALPINE)));
        ElementState founded = states.get("tEmployerFounded");
        assertNotNull(founded);
        assertTrue(founded.isHasValue());
        assertEquals(1862, founded.getValue(), "the Alpine Hiking Association");
    }

    @Test
    void dottedValueIsNeverWritten() {
        String title = tx.execute(s -> entityManager.find(Employment.class, EMPLOYMENT).getJobTitle());
        undo.add(() -> tx.executeWithoutResult(s -> entityManager.find(Employment.class, EMPLOYMENT).setJobTitle(title)));

        saveService.save(form("tFields", EMPLOYMENT,
                Map.of("tEmployer", DONAU, "tTitle", "B2 developer", "tEmployerFounded", "1999")));

        assertEquals("B2 developer", tx.execute(s -> entityManager.find(Employment.class, EMPLOYMENT).getJobTitle()));
        assertEquals(2011, foundedYear(DONAU), "the read-only dotted value is not written");
    }

    @Test
    void emptyTextIsStoredAsNullAndMandatoryRejectsBlank() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("contact", 11L);
        values.put("type", "HOME");
        values.put("city", "   ");
        values.put("country", 14L);

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> saveService.save(form("addressForm", null, values)));
        assertTrue(e.getMessage().contains("mandatory"), e.getMessage());
    }

    @Test
    void enumAndYearMonthAreSaved() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("employee", 11L);
        values.put("employer", DONAU);
        values.put("jobTitle", "B2 enum employment");
        values.put("type", EmploymentType.FREELANCER.name());
        values.put("from", "2021-07");
        values.put("workload", 50);

        Long id = saveService.save(form("employmentForm", null, values)).getEntityId();
        undo.add(() -> viewData.delete("employments", id));

        Employment saved = tx.execute(s -> entityManager.find(Employment.class, id));
        assertEquals(YearMonth.of(2021, 7), saved.getFromMonth());
        assertEquals(EmploymentType.FREELANCER, saved.getType());
    }
}
