package sciens.cyrodracs.appconfig;

import demo.model.Contact;
import demo.model.Employment;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.appconfig.service.AppConfigChangeService;
import sciens.cyrodracs.appconfig.service.AppConfigMutationService;
import sciens.cyrodracs.appconfig.service.DataFormPersistenceService;
import sciens.cyrodracs.appconfig.service.DataFormSaveService;
import sciens.cyrodracs.appconfig.web.AddNodeRequest;
import sciens.cyrodracs.appconfig.web.ChildValue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Editability (F1) on the demo (playground phase D7b, moved from photracs):
 * the test-only form tFields on employments (src/test/resources/test-config.sql,
 * id 100000): tTitle (100040, jobTitle), the locked dotted tEmployerFounded
 * (employer.foundedYear) and tEmployerWebsite (employer.website), a dotted
 * binding that is editable on purpose and writes through to the employer.
 * Seed (dump header): employment 1 works for 9 Donau Software. Rows built at
 * runtime have codes starting with {@code f1} and are deleted afterwards;
 * changed records are put back.
 */
@SpringBootTest
class EditabilityTest {

    static final long FORM = 100000L;
    static final long TITLE = 100040L;
    static final long EMPLOYMENT = 1L;
    static final long DONAU = 9L;

    @Autowired AppConfigStore store;
    @Autowired AppConfigChangeService changes;
    @Autowired AppConfigMutationService mutations;
    @Autowired AppConfigObjectRepository objects;
    @Autowired DataFormPersistenceService persistence;
    @Autowired DataFormSaveService saveService;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;

    private final List<Runnable> undo = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (int i = undo.size() - 1; i >= 0; i--) undo.get(i).run();
        undo.clear();
        store.reload();
    }

    private DataFormElement element(String code) {
        return store.getAppConfig().getDataForms().get("tFields").getElements().get(code);
    }

    private String website(long contact) {
        return tx.execute(s -> entityManager.find(Contact.class, contact).getWebsite());
    }

    @Test
    void storedEditableRowsKeepTheFormerBehaviour() {
        assertTrue(element("tTitle").isEditable());
        assertFalse(element("tEmployerFounded").isEditable(), "dotted bindings stay read-only");
        assertFalse(element("tEmployerFounded").canWrite());
        assertTrue(element("tEmployerWebsite").isEditable(), "unless the row says otherwise");
        assertTrue(store.getAppConfig().getDataForms().get("contactForm").getElements().get("email").isEditable());
    }

    @Test
    void aNewElementStartsAsNotEditable() {
        changes.apply(() -> mutations.addNode(new AddNodeRequest(FORM, "DataFormElement", "f1New", null)));
        undo.add(() -> changes.apply(() -> objects.findAll().stream()
                .filter(o -> "f1New".equals(o.getCode())).forEach(o -> mutations.deleteNode(o.getId()))));
        DataFormElement created = element("f1New");
        assertNotNull(created.getEditableNodeId(), "the value is stored, not derived");
        assertFalse(created.isEditable());
    }

    @Test
    void anEditableDottedFieldWritesThroughToTheRelatedRecord() {
        String before = website(DONAU);
        undo.add(() -> tx.executeWithoutResult(s -> entityManager.find(Contact.class, DONAU).setWebsite(before)));

        Map<String, Object> values = new LinkedHashMap<>();
        values.put("tEmployer", DONAU);
        values.put("tTitle", tx.execute(s -> entityManager.find(Employment.class, EMPLOYMENT).getJobTitle()));
        values.put("tEmployerWebsite", "https://f1.example.at");
        DataFormData data = new DataFormData();
        data.setDataFormCode("tFields");
        data.setEntityId(EMPLOYMENT);
        data.setValues(values);

        saveService.save(data);
        assertEquals("https://f1.example.at", website(DONAU));
    }

    @Test
    void anEditabilityRuleDecidesPerRecordAndDropsTheValue() {
        long root = store.getAppConfig().getId();
        changes.apply(() -> {
            mutations.addNode(new AddNodeRequest(root, "Expression", "f1NeverEditable", null));
            long id = objects.findAll().stream().filter(o -> "f1NeverEditable".equals(o.getCode()))
                    .findFirst().orElseThrow().getId();
            mutations.setChildValues(id, null, List.of(
                    new ChildValue("ExpressionType", null, "INJECTABLE_SNIPPET"),
                    new ChildValue("InjectableBaseClass", null, "BOOLEAN_VALUE"),
                    new ChildValue("ExpressionBody", "setResult(false);", null)));
            mutations.setChildValues(TITLE, null, List.of(
                    new ChildValue("EditabilityRule/EditabilityExpressionRef", "f1NeverEditable", null)));
        });
        undo.add(() -> changes.apply(() -> {
            mutations.setChildValues(TITLE, null, List.of(
                    new ChildValue("EditabilityRule/EditabilityExpressionRef", null, null)));
            objects.findAll().stream().filter(o -> "f1NeverEditable".equals(o.getCode()))
                    .forEach(o -> mutations.deleteNode(o.getId()));
        }));

        assertTrue(element("tTitle").canWrite(), "with a rule the check decides");
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("tTitle", "renamed by F1 test");
        DataFormData data = new DataFormData();
        data.setDataFormCode("tFields");
        data.setEntityId(EMPLOYMENT);
        data.setValues(values);
        persistence.checkBeforeSave(data);
        assertFalse(data.getValues().containsKey("tTitle"), "the rule said no: the value is dropped");
    }

    @Test
    void aFormWithoutEditableFieldGetsAHint() {
        changes.apply(() -> mutations.addNode(new AddNodeRequest(store.getAppConfig().getId(), "DataForm", "f1ShowOnly", null)));
        long form = objects.findAll().stream().filter(o -> "f1ShowOnly".equals(o.getCode())).findFirst().orElseThrow().getId();
        undo.add(() -> changes.apply(() -> mutations.deleteNode(form)));
        changes.apply(() -> mutations.addNode(new AddNodeRequest(form, "DataFormElement", "shown", null)));
        assertTrue(store.getIssues().stream().anyMatch(i -> i.code().equals("FORM_WITHOUT_EDITABLE_FIELD")
                && i.message().contains("f1ShowOnly")));
    }
}
