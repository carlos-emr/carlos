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
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * An excerpt may not start or end in the middle of a word. The plain cases are shared with the Python gateway
 * ({@code tools/ai-clinical-summary-draft/tests/fixtures/excerpt-boundary-cases.json}, read by
 * {@code tests/test_excerpt_boundary.py}); the line-end and line-wrap readings only exist here. FAKE text only.
 */
@Tag("unit")
class DocumentSummaryExcerptBoundaryUnitTest {

    private static final Path FIXTURE =
            Path.of("tools/ai-clinical-summary-draft/tests/fixtures/excerpt-boundary-cases.json");

    @Test
    void shouldGiveTheSharedAnswer_forEverySharedCase() throws Exception {
        JsonNode fixture = JSON.readTree(Files.readString(FIXTURE));
        assertThat(fixture.path("long_token_length").asInt()).isEqualTo(DocumentSummaryExcerpt.LONG_TOKEN_EXEMPT_LENGTH);
        int checked = 0;
        for (JsonNode c : fixture.path("cases")) {
            assertThat(DocumentSummaryExcerpt.isIn(c.path("source").asText(), c.path("excerpt").asText()))
                    .as(c.path("name").asText()).isEqualTo(c.path("found").asBoolean());
            checked++;
        }
        assertThat(checked).isGreaterThan(20);
    }

    @Test
    void shouldRefuseAHalfWord_whereTheHyphenDroppedReadingEndsInTheMiddleOfAWord() {
        String source = "Follow-up: Family doctor, Dr. Casey Placehold-\ner, within 1 week.";
        assertThat(DocumentSummaryExcerpt.isIn(source, "Dr. Casey Placeholder, within")).isTrue();
        assertThat(DocumentSummaryExcerpt.isIn(source, "Dr. Casey Placeholde")).isFalse();
        assertThat(DocumentSummaryExcerpt.isIn(source, "r, within 1 week")).isFalse();
    }

    @Test
    void shouldRefuseAHalfWord_whereTheWrapReadingEndsInTheMiddleOfAWord() {
        String source = "Seen on the ward, the next line starts\nhypoglycaemia reported.";
        assertThat(DocumentSummaryExcerpt.isIn(source, "the next line starts hypoglycaemia")).isTrue();
        assertThat(DocumentSummaryExcerpt.isIn(source, "the next line starts hypo")).isFalse();
    }

    @Test
    void shouldFindTheHostsOwnHardCutPieces_ofAVeryLongToken() {
        String token = "Z".repeat(1700);
        String source = "Plan: review in clinic. " + token + "\n\nImpression: stable.";
        assertThat(DocumentSummaryExcerpt.isIn(source, token.substring(0, 800))).isTrue();
        assertThat(DocumentSummaryExcerpt.isIn(source, token.substring(800, 1600))).isTrue();
        assertThat(DocumentSummaryExcerpt.isIn(source, token.substring(1600))).isTrue();
        assertThat(DocumentSummaryExcerpt.isIn("Plan: " + "Z".repeat(80) + " end", "Z".repeat(40))).isFalse();
    }
}
