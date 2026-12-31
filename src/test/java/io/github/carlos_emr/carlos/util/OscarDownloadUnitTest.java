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
package io.github.carlos_emr.carlos.util;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentMatchers;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.List;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("OscarDownload filename validation")
@Tag("unit")
@Tag("security")
class OscarDownloadUnitTest {

    private SecurityInfoManager security;
    private BillActivityDao billActivityDao;
    private ProviderDataDao providerDataDao;
    private SiteDao siteDao;
    private ProviderDao providerDao;
    private MockedStatic<SpringUtils> spring;
    private MockedStatic<LogAction> logAction;
    private Object previousHomeDir;
    private Object previousDocumentDir;
    private Object previousRegion;

    @TempDir
    Path tempDir;

    @BeforeEach
    void permitExistingIntegrityFixtures() {
        var config = CarlosProperties.getInstance();
        previousHomeDir = config.get("HOME_DIR");
        previousDocumentDir = config.get("DOCUMENT_DIR");
        previousRegion = config.get("billregion");
        config.put("HOME_DIR", tempDir.toString());
        config.put("DOCUMENT_DIR", tempDir.toString());
        config.put("billregion", "ON");

        security = Mockito.mock(SecurityInfoManager.class);
        billActivityDao = Mockito.mock(BillActivityDao.class);
        providerDataDao = Mockito.mock(ProviderDataDao.class);
        siteDao = Mockito.mock(SiteDao.class);
        providerDao = Mockito.mock(ProviderDao.class);

        spring = Mockito.mockStatic(SpringUtils.class);
        spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
        spring.when(() -> SpringUtils.getBean(BillActivityDao.class)).thenReturn(billActivityDao);
        spring.when(() -> SpringUtils.getBean(ProviderDataDao.class)).thenReturn(providerDataDao);
        spring.when(() -> SpringUtils.getBean(SiteDao.class)).thenReturn(siteDao);
        spring.when(() -> SpringUtils.getBean(ProviderDao.class)).thenReturn(providerDao);
        logAction = Mockito.mockStatic(LogAction.class);
    }

