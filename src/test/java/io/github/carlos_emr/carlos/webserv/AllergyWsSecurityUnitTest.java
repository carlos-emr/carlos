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
package io.github.carlos_emr.carlos.webserv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.managers.AllergyManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.transfer_objects.AllergyTransfer;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
@DisplayName("AllergyWs security tests")
@Tag("unit")
@Tag("fast")
@Tag("webservice")
@Tag("security")
class AllergyWsSecurityUnitTest {

    @Mock
    private AllergyManager allergyManager;

    @Mock
    private SecurityInfoManager securityInfoManager;

    @Mock
    private LoggedInInfo loggedInInfo;

    private static final int TEST_DEMOGRAPHIC_ID = 12345;

    private AllergyWs service;

    @BeforeEach
    void setUp() {
        service = new AllergyWs() {
            @Override
            protected LoggedInInfo getLoggedInInfo() {
                return loggedInInfo;
            }
        };

        ReflectionTestUtils.setField(service, "projections", org.mockito.Mockito.mock(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService.class));
        ReflectionTestUtils.setField(service, "allergyManager", allergyManager);
        ReflectionTestUtils.setField(service, "securityInfoManager", securityInfoManager);
    }

    @Test
    @DisplayName("should throw and skip manager when getAllergy is called without _allergy read privilege")
    void shouldThrow_whenGetAllergyPrivilegeDenied() {
        denyAllergyReadPrivilege();

        assertThatThrownBy(() -> service.getAllergy(12))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_allergy");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_allergy", SecurityInfoManager.READ, null);
        verifyNoInteractions(allergyManager);
    }

    @Test
    @DisplayName("should throw and skip manager when getAllergiesUpdatedAfterDate is called without _allergy read privilege")
    void shouldThrow_whenGetAllergiesUpdatedAfterDatePrivilegeDenied() {
        denyAllergyReadPrivilege();

        Date updatedAfter = new Date();

        assertThatThrownBy(() -> service.getAllergiesUpdatedAfterDate(updatedAfter, 5))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_allergy");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_allergy", SecurityInfoManager.READ, null);
        verifyNoInteractions(allergyManager);
    }

    @Test
    @DisplayName("should throw and skip manager when composite query is called without _allergy read privilege")
    void shouldThrow_whenCompositeQueryPrivilegeDenied() {
        denyAllergyReadPrivilege();

        Calendar updatedAfter = Calendar.getInstance();

        assertThatThrownBy(() -> service.getAllergiesByProgramProviderDemographicDate(
                1, "999990", TEST_DEMOGRAPHIC_ID, updatedAfter, 5))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_allergy");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_allergy", SecurityInfoManager.READ, null);
        verifyNoInteractions(allergyManager);
    }

    @Test
    @DisplayName("should throw and skip manager when demographic query is called without _allergy read privilege")
    void shouldThrow_whenDemographicQueryPrivilegeDenied() {
        denyAllergyReadPrivilege();

        Calendar lastUpdate = Calendar.getInstance();

        assertThatThrownBy(() -> service.getAllergiesByDemographicIdAfter(lastUpdate, TEST_DEMOGRAPHIC_ID))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_allergy");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_allergy", SecurityInfoManager.READ, null);
        verifyNoInteractions(allergyManager);
    }

    @Test
    @DisplayName("should delegate getAllergy when _allergy read privilege is granted")
    void shouldDelegate_whenGetAllergyPrivilegeGranted() {
        allowAllergyReadPrivilege();
        when(allergyManager.getAllergy(loggedInInfo, 12)).thenReturn(allergy("Penicillin"));

        assertThat(service.getAllergy(12).getDescription()).isEqualTo("Penicillin");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_allergy", SecurityInfoManager.READ, null);
        verify(allergyManager).getAllergy(loggedInInfo, 12);
        verifyNoMoreInteractions(allergyManager);
    }

    @Test
    @DisplayName("should delegate getAllergiesUpdatedAfterDate when _allergy read privilege is granted")
    void shouldDelegate_whenGetAllergiesUpdatedAfterDatePrivilegeGranted() {
        allowAllergyReadPrivilege();
        Date updatedAfter = new Date();
        when(allergyManager.getUpdatedAfterDateForSync(eq(loggedInInfo), eq(updatedAfter), eq(5),
                org.mockito.ArgumentMatchers.any()))
                .thenReturn(List.of(allergy("Penicillin")));

        assertThat(service.getAllergiesUpdatedAfterDate(updatedAfter, 5))
                .extracting(AllergyTransfer::getDescription).containsExactly("Penicillin");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_allergy", SecurityInfoManager.READ, null);
        verify(allergyManager).getUpdatedAfterDateForSync(eq(loggedInInfo), eq(updatedAfter), eq(5),
                org.mockito.ArgumentMatchers.any());
        verifyNoMoreInteractions(allergyManager);
    }

    @Test
    @DisplayName("should delegate composite query when _allergy read privilege is granted")
    void shouldDelegate_whenCompositeQueryPrivilegeGranted() {
        allowAllergyReadPrivilege();
        Calendar updatedAfter = Calendar.getInstance();
        when(allergyManager.getAllergiesByProgramProviderDemographicDate(
                loggedInInfo, 1, "999990", TEST_DEMOGRAPHIC_ID, updatedAfter, 5))
                .thenReturn(List.of(allergy("Sulfa")));

        assertThat(service.getAllergiesByProgramProviderDemographicDate(
                1, "999990", TEST_DEMOGRAPHIC_ID, updatedAfter, 5))
                .extracting(AllergyTransfer::getDescription).containsExactly("Sulfa");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_allergy", SecurityInfoManager.READ, null);
        verify(allergyManager).getAllergiesByProgramProviderDemographicDate(
                loggedInInfo, 1, "999990", TEST_DEMOGRAPHIC_ID, updatedAfter, 5);
        verifyNoMoreInteractions(allergyManager);
    }

    @Test
    @DisplayName("should delegate getAllergiesByDemographicIdAfter when _allergy read privilege is granted")
    void shouldDelegate_whenDemographicQueryPrivilegeGranted() {
        allowAllergyReadPrivilege();
        Calendar lastUpdate = Calendar.getInstance();
        when(allergyManager.getByDemographicIdUpdatedAfterDate(loggedInInfo, TEST_DEMOGRAPHIC_ID, lastUpdate.getTime()))
                .thenReturn(List.of(allergy("Latex")));

        assertThat(service.getAllergiesByDemographicIdAfter(lastUpdate, TEST_DEMOGRAPHIC_ID))
                .extracting(AllergyTransfer::getDescription).containsExactly("Latex");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_allergy", SecurityInfoManager.READ, null);
        verify(allergyManager).getByDemographicIdUpdatedAfterDate(loggedInInfo, TEST_DEMOGRAPHIC_ID, lastUpdate.getTime());
        verifyNoMoreInteractions(allergyManager);
    }

    /**
     * Builds a minimally-populated allergy for delegation tests.
     *
     * <p>{@code demographicNo} must be set: {@link Allergy#getDemographicNo()} returns a primitive
     * {@code int} over a nullable {@code Integer} field, so {@code AllergyTransfer.toTransfer}
     * throws an NPE on an allergy that leaves it unset.</p>
     */
    private static Allergy allergy(String description) {
        Allergy allergy = new Allergy();
        allergy.setDemographicNo(TEST_DEMOGRAPHIC_ID);
        allergy.setDescription(description);
        return allergy;
    }

    private void allowAllergyReadPrivilege() {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_allergy"),
                eq(SecurityInfoManager.READ), isNull())).thenReturn(true);
        org.mockito.Mockito.lenient().when(securityInfoManager.hasPrivilege(
                loggedInInfo, "_allergy", SecurityInfoManager.READ, Integer.toString(TEST_DEMOGRAPHIC_ID))).thenReturn(true);
        org.mockito.Mockito.lenient().when(securityInfoManager.hasPrivilegeOrThrow(
                loggedInInfo, "_allergy", SecurityInfoManager.READ, Integer.toString(TEST_DEMOGRAPHIC_ID))).thenReturn(true);
        org.mockito.Mockito.lenient().when(securityInfoManager.isAllowedAccessToPatientRecord(
                loggedInInfo, TEST_DEMOGRAPHIC_ID)).thenReturn(true);
    }

    private void denyAllergyReadPrivilege() {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_allergy"),
                eq(SecurityInfoManager.READ), isNull())).thenReturn(false);
    }
}
