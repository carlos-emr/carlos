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
 * What the prescription card knows about the product the directions are for.
 *
 * @param drugForm             String dose form, such as {@code TABLET} or {@code OPHTHALMIC SOLUTION}
 * @param dosage               String strength, such as {@code 500.0mg} or {@code 250.0mg/5.0ml}
 * @param unit                 String unit the drug database measures the drug in, such as {@code gm}
 * @param unitName             String unit the prescriber typed behind the quantity, such as {@code bottles}
 * @param customNote           boolean whether the prescription is a note without a drug
 * @param names                String the product's names, one per line. Directions may repeat a name, and a
 *                             hand-typed name often holds the strength.
 * @param requireKnownStrength boolean whether a product edit rules out assuming one unit for an amount of drug
 * @param routeHint            String optional catalog route or WHO ATC hint (such as {@code OPHTHALMIC},
 *                             {@code OTIC}, or {@code S01BA04}) when the drug database splits form and route
 * @since 2026-12-15
 */
public record ProductContext(String drugForm, String dosage, String unit, String unitName, boolean customNote,
        String names, boolean requireKnownStrength, String routeHint) {

    /** Directions without a product. */
    public static final ProductContext EMPTY = new ProductContext("", "", "", "", false, "");

    /**
     * A product for which a bare-numbered typed name ({@code Lipitor 20} with {@code 20 mg}) may still count as one
     * unit; bare strength doses with no product strength withhold with {@link NoQuantityReason#STRENGTH_UNKNOWN} (D5).
     *
     * @param drugForm   String dose form
     * @param dosage     String strength
     * @param unit       String database unit
     * @param unitName   String prescriber dispensing unit
     * @param customNote boolean whether this is a custom note
     * @param names      String product names, one per line
     */
    public ProductContext(String drugForm, String dosage, String unit, String unitName, boolean customNote,
            String names) {
        this(drugForm, dosage, unit, unitName, customNote, names, false, "");
    }

    /**
     * A product with an explicit {@code requireKnownStrength} policy and no separate route or ATC hint.
     *
     * @param drugForm             String dose form
     * @param dosage               String strength
     * @param unit                 String database unit
     * @param unitName             String prescriber dispensing unit
     * @param customNote           boolean whether this is a custom note
     * @param names                String product names, one per line
     * @param requireKnownStrength boolean whether a product edit rules out assuming one unit for a strength dose
     */
    public ProductContext(String drugForm, String dosage, String unit, String unitName, boolean customNote,
            String names, boolean requireKnownStrength) {
        this(drugForm, dosage, unit, unitName, customNote, names, requireKnownStrength, "");
    }

    /** Reads a missing text as an empty one. */
    public ProductContext {
        drugForm = drugForm == null ? "" : drugForm;
        dosage = dosage == null ? "" : dosage;
        unit = unit == null ? "" : unit;
        unitName = unitName == null ? "" : unitName;
        names = names == null ? "" : names;
        routeHint = routeHint == null ? "" : routeHint;
    }

    /**
     * A product of which only the form is known.
     *
     * @param drugForm String dose form, possibly {@code null}
     * @return ProductContext the product
     */
    public static ProductContext ofForm(String drugForm) {
        return new ProductContext(drugForm, "", "", "", false, "");
    }

    /**
     * Whether the prescriber typed a unit behind the quantity. The quantity is then theirs: directions
     * count tablets, not bottles.
     *
     * @return boolean {@code true} when a unit is recorded
     */
    public boolean hasQuantityUnit() {
        String typed = unitName.strip();
        return !typed.isEmpty() && !typed.equals("null");
    }

    /**
     * Whether the drug database measures the drug in grams.
     *
     * @return boolean {@code true} for a unit such as {@code g} or {@code gm}
     */
    boolean isMeasuredInGrams() {
        DoseUnit.Written written = DoseUnit.of(SigText.asciiLower(unit.strip()));
        return written != null && written.unit() == DoseUnit.GRAM;
    }
}
