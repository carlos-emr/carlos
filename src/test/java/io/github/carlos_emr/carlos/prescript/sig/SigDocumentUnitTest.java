/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.sig;

import io.github.carlos_emr.carlos.prescript.sig.EyeSiteResolver.EyeDoseClause;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

/**
 * Unit tests for {@link SigDocument}: the taper questions answered from its steps agree with the
 * clause splitter's own answers for the same administration text, and a document keeps its
 * reading on its administration text.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("SigDocument steps and views")
class SigDocumentUnitTest {

    private final SigClauseSplitter splitter = SigClauseSplitter.DEFAULT;

    /** A step as {@code SigParser} reads it; only the text, its dosing clause and its end marker matter here. */
    private SigStep step(int index, String text) {
        String dosing = splitter.dosingClause(text);
        return new SigStep(index, text, dosing, new EyeDoseClause(dosing, null, null), splitter.isTaperEndMarker(text),
                -1, -1, List.of());
    }

    /** A document read in no lexing context. */
    private static SigDocument documentOf(SigText source, String administration, List<SigToken> tokens,
            boolean eyeContext, List<SigStep> steps, SigStep written, SigStep reading) {
        return new SigDocument(source, administration, tokens, eyeContext, steps, written, reading,
                LexContext.NONE);
    }

    private SigDocument document(String administration) {
        List<SigStep> steps = new ArrayList<>();
        for (String segment : splitter.splitTaperSteps(administration)) {
            steps.add(step(steps.size() + 1, segment));
        }
        SigStep whole = step(0, administration);
        return documentOf(SigText.of(administration), administration, List.of(), false, steps, whole, whole);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab PO BID x 7 days | 1",
        "Take 1 tab PO BID x 7 days then stop | 2",
        "Take 1 tab PO BID x 7 days, then d/c. | 2",
        "Take 2 tabs PO BID x 7 days then 1 tab PO BID x 7 days | 2",
        "Take 2 tabs x 3 days then 1 tab x 3 days then stop | 3",
        "Take 2 tabs x 3 days followed by 1 tab x 3 days then 1/2 tab x 3 days | 3",
        "then stop | 2",
        "Rinse mouth then spit | 1",
    })
    void shouldAnswerTheSplittersTaperQuestions_forTheSameText(String administration, int segments) {
        SigDocument doc = document(administration);

        assertThat(doc.steps()).hasSize(segments)
                .extracting(SigStep::text).containsExactlyElementsOf(splitter.splitTaperSteps(administration));
        assertThat(doc.hasTaperJoin()).isEqualTo(segments > 1);
        assertThat(doc.hasMultipleDosingSteps()).isEqualTo(splitter.hasMultipleDosingSteps(administration));
    }

    @Test
    void shouldLeaveOutAClosingEndMarker_fromTheDosingSteps() {
        SigDocument closed = document("Take 2 tabs x 3 days then 1 tab x 3 days then stop");
        SigDocument open = document("Take 2 tabs x 3 days then 1 tab x 3 days");
        SigDocument single = document("stop");

        assertThat(closed.dosingSteps()).extracting(SigStep::index).containsExactly(1, 2);
        assertThat(open.dosingSteps()).extracting(SigStep::index).containsExactly(1, 2);
        assertThat(single.dosingSteps()).hasSize(1);
        assertThat(single.hasMultipleDosingSteps()).isFalse();
    }

    @Test
    void shouldRefuseADocument_whenTheReadingIsNotTheAdministrationText() {
        SigStep written = step(0, "Take one and a half tabs OD");
        SigStep reading = step(0, "Take 1 1/2 tabs OD");
        SigText source = SigText.of("Take one and a half tabs OD");

        assertThat(documentOf(source, "Take 1 1/2 tabs OD", List.of(), false, List.of(written), written, reading)
                .administration()).isEqualTo(reading.text());
        assertThatIllegalArgumentException().isThrownBy(() -> documentOf(
                source, "Take one and a half tabs OD", List.of(), false, List.of(written), written, reading));
        assertThatIllegalArgumentException().isThrownBy(
                () -> documentOf(source, "Take 1 1/2 tabs OD", List.of(), false, List.of(), written, reading));
        assertThatNullPointerException().isThrownBy(
                () -> documentOf(source, "Take 1 1/2 tabs OD", List.of(), false, List.of(written), null, reading));
    }

    @Test
    void shouldCopyTheSteps_whenTheCallerChangesItsList() {
        List<SigStep> steps = new ArrayList<>(List.of(step(1, "Take 1 tab OD")));
        SigStep whole = step(0, "Take 1 tab OD");
        SigDocument doc = documentOf(SigText.of("Take 1 tab OD"), "Take 1 tab OD", List.of(), false, steps, whole,
                whole);

        steps.add(step(2, "stop"));

        assertThat(doc.steps()).hasSize(1);
    }
}
