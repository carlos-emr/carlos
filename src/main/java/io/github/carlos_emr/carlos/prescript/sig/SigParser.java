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

/**
 * Reads the written directions of a prescription. The package description explains the stages.
 *
 * @since 2026-12-15
 */
public final class SigParser {

    private SigParser() {
    }

    /**
     * Whether the selected product supplies a strength with a unit, on file or in a typed name.
     *
     * @param product ProductContext the product before or after an edit
     * @return boolean whether an amount and its unit are known
     */
    public static boolean hasKnownStrength(ProductContext product) {
        ProductStrength strength = ProductStrength.of(product);
        return !strength.ingredients().isEmpty() && !strength.isNumberOnly();
    }

    /**
     * A length of treatment as the card shows it: {@code 4} and {@code W}.
     *
     * @param amount String length number
     * @param unit   String length unit ({@code D}, {@code W}, or {@code M})
     */
    public record Length(String amount, String unit) {
    }

    /**
     * How long a quantity lasts at the highest use that the directions allow.
     *
     * @param written  String the directions as typed
     * @param product  ProductContext the product they are for
     * @param quantity BigDecimal units of the product
     * @return Length the whole days, weeks or months, or {@code null} when the directions do not tell
     */
    public static Length lengthCoveredBy(String written, ProductContext product, java.math.BigDecimal quantity) {
        SigText text = SigText.of(written);
        if (text.text().isBlank() || text.tooLong() || quantity == null || quantity.signum() <= 0) {
            return null;
        }
        ProductForm form = ProductForm.of(product.drugForm());
        SigTokens tokens = MisspeltWords.mended(CombinedStrengths.joined(
                ProductNames.of(product).removedFrom(SigLexer.tokenize(text.text())), ProductStrength.of(product)));
        SigAnswerComposer.Length length = SigAnswerComposer.lengthCoveredBy(tokens,
                SigStepComposer.compose(SigPhraseParser.parse(tokens, form)),
                product, form, ExactAmount.of(quantity));
        return length == null ? null : new Length(length.amount(), length.unit());
    }

    /**
     * Reads directions for a product.
     *
     * @param written String the directions as typed; may be {@code null}
     * @param product ProductContext the product they are for
     * @return ParsedSig what they come to
     */
    public static ParsedSig parse(String written, ProductContext product) {
        SigText text = SigText.of(written);
        if (text.text().isBlank()) {
            return ParsedSig.EMPTY;
        }
        if (text.tooLong()) {
            return ParsedSig.TOO_LONG;
        }
        ProductForm form = ProductForm.of(product.drugForm());
        SigTokens tokens = MisspeltWords.mended(CombinedStrengths.joined(
                ProductNames.of(product).removedFrom(SigLexer.tokenize(text.text())), ProductStrength.of(product)));
        SigReading reading = SigStepComposer.compose(SigPhraseParser.parse(tokens, form));
        return SigAnswerComposer.compose(tokens, reading, product, form);
    }
}
