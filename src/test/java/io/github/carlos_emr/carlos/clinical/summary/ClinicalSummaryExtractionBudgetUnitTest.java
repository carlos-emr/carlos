/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import io.github.carlos_emr.CarlosProperties;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import static io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryTextExtractor.ExtractionBudget;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** What one chart overview may spend on reading stored documents (#3630 review F2). Synthetic text only. */
@Tag("unit")
class ClinicalSummaryExtractionBudgetUnitTest {
    @Test
    void shouldRefuseTheNextDocument_whenTheDocumentCountIsReached() {
        var budget = new ExtractionBudget(2, 1_000_000, Duration.ofMinutes(1));
        assertThat(budget.tryStart(10)).isTrue();
        assertThat(budget.tryStart(10)).isTrue();
        assertThat(budget.tryStart(10)).isFalse();
    }

    @Test
    void shouldRefuseADocument_whenItsBytesWouldPassTheLimitAndReserveNothing() {
        var budget = new ExtractionBudget(10, 100, Duration.ofMinutes(1));
        assertThat(budget.tryStart(60)).isTrue();
        assertThat(budget.tryStart(60)).isFalse();
        // The refused document reserved nothing, so a smaller one still fits.
        assertThat(budget.tryStart(40)).isTrue();
    }

    @Test
    void shouldRefuseEverything_whenTheTimeIsUsedUp() {
        var budget = new ExtractionBudget(10, 1_000_000, Duration.ZERO);
        assertThat(budget.timeLeft()).isFalse();
        assertThat(budget.tryStart(1)).isFalse();
    }

    @Test
    void shouldNotReadAnUnchangedFileAgain_whenItIsViewedASecondTime(@TempDir Path root) throws Exception {
        Path documents = Files.createDirectory(root.resolve("documents"));
        Path note = documents.resolve("budget-note.txt");
        Files.writeString(note, "Synthetic cached note.");
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documents.toString());
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            var first = new ExtractionBudget(1, 1_000_000, Duration.ofMinutes(1));
            assertThat(ClinicalSummaryTextExtractor.document("budget-note.txt", "text/plain", first).text())
                    .contains("Synthetic cached note.");
            // A budget with nothing left still gets the cached text: a repeat view costs a stat, not a read.
            var spent = new ExtractionBudget(0, 0, Duration.ofMinutes(1));
            assertThat(ClinicalSummaryTextExtractor.document("budget-note.txt", "text/plain", spent).text())
                    .contains("Synthetic cached note.");
            // A replaced file (another size) does not match the old entry, and the spent budget now refuses it.
            Files.writeString(note, "Synthetic cached note, replaced with a longer text.");
            var refused = ClinicalSummaryTextExtractor.document("budget-note.txt", "text/plain", spent);
            assertThat(refused.text()).isEmpty();
            assertThat(refused.reason()).isEqualTo(ClinicalSummaryTextExtractor.LIMIT_REASON);
        }
    }

    @Test
    void shouldRefuseALargeFileWithoutReadingItOrSpendingTheBudget(@TempDir Path root) throws Exception {
        Path documents = Files.createDirectory(root.resolve("documents"));
        Path large = documents.resolve("budget-large.txt");
        try (var out = Files.newOutputStream(large)) {
            out.write(new byte[9 * 1024 * 1024]);
        }
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documents.toString());
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            var budget = new ExtractionBudget(1, 1_000_000_000L, Duration.ofMinutes(1));
            var result = ClinicalSummaryTextExtractor.document("budget-large.txt", "text/plain", budget);
            assertThat(result.text()).isEmpty();
            assertThat(result.reason()).contains("size limit");
            // Nothing was reserved, so the one allowed document is still available.
            assertThat(budget.tryStart(1)).isTrue();
        }
    }

    @Test
    void shouldLeaveALongPdfUnread_whenItHasMorePagesThanTheOverviewReads(@TempDir Path root) throws Exception {
        Path documents = Files.createDirectory(root.resolve("documents"));
        try (var pdf = new PDDocument(); var output = new ByteArrayOutputStream()) {
            for (int page = 0; page < 151; page++) pdf.addPage(new PDPage());
            pdf.save(output);
            Files.write(documents.resolve("budget-long.pdf"), output.toByteArray());
        }
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documents.toString());
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            var result = ClinicalSummaryTextExtractor.document("budget-long.pdf", "application/pdf", ExtractionBudget.display());
            assertThat(result.text()).isEmpty();
            assertThat(result.complete()).isFalse();
            assertThat(result.reason()).contains("more pages than the overview reads");
        }
    }
}
