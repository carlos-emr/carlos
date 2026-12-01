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

import static io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryAgentProtocol.JSON;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The absence filter (report only), offline and with FAKE text: a sentence that says the document does not mention,
 * state or list something, in English or French, is flagged when none of its quotes states an absence; and never
 * flagged when a quote does ("No known allergies"). Each phrase is tested in both directions. Nothing calls a model.
 */
@Tag("unit")
class DocumentSummaryAbsenceUnitTest {

    /** An excerpt that says nothing about absence. */
    private static final List<String> PLAIN_EN = List.of("Seen in clinic today for review.");
    private static final List<String> PLAIN_FR = List.of("Vu en clinique aujourd'hui pour un suivi.");
    /** Excerpts that state an absence themselves. */
    private static final List<String> NEGATED_EN = List.of("No known allergies.");
    private static final List<String> NEGATED_FR = List.of("Aucune allergie connue.");

    private static void assertBothWays(String phrase, List<String> plain, List<String> negated) {
        assertThat(DocumentSummaryAbsence.isAbsenceSentence(phrase)).as(phrase).isTrue();
        // No line says it: a quote cannot show what a document leaves out, so it is flagged.
        assertThat(DocumentSummaryAbsence.absenceWithoutSource(phrase, plain)).as("without a source: " + phrase).isTrue();
        // A quote that states the absence is the document saying it: never flagged.
        assertThat(DocumentSummaryAbsence.absenceWithoutSource(phrase, negated)).as("with a source: " + phrase).isFalse();
    }

    @Test
    void shouldFlagTheEnglishPhrases_unlessAQuoteStatesTheAbsence() {
        assertBothWays("The document does not mention allergies.", PLAIN_EN, NEGATED_EN);
        assertBothWays("The letter does not state the dose.", PLAIN_EN, NEGATED_EN);
        assertBothWays("The report does not list any medications.", PLAIN_EN, NEGATED_EN);
        assertBothWays("The note doesn’t specify a follow-up date.", PLAIN_EN, NEGATED_EN);
        assertBothWays("There is no mention of follow-up.", PLAIN_EN, NEGATED_EN);
        assertBothWays("No mention of driving advice.", PLAIN_EN, NEGATED_EN);
        assertBothWays("Nothing is said about the dose.", PLAIN_EN, NEGATED_EN);
        assertBothWays("No information is given about the dose.", PLAIN_EN, NEGATED_EN);
        assertBothWays("The record is silent on allergies.", PLAIN_EN, NEGATED_EN);
        assertBothWays("The referral says nothing about driving.", PLAIN_EN, NEGATED_EN);
    }

    @Test
    void shouldFlagTheFrenchPhrases_unlessAQuoteStatesTheAbsence() {
        assertBothWays("Le document ne mentionne pas d’allergie.", PLAIN_FR, NEGATED_FR);
        assertBothWays("Le document ne précise pas la durée du traitement.", PLAIN_FR, NEGATED_FR);
        assertBothWays("La lettre n’indique pas la dose.", PLAIN_FR, NEGATED_FR);
        assertBothWays("Le rapport ne dit rien sur la conduite.", PLAIN_FR, NEGATED_FR);
        assertBothWays("Aucune mention de suivi.", PLAIN_FR, NEGATED_FR);
        assertBothWays("Aucune mention d’allergie.", PLAIN_FR, NEGATED_FR);
        assertBothWays("Pas de mention de la dose.", PLAIN_FR, NEGATED_FR);
        assertBothWays("Il n’est pas fait mention de la dose.", PLAIN_FR, NEGATED_FR);
        assertBothWays("La dose n’est pas précisée.", PLAIN_FR, NEGATED_FR);
    }

