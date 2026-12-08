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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The saved-summary records: the key's one factory, the payload, the counts, the origin pairing and the save result. */
@Tag("unit")
class SavedDocumentSummaryRecordsUnitTest {
    private static final String SHA = DocumentSummaryKey.sha256Hex("FAKE lab report".getBytes(StandardCharsets.UTF_8));
    private static final String ID = "0f8fad5b-d9cb-469f-a165-70867728950e";

    private static ClinicalSummaryAgent agent(String identity) {
        return new SavedSummaryTestAgent(identity);
    }

    private static DocumentSummaryKey key() throws Exception {
        return DocumentSummaryKey.of(56, SHA, agent("ollama/fake-model@sha256:0123"), "fr").orElseThrow();
    }

    private static DraftPayload payload(String overview) {
        var json = ClinicalSummaryAgentProtocol.JSON.createObjectNode().put("overview", overview);
        json.putArray("points");
        return DraftPayload.of(new DocumentSummary(json));
    }

    @Test
    void shouldBuildTheSameKey_forTheSameDocumentAndPipeline() throws Exception {
        var key = key();
        assertThat(key).isEqualTo(key());
        assertThat(key.pipelineVersion()).isEqualTo("single-document-summary/" + ClinicalSummaryAgentProtocol.VERSION);
        assertThat(key.promptVersion()).matches("[0-9a-f]{64}");
        assertThat(key.noticeLanguage()).isEqualTo("fr");
        assertThat(key.sourceSha256()).isEqualTo(SHA);
    }

    @Test
    void shouldGiveADifferentKey_whenTheBytesOrTheModelDiffer() throws Exception {
        var other = DocumentSummaryKey.of(56, DocumentSummaryKey.sha256Hex("FAKE lab report v2".getBytes(StandardCharsets.UTF_8)),
                agent("ollama/fake-model@sha256:0123"), "fr").orElseThrow();
        var otherModel = DocumentSummaryKey.of(56, SHA, agent("ollama/fake-model@sha256:4567"), "fr").orElseThrow();
        var otherLanguage = DocumentSummaryKey.of(56, SHA, agent("ollama/fake-model@sha256:0123"), "es").orElseThrow();
        assertThat(otherLanguage).isNotEqualTo(key());
        assertThat(other).isNotEqualTo(key());
        assertThat(otherModel).isNotEqualTo(key());
    }

    @Test
    void shouldGiveNoKey_whenTheAgentCannotNameItsModel() throws Exception {
        assertThat(DocumentSummaryKey.of(56, SHA, agent(null), "en")).isEmpty();
        assertThat(DocumentSummaryKey.of(56, SHA, agent(" "), "en")).isEmpty();
        assertThat(DocumentSummaryKey.of(56, SHA, agent("m".repeat(256)), "en")).isEmpty();
    }

    @Test
    void shouldFallBackToEnglish_whenNoLanguageIsGiven() throws Exception {
        assertThat(DocumentSummaryKey.of(56, SHA, agent("m"), null).orElseThrow().noticeLanguage()).isEqualTo("en");
        assertThat(DocumentSummaryKey.of(56, SHA, agent("m"), "de").orElseThrow().noticeLanguage()).isEqualTo("en");
        assertThat(DocumentSummaryKey.of(56, SHA, agent("m"), "pt-BR").orElseThrow().noticeLanguage()).isEqualTo("pt-BR");
    }

