/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.smart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCredentialVaultDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCredentialVaultEntry;
import io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralSettingsController;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4ResourcePolicy;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuditLogDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuditLog;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.web.ViewSmartClientsController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Table;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/** The generic platform must never resolve the provincial settings, vault or audit table. */
@Tag("unit")
class SmartPlatformIsolationUnitTest {

    @Test
    void shouldUseDistinctSingletonsAndKeepReferralRoutesDisabledUntilEnabled() {
        var em = mock(EntityManager.class);
        var smart = new SmartPlatformConfigDao();
        var referral = new EReferralConfigDao();
        ReflectionTestUtils.setField(smart, "entityManager", em);
        ReflectionTestUtils.setField(referral, "entityManager", em);
        var platform = new SmartPlatformConfig();
        platform.setSmartEnabled(true);
        var provincial = new EReferralConfig();
        when(em.find(SmartPlatformConfig.class, 1)).thenReturn(platform);
        when(em.find(SmartPlatformConfig.class, 1, LockModeType.PESSIMISTIC_WRITE)).thenReturn(platform);
        when(em.find(EReferralConfig.class, 1)).thenReturn(provincial);
        assertThat(SmartPlatformConfig.class.getAnnotation(Table.class).name()).isEqualTo("fhir_smart_config");
        assertThat(EReferralConfig.class.getAnnotation(Table.class).name()).isEqualTo("ereferral_config");
        assertThat(smart.findSingleton()).containsSame(platform);
        assertThat(smart.findSingletonForUpdate()).containsSame(platform);
        var policy = new FhirR4ResourcePolicy(new SmartFeatureAvailability(() -> "ON"), referral);
        assertThat(policy.supports("Patient")).isTrue();
        assertThat(policy.supports("Task")).isFalse();
        provincial.setEnabled(true);
        assertThat(policy.supports("Task")).isTrue();
    }

    @Test
    void shouldRecordSmartEventsInCommonAuditAndLeaveMessagingSecretsInOntario() {
        var vault = new EReferralCredentialVaultDao();
        assertThat(vault.findByCredentialKey(" ")).isEmpty();
        var entry = new EReferralCredentialVaultEntry();
        entry.setEncryptedValue("FAKE-private-value");
        assertThat(entry.toString()).doesNotContain("FAKE-private-value");
        assertThat(entry.getClass().getAnnotation(Table.class).name()).isEqualTo("ereferral_credential_vault");

        Instant now = Instant.parse("2026-12-21T12:00:00Z");
        var em = mock(EntityManager.class);
        var auditDao = new SmartAuditLogDao();
        ReflectionTestUtils.setField(auditDao, "entityManager", em);
        var audit = new SmartAuditService(auditDao, Clock.fixed(now, ZoneOffset.UTC));
        audit.record("999998", 12345, "smart_launch_create", "clinician", "FAKE-client", "success", "corr", null);
        var record = org.mockito.ArgumentCaptor.forClass(SmartAuditLog.class);
        org.mockito.Mockito.verify(em).persist(record.capture());
        SmartAuditLog row = record.getValue();
        assertThat(row.getClass().getAnnotation(Table.class).name()).isEqualTo("fhir_smart_audit_log");
        assertThat(row.getOperation()).isEqualTo("SMART_LAUNCH_CREATE");
        assertThat(row.getCreatedAt()).isEqualTo(now);
        assertThat(row.getLastUpdateUser()).isEqualTo("999998");
        assertThat(row.toString()).doesNotContain("12345", "999998", "FAKE-client");
    }

    @Test
    void shouldOfferReadOnlySmartAdministrationInBc_withoutLoadingReferralSettings() throws Exception {
        var security = mock(SecurityInfoManager.class);
        var admin = mock(SmartAdminService.class);
        var config = new SmartPlatformConfig();
        var referral = mock(EReferralConfigDao.class);
        var messages = mock(EReferralMessageLogDao.class);
        var staff = new LoggedInInfo();
        var request = new MockHttpServletRequest("GET", "/carlos/admin/smart/viewClients");
        var response = new MockHttpServletResponse();
        request.getSession().setAttribute(staff.LOGGED_IN_INFO_KEY, staff);
        when(security.hasPrivilege(any(), eq(SmartPrivileges.SMART_ADMIN), eq("r"), eq(null))).thenReturn(true);
        when(security.hasPrivilege(any(), eq(SmartPrivileges.EREFERRAL_ADMIN), eq("r"), eq(null))).thenReturn(true);
        when(admin.platformConfig(staff)).thenReturn(config);
        try {
            PageRequests.clear();
            PageRequests.request(request);
            PageRequests.response(response);
            assertThat(new ViewSmartClientsController(security, providerOf(admin)).execute()).isEqualTo("success");
            assertThat(request.getAttribute("smartConfig")).isSameAs(config);
            assertThat(request.getAttribute("canWriteSmart")).isEqualTo(false);
            new ViewEReferralSettingsController(security, new SmartFeatureAvailability(() -> "BC"), providerOf(referral), providerOf(messages),
                    providerOf(org.mockito.Mockito.mock(io.github.carlos_emr.carlos.integration.ereferral.service.EReferralPartnerCredentialService.class))).execute();
            assertThat(response.getStatus()).isEqualTo(404);
            verifyNoInteractions(referral, messages);
        } finally {
            PageRequests.clear();
        }
    }
}
