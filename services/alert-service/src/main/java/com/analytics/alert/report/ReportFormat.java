package com.analytics.alert.report;

import tools.jackson.databind.JsonNode;

import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.FieldPosition;
import java.text.NumberFormat;
import java.text.ParsePosition;
import java.util.Currency;
import java.util.Locale;

/**
 * Numbers and group labels written the way the app writes them, so a report reads like the
 * dashboard: "Mar 2026", "Q1 2026", "12.5K", "₹1,200.00", "25%".
 */
public final class ReportFormat {

    public static final String EMPTY_LABEL = "(empty)";
    private static final String[] MONTHS = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};
    private static final Locale LOCALE = Locale.ENGLISH;

    private ReportFormat() {
    }

    /** A group's label; dates follow the chart's bucket. */
    public static String label(JsonNode value, JsonNode dimension) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return EMPTY_LABEL;
        }
        String type = dimension == null ? "" : dimension.path("type").asString("");
        if (type.equals("BOOLEAN")) {
            return value.asBoolean() ? "Yes" : "No";
        }
        if (value.isNumber()) {
            return plain(value.asDouble());
        }
        String text = value.asString();
        if ((type.equals("DATE") || type.equals("TIMESTAMP")) && text.matches("^\\d{4}-\\d{2}-\\d{2}.*")) {
            int y = Integer.parseInt(text.substring(0, 4));
            int m = Integer.parseInt(text.substring(5, 7));
            int d = Integer.parseInt(text.substring(8, 10));
            return switch (dimension.path("granularity").asString("DAY")) {
                case "YEAR" -> String.valueOf(y);
                case "QUARTER" -> "Q" + ((m - 1) / 3 + 1) + " " + y;
                case "MONTH" -> MONTHS[m - 1] + " " + y;
                case "WEEK" -> "Week of " + d + " " + MONTHS[m - 1] + " " + y;
                default -> d + " " + MONTHS[m - 1] + " " + y;
            };
        }
        return text;
    }

    public static String plain(double value) {
        DecimalFormat format = new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(LOCALE));
        format.setRoundingMode(RoundingMode.HALF_UP);
        return format.format(value);
    }

    public static String compact(double value) {
        return compact(value, 10_000);
    }

    /** Short form from {@code from} upwards: 12.5K, 3.4M. */
    public static String compact(double value, double from) {
        double abs = Math.abs(value);
        if (abs < from) {
            return plain(value);
        }
        String[] units = {"K", "M", "B", "T"};
        double scaled = value;
        int unit = -1;
        while (Math.abs(scaled) >= 1000 && unit < units.length - 1) {
            scaled /= 1000;
            unit++;
        }
        DecimalFormat format = new DecimalFormat("0.#", DecimalFormatSymbols.getInstance(LOCALE));
        format.setRoundingMode(RoundingMode.HALF_UP);
        return format.format(scaled) + units[unit];
    }

    /**
     * A number written with a chart's display settings ({@code config.display}).
     *
     * @param axis the shorter form used on axis ticks
     */
    public static String number(Double value, JsonNode display, boolean axis) {
        if (value == null || value.isNaN()) {
            return "—";
        }
        String style = display == null ? "AUTO" : display.path("numberFormat").asString("AUTO");
        JsonNode decimalsNode = display == null ? null : display.get("decimals");
        Integer decimals = decimalsNode == null || !decimalsNode.isNumber() ? null : decimalsNode.asInt();
        switch (style) {
            case "COMPACT":
                return compact(value);
            case "PERCENT": {
                DecimalFormat format = fixed(decimals == null ? "0.#" : null, decimals);
                return format.format(value * 100) + "%";
            }
            case "CURRENCY": {
                String code = display.path("currency").asString("USD");
                String symbol;
                try {
                    symbol = Currency.getInstance(code).getSymbol(LOCALE);
                } catch (IllegalArgumentException e) {
                    symbol = code + " ";
                }
                String sign = value < 0 ? "-" : "";
                double abs = Math.abs(value);
                if (axis) {
                    return sign + symbol + compact(abs, 1000);
                }
                return sign + symbol + fixed(null, decimals == null ? 2 : decimals).format(abs);
            }
            case "NUMBER":
                return decimals == null ? plain(value) : fixed(null, decimals).format(value);
            default:
                if (decimals != null) {
                    return fixed(null, decimals).format(value);
                }
                return axis ? compact(value, 1000) : plain(value);
        }
    }

    private static DecimalFormat fixed(String pattern, Integer decimals) {
        String p = pattern != null ? pattern : decimals == null || decimals == 0 ? "#,##0" : "#,##0." + "0".repeat(decimals);
        DecimalFormat format = new DecimalFormat(p, DecimalFormatSymbols.getInstance(LOCALE));
        format.setRoundingMode(RoundingMode.HALF_UP);
        return format;
    }

    /** For chart axes: ticks written like the chart's values. */
    public static NumberFormat axisFormat(JsonNode display) {
        return new NumberFormat() {
            @Override
            public StringBuffer format(double number, StringBuffer toAppendTo, FieldPosition pos) {
                return toAppendTo.append(number(number, display, true));
            }

            @Override
            public StringBuffer format(long number, StringBuffer toAppendTo, FieldPosition pos) {
                return toAppendTo.append(number((double) number, display, true));
            }

            @Override
            public Number parse(String source, ParsePosition parsePosition) {
                return null;
            }
        };
    }
}
