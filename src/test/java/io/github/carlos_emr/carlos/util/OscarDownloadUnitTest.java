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

import io.github.carlos_emr.carlos.report.pageUtil.ObecController;
import io.github.carlos_emr.carlos.utility.BoundedSessionAttributes;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnFileAccessService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnFileAccessService.DownloadAccess;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingFilenameImportDao;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentMatchers;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import java.io.IOException;
import java.io.FilterInputStream;
import java.io.InputStream;
import java.nio.file.Path;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.channels.FileChannel;
import java.nio.channels.Channels;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingFilenameImportDao;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingFilenameImportDao.FileReview;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingImportedFiles;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFileWriteException;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ObecData;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("OscarDownload filename validation")
@Tag("unit")
@Tag("security")
class OscarDownloadUnitTest {

    private BillingOnFileAccessService fileAccess;
    private BillingFilenameImportDao imports;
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

        fileAccess = Mockito.mock(BillingOnFileAccessService.class);
        imports = Mockito.mock(BillingFilenameImportDao.class);
        security = Mockito.mock(SecurityInfoManager.class);
        billActivityDao = Mockito.mock(BillActivityDao.class);
        providerDataDao = Mockito.mock(ProviderDataDao.class);
        siteDao = Mockito.mock(SiteDao.class);
        providerDao = Mockito.mock(ProviderDao.class);

        Mockito.when(fileAccess.downloadAccess(ArgumentMatchers.any(), ArgumentMatchers.anyString(),
                ArgumentMatchers.anyBoolean())).thenReturn(DownloadAccess.GRANTED);
        Mockito.when(fileAccess.canDownload(ArgumentMatchers.any(), ArgumentMatchers.anyString(),
                ArgumentMatchers.anyBoolean())).thenReturn(true);
        Mockito.doCallRealMethod().when(fileAccess).openScopedDownload(ArgumentMatchers.any());
        Mockito.when(security.hasPrivilege(ArgumentMatchers.any(), ArgumentMatchers.eq("_report"),
                ArgumentMatchers.eq("r"), ArgumentMatchers.isNull())).thenReturn(true);

