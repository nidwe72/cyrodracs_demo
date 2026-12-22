package demo.model;

import jakarta.persistence.*;

/** A label for contacts, such as "VIP" or "Press" (model v5, 1.1). */
@Entity
@Table(name = "TAG")
public class Tag {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Unique (explicit column name, model v5 1.3). */
    @Column(name = "name", unique = true)
    private String name;

    @Column(name = "description")
    private String description;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}
