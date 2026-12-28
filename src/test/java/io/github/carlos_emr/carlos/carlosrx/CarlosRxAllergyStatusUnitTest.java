/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.carlosrx;

import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class CarlosRxAllergyStatusUnitTest extends CarlosUnitTestBase {
    private static Allergy entry(int id, String name, Integer type, Boolean nonDrug, boolean archived) {
        Allergy allergy = new Allergy();
        allergy.setId(id);
        allergy.setDescription(name);
        allergy.setTypeCode(type);
        allergy.setNonDrug(nonDrug);
        allergy.setArchived(archived);
        return allergy;
    }

    @Test
    void shouldBlockNkda_whenCustomDrugReactionIsActive() {
        Allergy drug = entry(1, "Custom", 0, false, false);
        Allergy oldNkda = entry(2, "No Known Drug Allergies", 0, null, true);
        var status = CarlosRxAllergyStatus.from(new Allergy[]{drug, oldNkda});
        assertThat(status.canRecordNkda(null)).isFalse();
        assertThat(status.canReactivate(oldNkda)).isFalse();
        assertThat(status.nkdaCount()).isZero();

        drug.setArchived(true);
        status = CarlosRxAllergyStatus.from(new Allergy[]{drug, oldNkda});
        assertThat(status.canReactivate(oldNkda)).isTrue();
        assertThat(status.canReactivate(drug)).isTrue();
    }

    @Test
    void shouldResolveUnclassifiedCodesBeforeRecordingOrReactivatingNkda() {
        Allergy coded = entry(1, "Amoxicillin", 0, null, false);
        coded.setRegionalIdentifier("12345678");
        Allergy nkda = entry(2, "NKDA", 0, null, true);
        var status = CarlosRxAllergyStatus.from(new Allergy[]{coded, nkda});
        assertThat(status.canRecordNkda(null)).isFalse();
        assertThat(status.canReactivate(nkda)).isFalse();

        coded.setArchived(true);
        nkda.setArchived(false);
        status = CarlosRxAllergyStatus.from(new Allergy[]{coded, nkda});
        assertThat(status.canReactivate(coded)).isFalse();
        coded.setRegionalIdentifier(null);
        coded.setAtc("J01CA04");
        assertThat(status.canReactivate(coded)).isFalse();
        coded.setNonDrug(true);
        assertThat(status.canReactivate(coded)).isTrue();
    }

    @Test
    void shouldAllowNonDrugAllergiesAndAmendingOnlyTheOriginalNkda() {
        Allergy food = entry(1, "Kiwi", 0, true, false);
        Allergy nkda = entry(2, "No Known Drug Allergies", 0, false, false);
        Allergy unknown = entry(3, "Unknown", null, null, false);
        var status = CarlosRxAllergyStatus.from(new Allergy[]{food, nkda, unknown});
        assertThat(status.canRecordNkda(null)).isFalse();
        assertThat(status.canRecordNkda(1)).isFalse();
        assertThat(status.canRecordNkda(2)).isTrue();
        assertThat(status.nkdaId()).isEqualTo(2);
        assertThat(status.canReactivate(entry(4, "Nut", 0, true, true))).isTrue();
        assertThat(status.canReactivate(entry(5, "Custom drug", 0, false, true))).isFalse();
        assertThat(status.canReactivate(entry(6, "Penicillin", 8, null, true))).isFalse();
        assertThat(status.canReactivate(entry(7, "Latex", 14, true, true))).isTrue();
        assertThat(status.canReactivate(entry(8, "Unclassified", 0, null, true))).isTrue();
    }

    @Test
    void shouldRecognizeTheLegacyChooserAbbreviationOnlyOnUncodedEntries() {
        Allergy legacy = entry(7, "NKDA", 0, null, false);
        var status = CarlosRxAllergyStatus.from(new Allergy[]{legacy});
        assertThat(status.nkdaId()).isEqualTo(7);
        assertThat(status.canReactivate(entry(8, "Penicillin", 8, null, true))).isFalse();
        legacy.setRegionalIdentifier("12345678");
        assertThat(CarlosRxAllergyStatus.isNkda(legacy)).isFalse();
        assertThat(CarlosRxAllergyStatus.isNkda(entry(9, "NKDA", 14, null, false))).isFalse();
    }

    @Test
    void shouldRecognizePaddedCustomAndImportedNkdaLabelsWithoutMatchingLongerDescriptions() {
        var status = CarlosRxAllergyStatus.from(new Allergy[]{entry(1, "Penicillin", 8, false, false)});
        assertThat(status.canReactivate(entry(2, "NKDA ", 0, null, true))).isFalse();
        assertThat(status.canReactivate(entry(3, " no known  DRUG allergies ", 0, null, true))).isFalse();
        assertThat(CarlosRxAllergyStatus.isNkdaLabel("NKDA unconfirmed")).isFalse();
        assertThat(CarlosRxAllergyStatus.isNkdaLabel("No Known Drug Allergıes")).isFalse();
        assertThat(CarlosRxAllergyStatus.isNkdaLabel(null)).isFalse();
    }

    @Test
    void shouldNotOfferReplacement_whenMultipleNkdaRowsAreActive() {
        Allergy first = entry(1, "No Known Drug Allergies", 0, null, false);
        Allergy second = entry(2, "No Known Drug Allergies", 0, null, false);
        var status = CarlosRxAllergyStatus.from(new Allergy[]{first, second});
        assertThat(status.nkdaCount()).isEqualTo(2);
        assertThat(status.nkdaId()).isZero();
        assertThat(status.canRecordNkda(2)).isFalse();

        second.setAtc("J01");
        assertThat(CarlosRxAllergyStatus.isNkda(second)).isFalse();
        second.setAtc(null);
        second.setRegionalIdentifier("12345678");
        assertThat(CarlosRxAllergyStatus.isNkda(second)).isFalse();
        assertThat(CarlosRxAllergyStatus.from(new Allergy[]{entry(3, "Coded drug", 8, null, false)})
                .canRecordNkda(null)).isFalse();
    }
}
