/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.demographic.pageUtil.ReadHRMFile;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

/** A report that is already stored opens and exports up to 64 MiB, more than CARLOS accepts from HRM today. */
@Tag("unit")
@Tag("hrm")
@DisplayName("Size of stored HRM reports")
class HrmStoredReportSizeUnitTest {

    private static final int LIMIT = 64 * 1024 * 1024;

    @TempDir
    private Path documents;
    private MockedStatic<CarlosProperties> properties;

    @BeforeEach
    void setUp() {
        CarlosProperties configured = mock(CarlosProperties.class);
        when(configured.getProperty("DOCUMENT_DIR")).thenReturn(documents.toString());
        properties = mockStatic(CarlosProperties.class);
        properties.when(CarlosProperties::getInstance).thenReturn(configured);
    }

    @AfterEach
    void tearDown() {
        properties.close();
    }

    @Test
    void shouldReadTheWholeReport_whenItHasTheLargestSize() throws Exception {
        String fixture = Files.readString(Path.of("src/test/resources/hrm/conformance/fake-hrm-binary-pdf.xml"))
                .replaceAll("[^\\x00-\\x7F]", "-");
        int start = fixture.indexOf("<cdsd:Media>") + "<cdsd:Media>".length();
        int end = fixture.indexOf("</cdsd:Media>");
        int encoded = (LIMIT - fixture.length() + end - start) / 4 * 4;
        String padding = " ".repeat(LIMIT - fixture.length() + end - start - encoded);
        Path file = documents.resolve("largest.xml");
        String chunk = "A".repeat(64 * 1024);
        try (java.io.BufferedWriter writer = Files.newBufferedWriter(file, java.nio.charset.StandardCharsets.UTF_8)) {
            writer.write(fixture, 0, start);
            int remaining = encoded;
            while (remaining > 0) {
                int writeLen = Math.min(remaining, chunk.length());
                writer.write(chunk, 0, writeLen);
                remaining -= writeLen;
            }
            writer.write(fixture, end, fixture.length() - end);
            writer.write(padding);
        }
        assertThat(file).hasSize(LIMIT);

        HRMReport opened = HRMReportParser.parseReport(null, "largest.xml");
        assertThat(opened).isNotNull();
        assertThat(opened.getBinaryContent()).hasSize(encoded / 4 * 3);
        assertThat(HRMReportParser.isTooLarge("largest.xml")).isFalse();
        // Release the first parsed DOM and binary buffer before ReadHRMFile parses the 64 MiB file again.
        opened = null;

        ReadHRMFile exported = new ReadHRMFile(file.toString(), Files.createDirectory(documents.resolve("export")).toFile());
        assertThat(exported.isUnreadable()).isFalse();
        assertThat(exported.isTooLarge()).isFalse();
        assertThat(exported.getReportMediaFile(0)).hasSize(encoded / 4 * 3L);
    }

    @Test
    void shouldTellTooLargeFromUnreadable_whenAReportCannotBeOpened() throws Exception {
        try (var file = new RandomAccessFile(documents.resolve("huge.xml").toFile(), "rw")) {
            file.setLength(LIMIT + 1L);
        }
        Files.writeString(documents.resolve("damaged.xml"), "<OmdCds");

        assertThat(HRMReportParser.parseReport(null, "huge.xml")).isNull();
        assertThat(HRMReportParser.isTooLarge("huge.xml")).isTrue();
        assertThat(HRMReportParser.isTooLarge("/opt/earlier/server/huge.xml")).isTrue();
        for (String other : new String[] {"damaged.xml", "missing.xml", "../huge.xml", " ", null}) {
            assertThat(HRMReportParser.isTooLarge(other)).as("%s", other).isFalse();
        }
        assertThat(exportOf("huge.xml").isUnreadable()).isTrue();
        assertThat(exportOf("huge.xml").isTooLarge()).isTrue();
        assertThat(exportOf("damaged.xml").isUnreadable()).isTrue();
        assertThat(exportOf("damaged.xml").isTooLarge()).isFalse();
    }

    private ReadHRMFile exportOf(String file) throws IOException {
        return new ReadHRMFile(documents.resolve(file).toString());
    }
}
