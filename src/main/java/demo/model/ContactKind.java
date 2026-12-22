package demo.model;

/** Whether a {@link Contact} is a person or an organisation (model v5, 1.2). */
public enum ContactKind {
    /** A person: first and last name, nationality, employments. */
    PERSON,
    /** An organisation: name, founding year, members, employees. */
    ORGANISATION
}
