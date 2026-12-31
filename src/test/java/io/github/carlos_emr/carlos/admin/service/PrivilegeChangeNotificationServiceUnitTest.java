/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.admin.service;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.ObjectProvider;

import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * A privilege row belongs to one provider or to a role. ONE ID must hear about the provider, or about every holder of the
 * role, so that their ONE ID grants are checked again.
 */
@Tag("unit")
@Tag("security")
@Tag("admin")
@Tag("oneid")
@DisplayName("ONE ID hears about a changed privilege")
class PrivilegeChangeNotificationServiceUnitTest {

    private static final String ADMIN_NO = "999998";
    private static final String IP = "192.0.2.10";

    private final OneIdLifecycleInvalidationService lifecycle = mock(OneIdLifecycleInvalidationService.class);
    private final SecUserRoleDao roles = mock(SecUserRoleDao.class);
    private final LoggedInInfo admin = mock(LoggedInInfo.class);
    private final List<SecUserRole> holders = new ArrayList<>();

    @BeforeEach
    void setUp() {
        when(admin.getLoggedInProviderNo()).thenReturn(ADMIN_NO);
        when(roles.getSecUserRolesByRoleName("doctor")).thenReturn(holders);
    }

    private void change(String owner) {
        change(owner, "ON", providerOf(lifecycle));
    }

    private void change(String owner, String region, ObjectProvider<OneIdLifecycleInvalidationService> service) {
        new PrivilegeChangeNotificationService(new OneIdFeatureAvailability(() -> region), service, roles)
                .privilegesChanged(owner, admin, IP);
    }

    private void holder(String providerNo) {
        SecUserRole role = new SecUserRole();
        role.setRoleName("doctor");
        role.setActive(true);
        role.setProviderNo(providerNo);
        holders.add(role);
    }

    private void verifyTold(String... providers) {
        for (String provider : providers) {
            verify(lifecycle).onProviderOrRoleChanged(provider, ADMIN_NO, IP);
        }
        verifyNoMoreInteractions(lifecycle);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {" ", "_all", "_ALL"})
    void shouldTellNobody_whenTheRowBelongsToNoProviderOrRole(String owner) {
        change(owner);

        verifyNoInteractions(roles, lifecycle);
    }

    @Test
    void shouldTellTheProvider_whenTheRowIsForOneProvider() {
        change(" 101 ");

        verifyTold("101");
    }

    @Test
    void shouldTellTheProvider_whenRoleLookupReturnsNull() {
        when(roles.getSecUserRolesByRoleName("101")).thenReturn(null);

        change("101");

        verifyTold("101");
    }

    @Test
    void shouldTellEveryActiveHolderOnce_whenTheRowIsForARole() {
        holder("101");
        holder(" 102 ");
        holder("101");
        holder(" ");
        holder("103");
        holders.getLast().setActive(false);
        holders.add(null);
        holder("104");

        change("doctor");

        // The owner of the row is also sent as the number of a provider; the name of a role matches no ONE ID link.
        verifyTold("doctor", "101", "102", "104");
        verify(roles).getSecUserRolesByRoleName("doctor");
        verifyNoMoreInteractions(roles);
    }

    @Test
    void shouldTellTheOtherHolders_whenOneProviderFails() {
        holder("101");
        holder("102");
        for (String provider : new String[]{"doctor", "101"}) {
            doThrow(new IllegalStateException("FAKE text of the failure")).when(lifecycle)
                    .onProviderOrRoleChanged(provider, ADMIN_NO, IP);
        }

        try (LogCapture logs = LogCapture.forLogger(PrivilegeChangeNotificationService.class)) {
            change("doctor");

            assertThat(logs.messages()).hasSize(2).allMatch(line -> line.contains("ONE ID grant revocation failed")
                    && !line.contains("FAKE text") && !line.lines().findFirst().orElseThrow().contains("101"));
        }
        verifyTold("doctor", "101", "102");
    }

    @Test
    void shouldTellTheOwner_whenRoleHoldersCannotBeRead() {
        when(roles.getSecUserRolesByRoleName("doctor")).thenThrow(new IllegalStateException("role table unavailable"));

        change("doctor");

        verifyTold("doctor");
    }

    @Test
    void shouldGiveUp_whenTheLifecycleLookupFails() {
        ObjectProvider<OneIdLifecycleInvalidationService> failingLookup = mock();
        when(failingLookup.getIfAvailable()).thenThrow(new IllegalStateException("context closed"));

        change("doctor", "ON", failingLookup);

        verifyNoInteractions(roles, lifecycle);
    }

    @Test
    void shouldLookUpNoRole_whereOneIdIsNotWired() {
        change("doctor", "ON", providerOf(null));

        verifyNoInteractions(roles, lifecycle);
    }

    @Test
    void shouldNotAskForTheLifecycleService_outsideOntario() {
        ObjectProvider<OneIdLifecycleInvalidationService> service = mock();

        change("doctor", "BC", service);

        verifyNoInteractions(service, roles);
    }
}