    @AfterEach
    void closeSpring() {
        logAction.close();
        spring.close();
        var config = CarlosProperties.getInstance();
        if (previousHomeDir == null) config.remove("HOME_DIR"); else config.put("HOME_DIR", previousHomeDir);
        if (previousDocumentDir == null) config.remove("DOCUMENT_DIR"); else config.put("DOCUMENT_DIR", previousDocumentDir);
        if (previousRegion == null) config.remove("billregion"); else config.put("billregion", previousRegion);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "unknown"})
    void shouldRefuseMissingOrUnknownSessionDirectoryKeys_beforeOpeningAFile(String mode) throws Exception {
        var request = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        request.addParameter("filename", "report.bin");
        if ("unknown".equals(mode)) request.addParameter("homepath", "not-an-approved-key");
        request.getSession().setAttribute("user", "999998");
        var response = new MockHttpServletResponse();
        new OscarDownload().service(request, response);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getHeader("Content-Disposition")).isNull();
    }

    @Test
    void shouldRefuseAnExistingDownloadBeforeAUserSignsIn() throws Exception {
        String filename = "synthetic-before-login.txt";
        Files.writeString(tempDir.resolve(filename), "synthetic file");
        var request = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        request.getSession().setAttribute("homepath", tempDir.toString());
        request.setParameter("homepath", "homepath");
        request.setParameter("filename", filename);
        var response = new MockHttpServletResponse();

        new OscarDownload().service(request, response);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldRefuseANonDirectorySessionPath_beforeOpeningAFile() throws Exception {
        var request = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        request.addParameter("filename", "report.bin");
        request.addParameter("homepath", "homepath");
        request.getSession().setAttribute("user", "999998");
        request.getSession().setAttribute("homepath", Files.writeString(tempDir.resolve("not-a-directory"), "fixture").toString());
        var response = new MockHttpServletResponse();
        new OscarDownload().service(request, response);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getHeader("Content-Disposition")).isNull();
    }

    @Test
    @DisplayName("should reject GET when filename is hidden")
    void shouldRejectGet_whenFilenameIsHidden() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        request.addParameter("filename", ".env");
        request.addParameter("homepath", "homepath");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new OscarDownload().service(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @DisplayName("should reject GET when filename contains path components")
    @ValueSource(strings = {"../report.txt", "..\\report.txt", "/tmp/report.txt"})
    void shouldRejectGet_whenFilenameContainsPathComponents(String filename) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        request.addParameter("filename", filename);
        request.addParameter("homepath", "homepath");
        request.getSession().setAttribute("homepath", tempDir.toString());
        request.getSession().setAttribute("user", "999998");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new OscarDownload().service(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    /** Claim files for OHIP lie in the same directory and are sent by the page of the claim files, which knows the owners. */
    @ParameterizedTest
    @ValueSource(strings = {"ON", "ON ", " on", "", "unsupported", "ＢＣ", "BÇ"})
    void shouldSendNoBillingFile_whenTheClinicDoesNotBillThroughTeleplan(String region) throws Exception {
        CarlosProperties.getInstance().put("billregion", region);
        Files.writeString(tempDir.resolve("mixed.001"), "synthetic claim file");
        for (String key : List.of("homepath", "ohipdownload")) {
            var request = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
            request.getSession().setAttribute("user", "999998");
            request.getSession().setAttribute(key, tempDir.toString());
            request.addParameter("homepath", key);
            request.addParameter("filename", "mixed.001");
            var response = new MockHttpServletResponse();

            new OscarDownload().service(request, response);

            assertThat(response.getStatus()).as(key).isEqualTo(key.equals("ohipdownload") ? 400 : 403);
            assertThat(response.getHeader("Content-Disposition")).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
        }
        logAction.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"BC", "Bc", "bC", " bc "})
    void shouldSendATeleplanFile_whenTheProvinceIsBritishColumbia(String region) throws Exception {
        CarlosProperties.getInstance().put("billregion", region);
        String name = "teleplan.001";
        Files.writeString(tempDir.resolve(name), "synthetic-download-payload");
        var request = teleplanRequest(name);
        var response = new MockHttpServletResponse();
        new OscarDownload().service(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("synthetic-download-payload");
        logAction.verify(() -> LogAction.addLog(ArgumentMatchers.any(), ArgumentMatchers.eq(LogConst.READ),
                ArgumentMatchers.anyString(), ArgumentMatchers.eq(name), ArgumentMatchers.any()));
    }

    /** A request of a user who may read the Teleplan files, and a batch with this file. */
    private MockHttpServletRequest teleplanRequest(String name) {
        var login = new LoggedInInfo(); // without a provider: the audit entry names the user of the session
        Mockito.when(security.hasPrivilege(login, "_admin.billing", "r", null)).thenReturn(true);
        BillActivity batch = new BillActivity();
        batch.setOhipFilename(name);
        batch.setProviderOhipNo("11111");
        Mockito.when(billActivityDao.findCurrentByFilename(name)).thenReturn(List.of(batch));
        var request = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        request.getSession().setAttribute("user", "999998");
        request.getSession().setAttribute("homepath", tempDir.toString());
        request.addParameter("homepath", "homepath");
        request.addParameter("filename", name);
        return request;
    }

    /** The files of the overnight check of health cards have an address of their own. */
    @ParameterizedTest
    @ValueSource(strings = {"ON", "BC"})
    void shouldKnowNoKey_forOtherDirectoriesOfTheSession(String region) throws Exception {
        CarlosProperties.getInstance().put("billregion", region);
        Files.writeString(tempDir.resolve("patient-chart.pdf"), "SYNTHETIC-CHART-PHI");
        var request = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
        request.getSession().setAttribute("user", "999998");
        request.getSession().setAttribute("obecdownload", tempDir.toString());
        request.addParameter("homepath", "obecdownload");
        request.addParameter("filename", "patient-chart.pdf");
        var response = new MockHttpServletResponse();
        new OscarDownload().service(request, response);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        logAction.verifyNoInteractions();
    }

    @Test
    void shouldRefuseBcTeleplanDownload_whenUnrecordedOrOutsideProviderScope() throws Exception {
        var config = CarlosProperties.getInstance();
        config.put("billregion", "BC");
        config.put("HOME_DIR", tempDir.toString());
        Files.writeString(tempDir.resolve("unrecorded.txt"), "SYNTHETIC-UNRECORDED");
        Files.writeString(tempDir.resolve("HA22222_001.htm"), "SYNTHETIC-OTHER-PROVIDER");

        var login = Mockito.mock(LoggedInInfo.class);
        Mockito.when(login.getLoggedInProviderNo()).thenReturn("100001");
        Mockito.when(security.hasPrivilege(login, "_billing", "r", null)).thenReturn(true);
        Mockito.when(security.hasPrivilege(login, "_admin.billing", "r", null)).thenReturn(false);
        ProviderData ownProvider = new ProviderData();
        ownProvider.set("100001");
        ownProvider.setOhipNo("11111");
        Mockito.when(providerDataDao.findByProviderNo("100001")).thenReturn(ownProvider);
        BillActivity otherBatch = new BillActivity();
        otherBatch.setHtmlFilename("HA22222_001.htm");
        otherBatch.setProviderOhipNo("22222");
        otherBatch.setCreator("200002");
        Mockito.when(billActivityDao.findCurrentByFilename("HA22222_001.htm")).thenReturn(List.of(otherBatch));
        Mockito.when(billActivityDao.findCurrentByFilename("unrecorded.txt")).thenReturn(List.of());

        for (String name : List.of("unrecorded.txt", "HA22222_001.htm")) {
            var req = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
            LoggedInInfo.setLoggedInInfoIntoSession(req.getSession(), login);
            req.getSession().setAttribute("user", "100001");
            req.getSession().setAttribute("homepath", tempDir.toString());
            req.addParameter("homepath", "homepath");
            req.addParameter("filename", name);
            var resp = new MockHttpServletResponse();
            new OscarDownload().service(req, resp);
            assertThat(resp.getStatus()).as(name).isEqualTo(403);
            assertThat(resp.getContentAsByteArray()).isEmpty();
        }
    }

    @Test
    void shouldRefuseHomepathKey_whenSessionDirectoryIsOutsideHomeDir() throws Exception {
        Path otherDir = Files.createDirectories(tempDir.resolve("unrelated"));
        Files.writeString(otherDir.resolve("secret.txt"), "SYNTHETIC-SECRET");
        var req = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        req.getSession().setAttribute("user", "999998");
        req.getSession().setAttribute("homepath", otherDir.toString());
        req.addParameter("homepath", "homepath");
        req.addParameter("filename", "secret.txt");
        var resp = new MockHttpServletResponse();
        new OscarDownload().service(req, resp);
        assertThat(resp.getStatus()).isEqualTo(403);
        assertThat(resp.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldRefuseBcTeleplanDownload_whenMissingBillingReadOrBillActivityDao() throws Exception {
        var config = CarlosProperties.getInstance();
        config.put("billregion", "BC");
        config.put("HOME_DIR", tempDir.toString());
        Files.writeString(tempDir.resolve("HA0001.001"), "SYNTHETIC-BC");

        var login = Mockito.mock(LoggedInInfo.class);
        Mockito.when(login.getLoggedInProviderNo()).thenReturn("100001");
        Mockito.when(security.hasPrivilege(login, "_billing", "r", null)).thenReturn(false);
        Mockito.when(security.hasPrivilege(login, "_admin.billing", "r", null)).thenReturn(false);

        var noPrivReq = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        LoggedInInfo.setLoggedInInfoIntoSession(noPrivReq.getSession(), login);
        noPrivReq.getSession().setAttribute("user", "100001");
        noPrivReq.getSession().setAttribute("homepath", tempDir.toString());
        noPrivReq.addParameter("homepath", "homepath");
        noPrivReq.addParameter("filename", "HA0001.001");
        var noPrivResp = new MockHttpServletResponse();
        new OscarDownload().service(noPrivReq, noPrivResp);
        assertThat(noPrivResp.getStatus()).isEqualTo(403);

        Mockito.when(security.hasPrivilege(login, "_admin.billing", "r", null)).thenReturn(true);
        spring.when(() -> SpringUtils.getBean(BillActivityDao.class)).thenReturn(null);
        var noDaoResp = new MockHttpServletResponse();
        new OscarDownload().service(noPrivReq, noDaoResp);
        assertThat(noDaoResp.getStatus()).isEqualTo(403);
    }

    @Test
    void shouldReturnNotFoundForMissingOrSymlinkRegularFile_andFallbackAuditToSessionUser() throws Exception {
        CarlosProperties.getInstance().put("billregion", "BC");
        Files.createSymbolicLink(tempDir.resolve("HA0002.001"), Files.writeString(tempDir.resolve("HA0003.001"), "SYNTHETIC-BC-OK"));
        for (String name : List.of("HA0001.001", "HA0002.001")) {
            var refused = new MockHttpServletResponse();
            new OscarDownload().service(teleplanRequest(name), refused);
            assertThat(refused.getStatus()).as(name).isEqualTo(404);
            assertThat(refused.getContentAsByteArray()).isEmpty();
        }
        logAction.verifyNoInteractions();

        var response = new MockHttpServletResponse();
        new OscarDownload().service(teleplanRequest("HA0003.001"), response);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("SYNTHETIC-BC-OK");
        logAction.verify(() -> LogAction.addLog(ArgumentMatchers.eq("999998"), ArgumentMatchers.eq(LogConst.READ),
                ArgumentMatchers.eq(LogConst.CON_BILLING), ArgumentMatchers.eq("HA0003.001"), ArgumentMatchers.any()));
    }

    @Test
    void shouldEnforceAllBcGuardBranches_withInvalidCredentialsOrNames() throws Exception {
        var config = CarlosProperties.getInstance();

        // login == null -> 403, normalized rawFilename -> 403, invalid type -> 400, mismatched type -> 403
        config.put("billregion", "BC");
        config.put("HOME_DIR", tempDir.toString());
        Files.writeString(tempDir.resolve("HA0009.001"), "SYNTHETIC-BC-GUARD");
        Files.writeString(tempDir.resolve("HA0009.htm"), "<html>guard</html>");
        var bcNoLoginReq = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        bcNoLoginReq.getSession().setAttribute("user", "100001");
        bcNoLoginReq.getSession().setAttribute("homepath", tempDir.toString());
        bcNoLoginReq.addParameter("homepath", "homepath");
        bcNoLoginReq.addParameter("filename", "HA0009.001");
        var bcNoLoginResp = new MockHttpServletResponse();
        new OscarDownload().service(bcNoLoginReq, bcNoLoginResp);
        assertThat(bcNoLoginResp.getStatus()).isEqualTo(403);

        var bcLogin = Mockito.mock(LoggedInInfo.class);
        Mockito.when(bcLogin.getLoggedInProviderNo()).thenReturn("100001");
        Mockito.when(security.hasPrivilege(bcLogin, "_admin.billing", "r", null)).thenReturn(true);
        BillActivity htmlBatch = new BillActivity();
        htmlBatch.setOhipFilename("HA0009.001");
        htmlBatch.setHtmlFilename("HA0009.htm");
        htmlBatch.setProviderOhipNo("11111");
        htmlBatch.setCreator("100001");
        Mockito.when(billActivityDao.findCurrentByFilename("HA0009.htm")).thenReturn(List.of(htmlBatch));
        // The trimmed name is a permitted batch file, so only the raw-name guard can refuse the padded one.
        Mockito.when(billActivityDao.findCurrentByFilename("HA0009.001")).thenReturn(List.of(htmlBatch));
        LoggedInInfo.setLoggedInInfoIntoSession(bcNoLoginReq.getSession(), bcLogin);

        Mockito.clearInvocations(billActivityDao);
        bcNoLoginReq.setParameter("filename", " HA0009.001");
        var bcNormResp = new MockHttpServletResponse();
        new OscarDownload().service(bcNoLoginReq, bcNormResp);
        assertThat(bcNormResp.getStatus()).isEqualTo(403);
        Mockito.verifyNoInteractions(billActivityDao);

        // Control: the exact name is served, so the refusal above came from the raw-name guard.
        bcNoLoginReq.setParameter("filename", "HA0009.001");
        var bcExactResp = new MockHttpServletResponse();
        new OscarDownload().service(bcNoLoginReq, bcExactResp);
        assertThat(bcExactResp.getStatus()).isEqualTo(200);
        assertThat(bcExactResp.getContentAsString()).isEqualTo("SYNTHETIC-BC-GUARD");

        // Unrecognized type parameter returns HTTP 400.
        bcNoLoginReq.setParameter("filename", "HA0009.htm");
        bcNoLoginReq.setParameter("type", "bogus");
        var badTypeResp = new MockHttpServletResponse();
        new OscarDownload().service(bcNoLoginReq, badTypeResp);
        assertThat(badTypeResp.getStatus()).isEqualTo(400);

        // Requesting HTML file with type=msp returns HTTP 403.
        bcNoLoginReq.setParameter("type", "msp");
        var wrongTypeResp = new MockHttpServletResponse();
        new OscarDownload().service(bcNoLoginReq, wrongTypeResp);
        assertThat(wrongTypeResp.getStatus()).isEqualTo(403);

        // Requesting HTML file with type=html succeeds (HTTP 200).
        bcNoLoginReq.setParameter("type", "html");
        var rightTypeResp = new MockHttpServletResponse();
        new OscarDownload().service(bcNoLoginReq, rightTypeResp);
        assertThat(rightTypeResp.getStatus()).isEqualTo(200);
        assertThat(rightTypeResp.getContentAsString()).isEqualTo("<html>guard</html>");
    }
}
