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
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdNotificationOutboxDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityAuditDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityAudit;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountNameResolver;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdFederatedDenyLatch;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * The list of the ONE ID security audit page: who each event concerns, the pages of a long list and
 * the account filter. FAKE data only.
 */
@Tag("unit")
@Tag("oneid")
@DisplayName("ONE ID security audit: accounts, pages and the account filter")
class OneIdAdminAuditLogUnitTest {

    private static final int CLINICIAN = 4201;
    private static final int DELETED = 4203;

    private final OneIdProfileRuntimeLoader runtimeLoader = mock(OneIdProfileRuntimeLoader.class);
    private final OneIdSecurityAuditDao dao = mock(OneIdSecurityAuditDao.class);
    private final SecurityDao securityDao = mock(SecurityDao.class);
    private final ProviderDao providerDao = mock(ProviderDao.class);

    @BeforeEach
    void setUp() {
        OneIdDeploymentTrustRoots roots = mock(OneIdDeploymentTrustRoots.class);
        when(roots.getDeploymentId()).thenReturn("fake-deployment");
        when(runtimeLoader.getTrustRoots()).thenReturn(roots);

        Security login = new Security();
        login.setSecurityNo(CLINICIAN);
        login.setUserName("fakeclinician");
        login.setProviderNo("900101");
        when(securityDao.find(Integer.valueOf(CLINICIAN))).thenReturn(login);
        when(securityDao.findByUserName("fakeclinician")).thenReturn(List.of(login));
        Provider provider = new Provider();
        provider.setLastName("FAKE-Clinician");
        provider.setFirstName("FAKE");
        when(providerDao.getProvider("900101")).thenReturn(provider);

        OneIdSecurityAudit byAnother = new OneIdSecurityAudit();
        byAnother.setSecurityNo(DELETED);
        byAnother.setActorSecurityNo(CLINICIAN);
        when(dao.findFiltered(any(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(List.of(byAnother, new OneIdSecurityAudit()));
        when(dao.countFiltered(any(), any(), any(), any())).thenReturn(101L);
    }

    @Test
    @DisplayName("should name the accounts of the events, and show the number of a login that is deleted")
    void shouldNameTheAccounts_forTheListedEvents() throws Exception {
        try (OneIdActionScenario page = open(Map.of())) {
            assertThat(page.request.getAttribute("oneIdAccountNames")).isEqualTo(Map.of(
                    CLINICIAN, "FAKE-Clinician, FAKE (fakeclinician)", DELETED, "4203"));
        }
    }

    @ParameterizedTest(name = "page {0} is shown as {1}, from event {2}")
    @CsvSource({"3, 3, 100", "0, 1, 0", "x, 1, 0"})
    @DisplayName("should say how many pages there are")
    void shouldCountThePages_ofALongList(String typed, int shown, int offset) throws Exception {
        try (OneIdActionScenario page = open(Map.of("page", typed))) {
            assertThat(page.request.getAttribute("oneIdAuditTotal")).isEqualTo(101L);
            assertThat(page.request.getAttribute("oneIdAuditTotalPages")).isEqualTo(3);
            assertThat(page.request.getAttribute("oneIdAuditPage")).isEqualTo(shown);
            verify(dao).findFiltered(any(), isNull(), isNull(), isNull(), eq(offset), eq(50));
        }
    }

    @ParameterizedTest(name = "\"{0}\" lists the events of account {1}")
    @CsvSource({"' fakeclinician ', 4201", "4201, 4201", "4203, 4203"})
    @DisplayName("should list the events of the account with this login name or number")
    void shouldListTheEventsOfTheAccount_byLoginNameOrNumber(String typed, int securityNo) throws Exception {
        try (OneIdActionScenario page = open(Map.of("securityNo", typed))) {
            verify(dao).findFiltered(any(), eq(securityNo), isNull(), isNull(), eq(0), eq(50));
            verify(dao).countFiltered(any(), eq(securityNo), isNull(), isNull());
            assertThat(page.request.getAttribute("oneIdAuditAccountUnknown")).isNull();
        }
    }

    @ParameterizedTest(name = "\"{0}\" is no account")
    @ValueSource(strings = {"fakenobody", "0", "-4201", "42010000000"})
    @DisplayName("should list nothing, instead of the events of everybody, when there is no such login")
    void shouldListNothing_whenThereIsNoSuchLogin(String typed) throws Exception {
        try (OneIdActionScenario page = open(Map.of("securityNo", typed))) {
            assertThat(page.request.getAttribute("oneIdAuditAccountUnknown")).isEqualTo(true);
            assertThat(page.request.getAttribute("oneIdAuditRows")).isEqualTo(List.of());
            // The counters above the list do not depend on the filter.
            assertThat(page.request.getAttribute("oneIdPendingRevocations")).isEqualTo(0L);
            verifyNoInteractions(dao);
        }
    }

    private OneIdActionScenario open(Map<String, String> parameters) throws Exception {
        OneIdActionScenario page = new OneIdActionScenario("GET");
        try {
            page.grantOnly("_admin.oneid.audit", "r");
            page.request.setParameters(parameters);
            assertThat(page.send(OneIdAdminLogController.class, () -> new OneIdAdminLogController(providerOf(runtimeLoader),
                    providerOf(dao), providerOf(null), providerOf(mock(OneIdTokenCleanupQueueDao.class)),
                    providerOf(mock(OneIdNotificationOutboxDao.class)), providerOf(mock(OneIdFederatedDenyLatch.class)),
                    providerOf(new OneIdAccountNameResolver(securityDao, providerDao))), "/admin/oneId/audit"))
                    .isEqualTo("/WEB-INF/jsp/admin/oneid/audit.jsp");
            assertThat(page.response.getHeader("Cache-Control")).contains("no-store");
            return page;
        } catch (Exception | AssertionError failure) {
            // The static mocks left open would fail every later test of the thread.
            page.close();
            throw failure;
        }
    }
}
