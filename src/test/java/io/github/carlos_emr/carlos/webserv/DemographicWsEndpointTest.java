/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.webserv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.test.base.CarlosSoapTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.transfer_objects.DemographicTransfer;

/**
 * SOAP-level endpoint tests for {@link DemographicWs} using Metro.
 *
 * <p>These tests verify the full Metro JAX-WS pipeline for demographic operations:
 * SOAP envelope marshalling/unmarshalling, WSDL processing, and response
 * serialization of {@link DemographicTransfer} arrays.</p>
 *
 * @since 2026-03-31
 * @see CarlosSoapTestBase
 */
@Tag("unit")
@Tag("endpoint")
@Tag("soap")
@DisplayName("DemographicWs SOAP endpoint tests")
class DemographicWsEndpointTest extends CarlosSoapTestBase {

    @Mock
    private DemographicManager demographicManager;

    @Mock
    private PatientConsentManager patientConsentManager;

    @Mock private io.github.carlos_emr.carlos.managers.SecurityInfoManager visibility;
    private DemographicWs ws;

    @Override
    protected Object getServiceBean() {
        ws = new DemographicWs();
        return ws;
    }

    @Override
    protected Class<?> getServiceInterface() {
        return DemographicWs.class;
    }

    @BeforeEach
    void setUpMocks() {
        registerMock(DemographicManager.class, demographicManager);
        registerMock(PatientConsentManager.class, patientConsentManager);
        registerMock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class, visibility);
        when(visibility.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), nullable(String.class)))
                .thenReturn(true);
        when(visibility.hasPrivilegeReadOnlyOrThrow(any(LoggedInInfo.class), eq("_demographic"), eq("r"), anyString()))
                .thenReturn(true);
        when(visibility.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), anyInt())).thenReturn(true);
        injectDependency(ws, "demographicManager", demographicManager);
        injectDependency(ws, "patientConsentManager", patientConsentManager);
        injectDependency(ws, "securityInfoManager", visibility);
    }

    @Test
    void shouldRefuseConsentDiscovery_withoutAnAuthenticatedPrincipal() {
        var unauthenticated = new DemographicWs() {
            @Override protected LoggedInInfo getLoggedInInfo() { return null; }
        };
        assertThatThrownBy(() -> unauthenticated.getConsentedDemographicIdsAfter(java.util.Calendar.getInstance()))
                .isInstanceOf(SecurityException.class).hasMessage("Patient discovery is not authorized");
        org.mockito.Mockito.verifyNoInteractions(patientConsentManager, visibility);
    }

    @Test
    void shouldRefuseMissingConsentDiscoveryDate_beforeReadingConsentRecords() {
        when(visibility.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"),
                org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
        var proxy = createClient(DemographicWs.class);
        assertThatThrownBy(() -> proxy.getConsentedDemographicIdsAfter(null))
                .isInstanceOf(jakarta.xml.ws.soap.SOAPFaultException.class).hasMessageContaining("lastUpdate is required");
        org.mockito.Mockito.verifyNoInteractions(patientConsentManager);
    }

    @Test
    void shouldRefuseMalformedConsentPatientIds_beforeReturningAnyPatient() {
        when(visibility.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"),
                org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
        var type = new io.github.carlos_emr.carlos.commn.model.ConsentType();
        when(patientConsentManager.getProviderSpecificConsent(any(LoggedInInfo.class))).thenReturn(type);
        var first = new io.github.carlos_emr.carlos.commn.model.Consent(); first.setDemographicNo(101);
        var missing = new io.github.carlos_emr.carlos.commn.model.Consent();
        when(patientConsentManager.getConsentsByTypeAndEditDate(any(), eq(type), any()))
                .thenReturn(List.of(first, missing));
        var proxy = createClient(DemographicWs.class);
        assertThatThrownBy(() -> proxy.getConsentedDemographicIdsAfter(java.util.Calendar.getInstance()))
                .isInstanceOf(jakarta.xml.ws.soap.SOAPFaultException.class).hasMessageContaining("without a patient ID");
        org.mockito.Mockito.verify(visibility, org.mockito.Mockito.never()).getReadableDemographicIds(any(), any());
    }

    @Test
    void shouldReturnNoConsentedPatients_whenTheProviderHasNoConsentType() {
        when(visibility.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"),
                org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
        when(patientConsentManager.getProviderSpecificConsent(any(LoggedInInfo.class))).thenReturn(null);
        DemographicWs proxy = createClient(DemographicWs.class);
        assertThat(proxy.getConsentedDemographicIdsAfter(new java.util.GregorianCalendar(2026, 0, 2)))
                .isNullOrEmpty();
        org.mockito.Mockito.verify(patientConsentManager, org.mockito.Mockito.never())
                .getConsentsByTypeAndEditDate(any(), any(), any());
        org.mockito.Mockito.verify(visibility, org.mockito.Mockito.never())
                .getReadableDemographicIds(any(), org.mockito.ArgumentMatchers.anyCollection());
    }

    @Test
    void shouldReturnOnlyPatientsWhoAgreed_whenOthersRefused() {
        when(visibility.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"),
                org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
        when(visibility.getReadableDemographicIds(any(LoggedInInfo.class), org.mockito.ArgumentMatchers.anyCollection()))
                .thenAnswer(call -> new java.util.LinkedHashSet<>(call.<java.util.Collection<Integer>>getArgument(1)));
        var type = new io.github.carlos_emr.carlos.commn.model.ConsentType();
        when(patientConsentManager.getProviderSpecificConsent(any(LoggedInInfo.class))).thenReturn(type);
        var refused = new io.github.carlos_emr.carlos.commn.model.Consent();
        refused.setDemographicNo(101);
        refused.setOptout(true);
        var agreed = new io.github.carlos_emr.carlos.commn.model.Consent();
        agreed.setDemographicNo(202);
        when(patientConsentManager.getConsentsByTypeAndEditDate(any(), eq(type), any()))
                .thenReturn(List.of(refused, agreed));
        DemographicWs proxy = createClient(DemographicWs.class);

        assertThat(proxy.getConsentedDemographicIdsAfter(new java.util.GregorianCalendar(2026, 0, 2)))
                .containsExactly(202);
    }

    @Test
    void shouldPreserveConsentedPatientSelection_whenTheProviderHasAConsentType() {
        when(visibility.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"),
                org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
        when(visibility.getReadableDemographicIds(any(LoggedInInfo.class), eq(List.of(101, 202))))
                .thenReturn(java.util.Set.of(101, 202));
        var type = new io.github.carlos_emr.carlos.commn.model.ConsentType();
        type.setId(91);
        when(patientConsentManager.getProviderSpecificConsent(any(LoggedInInfo.class))).thenReturn(type);
        var first = new io.github.carlos_emr.carlos.commn.model.Consent();
        first.setDemographicNo(101);
        var second = new io.github.carlos_emr.carlos.commn.model.Consent();
        second.setDemographicNo(202);
        when(patientConsentManager.getConsentsByTypeAndEditDate(any(), eq(type), any()))
                .thenReturn(List.of(first, first, second));
        DemographicWs proxy = createClient(DemographicWs.class);
        assertThat(proxy.getConsentedDemographicIdsAfter(new java.util.GregorianCalendar(2026, 0, 2)))
                .containsExactly(101, 202);
    }

    /** Tests for the getDemographic SOAP operation. */
    @Nested
    @DisplayName("getDemographic operation")
    class GetDemographic {

        @Test
        @DisplayName("should return demographic transfer when valid ID provided")
        void shouldReturnDemographicTransfer_whenValidIdProvided() {
            Demographic demographic = new Demographic();
            demographic.setDemographicNo(42);
            demographic.setFirstName("Jane");
            demographic.setLastName("Doe");
            when(demographicManager.getDemographicWithExt(any(LoggedInInfo.class), eq(42)))
                .thenReturn(demographic);

            DemographicWs proxy = createClient(DemographicWs.class);
            DemographicTransfer result = proxy.getDemographic(42);

            assertThat(result).isNotNull();
            assertThat(result.getDemographicNo()).isEqualTo(42);
            assertThat(result.getLastName()).isEqualTo("Doe");
        }

        @Test
        @DisplayName("should return null when demographic not found")
        void shouldReturnNull_whenDemographicNotFound() {
            when(demographicManager.getDemographicWithExt(any(LoggedInInfo.class), eq(999)))
                .thenReturn(null);

            DemographicWs proxy = createClient(DemographicWs.class);
            DemographicTransfer result = proxy.getDemographic(999);

            assertThat(result).isNull();
        }
    }

    /** Tests for the searchDemographicByName SOAP operation. */
    @Nested
    @DisplayName("searchDemographicByName operation")
    class SearchDemographicByName {

        @Test
        @DisplayName("should return demographics matching search string")
        void shouldReturnDemographics_whenMatchingNameFound() {
            List<Demographic> demographics = new ArrayList<>();
            Demographic d = new Demographic();
            d.setDemographicNo(1);
            d.setFirstName("John");
            d.setLastName("Smith");
            demographics.add(d);
            when(demographicManager.searchDemographicByName(any(LoggedInInfo.class), eq("Smith"), eq(0), eq(10)))
                .thenReturn(demographics);

            DemographicWs proxy = createClient(DemographicWs.class);
            DemographicTransfer[] result = proxy.searchDemographicByName("Smith", 0, 10);

            assertThat(result).hasSize(1);
            assertThat(result[0].getLastName()).isEqualTo("Smith");
        }

        @Test
        @DisplayName("should return null or empty array when no matches found (JAXB empty array serialization)")
        void shouldReturnEmptyArray_whenNoMatchesFound() {
            when(demographicManager.searchDemographicByName(any(LoggedInInfo.class), anyString(), anyInt(), anyInt()))
                .thenReturn(new ArrayList<>());

            DemographicWs proxy = createClient(DemographicWs.class);
            DemographicTransfer[] result = proxy.searchDemographicByName("NonExistent", 0, 10);

            assertThat(result).isNullOrEmpty();
        }
    }

    /** Tests for the getAdmittedDemographicIdsByProgramProvider SOAP operation. */
    @Nested
    @DisplayName("getAdmittedDemographicIdsByProgramProvider operation")
    class GetAdmittedDemographicIds {

        @Test
        @DisplayName("should report the retirement of admission rosters to existing clients")
        void shouldReportRetiredAdmissionRoster_whenAnExistingClientCalls() {
            DemographicWs proxy = createClient(DemographicWs.class);
            assertThatThrownBy(() -> proxy.getAdmittedDemographicIdsByProgramProvider(1, "999"))
                    .isInstanceOf(jakarta.xml.ws.soap.SOAPFaultException.class)
                    .hasMessageContaining("Legacy CAISI admissions have been retired");
            org.mockito.Mockito.verifyNoInteractions(demographicManager);
        }
    }
    @Test
    void shouldFilterAndDeduplicateConsentedIds_throughBoundedReadonlyPatientPolicy() {
        when(visibility.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"),
                org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
        var type = new io.github.carlos_emr.carlos.commn.model.ConsentType();
        when(patientConsentManager.getProviderSpecificConsent(any(LoggedInInfo.class))).thenReturn(type);
        List<io.github.carlos_emr.carlos.commn.model.Consent> consents = new ArrayList<>();
        for (int id = 1; id <= 502; id++) {
            var consent = new io.github.carlos_emr.carlos.commn.model.Consent(); consent.setDemographicNo(id);
            consents.add(consent); consents.add(consent);
        }
        when(patientConsentManager.getConsentsByTypeAndEditDate(any(LoggedInInfo.class), eq(type), any(java.util.Date.class)))
                .thenReturn(consents);
        when(visibility.getReadableDemographicIds(any(LoggedInInfo.class), org.mockito.ArgumentMatchers.anyCollection()))
                .thenAnswer(call -> {
                    var ids = new java.util.LinkedHashSet<>(call.<java.util.Collection<Integer>>getArgument(1));
                    ids.retainAll(List.of(501, 502)); return ids;
                });
        var proxy = createClient(DemographicWs.class);
        assertThat(proxy.getConsentedDemographicIdsAfter(java.util.Calendar.getInstance())).containsExactly(501, 502);
        org.mockito.Mockito.verify(visibility).getReadableDemographicIds(any(LoggedInInfo.class),
                eq(java.util.stream.IntStream.rangeClosed(1, 500).boxed().toList()));
        org.mockito.Mockito.verify(visibility).getReadableDemographicIds(any(LoggedInInfo.class), eq(List.of(501, 502)));
    }

    @Test
    void shouldRefuseUnauthorizedConsentDiscovery_beforeReadingConsentRecords() {
        when(visibility.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"),
                org.mockito.ArgumentMatchers.isNull())).thenReturn(false);
        var proxy = createClient(DemographicWs.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> proxy.getConsentedDemographicIdsAfter(java.util.Calendar.getInstance()))
                .isInstanceOf(jakarta.xml.ws.soap.SOAPFaultException.class);
        org.mockito.Mockito.verifyNoInteractions(patientConsentManager);
    }

}
