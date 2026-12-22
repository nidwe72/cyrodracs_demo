package demo.model;

/** How an {@link Event} is priced (model v5, 1.2): free, one price, or a range from price to maxPrice. */
public enum PriceKind {
    FREE,
    FIXED,
    RANGE
}
