package demo.model;

import jakarta.persistence.*;
import sciens.cyrodracs.appconfig.value.LocalDateConverter;
import sciens.cyrodracs.appconfig.value.LocalTimeConverter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * One edition of a series in one year, such as "Summer party · 2026" (model
 * v5, 1.1). Unique (series, year). The date and the times are stored as ISO
 * text through the framework's converters (decision QT = A, model v5 1.3);
 * price and maxPrice are stored as numbers and come back with their column's
 * scale, 12.50 (the framework's DecimalScaleIntegrator; gap 7 closed).
 */
@Entity
@Table(name = "EVENT",
        uniqueConstraints = @UniqueConstraint(name = "uk_event_series_year",
                columnNames = {"series_id", "year"}))
public class Event {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The series (parent, mandatory in the form). */
    @ManyToOne
    @JoinColumn(name = "series_id")
    private EventSeries series;

    /** The year of this edition, entered by the user (decision QY = B); mandatory in the form. */
    @Column(name = "year")
    private Integer year;

    /** Optional; must lie in {@link #year} (a rule of the form). */
    @Convert(converter = LocalDateConverter.class)
    @Column(name = "event_date")
    private LocalDate eventDate;

    @Convert(converter = LocalTimeConverter.class)
    @Column(name = "start_time")
    private LocalTime startTime;

    @Convert(converter = LocalTimeConverter.class)
    @Column(name = "end_time")
    private LocalTime endTime;

    /** Optional: an address of the series' organiser. */
    @ManyToOne
    @JoinColumn(name = "venue_id")
    private Address venue;

    @Column(name = "capacity")
    private Integer capacity;

    @Enumerated(EnumType.STRING)
    @Column(name = "price_kind")
    private PriceKind priceKind = PriceKind.FREE;

    @Column(name = "price")
    private BigDecimal price;

    @Column(name = "max_price")
    private BigDecimal maxPrice;

    @Column(name = "description")
    private String description;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public EventSeries getSeries() { return series; }
    public void setSeries(EventSeries series) { this.series = series; }

    public Integer getYear() { return year; }
    public void setYear(Integer year) { this.year = year; }

    public LocalDate getEventDate() { return eventDate; }
    public void setEventDate(LocalDate eventDate) { this.eventDate = eventDate; }

    public LocalTime getStartTime() { return startTime; }
    public void setStartTime(LocalTime startTime) { this.startTime = startTime; }

    public LocalTime getEndTime() { return endTime; }
    public void setEndTime(LocalTime endTime) { this.endTime = endTime; }

    public Address getVenue() { return venue; }
    public void setVenue(Address venue) { this.venue = venue; }

    public Integer getCapacity() { return capacity; }
    public void setCapacity(Integer capacity) { this.capacity = capacity; }

    public PriceKind getPriceKind() { return priceKind; }
    public void setPriceKind(PriceKind priceKind) { this.priceKind = priceKind; }

    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }

    public BigDecimal getMaxPrice() { return maxPrice; }
    public void setMaxPrice(BigDecimal maxPrice) { this.maxPrice = maxPrice; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}
