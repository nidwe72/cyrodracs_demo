package demo.model;

import jakarta.persistence.*;
import sciens.cyrodracs.appconfig.value.YearMonthConverter;

import java.time.YearMonth;

/** A person works or worked for an organisation (model v5, 1.1). */
@Entity
@Table(name = "EMPLOYMENT")
public class Employment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The person (a contact of kind PERSON). */
    @ManyToOne
    @JoinColumn(name = "employee_id")
    private Contact employee;

    /** The organisation (a contact of kind ORGANISATION). */
    @ManyToOne
    @JoinColumn(name = "employer_id")
    private Contact employer;

    /** One of the employer's addresses, or none. */
    @ManyToOne
    @JoinColumn(name = "workplace_id")
    private Address workplace;

    @Column(name = "job_title")
    private String jobTitle;

    @Enumerated(EnumType.STRING)
    @Column(name = "type")
    private EmploymentType type;

    /** First month, stored as ISO text {@code 2019-03} (framework YearMonthConverter). */
    @Convert(converter = YearMonthConverter.class)
    @Column(name = "from_month")
    private YearMonth fromMonth;

    @Convert(converter = YearMonthConverter.class)
    @Column(name = "to_month")
    private YearMonth toMonth;

    /** Share of a full-time job, 0 to 100 (a slider in the form). */
    @Column(name = "workload_percent")
    private Integer workloadPercent = 100;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Contact getEmployee() { return employee; }
    public void setEmployee(Contact employee) { this.employee = employee; }

    public Contact getEmployer() { return employer; }
    public void setEmployer(Contact employer) { this.employer = employer; }

    public Address getWorkplace() { return workplace; }
    public void setWorkplace(Address workplace) { this.workplace = workplace; }

    public String getJobTitle() { return jobTitle; }
    public void setJobTitle(String jobTitle) { this.jobTitle = jobTitle; }

    public EmploymentType getType() { return type; }
    public void setType(EmploymentType type) { this.type = type; }

    public YearMonth getFromMonth() { return fromMonth; }
    public void setFromMonth(YearMonth fromMonth) { this.fromMonth = fromMonth; }

    public YearMonth getToMonth() { return toMonth; }
    public void setToMonth(YearMonth toMonth) { this.toMonth = toMonth; }

    public Integer getWorkloadPercent() { return workloadPercent; }
    public void setWorkloadPercent(Integer workloadPercent) { this.workloadPercent = workloadPercent; }
}
