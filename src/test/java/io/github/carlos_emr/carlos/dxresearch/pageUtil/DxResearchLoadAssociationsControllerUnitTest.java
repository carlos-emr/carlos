/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.commn.dao.DxDao;
import io.github.carlos_emr.carlos.dxresearch.service.DxAssociationRebuildService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.springframework.transaction.PlatformTransactionManager;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("DxResearchLoadAssociationsController")
@Tag("unit")
@Tag("dxresearch")
class DxResearchLoadAssociationsControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private LoggedInInfo mockLoggedInInfo;
    @Mock private DxDao mockDxDao;
    @Mock private PlatformTransactionManager transactions;
    @Mock private DxAssociationRebuildService rebuild;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    private DxResearchLoadAssociationsController action;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(DxDao.class, mockDxDao);
        registerMock(PlatformTransactionManager.class, transactions);
        registerMock(DxAssociationRebuildService.class, rebuild);

        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("GET");

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_dxresearch"), eq("r"), isNull()))
                .thenReturn(true);

        action = newController(DxResearchLoadAssociationsController.class);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
    }

    @Test
    @DisplayName("should require read privilege for initial associations view load")
    void shouldRequireReadPrivilege_forInitialAssociationsViewLoad() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_dxresearch"), eq("r"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_dxresearch)");
    }

    @ParameterizedTest
    @ValueSource(strings = {"clearAssociations", "addAssociation", "uploadFile", "autoPopulateAssociations"})
    @DisplayName("should send 405 when mutation is attempted with GET")
    void shouldSend405_whenMutationAttemptedWithGet(String method) throws Exception {
        mockRequest.setParameter("method", method);

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verifyNoInteractions(mockDxDao);
    }

    /**
     * The rebuild runs in DxAssociationRebuildService's one transaction (CodeRabbit on #7019): the action no longer
     * deletes the generated entries itself and then adds them back through separate DAO transactions.
     */
    @Test
    void shouldRebuildThroughTheTransactionalService_whenAutoPopulateIsPosted() throws Exception {
        mockRequest.setMethod("POST");
        mockRequest.setParameter("method", "autoPopulateAssociations");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_dxresearch"), eq("w"), isNull()))
                .thenReturn(true);
        grantAdminWrite();
        when(rebuild.rebuildAssociatedDiagnoses(mockLoggedInInfo)).thenReturn(3);

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);

        verify(rebuild).rebuildAssociatedDiagnoses(mockLoggedInInfo);
        assertThat(mockResponse.getContentAsString()).isEqualTo("{\"recordsAdded\":3}");
    }

    @Test
    void shouldRebuildNothing_whenTheCallerCannotWriteTheRegistry() {
        grantAdminWrite();
        mockRequest.setMethod("POST");
        mockRequest.setParameter("method", "autoPopulateAssociations");

        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse)).isInstanceOf(SecurityException.class)
                .hasMessageContaining("_dxresearch w");
        verifyNoInteractions(rebuild);
    }

    @Test
    void shouldReturnOnlyJson_whenListingAssociations() throws Exception {
        mockRequest.setParameter("method", "getAllAssociations");
        when(mockDxDao.findAllAssociations()).thenReturn(List.of());

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getContentAsString()).isEqualTo("[]");
        assertThat(mockResponse.getContentType()).startsWith("application/json");
    }

    @Test
    void shouldReturnOnlyCsv_whenExportingAssociations() throws Exception {
        mockRequest.setParameter("method", "export");
        when(mockDxDao.findAllAssociations()).thenReturn(List.of());

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getContentAsString()).startsWith("Issue List Code Type,Issue List Code,");
        assertThat(mockResponse.getContentType()).isEqualTo("application/octet-stream");
    }

    @Test
    void shouldReturnOnlyJson_whenClearingAssociationsWithPost() throws Exception {
        mockRequest.setMethod("POST");
        mockRequest.setParameter("method", "clearAssociations");
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_dxresearch"), eq("u"), isNull())).thenReturn(true);
        grantAdminWrite();
        assertDisplayedRights(true, false);
        when(mockDxDao.removeAssociations()).thenReturn(3);

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        logActionMock.verify(() -> LogAction.addLogStrict(mockLoggedInInfo, LogConst.DELETE, "DxAssociation",
                null, null, "clear removed=3"));
        verify(transactions).commit(any());
        assertThat(mockResponse.getContentAsString()).isEqualTo("{\"recordsUpdated\":3}");
    }

    @Test
    void shouldReturnErrorWithoutWritingResponse_whenUploadIsMissing() throws Exception {
        mockRequest.setMethod("POST");
        mockRequest.setParameter("method", "uploadFile");
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_dxresearch"), eq("w"), isNull())).thenReturn(true);

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.ERROR);
        assertThat(action.getActionErrors()).contains("File not uploaded.");
        assertThat(mockResponse.getContentAsString()).isEmpty();
        verifyNoInteractions(mockDxDao);
    }

    private void assertDisplayedRights(boolean clear, boolean bulkWrite) throws Exception {
        MockHttpServletRequest display = new MockHttpServletRequest();
        display.setMethod("GET");
        var controller = newController(DxResearchLoadAssociationsController.class);
        DeclaredRights.check(controller, "execute", mockSecurityInfoManager, display);
        assertThat(controller.execute(display, new MockHttpServletResponse())).isEqualTo(PageSupport.SUCCESS);
        assertThat(display.getAttribute("clearAllowed")).isEqualTo(clear);
        assertThat(display.getAttribute("bulkWriteAllowed")).isEqualTo(bulkWrite);
    }

    private void grantAdminWrite() {
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_admin", "w", null)).thenReturn(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"clearAssociations", "autoPopulateAssociations"})
    void shouldRejectClinicWideChanges_whenOnlyDxRightsAreGranted(String method) throws Exception {
        mockRequest.setMethod("POST");
        mockRequest.setParameter("method", method);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_dxresearch", "w", null)).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_dxresearch", "u", null)).thenReturn(true);

        assertDisplayedRights(false, false);
        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse)).isInstanceOf(SecurityException.class).hasMessageContaining("_admin w");
        verifyNoInteractions(mockDxDao, rebuild);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRollBackClear_whenAuditFails() {
        mockRequest.setMethod("POST");
        mockRequest.setParameter("method", "clearAssociations");
        grantAdminWrite();
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_dxresearch", "u", null)).thenReturn(true);
        logActionMock.when(() -> LogAction.addLogStrict(mockLoggedInInfo, LogConst.DELETE, "DxAssociation",
                null, null, "clear removed=0")).thenThrow(new IllegalStateException("audit failed"));

        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse)).isInstanceOf(IllegalStateException.class).hasMessage("audit failed");
        verify(transactions).rollback(any());
        verify(transactions, never()).commit(any());
    }

    private void prepareUpload(Path directory) throws Exception {
        mockRequest.setMethod("POST");
        mockRequest.setParameter("method", "uploadFile");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_dxresearch", "w", null)).thenReturn(true);
        Path file = Files.writeString(directory.resolve("associations.csv"),
                "Issue List Code Type,Issue List Code,Disease Registry Code Type,Disease Registry Code\nicd10,ABC,icd9,250\n");
        UploadedFile upload = mock(UploadedFile.class);
        when(upload.getInputName()).thenReturn("file");
        when(upload.getContent()).thenReturn(file.toFile());
        action.withUploadedFiles(List.of(upload));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRejectReplacementWithoutAdmin_whenExplicitOrDefault(boolean explicit, @TempDir Path directory) throws Exception {
        prepareUpload(directory);
        if (explicit) {
            action.setReplace(true);
        }
        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse)).isInstanceOf(SecurityException.class).hasMessageContaining("_admin w");
        verifyNoInteractions(mockDxDao);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldAuditReplacement_whenAdminUploadsCsv(@TempDir Path directory) throws Exception {
        prepareUpload(directory);
        action.setReplace(true);
        grantAdminWrite();
        assertDisplayedRights(false, true);
        when(mockDxDao.removeAssociations()).thenReturn(2);

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        verify(mockDxDao).persist(any());
        verify(transactions).commit(any());
        logActionMock.verify(() -> LogAction.addLogStrict(mockLoggedInInfo, LogConst.UPDATE, "DxAssociation",
                null, null, "replace removed=2 imported=1"));
    }

    @Test
    void shouldRollBackReplacement_whenAuditFails(@TempDir Path directory) throws Exception {
        prepareUpload(directory);
        grantAdminWrite();
        when(mockDxDao.removeAssociations()).thenReturn(2);
        logActionMock.when(() -> LogAction.addLogStrict(mockLoggedInInfo, LogConst.UPDATE, "DxAssociation",
                null, null, "replace removed=2 imported=1")).thenThrow(new IllegalStateException("audit failed"));

        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse))
                .isInstanceOf(IllegalStateException.class).hasMessage("audit failed");
        verify(mockDxDao).persist(any());
        verify(transactions).rollback(any());
        verify(transactions, never()).commit(any());
        assertThat(mockResponse.getContentAsString()).isEmpty();
    }

    @Test
    void shouldRenderPageWithoutJsonPrefix_whenAppendingCsvUpload(@TempDir Path directory) throws Exception {
        prepareUpload(directory);
        action.setReplace(false);

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        assertThat(mockResponse.getContentAsString()).isEmpty();
        verify(mockDxDao).persist(any());
        verify(mockDxDao, never()).removeAssociations();
    }

    @Test
    void shouldRequireReadPrivilege_whenUnknownMethodFallsBackToPage() {
        mockRequest.setParameter("method", "unknown");
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_dxresearch"), eq("r"), isNull())).thenReturn(false);

        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(mockDxDao);
    }
}
