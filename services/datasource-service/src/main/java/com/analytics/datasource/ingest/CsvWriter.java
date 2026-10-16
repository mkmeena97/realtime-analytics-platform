package com.analytics.datasource.ingest;

import java.io.BufferedWriter;
import java.io.IOException;
import java.util.List;

/** Writes rows as RFC 4180 CSV: values are quoted only when needed, and quotes are doubled. */
final class CsvWriter {

    private CsvWriter() {
    }

    static void writeLine(BufferedWriter out, List<String> values) throws IOException {
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                out.write(',');
            }
            String v = values.get(i);
            if (v.indexOf(',') >= 0 || v.indexOf('"') >= 0 || v.indexOf('\n') >= 0 || v.indexOf('\r') >= 0) {
                out.write('"');
                out.write(v.replace("\"", "\"\""));
                out.write('"');
            } else {
                out.write(v);
            }
        }
        out.newLine();
    }
}
