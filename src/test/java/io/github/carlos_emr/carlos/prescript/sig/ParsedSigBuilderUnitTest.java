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

import io.github.carlos_emr.carlos.prescript.sig.ParsedSig.QuantityEligibility;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link ParsedSig.Builder}: its defaults, the two fixed results built from it, and
 * deriving one result from another with {@link ParsedSig#toBuilder()}.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("ParsedSig builder")
class ParsedSigBuilderUnitTest {

    @Test
    void shouldStartFromEmptyDefaults_forANewBuilder() {
        ParsedSig built = ParsedSig.builder("FAKE note", true).build();

        assertThat(built.rawText()).isEqualTo("FAKE note");
        assertThat(built.customNote()).isTrue();
        assertThat(built.steps()).isEmpty();
        assertThat(built.minDose()).isEqualTo(ExactAmount.ZERO);
        assertThat(built.maxDose()).isEqualTo(ExactAmount.ZERO);
        assertThat(built.method()).isEmpty();
        assertThat(built.route()).isEmpty();
        assertThat(built.frequencyCode()).isEmpty();
        assertThat(built.duration()).isEqualTo("0");
        assertThat(built.durationUnit()).isEmpty();
        assertThat(built.durationSpecifiedByUser()).isFalse();
        assertThat(built.prn()).isFalse();
        assertThat(built.dispensingSites()).isZero();
        assertThat(built.courseTotal()).isNull();
        assertThat(built.suggestedQuantity()).isNull();
        assertThat(built.eligibility()).isEqualTo(QuantityEligibility.MANUAL_ONLY);
        assertThat(built.clarifications()).isEmpty();
        assertThat(built.residualNumericTokens()).isEmpty();
        assertThat(built.reversedBounds()).isFalse();
        assertThat(built.tapered()).isFalse();
        assertThat(built.saveBlocker()).isNull();
        assertThat(built.suggestionSites()).isZero();
    }

    @Test
    void shouldOfferNoSuggestionSites_whenSavingIsBlocked() {
        ParsedSig blocked = ParsedSig.builder("Take 1 tab", false)
                .suggestionSites(2)
                .saveBlocker(SigClarification.TAPER)
                .build();
        ParsedSig open = blocked.toBuilder().saveBlocker(null).suggestionSites(2).build();

        assertThat(blocked.suggestionSites()).isZero();
        assertThat(open.suggestionSites()).isEqualTo(2);
    }

    @Test
    void shouldWithholdTheQuantity_forARefusedResult() {
        ParsedSig refused = ParsedSig.refused("Take 1 tab", SigClarification.TAPER, false);

        assertThat(refused.suggestedQuantity()).isZero();
        assertThat(refused.eligibility()).isEqualTo(QuantityEligibility.CLARIFY_REQUIRED);
        assertThat(refused.clarifications()).containsExactly(SigClarification.TAPER);
        assertThat(ParsedSig.refused("Take 1 tab", null, false).clarifications()).isEmpty();
    }

    @Test
    void shouldEqualTheBuilderDefaults_forAnUnparsedResult() {
        assertThat(ParsedSig.unparsed("Take 1 tab", false)).isEqualTo(ParsedSig.builder("Take 1 tab", false).build());
    }

    @Test
    void shouldReturnAnEqualResult_whenRebuiltUnchanged() {
        ParsedSig parsed = SigParser.DEFAULT.parse("Take 1 tab PO BID x 7 days", ProductContext.ofForm("TABLET"));

        assertThat(parsed.toBuilder().build()).isEqualTo(parsed);
    }

    @Test
    void shouldChangeOnlyTheComponentSet_whenDerivedThroughToBuilder() {
        ParsedSig parsed = SigParser.DEFAULT.parse("Take 1 tab PO BID x 7 days", ProductContext.ofForm("TABLET"));

        ParsedSig derived = parsed.toBuilder().clarifications(List.of(SigClarification.DISPENSING)).build();

        assertThat(derived.clarifications()).containsExactly(SigClarification.DISPENSING);
        assertThat(derived.toBuilder().clarifications(parsed.clarifications()).build()).isEqualTo(parsed);
    }
}
