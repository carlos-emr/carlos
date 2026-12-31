/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.billings.ca.on.dto.ProviderDropdownEntry;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingProviderDto;
import io.github.carlos_emr.carlos.billings.ca.on.validator.InvalidOhipProviderFieldsException;
import io.github.carlos_emr.carlos.commn.dao.BillCenterDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao.ClaimDiskLink;
import io.github.carlos_emr.carlos.commn.dao.ProviderBillCenterDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.ObjectFactory;
import org.springframework.mock.web.MockHttpServletRequest;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Group-disk coverage for {@link BillingOnDiskService#generateNewDisk}: which
 * group members' claim batches land in the OHIP file (issue #3942).
 *
 * <p>Membership is decided by claim-item count, not dollar total. Ported from
 * the {@code ongenreport.jsp} fix by Sebastian Ibanez in openo-beta/Open-O
 * PR #2510.</p>
 *
 * @since 2026-09-26
 */
@DisplayName("BillingOnDiskService group disk membership")
@Tag("unit")
@Tag("billing")
class BillingOnDiskServiceGroupDiskUnitTest extends CarlosUnitTestBase {

    private static final String GROUP_NO = "1234";
    private static final String CURRENT_USER = "999998";
    private static final int DISK_ID = 20;

    private ProviderDao providerDao;
    private BillingDiskCreationService diskCreationService;
    private BillingOnDiskTransactionService transactionService;
    private ObjectFactory<OhipClaimFileService> claimFileFactory;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private BillingOnDiskService service;
    private SecurityInfoManager security;
    private BillingReviewLoader reviews;
    private LoggedInInfo login;

    @org.junit.jupiter.api.io.TempDir java.nio.file.Path outputDirectory;
    private Object oldHome;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        oldHome = io.github.carlos_emr.CarlosProperties.getInstance().put("HOME_DIR", outputDirectory.toString());
        // ProviderBillCenter (constructed inside the service) resolves these via SpringUtils.
        createAndRegisterMock(ProviderBillCenterDao.class);
        createAndRegisterMock(BillCenterDao.class);

        diskCreationService = mock(BillingDiskCreationService.class);
        transactionService = mock(BillingOnDiskTransactionService.class);
        claimFileFactory = mock(ObjectFactory.class);

        login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn(CURRENT_USER);
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(login);

        when(diskCreationService.getCurSoloProvider()).thenReturn(List.of());
        when(diskCreationService.createNewGrpDiskName(anyList(), anyList(), eq(GROUP_NO), eq(CURRENT_USER)))
                .thenReturn(DISK_ID);
        when(diskCreationService.createBatchHeader(any(BillingProviderDto.class), eq("" + DISK_ID),
                anyString(), anyString(), eq(CURRENT_USER))).thenReturn(40);
        var dto = new io.github.carlos_emr.carlos.billings.ca.on.dto.BillingBatchHeaderDto();
        dto.setId("40");
        when(diskCreationService.prepareBatchHeader(any(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(new BillingDiskCreationService.PreparedBatchHeader(dto, dto));
        when(diskCreationService.getOhipfilename(DISK_ID)).thenReturn("group.txt");
        when(diskCreationService.getHtmlfilename(anyInt(), anyString())).thenReturn("group.html");

        providerDao = mock(ProviderDao.class);
        security = mock(SecurityInfoManager.class);
        reviews = mock(BillingReviewLoader.class);
        service = new BillingOnDiskService(providerDao, diskCreationService,
                mock(BillingOnDiskLoader.class), claimFileFactory, transactionService,
                security, reviews, mock(ProviderDataDao.class), mock(BillingOnFileAccessService.class));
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
    void shouldRejectMissingSession_beforeResolvingGenerationProviders() {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(null);
        assertThatThrownBy(() -> service.generateNewDisk(allProvidersRequest())).isInstanceOf(SecurityException.class);
        org.mockito.Mockito.verifyNoInteractions(security, reviews, providerDao, diskCreationService, claimFileFactory);
    }

    @Test
    void shouldRejectMissingSession_beforeResolvingRegenerationOwnership() {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(null);
        MockHttpServletRequest request = allProvidersRequest();
        request.setParameter("diskId", String.valueOf(DISK_ID));

        assertThatThrownBy(() -> service.regenerateDisk(request))
                .isInstanceOf(SecurityException.class).hasMessage("missing session");

        org.mockito.Mockito.verifyNoInteractions(security, reviews, providerDao, diskCreationService, claimFileFactory, transactionService);
    }

    @Test
    void shouldGenerateOnlyEligibleTeamMembers_whenAllProvidersIncludesOtherSoloAndGroupBillers() {
        when(security.hasPrivilege(login, "_team_billing_only", "r", null)).thenReturn(true);
        when(reviews.getTeamProviderBillingStr(CURRENT_USER)).thenReturn(List.of(
                new ProviderDropdownEntry("101", "FAKE", "Biller", "010100", GROUP_NO, "00")));
        var otherSolo = provider("103");
        otherSolo.setBillingGroupNo("0000");
        when(diskCreationService.getCurSoloProvider()).thenReturn(List.of(otherSolo));
        givenGroupMembers(provider("101"), provider("102"));
        var member = memberWriter("team-file", BigDecimal.TEN, 1);
        var output = mock(OhipClaimFileService.class);
        when(claimFileFactory.getObject()).thenReturn(member, output);

        service.generateNewDisk(allProvidersRequest());

        verify(diskCreationService).createNewGrpDiskName(List.of("101"), List.of("010100"), GROUP_NO, CURRENT_USER);
        verify(diskCreationService, never()).createNewSoloDiskName(any(), any());
        verify(output).writeNewFile(eq("team-file"), any(BillingOutputFiles.NewFiles.class));
    }

    @Test
    void shouldRefuseOutsideProviderAndEmptyRestrictedSet_beforeAnyDiskOrClaimReads() {
        when(security.hasPrivilege(login, "_team_billing_only", "r", null)).thenReturn(true);
        var request = allProvidersRequest();
        request.setParameter("providers", "102");
        when(reviews.getTeamProviderBillingStr(CURRENT_USER)).thenReturn(List.of(
                new ProviderDropdownEntry("101", "FAKE", "Biller", "010100", GROUP_NO, "00")));

        assertThatThrownBy(() -> service.generateNewDisk(request)).isInstanceOf(BillingValidationException.class);
        when(reviews.getTeamProviderBillingStr(CURRENT_USER)).thenReturn(List.of());
        assertThatThrownBy(() -> service.generateNewDisk(allProvidersRequest())).isInstanceOf(BillingValidationException.class);
        org.mockito.Mockito.verifyNoInteractions(providerDao, diskCreationService, claimFileFactory, transactionService);
    }

    @Test
    void shouldIncludeZeroTotalProvider_whenProviderHasClaimItems() {
        OhipClaimFileService zeroTotal = memberWriter("zero-body", BigDecimal.ZERO, 2);
        OhipClaimFileService paid = memberWriter("paid-body", BigDecimal.TEN, 1);
        OhipClaimFileService ohipFile = mock(OhipClaimFileService.class);
        givenGroupMembers(provider("101"), provider("102"));
        when(claimFileFactory.getObject()).thenReturn(zeroTotal, paid, ohipFile);

        service.generateNewDisk(allProvidersRequest());

        verify(ohipFile).writeNewFile(eq("zero-bodypaid-body"), any(BillingOutputFiles.NewFiles.class));
        verify(zeroTotal).writeNewHtml(eq("<html>zero-body</html>"), any(BillingOutputFiles.NewFiles.class));
        verify(paid).writeNewHtml(eq("<html>paid-body</html>"), any(BillingOutputFiles.NewFiles.class));
        verify(transactionService).finalizeGeneratedDisks(eq(List.of(zeroTotal, paid)), eq(DISK_ID), any(BillingOnDiskTransactionService.Outcome.class));
    }

    @Test
    void shouldIncludeProvider_whenClaimItemsNetToZero() {
        OhipClaimFileService netZero = memberWriter("net-zero-body", new BigDecimal("0.00"), 3);
        OhipClaimFileService ohipFile = mock(OhipClaimFileService.class);
        givenGroupMembers(provider("101"));
        when(claimFileFactory.getObject()).thenReturn(netZero, ohipFile);

        service.generateNewDisk(allProvidersRequest());

        verify(ohipFile).writeNewFile(eq("net-zero-body"), any(BillingOutputFiles.NewFiles.class));
        verify(transactionService).finalizeGeneratedDisks(eq(List.of(netZero)), eq(DISK_ID), any(BillingOnDiskTransactionService.Outcome.class));
    }

    @Test
    void shouldOmitProviderBatch_whenProviderHasNoClaimItems() {
        OhipClaimFileService empty = memberWriter("empty-header-and-trailer", BigDecimal.ZERO, 0);
        OhipClaimFileService paid = memberWriter("paid-body", BigDecimal.TEN, 1);
        OhipClaimFileService ohipFile = mock(OhipClaimFileService.class);
        givenGroupMembers(provider("101"), provider("102"));
        when(claimFileFactory.getObject()).thenReturn(empty, paid, ohipFile);

        service.generateNewDisk(allProvidersRequest());

        verify(ohipFile).writeNewFile(eq("paid-body"), any(BillingOutputFiles.NewFiles.class));
        verify(empty, never()).writeNewHtml(anyString(), any(BillingOutputFiles.NewFiles.class));
        verify(transactionService).finalizeGeneratedDisks(eq(List.of(paid)), eq(DISK_ID), any(BillingOnDiskTransactionService.Outcome.class));
    }

    @Test
    void shouldWriteEmptyGroupFileWithoutFinalizing_whenNoProviderHasClaimItems() {
        // OSCAR 19 contract: the disk row and headers already exist, so the listed
        // download exists too (an empty claim file); no member is finalized.
        OhipClaimFileService first = memberWriter("empty-1", BigDecimal.ZERO, 0);
        OhipClaimFileService second = memberWriter("empty-2", BigDecimal.ZERO, 0);
        OhipClaimFileService output = mock(OhipClaimFileService.class);
        givenGroupMembers(provider("101"), provider("102"));
        when(claimFileFactory.getObject()).thenReturn(first, second, output);

        service.generateNewDisk(allProvidersRequest());

        verify(first, never()).writeNewFile(anyString(), any(BillingOutputFiles.NewFiles.class));
        verify(second, never()).writeNewFile(anyString(), any(BillingOutputFiles.NewFiles.class));
        verify(first, never()).writeNewHtml(anyString(), any(BillingOutputFiles.NewFiles.class));
        verify(output).setOhipFilename("group.txt");
        verify(output).writeNewFile(eq(""), any(BillingOutputFiles.NewFiles.class));
        verify(transactionService, never()).finalizeGeneratedDisks(anyList(), anyInt(), any(BillingOnDiskTransactionService.Outcome.class));
    }

    @Test
    void shouldLogAndContinue_whenEmptyGroupFileCannotBeWritten() {
        // The claimless disk's rows are already committed and nothing is billed on it:
        // a failed empty-file write must not abort the run or surface as an error page.
        OhipClaimFileService first = memberWriter("empty-1", BigDecimal.ZERO, 0);
        OhipClaimFileService output = mock(OhipClaimFileService.class);
        givenGroupMembers(provider("101"));
        when(claimFileFactory.getObject()).thenReturn(first, output);
        org.mockito.Mockito.doThrow(new BillingFileWriteException("disk full")).when(output).writeNewFile(eq(""), any(BillingOutputFiles.NewFiles.class));
        MockHttpServletRequest request = allProvidersRequest();

        service.generateNewDisk(request);

        verify(output).writeNewFile(eq(""), any(BillingOutputFiles.NewFiles.class));
        verify(transactionService, never()).finalizeGeneratedDisks(anyList(), anyInt(), any(BillingOnDiskTransactionService.Outcome.class));
        // The operator is told on the MRI page which disk lacks its file.
        @SuppressWarnings("unchecked")
        List<String> warnings = (List<String>) request.getAttribute(BillingOnDiskService.GENERATION_WARNINGS_ATTRIBUTE);
        assertThat(warnings).singleElement().asString().contains("disk " + DISK_ID).contains("Regenerate");
    }

    @Test
    void shouldPreserveAFileAppearingAfterAllocation_whenPublishingAnEmptyGroup() throws Exception {
        var emptyMember = memberWriter("empty", BigDecimal.ZERO, 0);
        var output = mock(OhipClaimFileService.class);
        givenGroupMembers(provider("101"));
        org.mockito.Mockito.doCallRealMethod().when(output).setOhipFilename(anyString());
        org.mockito.Mockito.doCallRealMethod().when(output).writeNewFile(anyString(), any());
        var existing = outputDirectory.resolve("group.txt");
        when(claimFileFactory.getObject()).thenReturn(emptyMember).thenAnswer(call -> {
            java.nio.file.Files.writeString(existing, "independent submission");
            return output;
        });
        var request = allProvidersRequest();
        service.generateNewDisk(request);
        assertThat(existing).hasContent("independent submission");
        assertThat((List<?>) request.getAttribute(BillingOnDiskService.GENERATION_WARNINGS_ATTRIBUTE))
                .singleElement().asString().contains("Reconcile the existing file");
        verify(transactionService).retireUnpublishedDisk(DISK_ID);
        verify(transactionService, never()).finalizeGeneratedDisks(anyList(), anyInt(), any());
    }

    @Test
    void shouldRollBackOnlyPublishedGroupPreviews_whenTheNewClaimNameBecomesOccupied() throws Exception {
        var first = memberWriter("first", BigDecimal.ONE, 1);
        var second = memberWriter("second", BigDecimal.ONE, 1);
        var output = mock(OhipClaimFileService.class);
        givenGroupMembers(provider("101"), provider("102"));
        when(diskCreationService.getHtmlfilename(DISK_ID, "101")).thenReturn("first.html");
        when(diskCreationService.getHtmlfilename(DISK_ID, "102")).thenReturn("second.html");
        for (var member : List.of(first, second)) {
            org.mockito.Mockito.doCallRealMethod().when(member).setHtmlFilename(anyString());
            org.mockito.Mockito.doCallRealMethod().when(member).writeNewHtml(anyString(), any());
        }
        org.mockito.Mockito.doCallRealMethod().when(output).setOhipFilename(anyString());
        org.mockito.Mockito.doAnswer(call -> {
            assertThat(outputDirectory.resolve("first.html")).hasContent("<html>first</html>");
            assertThat(outputDirectory.resolve("second.html")).hasContent("<html>second</html>");
            java.nio.file.Files.writeString(outputDirectory.resolve("group.txt"), "prior claim");
            return call.callRealMethod();
        }).when(output).writeNewFile(anyString(), any());
        when(claimFileFactory.getObject()).thenReturn(first, second, output);
        assertThatThrownBy(() -> service.generateNewDisk(allProvidersRequest())).isInstanceOf(BillingFileWriteException.class);
        assertThat(outputDirectory.resolve("group.txt")).hasContent("prior claim");
        assertThat(outputDirectory.resolve("first.html")).doesNotExist();
        assertThat(outputDirectory.resolve("second.html")).doesNotExist();
        verify(transactionService).retireUnpublishedDisk(DISK_ID);
        verify(transactionService, never()).finalizeGeneratedDisks(anyList(), anyInt(), any());
    }

    @Test
    void shouldWriteMissingEmptyFile_whenRegeneratingClaimlessGroupDisk() {
        // A claimless disk whose empty file was never written (a failed write at
        // generation) gets it on regeneration; nothing is finalized.
        OhipClaimFileService empty = memberWriter("empty-body", BigDecimal.ZERO, 0);
        when(empty.outputFileExists()).thenReturn(false);
        when(diskCreationService.getProvider("20")).thenReturn(List.of(provider("101")));
        when(claimFileFactory.getObject()).thenReturn(empty);
        MockHttpServletRequest request = allProvidersRequest();
        request.setParameter("diskId", "20");

        service.regenerateDisk(request);

        verify(empty).writeFile("");
        verify(empty, never()).writeHtml(anyString());
        verify(transactionService, never()).finalizeGeneratedDisks(anyList(), anyInt(), any(BillingOnDiskTransactionService.Outcome.class));
    }

    @Test
    void shouldReportClaimRecords_byItemCountNotTotal() {
        assertThat(BillingOnDiskService.hasClaimRecords(memberWriter("b", BigDecimal.ZERO, 1))).isTrue();
        assertThat(BillingOnDiskService.hasClaimRecords(memberWriter("b", BigDecimal.TEN, 0))).isFalse();
    }

    @Test
    void shouldOmitEmptyProvider_whenRegeneratingGroupDisk() {
        OhipClaimFileService empty = memberWriter("empty-body", BigDecimal.ZERO, 0);
        OhipClaimFileService zero = memberWriter("zero-body", BigDecimal.ZERO, 2);
        when(diskCreationService.getProvider("20")).thenReturn(List.of(provider("101"), provider("102")));
        when(claimFileFactory.getObject()).thenReturn(empty, zero);
        MockHttpServletRequest request = allProvidersRequest();
        request.setParameter("diskId", "20");

        service.regenerateDisk(request);

        verify(zero).writeFile("zero-body");
        verify(empty, never()).writeHtml(anyString());
        verify(transactionService).finalizeGeneratedDisks(eq(List.of(zero)), eq(DISK_ID), any(BillingOnDiskTransactionService.Outcome.class));
    }

    @Test
    void shouldWriteSameBytesAsGeneration_whenRegeneratingTwoMemberGroupDisk() {
        // Members are joined with a bare CR, so regeneration must write the same
        // bytes generation wrote (#7154 A2), with no extra newline after each member.
        OhipClaimFileService memberA = memberWriter("bodyA", BigDecimal.TEN, 1);
        OhipClaimFileService memberB = memberWriter("bodyB", BigDecimal.TEN, 1);
        OhipClaimFileService ohipFile = mock(OhipClaimFileService.class);
        givenGroupMembers(provider("101"), provider("102"));
        when(claimFileFactory.getObject()).thenReturn(memberA, memberB, ohipFile);
        service.generateNewDisk(allProvidersRequest());
        verify(ohipFile).writeNewFile(eq("bodyAbodyB"), any(BillingOutputFiles.NewFiles.class));

        OhipClaimFileService regenA = memberWriter("bodyA", BigDecimal.TEN, 1);
        OhipClaimFileService regenB = memberWriter("bodyB", BigDecimal.TEN, 1);
        when(diskCreationService.getProvider("20")).thenReturn(List.of(provider("101"), provider("102")));
        when(claimFileFactory.getObject()).thenReturn(regenA, regenB);
        MockHttpServletRequest request = allProvidersRequest();
        request.setParameter("diskId", "20");

        service.regenerateDisk(request);

        verify(regenB).writeFile("bodyAbodyB");
    }

    @Test
    void shouldPreserveExistingDisk_whenRegenerationContainsNoClaimItems() {
        OhipClaimFileService empty = memberWriter("empty-body", BigDecimal.ZERO, 0);
        when(empty.outputFileExists()).thenReturn(true);
        when(empty.getErrorMsg()).thenReturn("The billing no:77 has no service item to send and was left out.<br>");
        when(diskCreationService.getProvider("20")).thenReturn(List.of(provider("101")));
        when(claimFileFactory.getObject()).thenReturn(empty);
        MockHttpServletRequest request = allProvidersRequest();
        request.setParameter("diskId", "20");

        service.regenerateDisk(request);

        verify(empty, never()).backupFileForRollback();
        verify(empty, never()).writeFile(anyString());
        verify(transactionService, never()).finalizeGeneratedDisks(anyList(), anyInt(), any(BillingOnDiskTransactionService.Outcome.class));
        assertThat((List<?>) request.getAttribute(BillingOnDiskService.GENERATION_WARNINGS_ATTRIBUTE))
                .singleElement().asString().contains("Proposed replacement. The billing no:77",
                        "No claim records were written during regeneration.", "The original file was kept.")
                .doesNotContain("The file was written.");
    }

    @Test
    void shouldReplaceTheOriginalFile_whenAllMemberClaimsWereRefiled() {
        OhipClaimFileService writer = memberWriter("empty-header-and-trailer", BigDecimal.ZERO, 0);
        when(writer.findGroupClaimLinksOutsideDisk(DISK_ID)).thenReturn(List.of(new ClaimDiskLink(12345678, true)));
        when(writer.originalFileHasOnlyOmittedClaims(Set.of(12345678))).thenReturn(true);
        when(writer.getErrorMsg()).thenReturn("The billing no:12345678 was sent again in a later claim file and was left out of this regenerated file.<br>");
        when(diskCreationService.getProvider("20")).thenReturn(List.of(provider("101")));
        when(claimFileFactory.getObject()).thenReturn(writer);
        MockHttpServletRequest request = allProvidersRequest();
        request.setParameter("diskId", "20");
        org.mockito.Mockito.doAnswer(invocation -> {
            assertThat(request.getAttribute(BillingOnDiskService.GENERATION_WARNINGS_ATTRIBUTE)).isNull();
            return null;
        }).when(transactionService).finalizeGeneratedDisks(anyList(), eq(DISK_ID), any());
        service.regenerateDisk(request);
        verify(writer).writeFile("");
        assertThat((List<?>) request.getAttribute(BillingOnDiskService.GENERATION_WARNINGS_ATTRIBUTE)).first()
                .asString().contains("The billing no:12345678 was sent again in a later claim file and was left out of this regenerated file.",
                        "The file was written.");
    }

    @Test
    void shouldKeepFatalProviderErrorWithoutSuccessWarnings_whenALaterGroupMemberHasAFatalError() {
        OhipClaimFileService first = memberWriter("first", BigDecimal.ONE, 1);
        OhipClaimFileService last = memberWriter("last", BigDecimal.TEN, 1);
        when(first.getErrorMsg()).thenReturn("The billing no:77 has no service item to send and was left out.<br>");
        when(last.getErrorFatalMsg()).thenReturn("Header1: Date of birth missing or invalid! - 88<br>");
        when(diskCreationService.getProvider("20")).thenReturn(List.of(provider("101"), provider("102")));
        when(claimFileFactory.getObject()).thenReturn(first, last);
        MockHttpServletRequest request = allProvidersRequest();
        request.setParameter("diskId", "20");

        assertThatThrownBy(() -> service.regenerateDisk(request))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.ClaimFileValidationException.class)
                .hasMessageContaining("Provider 102").hasMessageContaining("missing or invalid! - 88")
                .hasMessageContaining("Nothing was written");

        assertThat(request.getAttribute(BillingOnDiskService.GENERATION_WARNINGS_ATTRIBUTE)).isNull();
        verify(first, never()).backupHtmlForRollback();
        verify(last, never()).writeFile(anyString());
        verify(transactionService, never()).finalizeGeneratedDisks(anyList(), anyInt(), any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldPublishOnlyWithEligibleClaims_whenAConfirmedRefileAndAMissingDiskCoexist(boolean hasEligibleClaims) {
        OhipClaimFileService writer = memberWriter("eligible-body", BigDecimal.ZERO, hasEligibleClaims ? 1 : 0);
        when(writer.outputFileExists()).thenReturn(true);
        when(writer.findGroupClaimLinksOutsideDisk(DISK_ID))
                .thenReturn(List.of(new ClaimDiskLink(12345678, true), new ClaimDiskLink(12345679, false)));
        when(diskCreationService.getProvider("20")).thenReturn(List.of(provider("101")));
        when(claimFileFactory.getObject()).thenReturn(writer);
        MockHttpServletRequest request = allProvidersRequest();
        request.setParameter("diskId", "20");

        service.regenerateDisk(request);

        if (hasEligibleClaims) {
            verify(writer).writeFile("eligible-body");
            verify(transactionService).finalizeGeneratedDisks(eq(List.of(writer)), eq(DISK_ID), any());
        } else {
            verify(writer, never()).writeFile(anyString());
            verify(transactionService, never()).finalizeGeneratedDisks(anyList(), anyInt(), any());
        }
        assertThat((List<?>) request.getAttribute(BillingOnDiskService.GENERATION_WARNINGS_ATTRIBUTE))
                .hasSize(2).satisfiesExactly(
                        warning -> assertThat(warning.toString()).contains("claims 12345678 were sent again on another disk",
                                hasEligibleClaims ? "were left out of this regenerated file." : "These claims remain in the original file."),
                        warning -> assertThat(warning.toString()).contains("claims 12345679 link to a different batch whose disk record is missing.",
                                hasEligibleClaims ? "The replacement excluded these claims." : "The original file was kept."));
    }

    @Test
    void shouldRestoreOriginalGroupFiles_whenAnEmptyReplacementFails() {
        OhipClaimFileService first = memberWriter("empty-first", BigDecimal.ZERO, 0);
        OhipClaimFileService last = memberWriter("empty-last", BigDecimal.ZERO, 0);
        when(first.findGroupClaimLinksOutsideDisk(DISK_ID)).thenReturn(List.of(new ClaimDiskLink(12345678, true)));
        when(first.originalFileHasOnlyOmittedClaims(Set.of(12345678))).thenReturn(true);
        when(first.getErrorMsg()).thenReturn("The billing no:77 has no service item to send and was left out.<br>");
        when(diskCreationService.getProvider("20")).thenReturn(List.of(provider("101"), provider("102")));
        when(claimFileFactory.getObject()).thenReturn(first, last);
        doThrow(new BillingFileWriteException("empty replacement failed")).when(last).writeFile("");
        MockHttpServletRequest request = allProvidersRequest();
        request.setParameter("diskId", "20");

        assertThatThrownBy(() -> service.regenerateDisk(request))
                .isInstanceOf(BillingFileWriteException.class).hasMessageContaining("empty replacement failed");

        assertThat(request.getAttribute(BillingOnDiskService.GENERATION_WARNINGS_ATTRIBUTE)).isNull();
        verify(last).restoreRenamedFile();
        verify(first).restoreHtmlForRollback();
        verify(last).restoreHtmlForRollback();
        verify(transactionService, never()).finalizeGeneratedDisks(anyList(), anyInt(), any());
    }

    @Test
    void shouldKeepOldGroup_whenAnOriginalAccountWasNeitherOmittedNorConfirmedRefiled() {
        OhipClaimFileService first = memberWriter("empty-first", BigDecimal.ZERO, 0);
        OhipClaimFileService second = memberWriter("empty-second", BigDecimal.ZERO, 0);
        when(first.outputFileExists()).thenReturn(true);
        when(first.getGroupClaimsOmittedByValidation()).thenReturn(Set.of(12345678));
        when(first.getErrorMsg()).thenReturn("The billing no:12345678 is a WCB claim and was left out.<br>");
        when(second.getErrorMsg()).thenReturn("The billing no:12345679 is linked to a different batch on this disk.<br>");
        when(diskCreationService.getProvider("20")).thenReturn(List.of(provider("101"), provider("102")));
        when(claimFileFactory.getObject()).thenReturn(first, second);
        MockHttpServletRequest request = allProvidersRequest();
        request.setParameter("diskId", "20");

        service.regenerateDisk(request);

        verify(first).originalFileHasOnlyOmittedClaims(Set.of(12345678));
        verify(first, never()).writeFile(anyString());
        verify(second, never()).writeFile(anyString());
        verify(transactionService, never()).finalizeGeneratedDisks(anyList(), anyInt(), any());
        assertThat((List<?>) request.getAttribute(BillingOnDiskService.GENERATION_WARNINGS_ATTRIBUTE)).hasSize(2)
                .allSatisfy(warning -> assertThat(warning.toString()).contains("The original file was kept.")
                        .doesNotContain("The file was written."));
    }

    @Test
    void shouldPreserveOriginalFile_whenRegenerationRenameFails() {
        OhipClaimFileService writer = memberWriter("new-body", BigDecimal.TEN, 1);
        when(diskCreationService.getProvider("20")).thenReturn(List.of(provider("101")));
        when(claimFileFactory.getObject()).thenReturn(writer);
        doThrow(new IllegalStateException("rename failed")).when(writer).backupFileForRollback();
        MockHttpServletRequest request = allProvidersRequest();
        request.setParameter("diskId", "20");

        assertThatThrownBy(() -> service.regenerateDisk(request)).isInstanceOf(IllegalStateException.class);

        verify(writer, never()).deleteOhipFileQuietly();
        verify(transactionService, never()).finalizeGeneratedDisks(anyList(), anyInt(), any(BillingOnDiskTransactionService.Outcome.class));
    }

    @Test
    void shouldKeepOtherGroupMembersUntouched_whenOneProviderIsSelected() {
        var selected = new io.github.carlos_emr.carlos.commn.model.Provider();
        selected.setProviderNo("101");
        selected.setComments("<xml_p_billinggroup_no>1234</xml_p_billinggroup_no>");
        when(providerDao.getProvider("101")).thenReturn(selected);
        givenGroupMembers(provider("101"), provider("102"));
        OhipClaimFileService zero = memberWriter("zero-body", BigDecimal.ZERO, 2);
        OhipClaimFileService other = memberWriter("other-body", BigDecimal.TEN, 1);
        OhipClaimFileService output = mock(OhipClaimFileService.class);
        when(claimFileFactory.getObject()).thenReturn(zero, other, output);
        MockHttpServletRequest request = allProvidersRequest();
        request.setParameter("providers", "101");

        service.generateNewDisk(request);

        verify(transactionService).finalizeGeneratedDisks(eq(List.of(zero)), eq(DISK_ID), any(BillingOnDiskTransactionService.Outcome.class));
        verify(other, never()).createBillingFileStr(any(), anyString(), any(), anyBoolean(), anyString(), anyBoolean(), anyBoolean());
    }

    @Test
    void shouldRenderCompleteGroupBeforeWritingHtml_whenLaterProviderFails() {
        OhipClaimFileService first = memberWriter("first-body", BigDecimal.ZERO, 2);
        OhipClaimFileService second = memberWriter("second-body", BigDecimal.TEN, 1);
        givenGroupMembers(provider("101"), provider("102"));
        when(claimFileFactory.getObject()).thenReturn(first, second);
        doThrow(new IllegalStateException("render failed")).when(second)
                .createBillingFileStr(any(), anyString(), any(), anyBoolean(), anyString(), anyBoolean(), anyBoolean());

        assertThatThrownBy(() -> service.generateNewDisk(allProvidersRequest())).isInstanceOf(IllegalStateException.class);

        verify(first, never()).writeHtml(anyString());
        verify(transactionService, never()).finalizeGeneratedDisks(anyList(), anyInt(), any(BillingOnDiskTransactionService.Outcome.class));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldRestoreEveryPreview_whenLaterGroupWriteFails(boolean restorationFails) {
        var first = memberWriter("first", BigDecimal.ZERO, 2);
        var second = memberWriter("second", BigDecimal.TEN, 1);
        when(diskCreationService.getProvider("20")).thenReturn(List.of(provider("101"), provider("102")));
        when(claimFileFactory.getObject()).thenReturn(first, second);
        doThrow(new BillingFileWriteException("second preview failed")).when(second).writeHtml(anyString());
        if (restorationFails) doThrow(new BillingFileWriteException("restore failed")).when(first).restoreHtmlForRollback();
        var request = allProvidersRequest();
        request.setParameter("diskId", "20");

        assertThatThrownBy(() -> service.regenerateDisk(request))
                .isInstanceOf(BillingFileWriteException.class)
                .hasMessageContaining(restorationFails ? "Reconcile retained files" : "second preview failed");

        verify(first).backupHtmlForRollback();
        verify(second).backupHtmlForRollback();
        verify(second).restoreRenamedFile();
        verify(first).restoreHtmlForRollback();
        verify(second).restoreHtmlForRollback();
        verify(transactionService, never()).finalizeGeneratedDisks(anyList(), anyInt(), any(BillingOnDiskTransactionService.Outcome.class));
    }

    private void givenGroupMembers(BillingProviderDto... providers) {
        when(diskCreationService.getCurGrpProvider()).thenReturn(new ArrayList<>(List.of(providers)));
    }

    @Test
    void shouldRejectInvalidGroup_beforeAnySoloOrGroupWriteForAllProviders() {
        BillingProviderDto solo = provider("101");
        solo.setBillingGroupNo("0000");
        BillingProviderDto invalid = provider("102");
        invalid.setBillingGroupNo("12345");
        when(diskCreationService.getCurSoloProvider()).thenReturn(List.of(solo));
        givenGroupMembers(provider("103"), invalid);

        assertThatThrownBy(() -> service.generateNewDisk(allProvidersRequest()))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException.class)
                .hasMessageContaining("group");

        verify(diskCreationService, never()).createNewSoloDiskName(anyString(), anyString());
        verify(diskCreationService, never()).createNewGrpDiskName(anyList(), anyList(), anyString(), anyString());
        org.mockito.Mockito.verifyNoInteractions(claimFileFactory, transactionService);
    }

    @Test
    void shouldRejectInvalidGroup_beforeWritingSelectedProvider() {
        BillingProviderDto invalid = provider("102");
        invalid.setBillingGroupNo("12345");
        givenGroupMembers(invalid);
        var selected = mock(io.github.carlos_emr.carlos.commn.model.Provider.class);
        when(selected.getComments()).thenReturn("<xml_p_billinggroup_no>12345</xml_p_billinggroup_no>");
        when(providerDao.getProvider("102")).thenReturn(selected);
        var request = allProvidersRequest();
        request.setParameter("providers", "102");

        assertThatThrownBy(() -> service.generateNewDisk(request))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException.class)
                .hasMessageContaining("group");

        verify(diskCreationService, never()).createNewGrpDiskName(anyList(), anyList(), anyString(), anyString());
        org.mockito.Mockito.verifyNoInteractions(claimFileFactory, transactionService);
    }

    @Test
    void shouldRejectUnavailableSelectedGroupProvider_beforeAnyWrite() {
        givenGroupMembers(provider("101"));
        var selected = mock(io.github.carlos_emr.carlos.commn.model.Provider.class);
        when(selected.getComments()).thenReturn("<xml_p_billinggroup_no>1234</xml_p_billinggroup_no>");
        when(providerDao.getProvider("102")).thenReturn(selected);
        var request = allProvidersRequest();
        request.setParameter("providers", "102");

        assertThatThrownBy(() -> service.generateNewDisk(request))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException.class)
                .hasMessage("Selected provider is not available for group billing.");

        verify(diskCreationService, never()).createNewSoloDiskName(anyString(), anyString());
        verify(diskCreationService, never()).createNewGrpDiskName(anyList(), anyList(), anyString(), anyString());
        org.mockito.Mockito.verifyNoInteractions(claimFileFactory, transactionService);
    }

    @Test
    void shouldGenerateSelectedProvider_whenAnUnselectedGroupIsInvalid() {
        BillingProviderDto invalid = provider("102");
        invalid.setBillingGroupNo("12345");
        givenGroupMembers(provider("101"), invalid);
        var selected = mock(io.github.carlos_emr.carlos.commn.model.Provider.class);
        when(selected.getComments()).thenReturn("<xml_p_billinggroup_no>1234</xml_p_billinggroup_no>");
        when(providerDao.getProvider("101")).thenReturn(selected);
        var request = allProvidersRequest();
        request.setParameter("providers", "101");
        var member = memberWriter("selected-body", BigDecimal.TEN, 1);
        var output = mock(OhipClaimFileService.class);
        when(claimFileFactory.getObject()).thenReturn(member, output);

        service.generateNewDisk(request);

        verify(diskCreationService).createNewGrpDiskName(
                List.of("101"), List.of("010100"), GROUP_NO, CURRENT_USER);
        verify(output).writeNewFile(eq("selected-body"), any(BillingOutputFiles.NewFiles.class));
        verify(transactionService).finalizeGeneratedDisks(
                eq(List.of(member)), eq(DISK_ID), any(BillingOnDiskTransactionService.Outcome.class));
    }

    @Test
    void shouldRejectMalformedProviderFields_beforeAnySoloOrGroupWriteForAllProviders() {
        // The batch header is fixed width. A five-digit OHIP number or a one-digit
        // specialty code stopped the run on that provider after its disk had been
        // allocated, while the simulation (which substitutes 00 for the specialty)
        // still rendered. Every provider of the run is now checked first.
        BillingProviderDto solo = provider("101");
        solo.setBillingGroupNo("0000");
        solo.setOhipNo("12345");
        BillingProviderDto member = provider("102");
        member.setSpecialtyCode("8");
        when(diskCreationService.getCurSoloProvider()).thenReturn(List.of(solo));
        givenGroupMembers(provider("103"), member);

        assertThatThrownBy(() -> service.generateNewDisk(allProvidersRequest()))
                .isInstanceOfSatisfying(InvalidOhipProviderFieldsException.class, rejected ->
                        assertThat(rejected.getProblems()).containsExactly(
                                "Provider 101: the OHIP billing number must be exactly 6 digits.",
                                "Provider 102: the specialty code must be exactly 2 digits."));

        verify(diskCreationService, never()).createNewSoloDiskName(anyString(), anyString());
        verify(diskCreationService, never()).createNewGrpDiskName(anyList(), anyList(), anyString(), anyString());
        org.mockito.Mockito.verifyNoInteractions(claimFileFactory, transactionService);
    }

    @Test
    void shouldNotRepeatStoredValues_whenReportingMalformedProviderFields() {
        BillingProviderDto member = provider("102");
        member.setOhipNo("98765X1");
        member.setSpecialtyCode("XYZ");
        givenGroupMembers(member);

        assertThatThrownBy(() -> service.generateNewDisk(allProvidersRequest()))
                .isInstanceOfSatisfying(InvalidOhipProviderFieldsException.class, rejected -> {
                    assertThat(rejected.getProblems()).hasSize(2).allSatisfy(problem ->
                            assertThat(problem).startsWith("Provider 102: ")
                                    .doesNotContain("98765X1").doesNotContain("XYZ"));
                    assertThat(rejected.getMessage()).doesNotContain("98765X1").doesNotContain("XYZ");
                });
    }

    @Test
    void shouldGenerateSelectedProvider_whenAnUnselectedMemberHasMalformedOhipNumber() {
        BillingProviderDto other = provider("102");
        other.setOhipNo("1234567");
        givenGroupMembers(provider("101"), other);
        var selected = mock(io.github.carlos_emr.carlos.commn.model.Provider.class);
        when(selected.getComments()).thenReturn("<xml_p_billinggroup_no>1234</xml_p_billinggroup_no>");
        when(providerDao.getProvider("101")).thenReturn(selected);
        var request = allProvidersRequest();
        request.setParameter("providers", "101");
        var member = memberWriter("selected-body", BigDecimal.TEN, 1);
        var output = mock(OhipClaimFileService.class);
        when(claimFileFactory.getObject()).thenReturn(member, output);

        service.generateNewDisk(request);

        verify(diskCreationService).createNewGrpDiskName(
                List.of("101"), List.of("010100"), GROUP_NO, CURRENT_USER);
        verify(output).writeNewFile(eq("selected-body"), any(BillingOutputFiles.NewFiles.class));
    }

    @Test
    void shouldRejectSelectedGroupMember_whenItsSpecialtyCodeIsMalformed() {
        BillingProviderDto member = provider("101");
        member.setSpecialtyCode("008");
        givenGroupMembers(member);
        var selected = mock(io.github.carlos_emr.carlos.commn.model.Provider.class);
        when(selected.getComments()).thenReturn("<xml_p_billinggroup_no>1234</xml_p_billinggroup_no>");
        when(providerDao.getProvider("101")).thenReturn(selected);
        var request = allProvidersRequest();
        request.setParameter("providers", "101");

        assertThatThrownBy(() -> service.generateNewDisk(request))
                .isInstanceOfSatisfying(InvalidOhipProviderFieldsException.class, rejected ->
                        assertThat(rejected.getProblems()).containsExactly(
                                "Provider 101: the specialty code must be exactly 2 digits."));

        verify(diskCreationService, never()).createNewGrpDiskName(anyList(), anyList(), anyString(), anyString());
        org.mockito.Mockito.verifyNoInteractions(claimFileFactory, transactionService);
    }

    @Test
    void shouldTreatShortNumericGroup_asThatGroupZeroPadded() {
        // The provider record says "123"; the lookup service hands the disk flow
        // the normalized 0123 and the solo/group decision agrees with it.
        BillingProviderDto member = provider("101");
        member.setBillingGroupNo("0123");
        givenGroupMembers(member);
        var selected = mock(io.github.carlos_emr.carlos.commn.model.Provider.class);
        when(selected.getComments()).thenReturn("<xml_p_billinggroup_no>123</xml_p_billinggroup_no>");
        when(providerDao.getProvider("101")).thenReturn(selected);
        when(diskCreationService.createNewGrpDiskName(anyList(), anyList(), eq("0123"), eq(CURRENT_USER)))
                .thenReturn(DISK_ID);
        var request = allProvidersRequest();
        request.setParameter("providers", "101");
        var writer = memberWriter("padded-body", BigDecimal.TEN, 1);
        var output = mock(OhipClaimFileService.class);
        when(claimFileFactory.getObject()).thenReturn(writer, output);

        service.generateNewDisk(request);

        verify(diskCreationService).createNewGrpDiskName(
                List.of("101"), List.of("010100"), "0123", CURRENT_USER);
        verify(diskCreationService, never()).createNewSoloDiskName(anyString(), anyString());
        verify(output).writeNewFile(eq("padded-body"), any(BillingOutputFiles.NewFiles.class));
    }

    @Test
    void shouldTreatZeroOnlyGroup_asSoloBilling() {
        // "000" normalizes to 0000: the provider bills solo, not as group "000".
        var selected = mock(io.github.carlos_emr.carlos.commn.model.Provider.class);
        when(selected.getComments()).thenReturn("<xml_p_billinggroup_no>000</xml_p_billinggroup_no>");
        when(providerDao.getProvider("101")).thenReturn(selected);
        BillingProviderDto solo = provider("101");
        solo.setBillingGroupNo("0000");
        when(diskCreationService.getProviderObj("101")).thenReturn(solo);
        when(diskCreationService.createNewSoloDiskName("101", CURRENT_USER)).thenReturn(DISK_ID);
        var soloWriter = memberWriter("solo-body", BigDecimal.TEN, 1);
        when(claimFileFactory.getObject()).thenReturn(soloWriter);
        var request = allProvidersRequest();
        request.setParameter("providers", "101");

        service.generateNewDisk(request);

        verify(diskCreationService).createNewSoloDiskName("101", CURRENT_USER);
        verify(diskCreationService, never()).getCurGrpProvider();
        verify(diskCreationService, never()).createNewGrpDiskName(anyList(), anyList(), anyString(), anyString());
    }

    private static OhipClaimFileService memberWriter(String body, BigDecimal total, int recordCount) {
        OhipClaimFileService writer = mock(OhipClaimFileService.class);
        when(writer.getValue()).thenReturn(body);
        when(writer.getHtmlCode()).thenReturn("<html>" + body + "</html>");
        when(writer.getBigTotal()).thenReturn(total);
        when(writer.getRecordCount()).thenReturn(recordCount);
        return writer;
    }

    private static MockHttpServletRequest allProvidersRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContextPath("/ctx");
        request.getSession().setAttribute("user", CURRENT_USER);
        request.setParameter("providers", "all");
        request.setParameter("billcenter", "4");
        request.setParameter("xml_vdate", "2026-04-01");
        request.setParameter("xml_appointment_date", "2026-04-30");
        request.setParameter("curDate", "2026-04-30");
        return request;
    }

    private static BillingProviderDto provider(String providerNo) {
        BillingProviderDto provider = new BillingProviderDto();
        provider.setProviderNo(providerNo);
        provider.setOhipNo("0" + providerNo + "00");
        // The lookup service defaults a blank specialty to 00, so a real DTO always has one.
        provider.setSpecialtyCode("00");
        provider.setBillingGroupNo(GROUP_NO);
        return provider;
    }

    @Test
    void shouldStopProvider_whenClaimFileHasBatchBreakingError() {
        // The writer's fatal messages were only ever read by the simulation page;
        // generation published the file and marked the claims billed anyway.
        OhipClaimFileService writer = mock(OhipClaimFileService.class);
        when(writer.getErrorFatalMsg()).thenReturn("Header1: Date of birth missing or invalid! - 77<br>");
        MockHttpServletRequest request = allProvidersRequest();

        assertThatThrownBy(() -> BillingOnDiskService.requireValidClaimFile(writer, "101", request))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.ClaimFileValidationException.class)
                .hasMessageContaining("Provider 101")
                .hasMessageContaining("Date of birth missing or invalid! - 77")
                .hasMessageContaining("Nothing was written");
    }

    @Test
    void shouldWarnAndContinue_whenClaimFileHasClaimLevelErrors() {
        OhipClaimFileService writer = mock(OhipClaimFileService.class);
        when(writer.getErrorMsg()).thenReturn("77 - Header1: HIN is invalid!<br>");
        MockHttpServletRequest request = allProvidersRequest();

        BillingOnDiskService.requireValidClaimFile(writer, "101", request);

        @SuppressWarnings("unchecked")
        List<String> warnings = (List<String>) request.getAttribute(BillingOnDiskService.GENERATION_WARNINGS_ATTRIBUTE);
        assertThat(warnings).singleElement().asString()
                .contains("Provider 101").contains("77 - Header1: HIN is invalid!").doesNotContain("<br>");
    }

    @Test
    void shouldDescribeLeftOutClaims_whenClaimFileHasClaimLevelErrors() {
        OhipClaimFileService writer = mock(OhipClaimFileService.class);
        when(writer.getErrorMsg()).thenReturn("The billing no:77 is a WCB claim for a patient whose health card is not from Ontario; WCB claims need an Ontario health number. It was left out of this file.<br>");
        MockHttpServletRequest request = allProvidersRequest();

        BillingOnDiskService.requireValidClaimFile(writer, "101", request);

        @SuppressWarnings("unchecked")
        List<String> warnings = (List<String>) request.getAttribute(BillingOnDiskService.GENERATION_WARNINGS_ATTRIBUTE);
        assertThat(warnings).singleElement().asString()
                .contains("The billing no:77 is a WCB claim")
                .contains("Claims named as left out were not sent and keep their status");
    }

    @Test
    void shouldNotWriteGroupFile_whenMemberClaimFileCannotBeBuilt() {
        OhipClaimFileService broken = memberWriter("broken", BigDecimal.TEN, 2);
        when(broken.getErrorFatalMsg()).thenReturn("Item: non-ASCII character! - 5<br>");
        OhipClaimFileService output = mock(OhipClaimFileService.class);
        givenGroupMembers(provider("101"));
        when(claimFileFactory.getObject()).thenReturn(broken, output);

        assertThatThrownBy(() -> service.generateNewDisk(allProvidersRequest()))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.ClaimFileValidationException.class);

        verify(output, never()).writeNewFile(anyString(), any(BillingOutputFiles.NewFiles.class));
        verify(broken, never()).writeNewHtml(anyString(), any(BillingOutputFiles.NewFiles.class));
        verify(transactionService, never()).finalizeGeneratedDisks(anyList(), anyInt(), any(BillingOnDiskTransactionService.Outcome.class));
    }

    @Test
    void shouldRetireNewGroupDisk_whenMemberClaimFileCannotBeBuilt() {
        OhipClaimFileService broken = memberWriter("broken", BigDecimal.TEN, 2);
        when(broken.getErrorFatalMsg()).thenReturn("Item: non-ASCII character! - 5<br>");
        givenGroupMembers(provider("101"));
        when(claimFileFactory.getObject()).thenReturn(broken, mock(OhipClaimFileService.class));

        assertThatThrownBy(() -> service.generateNewDisk(allProvidersRequest()))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.ClaimFileValidationException.class);

        verify(transactionService).retireUnpublishedDisk(DISK_ID);
    }

    @Test
    void shouldRetireNewGroupDisk_whenRenderingThrowsBeforeValidation() {
        OhipClaimFileService broken = memberWriter("broken", BigDecimal.TEN, 2);
        doThrow(new IllegalArgumentException("invalid stored fee")).when(broken)
                .createBillingFileStr(any(), anyString(), any(), anyBoolean(), any(), anyBoolean(), anyBoolean());
        givenGroupMembers(provider("101"));
        when(claimFileFactory.getObject()).thenReturn(broken);
        assertThatThrownBy(() -> service.generateNewDisk(allProvidersRequest())).hasMessage("invalid stored fee");
        verify(transactionService).retireUnpublishedDisk(DISK_ID);
    }

    @Test
    void shouldRetireTheUnpublishedSoloDisk_whenAllProvidersIncludesAnInvalidSoloClaim() {
        BillingProviderDto solo = provider("101");
        solo.setBillingGroupNo("0000");
        when(diskCreationService.getCurSoloProvider()).thenReturn(List.of(solo));
        when(diskCreationService.createNewSoloDiskName("101", CURRENT_USER)).thenReturn(DISK_ID);
        OhipClaimFileService broken = memberWriter("invalid solo claim", BigDecimal.TEN, 1);
        when(broken.getErrorFatalMsg()).thenReturn("Item: non-ASCII character! - 5<br>");
        when(claimFileFactory.getObject()).thenReturn(broken);

        assertThatThrownBy(() -> service.generateNewDisk(allProvidersRequest()))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.ClaimFileValidationException.class)
                .hasMessageContaining("non-ASCII character");

        verify(transactionService).retireUnpublishedDisk(DISK_ID);
        verify(broken, never()).writeNewFile(anyString(), any(BillingOutputFiles.NewFiles.class));
        verify(broken, never()).writeNewHtml(anyString(), any(BillingOutputFiles.NewFiles.class));
        verify(transactionService, never()).finalizeGeneratedDisk(any(), anyInt(), any());
    }

    @Test
    void shouldPublishTheSoloFileAndPreview_whenAllProvidersIncludesAValidSoloClaim() {
        BillingProviderDto solo = provider("101");
        solo.setBillingGroupNo("0000");
        when(diskCreationService.getCurSoloProvider()).thenReturn(List.of(solo));
        when(diskCreationService.createNewSoloDiskName("101", CURRENT_USER)).thenReturn(DISK_ID);
        when(diskCreationService.getOhipfilename(DISK_ID)).thenReturn("solo.txt");
        when(diskCreationService.getHtmlfilename(DISK_ID, "101")).thenReturn("solo.html");
        OhipClaimFileService writer = memberWriter("FAKE solo claim", BigDecimal.TEN, 1);
        org.mockito.Mockito.doCallRealMethod().when(writer).setOhipFilename(anyString());
        org.mockito.Mockito.doCallRealMethod().when(writer).setHtmlFilename(anyString());
        org.mockito.Mockito.doCallRealMethod().when(writer).writeNewFile(anyString(), any());
        org.mockito.Mockito.doCallRealMethod().when(writer).writeNewHtml(anyString(), any());
        when(claimFileFactory.getObject()).thenReturn(writer);

        service.generateNewDisk(allProvidersRequest());

        assertThat(outputDirectory.resolve("solo.txt"))
                .hasBinaryContent("FAKE solo claim\032".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        assertThat(outputDirectory.resolve("solo.html")).hasContent("<html>FAKE solo claim</html>");
        verify(transactionService).finalizeGeneratedDisk(eq(writer), eq(DISK_ID), any());
        verify(transactionService, never()).retireUnpublishedDisk(DISK_ID);
    }

    @Test
    void shouldRetireNewGroupDisk_whenSecondMemberFailsValidation() {
        OhipClaimFileService valid = memberWriter("valid", BigDecimal.TEN, 2);
        OhipClaimFileService broken = memberWriter("broken", BigDecimal.TEN, 2);
        when(broken.getErrorFatalMsg()).thenReturn("Item: non-ASCII character! - 5<br>");
        OhipClaimFileService output = mock(OhipClaimFileService.class);
        givenGroupMembers(provider("101"), provider("102"));
        when(claimFileFactory.getObject()).thenReturn(valid, broken, output);

        assertThatThrownBy(() -> service.generateNewDisk(allProvidersRequest()))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.ClaimFileValidationException.class);

        verify(transactionService, org.mockito.Mockito.times(1)).retireUnpublishedDisk(DISK_ID);
        verify(output, never()).writeNewFile(anyString(), any(BillingOutputFiles.NewFiles.class));
    }

    @Test
    void shouldRejectInvalidOrReversedDates_insteadOfBillingEverything() {
        // Lenient parsing turned 2026-02-31 into 3 March and an unparseable end
        // date into no upper bound (every outstanding claim billed).
        assertThatThrownBy(() -> BillingOnDiskService.parseDateRange("2026-02-31", "2026-04-30", "2026-04-30 10:00:00"))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException.class)
                .hasMessageContaining("start date");
        assertThatThrownBy(() -> BillingOnDiskService.parseDateRange("2026-04-01", "not-a-date", "2026-04-30 10:00:00"))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException.class)
                .hasMessageContaining("end date");
        assertThatThrownBy(() -> BillingOnDiskService.parseDateRange("2026-05-01", "2026-04-30", "2026-04-30 10:00:00"))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException.class)
                .hasMessageContaining("after the end date");
        assertThat(BillingOnDiskService.parseDateRange("", "", "2026-04-30 10:11:12").getTo()).isNotNull();
        assertThat(BillingOnDiskService.parseDateRange("2026-04-01", "2026-04-30", "x").getFrom()).isNotNull();
    }

    @Test
    void shouldReportSelectedProvider_whenNotBillable() {
        // Used to be a silent no-op that still audited a successful generation.
        when(providerDao.getProvider("999")).thenReturn(null);
        when(diskCreationService.getProviderObj("999")).thenReturn(null);
        MockHttpServletRequest request = allProvidersRequest();
        request.setParameter("providers", "999");

        assertThatThrownBy(() -> service.generateNewDisk(request))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException.class)
                .hasMessageContaining("not billable");
    }

    @Test
    void shouldWarnAboutOmittedMembers_whenRegeneratingGroupDisk() {
        OhipClaimFileService zero = memberWriter("zero-body", BigDecimal.ZERO, 2);
        when(diskCreationService.getDiskProviderNos("20")).thenReturn(List.of("101", "102"));
        when(diskCreationService.getProvider("20")).thenReturn(List.of(provider("101")));
        when(claimFileFactory.getObject()).thenReturn(zero);
        MockHttpServletRequest request = allProvidersRequest();
        request.setParameter("diskId", "20");

        service.regenerateDisk(request);

        @SuppressWarnings("unchecked")
        List<String> warnings = (List<String>) request.getAttribute(BillingOnDiskService.GENERATION_WARNINGS_ATTRIBUTE);
        assertThat(warnings).singleElement().asString().contains("102").contains("left out");
    }

    @Test
    void shouldRefuseRegeneration_whenNoBillableMemberRemains() {
        when(diskCreationService.getDiskProviderNos("20")).thenReturn(List.of("101"));
        when(diskCreationService.getProvider("20")).thenReturn(List.of());
        MockHttpServletRequest request = allProvidersRequest();
        request.setParameter("diskId", "20");

        assertThatThrownBy(() -> service.regenerateDisk(request))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException.class)
                .hasMessageContaining("101");
        verify(claimFileFactory, never()).getObject();
    }
}
