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
package io.github.carlos_emr.carlos.demographic.cds.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link CdsNewCategoryCarrierResolver}: each known carrier maps to its
 * originating clinical privilege and unknown carriers fail closed (#6867, #6682).
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("fast")
@DisplayName("CdsNewCategoryCarrierResolver Unit Tests")
class CdsNewCategoryCarrierResolverUnitTest {

    @Test
    void shouldRequireSensitiveLab_forLaboratoryCarriers() {
        assertThat(CdsNewCategoryCarrierResolver.requiredReadObjects("CARLOS.NativeLaboratory.v1"))
                .containsExactlyInAnyOrder("_lab", "_lab_sensitive");
        assertThat(CdsNewCategoryCarrierResolver.requiresSensitiveLaboratoryRead(
                        "CARLOS.ImportedLaboratoryReview.v1"))
                .isTrue();
    }

    @Test
    void shouldMapDomainCarriers_toOriginatingPrivilege() {
        assertThat(CdsNewCategoryCarrierResolver.requiredReadObjects("CARLOS.NativePrescription.v1"))
                .containsExactly("_rx");
        assertThat(CdsNewCategoryCarrierResolver.requiredReadObjects("CARLOS.Appointment.v1"))
                .containsExactly("_appointment");
        assertThat(CdsNewCategoryCarrierResolver.requiredReadObjects("CARLOS.Measurement.v1"))
                .containsExactly("_measurement");
        assertThat(CdsNewCategoryCarrierResolver.requiresSensitiveLaboratoryRead("CARLOS.NativePrescription.v1"))
                .isFalse();
    }

    @Test
    void shouldFailClosed_forUnknownBlankOrNullCarrier() {
        assertThat(CdsNewCategoryCarrierResolver.requiredReadObjects("Vendor.Unknown.v9"))
                .isEqualTo(CdsNewCategoryCarrierResolver.ALL_CLINICAL_READ_OBJECTS);
        assertThat(CdsNewCategoryCarrierResolver.requiredReadObjects(" "))
                .isEqualTo(CdsNewCategoryCarrierResolver.ALL_CLINICAL_READ_OBJECTS);
        assertThat(CdsNewCategoryCarrierResolver.requiredReadObjects(null))
                .contains("_lab_sensitive", "_rx", "_eChart");
        assertThat(CdsNewCategoryCarrierResolver.requiresSensitiveLaboratoryRead(null)).isTrue();
    }

    @Test
    void shouldRequireChartProgramDomain_forNoteCarriersAndUnknown() {
        assertThat(CdsNewCategoryCarrierResolver.requiresChartProgramDomain("CARLOS.NativeHistory.v1")).isTrue();
        assertThat(CdsNewCategoryCarrierResolver.requiresChartProgramDomain("Vendor.Unknown.v9")).isTrue();
        assertThat(CdsNewCategoryCarrierResolver.requiresChartProgramDomain(null)).isTrue();
        assertThat(CdsNewCategoryCarrierResolver.requiresChartProgramDomain("CARLOS.NativeLaboratory.v1"))
                .isFalse();
    }

    @Test
    void shouldDetectCategoryNamePath_onlyForNewCategoryCategoryName() {
        assertThat(CdsNewCategoryCarrierResolver.isCategoryNamePath(
                        "/OmdCds[1]/PatientRecord[1]/NewCategory[2]/CategoryName[1]"))
                .isTrue();
        assertThat(CdsNewCategoryCarrierResolver.isCategoryNamePath(
                        "/OmdCds[1]/PatientRecord[1]/NewCategory/CategoryName"))
                .isTrue();
        assertThat(CdsNewCategoryCarrierResolver.isCategoryNamePath(
                        "/OmdCds[1]/PatientRecord[1]/NewCategory[x]/CategoryName"))
                .isFalse();
        assertThat(CdsNewCategoryCarrierResolver.isCategoryNamePath(
                        "/OmdCds[1]/PatientRecord[1]/Other[1]/CategoryName"))
                .isFalse();
        assertThat(CdsNewCategoryCarrierResolver.isCategoryNamePath(null)).isFalse();
    }

    @Test
    void shouldExtractOccurrencePrefix_fromNestedNewCategoryPath() {
        assertThat(CdsNewCategoryCarrierResolver.newCategoryOccurrencePrefix(
                        "/OmdCds[1]/PatientRecord[1]/NewCategory[2]/ResidualInfo[1]/Content[1]"))
                .isEqualTo("/OmdCds[1]/PatientRecord[1]/NewCategory[2]");
        assertThat(CdsNewCategoryCarrierResolver.newCategoryOccurrencePrefix("/OmdCds[1]/PatientRecord[1]/Medications[1]"))
                .isNull();
        assertThat(CdsNewCategoryCarrierResolver.newCategoryOccurrencePrefix(null)).isNull();
    }
}