    @Test
    void shouldRefuseAMalformedKey_forEachField() {
        String p = "b".repeat(64);
        assertThatThrownBy(() -> new DocumentSummaryKey(0, SHA, "v", p, "m", "en")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DocumentSummaryKey(1, SHA.toUpperCase(Locale.ROOT), "v", p, "m", "en"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DocumentSummaryKey(1, SHA, " ", p, "m", "en")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DocumentSummaryKey(1, SHA, "v", "short", "m", "en")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DocumentSummaryKey(1, SHA, "v", p, "", "en")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DocumentSummaryKey(1, SHA, "v", p, "m", "EN")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRoundTripASummary_throughItsPayload() {
        var payload = payload("FAKE overview");
        assertThat(payload.toSummary().overview()).isEqualTo("FAKE overview");
        assertThat(payload.toString()).doesNotContain("FAKE");
        assertThat(new DraftPayload(new String(payload.bytes(), StandardCharsets.UTF_8))).isEqualTo(payload);
    }

    @Test
    void shouldRefuseAPayload_thatIsNotASummaryObject() {
        assertThatThrownBy(() -> new DraftPayload("[1]")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DraftPayload("{" + " ".repeat(DraftPayload.MAX_BYTES) + "}"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DraftPayload("{\"overview\":1,\"points\":[]}").toSummary())
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DraftPayload("{not json").toSummary())
                .isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining("not json");
    }

    @Test
    void shouldKeepTraceCountsToNamesAndNumbers_forTheClearColumn() {
        var counts = new TraceCounts(Map.of("points_kept", 4, "left_out", 1));
        assertThat(counts.toJson()).isEqualTo("{\"left_out\":1,\"points_kept\":4}");
        assertThat(TraceCounts.fromJson(counts.toJson())).isEqualTo(counts);
        assertThat(TraceCounts.fromJson(null)).isEqualTo(TraceCounts.NONE);
        assertThatThrownBy(() -> new TraceCounts(Map.of("Patient Name", 1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TraceCounts(Map.of("kept", -1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TraceCounts.fromJson("{\"kept\":\"FAKE text\"}")).isInstanceOf(IllegalArgumentException.class);
        Map<String, Integer> many = new HashMap<>();
        for (int i = 0; i <= TraceCounts.MAX_NAMES; i++) many.put("n" + i, i);
        assertThatThrownBy(() -> new TraceCounts(many)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldEnforceTheOriginPairing_withTheRequestingProvider() {
        Origin.INTERACTIVE.checkRequestedBy("999998");
        Origin.SCHEDULED.checkRequestedBy(null);
        assertThatThrownBy(() -> Origin.INTERACTIVE.checkRequestedBy(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Origin.INTERACTIVE.checkRequestedBy(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Origin.SCHEDULED.checkRequestedBy("999998")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Origin.INTERACTIVE.checkRequestedBy("1234567")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldCarryARowExactly_forSavedAndExisting() throws Exception {
        var row = row(Optional.empty(), null, null);
        assertThat(DocumentSummarySaveResult.saved(row).summary()).contains(row);
        assertThat(DocumentSummarySaveResult.existing(row).outcome()).isEqualTo(DocumentSummarySaveResult.Outcome.EXISTING);
        assertThat(DocumentSummarySaveResult.refused(DocumentSummarySaveResult.Outcome.REFUSED_OPTED_OUT).summary()).isEmpty();
        assertThatThrownBy(() -> DocumentSummarySaveResult.refused(DocumentSummarySaveResult.Outcome.SAVED))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DocumentSummarySaveResult(DocumentSummarySaveResult.Outcome.REFUSED_DOCUMENT_CHANGED,
                Optional.of(row))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldShowTheReviewedText_onceApprovedAndNeverTheTextInToString() throws Exception {
        var draft = row(Optional.empty(), null, null);
        assertThat(draft.shown().toSummary().overview()).isEqualTo("FAKE draft");
        var approved = row(Optional.of(payload("FAKE reviewed")), "999998", Instant.parse("2026-12-03T12:00:00Z"));
        assertThat(approved.approved()).isTrue();
        assertThat(approved.shown().toSummary().overview()).isEqualTo("FAKE reviewed");
        assertThat(approved.toString()).doesNotContain("FAKE").contains(ID);
    }

    @Test
    void shouldRefuseAReviewedRow_withoutItsReviewerAndTime() {
        assertThatThrownBy(() -> row(Optional.of(payload("FAKE reviewed")), null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> row(Optional.empty(), "999998", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SavedDocumentSummary(ID, key(), 6002, Origin.SCHEDULED, "999998", payload("x"),
                Optional.empty(), null, null, TraceCounts.NONE, Instant.EPOCH, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    private static SavedDocumentSummary row(Optional<DraftPayload> reviewed, String reviewedBy, Instant reviewedAt) throws Exception {
        return new SavedDocumentSummary(ID, key(), 6002, Origin.INTERACTIVE, "999998", payload("FAKE draft"), reviewed,
                reviewedBy, reviewedAt, TraceCounts.NONE, Instant.parse("2026-12-03T11:00:00Z"), 0);
    }
}
