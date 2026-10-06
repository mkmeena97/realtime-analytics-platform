package com.analytics.analyticsservice.query;

import java.util.List;

/**
 * A query ready to run: one statement that counts the matching items (rows, or groups for charts)
 * and one that returns the data, each with its bound values.
 *
 * @param width number of values in each returned row
 */
public record PreparedQuery(String countSql, List<Object> countParams, String dataSql, List<Object> dataParams,
                            int width) {
}
