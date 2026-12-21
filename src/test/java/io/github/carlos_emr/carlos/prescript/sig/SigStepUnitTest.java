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
package io.github.carlos_emr.carlos.prescript.sig;

import io.github.carlos_emr.carlos.prescript.sig.EyeSiteResolver.EyeDoseClause;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

/**
 * Unit tests for {@link SigStep}: which clause and which later-sentence answer a schedule reads in
 * and out of an eye context, and the non-null texts a step requires.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("SigStep schedule views")
class SigStepUnitTest {

    private static final EyeDoseClause EYE_DOSE = new EyeDoseClause("Instill 1 drop OD BID x 7 days", "14", List.of());

    private static SigStep step(int doseSentenceBreak, int eyeDoseSentenceBreak) {
        return new SigStep(1, "Instill 1 drop OD BID x 7 days (14 drops). FAKE note",
                "Instill 1 drop OD BID x 7 days (14 drops). FAKE note", EYE_DOSE,
                false, doseSentenceBreak, eyeDoseSentenceBreak, List.of());
    }

    @Test
    void shouldReadTheEyeDoseClause_inAnEyeContext() {
        SigStep step = step(-1, -1);

        assertThat(step.scheduleDosing(true)).isEqualTo(EYE_DOSE.text());
        assertThat(step.scheduleDosing(false)).isEqualTo(step.dosing());
    }

    @Test
    void shouldAnswerTheLaterSentenceDoseOfTheClauseItReads_forEachContext() {
        SigStep plainOnly = step(41, -1);
        SigStep eyeOnly = step(-1, 30);

        assertThat(plainOnly.scheduleHasLaterSentenceDose(false)).isTrue();
        assertThat(plainOnly.scheduleHasLaterSentenceDose(true)).isFalse();
        assertThat(eyeOnly.scheduleHasLaterSentenceDose(false)).isFalse();
        assertThat(eyeOnly.scheduleHasLaterSentenceDose(true)).isTrue();
        assertThat(plainOnly.scheduleSentenceBreak(false)).isEqualTo(41);
        assertThat(plainOnly.scheduleSentenceBreak(true)).isEqualTo(-1);
        assertThat(eyeOnly.scheduleSentenceBreak(true)).isEqualTo(30);
    }

    @Test
    void shouldRefuseAMissingText_forEveryTextComponent() {
        assertThatNullPointerException().isThrownBy(() -> new SigStep(1, null, "", EYE_DOSE, false, -1, -1, List.of()));
        assertThatNullPointerException().isThrownBy(() -> new SigStep(1, "", null, EYE_DOSE, false, -1, -1, List.of()));
        assertThatNullPointerException().isThrownBy(() -> new SigStep(1, "", "", null, false, -1, -1, List.of()));
        assertThatNullPointerException().isThrownBy(() -> new SigStep(1, "", "", EYE_DOSE, false, -1, -1, null));
    }

    @Test
    void shouldReadTheSitesStandingInAClause_forAClauseOfTheText() {
        String text = "Instill 1 drop OU BID x 7 days. FAKE note OS";
        List<SigToken> sites = SigLexer.DEFAULT.tokenize(text, new LexContext(true, true, false)).stream()
                .filter(token -> token.kind() == SigToken.Kind.EYE_SITE).toList();
        SigStep step = new SigStep(1, text, "Instill 1 drop OU BID x 7 days", EYE_DOSE, false, -1, -1, sites);

        assertThat(step.eyeSites()).extracting(SigToken::normalized).containsExactly("OU", "OS");
        assertThat(step.eyeSitesIn(step.dosing())).extracting(SigToken::normalized).containsExactly("OU");
        assertThat(step.eyeSitesIn("Instill 1 drop    BID x 7 days")).isEmpty();
    }
}
