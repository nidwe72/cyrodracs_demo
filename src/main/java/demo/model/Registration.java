package demo.model;

import jakarta.persistence.*;
import sciens.cyrodracs.appconfig.value.LocalDateTimeConverter;

import java.time.LocalDateTime;

/**
 * A person signed up for an event (model v5, 1.1). Unique (event, attendee),
 * declared as a unique index (the framework's save check reads those too,
 * FB4; the database's index has the same name).
 * registeredAt is stored as ISO text with {@code T} and seconds (decision
 * QT = A, model v5 1.3).
 */
@Entity
@Table(name = "REGISTRATION",
        indexes = @Index(name = "uk_registration_event_attendee", columnList = "event_id, attendee_id",
                unique = true))
public class Registration {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The event (parent, mandatory in the form). */
    @ManyToOne
    @JoinColumn(name = "event_id")
    private Event event;

    /** A person (mandatory in the form). */
    @ManyToOne
    @JoinColumn(name = "attendee_id")
    private Contact attendee;

    @Convert(converter = LocalDateTimeConverter.class)
    @Column(name = "registered_at")
    private LocalDateTime registeredAt;

    @Column(name = "paid")
    private Boolean paid;

    /** 1-5 stars; empty = not rated yet. */
    @Column(name = "rating")
    private Integer rating;

    @Column(name = "comment")
    private String comment;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Event getEvent() { return event; }
    public void setEvent(Event event) { this.event = event; }

    public Contact getAttendee() { return attendee; }
    public void setAttendee(Contact attendee) { this.attendee = attendee; }

    public LocalDateTime getRegisteredAt() { return registeredAt; }
    public void setRegisteredAt(LocalDateTime registeredAt) { this.registeredAt = registeredAt; }

    public Boolean getPaid() { return paid; }
    public void setPaid(Boolean paid) { this.paid = paid; }

    public Integer getRating() { return rating; }
    public void setRating(Integer rating) { this.rating = rating; }

    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
}
