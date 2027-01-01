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
package io.github.carlos_emr.carlos.lab.ca.on.CML;

import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.io.BufferedReader;
import java.io.StringReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Rejects empty CML reports and propagates lookup failures instead of silently routing unmatched.
 * @since 2026-09-25
 */
@Tag("unit")
@Tag("lab")
class ABCDParserUnitTest extends CarlosUnitTestBase {
    private PatientLabRoutingDao routing;

    @BeforeEach
    void setUpParser() {
        routing = mock(PatientLabRoutingDao.class);
        registerMock(PatientLabRoutingDao.class, routing);
        registerMock(LabReportInformationDao.class, mock(LabReportInformationDao.class));
        registerMock(LabPatientPhysicianInfoDao.class, mock(LabPatientPhysicianInfoDao.class));
        registerMock(LabTestResultsDao.class, mock(LabTestResultsDao.class));
    }

    private ABCDParser parser(LabRoutingLookupDao lookup) {
        return new ABCDParser(
                routing,
                mock(LabReportInformationDao.class),
                mock(LabPatientPhysicianInfoDao.class),
                mock(LabTestResultsDao.class),
                lookup != null ? lookup : mock(LabRoutingLookupDao.class),
                mock(io.github.carlos_emr.carlos.lab.ca.all.upload.ProviderLabRouting.class));
    }

    @Test
    void shouldRejectEmptyUpload_whenNoReportsPresent() {
        assertThatThrownBy(() -> parser(null).parse(new BufferedReader(new StringReader(""))))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("CML upload contains no patient reports");
    }

    @Test
    void shouldRejectHeaderOnlyUpload_whenNoPatientsPresent() {
        assertThatThrownBy(() -> parser(null).parse(new BufferedReader(
                new StringReader("A^1^20260925^12:00^0^0^0^"))))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("CML upload contains no patient reports");
    }

    @Test
    void shouldPropagateProviderLookupFailure_whenDatabaseUnavailable() throws Exception {
        LabRoutingLookupDao lookup = mock(LabRoutingLookupDao.class);
        when(lookup.findCmlProviderIdentifiers()).thenThrow(new jakarta.persistence.PersistenceException("synthetic failure"));
        assertThatThrownBy(() -> parser(lookup).save()).isInstanceOf(jakarta.persistence.PersistenceException.class);
        verifyNoInteractions(routing);
    }

    @Test
    void shouldAvoidUnmatchedPatientRouting_whenPatientLookupFails() throws Exception {
        LabRoutingLookupDao lookup = mock(LabRoutingLookupDao.class);
        when(lookup.findCmlPatients(anyString(), anyString(), anyString(), anyString(), anyString(), anyString(), anyString(), anyBoolean()))
                .thenThrow(new jakarta.persistence.PersistenceException("synthetic failure"));
        assertThatThrownBy(() -> parser(lookup).patientRouteReport("1", "Synthetic", "Test", "F", "20000101", "1234567890"))
                .isInstanceOf(jakarta.persistence.PersistenceException.class);
        verifyNoInteractions(routing);
    }

    @Test
    void shouldLeaveMissingHinUnmatched_withoutCandidateLookup() {
        LabRoutingLookupDao lookup = mock(LabRoutingLookupDao.class);
        for (String hin : new String[] {null, "", "  ", "UNKNOWN", "unknown"}) {
            parser(lookup).patientRouteReport("1", "Synthetic", "Test", "F", "20000101", hin);
        }
        verifyNoInteractions(lookup);
        verify(routing, times(5)).persist(argThat(row -> row instanceof io.github.carlos_emr.carlos.commn.model.PatientLabRouting route && route.getDemographicNo() == 0));
    }

    @Test
    void shouldResolveShortDoctorIdentifiers_withoutDroppingExactMatches() {
        java.util.HashMap<String, String> providers = new java.util.HashMap<>();
        providers.put("A", "123");
        providers.put("1234", "456");
        for (String doctor : new String[] {null, "", "B", "UNKNOWN"}) {
            assertThat(ABCDParser.resolveProvider(doctor, providers)).isEqualTo("0");
        }
        assertThat(ABCDParser.resolveProvider("A", providers)).isEqualTo("123");
        assertThat(ABCDParser.resolveProvider("1234", providers)).isEqualTo("456");
        assertThat(ABCDParser.resolveProvider("1234X", providers)).isEqualTo("456");
    }

    @Test
    void shouldRejectMalformedPatientRecord_beforeAnyPersistence() {
        assertThatThrownBy(() -> parser(null).parse(new BufferedReader(
                new StringReader("A^1^20260925^12:00^1^0^0^\nB^truncated^"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("CML B record must contain exactly 22 fields");
        verifyNoInteractions(routing);
    }
}
