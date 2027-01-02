// SPDX-FileCopyrightText: 2026 CARLOS Contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package io.github.carlos_emr.carlos.prescript.sig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Replay engineering observations independently of the clinical answer key. */
@Tag("unit")
@Tag("prescription")
class SigDesignAuditUnitTest {
    private static final Path GUIDE = Path.of("docs/rx");

    @Test
    void shouldMatchTheEngineeringAudit_forEveryReviewAndWorkedExample() throws IOException {
        Map<String, String[]> review = rows("sig-review-sheet.md");
        Map<String, String[]> audit = rows("sig-engineering-audit.md");
        assertThat(review).hasSize(56);
        assertThat(audit.keySet()).containsAll(review.keySet());
        Set<String> additional = new HashSet<>(audit.keySet());
        additional.removeAll(review.keySet());
        assertThat(additional).hasSize(55);
        audit.forEach((id, cells) -> {
            String[] input = review.getOrDefault(id, cells);
            String text = input[1].strip();
            ProductContext product = product(input[2].strip());
            assertThat(observed(SigParser.parse(text, product))).as("%s %s", id, text).isEqualTo(cells[4].strip());
        });
    }

    /** Only rows containing directions, excluding the source credit table on the review sheet. */
    private static Map<String, String[]> rows(String name) throws IOException {
        Map<String, String[]> rows = new LinkedHashMap<>();
        for (String line : Files.readAllLines(GUIDE.resolve(name))) {
            if (line.startsWith("## Source credits")) {
                break;
            }
            if (line.matches("^\\| [RA][0-9]{2} \\|.*")) {
                String[] cells = line.substring(1).split("\\|");
                assertThat(rows.put(cells[0].strip(), cells)).as(line).isNull();
            }
        }
        return rows;
    }

    static ProductContext product(String label) {
        return switch (label) {
            case "—" -> ProductContext.EMPTY;
            case "Eye drops" -> ProductContext.ofForm("OPHTHALMIC SOLUTION");
            case "Tablets" -> ProductContext.ofForm("TABLET");
            case "100 mg tablets" -> new ProductContext("TABLET", "100 mg", "mg", "", false, "");
            case "Insulin" -> ProductContext.ofForm("INJECTION");
            default -> throw new IllegalArgumentException(label);
        };
    }

    static String observed(ParsedSig sig) {
        SigAnswerTable.Answer fields = SigAnswerTable.Answer.of(sig);
        String timing = String.join(" ", fields.dose(), sig.route(), fields.frequency(), fields.length())
                .replaceAll(" +", " ").strip();
        String amount = (sig.atMost() ? "≤" : "") + fields.quantity() + sig.quantityUnit();
        String action = sig.action() == ParsedSig.Action.BLOCK ? "BLOCK " + sig.saveBlocker()
                : sig.action() == ParsedSig.Action.REVIEW ? "REVIEW " + fields.reasonCode() : "NONE";
        return (timing.isEmpty() ? "—" : timing) + " / " + amount + (sig.prn() ? " PRN" : "")
                + " / " + sig.use() + " / " + action;
    }
}
