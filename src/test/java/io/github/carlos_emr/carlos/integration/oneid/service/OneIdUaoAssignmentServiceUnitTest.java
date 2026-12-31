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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdUaoAuthorityDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdUaoAuthority;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoAssignmentService.Assignment;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoAssignmentService.Author;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoAssignmentService.Outcome;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoAssignmentService.Refusal;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuthorizationDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartLaunchContextDao;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** What a change of a clinician's organisation does to the stored row, to the grants and to the audit. */
@Tag("unit")
@Tag("security")
@DisplayName("Assigning an ONE ID organisation to a clinician and taking it away")
class OneIdUaoAssignmentServiceUnitTest {

    private static final String DEPLOYMENT = "fake-deployment";
    private static final byte[] DEPLOYMENT_BYTES = DEPLOYMENT.getBytes(StandardCharsets.UTF_8);
    private static final Instant NOW = Instant.parse("2026-12-10T15:00:00Z");
    private static final Assignment ASSIGNMENT = new Assignment("999997", "fake-upi");
    private static final Author AUTHOR = new Author(DEPLOYMENT, 42, "10.1.2.3");

    private final OneIdUaoAuthorityDao dao = mock(OneIdUaoAuthorityDao.class);
    private final OneIdSecurityAuditService audit = mock(OneIdSecurityAuditService.class);
    private final OneIdBrowserGrantDao grantDao = mock(OneIdBrowserGrantDao.class);
    private final OneIdTokenCleanupQueueDao queueDao = mock(OneIdTokenCleanupQueueDao.class);
    private final ProviderDao providerDao = mock(ProviderDao.class);
    private final SecurityDao securityDao = mock(SecurityDao.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final OneIdUaoAssignmentService service = new OneIdUaoAssignmentService(dao, grantDao, queueDao,
            new SmartGrantRevocationCollaborator(new SmartFeatureAvailability(() -> "ON"),
                    mock(SmartAuthorizationDao.class), mock(SmartLaunchContextDao.class), clock),
            new OneIdUaoAuditService(audit, securityDao), providerDao, clock);

    @BeforeEach
    void setUp() {
        when(audit.recordInTransaction(
                anyString(), anyString(), anyString(), any(), any(), any(), any(), any(), any(), anyString()))
                .thenReturn("REF-3");
        when(providerDao.getProvider("999997")).thenReturn(new Provider());
    }

    private static OneIdUaoAuthority existing(String providerNo, String upi, String name, boolean defaultAuthority,
                                              boolean active) {
        OneIdUaoAuthority row = new OneIdUaoAuthority();
        row.setProviderNo(providerNo);
        row.setUaoUpiExact(upi.getBytes(StandardCharsets.UTF_8));
        row.setFriendlyName(name);
        row.setDefaultAuthority(defaultAuthority);
        row.setActive(active);
        return row;
    }

    /** The row that the service finds for the pair and locks. */
    private OneIdUaoAuthority stored(String name, boolean defaultAuthority, boolean active) {
        OneIdUaoAuthority row = existing("999997", "fake-upi", name, defaultAuthority, active);
        when(dao.findForUpdate(eq("999997"), aryEq("fake-upi".getBytes(StandardCharsets.UTF_8))))
                .thenReturn(Optional.of(row));
        return row;
    }

    private OneIdUaoAuthority persisted() {
        ArgumentCaptor<OneIdUaoAuthority> saved = ArgumentCaptor.forClass(OneIdUaoAuthority.class);
        verify(dao).persist(saved.capture());
        return saved.getValue();
    }

    private void verifyNothingWritten() {
        verify(dao, never()).persist(any(OneIdUaoAuthority.class));
        verify(dao, never()).merge(any(OneIdUaoAuthority.class));
        verifyNoInteractions(audit, grantDao, queueDao);
    }

    private static void assertRefused(Outcome outcome, Refusal refusal) {
        assertThat(outcome).isEqualTo(new Outcome(null, refusal, null));
    }

    @ParameterizedTest(name = "{0} when the clinician already has {1}")
    @CsvSource({
            "100000000001, 2.16.840.1.113883.3.239.9:100000000001",
            "2.16.840.1.113883.3.239.9:100000000001, 100000000001"})
    @DisplayName("should refuse a second row and name the existing entry when the clinician has the organisation in the other notation")
    void shouldRefuseSecondRow_whenClinicianHasOrganisationInOtherNotation(String submitted, String stored) {
        // An inactive entry counts too: reactivating it is the way to give the organisation back.
        when(dao.findAllOrdered()).thenReturn(List.of(existing("999997", stored, "FAKE Clinic", false, false)));
        Assignment inOtherNotation = new Assignment("999997", submitted);

        assertThat(service.save(inOtherNotation, "FAKE Clinic again", false, AUTHOR))
                .isEqualTo(new Outcome(null, Refusal.IN_OTHER_NOTATION, stored));
        assertThat(service.deactivate(inOtherNotation, AUTHOR))
                .isEqualTo(new Outcome(null, Refusal.IN_OTHER_NOTATION, stored));

        verifyNothingWritten();
    }

    @Test
    @DisplayName("should save a new row when only another clinician, or another organisation, matches")
    void shouldSaveNewRow_whenOtherNotationBelongsToAnotherClinicianOrOrganisation() {
        when(dao.findAllOrdered()).thenReturn(List.of(
                existing("999996", "2.16.840.1.113883.3.239.9:100000000001", "Another clinician", false, true),
                existing("999997", "2.16.840.1.113883.3.239.9:100000000002", "Another organisation", false, true)));

        assertThat(service.save(new Assignment("999997", "100000000001"), "FAKE Clinic", false, AUTHOR))
                .isEqualTo(new Outcome("REF-3", null, null));

        assertThat(persisted().getUaoUpiAsString()).isEqualTo("100000000001");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("should store a new row as active with the values, the author and the time")
    void shouldStoreANewRow_whenNoneExistsForThePair(boolean defaultAuthority) {
        service.save(ASSIGNMENT, "FAKE Clinic", defaultAuthority, AUTHOR);

        OneIdUaoAuthority row = persisted();
        assertThat(row.getProviderNo()).isEqualTo("999997");
        assertThat(new String(row.getUaoUpiExact(), StandardCharsets.UTF_8)).isEqualTo("fake-upi");
        assertThat(row.getFriendlyName()).isEqualTo("FAKE Clinic");
        assertThat(row.isDefaultAuthority()).isEqualTo(defaultAuthority);
        assertThat(row.isActive()).isTrue();
        assertThat(row.getUpdatedBySecurityNo()).isEqualTo(42);
        assertThat(row.getUpdatedAt()).isEqualTo(NOW);
        verify(dao, never()).merge(any(OneIdUaoAuthority.class));
        verifyNoInteractions(grantDao, queueDao);
    }

    @Test
    @DisplayName("should audit a save with the deployment, the operation, the clinician, the author, the address and both states")
    void shouldAuditTheSave_withBothStates() {
        Security clinician = mock(Security.class);
        when(clinician.getSecurityNo()).thenReturn(4711);
        when(securityDao.findByProviderNo("999997")).thenReturn(List.of(clinician));

        assertThat(service.save(ASSIGNMENT, "FAKE Clinic", false, AUTHOR).supportRef()).isEqualTo("REF-3");

        verify(audit).recordInTransaction(DEPLOYMENT, "ONEID_UAO_UPDATED", "SUCCESS", "save", 4711, 42, null,
                "10.1.2.3", null, "provider=999997;org=fake-upi;before=(none);"
                        + "after=(active=true,default=false,name=\"FAKE Clinic\")");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("should change the stored row and add no other")
    void shouldChangeTheStoredRow_whenOneExistsForThePair(boolean defaultAuthority) {
        OneIdUaoAuthority row = stored("Old name", !defaultAuthority, true);

        service.save(ASSIGNMENT, "New name", defaultAuthority, AUTHOR);

        verify(dao, never()).persist(any(OneIdUaoAuthority.class));
        assertThat(row.getFriendlyName()).isEqualTo("New name");
        assertThat(row.isDefaultAuthority()).isEqualTo(defaultAuthority);
        assertThat(row.isActive()).isTrue();
        assertThat(row.getUpdatedBySecurityNo()).isEqualTo(42);
        assertThat(row.getUpdatedAt()).isEqualTo(NOW);
        verifyNoInteractions(grantDao, queueDao);
    }

    @Test
    @DisplayName("should put a deactivated assignment in force again when it is saved")
    void shouldPutTheAssignmentInForceAgain_whenADeactivatedOneIsSaved() {
        OneIdUaoAuthority row = stored("Name", false, false);

        service.save(ASSIGNMENT, "Name", false, AUTHOR);

        assertThat(row.isActive()).isTrue();
        verifyNoInteractions(grantDao, queueDao);
    }

    @Test
    @DisplayName("should deactivate the stored row, keep its name and default flag, and revoke its grants")
    void shouldDeactivateInPlace_whenARowExistsForThePair() {
        OneIdUaoAuthority row = stored("Kept name", true, true);

        assertThat(service.deactivate(ASSIGNMENT, AUTHOR)).isEqualTo(new Outcome("REF-3", null, null));

        assertThat(row.isActive()).isFalse();
        assertThat(row.getFriendlyName()).isEqualTo("Kept name");
        assertThat(row.isDefaultAuthority()).isTrue();
        assertThat(row.getUpdatedBySecurityNo()).isEqualTo(42);
        assertThat(row.getUpdatedAt()).isEqualTo(NOW);
        verify(dao, never()).persist(any(OneIdUaoAuthority.class));
        verify(grantDao).revokeByDeploymentProviderAndUao(
                aryEq(DEPLOYMENT_BYTES), eq("999997"), eq("fake-upi"), any(Instant.class));
        // Only the revoked grants' tokens are sent for revocation at ONE ID; queueing the
        // deployment's would end every other user's connection.
        verify(queueDao).transitionHeldToPendingByRevokedProviderAndUao(
                aryEq(DEPLOYMENT_BYTES), eq("999997"), eq("fake-upi"), any(Instant.class));
        verify(queueDao, never()).transitionHeldToPendingByDeployment(any(), any());
        verify(audit).recordInTransaction(eq(DEPLOYMENT), eq("ONEID_UAO_UPDATED"), eq("SUCCESS"), eq("deactivate"),
                any(), any(), any(), any(), any(), anyString());
    }

    @Test
    @DisplayName("should change nothing and say so when there is no such assignment to deactivate")
    void shouldChangeNothing_whenThereIsNothingToDeactivate() {
        assertRefused(service.deactivate(ASSIGNMENT, AUTHOR), Refusal.ASSIGNMENT_NOT_FOUND);

        verifyNothingWritten();
    }

    @Test
    @DisplayName("should refuse a number that is no provider's")
    void shouldRefuseTheAssignment_whenNoProviderHasTheNumber() {
        assertRefused(service.save(new Assignment("999991", "fake-upi"), "FAKE Clinic", false, AUTHOR),
                Refusal.PROVIDER_UNKNOWN);

        verifyNothingWritten();
    }
}
