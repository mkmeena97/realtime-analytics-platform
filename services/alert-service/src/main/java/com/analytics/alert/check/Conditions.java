package com.analytics.alert.check;

import com.analytics.alert.rule.AlertRule.Condition;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/** Whether a value meets a rule's condition, and how to say so. Pure functions. */
public final class Conditions {

    private Conditions() {
    }

    /**
     * @param previous the value at the last check, for the percentage-change conditions (null: no
     *                 earlier value, so a change cannot be judged yet)
     */
    public static boolean met(Condition condition, double threshold, double value, Double previous) {
        return switch (condition) {
            case ABOVE -> value > threshold;
            case BELOW -> value < threshold;
            case EQUALS -> Math.abs(value - threshold) <= 1e-9 * Math.max(1, Math.abs(threshold));
            case INCREASES_BY -> change(value, previous) != null && change(value, previous) >= threshold;
            case DECREASES_BY -> change(value, previous) != null && -change(value, previous) >= threshold;
        };
    }

    /** Percentage change from the previous value, or null when there is none (or it was zero). */
    public static Double change(double value, Double previous) {
        if (previous == null || previous == 0) {
            return null;
        }
        return (value - previous) / Math.abs(previous) * 100;
    }

    /** "is 12,500, above your limit of 10,000" and so on. */
    public static String describe(Condition condition, double threshold, double value, Double previous) {
        return switch (condition) {
            case ABOVE -> "is " + number(value) + ", above your limit of " + number(threshold);
            case BELOW -> "is " + number(value) + ", below your limit of " + number(threshold);
            case EQUALS -> "is " + number(value) + ", the value you asked about";
            case INCREASES_BY -> "rose " + number(change(value, previous)) + "% to " + number(value)
                    + " (from " + number(previous) + ")";
            case DECREASES_BY -> "fell " + number(-change(value, previous)) + "% to " + number(value)
                    + " (from " + number(previous) + ")";
        };
    }

    /** Short wording of a condition for lists: "above 10,000", "rises by 20%". */
    public static String rule(Condition condition, double threshold) {
        return switch (condition) {
            case ABOVE -> "above " + number(threshold);
            case BELOW -> "below " + number(threshold);
            case EQUALS -> "equal to " + number(threshold);
            case INCREASES_BY -> "rises by " + number(threshold) + "% or more";
            case DECREASES_BY -> "falls by " + number(threshold) + "% or more";
        };
    }

    public static String number(Double value) {
        if (value == null) {
            return "—";
        }
        DecimalFormat format = new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.ENGLISH));
        return format.format(value);
    }
}
