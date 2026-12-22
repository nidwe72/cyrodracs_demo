package demo.model;

import jakarta.persistence.*;

/** A country with its ISO code and calling code (model v5, 1.1). */
@Entity
@Table(name = "COUNTRY")
public class Country {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** ISO 3166-1 alpha-2 code, e.g. {@code AT}; unique (explicit column name, model v5 1.3). */
    @Column(name = "code", unique = true)
    private String code;

    @Column(name = "name")
    private String name;

    /** International calling code, e.g. {@code +43}. */
    @Column(name = "calling_code")
    private String callingCode;

    @Column(name = "eu_member")
    private Boolean euMember;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getCallingCode() { return callingCode; }
    public void setCallingCode(String callingCode) { this.callingCode = callingCode; }

    public Boolean getEuMember() { return euMember; }
    public void setEuMember(Boolean euMember) { this.euMember = euMember; }
}
