package com.fattorestreet.sec_api.model;

/**
 * Where one {@link Quarter} figure came from. Several XBRL concepts can fill one column (revenue,
 * for one, comes from any of five tags that don't all measure the same thing), and some figures
 * are derived rather than reported, so the number alone can't be audited.
 *
 * @param tag    the us-gaap concept the figure was reported under; for a derived figure, the
 *               concept of the figures it was derived from; {@code null} for a balance-sheet
 *               identity, which combines several concepts
 * @param method whether the figure was reported or derived, and how
 * @param accn   accession number of the filing the figure (or, when derived, the annual total it
 *               was derived from) came from; {@code null} when SEC did not supply one
 */
public record FieldSource(String tag, Method method, String accn) {

    public enum Method {
        /** Reported for this quarter in an SEC filing. */
        REPORTED,
        /** Annual total minus the other three quarters, all reported under {@code tag}. */
        ANNUAL_MINUS_QUARTERS,
        /** Solved from assets = liabilities + equity, using the other two figures. */
        BALANCE_SHEET_IDENTITY
    }

    public static FieldSource reported(String tag, String accn) {
        return new FieldSource(tag, Method.REPORTED, accn);
    }
}