        spring = Mockito.mockStatic(SpringUtils.class);
        spring.when(() -> SpringUtils.getBean(BillingFilenameImportDao.class)).thenReturn(imports);
        spring.when(() -> SpringUtils.getBean(BillingOnFileAccessService.class)).thenReturn(fileAccess);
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
        request.getSession().setAttribute("ohipdownload", tempDir.toString());
        request.setParameter("homepath", "ohipdownload");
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
        request.addParameter("homepath", "obecdownload");
        request.getSession().setAttribute("user", "999998");
        request.getSession().setAttribute("obecdownload", Files.writeString(tempDir.resolve("not-a-directory"), "fixture").toString());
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
        RecordingOscarDownload servlet = new RecordingOscarDownload();

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(servlet.transferCalled).isFalse();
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
        RecordingOscarDownload servlet = new RecordingOscarDownload();

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(servlet.transferCalled).isFalse();
    }

    @Test
    @DisplayName("should use normalized filename when filename contains spaces")
    void shouldUseNormalizedFilename_whenFilenameContainsSpaces() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        request.addParameter("filename", "report final.txt");
        request.addParameter("homepath", "homepath");
        request.getSession().setAttribute("homepath", tempDir.toString());
        request.getSession().setAttribute("user", "999998");
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingOscarDownload servlet = new RecordingOscarDownload();

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(servlet.transferCalled).isTrue();
        assertThat(servlet.transferDir).isEqualTo(tempDir.toString());
        assertThat(servlet.transferFilename).isEqualTo("report_final.txt");
    }

    @Test
    void shouldRefuseDownload_whenImportedFileIsAmbiguous() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        request.addParameter("filename", "o19-claim-2021-2-0.claim");
        request.addParameter("homepath", "ohipdownload");
        request.getSession().setAttribute("ohipdownload", tempDir.toString());
        request.getSession().setAttribute("user", "999998");
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingOscarDownload servlet = new RecordingOscarDownload();
        servlet.rejectBilling = true;
        servlet.service(request, response);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getErrorMessage()).contains("requires reconciliation");
        assertThat(servlet.transferCalled).isFalse();
    }

    @Test
    void shouldTransferDownload_whenImportedFileIsReviewed() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        request.addParameter("filename", "o19-claim-2021-2-0.claim");
        request.addParameter("homepath", "ohipdownload");
        request.getSession().setAttribute("ohipdownload", tempDir.toString());
        request.getSession().setAttribute("user", "999998");
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingOscarDownload servlet = new RecordingOscarDownload();
        servlet.service(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(servlet.billingChecked).isTrue();
        assertThat(servlet.transferCalled).isTrue();
    }

    /** Replaces the pathname at response opening; only the verified snapshot may be sent. */
    @Test
    void shouldServeReviewedBytes_whenBillingFileIsReplacedBeforeStreaming() throws Exception {
        String filename = "o19-claim-2021-2-0.claim";
        byte[] reviewedBytes = "reviewed submission".getBytes(StandardCharsets.UTF_8);
        Path file = tempDir.resolve(filename);
        Files.write(file, reviewedBytes);
        Path replacement = Files.writeString(tempDir.resolve("replacement"), "different unreviewed submission");
        String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(reviewedBytes));
        FileReview review = new FileReview("shared.001", filename, "reconciled", sha, "billing-admin", true);
        OscarDownload servlet = new OscarDownload() {
            @Override
            protected BillingImportedFiles.ReviewedFile reviewedBillingFile(String name, Path path) {
                return BillingImportedFiles.openReviewed(List.of(review), name, path);
            }
        };
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        request.addParameter("filename", filename);
        request.addParameter("homepath", "ohipdownload");
        request.getSession().setAttribute("ohipdownload", tempDir.toString());
        request.getSession().setAttribute("user", "999998");
        MockHttpServletResponse response = new MockHttpServletResponse() {
            @Override
            public ServletOutputStream getOutputStream() {
                try {
                    Files.move(replacement, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException failure) {
                    throw new java.io.UncheckedIOException(failure);
                }
                return super.getOutputStream();
            }
        };

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsByteArray()).isEqualTo(reviewedBytes);
        assertThat(response.getContentLengthLong()).isEqualTo(reviewedBytes.length);
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(Files.readString(file)).isEqualTo("different unreviewed submission");
    }

    @Test
    void shouldRefuseDownload_whenAlternateSessionKeyPointsToBillingDirectory() throws Exception {
        try (MockedStatic<CarlosProperties> properties =
                     Mockito.mockStatic(CarlosProperties.class)) {
            CarlosProperties props = Mockito.mock(CarlosProperties.class);
            Mockito.when(props.getProperty("HOME_DIR")).thenReturn(tempDir.toString());
            properties.when(CarlosProperties::getInstance).thenReturn(props);
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
            request.addParameter("filename", "shared.001");
            request.addParameter("homepath", "homepath");
            request.getSession().setAttribute("homepath", tempDir.resolve(".").toString());
            request.getSession().setAttribute("user", "999998");
            MockHttpServletResponse response = new MockHttpServletResponse();
            RecordingOscarDownload servlet = new RecordingOscarDownload();
            servlet.rejectBilling = true;
            servlet.service(request, response);
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(servlet.billingChecked).isTrue();
            assertThat(servlet.transferCalled).isFalse();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"ON ", " on", "", "unsupported", "ＢＣ", "BÇ"})
    void shouldRefuseUnownedBillingFileBeforeResponse_whenOntarioOrProvinceIsAmbiguous(String region) throws Exception {
        var config = CarlosProperties.getInstance();
        Object oldRegion = config.put("billregion", region);
        Object oldHome = config.put("HOME_DIR", tempDir.toString());
        try {
            var login = new LoggedInInfo();
            Mockito.when(fileAccess.downloadAccess(login, "mixed.001", false)).thenReturn(DownloadAccess.DENIED);
            for (String alias : List.of("ohipdownload", "homepath", "obecdownload")) {
                var request = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
                LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
                request.getSession().setAttribute("user", "999998");
                request.getSession().setAttribute(alias, tempDir.toString());
                request.addParameter("homepath", alias);
                request.addParameter("filename", "mixed.001");
                var response = new MockHttpServletResponse();
                var servlet = new RecordingOscarDownload();
                servlet.service(request, response);
                assertThat(response.getStatus()).as(alias).isEqualTo(403);
                assertThat(response.getHeader("Content-Disposition")).isNull();
                assertThat(response.getContentAsByteArray()).isEmpty();
                assertThat(servlet.billingChecked).isFalse();
            }
        } finally {
            if (oldRegion == null) config.remove("billregion"); else config.put("billregion", oldRegion);
            if (oldHome == null) config.remove("HOME_DIR"); else config.put("HOME_DIR", oldHome);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"BC", "Bc", "bC", " bc ", "obec", "not-issued", "unregistered-flag", "evicted"})
    void shouldKeepTeleplanAndPreviouslyGeneratedNonbillingObecDownloads_whenUsingSharedKeys(String mode) throws Exception {
        boolean bc = List.of("BC", "Bc", "bC", " bc ").contains(mode);
        boolean allowed = bc || mode.equals("obec");
        var config = CarlosProperties.getInstance();
        Path obecDir = Files.createDirectories(tempDir.resolve(ObecData.OBEC_SUBDIRECTORY));
        config.put("billregion", bc ? mode : "ON");
        config.put("HOME_DIR", tempDir.toString());
        config.put("DOCUMENT_DIR", tempDir.toString());
        var request = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        var login = new LoggedInInfo();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        request.getSession().setAttribute("user", "999998");
        String key = bc ? "ohipdownload" : "obecdownload";
        String name = bc ? "teleplan.001" : "OBECE100.TXT";
        Path targetDir = bc ? tempDir : obecDir;
        Files.writeString(targetDir.resolve(name), "synthetic-download-payload");
        request.getSession().setAttribute(key, targetDir.toString());
        if (bc) {
            Mockito.when(security.hasPrivilege(login, "_admin.billing", "r", null)).thenReturn(true);
            BillActivity batch = new BillActivity();
            batch.setOhipFilename(name);
            batch.setProviderOhipNo("11111");
            Mockito.when(billActivityDao.findCurrentByFilename(name)).thenReturn(List.of(batch));
        }
        String entry = ObecController.DOWNLOAD_PREFIX + name;
        if (mode.equals("obec") || mode.equals("evicted")) {
            BoundedSessionAttributes.put(request.getSession(), ObecController.DOWNLOAD_CATEGORY, entry, Boolean.TRUE);
        }
        if (mode.equals("evicted")) {
            for (int i = 0; i < BoundedSessionAttributes.MAX_ENTRIES; i++) {
                BoundedSessionAttributes.put(request.getSession(), ObecController.DOWNLOAD_CATEGORY,
                        ObecController.DOWNLOAD_PREFIX + "OBECE" + (1000 + i) + ".TXT", Boolean.TRUE);
            }
        }
        if (mode.equals("unregistered-flag")) request.getSession().setAttribute(entry, Boolean.TRUE);
        request.addParameter("homepath", key);
        request.addParameter("filename", name);
        Mockito.when(fileAccess.downloadAccess(login, name, false)).thenReturn(DownloadAccess.DENIED);
        var response = new MockHttpServletResponse();
        new OscarDownload().service(request, response);
        assertThat(response.getStatus()).isEqualTo(allowed ? 200 : 403);
        if (allowed) {
            assertThat(response.getContentAsString()).isEqualTo("synthetic-download-payload");
            logAction.verify(() -> LogAction.addLog(ArgumentMatchers.any(), ArgumentMatchers.eq(LogConst.READ),
                    ArgumentMatchers.anyString(), ArgumentMatchers.eq(name), ArgumentMatchers.any()));
        } else {
            assertThat(response.getContentAsByteArray()).isEmpty();
        }
        if (bc) Mockito.verifyNoInteractions(fileAccess);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ON", "BC"})
    void shouldRefuseArbitraryDocumentDirFile_whenReportOnlyUserUsesObecKeyInOnOrBc(String region) throws Exception {
        Path docDir = Files.createDirectories(tempDir.resolve("docs"));
        Path homeDir = Files.createDirectories(tempDir.resolve("billing-home"));
        Path obecDir = Files.createDirectories(docDir.resolve(ObecData.OBEC_SUBDIRECTORY));
        Files.writeString(docDir.resolve("patient-chart.pdf"), "SYNTHETIC-CHART-PHI");
        Files.writeString(obecDir.resolve("OBECE9999999999999.TXT"), "SYNTHETIC-OBEC-UNISSUED");

        var config = CarlosProperties.getInstance();
        config.put("billregion", region);
        config.put("DOCUMENT_DIR", docDir.toString());
        config.put("HOME_DIR", homeDir.toString());

        var login = new LoggedInInfo();
        var request = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        request.getSession().setAttribute("user", "999998");
        // Even if session points to flat DOCUMENT_DIR, OscarDownload must refuse!
        request.getSession().setAttribute("obecdownload", docDir.toString());
        request.addParameter("homepath", "obecdownload");
        request.addParameter("filename", "patient-chart.pdf");
        var response = new MockHttpServletResponse();
        new OscarDownload().service(request, response);
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsByteArray()).isEmpty();

        // Even when session points to DOCUMENT_DIR/obec, an unissued OBEC file is refused in both ON and BC!
        var unissuedReq = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        LoggedInInfo.setLoggedInInfoIntoSession(unissuedReq.getSession(), login);
        unissuedReq.getSession().setAttribute("user", "999998");
        unissuedReq.getSession().setAttribute("obecdownload", obecDir.toString());
        unissuedReq.addParameter("homepath", "obecdownload");
        unissuedReq.addParameter("filename", "OBECE9999999999999.TXT");
        var unissuedResp = new MockHttpServletResponse();
        new OscarDownload().service(unissuedReq, unissuedResp);
        assertThat(unissuedResp.getStatus()).isEqualTo(403);
        assertThat(unissuedResp.getContentAsByteArray()).isEmpty();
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
            req.getSession().setAttribute("ohipdownload", tempDir.toString());
            req.addParameter("homepath", "ohipdownload");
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
    void shouldRefuseOhipDownload_whenSessionDirectoryDoesNotMatchHomeDir() throws Exception {
        Path homeDir = Files.createDirectories(tempDir.resolve("real-home"));
        Path otherDir = Files.createDirectories(tempDir.resolve("other-dir"));
        Files.writeString(otherDir.resolve("H00001.001"), "SYNTHETIC-OTHER");
        var config = CarlosProperties.getInstance();
        config.put("HOME_DIR", homeDir.toString());
        config.put("billregion", "ON");

        var req = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        req.getSession().setAttribute("user", "999998");
        req.getSession().setAttribute("ohipdownload", otherDir.toString());
        req.addParameter("homepath", "ohipdownload");
        req.addParameter("filename", "H00001.001");
        var resp = new MockHttpServletResponse();
        new OscarDownload().service(req, resp);
        assertThat(resp.getStatus()).isEqualTo(403);
        assertThat(resp.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldRefuseObecDownload_whenDocumentDirIsBlankOrFileBelongsToBilling() throws Exception {
        Path docDir = Files.createDirectories(tempDir.resolve("obec-docs"));
        Path obecDir = Files.createDirectories(docDir.resolve(ObecData.OBEC_SUBDIRECTORY));
        String obecName = "OBECE1234567890123.TXT";
        Files.writeString(obecDir.resolve(obecName), "SYNTHETIC-OBEC");

        var config = CarlosProperties.getInstance();
        config.put("DOCUMENT_DIR", "   ");
        var login = new LoggedInInfo();
        var blankReq = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        LoggedInInfo.setLoggedInInfoIntoSession(blankReq.getSession(), login);
        blankReq.getSession().setAttribute("user", "999998");
        blankReq.getSession().setAttribute("obecdownload", obecDir.toString());
        BoundedSessionAttributes.put(blankReq.getSession(), ObecController.DOWNLOAD_CATEGORY,
                ObecController.DOWNLOAD_PREFIX + obecName, Boolean.TRUE);
        blankReq.addParameter("homepath", "obecdownload");
        blankReq.addParameter("filename", obecName);
        var blankResp = new MockHttpServletResponse();
        new OscarDownload().service(blankReq, blankResp);
        assertThat(blankResp.getStatus()).isEqualTo(403);

        // Collision: HOME_DIR == DOCUMENT_DIR/obec and billing claims the filename -> 403.
        config.put("DOCUMENT_DIR", docDir.toString());
        config.put("HOME_DIR", obecDir.toString());
        Mockito.when(fileAccess.filePermissions(List.of(obecName), java.util.Set.of()))
                .thenReturn(java.util.Map.of(obecName, Boolean.FALSE));
        var collideResp = new MockHttpServletResponse();
        new OscarDownload().service(blankReq, collideResp);
        assertThat(collideResp.getStatus()).isEqualTo(403);
        assertThat(collideResp.getContentAsByteArray()).isEmpty();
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
        noPrivReq.getSession().setAttribute("ohipdownload", tempDir.toString());
        noPrivReq.addParameter("homepath", "ohipdownload");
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
        Path docDir = Files.createDirectories(tempDir.resolve("obec-404"));
        Path obecDir = Files.createDirectories(docDir.resolve(ObecData.OBEC_SUBDIRECTORY));
        Path outside = Files.writeString(tempDir.resolve("outside.txt"), "SYNTHETIC-OUTSIDE");
        String missingName = "OBECE1111111111111.TXT";
        String escapingSymlink = "OBECE2222222222222.TXT";
        String localSymlink = "OBECE2222222222223.TXT";
        String validName = "OBECE3333333333333.TXT";
        Path validPath = Files.writeString(obecDir.resolve(validName), "SYNTHETIC-OBEC-OK");
        Files.createSymbolicLink(obecDir.resolve(escapingSymlink), outside);
        Files.createSymbolicLink(obecDir.resolve(localSymlink), validPath);

        var config = CarlosProperties.getInstance();
        config.put("DOCUMENT_DIR", docDir.toString());
        config.put("HOME_DIR", tempDir.resolve("other-home").toString());

        var login = new LoggedInInfo(); // loggedInProvider is null -> exercises session user audit fallback
        for (String name : List.of(missingName, escapingSymlink, localSymlink)) {
            var req = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
            LoggedInInfo.setLoggedInInfoIntoSession(req.getSession(), login);
            req.getSession().setAttribute("user", "999998");
            req.getSession().setAttribute("obecdownload", obecDir.toString());
            BoundedSessionAttributes.put(req.getSession(), ObecController.DOWNLOAD_CATEGORY,
                    ObecController.DOWNLOAD_PREFIX + name, Boolean.TRUE);
            req.addParameter("homepath", "obecdownload");
            req.addParameter("filename", name);
            var resp = new MockHttpServletResponse();
            new OscarDownload().service(req, resp);
            assertThat(resp.getStatus()).as(name).isEqualTo(404);
            assertThat(resp.getContentAsByteArray()).isEmpty();
        }

        var okReq = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        LoggedInInfo.setLoggedInInfoIntoSession(okReq.getSession(), login);
        okReq.getSession().setAttribute("user", "999998");
        okReq.getSession().setAttribute("obecdownload", obecDir.toString());
        BoundedSessionAttributes.put(okReq.getSession(), ObecController.DOWNLOAD_CATEGORY,
                ObecController.DOWNLOAD_PREFIX + validName, Boolean.TRUE);
        okReq.addParameter("homepath", "obecdownload");
        okReq.addParameter("filename", validName);
        var okResp = new MockHttpServletResponse();
        new OscarDownload().service(okReq, okResp);
        assertThat(okResp.getStatus()).isEqualTo(200);
        assertThat(okResp.getContentAsString()).isEqualTo("SYNTHETIC-OBEC-OK");
        logAction.verify(() -> LogAction.addLog(ArgumentMatchers.eq("999998"), ArgumentMatchers.eq(LogConst.READ),
                ArgumentMatchers.eq(LogConst.CON_DOCUMENT), ArgumentMatchers.eq(validName), ArgumentMatchers.any()));
    }

    @Test
    void shouldEnforceAllObecAndBcGuardBranches_withInvalidCredentialsOrNames() throws Exception {
        Path docDir = Files.createDirectories(tempDir.resolve("obec-guards"));
        Path obecDir = Files.createDirectories(docDir.resolve(ObecData.OBEC_SUBDIRECTORY));
        String obecName = "OBECE5555555555555.TXT";
        Files.writeString(obecDir.resolve(obecName), "SYNTHETIC-OBEC-GUARD");
        Files.writeString(obecDir.resolve("notobec.txt"), "SYNTHETIC-NON-OBEC");

        var config = CarlosProperties.getInstance();
        config.put("DOCUMENT_DIR", docDir.toString());
        config.put("HOME_DIR", obecDir.toString());
        config.put("billregion", "ON");

        // 1. Non-OBEC filename inside obec dir -> 403
        var login = new LoggedInInfo();
        var nonObecReq = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        LoggedInInfo.setLoggedInInfoIntoSession(nonObecReq.getSession(), login);
        nonObecReq.getSession().setAttribute("user", "999998");
        nonObecReq.getSession().setAttribute("obecdownload", obecDir.toString());
        // Token and _report r present, so only the OBEC filename pattern can refuse this request.
        Mockito.when(security.hasPrivilege(login, "_report", "r", null)).thenReturn(true);
        BoundedSessionAttributes.put(nonObecReq.getSession(), ObecController.DOWNLOAD_CATEGORY,
                ObecController.DOWNLOAD_PREFIX + "notobec.txt", Boolean.TRUE);
        nonObecReq.addParameter("homepath", "obecdownload");
        nonObecReq.addParameter("filename", "notobec.txt");
        var nonObecResp = new MockHttpServletResponse();
        new OscarDownload().service(nonObecReq, nonObecResp);
        assertThat(nonObecResp.getStatus()).isEqualTo(403);

        // 2. Normalized rawFilename mismatch (whitespace) -> 403 for OBEC
        var normObecReq = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        LoggedInInfo.setLoggedInInfoIntoSession(normObecReq.getSession(), login);
        normObecReq.getSession().setAttribute("user", "999998");
        normObecReq.getSession().setAttribute("obecdownload", obecDir.toString());
        BoundedSessionAttributes.put(normObecReq.getSession(), ObecController.DOWNLOAD_CATEGORY,
                ObecController.DOWNLOAD_PREFIX + obecName, Boolean.TRUE);
        normObecReq.addParameter("homepath", "obecdownload");
        normObecReq.addParameter("filename", " " + obecName);
        var normObecResp = new MockHttpServletResponse();
        new OscarDownload().service(normObecReq, normObecResp);
        assertThat(normObecResp.getStatus()).isEqualTo(403);

        // 3. Valid OBEC token but login == null -> 403
        var noLoginReq = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        noLoginReq.getSession().setAttribute("user", "999998");
        noLoginReq.getSession().setAttribute("obecdownload", obecDir.toString());
        BoundedSessionAttributes.put(noLoginReq.getSession(), ObecController.DOWNLOAD_CATEGORY,
                ObecController.DOWNLOAD_PREFIX + obecName, Boolean.TRUE);
        noLoginReq.addParameter("homepath", "obecdownload");
        noLoginReq.addParameter("filename", obecName);
        var noLoginResp = new MockHttpServletResponse();
        new OscarDownload().service(noLoginReq, noLoginResp);
        assertThat(noLoginResp.getStatus()).isEqualTo(403);

        // 4. Valid OBEC token + login but missing _report r -> 403
        LoggedInInfo.setLoggedInInfoIntoSession(noLoginReq.getSession(), login);
        Mockito.when(security.hasPrivilege(login, "_report", "r", null)).thenReturn(false);
        var noReportResp = new MockHttpServletResponse();
        new OscarDownload().service(noLoginReq, noReportResp);
        assertThat(noReportResp.getStatus()).isEqualTo(403);

        // 5. Valid OBEC token + login but security bean null -> 403
        spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(null);
        var noSecResp = new MockHttpServletResponse();
        new OscarDownload().service(noLoginReq, noSecResp);
        assertThat(noSecResp.getStatus()).isEqualTo(403);

        // 6. HOME_DIR == DOCUMENT_DIR/obec but filePermissions does NOT claim the OBEC file -> 200
        spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
        Mockito.when(security.hasPrivilege(login, "_report", "r", null)).thenReturn(true);
        Mockito.when(fileAccess.filePermissions(List.of(obecName), java.util.Set.of())).thenReturn(java.util.Map.of());
        var allowedSharedResp = new MockHttpServletResponse();
        new OscarDownload().service(noLoginReq, allowedSharedResp);
        assertThat(allowedSharedResp.getStatus()).isEqualTo(200);

        // 7. BC Teleplan: login == null -> 403, normalized rawFilename -> 403, invalid type -> 400, mismatched type -> 403
        config.put("billregion", "BC");
        config.put("HOME_DIR", tempDir.toString());
        Files.writeString(tempDir.resolve("HA0009.001"), "SYNTHETIC-BC-GUARD");
        Files.writeString(tempDir.resolve("HA0009.htm"), "<html>guard</html>");
        var bcNoLoginReq = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        bcNoLoginReq.getSession().setAttribute("user", "100001");
        bcNoLoginReq.getSession().setAttribute("ohipdownload", tempDir.toString());
        bcNoLoginReq.addParameter("homepath", "ohipdownload");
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

    @Test
    void shouldNotEmitAuditLog_whenAuthorizedOntarioFallbackFileIsMissing() throws Exception {
        var req = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        req.getSession().setAttribute("user", "999998");
        req.getSession().setAttribute("ohipdownload", tempDir.toString());
        req.addParameter("homepath", "ohipdownload");
        req.addParameter("filename", "missing-ohip.001");
        var resp = new MockHttpServletResponse();

        new OscarDownload().service(req, resp);

        assertThat(resp.getStatus()).isEqualTo(404);
        assertThat(resp.getContentAsByteArray()).isEmpty();
        logAction.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"permitted", "outside", "unreconciled"})
    void shouldRequireBothFileIdentities_whenTheBillingNameNormalizes(String original) throws Exception {
        var properties = Mockito.mock(CarlosProperties.class);
        Mockito.when(properties.getProperty("billregion", "")).thenReturn("ON");
        Mockito.when(properties.getProperty("HOME_DIR")).thenReturn(tempDir.toString());
        Mockito.when(properties.getProperty("HOME_DIR", "")).thenReturn(tempDir.toString());
        try (var config = Mockito.mockStatic(CarlosProperties.class)) {
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            var request = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
            var login = new LoggedInInfo();
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
            request.getSession().setAttribute("user", "999998");
            request.getSession().setAttribute("ohipdownload", tempDir.toString());
            request.addParameter("homepath", "ohipdownload");
            request.addParameter("filename", "old drawing.html");
            Files.writeString(tempDir.resolve("old_drawing.html"), "owned historical bytes");
            Mockito.when(fileAccess.downloadAccess(login, "old_drawing.html", false)).thenReturn(DownloadAccess.VERIFY_OWNERS);
            Mockito.when(fileAccess.canDownload(login, "old drawing.html", false)).thenReturn(!original.equals("outside"));
            var response = new MockHttpServletResponse();
            var servlet = new RecordingOscarDownload();
            servlet.rejectBilling = original.equals("unreconciled");
            servlet.service(request, response);
            int status = switch (original) { case "permitted" -> 200; case "outside" -> 403; default -> 409; };
            assertThat(response.getStatus()).isEqualTo(status);
            assertThat(response.getContentAsString()).isEqualTo(original.equals("permitted") ? "owned historical bytes" : "");
            Mockito.verify(fileAccess).canDownload(login, "old_drawing.html", false);
            Mockito.verify(fileAccess).canDownload(login, "old drawing.html", false);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"writer-busy", "ordinary", "reconciled", "unresolved", "missing", "symlink", "outside"})
    void shouldCheckOwnershipAndOpenTheSelectedBytes_beforeStreamingAScopedBillingDownload(String mode) throws Exception {
        String name = "scoped-test.001";
        byte[] original = "recorded fixture".getBytes(StandardCharsets.UTF_8);
        Path path = tempDir.resolve(name);
        if (mode.equals("symlink")) {
            Files.createSymbolicLink(path, Files.writeString(tempDir.resolve("other-provider.001"), "unrelated fixture"));
        } else if (!mode.equals("missing")) Files.write(path, original);
        if (mode.equals("reconciled") || mode.equals("unresolved")) {
            String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(original));
            Mockito.when(imports.findFileReviews(name)).thenReturn(List.of(new FileReview("older.001", name,
                    mode, digest, "billing-admin", true)));
        }
        var login = new LoggedInInfo();
        var request = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        request.getSession().setAttribute("user", "999998");
        request.getSession().setAttribute("ohipdownload", tempDir.toString());
        request.addParameter("homepath", "ohipdownload");
        request.addParameter("filename", name);
        Mockito.when(fileAccess.downloadAccess(login, name, false)).thenReturn(DownloadAccess.VERIFY_OWNERS);
        Mockito.when(fileAccess.canDownload(login, name, false)).thenReturn(!mode.equals("outside"));
        Path lockFile = Files.createFile(tempDir.resolve(".carlos-ohip-disk.lock"));
        var response = new MockHttpServletResponse() {
            @Override public ServletOutputStream getOutputStream() {
                try (var writer = FileChannel.open(lockFile, StandardOpenOption.WRITE); var lock = writer.tryLock()) {
                    assertThat(lock).isNotNull();
                    Path replacement = Files.writeString(tempDir.resolve("replacement"), "later fixture");
                    Files.move(replacement, path, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException failure) {
                    throw new AssertionError(failure);
                }
                return super.getOutputStream();
            }
        };
        var config = CarlosProperties.getInstance();
        Object oldHome = config.put("HOME_DIR", tempDir.toString());
        Object oldRegion = config.put("billregion", "ON");
        try (var writer = FileChannel.open(lockFile, StandardOpenOption.WRITE);
             var held = mode.equals("writer-busy") ? writer.lock() : null) {
            new OscarDownload().service(request, response);
        } finally {
            if (oldRegion == null) config.remove("billregion"); else config.put("billregion", oldRegion);
            if (oldHome == null) config.remove("HOME_DIR"); else config.put("HOME_DIR", oldHome);
        }
        if (mode.equals("ordinary") || mode.equals("reconciled")) {
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentAsByteArray()).isEqualTo(original);
            assertThat(Files.readString(path)).isEqualTo("later fixture");
        } else {
            int status = switch (mode) { case "outside" -> 403; case "missing", "symlink" -> 404; default -> 409; };
            assertThat(response.getStatus()).isEqualTo(status);
            assertThat(response.getHeader("Content-Disposition")).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
        }
        if (mode.equals("writer-busy")) {
            Mockito.verify(fileAccess, Mockito.never()).canDownload(login, name, false);
            assertThat(response.getErrorMessage()).contains("already in progress");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldCloseTheScopedInputAndLeaveTheResponseOpen_whenTheTransferCompletesOrFails(boolean disconnected) throws Exception {
        String name = "owned.001";
        Files.writeString(tempDir.resolve(name), "verified fixture");
        var request = new MockHttpServletRequest("GET", "/servlet/OscarDownload");
        var login = new LoggedInInfo();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        request.getSession().setAttribute("user", "999998");
        request.getSession().setAttribute("ohipdownload", tempDir.toString());
        request.addParameter("homepath", "ohipdownload");
        request.addParameter("filename", name);
        Mockito.when(fileAccess.downloadAccess(login, name, false)).thenReturn(DownloadAccess.VERIFY_OWNERS);

        var body = new MockHttpServletResponse();
        var output = Mockito.spy(body.getOutputStream());
        var failure = new IOException("fixture client disconnected");
        if (disconnected) Mockito.doThrow(failure).when(output).write(ArgumentMatchers.any(byte[].class),
                ArgumentMatchers.anyInt(), ArgumentMatchers.anyInt());
        var response = new MockHttpServletResponse() {
            @Override public ServletOutputStream getOutputStream() { return output; }
        };
        var opened = new AtomicReference<FileChannel>();
        var closes = new AtomicInteger();
        var config = CarlosProperties.getInstance();
        Object oldHome = config.put("HOME_DIR", tempDir.toString());
        Object oldRegion = config.put("billregion", "ON");
        try (var channels = Mockito.mockStatic(Channels.class)) {
            channels.when(() -> Channels.newInputStream(ArgumentMatchers.any(FileChannel.class))).thenAnswer(call -> {
                opened.set(call.getArgument(0, FileChannel.class));
                return new FilterInputStream((InputStream) call.callRealMethod()) {
                    @Override public void close() throws IOException {
                        closes.incrementAndGet();
                        super.close();
                    }
                };
            });
            if (disconnected) {
                assertThatThrownBy(() -> new OscarDownload().service(request, response)).isSameAs(failure);
            } else {
                new OscarDownload().service(request, response);
                assertThat(body.getContentAsString()).isEqualTo("verified fixture");
            }
            assertThat(closes.get()).isOne();
            assertThat(opened.get().isOpen()).isFalse();
            Mockito.verify(output, Mockito.never()).close();
        } finally {
            if (oldRegion == null) config.remove("billregion"); else config.put("billregion", oldRegion);
            if (oldHome == null) config.remove("HOME_DIR"); else config.put("HOME_DIR", oldHome);
        }
    }

    private static final class RecordingOscarDownload extends OscarDownload {
        private boolean rejectBilling;
        private boolean billingChecked;
        private boolean transferCalled;
        private String transferDir;
        private String transferFilename;

        @Override
        protected void requireBillingFile(String filename, Path path) {
            billingChecked = true;
            if (rejectBilling) throw BillingFileWriteException.forReason(
                    BillingFileWriteException.Reason.IMPORTED_FILE_UNRESOLVED, null);
        }

        @Override
        protected BillingImportedFiles.ReviewedFile reviewedBillingFile(String filename, Path path) {
            requireBillingFile(filename, path);
            return null;
        }

        @Override
        protected void transferFile(HttpServletResponse res, ServletOutputStream stream, String dir, String filename)
                throws IOException {
            transferCalled = true;
            transferDir = dir;
            transferFilename = filename;
        }
    }
}
