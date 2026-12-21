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

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.sig.ParsedSig.QuantityEligibility;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assertions.assertTimeout;

/**
 * Tiered validation suite for {@link SigParser} and {@link RxUtil}:
 * <ul>
 *   <li>Parameterized synthetic clinical corpus ({@code /prescript/sig/sig-validation-corpus.csv})
 *       verified against both {@link SigParser} and the {@link RxUtil#instrucParser} facade.</li>
 *   <li>Deterministic randomized fuzz tests asserting crash-free, deterministic parsing within a
 *       time budget.</li>
 *   <li>Time-budget checks on 60k-character adversarial inputs.</li>
 * </ul>
 *
 * <p>The time budgets catch a parse that has become badly slow on one fixed batch of inputs. They
 * do not establish how parse time grows with input length: a single batch can pass its budget
 * while growing quadratically. The tests that pin a particular super-linear path (a long dotted
 * run in {@code SigLexerUnitTest}, repeated measurement ranges in {@code SigParserUnitTest}) each
 * use an input the earlier implementation could not finish in the budget.
 *
 * @since 2026-12-15
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("Synthetic SIG validation corpus and adversarial fuzz tests")
class SigValidationCorpusUnitTest {

    private static final String CORPUS_RESOURCE = "/prescript/sig/sig-validation-corpus.csv";
    private final SigParser parser = SigParser.DEFAULT;

    record CorpusRow(
            String category,
            String sig,
            String drugForm,
            String dosage,
            String unit,
            String unitName,
            float expectedMin,
            float expectedMax,
            String expectedFreq,
            String expectedRoute,
            String expectedDuration,
            String expectedDurationUnit,
            int expectedQty,
            QuantityEligibility expectedEligibility) {

        @Override
        public String toString() {
            return category + ": " + sig;
        }
    }

    static Stream<CorpusRow> corpusRows() throws IOException {
        List<CorpusRow> rows = new ArrayList<>();
        try (InputStream in = SigValidationCorpusUnitTest.class.getResourceAsStream(CORPUS_RESOURCE)) {
            assertThat(in).as("Corpus resource %s must exist", CORPUS_RESOURCE).isNotNull();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String trimmed = line.trim();
                    if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                        continue;
                    }
                    String[] cols = line.split("\\|", -1);
                    assertThat(cols).as("Expected 14 pipe-delimited columns in line: %s", line).hasSize(14);
                    rows.add(new CorpusRow(
                            cols[0], cols[1], cols[2], cols[3], cols[4], cols[5],
                            Float.parseFloat(cols[6]), Float.parseFloat(cols[7]),
                            cols[8], cols[9], cols[10], cols[11],
                            Integer.parseInt(cols[12]), QuantityEligibility.valueOf(cols[13])));
                }
            }
        }
        assertThat(rows).hasSizeGreaterThanOrEqualTo(200);
        return rows.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("corpusRows")
    void shouldMatchExpectedAstAndRxUtilFacade_forEveryCorpusRow(CorpusRow row) {
        ProductContext ctx = new ProductContext(row.drugForm(), row.dosage(), row.unit(), row.unitName(), "0", "", false);
        ParsedSig parsed = parser.parse(row.sig(), ctx);

        assertThat(parsed.eligibility()).as("eligibility for %s", row.category()).isEqualTo(row.expectedEligibility());
        assertThat(parsed.frequencyCode()).as("frequency for %s", row.category()).isEqualTo(row.expectedFreq());
        assertThat(parsed.route()).as("route for %s", row.category()).isEqualTo(row.expectedRoute());
        assertThat(parsed.duration()).as("duration for %s", row.category()).isEqualTo(row.expectedDuration());
        assertThat(parsed.durationUnit()).as("durationUnit for %s", row.category()).isEqualTo(row.expectedDurationUnit());

        int actualQty = parsed.suggestedQuantity() == null ? 0 : parsed.suggestedQuantity();
        assertThat(actualQty).as("quantity for %s", row.category()).isEqualTo(row.expectedQty());

        // Verify parity through the RxUtil facade
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, null, 0);
        rx.setSpecial(row.sig());
        rx.setDrugForm(row.drugForm());
        rx.setDosage(row.dosage());
        rx.setUnit(row.unit());
        rx.setUnitName(row.unitName());
        RxUtil.instrucParser(rx);

        assertThat(rx.getTakeMin()).as("rx takeMin for %s", row.category()).isCloseTo(row.expectedMin(), within(0.001f));
        assertThat(rx.getTakeMax()).as("rx takeMax for %s", row.category()).isCloseTo(row.expectedMax(), within(0.001f));
        assertThat(rx.getFrequencyCode()).as("rx frequency for %s", row.category()).isEqualTo(row.expectedFreq());
        assertThat(rx.getRoute()).as("rx route for %s", row.category()).isEqualTo(row.expectedRoute());
        assertThat(rx.getDuration()).as("rx duration for %s", row.category()).isEqualTo(row.expectedDuration());
        assertThat(rx.getDurationUnit()).as("rx durationUnit for %s", row.category()).isEqualTo(row.expectedDurationUnit());
        assertThat(rx.getQuantity()).as("rx quantity for %s", row.category()).isEqualTo(Integer.toString(row.expectedQty()));
        assertThat(rx.getSpecial()).as("rx special preserved verbatim for %s", row.category()).isEqualTo(row.sig());
    }

    @Test
    void shouldHandleDeterministicRandomizedFuzzInputsWithoutErrorsOrNondeterminism() {
        String[] verbs = {"Take", "Instill", "Apply", "Inhale", "Use", "Inject", ""};
        String[] amounts = {"1", "2", "1-2", "1/2", "1 1/2", "1 and 1/2", "500 mg", "2.5 mL", "one", "\u00bd", "250 mg/5 mL"};
        String[] forms = {"tab", "tabs", "drops", "puffs", "g", "mL", "units", "blood glucose test strips", ""};
        String[] routes = {"PO", "per os", "OS", "OU", "OD", "SL", "topically", "each eye", "right eye", ""};
        String[] freqs = {"daily", "BID", "TID", "QID", "Q4-6H", "Q6H", "Q1Week", "twice weekly", "every 2 weeks", "3 times daily", ""};
        String[] durs = {"x 7 days", "for 14 days", "x 2 weeks", "x 5/7", "x 3/12", "5 days on 2 days off x 4 weeks", "x 5-7 days", ""};
        String[] tails = {
                "", " PRN", ". Hold if SBP < 100.", ". Do not skip doses.", " (check BP twice daily)",
                ", then 1 tab daily x 5 days", ", then stop", ". Dispense 30 tablets.", " max 8 tabs daily",
                ", use 1 lancet QID", " during daytime", " for type 2 diabetes"
        };
        String[] productForms = {"", "TABLET", "TABLET (EXTENDED-RELEASE)", "OPHTHALMIC SOLUTION", "ORAL SUSPENSION", "CREAM"};
        String[] dosages = {"", "500.0mg", "250.0mg/5.0ml", "100.0mcg/act", "1000.0unit"};

        Random rng = new Random(20261215L);
        assertTimeout(Duration.ofSeconds(5), () -> {
            for (int i = 0; i < 600; i++) {
                String sig = String.join(" ",
                        verbs[rng.nextInt(verbs.length)],
                        amounts[rng.nextInt(amounts.length)],
                        forms[rng.nextInt(forms.length)],
                        routes[rng.nextInt(routes.length)],
                        freqs[rng.nextInt(freqs.length)],
                        durs[rng.nextInt(durs.length)])
                        + tails[rng.nextInt(tails.length)];
                ProductContext ctx = new ProductContext(
                        productForms[rng.nextInt(productForms.length)],
                        dosages[rng.nextInt(dosages.length)],
                        "", "", "0", "", false);

                ParsedSig first = parser.parse(sig, ctx);
                ParsedSig second = parser.parse(sig, ctx);
                assertThat(second).as("parse must be deterministic for: %s", sig).isEqualTo(first);
                assertThat(first.minDose().numerator()).isGreaterThanOrEqualTo(BigDecimal.ZERO);
                assertThat(first.maxDose().numerator()).isGreaterThanOrEqualTo(BigDecimal.ZERO);
                if (first.suggestedQuantity() != null) {
                    assertThat(first.suggestedQuantity()).isGreaterThanOrEqualTo(0);
                }
            }
        });
    }

    /**
     * A batch of long adversarial directions returns within the budget. Above {@code SigText.MAX_LENGTH} these directions are no longer parsed, so this test now exercises only the length bound; the scan tests are the families repeated up to the bound in {@code RxUtilComprehensiveParserUnitTest.WhitespaceRunsAndLengthBound}.
     */
    @Test
    @DisplayName("should parse one batch of 60k-character adversarial inputs within the time budget")
    void shouldParseWithinTimeBudget_whenInputsAreLongAndAdversarial() {
        List<String> adversarialInputs = List.of(
                "Take 1 tab daily " + "for blood pressure ".repeat(3000) + "x 7 days",
                "Take 1 tab BID " + "SBP reading ".repeat(3000) + "x 14 days",
                "Take 1 tab daily x 7 days" + ",".repeat(50_000) + " then stop",
                "Take 1 tab daily " + "(".repeat(20_000) + "check BP" + ")".repeat(20_000),
                "Take 1 tab daily x 7 days. " + "Hold breath for 10 seconds. ".repeat(2000)
        );
        // Warm up JIT once
        parser.parse("Take 1 tab daily x 7 days", ProductContext.EMPTY);

        assertTimeout(Duration.ofSeconds(10), () -> {
            for (String input : adversarialInputs) {
                ParsedSig parsed = parser.parse(input, ProductContext.EMPTY);
                assertThat(parsed).isNotNull();
            }
        });
    }
}
