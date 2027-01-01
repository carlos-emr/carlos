/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Affero General Public License as published by the
 * Free Software Foundation; either version 3 of the License, or (at your
 * option) any later version.
 * This program is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License
 * for more details. You should have received a copy of the GNU Affero General
 * Public License along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * CARLOS EMR Project, https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.fhir.api;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.integration.fhir.builder.FhirBundleBuilder;
import io.github.carlos_emr.carlos.integration.fhir.manager.OscarFhirConfigurationManager;
import io.github.carlos_emr.carlos.integration.fhir.manager.OscarFhirResourceManager;
import io.github.carlos_emr.carlos.integration.fhir.model.Patient;
import io.github.carlos_emr.carlos.integration.fhir.model.SubmittingPractitioner;
import io.github.carlos_emr.carlos.integration.fhir.resources.Settings;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class DHIRSettingsIsolationUnitTest {
    @Test
    void shouldUseFreshSenderSettingsForEachBundle_whenSpecificAndAllImmunizationsAlternate() {
        LoggedInInfo login = mock(LoggedInInfo.class);
        Patient patient = mock(Patient.class);
        List<Settings> observed = new ArrayList<>();
        OscarFhirResourceManager resources = mock(OscarFhirResourceManager.class);
        ClinicDAO clinicDao = mock(ClinicDAO.class);
        try (var configuration = mockConstruction(OscarFhirConfigurationManager.class, (mock, context) -> {
                 observed.add((Settings) context.arguments().get(1));
                 when(mock.getLoggedInInfo()).thenReturn(login);
             });
             var bundles = mockConstruction(FhirBundleBuilder.class);
             var practitioner = mockConstruction(SubmittingPractitioner.class)) {
            when(resources.getPatientByDemographicNumber(any(), eq(1))).thenReturn(patient);
            var phu = new org.hl7.fhir.dstu3.model.Organization();
            phu.setId("synthetic");
            when(resources.getPublicHealthUnit(any(), eq(1)))
                    .thenReturn(phu, phu, null, null);
            DHIR.getFhirBundleBuilder(login, 1, 100, resources, clinicDao);
            DHIR.getFhirBundleBuilder(login, 1, resources, clinicDao);
            DHIR.getFhirBundleBuilder(login, 1, 101, resources, clinicDao);
            DHIR.getFhirBundleBuilder(login, 1, resources, clinicDao);
            verify(bundles.constructed().get(0)).addResource(phu);
            verify(bundles.constructed().get(1)).addResource(phu);
        }
        assertThat(observed.stream().map(Settings::isIncludeSenderEndpoint).toList()).containsExactly(true, false, true, false);
        assertThat(observed.get(0)).isNotSameAs(observed.get(1)).isNotSameAs(observed.get(2));
    }
}
