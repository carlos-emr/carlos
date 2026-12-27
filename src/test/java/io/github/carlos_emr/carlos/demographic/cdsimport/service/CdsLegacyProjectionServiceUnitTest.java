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
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import io.github.carlos_emr.carlos.commn.dao.CdsLegacyProjectionDao;
import io.github.carlos_emr.carlos.commn.model.CdsLegacyProjectionException;
import jakarta.ws.rs.WebApplicationException;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class CdsLegacyProjectionServiceUnitTest {
    private final CdsLegacyProjectionDao records=mock(CdsLegacyProjectionDao.class);
    private final CdsLegacyProjectionService service=new CdsLegacyProjectionService(records);

    @Test
    void shouldIdentifyRetainedMedicationFields_forTheRequestedPatientAndCategory() {
        var category = Set.of("MedicationsAndTreatments");
        when(records.hasSourceFields(51, category)).thenReturn(true);
        assertThat(service.hasMedicationSourceFields(51)).isTrue();
        assertThat(service.hasMedicationSourceFields(52)).isFalse();
        assertThatThrownBy(() -> service.hasMedicationSourceFields(0))
                .isInstanceOf(IllegalArgumentException.class);
        verify(records, never()).hasSourceFields(0, category);
        assertThatThrownBy(() -> service.requireRestSupported(51, category))
                .isInstanceOf(WebApplicationException.class);
    }

    @Test
    void shouldKeepExistingProjectionAvailable_whenPatientHasNoImportedRepresentation() {
        assertThatCode(()->service.requireWholeChartSupported(51)).doesNotThrowAnyException();
        assertThatCode(()->service.requireSupported(51,Set.of("Immunizations"))).doesNotThrowAnyException();
    }
    @Test
    void shouldRefuseCompleteChartProjection_whenStructuredSourceWouldBeOmitted() {
        when(records.hasSourceFields(51,Set.of())).thenReturn(true);
        assertThatThrownBy(()->service.requireWholeChartSupported(51)).isInstanceOf(CdsLegacyProjectionException.class);
    }
    @Test
    void shouldRefuseTypedLaboratoryProjection_evenIfSourceFieldRowsAreMissing() {
        when(records.hasTypedLaboratoryResults(51)).thenReturn(true);
        assertThatThrownBy(()->service.requireSupported(51,Set.of("LaboratoryResults")))
                .isInstanceOf(CdsLegacyProjectionException.class);
        assertThatThrownBy(()->service.requireWholeChartSupported(51)).isInstanceOf(CdsLegacyProjectionException.class);
        assertThatCode(()->service.requireSupported(51,Set.of("ClinicalNotes"))).doesNotThrowAnyException();
    }
    @Test
    void shouldFaultAnUnscopedFeed_whenNativeEmptyResultsCannotProveNoSourceOnlyRecords() {
        when(records.hasAnySourceFields(Set.of("CareElements"))).thenReturn(true);
        assertThatThrownBy(()->service.requireSoapFeedSupported(Set.of("CareElements")))
                .isInstanceOf(jakarta.xml.ws.soap.SOAPFaultException.class).hasMessageContaining("cannot represent");
    }
    @Test
    void shouldReturnExplicitSafeConflict_whenRestCannotRepresentImportedCategory() {
        when(records.hasSourceFields(51,Set.of("Immunizations"))).thenReturn(true);
        var refusal=catchThrowableOfType(()->service.requireRestSupported(51,Set.of("Immunizations")),WebApplicationException.class);
        assertThat(refusal.getResponse().getStatus()).isEqualTo(409);
        assertThat(refusal.getResponse().getHeaderString("Cache-Control")).isEqualTo("no-store");
        assertThat(refusal.getResponse().getEntity().toString()).contains("cannot represent", "clinical source view").doesNotContain("51");
    }
    @Test
    void shouldExplainAnUnavailableRetainedMedicationProjection_toDetailedRestClients() {
        when(records.hasSourceFields(51, Set.of("MedicationsAndTreatments")))
                .thenThrow(new io.github.carlos_emr.carlos.commn.model.CdsLegacyProjectionException());
        var refusal = catchThrowableOfType(() -> service.hasMedicationSourceFields(51), WebApplicationException.class);
        assertThat(refusal.getResponse().getStatus()).isEqualTo(409);
        assertThat(refusal.getResponse().getHeaderString("Cache-Control")).isEqualTo("no-store");
        assertThat(refusal.getResponse().getEntity().toString()).contains("cannot represent", "clinical source view").doesNotContain("51");
    }

}
