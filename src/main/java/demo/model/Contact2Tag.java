package demo.model;

import jakarta.persistence.*;

/** One label on one contact; a link entity with a digit in its name (model v5, 1.1). */
@Entity
@Table(name = "CONTACT_2_TAG",
        uniqueConstraints = @UniqueConstraint(name = "uk_contact_2_tag_contact_tag",
                columnNames = {"contact_id", "tag_id"}))
public class Contact2Tag {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "contact_id")
    private Contact contact;

    @ManyToOne
    @JoinColumn(name = "tag_id")
    private Tag tag;

    @Column(name = "note")
    private String note;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Contact getContact() { return contact; }
    public void setContact(Contact contact) { this.contact = contact; }

    public Tag getTag() { return tag; }
    public void setTag(Tag tag) { this.tag = tag; }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
}
