package com.analytics.datasource.ingest;

import com.analytics.datasource.source.DataSource.FileFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UploadInspectorTest {

    @TempDir
    Path dir;

    @Test
    void formatComesFromTheExtension() {
        assertThat(UploadInspector.formatFromName("Sales 2026.CSV")).isEqualTo(FileFormat.CSV);
        assertThat(UploadInspector.formatFromName("report.xlsx")).isEqualTo(FileFormat.EXCEL);
        assertThat(UploadInspector.formatFromName("old.xls")).isEqualTo(FileFormat.EXCEL);
        assertThat(UploadInspector.formatFromName("events.ndjson")).isEqualTo(FileFormat.JSON);
        assertThat(UploadInspector.formatFromName("report.docx")).isEqualTo(FileFormat.DOCX);
        assertThat(UploadInspector.formatFromName("README.md")).isEqualTo(FileFormat.MARKDOWN);
        assertThat(UploadInspector.formatFromName("export.txt")).isEqualTo(FileFormat.TEXT);
        assertThat(UploadInspector.formatFromName("export.tsv")).isEqualTo(FileFormat.TEXT);
        assertThatThrownBy(() -> UploadInspector.formatFromName("old.doc")).hasMessageContaining("Save the document as .docx");
        assertThatThrownBy(() -> UploadInspector.formatFromName("virus.exe")).isInstanceOf(IngestionException.class);
        assertThatThrownBy(() -> UploadInspector.formatFromName("noextension")).isInstanceOf(IngestionException.class);
    }

    @Test
    void contentMustMatchTheExtension() throws Exception {
        Path csvPretendingToBeExcel = Files.writeString(dir.resolve("a.xlsx"), "a,b\n1,2\n");
        assertThatThrownBy(() -> UploadInspector.verifyContent(csvPretendingToBeExcel, "a.xlsx"))
                .isInstanceOf(IngestionException.class);

        Path binaryAsCsv = Files.write(dir.resolve("b.csv"), new byte[]{'M', 'Z', 0, 0, 1});
        assertThatThrownBy(() -> UploadInspector.verifyContent(binaryAsCsv, "b.csv"))
                .isInstanceOf(IngestionException.class);

        Path notJson = Files.writeString(dir.resolve("c.json"), "hello");
        assertThatThrownBy(() -> UploadInspector.verifyContent(notJson, "c.json"))
                .isInstanceOf(IngestionException.class);

        Path json = Files.writeString(dir.resolve("d.json"), "\uFEFF  [ {\"a\": 1} ]");
        assertThatCode(() -> UploadInspector.verifyContent(json, "d.json")).doesNotThrowAnyException();

        Path textAsWord = Files.writeString(dir.resolve("f.docx"), "not a word file");
        assertThatThrownBy(() -> UploadInspector.verifyContent(textAsWord, "f.docx")).isInstanceOf(IngestionException.class);

        Path empty = Files.writeString(dir.resolve("e.csv"), "");
        assertThatThrownBy(() -> UploadInspector.verifyContent(empty, "e.csv")).hasMessage("The file is empty.");
    }

    @Test
    void filenamesCannotCarryPathsOrControlCharacters() {
        assertThat(UploadInspector.cleanFilename("../../etc/passwd")).isEqualTo("passwd");
        assertThat(UploadInspector.cleanFilename("C:\\Users\\me\\sales.csv")).isEqualTo("sales.csv");
        assertThat(UploadInspector.cleanFilename("bad\u0000name\n.csv")).isEqualTo("badname.csv");
        assertThat(UploadInspector.baseName("Quarterly Report.xlsx")).isEqualTo("Quarterly Report");
    }
}
