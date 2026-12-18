/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.clinical.summary;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * MANUAL, model-free check of the real-PDF route for CARLOS (item 5 of the summary-lessons plan; written
 * before the numbers rule is allowed to act). It does nothing unless {@code -Dcarlos.realpdf.pdfs=<dir>} and
 * {@code -Dcarlos.realpdf.docs=<dir>} are set.
 *
 * <p>{@code pdfs} holds {@code FAKE-<id>.pdf} (made by myCarlos's {@code scripts/summary-evaluation/real-pdf/
 * make_fake_pdfs.py}); {@code docs} holds the harness documents {@code <id>.json} (clean text, facts and each
 * fact's {@code approved_statements}). For each PDF the test runs {@link ClinicalSummaryTextExtractor} (PDFBox,
 * as the service does), then asks the numbers check about every APPROVED statement against the clean text and
 * against the extracted text. An approved statement is a correct summary sentence, so any statement the check
 * would refuse on the extracted text but not on the clean text is a refusal that real PDF extraction caused.
 * Prints one line per document and writes the extracted text and a report to {@code
 * -Dcarlos.realpdf.out=<dir>} (default: the system temp directory). Counts and ids only: FAKE data, and the
 * rule's own message never carries the number.</p>
 *
 * <p>Named {@code ...ManualRun}, not {@code ...Test}, so the normal Surefire run never selects it (CI refuses
 * unrouted skipped tests). Run it by name: {@code mvn test -Dtest=DocumentSummaryRealPdfRouteManualRun
 * -Dcarlos.realpdf.pdfs=... -Dcarlos.realpdf.docs=...}.</p>
 */
@Tag("unit")
class DocumentSummaryRealPdfRouteManualRun {
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void shouldReportWhichApprovedStatementsTheNumbersCheckRefusesOnExtractedPdfText_notOnCleanText() throws Exception {
        String pdfs = System.getProperty("carlos.realpdf.pdfs");
        String docs = System.getProperty("carlos.realpdf.docs");
        assumeTrue(pdfs != null && docs != null, "manual: set carlos.realpdf.pdfs and carlos.realpdf.docs");
        Path out = Path.of(System.getProperty("carlos.realpdf.out", System.getProperty("java.io.tmpdir")));
        Files.createDirectories(out);
        List<String> report = new ArrayList<>();
        report.add("| document | extracted chars | complete | clean chars | approved statements | refused on clean | refused on PDF text | PDF-only refusals |");
        report.add("|---|---|---|---|---|---|---|---|");
        try (var files = Files.list(Path.of(pdfs))) {
            for (Path pdf : files.filter(p -> p.getFileName().toString().matches("FAKE-.*\\.pdf")).sorted().toList()) {
                String id = pdf.getFileName().toString().replaceFirst("^FAKE-", "").replaceFirst("\\.pdf$", "");
                JsonNode doc = JSON.readTree(Files.readString(Path.of(docs, id + ".json"), StandardCharsets.UTF_8));
                StringBuilder clean = new StringBuilder();
                for (JsonNode page : doc.get("pages")) clean.append(page.get("text").asText()).append('\n');
                ClinicalSummaryTextExtractor.Extract extract =
                        ClinicalSummaryTextExtractor.bytes(Files.readAllBytes(pdf), "application/pdf");
                Files.writeString(out.resolve(id + ".pdfbox.txt"), extract.text(), StandardCharsets.UTF_8);
                int total = 0, refusedClean = 0, refusedPdf = 0, pdfOnly = 0;
                List<String> only = new ArrayList<>();
                for (JsonNode fact : doc.get("facts")) {
                    for (JsonNode approved : fact.get("approved_statements")) {
                        total++;
                        boolean onClean = DocumentSummaryNumbers.firstUnsupported(approved.asText(), clean.toString()) != null;
                        boolean onPdf = DocumentSummaryNumbers.firstUnsupported(approved.asText(), extract.text()) != null;
                        if (onClean) refusedClean++;
                        if (onPdf) refusedPdf++;
                        if (onPdf && !onClean) {
                            pdfOnly++;
                            only.add(fact.get("id").asText());
                        }
                    }
                }
                report.add("| " + id + " | " + extract.text().length() + " | " + extract.complete() + " | " + clean.length() + " | "
                        + total + " | " + refusedClean + " | " + refusedPdf + " | " + pdfOnly + (only.isEmpty() ? "" : " (" + String.join(", ", only) + ")") + " |");
            }
        }
        Files.writeString(out.resolve("numbers-report.md"), String.join("\n", report) + "\n", StandardCharsets.UTF_8);
        System.out.println("REAL-PDF-ROUTE\n" + String.join("\n", report));
    }
}
