package demo.model;

import jakarta.persistence.*;
import sciens.cyrodracs.appconfig.value.LocalDateConverter;
import sciens.cyrodracs.appconfig.value.LocalDateTimeConverter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * A person or an organisation; {@link #kind} says which (model v5, 1.1).
 * {@code birthDate} and {@code createdAt} came with framework 0.2.0 (its ISO
 * date converters, decision QT = A; phase D4a).
 */
@Entity
@Table(name = "CONTACT")
public class Contact {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false)
    private ContactKind kind = ContactKind.PERSON;

    /**
     * The display name, read-only and stored (decision QN = A): "Berger, Anna"
     * for a person, the organisation name for an organisation. Set before every
     * save ({@link #fillName()}); lists, search, sorting and the delete
     * confirmation need a stored attribute.
     */
    @Column(name = "name")
    private String name;

    /** Person only. */
    @Column(name = "first_name")
    private String firstName;

    /** Person only. */
    @Column(name = "last_name")
    private String lastName;

    /** Person only; not in the future (a rule of the form). ISO text {@code 1990-04-01}. */
    @Convert(converter = LocalDateConverter.class)
    @Column(name = "birth_date")
    private LocalDate birthDate;

    /** Person only. */
    @ManyToOne
    @JoinColumn(name = "nationality_id")
    private Country nationality;

    /** Organisation only. */
    @Column(name = "organisation_name")
    private String organisationName;

    /** Organisation only: the organisation this one belongs to; never itself or one of its own members. */
    @ManyToOne
    @JoinColumn(name = "part_of_id")
    private Contact partOf;

    /** Organisation only. */
    @Column(name = "founded_year")
    private Integer foundedYear;

    /** Organisation only. */
    @Column(name = "closed_year")
    private Integer closedYear;

    /** Organisation only. */
    @Column(name = "website")
    private String website;

    @Column(name = "email")
    private String email;

    @Column(name = "newsletter")
    private Boolean newsletter = false;

    @Column(name = "active")
    private Boolean active = true;

    @Column(name = "note", length = 2000)
    private String note;

    /**
     * When the contact was created: read-only, set once before the first save
     * ({@link #beforeFirstSave()}), whole seconds. ISO text {@code 2026-06-01T18:30:00}.
     */
    @Convert(converter = LocalDateTimeConverter.class)
    @Column(name = "created_at")
    private LocalDateTime createdAt;

    /** The stored display name from kind and name parts (decision QN = A), before every update. */
    @PreUpdate
    void fillName() {
        name = displayName();
    }

    /**
     * Before the first save: the display name, and createdAt cut to whole
     * seconds (a value already set is kept). JPA allows one callback per event
     * and class, so this one does both.
     */
    @PrePersist
    void beforeFirstSave() {
        fillName();
        if (createdAt == null) {
            createdAt = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        }
    }

    /** "Berger, Anna" for a person, the organisation name for an organisation; null when empty. */
    public String displayName() {
        if (kind == ContactKind.ORGANISATION) {
            return blankToNull(organisationName);
        }
        String last = blankToNull(lastName);
        String first = blankToNull(firstName);
        if (last != null && first != null) return last + ", " + first;
        return last != null ? last : first;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public ContactKind getKind() { return kind; }
    public void setKind(ContactKind kind) { this.kind = kind; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getFirstName() { return firstName; }
    public void setFirstName(String firstName) { this.firstName = firstName; }

    public String getLastName() { return lastName; }
    public void setLastName(String lastName) { this.lastName = lastName; }

    public LocalDate getBirthDate() { return birthDate; }
    public void setBirthDate(LocalDate birthDate) { this.birthDate = birthDate; }

    public Country getNationality() { return nationality; }
    public void setNationality(Country nationality) { this.nationality = nationality; }

    public String getOrganisationName() { return organisationName; }
    public void setOrganisationName(String organisationName) { this.organisationName = organisationName; }

    public Contact getPartOf() { return partOf; }
    public void setPartOf(Contact partOf) { this.partOf = partOf; }

    public Integer getFoundedYear() { return foundedYear; }
    public void setFoundedYear(Integer foundedYear) { this.foundedYear = foundedYear; }

    public Integer getClosedYear() { return closedYear; }
    public void setClosedYear(Integer closedYear) { this.closedYear = closedYear; }

    public String getWebsite() { return website; }
    public void setWebsite(String website) { this.website = website; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public Boolean getNewsletter() { return newsletter; }
    public void setNewsletter(Boolean newsletter) { this.newsletter = newsletter; }

    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
