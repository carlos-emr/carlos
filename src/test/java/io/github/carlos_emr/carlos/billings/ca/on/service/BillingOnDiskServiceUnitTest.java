/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.commn.model.ProviderData;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingProviderDto;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.ObjectFactory;
import org.springframework.mock.web.MockHttpServletRequest;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit coverage for {@code BillingOnDiskService} disk-generation orchestration and status updates. */
@DisplayName("BillingOnDiskService")
@Tag("unit")
@Tag("billing")
class BillingOnDiskServiceUnitTest {

    private ProviderDao providerDao;
    private BillingDiskCreationService diskCreationService;
    private BillingOnDiskLoader diskLoader;
    private BillingOnDiskTransactionService transactionService;
    private ObjectFactory<OhipClaimFileService> claimFileFactory;
    private OhipClaimFileService claimFileService;
    private LoggedInInfo loggedInInfo;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private BillingOnDiskService service;
    private SecurityInfoManager security;
    private ProviderDataDao providerData;
    private BillingOnFileAccessService fileAccess;

    @org.junit.jupiter.api.io.TempDir java.nio.file.Path outputDirectory;
    private Object oldHome;

    @BeforeEach
    void setUp() {
        oldHome = io.github.carlos_emr.CarlosProperties.getInstance().put("HOME_DIR", outputDirectory.toString());
        providerDao = mock(ProviderDao.class);
        diskCreationService = mock(BillingDiskCreationService.class);
        diskLoader = mock(BillingOnDiskLoader.class);
        transactionService = mock(BillingOnDiskTransactionService.class);
        claimFileFactory = mock(ObjectFactory.class);
        claimFileService = mock(OhipClaimFileService.class);
        loggedInInfo = mock(LoggedInInfo.class);
        when(claimFileFactory.getObject()).thenReturn(claimFileService);
        when(claimFileService.getValue()).thenReturn("claim-body");
        when(claimFileService.getHtmlCode()).thenReturn("<html>claim</html>");
        when(claimFileService.getBigTotal()).thenReturn(BigDecimal.TEN);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        security = mock(SecurityInfoManager.class);
        providerData = mock(ProviderDataDao.class);
        fileAccess = mock(BillingOnFileAccessService.class);
        service = new BillingOnDiskService(providerDao, diskCreationService, diskLoader,
                claimFileFactory, transactionService, security, mock(BillingReviewLoader.class), providerData, fileAccess);
    }

    @AfterEach
    void tearDown() {
        if (oldHome == null) io.github.carlos_emr.CarlosProperties.getInstance().remove("HOME_DIR");
        else io.github.carlos_emr.CarlosProperties.getInstance().put("HOME_DIR", oldHome);
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
    }

    @Test
    void shouldKeepOrchestrationOutsideTransaction_forFileSystemConsistency() {
        assertThat(BillingOnDiskService.class.getAnnotation(Transactional.class)).isNull();
    }

    @Test
    void shouldWriteSoloDiskFiles_whenGeneratingNewDiskForSingleProvider() {
        MockHttpServletRequest request = newDiskRequest("999998");
        BillingProviderDto provider = provider("999998", "0000");
        when(diskCreationService.getProviderObj("999998")).thenReturn(provider);
        when(diskCreationService.createNewSoloDiskName("999998", "999998")).thenReturn(12);
        when(diskCreationService.createBatchHeader(provider, "12", "4", "1", "999998")).thenReturn(34);
        when(diskCreationService.getOhipfilename(12)).thenReturn("ohip.txt");
        when(diskCreationService.getHtmlfilename(12, "999998")).thenReturn("ohip.html");

        service.generateNewDisk(request);

        verify(claimFileService).setContextPath("/ctx");
        verify(claimFileService).setProviderNo("999998");
        verify(claimFileService).setOhipFilename("ohip.txt");
        verify(claimFileService).setHtmlFilename("ohip.html");
        verify(claimFileService).createBillingFileStr(eq(loggedInInfo), eq("34"),
                aryEq(new String[]{"O", "W", "I"}), eq(false), eq("4"), eq(false), eq(false));
        verify(claimFileService).writeNewFile(eq("claim-body"), any(BillingOutputFiles.NewFiles.class));
        verify(claimFileService).writeNewHtml(eq("<html>claim</html>"), any(BillingOutputFiles.NewFiles.class));
        verify(transactionService).finalizeGeneratedDisk(eq(claimFileService), eq(12), any(BillingOnDiskTransactionService.Outcome.class));
    }

