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
package io.github.carlos_emr.carlos.prescript.data;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;

/**
 * Decides which DIN and ATC code a brand-product allergy is saved with (issue #6989).
 *
 * <p>A brand allergen is compared with prescribed drugs by its ATC code and its DIN, so a wrong
 * code means a missed warning, or a warning about another drug, with nothing on screen to show
 * it. Both codes used to be read from DrugRef again on every save, by the DrugRef search id
 * stored with the allergy. That id is a row number of one DrugRef build: the search table is
 * rebuilt by a table swap whenever the drug data is refreshed, and an import from OSCAR copies
 * the ids of a different database altogether. After either, the id of an existing allergy can
 * name another product, and amending the allergy (to correct its reaction, say) silently gave it
 * that product's codes while it kept its own name.</p>
 *
 * <p>The rules here:</p>
 * <ul>
 *   <li>An amendment of the same allergen keeps the codes the allergy already holds. Nothing is
 *       looked up, so the amendment also no longer depends on DrugRef being reachable.</li>
 *   <li>A stored DIN is the stable key: when the allergy has a DIN but no ATC code, the ATC code
 *       is read by DIN.</li>
 *   <li>A search id is used only for what is still missing, and only when the product it names
 *       has the allergen's own name. Otherwise its codes are not taken; the allergy is saved
 *       without them, and the caller warns that it may not be checked against prescriptions.</li>
 * </ul>
 *
 * <p>Before #4446 a save wrote the search id into {@code regional_identifier} as a fallback when
 * no DIN resolved, and OSCAR did the same. A stored value equal to the allergy's own search id is
 * therefore not a DIN and is not kept.</p>
 *
 * @since 2026-12-08
 */
public final class AllergyDrugIdentifierResolver {

    private static final Logger logger = MiscUtils.getLogger();

    /** The allergy type code of a brand product, the only allergen type a search id resolves for. */
    public static final int BRAND_TYPE_CODE = 13;

    /** The DrugRef lookups the rules need. A lookup answers {@code null} when it finds nothing. */
    public interface DrugLookup {
        /**
         * @param searchId a DrugRef search-table id
         * @return the product the id names in the current DrugRef build, or {@code null}
         * @throws Exception when DrugRef cannot be asked
         */
        Product bySearchId(String searchId) throws Exception;

        /**
         * @param din a drug identification number
         * @return the product carrying that DIN, or {@code null}
         * @throws Exception when DrugRef cannot be asked
         */
        Product byDin(String din) throws Exception;
    }

    /**
     * What DrugRef reports for one product.
     *
     * @param name the product's label as the drug search lists it
     * @param din  its drug identification number
     * @param atc  its ATC code
     */
    public record Product(String name, String din, String atc) {
    }

    /**
     * The codes to save. Either may be {@code null} when it could not be established.
     *
     * @param din the drug identification number
     * @param atc the ATC code
     */
    public record Identifiers(String din, String atc) {
    }

    private final DrugLookup lookup;

    public AllergyDrugIdentifierResolver(DrugLookup lookup) {
        this.lookup = lookup;
    }

    /**
     * Resolves the codes for a brand allergen about to be saved.
     *
     * @param allergenName the allergen's name as it will be saved
     * @param searchId     the DrugRef search id submitted with it; may be blank
     * @param amended      the allergy this save replaces, or {@code null} for a new allergy. It
     *                     counts as the same allergen only when it is a brand allergen of the
     *                     same name; anything else (the "No Known Drug Allergies" entry a first
     *                     allergy replaces, for one) is a new choice and contributes nothing.
     * @return the codes to save; never {@code null}
     */
    public Identifiers resolve(String allergenName, String searchId, Allergy amended) {
        String din = null;
        String atc = null;
        if (isSameBrandAllergen(amended, allergenName)) {
            din = storedDin(amended);
            atc = StringUtils.trimToNull(amended.getAtc());
        }
        if (din != null) {
            return new Identifiers(din, atc != null ? atc : atcOfDin(din));
        }
        Product product = productNamed(allergenName, searchId);
        if (product != null) {
            din = StringUtils.trimToNull(product.din());
            if (atc == null) {
                atc = StringUtils.trimToNull(product.atc());
            }
        }
        return new Identifiers(din, atc);
    }

    private static boolean isSameBrandAllergen(Allergy amended, String allergenName) {
        return amended != null
                && Integer.valueOf(BRAND_TYPE_CODE).equals(amended.getTypeCode())
                && sameName(amended.getDescription(), allergenName);
    }

    /** The DIN an allergy holds, unless the value is the search id an older save put there. */
    private static String storedDin(Allergy allergy) {
        String stored = StringUtils.trimToNull(allergy.getRegionalIdentifier());
        if (stored == null || stored.equals(StringUtils.trimToNull(allergy.getDrugrefId()))) {
            return null;
        }
        return stored;
    }

    private String atcOfDin(String din) {
        try {
            Product product = lookup.byDin(din);
            if (product != null && din.equals(StringUtils.trimToNull(product.din()))) {
                return StringUtils.trimToNull(product.atc());
            }
        } catch (Exception e) {
            logger.warn("Allergy keeps its DIN without an ATC code: DrugRef lookup by DIN failed ({})",
                    e.getClass().getSimpleName());
        }
        return null;
    }

    /** The product a search id names, when it is the allergen itself. */
    private Product productNamed(String allergenName, String searchId) {
        if (StringUtils.isBlank(searchId) || "0".equals(searchId)) {
            return null;
        }
        Product product;
        try {
            product = lookup.bySearchId(searchId);
        } catch (Exception e) {
            logger.warn("Allergy saved without DrugRef identifiers: lookup failed ({})", e.getClass().getSimpleName());
            return null;
        }
        if (product == null) {
            return null;
        }
        if (!sameName(product.name(), allergenName)) {
            // Names are clinical data and stay out of the log.
            logger.warn("Allergy saved without DrugRef identifiers: its DrugRef id names another product");
            return null;
        }
        return product;
    }

    /**
     * Whether two product labels are the same label, ignoring letter case and runs of spaces.
     * Deliberately nothing looser: a prefix or substring match would take "APO-AMOXI" and
     * "APO-AMOXI CLAV" for one drug.
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "DrugRef product labels are ASCII Drug Product Database names compared for equality; a failed match only withholds identifiers")
    private static boolean sameName(String left, String right) {
        String a = StringUtils.normalizeSpace(left);
        String b = StringUtils.normalizeSpace(right);
        // Product labels are ASCII Drug Product Database names; a failed match only withholds identifiers.
        return StringUtils.isNotEmpty(a) && a.equalsIgnoreCase(b);
    }
}
