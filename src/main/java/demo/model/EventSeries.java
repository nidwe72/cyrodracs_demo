package demo.model;

import jakarta.persistence.*;

/**
 * Something an organisation runs again and again, such as its "Summer party"
 * (model v5, 1.1). Unique (organiser, name); both columns carry explicit names
 * so the framework's save check sees the constraint (model v5 1.3, gap 18).
 */
@Entity
@Table(name = "EVENT_SERIES",
        uniqueConstraints = @UniqueConstraint(name = "uk_event_series_organiser_name",
                columnNames = {"organiser_id", "name"}))
public class EventSeries {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The organisation that runs the series (mandatory in the form). */
    @ManyToOne
    @JoinColumn(name = "organiser_id")
    private Contact organiser;

    /** Mandatory in the form. */
    @Column(name = "name")
    private String name;

    @Column(name = "description")
    private String description;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Contact getOrganiser() { return organiser; }
    public void setOrganiser(Contact organiser) { this.organiser = organiser; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}