    @Test
    void shouldNotAllocateDisk_whenSelectedProviderOhipNumberIsMalformed() {
        MockHttpServletRequest request = newDiskRequest("999998");
        BillingProviderDto provider = provider("999998", "0000");
        provider.setOhipNo("1234567");
        when(diskCreationService.getProviderObj("999998")).thenReturn(provider);

        assertThatThrownBy(() -> service.generateNewDisk(request))
                .isInstanceOfSatisfying(io.github.carlos_emr.carlos.billings.ca.on.validator.InvalidOhipProviderFieldsException.class,
                        rejected -> assertThat(rejected.getProblems()).containsExactly(
                                "Provider 999998: the OHIP billing number must be exactly 6 digits."));

        verify(diskCreationService, never()).createNewSoloDiskName(anyString(), anyString());
        verify(diskCreationService, never()).createBatchHeader(any(), anyString(), anyString(), anyString(), anyString());
        Mockito.verifyNoInteractions(claimFileFactory, transactionService);
    }

    @Test
    void shouldNotAllocateDisk_whenSelectedProviderOhipNumberIsNotAllDigits() {
        // Six characters fit the record, but the MOH field is numeric: the batch would be rejected.
        MockHttpServletRequest request = newDiskRequest("999998");
        BillingProviderDto provider = provider("999998", "0000");
        provider.setOhipNo("12345A");
        when(diskCreationService.getProviderObj("999998")).thenReturn(provider);

        assertThatThrownBy(() -> service.generateNewDisk(request))
                .isInstanceOfSatisfying(io.github.carlos_emr.carlos.billings.ca.on.validator.InvalidOhipProviderFieldsException.class,
                        rejected -> assertThat(rejected.getProblems()).containsExactly(
                                "Provider 999998: the OHIP billing number must be exactly 6 digits."));

        verify(diskCreationService, never()).createNewSoloDiskName(anyString(), anyString());
        Mockito.verifyNoInteractions(claimFileFactory, transactionService);
    }

    @Test
    void shouldFinalizeClaimHeaderUpdates_afterBothDiskFilesAreWritten() {
        MockHttpServletRequest request = newDiskRequest("999998");
        BillingProviderDto provider = provider("999998", "0000");
        when(diskCreationService.getProviderObj("999998")).thenReturn(provider);
        when(diskCreationService.createNewSoloDiskName("999998", "999998")).thenReturn(12);
        when(diskCreationService.createBatchHeader(provider, "12", "4", "1", "999998")).thenReturn(34);
        when(diskCreationService.getOhipfilename(12)).thenReturn("ohip.txt");
        when(diskCreationService.getHtmlfilename(12, "999998")).thenReturn("ohip.html");

        service.generateNewDisk(request);

        InOrder order = inOrder(claimFileService, transactionService);
        order.verify(claimFileService).writeNewFile(eq("claim-body"), any(BillingOutputFiles.NewFiles.class));
        order.verify(claimFileService).writeNewHtml(eq("<html>claim</html>"), any(BillingOutputFiles.NewFiles.class));
        order.verify(transactionService).finalizeGeneratedDisk(eq(claimFileService), eq(12), any(BillingOnDiskTransactionService.Outcome.class));
    }

    @Test
    void shouldPropagateDiskFullFailure_whenOhipFileWriteFails() {
        MockHttpServletRequest request = newDiskRequest("999998");
        BillingProviderDto provider = provider("999998", "0000");
        when(diskCreationService.getProviderObj("999998")).thenReturn(provider);
        when(diskCreationService.createNewSoloDiskName("999998", "999998")).thenReturn(12);
        when(diskCreationService.createBatchHeader(provider, "12", "4", "1", "999998")).thenReturn(34);
        when(diskCreationService.getOhipfilename(12)).thenReturn("ohip.txt");
        when(diskCreationService.getHtmlfilename(12, "999998")).thenReturn("ohip.html");
        doThrow(new BillingFileWriteException("disk full"))
                .when(claimFileService).writeNewFile(eq("claim-body"), any(BillingOutputFiles.NewFiles.class));

        assertThatThrownBy(() -> service.generateNewDisk(request))
                .isInstanceOf(BillingFileWriteException.class)
                .hasMessageContaining("disk full");

        verify(claimFileService, never()).writeNewHtml(anyString(), any(BillingOutputFiles.NewFiles.class));
        verify(transactionService, never()).finalizeGeneratedDisk(eq(claimFileService), eq(12), any(BillingOnDiskTransactionService.Outcome.class));
    }

