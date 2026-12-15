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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Component unit tests for {@link SigParser}, {@link DoseParser}, {@link ScheduleParser},
 * {@link EyeSiteResolver}, and {@link DispenseCalculator}.
 *
 * @since 2026-12-15
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("SigParser, DoseParser, ScheduleParser, and EyeSiteResolver")
class SigParserUnitTest {

    private final SigParser parser = SigParser.DEFAULT;

    @Test
    void shouldParseStandardOralPrescriptionIntoCalculableAst() {
        ParsedSig sig = parser.parse("Take 1 tablet PO BID x 14 days", ProductContext.EMPTY);

        assertThat(sig.eligibility()).isEqualTo(QuantityEligibility.CALCULABLE);
        assertThat(sig.method()).isEqualTo("Take");
        assertThat(sig.route()).isEqualTo("PO");
        assertThat(sig.frequencyCode()).isEqualTo("BID");
        assertThat(sig.minDose()).isEqualTo(ExactAmount.ONE);
        assertThat(sig.maxDose()).isEqualTo(ExactAmount.ONE);
        assertThat(sig.duration()).isEqualTo("14");
        assertThat(sig.durationUnit()).isEqualTo("D");
        assertThat(sig.durationSpecifiedByUser()).isTrue();
        assertThat(sig.suggestedQuantity()).isEqualTo(28);
        assertThat(sig.steps()).hasSize(1);
    }

    @Test
    void shouldConvertStrengthAndSumTaperStepsBeforeRounding() {
        ProductContext pred5 = new ProductContext("TABLET", "5.0mg", "", "", "", "", false);
        ParsedSig strength = parser.parse("Take 10 mg PO daily x 7 days", pred5);
        assertThat(strength.minDose()).isEqualTo(ExactAmount.parse("2"));
        assertThat(strength.suggestedQuantity()).isEqualTo(14);

        ParsedSig taper = parser.parse("Take 1 1/2 tabs daily x 3 days, then 1/2 tab daily x 3 days", ProductContext.EMPTY);
        assertThat(taper.tapered()).isTrue();
        assertThat(taper.steps()).hasSize(2);
        assertThat(taper.duration()).isEqualTo("6");
        assertThat(taper.durationUnit()).isEqualTo("D");
        assertThat(taper.suggestedQuantity()).isEqualTo(6);
    }

    @Test
    void shouldResolveOphthalmicBilateralAndBlankFormOu() {
        ParsedSig blankFormOu = parser.parse("1 drop OU BID x 10 days", ProductContext.EMPTY);
        assertThat(blankFormOu.route()).isEqualTo("OU");
        assertThat(blankFormOu.dispensingSites()).isEqualTo(2);
        assertThat(blankFormOu.suggestedQuantity()).isEqualTo(40);
        assertThat(parser.quantitySuggestionSites("1 drop OU BID", "")).isEqualTo(2);

        String odAmbiguous = parser.eyeDirectionClarification("Instill 1 drop OD x 7 days", "OPHTHALMIC SOLUTION");
        assertThat(odAmbiguous).contains("OD can mean right eye or once daily");
    }

    @Test
    void shouldCalculateIntermittentCyclesAndRefuseDaytimeHourly() {
        ParsedSig onOff = parser.parse("Take 1 tab daily 5 days on 2 days off x 4 weeks", ProductContext.EMPTY);
        assertThat(onOff.suggestedQuantity()).isEqualTo(20);
        assertThat(onOff.duration()).isEqualTo("4");
        assertThat(onOff.durationUnit()).isEqualTo("W");

        ParsedSig altWeek = parser.parse("Take 1 tab BID every other week x 4 weeks", ProductContext.EMPTY);
        assertThat(altWeek.suggestedQuantity()).isEqualTo(28);

        ParsedSig daytimeHourly = parser.parse("Instill 1 drop OS Q2H during daytime x 7 days",
                ProductContext.ofForm("OPHTHALMIC SOLUTION"));
        assertThat(daytimeHourly.eligibility()).isEqualTo(QuantityEligibility.CLARIFY_REQUIRED);
        assertThat(daytimeHourly.suggestedQuantity()).isNull();
    }

    @Test
    void shouldWithholdQuantityOnHoldModificationAndDispenseConflict() {
        ParsedSig hold = parser.parse("Take 1 tab daily x 30 days. Hold if SBP < 100.", ProductContext.EMPTY);
        assertThat(hold.eligibility()).isEqualTo(QuantityEligibility.MANUAL_ONLY);
        assertThat(hold.suggestedQuantity()).isNull();

        ParsedSig conflict = parser.parse("Take 1 tab daily x 30 days. Dispense 15 tablets.", ProductContext.EMPTY);
        assertThat(conflict.eligibility()).isEqualTo(QuantityEligibility.CLARIFY_REQUIRED);
        assertThat(conflict.suggestedQuantity()).isEqualTo(0);
        assertThat(conflict.clarifications()).anyMatch(msg -> msg.contains("dispensing quantity"));
    }

    @Test
    void shouldIgnoreBenignProseNumbersInResidualAudit() {
        ParsedSig diabetes = parser.parse("Take 1 tab PO BID x 30 days for type 2 diabetes", ProductContext.EMPTY);
        assertThat(diabetes.residualNumericTokens()).isEmpty();
        assertThat(diabetes.suggestedQuantity()).isEqualTo(60);
    }
}
