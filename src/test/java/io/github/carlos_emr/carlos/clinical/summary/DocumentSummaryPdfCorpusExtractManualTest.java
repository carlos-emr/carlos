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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * MANUAL, model-free: records what {@link ClinicalSummaryTextExtractor} (PDFBox, as the service uses it)
 * reads out of each FAKE corpus PDF (M6 of the AI pilot plan). Does nothing unless
 * {@code -Dcarlos.m6.pdfs=<dir of FAKE-*.pdf>} and {@code -Dcarlos.m6.out=<dir>} are set.
 *
 * <p>Writes {@code <out>/manifest.json}: {@code {"v":1,"extractor":...,"entries":[{name, pdf_sha256,
 * text_sha256, complete, reason, text}]}}. The gateway's loopback-only {@code --pdf-corpus} mode accepts a
 * source only if its text equals an entry's text exactly, so this file is the second allow-list: the text a
 * clinic PDF would reach the model as, from corpus PDFs made of committed synthetic notes only. FAKE data.</p>
 */
@Tag("unit")
class DocumentSummaryPdfCorpusExtractManualTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    @Test
    void shouldRecordTheExtractedTextOfEveryCorpusPdf_whenTheDirectoriesAreGiven() throws Exception {
        String pdfs = System.getProperty("carlos.m6.pdfs");
        String out = System.getProperty("carlos.m6.out");
        assumeTrue(pdfs != null && out != null, "manual: set carlos.m6.pdfs and carlos.m6.out");
        Path outDir = Path.of(out);
        Files.createDirectories(outDir);
        ObjectNode manifest = JSON.createObjectNode();
        manifest.put("v", 1);
        manifest.put("extractor", "ClinicalSummaryTextExtractor/PDFBox " + org.apache.pdfbox.util.Version.getVersion());
        ArrayNode entries = manifest.putArray("entries");
        try (var files = Files.list(Path.of(pdfs))) {
            for (Path pdf : files.filter(p -> p.getFileName().toString().matches("FAKE-.*\\.pdf")).sorted().toList()) {
                byte[] bytes = Files.readAllBytes(pdf);
                ClinicalSummaryTextExtractor.Extract extract = ClinicalSummaryTextExtractor.bytes(bytes, "application/pdf");
                ObjectNode entry = entries.addObject();
                entry.put("name", pdf.getFileName().toString().replaceFirst("^FAKE-", "").replaceFirst("\\.pdf$", ""));
                entry.put("pdf_sha256", sha256(bytes));
                entry.put("text_sha256", sha256(extract.text().getBytes(StandardCharsets.UTF_8)));
                entry.put("complete", extract.complete());
                entry.put("reason", extract.reason());
                entry.put("text", extract.text());
            }
        }
        Files.writeString(outDir.resolve("manifest.json"),
                JSON.writerWithDefaultPrettyPrinter().writeValueAsString(manifest) + "\n", StandardCharsets.UTF_8);
        System.out.println("PDF-CORPUS-EXTRACT entries=" + entries.size());
    }
}
