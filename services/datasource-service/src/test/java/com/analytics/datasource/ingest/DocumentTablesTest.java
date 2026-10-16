package com.analytics.datasource.ingest;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentTablesTest {

    @Test
    void markdownRowsSplitOnUnescapedPipesAndLoseSimpleFormatting() {
        assertThat(DocumentTables.splitRow("| a | b \\| c | `code` | **bold** |"))
                .containsExactly("a", "b | c", "code", "bold");
        assertThat(DocumentTables.splitRow("a|b")).containsExactly("a", "b");
        assertThat(DocumentTables.splitRow("| x |  |")).containsExactly("x", "");
    }
}
