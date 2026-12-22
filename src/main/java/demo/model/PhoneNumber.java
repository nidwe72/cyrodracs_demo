package demo.model;

import jakarta.persistence.*;

/** A phone number of a contact (model v5, 1.1). */
@Entity
@Table(name = "PHONE_NUMBER")
public class PhoneNumber {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The contact the number belongs to (parent). */
    @ManyToOne
    @JoinColumn(name = "contact_id")
    private Contact contact;

    @Enumerated(EnumType.STRING)
    @Column(name = "type")
    private PhoneType type;

    /** Its country; the form shows {@code country.callingCode} read-only. */
    @ManyToOne
    @JoinColumn(name = "country_id")
    private Country country;

    @Column(name = "number")
    private String number;

    @Column(name = "preferred")
    private Boolean preferred;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Contact getContact() { return contact; }
    public void setContact(Contact contact) { this.contact = contact; }

    public PhoneType getType() { return type; }
    public void setType(PhoneType type) { this.type = type; }

    public Country getCountry() { return country; }
    public void setCountry(Country country) { this.country = country; }

    public String getNumber() { return number; }
    public void setNumber(String number) { this.number = number; }

    public Boolean getPreferred() { return preferred; }
    public void setPreferred(Boolean preferred) { this.preferred = preferred; }
}
