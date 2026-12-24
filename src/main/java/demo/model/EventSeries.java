package demo.model;

import jakarta.persistence.*;

/**
 * Something an organisation runs again and again, such as its "Summer party"
 * (model v5, 1.1). Unique (organiser, name). The two columns of the rule have
 * no explicit names: their default names (organiser_id, name) are the
 * physical ones, and the framework's save check maps them through the
 * metamodel (gap 18 closed).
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
    private Contact organiser;

    /** Mandatory in the form. */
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
