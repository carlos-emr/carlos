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
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.util.List;

import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ViewBillingTeleplanGroupReport2Action;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ViewGenTeleplanGroupReport2Action;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link BcTeleplanAccessValidator}, {@link ViewBillingTeleplanGroupReport2Action},
 * and {@link ViewGenTeleplanGroupReport2Action}.
 *
 * @since 2026-12-06
 */
@DisplayName("BC Teleplan access validation and scoping")
@Tag("unit")
@Tag("billing")
@Tag("security")
class BcTeleplanAccessValidatorUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager security;
    private ProviderDataDao providerDataDao;
    private SiteDao siteDao;
    private ProviderDao providerDao;
    private LegacyBcTeleplanExportService exportService;
    private LoggedInInfo login;

    @BeforeEach
    void setUp() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        providerDataDao = createAndRegisterMock(ProviderDataDao.class);
        siteDao = createAndRegisterMock(SiteDao.class);
        providerDao = createAndRegisterMock(ProviderDao.class);
        exportService = createAndRegisterMock(LegacyBcTeleplanExportService.class);
        login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("100001");
        ProviderData ownProvider = provider("100001", "11111");
        when(providerDataDao.findByProviderNo("100001")).thenReturn(ownProvider);
        when(providerDataDao.findByProviderNo("200002")).thenReturn(provider("200002", "22222"));
        when(providerDao.getBillableProvidersByOHIPNo("11111")).thenReturn(List.of(billableProvider("100001", "11111")));
        when(providerDao.getBillableProvidersByOHIPNo("22222")).thenReturn(List.of(billableProvider("200002", "22222")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"_report", "_admin.reporting", "_admin"})
    @DisplayName("should refuse ViewBillingTeleplanGroupReport when caller only has reporting or generic admin read")
    void shouldRefuseGroupReportView_whenCallerLacksBillingRead(String grantedObject) {
        when(security.hasPrivilege(login, grantedObject, "r", null)).thenReturn(true);
        var request = new MockHttpServletRequest("GET", "/billing/CA/BC/ViewBillingTeleplanGroupReport");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);

        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);

            assertThatThrownBy(() -> new ViewBillingTeleplanGroupReport2Action().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("_admin.billing");
        }
    }

    @Test
    @DisplayName("should grant scoped access to ViewBillingTeleplanGroupReport for plain _billing r")
    void shouldScopeGroupReportView_whenCallerHasBillingReadWithoutAdminBilling() throws Exception {
        when(security.hasPrivilege(login, "_billing", "r", null)).thenReturn(true);
        var request = new MockHttpServletRequest("GET", "/billing/CA/BC/ViewBillingTeleplanGroupReport");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);

        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);

            assertThat(new ViewBillingTeleplanGroupReport2Action().execute()).isEqualTo("success");
        }

        var scope = (BcTeleplanAccessValidator.Scope) request.getAttribute(ViewBillingTeleplanGroupReport2Action.SCOPE_ATTRIBUTE);
        assertThat(scope.unrestricted()).isFalse();
        assertThat(scope.permitsOhipNo("11111")).isTrue();
        assertThat(scope.permitsOhipNo("22222")).isFalse();
        assertThat(request.getAttribute(ViewBillingTeleplanGroupReport2Action.CAN_GENERATE_ALL_ATTRIBUTE)).isEqualTo(false);
        // Read access lists the caller's archive but offers no provider the generator would accept.
        var readOnlyGenerate = (BcTeleplanAccessValidator.Scope) request.getAttribute(
                ViewBillingTeleplanGroupReport2Action.GENERATE_SCOPE_ATTRIBUTE);
        assertThat(readOnlyGenerate.permitsOhipNo("11111")).isFalse();

        when(security.hasPrivilege(login, "_billing", "w", null)).thenReturn(true);
        var writerRequest = new MockHttpServletRequest("GET", "/billing/CA/BC/ViewBillingTeleplanGroupReport");
        LoggedInInfo.setLoggedInInfoIntoSession(writerRequest.getSession(), login);
        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(writerRequest);

            assertThat(new ViewBillingTeleplanGroupReport2Action().execute()).isEqualTo("success");
        }
        var generate = (BcTeleplanAccessValidator.Scope) writerRequest.getAttribute(
                ViewBillingTeleplanGroupReport2Action.GENERATE_SCOPE_ATTRIBUTE);
        assertThat(generate.unrestricted()).isFalse();
        assertThat(generate.permitsOhipNo("11111")).isTrue();
        assertThat(generate.permitsOhipNo("22222")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"all", "22222,00|0000"})
    @DisplayName("should refuse ViewGenTeleplanGroupReport for all or another provider without _admin.billing w")
    void shouldRefuseCrossProviderGeneration_whenCallerOnlyHasBillingWrite(String providersParam) {
        when(security.hasPrivilege(login, "_billing", "w", null)).thenReturn(true);
        var request = new MockHttpServletRequest("POST", "/billing/CA/BC/ViewGenTeleplanGroupReport");
        request.setParameter("providers", providersParam);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);

        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

            assertThatThrownBy(() -> new ViewGenTeleplanGroupReport2Action().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing)");
            verifyNoInteractions(exportService);
        }
    }

    @Test
    @DisplayName("should refuse ViewGenTeleplanGroupReport when session has no LoggedInInfo")
    void shouldRefuseGeneration_whenSessionHasNoLoggedInInfo() {
        var request = new MockHttpServletRequest("POST", "/billing/CA/BC/ViewGenTeleplanGroupReport");
        request.setParameter("providers", "11111,00|0000");

        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

            assertThatThrownBy(() -> new ViewGenTeleplanGroupReport2Action().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing)");
            verifyNoInteractions(exportService);
        }
    }

    @Test
    @DisplayName("should permit ViewGenTeleplanGroupReport for caller's own provider with _billing w")
    void shouldPermitOwnProviderGeneration_whenCallerHasBillingWrite() throws Exception {
        when(security.hasPrivilege(login, "_billing", "w", null)).thenReturn(true);
        var request = new MockHttpServletRequest("POST", "/billing/CA/BC/ViewGenTeleplanGroupReport");
        request.setParameter("providers", "11111,00|0000");
        request.setParameter("monthCode", "A");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);

        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

            assertThat(new ViewGenTeleplanGroupReport2Action().execute()).isEqualTo("success");
            var scope = org.mockito.ArgumentCaptor.forClass(BcTeleplanAccessValidator.Scope.class);
            verify(exportService).generate(any(), eq("100001"), scope.capture());
            // The generator checks every claim line against the caller's own practitioner identity.
            assertThat(scope.getValue().unrestricted()).isFalse();
            assertThat(scope.getValue().permitsOhipNo("11111")).isTrue();
            assertThat(scope.getValue().permitsOhipNo("22222")).isFalse();
        }
    }

    @Test
    @DisplayName("should resolve the generation write scope from billing write privileges only")
    void shouldResolveGenerateScope_fromBillingWritePrivileges() {
        assertThat(BcTeleplanAccessValidator.resolveGenerateScope(null, login, providerDataDao, siteDao, providerDao)
                .permitsOhipNo("11111")).isFalse();
        assertThat(BcTeleplanAccessValidator.resolveGenerateScope(security, null, providerDataDao, siteDao, providerDao)
                .permitsOhipNo("11111")).isFalse();

        // Read access alone never yields a scope that can commit claims.
        when(security.hasPrivilege(login, "_billing", "r", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_admin.billing", "r", null)).thenReturn(true);
        var readOnly = BcTeleplanAccessValidator.resolveGenerateScope(security, login, providerDataDao, siteDao, providerDao);
        assertThat(readOnly.unrestricted()).isFalse();
        assertThat(readOnly.permitsOhipNo("11111")).isFalse();

        when(security.hasPrivilege(login, "_billing", "w", null)).thenReturn(true);
        var own = BcTeleplanAccessValidator.resolveGenerateScope(security, login, providerDataDao, siteDao, providerDao);
        assertThat(own.unrestricted()).isFalse();
        assertThat(own.permitsOhipNo("11111")).isTrue();
        assertThat(own.permitsOhipNo("22222")).isFalse();
        assertThat(own.permitsOhipNo(null)).isFalse();
        assertThat(own.permitsOhipNo(" ")).isFalse();

        when(security.hasPrivilege(login, "_admin.billing", "w", null)).thenReturn(true);
        var admin = BcTeleplanAccessValidator.resolveGenerateScope(security, login, providerDataDao, siteDao, providerDao);
        assertThat(admin.unrestricted()).isTrue();
        assertThat(admin.permitsOhipNo("22222")).isTrue();

        // A team restriction narrows even a billing administrator to the restricted provider history.
        when(security.hasPrivilege(login, "_team_access_privacy", "r", null)).thenReturn(true);
        var restrictedAdmin = BcTeleplanAccessValidator.resolveGenerateScope(security, login, providerDataDao, siteDao, providerDao);
        assertThat(restrictedAdmin.unrestricted()).isFalse();
        assertThat(restrictedAdmin.permitsOhipNo("22222")).isFalse();
    }

    @Test
    @DisplayName("should list a provider's own HTML report when the shared MSP file is outside scope")
    void shouldDecideEachListedFileIndependently_whenTheMspFileIsShared() {
        when(security.hasPrivilege(login, "_billing", "r", null)).thenReturn(true);
        BcTeleplanAccessValidator.Scope scope = BcTeleplanAccessValidator.resolveReadScope(security, login, providerDataDao);
        BillActivity ownBatch = batch("HA0001.001", "HA11111_001.htm", "11111", "100001");
        BillActivity otherBatch = batch("HA0001.001", "HA22222_001.htm", "22222", "200002");
        // The generator records the whole group on every row that references the shared claim file.
        ownBatch.recordTeleplanMspPractitioners(List.of("11111", "22222"));
        otherBatch.recordTeleplanMspPractitioners(List.of("11111", "22222"));
        var current = new java.util.HashMap<String, List<BillActivity>>();
        current.put("HA0001.001", List.of(ownBatch, otherBatch));
        current.put("HA11111_001.htm", List.of(ownBatch));
        current.put("HA22222_001.htm", List.of(otherBatch));
        java.util.function.Function<String, List<BillActivity>> lookup = name -> current.getOrDefault(name, List.of());

        assertThat(BcTeleplanAccessValidator.permitsListedDownload("HA0001.001",
                BcTeleplanAccessValidator.ReportType.MSP, lookup, scope)).isFalse();
        assertThat(BcTeleplanAccessValidator.permitsListedDownload("HA11111_001.htm",
                BcTeleplanAccessValidator.ReportType.HTML, lookup, scope)).isTrue();
        assertThat(BcTeleplanAccessValidator.permitsListedDownload("HA22222_001.htm",
                BcTeleplanAccessValidator.ReportType.HTML, lookup, scope)).isFalse();
        // The row-level check that used to hide the whole row refuses the batch the page must now show.
        assertThat(BcTeleplanAccessValidator.permitsBatch(ownBatch, scope)).isFalse();

        // Type binding still applies, and missing or unknown files never produce a link.
        assertThat(BcTeleplanAccessValidator.permitsListedDownload("HA11111_001.htm",
                BcTeleplanAccessValidator.ReportType.MSP, lookup, scope)).isFalse();
        assertThat(BcTeleplanAccessValidator.permitsListedDownload("HA9.001",
                BcTeleplanAccessValidator.ReportType.MSP, lookup, scope)).isFalse();
        assertThat(BcTeleplanAccessValidator.permitsListedDownload(null,
                BcTeleplanAccessValidator.ReportType.HTML, lookup, scope)).isFalse();
        assertThat(BcTeleplanAccessValidator.permitsListedDownload("HA11111_001.htm",
                BcTeleplanAccessValidator.ReportType.HTML, null, scope)).isFalse();
    }

    @Test
    @DisplayName("should bind downloads to report type and reject shared multi-provider files outside scope")
    void shouldEnforceReportTypeAndMultiProviderScope_whenValidatingDownload() {
        when(security.hasPrivilege(login, "_billing", "r", null)).thenReturn(true);
        BcTeleplanAccessValidator.Scope scope = BcTeleplanAccessValidator.resolveReadScope(security, login, providerDataDao);

        BillActivity ownBatch = batch("HA0001.001", "HA11111_001.htm", "11111", "100001");
        BillActivity otherBatch = batch("HA0001.001", "HA22222_001.htm", "22222", "200002");

        // Own HTML report allowed for HTML and ANY, rejected for MSP type mismatch.
        assertThat(BcTeleplanAccessValidator.permitsDownload("HA11111_001.htm", List.of(ownBatch),
                BcTeleplanAccessValidator.ReportType.HTML, scope)).isTrue();
        assertThat(BcTeleplanAccessValidator.permitsDownload("HA11111_001.htm", List.of(ownBatch),
                BcTeleplanAccessValidator.ReportType.MSP, scope)).isFalse();

        // Shared group MSP file containing another provider's claims must be denied to a single provider.
        assertThat(BcTeleplanAccessValidator.permitsDownload("HA0001.001", List.of(ownBatch, otherBatch),
                BcTeleplanAccessValidator.ReportType.MSP, scope)).isFalse();
    }

    @Test
    @DisplayName("should enforce site restriction even for _admin.billing holders when multisite privacy is enabled")
    void shouldEnforceSiteScope_whenMultisitePrivacyRestrictsBillingAdmin() {
        when(security.hasPrivilege(login, "_admin.billing", "r", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_site_access_privacy", "r", null)).thenReturn(true);
        when(providerDataDao.findByProviderSite("100001")).thenReturn(List.of(provider("100001", "11111")));
        when(siteDao.getActiveSitesByProviderNo("100001")).thenReturn(List.of(site(1, "Site A", (byte) 1)));

        try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

            BcTeleplanAccessValidator.Scope scope = BcTeleplanAccessValidator.resolveReadScope(
                    security, login, providerDataDao, siteDao, providerDao);
            assertThat(scope.unrestricted()).isFalse();
            assertThat(scope.permitsOhipNo("11111")).isTrue();
            assertThat(scope.permitsOhipNo("22222")).isFalse();
        }
    }

    @Test
    @DisplayName("should exclude providers sharing only an inactive site under _site_access_privacy")
    void shouldExcludeInactiveSiteProviders_whenSitePrivacyRestrictsBillingAdmin() {
        when(security.hasPrivilege(login, "_admin.billing", "r", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_site_access_privacy", "r", null)).thenReturn(true);
        when(providerDataDao.findByProviderSite("100001"))
                .thenReturn(List.of(provider("100001", "11111"), provider("200002", "22222"), provider("300003", "33333")));
        when(providerDataDao.findByProviderNo("300003")).thenReturn(provider("300003", "33333"));
        when(providerDao.getBillableProvidersByOHIPNo("33333")).thenReturn(List.of(billableProvider("300003", "33333")));

        Site activeSiteA = site(1, "Active Site A", (byte) 1);
        Site inactiveLegacySite = site(2, "Retired Site B", (byte) 0);
        when(siteDao.getActiveSitesByProviderNo("100001")).thenReturn(List.of(activeSiteA, inactiveLegacySite));
        // Provider 200002 only shares the deactivated site; Provider 300003 shares the active site.
        when(siteDao.getActiveSitesByProviderNo("200002")).thenReturn(List.of(inactiveLegacySite));
        when(siteDao.getActiveSitesByProviderNo("300003")).thenReturn(List.of(activeSiteA));

        try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

            BcTeleplanAccessValidator.Scope scope = BcTeleplanAccessValidator.resolveReadScope(
                    security, login, providerDataDao, siteDao, providerDao);
            assertThat(scope.unrestricted()).isFalse();
            assertThat(scope.permitsProviderNo("100001")).isTrue();
            assertThat(scope.permitsProviderNo("300003")).isTrue();
            assertThat(scope.permitsProviderNo("200002")).isFalse();
            assertThat(scope.permitsOhipNo("11111")).isTrue();
            assertThat(scope.permitsOhipNo("33333")).isTrue();
            assertThat(scope.permitsOhipNo("22222")).isFalse();
        }
    }

    @Test
    @DisplayName("should fail closed on blank or all providerOhipNo even when batch creator is in scope")
    void shouldRefuseClinicWideOrBlankOhipBatches_whenCallerScopeIsRestricted() {
        when(security.hasPrivilege(login, "_billing", "r", null)).thenReturn(true);
        BcTeleplanAccessValidator.Scope restrictedScope = BcTeleplanAccessValidator.resolveReadScope(
                security, login, providerDataDao, siteDao, providerDao);

        for (String unscopedOhip : new String[] {null, "", "   ", "all", "ALL"}) {
            BillActivity clinicWide = batch("HA9999.001", "HA9999.htm", unscopedOhip, "100001");
            assertThat(BcTeleplanAccessValidator.permitsBatch(clinicWide, restrictedScope))
                    .as("unscoped batch with providerOhipNo=%s must fail closed for restricted scope", unscopedOhip)
                    .isFalse();
            assertThat(BcTeleplanAccessValidator.permitsDownload("HA9999.001", List.of(clinicWide),
                    BcTeleplanAccessValidator.ReportType.MSP, restrictedScope)).isFalse();
        }

        // Unrestricted _admin.billing r still accesses clinic-wide batches.
        when(security.hasPrivilege(login, "_admin.billing", "r", null)).thenReturn(true);
        BcTeleplanAccessValidator.Scope unrestrictedScope = BcTeleplanAccessValidator.resolveReadScope(
                security, login, providerDataDao, siteDao, providerDao);
        BillActivity clinicWide = batch("HA9999.001", "HA9999.htm", "", "100001");
        assertThat(BcTeleplanAccessValidator.permitsBatch(clinicWide, unrestrictedScope)).isTrue();
    }

    @Test
    void shouldRequireAllVerifiedPractitioners_andRefuseUnverifiedHistoricalFiles() {
        var authorized = new BcTeleplanAccessValidator.Scope(false, java.util.Set.of(), java.util.Set.of("11111", "22222"));
        var firstOnly = new BcTeleplanAccessValidator.Scope(false, java.util.Set.of(), java.util.Set.of("11111"));
        var clinic = new BcTeleplanAccessValidator.Scope(true, java.util.Set.of(), java.util.Set.of());
        var batch = batch("HA0001.001", "HA11111_001.htm", "11111", "100001");
        batch.recordTeleplanMspPractitioners(List.of("11111", "22222"));
        batch.recordTeleplanHtmlPractitioners(List.of("11111", "22222"));
        for (var type : List.of(BcTeleplanAccessValidator.ReportType.MSP, BcTeleplanAccessValidator.ReportType.HTML)) {
            String filename = type == BcTeleplanAccessValidator.ReportType.MSP ? batch.getOhipFilename() : batch.getHtmlFilename();
            assertThat(BcTeleplanAccessValidator.permitsDownload(filename, List.of(batch), type, firstOnly)).isFalse();
            assertThat(BcTeleplanAccessValidator.permitsDownload(filename, List.of(batch), type, authorized)).isTrue();
        }

        batch.recordTeleplanHtmlPractitioners(List.of("11111"));
        assertThat(BcTeleplanAccessValidator.permitsDownload(batch.getHtmlFilename(), List.of(batch),
                BcTeleplanAccessValidator.ReportType.HTML, firstOnly)).isTrue();
        assertThat(BcTeleplanAccessValidator.permitsDownload(batch.getOhipFilename(), List.of(batch),
                BcTeleplanAccessValidator.ReportType.MSP, firstOnly)).isFalse();

        batch.recordTeleplanMspPractitioners(List.of());
        batch.recordTeleplanHtmlPractitioners(List.of());
        assertThat(BcTeleplanAccessValidator.permitsBatch(batch, authorized)).isFalse();
        assertThat(BcTeleplanAccessValidator.permitsBatch(batch, clinic)).isTrue();
        assertThat(BcTeleplanAccessValidator.permitsBatch(null, authorized)).isFalse();
        assertThat(BcTeleplanAccessValidator.permitsBatch(batch, null)).isFalse();

        batch.recordTeleplanMspPractitioners(List.of("11111", "00000"));
        assertThat(batch.getTeleplanMspPractitioners()).isEmpty();
    }

    @Test
    @DisplayName("should reject OHIP number shared with an out-of-scope provider for both download and generation")
    void shouldDenySharedOhipNumber_whenOutOfScopeProviderSharesSameNumber() {
        when(security.hasPrivilege(login, "_billing", "r", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_billing", "w", null)).thenReturn(true);
        // Provider 200002 (outside caller 100001's scope) shares OHIP number 11111.
        when(providerDao.getBillableProvidersByOHIPNo("11111")).thenReturn(List.of(
                billableProvider("100001", "11111"),
                billableProvider("200002", "11111")));

        BcTeleplanAccessValidator.Scope scope = BcTeleplanAccessValidator.resolveReadScope(
                security, login, providerDataDao, siteDao, providerDao);
        assertThat(scope.permitsOhipNo("11111")).isFalse();
        BillActivity ambiguousBatch = batch("HA0001.001", "HA11111_001.htm", "11111", "100001");
        assertThat(BcTeleplanAccessValidator.permitsBatch(ambiguousBatch, scope)).isFalse();

        assertThatThrownBy(() -> BcTeleplanAccessValidator.requireGeneratePrivilege(
                security, login, "11111,00|0000", providerDataDao, siteDao, providerDao))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.billing)");
    }

    @Test
    @DisplayName("should never place the 00000 placeholder practitioner in a restricted scope")
    void shouldExcludeUnassignedPractitioner_whenScopeIsRestricted() {
        when(security.hasPrivilege(login, "_billing", "r", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_billing", "w", null)).thenReturn(true);
        // The caller's own provider record carries the placeholder, and only the caller holds it.
        when(providerDataDao.findByProviderNo("100001")).thenReturn(provider("100001", " 00000 "));
        when(providerDao.getBillableProvidersByOHIPNo("00000")).thenReturn(List.of(billableProvider("100001", "00000")));

        var read = BcTeleplanAccessValidator.resolveReadScope(security, login, providerDataDao, siteDao, providerDao);
        var write = BcTeleplanAccessValidator.resolveGenerateScope(security, login, providerDataDao, siteDao, providerDao);

        assertThat(read.allowedOhipNos()).isEmpty();
        assertThat(write.allowedOhipNos()).isEmpty();
        assertThat(write.permitsOhipNo("00000")).isFalse();
        // A scope assembled with the placeholder still refuses it; an unrestricted scope is unchanged.
        var handBuilt = new BcTeleplanAccessValidator.Scope(false, java.util.Set.of("100001"), java.util.Set.of("00000", "11111"));
        assertThat(handBuilt.permitsOhipNo("00000")).isFalse();
        assertThat(handBuilt.permitsOhipNo(" 11111 ")).isTrue();
        assertThat(new BcTeleplanAccessValidator.Scope(true, java.util.Set.of(), java.util.Set.of()).permitsOhipNo("00000")).isTrue();
        assertThatThrownBy(() -> BcTeleplanAccessValidator.requireGeneratePrivilege(
                security, login, "00000,00|0000", providerDataDao, siteDao, providerDao))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.billing)");
    }

    @Test
    @DisplayName("should never widen non-admin _billing scope to another site provider when _site_access_privacy is set")
    void shouldKeepOwnProviderOnly_whenNonAdminBillingUserHasSiteAccessPrivacy() {
        when(security.hasPrivilege(login, "_billing", "r", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_billing", "w", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_site_access_privacy", "r", null)).thenReturn(true);
        when(providerDataDao.findByProviderSite("100001"))
                .thenReturn(List.of(provider("100001", "11111"), provider("200002", "22222")));
        when(siteDao.getActiveSitesByProviderNo("100001")).thenReturn(List.of(site(1, "Site A", (byte) 1)));

        try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

            BcTeleplanAccessValidator.Scope scope = BcTeleplanAccessValidator.resolveReadScope(
                    security, login, providerDataDao, siteDao, providerDao);
            assertThat(scope.unrestricted()).isFalse();
            assertThat(scope.permitsOhipNo("11111")).isTrue();
            assertThat(scope.permitsOhipNo("22222")).isFalse();

            assertThatThrownBy(() -> BcTeleplanAccessValidator.requireGeneratePrivilege(
                    security, login, "22222,00|0000", providerDataDao, siteDao, providerDao))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing)");
        }
    }

    @Test
    @DisplayName("should enforce canGenerateAll only for unrestricted _admin.billing w holders")
    void shouldAllowGenerateAll_whenCallerHasUnrestrictedAdminBillingWrite() {
        assertThat(BcTeleplanAccessValidator.canGenerateAll(null, login)).isFalse();
        assertThat(BcTeleplanAccessValidator.canGenerateAll(security, null)).isFalse();
        assertThat(BcTeleplanAccessValidator.canGenerateAll(security, login)).isFalse();

        when(security.hasPrivilege(login, "_admin.billing", "w", null)).thenReturn(true);
        assertThat(BcTeleplanAccessValidator.canGenerateAll(security, login)).isTrue();

        when(security.hasPrivilege(login, "_team_access_privacy", "r", null)).thenReturn(true);
        assertThat(BcTeleplanAccessValidator.canGenerateAll(security, login)).isFalse();
    }

    @Test
    @DisplayName("should parse valid report types using strict ASCII matching and reject unknown values")
    void shouldParseReportType_whenParameterProvided() {
        assertThat(BcTeleplanAccessValidator.parseReportType(null)).contains(BcTeleplanAccessValidator.ReportType.ANY);
        assertThat(BcTeleplanAccessValidator.parseReportType("msp")).contains(BcTeleplanAccessValidator.ReportType.MSP);
        assertThat(BcTeleplanAccessValidator.parseReportType("HTML")).contains(BcTeleplanAccessValidator.ReportType.HTML);
        assertThat(BcTeleplanAccessValidator.parseReportType("pdf")).isEmpty();
        assertThat(BcTeleplanAccessValidator.parseReportType("m\u017Fp")).isEmpty();
    }

    private static ProviderData provider(String providerNo, String ohipNo) {
        ProviderData pd = new ProviderData();
        pd.set(providerNo);
        pd.setOhipNo(ohipNo);
        return pd;
    }

    private static Provider billableProvider(String providerNo, String ohipNo) {
        Provider p = new Provider();
        p.setProviderNo(providerNo);
        p.setOhipNo(ohipNo);
        return p;
    }

    private static Site site(Integer id, String name, byte status) {
        Site site = new Site();
        site.setSiteId(id);
        site.setName(name);
        site.setStatus(status);
        return site;
    }

    private static BillActivity batch(String ohipFile, String htmlFile, String ohipNo, String creator) {
        BillActivity ba = new BillActivity();
        ba.setOhipFilename(ohipFile);
        ba.setHtmlFilename(htmlFile);
        ba.setProviderOhipNo(ohipNo);
        ba.recordTeleplanMspPractitioners(java.util.Collections.singletonList(ohipNo));
        ba.recordTeleplanHtmlPractitioners(java.util.Collections.singletonList(ohipNo));
        ba.setCreator(creator);
        return ba;
    }
}
