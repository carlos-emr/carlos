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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * MANUAL, model-free (M6): how many of the evidence quotes recorded on the clean development notes does
 * {@link DocumentSummaryExcerpt} find in the text PDFBox read from the FAKE corpus PDFs, by layout. Does nothing
 * unless {@code -Dcarlos.m6.manifest=<extraction manifest.json>}, {@code -Dcarlos.m6.plan=<corpus-plan.json>} and
 * {@code -Dcarlos.m6.records=<dev.jsonl>} are set; writes {@code -Dcarlos.m6.out} (default: the temp directory)
 * {@code excerpt-corpus.json} and prints a table. Counts only: FAKE data, no quote is printed.
 *
 * <p>Named {@code ...ManualRun}, not {@code ...Test}, so the normal Surefire run never selects it (CI refuses
 * unrouted skipped tests). Run it by name: {@code mvn test -Dtest=DocumentSummaryExcerptCorpusManualRun
 * -Dcarlos.m6.manifest=... -Dcarlos.m6.plan=... -Dcarlos.m6.records=...}.</p>
 */
@Tag("unit")
class DocumentSummaryExcerptCorpusManualRun {
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void shouldCountTheRecordedQuotesFoundInThePdfText_byLayout_whenTheInputsAreGiven() throws Exception {
        String manifest = System.getProperty("carlos.m6.manifest");
        String plan = System.getProperty("carlos.m6.plan");
        String records = System.getProperty("carlos.m6.records");
        assumeTrue(manifest != null && plan != null && records != null, "manual: set carlos.m6.manifest, plan and records");
        Map<String, String> textByName = new HashMap<>();
        for (JsonNode entry : JSON.readTree(Files.readString(Path.of(manifest), StandardCharsets.UTF_8)).get("entries")) {
            textByName.put(entry.get("name").asText(), entry.get("text").asText());
        }
        // (fixture, note index) -> the corpus names made from that note, and each name's layout
        Map<String, List<String>> namesByNote = new HashMap<>();
        Map<String, String> layoutByName = new HashMap<>();
        for (JsonNode row : JSON.readTree(Files.readString(Path.of(plan), StandardCharsets.UTF_8))) {
            String key = row.get("fixture").asText() + "#" + row.get("note_index").asInt();
            namesByNote.computeIfAbsent(key, k -> new java.util.ArrayList<>()).add(row.get("name").asText());
            layoutByName.put(row.get("name").asText(), row.get("layout").asText());
        }
        // layout -> {quotes, exact, helper, notFound}
        Map<String, int[]> counts = new TreeMap<>();
        for (String line : Files.readAllLines(Path.of(records), StandardCharsets.UTF_8)) {
            if (line.isBlank()) continue;
            JsonNode record = JSON.readTree(line);
            if (!record.path("accepted").asBoolean()) continue;
            String key = record.get("fixture").asText() + "#" + record.get("note_index").asInt();
            for (String name : namesByNote.getOrDefault(key, List.of())) {
                String text = textByName.get(name);
                if (text == null) continue;
                int[] c = counts.computeIfAbsent(layoutByName.get(name), k -> new int[4]);
                for (JsonNode point : record.get("output").get("points")) {
                    for (JsonNode evidence : point.get("evidence")) {
                        String quote = evidence.asText();
                        // The check trims nothing; a recorded quote ends in the note's own line break, which a model
                        // would not copy at the end of a point, so the trailing break is left off as the host does.
                        String excerpt = quote.stripTrailing();
                        if (excerpt.isEmpty()) continue;
                        c[0]++;
                        DocumentSummaryExcerpt.Place place = DocumentSummaryExcerpt.locate(text, excerpt);
                        if (place == null) c[3]++;
                        else if (place.lookedPast()) c[2]++;
                        else c[1]++;
                    }
                }
            }
        }
        StringBuilder table = new StringBuilder("| layout | quotes | exact | found by the helper | not found |\n|---|---:|---:|---:|---:|\n");
        var report = JSON.createObjectNode();
        counts.forEach((layout, c) -> {
            table.append(String.format("| %s | %d | %.1f%% | %.1f%% | %.1f%% |%n", layout, c[0], 100.0 * c[1] / c[0],
                    100.0 * c[2] / c[0], 100.0 * c[3] / c[0]));
            var node = report.putObject(layout);
            node.put("quotes", c[0]);
            node.put("exact", c[1]);
            node.put("helper", c[2]);
            node.put("not_found", c[3]);
        });
        Path out = Path.of(System.getProperty("carlos.m6.out", System.getProperty("java.io.tmpdir")));
        Files.createDirectories(out);
        Files.writeString(out.resolve("excerpt-corpus.json"), JSON.writerWithDefaultPrettyPrinter().writeValueAsString(report) + "\n");
        System.out.println("EXCERPT-CORPUS\n" + table);
    }
}
