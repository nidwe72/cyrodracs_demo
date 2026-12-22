package sciens.cyrodracs.appconfig;

import demo.model.Contact;
import demo.model.PhoneNumber;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;
import sciens.cyrodracs.appconfig.service.DataFormSaveService;
import sciens.cyrodracs.appconfig.service.GridDataService;
import sciens.cyrodracs.appconfig.service.ViewDataService;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * No delete path removes a row that other rows still reference, and the
 * refusal names them (framework phase B; decided in framework round 20,
 * B1 = A). On the demo (playground phase D7e, moved from photracs; model v5
 * 2.5 and 6.1: list, grid, self-type, three referrer kinds, the "…" form).
 * Seed (dump header): 4 Alpine Hiking Association has the member 5 (partOf),
 * addresses 29, 30, phone 5, tag link 4, employments 24, 25 and series 3;
 * Austria (14) is referenced by 21 Address, 10 Contact and 15 PhoneNumber;
 * address 17 (Nordlicht, Hamburg) is the workplace of employment 6. New
 * records are deleted afterwards.
 */
@SpringBootTest
class DeleteGuardTest {

    @Autowired ViewDataService viewData;
    @Autowired GridDataService gridData;
    @Autowired DataFormSaveService saveService;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;

    private final List<Long> createdContacts = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        // whatever a failed test left behind
        tx.executeWithoutResult(s -> {
            for (Long id : createdContacts) {
                entityManager.createQuery("delete from PhoneNumber p where p.contact.id = :c")
                        .setParameter("c", id).executeUpdate();
                Contact c = entityManager.find(Contact.class, id);
                if (c != null) entityManager.remove(c);
            }
        });
    }

    private long count(String entity) {
        return tx.execute(s -> entityManager.createQuery("select count(x) from " + entity + " x", Long.class)
                .getSingleResult());
    }

    private boolean exists(Class<?> type, long id) {
        return Boolean.TRUE.equals(tx.execute(s -> entityManager.find(type, id) != null));
    }

    @Test
    void aReferencedContactIsRefusedInTheListAndTheMessageNamesTheReferrers() {
        // six referrer kinds, sorted by type name; Contact is the same type (partOf)
        long contactsBefore = count("Contact"), addressesBefore = count("Address");
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> viewData.delete("contacts", 4L));
        assertEquals("Cannot delete Contact 4: still referenced by 2 Address (29, 30), 1 Contact (5), "
                + "1 Contact2Tag (4), 2 Employment (24, 25), 1 EventSeries (3) and 1 PhoneNumber (5).",
                ex.getMessage());
        assertTrue(exists(Contact.class, 4L));
        assertEquals(contactsBefore, count("Contact"), "no member deleted");
        assertEquals(addressesBefore, count("Address"), "no address deleted");
    }

    @Test
    void manyReferrersAreCountedAndOnlyTheFirstIdsShown() {
        // Austria: three kinds of referrer, each more than five
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> viewData.delete("countries", 14L));
        assertEquals("Cannot delete Country 14: still referenced by 21 Address (1, 2, 3, 4, 5, …), "
                + "10 Contact (11, 12, 13, 14, 15, …) and 15 PhoneNumber (1, 2, 3, 4, 5, …).", ex.getMessage());
    }

    @Test
    void anAddressUsedAsWorkplaceIsRefusedInTheGrid() {
        long addressesBefore = count("Address"), employmentsBefore = count("Employment");
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> gridData.deleteGridEntity("contactForm", "addresses", 17L));
        assertEquals("Cannot delete Address 17: still referenced by 1 Employment (6).", ex.getMessage());
        assertEquals(addressesBefore, count("Address"));
        assertEquals(employmentsBefore, count("Employment"));
    }

    @Test
    void freeRowsAreDeletedOnBothPaths() {
        // a new organisation with one pending phone: the phone is free, then the organisation is
        PendingChild child = new PendingChild();
        child.setDataFormCode("phoneNumberForm");
        child.setSourceElementCode("phones");
        child.setValues(new LinkedHashMap<>(Map.of("type", "MOBILE", "number", "+43 1 234567")));
        DataFormData form = new DataFormData();
        form.setDataFormCode("contactForm");
        form.setValues(new LinkedHashMap<>(Map.of("kind", "ORGANISATION",
                "organisation", "D7e delete guard " + System.nanoTime())));
        form.setPendingChildren(new ArrayList<>(List.of(child)));
        Long contactId = saveService.save(form).getEntityId();
        assertNotNull(contactId);
        createdContacts.add(contactId);
        Long phoneId = tx.execute(s -> entityManager.createQuery(
                "select p.id from PhoneNumber p where p.contact.id = :c", Long.class)
                .setParameter("c", contactId).getSingleResult());

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> viewData.delete("contacts", contactId), "still referenced by its phone");
        assertEquals("Cannot delete Contact " + contactId + ": still referenced by 1 PhoneNumber ("
                + phoneId + ").", ex.getMessage());

        gridData.deleteGridEntity("contactForm", "phones", phoneId);
        assertFalse(exists(PhoneNumber.class, phoneId));
        viewData.delete("contacts", contactId);
        assertFalse(exists(Contact.class, contactId));
    }
}