    @Test
    void shouldNotFlagAClinicalNegative_thatIsNotAboutTheDocumentBeingSilent() {
        for (String clinical : List.of("No known allergies.", "The patient does not smoke.", "She denies chest pain.",
                "Le patient ne fume pas.", "Aucune allergie connue.", "Pas de fièvre.", "There is no fever.",
                "No record of surgery.", "Metformin is continued.")) {
            assertThat(DocumentSummaryAbsence.isAbsenceSentence(clinical)).as(clinical).isFalse();
            assertThat(DocumentSummaryAbsence.absenceWithoutSource(clinical, PLAIN_EN)).as(clinical).isFalse();
        }
    }

    @Test
    void shouldNotFlagALanguageItDoesNotKnow() {
        assertThat(DocumentSummaryAbsence.isAbsenceSentence("Dokument nie wspomina o alergii.")).isFalse();
        assertThat(DocumentSummaryAbsence.isAbsenceSentence("El documento no menciona alergias.")).isFalse();
    }

    @Test
    void shouldNotFlag_whenAQuoteStatesANegativeInChartingShorthand() {
        // NKDA, NKA, WNL and RAS state a negative finding: a sourced negative is not a claim about silence.
        String statement = "The document does not mention allergies.";
        for (String quote : List.of("Allergies: NKDA", "NKA", "Exam WNL", "Examen: RAS", "RAS (rien à signaler)")) {
            assertThat(DocumentSummaryAbsence.absenceWithoutSource(statement, List.of(quote))).as(quote).isFalse();
        }
        assertThat(DocumentSummaryAbsence.absenceWithoutSource(statement, List.of("Review in two weeks."))).isTrue();
    }

    @Test
    void shouldNotFlag_whenOneOfSeveralQuotesStatesAnAbsence() {
        // One quote that states an absence is enough: the document does say something about absence.
        assertThat(DocumentSummaryAbsence.absenceWithoutSource("The document does not mention allergies.",
                List.of("Seen in clinic.", "No known allergies."))).isFalse();
        assertThat(DocumentSummaryAbsence.absenceWithoutSource("The document does not mention allergies.",
                List.of("Seen in clinic.", "Review in two weeks."))).isTrue();
    }

    @Test
    void shouldReportAnAbsenceSentenceWithNoSource_butNotRefuseTheSummary() throws Exception {
        String source = "Allergies: see chart. Seen in clinic. Review in two weeks.";
        try (LogCapture capture = LogCapture.forLogger(DocumentSummaryService.class)) {
            DocumentSummary result = new DocumentSummaryService(new StubAgent(
                    answer("Allergies are discussed in this clinic note.",
                            "The document does not mention allergies.", "Allergies: see chart."))).summarize(source);
            assertThat(result.points()).hasSize(1);
            var lines = capture.messages().stream().filter(message -> message.contains("rule hits")).toList();
            assertThat(lines).hasSize(1);
            assertThat(lines.get(0)).contains("absence_without_source=1");
            // Only the rule name and a count: never a word of the document or of the summary.
            assertThat(lines.get(0)).doesNotContain("allergies").doesNotContain("Allergies").doesNotContain("document does not");
        }
    }

    @Test
    void shouldReportNothing_whenTheQuoteStatesTheAbsence() throws Exception {
        String source = "Allergies: none. No known allergies. Seen in clinic.";
        try (LogCapture capture = LogCapture.forLogger(DocumentSummaryService.class)) {
            DocumentSummary result = new DocumentSummaryService(new StubAgent(
                    answer("Allergies are recorded in this clinic note.",
                            "The document does not mention any allergies.", "No known allergies."))).summarize(source);
            assertThat(result.points()).hasSize(1);
            assertThat(capture.messages()).noneMatch(message -> message.contains("absence_without_source"));
        }
    }

    private static ObjectNode answer(String overview, String text, String evidence) {
        ObjectNode output = JSON.createObjectNode().put("overview", overview);
        output.putArray("points").addObject().put("text", text).putArray("evidence").add(evidence);
        return output;
    }

    private static final class StubAgent implements ClinicalSummaryAgent {
        private final JsonNode output;
        private StubAgent(JsonNode output) { this.output = output; }
        public String displayName() { return "synthetic offline boundary"; }
        public JsonNode generate(JsonNode request) { return output.deepCopy(); }
    }
}
