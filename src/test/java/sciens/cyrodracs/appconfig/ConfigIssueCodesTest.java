package sciens.cyrodracs.appconfig;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeRepository;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The five config issue codes no other test names (playground model v5
 * section 3 and 7, phase D6c): one broken row each, written straight into
 * the test database (as a hand edit or an old database would), then the
 * configuration is reloaded and must report the issue on that row without
 * failing; the row is deleted afterwards. Four codes do that; MISSING_TYPE
 * cannot be reached and its row stops the reload (pins FB11). The rows get ids from
 * {@link #FIRST_ID}, above the test-only configuration.
 */
@SpringBootTest
class ConfigIssueCodesTest {

    static final long FIRST_ID = 190000L;
    /** A type id no type row has. */
    static final long NO_TYPE = 999999L;

    @Autowired AppConfigStore store;
    @Autowired AppConfigTypeRepository types;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;

    @AfterEach
    void cleanUp() {
        tx.executeWithoutResult(s -> entityManager.createNativeQuery(
                "delete from app_config_object where id >= " + FIRST_ID).executeUpdate());
        store.reload();
        assertEquals(List.of(), issuesFrom(FIRST_ID), "the broken rows are gone");
    }

    @Test
    void orphanRow() {
        insert(FIRST_ID, "issueOrphan", null, FIRST_ID + 999, type("DataFormLabel"));
        assertIssue("WARNING ORPHAN_ROW " + FIRST_ID);
    }

    @Test
    void wrongParentType() {
        insert(FIRST_ID, "issueWrongParent", "INPUT_STRING", root(), type("DataFormElementType"));
        assertIssue("WARNING WRONG_PARENT_TYPE " + FIRST_ID);
    }

    @Test
    void severalRoots() {
        insert(FIRST_ID, "issueSecondRoot", null, null, type("AppConfig"));
        assertIssue("WARNING SEVERAL_ROOTS " + FIRST_ID);
        assertEquals(root(), store.getAppConfig().getId(), "the first root stays the configuration");
    }

    @Test
    void incompleteValidityRule() {
        Long element = store.getAppConfig().getDataForms().get("tValidity").getElements().get("tVCity").getId();
        assertNull(store.getAppConfig().getDataForms().get("tValidity").getElements().get("tVCity").getValidityRule(),
                "tVCity has no validity rule of its own");
        insert(FIRST_ID, "issueEmptyRule", null, element, type("ValidityRule"));
        assertIssue("WARNING INCOMPLETE_VALIDITY_RULE " + FIRST_ID);
    }

    /**
     * Pins framework bug FB11 (found in D6c): MISSING_TYPE cannot be reached from the database. The type's
     * code is NOT NULL, and a row whose type id names no type row stops the reload: the eager type reference
     * throws while the rows are read, before the tree builder can report the row. The live configuration
     * stays as it was; a backend started on such a database would not start. When FB11 is fixed, this test
     * should expect "WARNING MISSING_TYPE" on the row instead.
     */
    @Test
    void missingType_pinsFB11() {
        String before = store.getVersion();
        insert(FIRST_ID, "issueNoType", null, root(), NO_TYPE);
        RuntimeException e = assertThrows(RuntimeException.class, () -> store.reload());
        assertTrue(e.getMessage().contains("No row with the given identifier exists for entity "
                + "[sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity with id '" + NO_TYPE + "']"),
                e.getMessage());
        assertEquals(before, store.getVersion(), "the live configuration is unchanged");
    }

    private void assertIssue(String expected) {
        assertDoesNotThrow(() -> store.reload(), "a broken row never stops the configuration");
        assertNotNull(store.getAppConfig(), "the configuration is built");
        assertTrue(issuesFrom(FIRST_ID).contains(expected), expected + " in " + issuesFrom(FIRST_ID));
    }

    /** The issues on rows from {@code id} on, as "SEVERITY CODE nodeId". */
    private List<String> issuesFrom(long id) {
        return store.getIssues().stream().filter(i -> i.nodeId() != null && i.nodeId() >= id)
                .map(i -> i.severity() + " " + i.code() + " " + i.nodeId()).toList();
    }

    private Long root() {
        return store.getAppConfig().getId();
    }

    private long type(String code) {
        return types.findByCode(code).orElseThrow().getId();
    }

    private void insert(long id, String code, String enumValue, Long parent, long typeId) {
        tx.executeWithoutResult(s -> entityManager.createNativeQuery(
                        "insert into app_config_object (id, code, enum_value, parent_object_id, type_id) values (?, ?, ?, ?, ?)")
                .setParameter(1, id).setParameter(2, code).setParameter(3, enumValue).setParameter(4, parent)
                .setParameter(5, typeId).executeUpdate());
    }
}