    @Test
    void shouldDeleteWrittenFiles_whenDbFinalizationFails() {
        var request = prepareNewSoloDiskWithRealFiles();
        Mockito.doAnswer(call -> {
            assertThat(outputDirectory.resolve("ohip.txt"))
                    .hasBinaryContent("claim-body\032".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            assertThat(outputDirectory.resolve("ohip.html")).hasContent("<html>claim</html>");
            throw new IllegalStateException("db down");
        }).when(transactionService).finalizeGeneratedDisk(eq(claimFileService), eq(12), any(BillingOnDiskTransactionService.Outcome.class));

        assertThatThrownBy(() -> service.generateNewDisk(request))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("db down");

        assertThat(outputDirectory.resolve("ohip.txt")).doesNotExist();
        assertThat(outputDirectory.resolve("ohip.html")).doesNotExist();
        verify(transactionService, never()).retireUnpublishedDisk(12);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"false,false", "true,false", "false,true"})
    void shouldKeepAFileArrivingAfterAllocation_whenPublishingANewSoloDisk(boolean occupiedClaim, boolean retirementFails) throws Exception {
        var request = prepareNewSoloDiskWithRealFiles();
        var occupied = outputDirectory.resolve(occupiedClaim ? "ohip.txt" : "ohip.html");
        Mockito.doAnswer(call -> {
            java.nio.file.Files.writeString(occupied, "prior submission");
            return call.callRealMethod();
        }).when(claimFileService).writeNewFile(anyString(), any());
        if (retirementFails) {
            doThrow(new IllegalStateException("fixture retirement failed")).when(transactionService).retireUnpublishedDisk(12);
        }
        assertThatThrownBy(() -> service.generateNewDisk(request))
                .isInstanceOfSatisfying(BillingFileWriteException.class, failure ->
                        assertThat(failure.reason()).isEqualTo(retirementFails ? BillingFileWriteException.Reason.RESTORE_FAILED
                                : BillingFileWriteException.Reason.NEW_OUTPUT_OCCUPIED));
        assertThat(occupied).hasContent("prior submission");
        assertThat(outputDirectory.resolve(occupiedClaim ? "ohip.html" : "ohip.txt")).doesNotExist();
        verify(transactionService, never()).finalizeGeneratedDisk(any(), any(Integer.class), any());
        verify(transactionService).retireUnpublishedDisk(12);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldRetireProvisionalOwnership_whenPublishedBytesAreReplacedBeforeConfirmedRollback(boolean retirementFails) throws Exception {
        var request = prepareNewSoloDiskWithRealFiles();
        var claim = outputDirectory.resolve("ohip.txt");
        var preview = outputDirectory.resolve("ohip.html");
        var failure = new IllegalStateException("fixture database failure");
        Mockito.doAnswer(call -> {
            assertThat(claim)
                    .hasBinaryContent("claim-body\032".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            assertThat(preview).hasContent("<html>claim</html>");
            var other = java.nio.file.Files.writeString(outputDirectory.resolve("independent"), "independent archive");
            java.nio.file.Files.move(other, claim, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            throw failure;
        }).when(transactionService).finalizeGeneratedDisk(eq(claimFileService), eq(12), any());
        if (retirementFails) {
            doThrow(new IllegalStateException("fixture retirement failure")).when(transactionService).retireUnpublishedDisk(12);
        }
        assertThatThrownBy(() -> service.generateNewDisk(request)).isInstanceOfSatisfying(BillingFileWriteException.class, error -> {
            assertThat(error.reason()).isEqualTo(retirementFails ? BillingFileWriteException.Reason.RESTORE_FAILED
                    : BillingFileWriteException.Reason.NEW_OUTPUT_OCCUPIED);
            assertThat(error.getCause()).isSameAs(failure);
            assertThat(error.getMessage()).doesNotContain("fixture");
        });
        assertThat(claim).hasContent("independent archive");
        assertThat(preview).doesNotExist();
        verify(transactionService).retireUnpublishedDisk(12);
    }

    private MockHttpServletRequest prepareNewSoloDiskWithRealFiles() {
        MockHttpServletRequest request = newDiskRequest("999998");
        BillingProviderDto provider = provider("999998", "0000");
        when(diskCreationService.getProviderObj("999998")).thenReturn(provider);
        when(diskCreationService.createNewSoloDiskName("999998", "999998")).thenReturn(12);
        when(diskCreationService.createBatchHeader(provider, "12", "4", "1", "999998")).thenReturn(34);
        when(diskCreationService.getOhipfilename(12)).thenReturn("ohip.txt");
        when(diskCreationService.getHtmlfilename(12, "999998")).thenReturn("ohip.html");
        Mockito.doCallRealMethod().when(claimFileService).setOhipFilename(anyString());
        Mockito.doCallRealMethod().when(claimFileService).setHtmlFilename(anyString());
        Mockito.doCallRealMethod().when(claimFileService).writeNewFile(anyString(), any());
        Mockito.doCallRealMethod().when(claimFileService).writeNewHtml(anyString(), any());
        return request;
    }

    private void givenNewSoloDiskWithBatchBreakingError() {
        BillingProviderDto provider = provider("999998", "0000");
        when(diskCreationService.getProviderObj("999998")).thenReturn(provider);
        when(diskCreationService.createNewSoloDiskName("999998", "999998")).thenReturn(12);
        when(diskCreationService.createBatchHeader(provider, "12", "4", "1", "999998")).thenReturn(34);
        when(diskCreationService.getOhipfilename(12)).thenReturn("ohip.txt");
        when(diskCreationService.getHtmlfilename(12, "999998")).thenReturn("ohip.html");
        when(claimFileService.getErrorFatalMsg()).thenReturn("Item: non-ASCII character! - 5<br>");
    }

    @Test
    void shouldRetireNewSoloDisk_whenClaimFileHasBatchBreakingError() {
        MockHttpServletRequest request = newDiskRequest("999998");
        givenNewSoloDiskWithBatchBreakingError();

        assertThatThrownBy(() -> service.generateNewDisk(request))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.ClaimFileValidationException.class);

        verify(transactionService).retireUnpublishedDisk(12);
    }

    @Test
    void shouldKeepValidationError_whenRetiringTheDiskFails() {
        MockHttpServletRequest request = newDiskRequest("999998");
        givenNewSoloDiskWithBatchBreakingError();
        doThrow(new IllegalStateException("fixture retirement failed")).when(transactionService).retireUnpublishedDisk(12);

        assertThatThrownBy(() -> service.generateNewDisk(request))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.ClaimFileValidationException.class)
                .satisfies(e -> assertThat(e.getSuppressed()).hasAtLeastOneElementOfType(IllegalStateException.class));
    }

    @Test
    void shouldNotRetireDisk_whenRegenerationFailsValidation() {
        MockHttpServletRequest request = regenerateRequest("55");
        BillingProviderDto provider = provider("999998", "0000");
        when(diskLoader.getDiskCreateDate("55")).thenReturn("2026-04-30");
        when(diskCreationService.getProvider("55")).thenReturn(List.of(provider));
        when(diskCreationService.prepareBatchHeader(provider, "55", "4", "1", "999998")).thenReturn(preparedHeader(78));
        when(diskCreationService.getOhipfilename(55)).thenReturn("regen.txt");
        when(diskCreationService.getHtmlfilename(55, "999998")).thenReturn("regen.html");
        when(claimFileService.getErrorFatalMsg()).thenReturn("Item: non-ASCII character! - 5<br>");

        assertThatThrownBy(() -> service.regenerateDisk(request))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.ClaimFileValidationException.class);

        verify(transactionService, never()).retireUnpublishedDisk(org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void shouldPropagatePermissionFailure_whenRegeneratedHtmlWriteFails() {
        MockHttpServletRequest request = regenerateRequest("55");
        BillingProviderDto provider = provider("999998", "0000");
        when(diskLoader.getDiskCreateDate("55")).thenReturn("2026-04-30");
        when(diskCreationService.getProvider("55")).thenReturn(List.of(provider));
        when(diskCreationService.prepareBatchHeader(provider, "55", "4", "1", "999998")).thenReturn(preparedHeader(78));
        when(diskCreationService.getOhipfilename(55)).thenReturn("regen.txt");
        when(diskCreationService.getHtmlfilename(55, "999998")).thenReturn("regen.html");
        doThrow(new BillingFileWriteException("permission denied"))
                .when(claimFileService).writeHtml("<html>claim</html>");

        assertThatThrownBy(() -> service.regenerateDisk(request))
                .isInstanceOf(BillingFileWriteException.class)
                .hasMessageContaining("permission denied");

        verify(claimFileService).readInBillingNo();
        verify(claimFileService).backupFileForRollback();
        verify(claimFileService).createBillingFileStr(eq(loggedInInfo), eq("78"),
                aryEq(new String[]{"B"}), eq(false), eq("4"), eq(false), eq(false));
        verify(transactionService, never()).finalizeGeneratedDisk(eq(claimFileService), eq(55), any(BillingOnDiskTransactionService.Outcome.class));
    }

    @Test
    void shouldRestoreOriginalFile_whenRegeneratedDbFinalizationFails() {
        MockHttpServletRequest request = regenerateRequest("55");
        BillingProviderDto provider = provider("999998", "0000");
        when(diskLoader.getDiskCreateDate("55")).thenReturn("2026-04-30");
        when(diskCreationService.getProvider("55")).thenReturn(List.of(provider));
        when(diskCreationService.prepareBatchHeader(provider, "55", "4", "1", "999998")).thenReturn(preparedHeader(78));
        when(diskCreationService.getOhipfilename(55)).thenReturn("regen.txt");
        when(diskCreationService.getHtmlfilename(55, "999998")).thenReturn("regen.html");
        doThrow(new IllegalStateException("db down"))
                .when(transactionService).finalizeGeneratedDisk(eq(claimFileService), eq(55), any(BillingOnDiskTransactionService.Outcome.class));

        assertThatThrownBy(() -> service.regenerateDisk(request))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("db down");

        verify(claimFileService).backupFileForRollback();
        verify(claimFileService).restoreRenamedFile();
        verify(claimFileService).restoreHtmlForRollback();
        verify(claimFileService, never()).deleteOhipFileQuietly();
    }

    @Test
    void shouldPreserveOriginalFile_whenRegeneratedClaimGenerationFails() {
        MockHttpServletRequest request = regenerateRequest("55");
        BillingProviderDto provider = provider("999998", "0000");
        when(diskLoader.getDiskCreateDate("55")).thenReturn("2026-04-30");
        when(diskCreationService.getProvider("55")).thenReturn(List.of(provider));
        when(diskCreationService.prepareBatchHeader(provider, "55", "4", "1", "999998")).thenReturn(preparedHeader(78));
        when(diskCreationService.getOhipfilename(55)).thenReturn("regen.txt");
        when(diskCreationService.getHtmlfilename(55, "999998")).thenReturn("regen.html");
        doThrow(new IllegalStateException("claim body failed"))
                .when(claimFileService).createBillingFileStr(eq(loggedInInfo), eq("78"),
                        aryEq(new String[]{"B"}), eq(false), eq("4"), eq(false), eq(false));

        assertThatThrownBy(() -> service.regenerateDisk(request))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("claim body failed");

        verify(claimFileService, never()).backupFileForRollback();
        verify(claimFileService, never()).restoreRenamedFile();
        verify(claimFileService, never()).writeFile(anyString());
        verify(transactionService, never()).finalizeGeneratedDisk(eq(claimFileService), eq(55), any(BillingOnDiskTransactionService.Outcome.class));
    }

    @Test
    void shouldNotDeleteOriginalFile_whenRegeneratedRenameFailsBeforeBackupExists() {
        MockHttpServletRequest request = regenerateRequest("55");
        BillingProviderDto provider = provider("999998", "0000");
        when(diskLoader.getDiskCreateDate("55")).thenReturn("2026-04-30");
        when(diskCreationService.getProvider("55")).thenReturn(List.of(provider));
        when(diskCreationService.prepareBatchHeader(provider, "55", "4", "1", "999998")).thenReturn(preparedHeader(78));
        when(diskCreationService.getOhipfilename(55)).thenReturn("regen.txt");
        when(diskCreationService.getHtmlfilename(55, "999998")).thenReturn("regen.html");
        doThrow(new BillingFileWriteException("rename failed"))
                .when(claimFileService).backupFileForRollback();

        assertThatThrownBy(() -> service.regenerateDisk(request))
                .isInstanceOf(BillingFileWriteException.class)
                .hasMessageContaining("rename failed");

        verify(claimFileService).backupFileForRollback();
        verify(claimFileService, never()).deleteOhipFileQuietly();
        verify(claimFileService, never()).deleteHtmlFileQuietly();
        verify(claimFileService, never()).restoreRenamedFile();
        verify(claimFileService).discardHtmlBackup();
        verify(claimFileService, never()).writeFile(anyString());
        verify(transactionService, never()).finalizeGeneratedDisk(eq(claimFileService), eq(55), any(BillingOnDiskTransactionService.Outcome.class));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRetainPublishedFiles_whenCommitAcknowledgementIsLost(boolean regenerate) {
        var provider = provider("999998", "0000");
        when(diskCreationService.getProviderObj("999998")).thenReturn(provider);
        when(diskCreationService.createNewSoloDiskName("999998", "999998")).thenReturn(12);
        when(diskCreationService.createBatchHeader(provider, "12", "4", "1", "999998")).thenReturn(34);
        when(diskLoader.getDiskCreateDate("12")).thenReturn("2026-04-30");
        when(diskCreationService.getProvider("12")).thenReturn(List.of(provider));
        when(diskCreationService.prepareBatchHeader(provider, "12", "4", "1", "999998")).thenReturn(preparedHeader(34));
        when(diskCreationService.getOhipfilename(12)).thenReturn("ohip.txt");
        when(diskCreationService.getHtmlfilename(12, "999998")).thenReturn("ohip.html");
        var source = new org.h2.jdbcx.JdbcDataSource();
        source.setURL("jdbc:h2:mem:lost-billing-commit-" + java.util.UUID.randomUUID());
        var manager = new org.springframework.jdbc.datasource.DataSourceTransactionManager(source) {
            @Override protected void doCommit(org.springframework.transaction.support.DefaultTransactionStatus status) {
                super.doCommit(status);
                throw new org.springframework.transaction.TransactionSystemException("lost acknowledgement");
            }
        };
        var factory = new org.springframework.aop.framework.ProxyFactory(new BillingOnDiskTransactionService());
        factory.addAdvice(new org.springframework.transaction.interceptor.TransactionInterceptor(manager,
                new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource()));
        var transactional = (BillingOnDiskTransactionService) factory.getProxy();
        Mockito.doAnswer(call -> {
            transactional.finalizeGeneratedDisk(call.getArgument(0), call.getArgument(1), call.getArgument(2));
            return null;
        }).when(transactionService).finalizeGeneratedDisk(eq(claimFileService), eq(12), any(BillingOnDiskTransactionService.Outcome.class));
        assertThatThrownBy(() -> {
            if (regenerate) service.regenerateDisk(regenerateRequest("12"));
            else service.generateNewDisk(newDiskRequest("999998"));
        }).isInstanceOf(BillingFileWriteException.class).hasMessageContaining("Reconcile");
        if (regenerate) {
            verify(claimFileService).writeFile("claim-body");
            verify(claimFileService).writeHtml("<html>claim</html>");
        } else {
            verify(claimFileService).writeNewFile(eq("claim-body"), any());
            verify(claimFileService).writeNewHtml(eq("<html>claim</html>"), any());
        }
        verify(claimFileService, never()).deleteOhipFileQuietly();
        verify(claimFileService, never()).deleteHtmlFileQuietly();
        verify(claimFileService, never()).restoreRenamedFile();
        verify(claimFileService, never()).restoreHtmlForRollback();
        verify(claimFileService, never()).discardHtmlBackup();
        verify(transactionService, never()).retireUnpublishedDisk(12);
    }

    private static BillingDiskCreationService.PreparedBatchHeader preparedHeader(int id) {
        var dto = new io.github.carlos_emr.carlos.billings.ca.on.dto.BillingBatchHeaderDto();
        dto.setId(String.valueOf(id));
        return new BillingDiskCreationService.PreparedBatchHeader(dto, dto);
    }

    private static MockHttpServletRequest newDiskRequest(String providerNo) {
        MockHttpServletRequest request = baseRequest();
        request.setParameter("providers", providerNo);
        request.setParameter("billcenter", "4");
        request.setParameter("xml_vdate", "2026-04-01");
        request.setParameter("xml_appointment_date", "2026-04-30");
        request.setParameter("curDate", "2026-04-30");
        return request;
    }

    private static MockHttpServletRequest regenerateRequest(String diskId) {
        MockHttpServletRequest request = baseRequest();
        request.setParameter("diskId", diskId);
        request.setParameter("billcenter", "4");
        return request;
    }

    private static MockHttpServletRequest baseRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContextPath("/ctx");
        request.getSession().setAttribute("user", "999998");
        return request;
    }

    private static BillingProviderDto provider(String providerNo, String groupNo) {
        BillingProviderDto provider = new BillingProviderDto();
        provider.setProviderNo(providerNo);
        provider.setOhipNo("123456");
        // The lookup service defaults a blank specialty to 00, so a real DTO always has one.
        provider.setSpecialtyCode("00");
        provider.setBillingGroupNo(groupNo);
        return provider;
    }

    @ParameterizedTest
    @ValueSource(strings = {"mixed", "missing", "unowned-output", "owned"})
    void shouldCheckAllRecordedPeopleAndOutputs_beforeRegenerating(String scenario) {
        var request = regenerateRequest("55");
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(loggedInInfo, "_team_billing_only", "r", null)).thenReturn(true);
        var member = mock(ProviderData.class);
        when(member.getId()).thenReturn("999998");
        when(providerData.findByProviderTeam("999998")).thenReturn(List.of(member));
        when(diskCreationService.getDiskProviderNos("55")).thenReturn(switch (scenario) {
            case "mixed" -> List.of("999998", "999997");
            case "missing" -> List.of();
            default -> List.of("999998");
        });
        when(diskCreationService.getOhipfilename(55)).thenReturn("own.001");
        when(diskCreationService.getHtmlfilename(55, "999998")).thenReturn("own.html");
        when(fileAccess.filePermissions(Set.of("own.001", "own.html"), Set.of("999998")))
                .thenReturn(Map.of("own.001", true, "own.html", "owned".equals(scenario)));
        if ("owned".equals(scenario)) {
            var provider = provider("999998", "0000");
            when(diskLoader.getDiskCreateDate("55")).thenReturn("2026-04-30");
            when(diskCreationService.getProvider("55")).thenReturn(List.of(provider));
            when(diskCreationService.prepareBatchHeader(provider, "55", "4", "1", "999998")).thenReturn(preparedHeader(78));
            service.regenerateDisk(request);
            verify(claimFileService).writeFile("claim-body");
            verify(transactionService).finalizeGeneratedDisk(eq(claimFileService), eq(55), any(BillingOnDiskTransactionService.Outcome.class));
        } else {
            assertThatThrownBy(() -> service.regenerateDisk(request)).isInstanceOf(SecurityException.class);
            Mockito.verifyNoInteractions(diskLoader, claimFileFactory, transactionService);
            if (!"unowned-output".equals(scenario)) Mockito.verifyNoInteractions(fileAccess);
        }
    }

    @Test
    void shouldRetainPriorSubmissionBackup_afterSuccessfulSoloRegeneration() {
        MockHttpServletRequest request = regenerateRequest("55");
        BillingProviderDto provider = provider("999998", "0000");
        when(diskLoader.getDiskCreateDate("55")).thenReturn("2026-04-30");
        when(diskCreationService.getProvider("55")).thenReturn(List.of(provider));
        when(diskCreationService.prepareBatchHeader(provider, "55", "4", "1", "999998")).thenReturn(preparedHeader(78));
        when(diskCreationService.getOhipfilename(55)).thenReturn("regen.txt");
        when(diskCreationService.getHtmlfilename(55, "999998")).thenReturn("regen.html");

        service.regenerateDisk(request);

        InOrder order = inOrder(claimFileService, transactionService);
        order.verify(claimFileService).backupFileForRollback();
        order.verify(claimFileService).writeFile("claim-body");
        order.verify(transactionService).finalizeGeneratedDisk(eq(claimFileService), eq(55), any(BillingOnDiskTransactionService.Outcome.class));
        order.verify(claimFileService).retainFileBackup();
        verify(claimFileService, never()).restoreRenamedFile();
    }
}
