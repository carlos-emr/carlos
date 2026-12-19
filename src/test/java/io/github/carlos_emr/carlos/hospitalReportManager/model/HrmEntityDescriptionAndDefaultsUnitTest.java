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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao.PatientSearch;
import jakarta.persistence.Table;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Unit tests verifying Batch 3a HRM entity defaults, Unicode code-point capacity rules,
 * table mapping annotations, and immutable {@link PatientSearch} filters.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@DisplayName("HRM entity defaults and UTF-8 code-point capacity unit tests")
class HrmEntityDescriptionAndDefaultsUnitTest {

    @Test
    void shouldValidateDescriptionByUnicodeCodePoints_forAsciiSupplementaryAndNullValues() {
        String ascii255 = "A".repeat(255);
        String supplementary255 = "\uD83D\uDE00".repeat(255);
        String ascii256 = "A".repeat(256);
        String supplementary256 = "\uD83D\uDE00".repeat(256);

        assertThat(supplementary255.length()).isEqualTo(510);
        assertThat(HRMDocument.fitsDescriptionColumn(null)).isTrue();
        assertThat(HRMDocument.fitsDescriptionColumn(ascii255)).isTrue();
        assertThat(HRMDocument.fitsDescriptionColumn(supplementary255)).isTrue();
        assertThat(HRMDocument.fitsDescriptionColumn(ascii256)).isFalse();
        assertThat(HRMDocument.fitsDescriptionColumn(supplementary256)).isFalse();

        HRMDocument doc = new HRMDocument();
        assertThat(doc.getDescription()).isEmpty();
        doc.setDescription(supplementary255);
        assertThat(doc.getDescription()).isEqualTo(supplementary255);
        doc.setDescription(null);
        assertThat(doc.getDescription()).isNull();

        assertThatThrownBy(() -> doc.setDescription(ascii256))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> doc.setDescription(supplementary256))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldInitializeRoutingAndCommentDefaults_whenConstructingEntities() {
        HRMDocumentToProvider routing = new HRMDocumentToProvider();
        assertThat(routing.getSignedOff()).isEqualTo(0);
        assertThat(routing.getViewed()).isEqualTo(0);
        assertThat(routing.getMrpDemographicNo()).isNull();

        routing.setSignedOff(null);
        assertThat(routing.getSignedOff()).isNull();

        HRMDocumentComment comment = new HRMDocumentComment();
        assertThat(comment.getDeleted()).isEqualTo(Boolean.FALSE);
        assertThat(comment.isDeleted()).isFalse();

        Table tableAnnotation = HrmFacilitySubClassRule.class.getAnnotation(Table.class);
        assertThat(tableAnnotation).isNotNull();
        assertThat(tableAnnotation.name()).isEqualTo("HRMSubClass");
    }

    @Test
    void shouldNormalizeBlankCriteria_whenBuildingPatientSearch() {
        assertThat(PatientSearch.of("   ", null, "")).isNull();
        PatientSearch filter = PatientSearch.of(" Alice ", " ", " 123456 ");
        assertThat(filter).isNotNull();
        assertThat(filter.getFirstName()).isEqualTo("Alice");
        assertThat(filter.getLastName()).isNull();
        assertThat(filter.getHin()).isEqualTo("123456");
        assertThat(filter.hasCriteria()).isTrue();
    }
}
