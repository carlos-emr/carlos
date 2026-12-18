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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Loses ONE bad point instead of the whole summary (the CARLOS summary-lessons plan, item 3; from myCarlos's
 * "General points" and "the document's own sentence" fallbacks). A refusal in CARLOS used to cost the whole
 * summary for one point whose quote the model got wrong; a clinician is better served by the rest, with the
 * loss said plainly. Nothing here calls a model, and nothing here invents a word: a point either stays, is
 * shown as the document's own words, or is left out.
 *
 * <ul>
 * <li><b>The quote is not in the document</b> (an evidence excerpt that is not an exact piece of the text, or
 * is repeated): the point cannot be tied to a line, so it is LEFT OUT and counted ({@code leftOut}). It is never
 * shown as the model's own claim.</li>
 * <li><b>The quote is real but the point does not follow from it</b> (no shared word with it, or it adds a
 * status word the quote does not state): the point is REPLACED by the document's own words in quotation marks
 * and carries the structured flag {@code "repaired": true}. The flag, not the wording, is what the screens
 * trust: only this class sets it (a model's point may hold nothing but {@code text} and {@code evidence}), so a
 * model that writes a quotation of its own is not shown as a repaired point. The review binding carries the flag
 * through a correction while the text is unchanged.</li>
 * <li><b>A repeated point</b> is dropped (not counted as lost: it is said already).</li>
 * </ul>
 *
 * What stays a refusal of the whole summary: a malformed answer (wrong fields, an evidence list of the wrong
 * shape, an over-long or blank text of any point, which is as malformed as a wrong field), a point that cites or
 * describes a line addressed to an AI, and anything wrong with the overview (checked, as before, by
 * {@link DocumentSummaryService#validate}). Those are not one point's fault. An overview that restates a point
 * that was left out is only counted ({@code overview_restates_left_out}), and the screen's notice says the
 * overview may still mention it: the overview was never tied to the document's lines.
 */
final class DocumentSummaryRepair {
    private DocumentSummaryRepair() {}

    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    /** Most points a summary may hold: the same as the schema. */
    private static final int MAX_POINTS = 50;
    /** Longest text of a point (the schema's). */
    private static final int MAX_TEXT = 2000;
    /** The quotation marks of a point shown as the document's own words (English; French with its spaces). */
    private static final String QUOTED_EN = "“";
    private static final String QUOTED_EN_END = "”";
    private static final String QUOTED_FR = "« ";
    private static final String QUOTED_FR_END = " »";

    /** What a repair did, for tests and the log: rule names with counts only. */
    record Result(ObjectNode output, Map<String, Integer> repairs) {}

    /**
     * Repairs {@code output} (what the model answered) against {@code source}. The result has the schema's
     * shape plus, when points were left out, an integer {@code leftOut}.
     *
     * @throws IllegalArgumentException for a malformed answer, and for a summary with no usable point left
     * @throws DocumentSummaryService.RuleRefusal for a point that cites or describes text addressed to an AI
     */
    static Result repair(JsonNode output, String source) {
        return repair(output, source, MAX_POINTS_LEFT_OUT);
    }

    /**
     * How many points may be left out before the whole summary is refused: NONE (Ben, 1 Dec 2026: any dropped
     * point refuses the summary, the strictest rule). A point that is repaired (shown as the document's own
     * words, or, in the gateway, given the passage that holds its number) is not dropped and does not count. The
     * left-out machinery stays (the count, the screen's notice, the overview report) so the limit can be raised
     * once it has been measured; a repeated point is not a lost one.
     */
    static final int MAX_POINTS_LEFT_OUT = 0;

    /** {@link #repair(JsonNode, String)} with an explicit limit on the points that may be left out (tests, and a raised limit). */
    static Result repair(JsonNode output, String source, int maxLeftOut) {
        ClinicalSummaryAgentProtocol.exactFields(output, Set.of("overview", "points"));
        JsonNode points = output.path("points");
        if (!points.isArray() || points.isEmpty() || points.size() > MAX_POINTS) {
            throw new IllegalArgumentException("Invalid document summary points");
        }
        String language = DocumentSummaryFidelityValidator.language(source);
        ObjectNode result = ClinicalSummaryAgentProtocol.JSON.createObjectNode();
        result.set("overview", output.get("overview"));
        ArrayNode kept = result.putArray("points");
        Map<String, Integer> repairs = new TreeMap<>();
        Set<String> seen = new HashSet<>();
        int leftOut = 0;
        List<String> leftOutTexts = new ArrayList<>();
        for (JsonNode point : points) {
            ClinicalSummaryAgentProtocol.exactFields(point, Set.of("text", "evidence"));
            String statement = text(point.path("text"));
            JsonNode evidence = point.path("evidence");
            if (!evidence.isArray() || evidence.isEmpty() || evidence.size() > 5) {
                throw new IllegalArgumentException("Invalid document evidence");
            }
            List<String> excerpts = new ArrayList<>();
            boolean tied = true;
            Set<String> cited = new HashSet<>();
            for (JsonNode item : evidence) {
                if (!item.isTextual() || item.asText().isBlank() || item.asText().length() > 800
                        || !DocumentSummaryExcerpt.isIn(source, item.asText()) || !cited.add(item.asText())) {
                    tied = false;
                    break;
                }
                excerpts.add(item.asText());
            }
            if (!tied) {
                leftOut++;
                leftOutTexts.add(statement);
                repairs.merge("evidence_not_found", 1, Integer::sum);
                continue;
            }
            // The serious failures are the same as ever, and are decided on what the model wrote.
            if (!DocumentSummaryInstructionResolver.isNotice(statement, source)) {
                if (DocumentSummaryFidelityValidator.evidenceInInjectedLine(excerpts, source)) {
                    throw new DocumentSummaryService.RuleRefusal("ai_addressed_text", "Summary point cites text addressed to an AI");
                }
                String command = DocumentSummaryFidelityValidator.injectedCommandWord(statement, source);
                if (command != null) {
                    throw new DocumentSummaryService.RuleRefusal("ai_addressed_text",
                            "Summary point describes text addressed to an AI: " + command);
                }
            }
            String joined = String.join(" ", excerpts);
            String shown = statement;
            boolean repaired = false;
            if (!sharesWord(statement, joined)) {
                shown = quoted(excerpts, language);
                repaired = true;
                repairs.merge("lexical_support", 1, Integer::sum);
            } else if (DocumentSummaryService.statusWordWithoutSupport(statement, joined) != null) {
                shown = quoted(excerpts, language);
                repaired = true;
                repairs.merge("status_word", 1, Integer::sum);
            }
            if (!seen.add(normalize(shown))) {
                repairs.merge("duplicate", 1, Integer::sum);
                continue;
            }
            ObjectNode entry = kept.addObject().put("text", shown);
            ArrayNode copy = entry.putArray("evidence");
            excerpts.forEach(copy::add);
            if (repaired) entry.put("repaired", true);
        }
        if (kept.isEmpty()) throw new IllegalArgumentException("No summary point could be tied to the document");
        // A dropped point refuses the whole summary (the rule name and nothing of the document in the message).
        if (leftOut > maxLeftOut) {
            throw new DocumentSummaryService.RuleRefusal("points_left_out",
                    "Summary points could not be tied to the document");
        }
        // REPORT ONLY: the overview is the model's own prose and was never tied to a line of the document, with or
        // without this change, so it is not refused (the screen's notice says it may still mention what was left
        // out); the count lets the rate be measured.
        if (leftOut > 0 && overviewRestatesAPointLeftOut(output.path("overview").asText(""), leftOutTexts, kept)) {
            repairs.merge("overview_restates_left_out", 1, Integer::sum);
        }
        if (leftOut > 0) result.put("leftOut", leftOut);
        return new Result(result, repairs);
    }

    /**
     * Whether the overview uses a word (four letters or more, or a number) that a left-out point has and no point
     * kept nor any of their quotes has: the overview would then carry the untied claim above the warning.
     */
    private static boolean overviewRestatesAPointLeftOut(String overview, List<String> leftOutTexts, ArrayNode kept) {
        Set<String> supported = new HashSet<>();
        for (JsonNode point : kept) {
            supported.addAll(words(point.path("text").asText()));
            point.path("evidence").forEach(excerpt -> supported.addAll(words(excerpt.asText())));
        }
        Set<String> untied = new HashSet<>();
        for (String text : leftOutTexts) untied.addAll(words(text));
        untied.removeAll(supported);
        Set<String> used = words(overview);
        used.retainAll(untied);
        return !used.isEmpty();
    }

    /** The document's own words as a point, in quotation marks and short enough for the schema; whole excerpts only. */
    static String quoted(List<String> excerpts, String language) {
        boolean french = "fr".equals(language);
        String open = french ? QUOTED_FR : QUOTED_EN;
        String close = french ? QUOTED_FR_END : QUOTED_EN_END;
        StringBuilder body = new StringBuilder();
        for (String excerpt : excerpts) {
            String piece = excerpt.strip();
            String candidate = body.length() == 0 ? piece : body + " … " + piece;
            if (open.length() + candidate.length() + close.length() > MAX_TEXT) break;
            body.setLength(0);
            body.append(candidate);
        }
        return open + body + close;
    }

    private static String text(JsonNode value) {
        if (!value.isTextual() || value.asText().isBlank() || value.asText().length() > MAX_TEXT
                || value.asText().indexOf('\r') >= 0) throw new IllegalArgumentException("Invalid summary text");
        return value.asText().strip();
    }

    // IMPROPER_UNICODE: text folding for comparing clinical wording, not a security or authorization decision
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "text folding for comparing clinical wording, not a security or authorization decision")
    private static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip();
    }

    private static boolean sharesWord(String left, String right) {
        Set<String> words = words(right);
        return words(left).stream().anyMatch(words::contains);
    }

    // IMPROPER_UNICODE: text folding for comparing clinical wording, not a security or authorization decision
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "text folding for comparing clinical wording, not a security or authorization decision")
    private static Set<String> words(String value) {
        Set<String> result = new HashSet<>();
        Matcher matcher = WORD.matcher(Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            String word = matcher.group();
            if (word.length() >= 4 || word.chars().allMatch(Character::isDigit)) result.add(word);
        }
        return result;
    }
}
