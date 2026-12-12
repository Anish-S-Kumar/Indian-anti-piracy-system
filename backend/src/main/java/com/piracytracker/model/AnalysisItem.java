package com.piracytracker.model;

/** A grouped total (per movie or per state) with its share of the grand total. */
public record AnalysisItem(String name, int count, double percentage) {

    public static AnalysisItem of(String name, int count, int grandTotal) {
        double pct = grandTotal == 0 ? 0 : Math.round(count * 10000.0 / grandTotal) / 100.0;
        return new AnalysisItem(name, count, pct);
    }
}
