/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.programs.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ClinicalProgramDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicalProgramReferralDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicalProgramStaffDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgram;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgramReferral;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderSite;
import io.github.carlos_emr.carlos.commn.model.ProviderSitePK;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.programs.dto.PatientProgramSummary;
import io.github.carlos_emr.carlos.programs.dto.ProgramReferralFormDto;
import io.github.carlos_emr.carlos.programs.dto.ProgramReportRowDto;
import io.github.carlos_emr.carlos.programs.web.ProgramAdminController;
import io.github.carlos_emr.carlos.programs.web.ProgramReferralController;
import io.github.carlos_emr.carlos.programs.web.ProgramWaitlistController;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLDataException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for Clinical Programs &amp; Waitlist domain rules, security boundaries,
 * confidentiality masking, small-cell suppression, CSV formula escaping, and HTTP 405 guards.
 *
 * @since 2026-12-13
 */
@Tag("unit")
@Tag("security")
@DisplayName("Clinical Programs and Waitlist service and action contracts")
class ClinicalProgramsAndWaitlistUnitTest extends CarlosUnitTestBase {

    private ClinicalProgramDao programDao;
    private ClinicalProgramStaffDao staffDao;
    private ClinicalProgramReferralDao referralDao;
    private DemographicDao demographicDao;
    private DemographicMergedDao demographicMergedDao;
    private ProviderDao providerDao;
    private ProviderSiteDao providerSiteDao;
    private SiteDao siteDao;
    private SecurityInfoManager securityInfoManager;
    private TicklerManager ticklerManager;
    private ProgramAccessService accessService;
    private ProgramReferralManagerImpl referralManager;
    private ClinicalProgramManager clinicalProgramManager;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        programDao = mock(ClinicalProgramDao.class);
        staffDao = mock(ClinicalProgramStaffDao.class);
        referralDao = mock(ClinicalProgramReferralDao.class);
        demographicDao = mock(DemographicDao.class);
        demographicMergedDao = mock(DemographicMergedDao.class);
        providerDao = mock(ProviderDao.class);
        providerSiteDao = mock(ProviderSiteDao.class);
        siteDao = mock(SiteDao.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        ticklerManager = mock(TicklerManager.class);
        clinicalProgramManager = mock(ClinicalProgramManager.class);

        accessService = new ProgramAccessService(
                securityInfoManager, providerSiteDao, siteDao, staffDao);
        accessService.setProviderDao(providerDao);
        referralManager = new ProgramReferralManagerImpl(
                programDao, staffDao, referralDao, demographicDao, demographicMergedDao,
                providerDao, securityInfoManager, ticklerManager, accessService);

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(ProgramReferralManager.class, referralManager);
        registerMock(ClinicalProgramManager.class, clinicalProgramManager);
        registerMock(ProviderDao.class, providerDao);
        registerMock(SiteDao.class, siteDao);

        Provider provider = new Provider();
        provider.setProviderNo("999998");
        provider.setStatus("1");
        loggedInInfo = new LoggedInInfo();
        loggedInInfo.setLoggedInProvider(provider);

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_program", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_program", "w", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_program"), any(), any())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_demographic"), eq("r"), any())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(eq(loggedInInfo), any())).thenReturn(true);
    }

    @Test
    void shouldReturnNoCoProviders_whenCallerNumberIsMissing() {
        assertThat(accessService.getSiteCoProviderNos(null)).isEmpty();
        assertThat(accessService.getSiteCoProviderNos(" ")).isEmpty();
        org.mockito.Mockito.verifyNoInteractions(providerSiteDao, siteDao);
    }

    @Test
    void shouldExcludeReplacementProvider_whenCallerLostSiteSinceTheSitePickerLoaded() {
        var formerSite = new io.github.carlos_emr.carlos.commn.model.Site();
        formerSite.setSiteId(1);
        var replacementLink = new ProviderSite();
        replacementLink.setId(new ProviderSitePK("888888", 1));
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(true);
        when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(formerSite));
        when(providerDao.getActiveProviders()).thenReturn(List.of(new Provider("888888")));

        try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
            assertThat(accessService.getSelectableSites(loggedInInfo)).containsExactly(formerSite);
            // The site list was cached before the caller was replaced in the roster.
            when(providerSiteDao.findBySiteId(1)).thenReturn(List.of(replacementLink));
            when(providerSiteDao.findLinksAtSharedActiveSites("999998")).thenReturn(List.of());
            assertThat(accessService.getSelectableProviders(loggedInInfo)).isEmpty();
            verify(providerSiteDao, never()).findBySiteId(1);
        }
    }

    @Nested
    @DisplayName("Referral creation and confidentiality")
    class ReferralCreationTests {

        private ProgramReferralFormDto referralTo(ClinicalProgram program) {
            when(demographicDao.getDemographicById(100)).thenReturn(patient(100, "999998"));
            when(programDao.findForUpdate(program.getId())).thenReturn(program);
            ProgramReferralFormDto form = new ProgramReferralFormDto();
            form.setDemographicNo(100);
            form.setProgramId(program.getId());
            return form;
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("should keep the form and report a failed insert for both confidential and standard programs")
        void shouldKeepFormAndReportFailure_whenInsertFailsWithoutDuplicate(boolean confidential) throws Exception {
            ClinicalProgram program = activeProgram(10, "Counselling", true, confidential);
            when(programDao.findForUpdate(10)).thenReturn(program);
            when(programDao.findActive()).thenReturn(List.of(program));
            when(demographicDao.getDemographicById(100)).thenReturn(patient(100, "999998"));
            doThrow(new DataIntegrityViolationException("write failure",
                    new SQLDataException("data too long", "22001", 1406))).when(referralDao).persist(any());

            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/programs/ProgramReferral");
            attachLoggedInInfo(request, loggedInInfo);
            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class);
                 MockedStatic<CurrentRequest> context = mockStatic(CurrentRequest.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);
                context.when(CurrentRequest::getRequest).thenReturn(request);
                context.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());
                ProgramReferralController action = newController(ProgramReferralController.class);
                action.setMethod("refer");
                action.getReferralForm().setProgramId(10);
                action.getReferralForm().setDemographicNo(100);
                action.getReferralForm().setReason("Follow up");

                assertThat(action.execute()).isEqualTo("form");
                assertThat(request.getAttribute("referralSaved")).isNull();
                assertThat(action.getActionMessages()).isEmpty();
                assertThat(action.getActionErrors()).containsExactly("The referral could not be saved. Please try again.");
                assertThat(action.getReferralForm().getReason()).isEqualTo("Follow up");
                verify(referralDao, never()).findActiveByProgramAndDemographic(any(), any());
                logActionMock.verifyNoInteractions();
            }
        }

        @Test
        @DisplayName("should reject a duplicate key error without a matching active referral")
        void shouldRejectUnrelatedDuplicate_whenNoActiveReferralExists() {
            ProgramReferralFormDto form = referralTo(activeProgram(10, "Counselling", true, true));
            DuplicateKeyException failure = new DuplicateKeyException("unrelated key");
            doThrow(failure).when(referralDao).flush();

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);
                assertThatThrownBy(() -> referralManager.referPatient(loggedInInfo, form))
                        .isInstanceOf(IllegalStateException.class).hasCause(failure)
                        .hasMessageContaining("could not be saved");
                verify(referralDao).findActiveByProgramAndDemographic(10, 100);
                logActionMock.verifyNoInteractions();
            }
        }

        @Test
        @DisplayName("should report the existing referral after a confirmed standard program duplicate")
        void shouldReportDuplicate_whenActiveStandardReferralWinsRace() {
            ProgramReferralFormDto form = referralTo(activeProgram(10, "Counselling", true, false));
            doThrow(new DataIntegrityViolationException("unique key",
                    new SQLIntegrityConstraintViolationException("duplicate key", "23505"))).when(referralDao).flush();
            when(referralDao.findActiveByProgramAndDemographic(10, 100)).thenReturn(new ClinicalProgramReferral());
            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);
                assertThatThrownBy(() -> referralManager.referPatient(loggedInInfo, form))
                        .isInstanceOf(IllegalStateException.class).hasMessageContaining("already has an active referral");
            }
        }

        @Test
        @DisplayName("should suppress a concurrent confidential duplicate only after confirming the active referral")
        void shouldConfirmConfidentialDuplicate_whenConcurrentInsertWins() {
            ProgramReferralFormDto form = referralTo(activeProgram(10, "Counselling", true, true));
            doThrow(new PersistenceException(new SQLIntegrityConstraintViolationException(
                    "duplicate key", "23000", 1062))).when(referralDao).persist(any());
            when(referralDao.findActiveByProgramAndDemographic(10, 100)).thenReturn(new ClinicalProgramReferral());

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);
                ClinicalProgramReferral result = referralManager.referPatient(loggedInInfo, form);
                assertThat(result.getId()).isNull();
                assertThat(result.getStatus()).isEqualTo(ClinicalProgramReferral.STATUS_WAITLISTED);
                verify(referralDao).findActiveByProgramAndDemographic(10, 100);
                logActionMock.verify(() -> LogAction.addLogSynchronousInNewTransaction(
                        eq(loggedInInfo), eq("ClinicalProgramReferral.duplicateSuppressed"),
                        eq("ClinicalProgramReferral"), eq("10"), eq("100"), any()));
            }
        }

        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        @DisplayName("should queue a full confidential direct referral until staff confirm enrollment")
        void shouldRequireStaffReview_whenConfidentialDirectProgramIsFull(boolean confirmOverCapacity) {
            ClinicalProgram program = activeProgram(10, "Counselling", false, true);
            program.setCapacity(1);
            ProgramReferralFormDto form = referralTo(program);
            form.setConfirmOverCapacity(confirmOverCapacity);
            when(referralDao.countEnrolledByProgram(10)).thenReturn(1L);

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);
                ClinicalProgramReferral pending = referralManager.referPatient(loggedInInfo, form);
                verify(referralDao).persist(pending);
                assertThat(pending.getStatus()).isEqualTo(ClinicalProgramReferral.STATUS_WAITLISTED);
                assertThat(pending.getEnrolledAt()).isNull();
                assertThat(pending.getActiveKey()).isEqualTo(ClinicalProgramReferral.ACTIVE_KEY_ACTIVE);

                pending.setId(42);
                when(referralDao.findAuthProjection(42))
                        .thenReturn(new ClinicalProgramReferralDao.ReferralAuthProjection(10, 100, null, true));
                when(referralDao.findForUpdate(42)).thenReturn(pending);
                when(staffDao.isActiveStaff(10, "999998")).thenReturn(true);
                assertThatThrownBy(() -> referralManager.transitionReferral(loggedInInfo, 42, "enroll", false, null))
                        .isInstanceOf(IllegalStateException.class).hasMessageContaining("at capacity");
                ClinicalProgramReferral confirmed = referralManager.transitionReferral(loggedInInfo, 42, "enroll", true, null);
                assertThat(confirmed.getStatus()).isEqualTo(ClinicalProgramReferral.STATUS_ENROLLED);
                assertThat(confirmed.getEnrolledAt()).isNotNull();
            }
        }

        @Test
        @DisplayName("should require explicit staff confirmation before exceeding capacity on direct enrollment")
        void shouldRequireConfirmation_whenProgramStaffReferAtCapacity() {
            ClinicalProgram program = activeProgram(10, "Counselling", false, true);
            program.setCapacity(1);
            ProgramReferralFormDto form = referralTo(program);
            when(staffDao.isActiveStaff(10, "999998")).thenReturn(true);
            when(referralDao.countEnrolledByProgram(10)).thenReturn(1L);
            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);
                assertThatThrownBy(() -> referralManager.referPatient(loggedInInfo, form))
                        .isInstanceOf(IllegalStateException.class).hasMessageContaining("at capacity");
                verify(referralDao, never()).persist(any());
                form.setConfirmOverCapacity(true);
                ClinicalProgramReferral enrolled = referralManager.referPatient(loggedInInfo, form);
                assertThat(enrolled.getStatus()).isEqualTo(ClinicalProgramReferral.STATUS_ENROLLED);
            }
        }

        @Test
        @DisplayName("should keep direct enrollment for confidential referrals when room remains")
        void shouldEnrollDirectly_whenConfidentialProgramHasCapacity() {
            ClinicalProgram program = activeProgram(10, "Counselling", false, true);
            program.setCapacity(2);
            ProgramReferralFormDto form = referralTo(program);
            when(referralDao.countEnrolledByProgram(10)).thenReturn(1L);
            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);
                ClinicalProgramReferral enrolled = referralManager.referPatient(loggedInInfo, form);
                assertThat(enrolled.getStatus()).isEqualTo(ClinicalProgramReferral.STATUS_ENROLLED);
                assertThat(enrolled.getEnrolledAt()).isNotNull();
            }
        }

        @Test
        @DisplayName("should strictly disable Tickler creation for confidential programs even when requested")
        void shouldNeverCreateTickler_forConfidentialProgram() {
            ClinicalProgram confidential = activeProgram(10, "Confidential Counselling", true, true);
            Demographic demo = patient(100, "999998");
            when(demographicDao.getDemographicById(100)).thenReturn(demo);
            when(programDao.findForUpdate(10)).thenReturn(confidential);
            when(referralDao.findActiveByProgramAndDemographics(eq(10), any())).thenReturn(null);
            when(referralDao.countEnrolledByProgram(10)).thenReturn(0L);
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_tickler", "w", "100")).thenReturn(true);

            ProgramReferralFormDto form = new ProgramReferralFormDto();
            form.setDemographicNo(100);
            form.setProgramId(10);
            form.setPriority(ClinicalProgramReferral.PRIORITY_URGENT);
            form.setReason("Private clinical reason");
            form.setCreateTickler(true);

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);

                ClinicalProgramReferral created = referralManager.referPatient(loggedInInfo, form);

                assertThat(created.getStatus()).isEqualTo(ClinicalProgramReferral.STATUS_WAITLISTED);
                assertThat(created.getTicklerId()).isNull();
                verify(programDao).findForUpdate(10);
                verify(ticklerManager, never()).addTickler(any(), any());

                ArgumentCaptor<String> auditCaptor = ArgumentCaptor.forClass(String.class);
                logActionMock.verify(() -> LogAction.addLogSynchronous(
                        eq(loggedInInfo), eq("ClinicalProgramReferral.create"), auditCaptor.capture()));
                assertThat(auditCaptor.getValue())
                        .contains("programId=10")
                        .doesNotContain("Private clinical reason");
            }
        }

        @Test
        @DisplayName("should create non-PHI Tickler for non-confidential program when _tickler write is granted")
        void shouldCreateNonPhiTickler_forStandardProgram() {
            ClinicalProgram standard = activeProgram(11, "Diabetes Education", true, false);
            Demographic demo = patient(101, "999998");
            when(demographicDao.getDemographicById(101)).thenReturn(demo);
            when(programDao.findForUpdate(11)).thenReturn(standard);
            when(referralDao.findActiveByProgramAndDemographics(eq(11), any())).thenReturn(null);
            when(referralDao.countEnrolledByProgram(11)).thenReturn(0L);
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_tickler", "w", "101")).thenReturn(true);
            org.mockito.Mockito.doAnswer(inv -> {
                ClinicalProgramReferral r = inv.getArgument(0);
                r.setId(77);
                return null;
            }).when(referralDao).persist(any(ClinicalProgramReferral.class));
            when(ticklerManager.addTickler(eq(loggedInInfo), any(Tickler.class))).thenAnswer(inv -> {
                Tickler t = inv.getArgument(1);
                t.setId(501);
                return true;
            });

            ProgramReferralFormDto form = new ProgramReferralFormDto();
            form.setDemographicNo(101);
            form.setProgramId(11);
            form.setReason("A1c 9.2 - sensitive reason");
            form.setCreateTickler(true);

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);

                ClinicalProgramReferral created = referralManager.referPatient(loggedInInfo, form);

                assertThat(created.getId()).isEqualTo(77);
                verify(referralDao).linkTicklerIfUnset(77, 501);
                ArgumentCaptor<Tickler> ticklerCaptor = ArgumentCaptor.forClass(Tickler.class);
                verify(ticklerManager).addTickler(eq(loggedInInfo), ticklerCaptor.capture());
                assertThat(ticklerCaptor.getValue().getMessage())
                        .contains("Diabetes Education")
                        .doesNotContain("A1c 9.2");
            }
        }

        @Test
        @DisplayName("should defer Tickler creation to afterCommit so outer rollbacks never orphan Ticklers")
        void shouldDeferTicklerToAfterCommit_andSkipWhenRolledBack() {
            ClinicalProgram standard = activeProgram(11, "Diabetes Education", true, false);
            Demographic demo = patient(101, "999998");
            when(demographicDao.getDemographicById(101)).thenReturn(demo);
            when(programDao.findForUpdate(11)).thenReturn(standard);
            when(referralDao.findActiveByProgramAndDemographics(eq(11), any())).thenReturn(null);
            when(referralDao.countEnrolledByProgram(11)).thenReturn(0L);
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_tickler", "w", "101")).thenReturn(true);
            org.mockito.Mockito.doAnswer(inv -> {
                ClinicalProgramReferral r = inv.getArgument(0);
                r.setId(88);
                return null;
            }).when(referralDao).persist(any(ClinicalProgramReferral.class));
            when(ticklerManager.addTickler(eq(loggedInInfo), any(Tickler.class))).thenAnswer(inv -> {
                Tickler t = inv.getArgument(1);
                t.setId(502);
                return true;
            });

            ProgramReferralFormDto form = new ProgramReferralFormDto();
            form.setDemographicNo(101);
            form.setProgramId(11);
            form.setCreateTickler(true);

            org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);

                referralManager.referPatient(loggedInInfo, form);

                // Before commit, Tickler must NOT have been created yet
                verify(ticklerManager, never()).addTickler(any(), any());
                var syncs = org.springframework.transaction.support.TransactionSynchronizationManager.getSynchronizations();
                assertThat(syncs).hasSize(1);

                // Simulate commit -> afterCommit runs and creates + links Tickler
                syncs.get(0).afterCommit();
                verify(ticklerManager).addTickler(eq(loggedInInfo), any(Tickler.class));
                verify(referralDao).linkTicklerIfUnset(88, 502);
            } finally {
                org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization();
            }
        }

        @Test
        @DisplayName("should directly enroll patient when program has waitlist disabled")
        void shouldDirectEnroll_whenWaitlistDisabled() {
            ClinicalProgram direct = activeProgram(12, "Drop-In Clinic", false, false);
            Demographic demo = patient(102, "999998");
            when(demographicDao.getDemographicById(102)).thenReturn(demo);
            when(programDao.findForUpdate(12)).thenReturn(direct);
            when(referralDao.findActiveByProgramAndDemographics(eq(12), any())).thenReturn(null);
            when(referralDao.countEnrolledByProgram(12)).thenReturn(0L);

            ProgramReferralFormDto form = new ProgramReferralFormDto();
            form.setDemographicNo(102);
            form.setProgramId(12);

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);

                ClinicalProgramReferral created = referralManager.referPatient(loggedInInfo, form);

                assertThat(created.getStatus()).isEqualTo(ClinicalProgramReferral.STATUS_ENROLLED);
                assertThat(created.getEnrolledAt()).isNotNull();
                verify(programDao).findForUpdate(12);
            }
        }

        @Test
        @DisplayName("should refuse referral when patient record is locked out or patient-scoped privilege denied")
        void shouldRefuseReferral_whenPatientLockedOut() {
            Demographic demo = patient(103, "999998");
            when(demographicDao.getDemographicById(103)).thenReturn(demo);
            when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 103)).thenReturn(false);

            ProgramReferralFormDto form = new ProgramReferralFormDto();
            form.setDemographicNo(103);
            form.setProgramId(11);

            assertThatThrownBy(() -> referralManager.referPatient(loggedInInfo, form))
                    .isInstanceOf(SecurityException.class);

            when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 103)).thenReturn(true);
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_program", "w", "103")).thenReturn(false);
            assertThatThrownBy(() -> referralManager.referPatient(loggedInInfo, form))
                    .isInstanceOf(SecurityException.class);
        }

        @Test
        @DisplayName("should validate priority and reason length before querying confidential program state")
        void shouldValidateInputsBeforeDbQueries_toPreventOracles() {
            ProgramReferralFormDto form = new ProgramReferralFormDto();
            form.setDemographicNo(100);
            form.setProgramId(80);
            form.setPriority("BOGUS");

            assertThatThrownBy(() -> referralManager.referPatient(loggedInInfo, form))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Invalid referral priority");
            verify(programDao, never()).findForUpdate(any());
            verify(referralDao, never()).findActiveByProgramAndDemographics(any(), any());
            verify(staffDao, never()).isActiveStaff(any(), any());
        }

        @Test
        @DisplayName("should allow All Clinics default lead across sites while filtering selectable providers in multisite mode")
        void shouldPreserveAllClinicsDefaultLead_andFilterSelectableProvidersInMultisite() {
            io.github.carlos_emr.carlos.commn.model.Site siteA = new io.github.carlos_emr.carlos.commn.model.Site();
            siteA.setSiteId(1);
            siteA.setStatus((byte) 1);
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(true);
            when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(siteA));
            ProviderSite callerSiteLink = new ProviderSite();
            callerSiteLink.setId(new ProviderSitePK("999998", 1));
            when(providerSiteDao.findLinksAtSharedActiveSites("999998")).thenReturn(List.of(callerSiteLink));

            Provider pCaller = new Provider();
            pCaller.setProviderNo("999998");
            pCaller.setStatus("1");
            Provider pOtherSite = new Provider();
            pOtherSite.setProviderNo("888888");
            pOtherSite.setStatus("1");
            when(providerDao.getActiveProviders()).thenReturn(List.of(pCaller, pOtherSite));
            when(providerDao.getProvider("888888")).thenReturn(pOtherSite);

            ClinicalProgram allClinics = activeProgram(15, "All Clinics Rehab", true, false);
            allClinics.setSiteId(null);
            allClinics.setDefaultLeadProviderNo("888888");
            Demographic demo = patient(105, "999998");
            when(demographicDao.getDemographicById(105)).thenReturn(demo);
            when(programDao.findForUpdate(15)).thenReturn(allClinics);
            when(referralDao.findActiveByProgramAndDemographics(eq(15), any())).thenReturn(null);
            when(referralDao.countEnrolledByProgram(15)).thenReturn(0L);

            ProgramReferralFormDto form = new ProgramReferralFormDto();
            form.setDemographicNo(105);
            form.setProgramId(15);

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

                assertThat(referralManager.getSelectableProviders(loggedInInfo))
                        .extracting(Provider::getProviderNo)
                        .containsExactly("999998");

                ClinicalProgramReferral created = referralManager.referPatient(loggedInInfo, form);
                assertThat(created.getAssignedProviderNo()).isEqualTo("888888");
            }
        }

        @Test
        @DisplayName("should fail closed when site-restricted provider has zero assigned sites")
        void shouldFailClosed_whenSiteRestrictedProviderHasNoAssignedSites() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(true);
            when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(Collections.emptyList());

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

                assertThat(referralManager.getAvailableProgramsForReferral(loggedInInfo)).isEmpty();
                assertThat(referralManager.countPendingWaitlistForProvider(loggedInInfo)).isZero();
            }
        }
    }

    @Nested
    @DisplayName("State transitions and wait-time math")
    class StateTransitionTests {

        @Test
        @DisplayName("should block enroll on deactivated program while allowing complete and withdraw")
        void shouldBlockEnrollAndAllowClosure_whenProgramDeactivated() {
            ClinicalProgram deactivated = activeProgram(20, "Archived Program", true, false);
            deactivated.setActive(false);

            ClinicalProgramReferral waitlisted = new ClinicalProgramReferral();
            waitlisted.setId(200);
            waitlisted.setProgramId(20);
            waitlisted.setDemographicNo(100);
            waitlisted.setStatus(ClinicalProgramReferral.STATUS_WAITLISTED);
            waitlisted.setActiveKey(ClinicalProgramReferral.ACTIVE_KEY_ACTIVE);

            ClinicalProgramReferral enrolled = new ClinicalProgramReferral();
            enrolled.setId(201);
            enrolled.setProgramId(20);
            enrolled.setDemographicNo(100);
            enrolled.setStatus(ClinicalProgramReferral.STATUS_ENROLLED);
            enrolled.setActiveKey(ClinicalProgramReferral.ACTIVE_KEY_ACTIVE);

            when(referralDao.findAuthProjection(200))
                    .thenReturn(new ClinicalProgramReferralDao.ReferralAuthProjection(20, 100, null, false));
            when(referralDao.findAuthProjection(201))
                    .thenReturn(new ClinicalProgramReferralDao.ReferralAuthProjection(20, 100, null, false));
            when(programDao.findForUpdate(20)).thenReturn(deactivated);
            when(programDao.find(Integer.valueOf(20))).thenReturn(deactivated);
            when(referralDao.findForUpdate(Integer.valueOf(200))).thenReturn(waitlisted);
            when(referralDao.findForUpdate(Integer.valueOf(201))).thenReturn(enrolled);
            when(demographicDao.getDemographicById(100)).thenReturn(patient(100, "999998"));

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);

                assertThatThrownBy(() -> referralManager.transitionReferral(loggedInInfo, 200, "enroll", false, null))
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("deactivated");
                verify(programDao).findForUpdate(20);

                ClinicalProgramReferral completed = referralManager.transitionReferral(
                        loggedInInfo, 201, "complete", false, "Finished course");
                assertThat(completed.getStatus()).isEqualTo(ClinicalProgramReferral.STATUS_COMPLETED);
                assertThat(completed.getActiveKey()).isNull();

                ClinicalProgramReferral withdrawn = referralManager.transitionReferral(
                        loggedInInfo, 200, "withdraw", false, "Patient moved");
                assertThat(withdrawn.getStatus()).isEqualTo(ClinicalProgramReferral.STATUS_WITHDRAWN);
                assertThat(withdrawn.getActiveKey()).isNull();
            }
        }

        @Test
        @DisplayName("should refuse transition before acquiring FOR UPDATE locks when canonical merged head is locked out")
        void shouldRefuseTransitionBeforeLocking_whenCanonicalHeadIsLockedOut() {
            when(referralDao.findAuthProjection(205))
                    .thenReturn(new ClinicalProgramReferralDao.ReferralAuthProjection(21, 501, null, false));
            when(demographicDao.getDemographicById(501)).thenReturn(patient(501, "999998"));
            DemographicMerged link = new DemographicMerged();
            link.setDemographicNo(501);
            link.setMergedTo(500);
            link.setDeleted(0);
            when(demographicMergedDao.findCurrentByDemographicNo(501)).thenReturn(List.of(link));
            when(demographicMergedDao.findCurrentByDemographicNo(500)).thenReturn(Collections.emptyList());
            when(demographicDao.getDemographicById(500)).thenReturn(patient(500, "999998"));
            when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 500)).thenReturn(false);

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);

                assertThatThrownBy(() -> referralManager.transitionReferral(loggedInInfo, 205, "enroll", false, null))
                        .isInstanceOf(SecurityException.class);
                verify(programDao, never()).findForUpdate(any());
                verify(referralDao, never()).findForUpdate(any());
            }
        }

        @Test
        @DisplayName("should exclude accumulated and ongoing ON_HOLD time from net wait days")
        void shouldExcludeHoldDuration_whenComputingWaitDays() {
            long dayMs = 86_400_000L;
            Date referredAt = new Date(1_700_000_000_000L);
            Date holdStartedAt = new Date(referredAt.getTime() + 6 * dayMs);
            Date now = new Date(referredAt.getTime() + 10 * dayMs);

            ClinicalProgramReferral ref = new ClinicalProgramReferral();
            ref.setReferredAt(referredAt);
            ref.setStatus(ClinicalProgramReferral.STATUS_ON_HOLD);
            ref.setHoldTotalSeconds(2L * 86_400L); // 2 prior hold days
            ref.setHoldStartedAt(holdStartedAt);  // 4 ongoing hold days

            // 10 elapsed days - 2 prior hold days - 4 ongoing hold days = 4 net wait days
            assertThat(ProgramReferralManagerImpl.computeWaitDays(ref, now)).isEqualTo(4L);
        }

        @Test
        @DisplayName("should reject illegal transitions such as completing a waitlisted referral")
        void shouldRejectIllegalTransition_whenCompletingWaitlistedReferral() {
            ClinicalProgram prog = activeProgram(21, "Active Program", true, false);
            ClinicalProgramReferral waitlisted = new ClinicalProgramReferral();
            waitlisted.setId(202);
            waitlisted.setProgramId(21);
            waitlisted.setDemographicNo(100);
            waitlisted.setStatus(ClinicalProgramReferral.STATUS_WAITLISTED);

            when(referralDao.findAuthProjection(202))
                    .thenReturn(new ClinicalProgramReferralDao.ReferralAuthProjection(21, 100, null, false));
            when(programDao.find(Integer.valueOf(21))).thenReturn(prog);
            when(referralDao.findForUpdate(Integer.valueOf(202))).thenReturn(waitlisted);
            when(demographicDao.getDemographicById(100)).thenReturn(patient(100, "999998"));

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);

                assertThatThrownBy(() -> referralManager.transitionReferral(loggedInInfo, 202, "complete", false, null))
                        .isInstanceOf(IllegalStateException.class);
            }
        }
    }

    @Nested
    @DisplayName("Confidential chart masking, merged charts, small-cell suppression, and CSV escaping")
    class PrivacyAndReportingTests {

        @Test
        @DisplayName("should use the surviving chart for the waitlist name, number and link after a merge")
        void shouldLinkToSurvivingChart_whenReferralPredatesMerge() throws Exception {
            ClinicalProgramReferral referral = new ClinicalProgramReferral();
            referral.setProgramId(70);
            referral.setDemographicNo(501);
            referral.setStatus(ClinicalProgramReferral.STATUS_WAITLISTED);
            DemographicMerged link = new DemographicMerged();
            link.setDemographicNo(501);
            link.setMergedTo(500);
            Demographic head = patient(500, "999998");
            head.setLastName("Surviving");
            when(programDao.findAllOrdered()).thenReturn(List.of(activeProgram(70, "Care", true, false)));
            when(referralDao.findForWaitlist(any(), any(), any())).thenReturn(List.of(referral));
            when(demographicMergedDao.findCurrentByDemographicNos(List.of(501))).thenReturn(List.of(link));
            when(demographicDao.getDemographics(any())).thenReturn(List.of(patient(501, "999998"), head));

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);
                var rows = referralManager.getWaitlistRows(loggedInInfo, 70, "ACTIVE", null);
                assertThat(rows).singleElement().satisfies(row -> {
                    assertThat(row.getPatientName()).isEqualTo("Surviving, FAKE");
                    assertThat(row.getDisplayDemographicNo()).isEqualTo(500);
                    assertThat(row.getReferral().getDemographicNo()).isEqualTo(501);
                });
            }
            assertThat(Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/programs/programWaitlist.jsp")))
                    .contains("DemographicEdit?demographic_no=${carlos:forHtmlAttribute(row.displayDemographicNo)}",
                            "#${carlos:forHtml(row.displayDemographicNo)}")
                    .doesNotContain("row.referral.demographicNo");
        }

        @Test
        @DisplayName("should mask confidential program for non-staff, strip IDs, and resolve merged demographic cluster")
        void shouldMaskConfidentialProgramAndIncludeMergedCharts_forPatientSummaries() {
            Demographic head = patient(500, "999998");
            Demographic child = patient(501, "999998");
            when(demographicDao.getDemographicById(500)).thenReturn(head);
            when(demographicDao.getDemographicById(501)).thenReturn(child);
            when(demographicMergedDao.findCurrentByDemographicNo(500)).thenReturn(Collections.emptyList());

            DemographicMerged childLink = new DemographicMerged();
            childLink.setDemographicNo(501);
            childLink.setMergedTo(500);
            childLink.setDeleted(0);
            when(demographicMergedDao.findCurrentByMergedTo(500)).thenReturn(List.of(childLink));

            ClinicalProgramReferral confRef = new ClinicalProgramReferral();
            confRef.setId(301);
            confRef.setProgramId(30);
            confRef.setDemographicNo(501); // lives on merged child chart
            confRef.setStatus(ClinicalProgramReferral.STATUS_ENROLLED);
            confRef.setPriority(ClinicalProgramReferral.PRIORITY_ROUTINE);
            confRef.setReferredAt(new Date());

            when(referralDao.findByDemographicNos(Set.of(500, 501))).thenReturn(List.of(confRef));
            ClinicalProgram confProg = activeProgram(30, "Substance Use Support", true, true);
            when(programDao.findByIds(Set.of(30))).thenReturn(List.of(confProg));
            when(staffDao.findActiveProgramIdsByProviderNo("999998")).thenReturn(Collections.emptySet());

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);

                List<PatientProgramSummary> masked = referralManager.getPatientProgramSummaries(loggedInInfo, 500);
                assertThat(masked).hasSize(1);
                assertThat(masked.get(0).isMasked()).isTrue();
                assertThat(masked.get(0).getReferralId()).isNull();
                assertThat(masked.get(0).getProgramId()).isNull();
                assertThat(masked.get(0).getDisplayName()).isEqualTo(ProgramReferralManager.CONFIDENTIAL_MASKED_LABEL);
                assertThat(masked.get(0).getReferredAt()).isNull();

                // Active program staff see the real program name, IDs, and date
                when(staffDao.findActiveProgramIdsByProviderNo("999998")).thenReturn(Set.of(30));
                List<PatientProgramSummary> unmasked = referralManager.getPatientProgramSummaries(loggedInInfo, 500);
                assertThat(unmasked.get(0).isMasked()).isFalse();
                assertThat(unmasked.get(0).getReferralId()).isEqualTo(301);
                assertThat(unmasked.get(0).getProgramId()).isEqualTo(30);
                assertThat(unmasked.get(0).getDisplayName()).isEqualTo("Substance Use Support");
                assertThat(unmasked.get(0).getReferredAt()).isNotNull();
            }
        }

        @Test
        @DisplayName("should enforce child-chart lockout, skip out-of-site confidential programs, and collapse multiple masked indicators")
        void shouldProtectMergedChildOutOfSiteAndMaskedCount_inPatientSummaries() {
            Demographic head = patient(510, "999998");
            Demographic lockedChild = patient(511, "999998");
            when(demographicDao.getDemographicById(510)).thenReturn(head);
            when(demographicDao.getDemographicById(511)).thenReturn(lockedChild);
            when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 511)).thenReturn(false);
            when(demographicMergedDao.findCurrentByDemographicNo(510)).thenReturn(Collections.emptyList());

            DemographicMerged childLink = new DemographicMerged();
            childLink.setDemographicNo(511);
            childLink.setMergedTo(510);
            childLink.setDeleted(0);
            when(demographicMergedDao.findCurrentByMergedTo(510)).thenReturn(List.of(childLink));

            ClinicalProgramReferral childRef = new ClinicalProgramReferral();
            childRef.setId(310);
            childRef.setProgramId(31);
            childRef.setDemographicNo(511);
            childRef.setStatus(ClinicalProgramReferral.STATUS_ENROLLED);

            ClinicalProgramReferral confA = new ClinicalProgramReferral();
            confA.setId(311);
            confA.setProgramId(32);
            confA.setDemographicNo(510);
            confA.setStatus(ClinicalProgramReferral.STATUS_ENROLLED);

            ClinicalProgramReferral confB = new ClinicalProgramReferral();
            confB.setId(312);
            confB.setProgramId(33);
            confB.setDemographicNo(510);
            confB.setStatus(ClinicalProgramReferral.STATUS_WAITLISTED);

            ClinicalProgramReferral confOtherSite = new ClinicalProgramReferral();
            confOtherSite.setId(313);
            confOtherSite.setProgramId(34);
            confOtherSite.setDemographicNo(510);
            confOtherSite.setStatus(ClinicalProgramReferral.STATUS_ENROLLED);

            ClinicalProgram stdProg = activeProgram(31, "Nutrition", true, false);
            stdProg.setSiteId(1);
            ClinicalProgram confProgA = activeProgram(32, "Confidential A", true, true);
            confProgA.setSiteId(1);
            ClinicalProgram confProgB = activeProgram(33, "Confidential B", true, true);
            confProgB.setSiteId(1);
            ClinicalProgram confProgOther = activeProgram(34, "Other Site Conf", true, true);
            confProgOther.setSiteId(2);

            io.github.carlos_emr.carlos.commn.model.Site site1 = new io.github.carlos_emr.carlos.commn.model.Site();
            site1.setSiteId(1);
            site1.setStatus((byte) 1);
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(true);
            when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(site1));
            ProviderSite link = new ProviderSite();
            link.setId(new ProviderSitePK("999998", 1));
            when(providerSiteDao.findLinksAtSharedActiveSites("999998")).thenReturn(List.of(link));

            when(referralDao.findByDemographicNos(Set.of(510, 511)))
                    .thenReturn(List.of(childRef, confA, confB, confOtherSite));
            when(programDao.findByIds(Set.of(31, 32, 33, 34)))
                    .thenReturn(List.of(stdProg, confProgA, confProgB, confProgOther));
            when(staffDao.findActiveProgramIdsByProviderNo("999998")).thenReturn(Collections.emptySet());

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

                List<PatientProgramSummary> summaries = referralManager.getPatientProgramSummaries(loggedInInfo, 510);
                // One lookup for the initial chart check and one for the whole referral context.
                verify(providerSiteDao, times(2)).findLinksAtSharedActiveSites("999998");
                // Locked child chart (310) skipped, out-of-site conf (313) skipped, two in-site confs (311, 312) collapsed to 1
                assertThat(summaries).hasSize(1);
                assertThat(summaries.get(0).isMasked()).isTrue();
                assertThat(summaries.get(0).getDisplayName()).isEqualTo(ProgramReferralManager.CONFIDENTIAL_MASKED_LABEL);

                // Only out-of-site confidential referral -> zero badges
                when(referralDao.findByDemographicNos(Set.of(510, 511))).thenReturn(List.of(confOtherSite));
                when(programDao.findByIds(Set.of(34))).thenReturn(List.of(confProgOther));
                assertThat(referralManager.getPatientProgramSummaries(loggedInInfo, 510)).isEmpty();
            }
        }

        @Test
        void shouldResolveSiteAccessOnce_whenCountingEnrollmentsForSeveralPrograms() {
            var manager = new ClinicalProgramManagerImpl(programDao, staffDao, referralDao, siteDao, accessService);
            var site = new io.github.carlos_emr.carlos.commn.model.Site();
            site.setSiteId(1);
            var local = activeProgram(11, "Local", true, false);
            local.setSiteId(1);
            var remote = activeProgram(12, "Remote", true, false);
            remote.setSiteId(2);
            var shared = activeProgram(13, "Shared", true, false);
            shared.setSiteId(null);
            var ids = List.of(11, 12, 13);
            when(programDao.findByIds(ids)).thenReturn(List.of(local, remote, shared));
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(true);
            when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(site));
            when(referralDao.countEnrolledByProgramIds(List.of(11, 13))).thenReturn(java.util.Map.of(11, 2L, 13, 3L));

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
                assertThat(manager.getEnrolledCounts(loggedInInfo, ids)).containsExactlyInAnyOrderEntriesOf(
                        java.util.Map.of(11, 2L, 13, 3L));
                verify(siteDao).getActiveSitesByProviderNo("999998");
            }
        }

        @Test
        @DisplayName("should allow _admin.reporting callers without _program/_demographic rights while still enforcing lockout")
        void shouldBuildReportForAdminReportingCaller_whileEnforcingPatientLockout() {
            LoggedInInfo reportingUser = new LoggedInInfo();
            Provider analyst = new Provider();
            analyst.setProviderNo("777777");
            reportingUser.setLoggedInProvider(analyst);

            when(securityInfoManager.hasPrivilege(reportingUser, "_admin.reporting", "r", null)).thenReturn(true);
            when(securityInfoManager.isAllowedAccessToPatientRecord(reportingUser, 701)).thenReturn(true);
            when(securityInfoManager.isAllowedAccessToPatientRecord(reportingUser, 702)).thenReturn(false);

            ClinicalProgram prog = activeProgram(45, "Heart Failure", true, false);
            ClinicalProgramReferral r1 = new ClinicalProgramReferral();
            r1.setProgramId(45);
            r1.setDemographicNo(701);
            r1.setStatus(ClinicalProgramReferral.STATUS_DECLINED);
            ClinicalProgramReferral r2 = new ClinicalProgramReferral();
            r2.setProgramId(45);
            r2.setDemographicNo(702);
            r2.setStatus(ClinicalProgramReferral.STATUS_ENROLLED);

            when(programDao.findAllOrdered()).thenReturn(List.of(prog));
            when(staffDao.findActiveProgramIdsByProviderNo("777777")).thenReturn(Collections.emptySet());
            when(referralDao.findForReport(eq(List.of(45)), any(), any())).thenReturn(List.of(r1, r2));
            when(demographicDao.getDemographics(any())).thenReturn(List.of(patient(701, "999998"), patient(702, "999998")));

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);

                List<ProgramReportRowDto> rows = referralManager.buildReport(reportingUser, null, null, null);
                assertThat(rows).hasSize(1);
                assertThat(rows.get(0).getTotalReferralsDisplay()).isEqualTo("1");
                assertThat(rows.get(0).getDeclinedDisplay()).isEqualTo("1");
                assertThat(rows.get(0).getAvgWaitDaysDisplay()).isEqualTo("N/A");
                assertThat(referralManager.formatReportCsv(rows)).contains("\"N/A\",\"N/A\"");
            }
        }

        @Test
        @DisplayName("should emit uniform Suppressed tokens for confidential breakdown and wait aggregates when any small cell triggers")
        void shouldEmitUniformSuppressedTokens_whenConfidentialTotalIsFiveWithSmallCells() {
            ClinicalProgram conf = activeProgram(46, "Confidential Clinic", true, true);
            List<ClinicalProgramReferral> refs = new ArrayList<>();
            List<Demographic> demos = new ArrayList<>();
            Date now = new Date();
            for (int i = 0; i < 5; i++) {
                int demoNo = 800 + i;
                ClinicalProgramReferral r = new ClinicalProgramReferral();
                r.setProgramId(46);
                r.setDemographicNo(demoNo);
                r.setStatus(ClinicalProgramReferral.STATUS_ENROLLED);
                r.setReferredAt(now);
                r.setEnrolledAt(now);
                refs.add(r);
                demos.add(patient(demoNo, "999998"));
            }

            when(programDao.findAllOrdered()).thenReturn(List.of(conf));
            when(staffDao.findActiveProgramIdsByProviderNo("999998")).thenReturn(Set.of(46));
            when(referralDao.findForReport(eq(List.of(46)), any(), any())).thenReturn(refs);
            when(demographicDao.getDemographics(any())).thenReturn(demos);

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);

                List<ProgramReportRowDto> rows = referralManager.buildReport(loggedInInfo, null, null, null);
                assertThat(rows).hasSize(1);
                ProgramReportRowDto row = rows.get(0);
                assertThat(row.getTotalReferralsDisplay()).isEqualTo("5");
                assertThat(row.getWaitlistedDisplay()).isEqualTo("Suppressed");
                assertThat(row.getOnHoldDisplay()).isEqualTo("Suppressed");
                assertThat(row.getEnrolledDisplay()).isEqualTo("Suppressed");
                assertThat(row.getCompletedDisplay()).isEqualTo("Suppressed");
                assertThat(row.getDeclinedDisplay()).isEqualTo("Suppressed");
                assertThat(row.getWithdrawnDisplay()).isEqualTo("Suppressed");
                assertThat(row.getAvgWaitDaysDisplay()).isEqualTo("Suppressed");
                assertThat(row.getMedianWaitDaysDisplay()).isEqualTo("Suppressed");
            }
        }

        @Test
        @DisplayName("should eliminate existence oracles for nonexistent referrals, patients, and admin programs")
        void shouldThrowUniformSecurityException_forNonexistentTargets() {
            when(referralDao.findAuthProjection(9999)).thenReturn(null);
            assertThatThrownBy(() -> referralManager.transitionReferral(loggedInInfo, 9999, "enroll", false, null))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("Referral access is not permitted.");

            when(demographicDao.getDemographicById(9999)).thenReturn(null);
            ProgramReferralFormDto form = new ProgramReferralFormDto();
            form.setDemographicNo(9999);
            form.setProgramId(10);
            assertThatThrownBy(() -> referralManager.referPatient(loggedInInfo, form))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("Patient record access is not permitted.");

            when(demographicDao.getDemographicById(100)).thenReturn(patient(100, "999998"));
            when(programDao.findForUpdate(9999)).thenReturn(null);
            ProgramReferralFormDto missingProgForm = new ProgramReferralFormDto();
            missingProgForm.setDemographicNo(100);
            missingProgForm.setProgramId(9999);
            assertThatThrownBy(() -> referralManager.referPatient(loggedInInfo, missingProgForm))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("Selected clinical program is not accessible.");

            ClinicalProgramManagerImpl realProgramManager = new ClinicalProgramManagerImpl(
                    programDao, staffDao, referralDao, siteDao, accessService);
            when(programDao.find(9999)).thenReturn(null);
            assertThatThrownBy(() -> realProgramManager.getProgramForEdit(loggedInInfo, 9999))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("Clinical program is not accessible.");
            assertThatThrownBy(() -> realProgramManager.setActive(loggedInInfo, 9999, false))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("Clinical program is not accessible.");
        }

        @Test
        @DisplayName("should flag reassignmentNeeded even when the last active staff member was removed")
        void shouldFlagReassignmentNeeded_whenLastStaffRemovedFromProgram() {
            ClinicalProgram prog = activeProgram(75, "Foot Care", true, false);
            ClinicalProgramReferral ref = new ClinicalProgramReferral();
            ref.setId(401);
            ref.setProgramId(75);
            ref.setDemographicNo(101);
            ref.setStatus(ClinicalProgramReferral.STATUS_WAITLISTED);
            ref.setAssignedProviderNo("555555");

            io.github.carlos_emr.carlos.commn.model.ClinicalProgramStaff removed =
                    new io.github.carlos_emr.carlos.commn.model.ClinicalProgramStaff();
            removed.setProgramId(75);
            removed.setProviderNo("555555");
            removed.setActive(false);

            when(programDao.findAllOrdered()).thenReturn(List.of(prog));
            when(referralDao.findForWaitlist(any(), any(), any())).thenReturn(List.of(ref));
            when(staffDao.findByProgramIds(any())).thenReturn(List.of(removed));
            when(demographicDao.getDemographics(any())).thenReturn(List.of(patient(101, "999998")));

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);

                var rows = referralManager.getWaitlistRows(loggedInInfo, 75, "ACTIVE", null);
                assertThat(rows).hasSize(1);
                assertThat(rows.get(0).isReassignmentNeeded()).isTrue();
                verify(demographicMergedDao).findCurrentByDemographicNos(any());
                verify(demographicMergedDao, never()).findCurrentByDemographicNo(org.mockito.ArgumentMatchers.anyInt());
            }
        }

        @Test
        @DisplayName("should suppress counts below 5 on confidential program reports and neutralize CSV formulas")
        void shouldSuppressSmallCellsAndEscapeCsvFormulas_onProgramReport() {
            ClinicalProgram confidential = activeProgram(40, "=SUM(A1:A5) Mental Health", true, true);
            ClinicalProgram standard = activeProgram(41, "Smoking Cessation", true, false);

            List<ClinicalProgramReferral> refs = new ArrayList<>();
            List<Demographic> demos = new ArrayList<>();
            Date now = new Date();
            for (int i = 0; i < 3; i++) {
                int demoNo = 600 + i;
                ClinicalProgramReferral r = new ClinicalProgramReferral();
                r.setProgramId(40);
                r.setDemographicNo(demoNo);
                r.setStatus(ClinicalProgramReferral.STATUS_WAITLISTED);
                r.setReferredAt(now);
                refs.add(r);
                demos.add(patient(demoNo, "999998"));
            }
            for (int i = 0; i < 2; i++) {
                int demoNo = 610 + i;
                ClinicalProgramReferral r = new ClinicalProgramReferral();
                r.setProgramId(41);
                r.setDemographicNo(demoNo);
                r.setStatus(ClinicalProgramReferral.STATUS_ENROLLED);
                r.setReferredAt(now);
                r.setEnrolledAt(now);
                refs.add(r);
                demos.add(patient(demoNo, "999998"));
            }

            when(programDao.findAllOrdered()).thenReturn(List.of(confidential, standard));
            when(staffDao.findActiveProgramIdsByProviderNo("999998")).thenReturn(Set.of(40));
            when(referralDao.findForReport(eq(List.of(40, 41)), any(), any())).thenReturn(refs);
            when(demographicDao.getDemographics(any())).thenReturn(demos);

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);

                List<ProgramReportRowDto> report = referralManager.buildReport(loggedInInfo, now, now, null);
                assertThat(report).hasSize(2);

                ProgramReportRowDto confRow = report.get(0);
                assertThat(confRow.getTotalReferralsDisplay()).isEqualTo("<5");
                assertThat(confRow.getWaitlistedDisplay()).isEqualTo("<5");
                assertThat(confRow.getEnrolledDisplay()).isEqualTo("<5");
                assertThat(confRow.getAvgWaitDaysDisplay()).isEqualTo("<5");

                ProgramReportRowDto stdRow = report.get(1);
                assertThat(stdRow.getTotalReferralsDisplay()).isEqualTo("2");
                assertThat(stdRow.getEnrolledDisplay()).isEqualTo("2");

                String csv = referralManager.formatReportCsv(report);
                assertThat(csv).contains("\"'=SUM(A1:A5) Mental Health\",\"<5\"");
                assertThat(ProgramReferralManagerImpl.escapeCsvCell("+cmd")).isEqualTo("\"'+cmd\"");
                assertThat(ProgramReferralManagerImpl.escapeCsvCell("-1+1")).isEqualTo("\"'-1+1\"");
                assertThat(ProgramReferralManagerImpl.escapeCsvCell("@SUM")).isEqualTo("\"'@SUM\"");
            }
        }

        @Test
        @DisplayName("should chunk demographic loads above MAX_SEARCH_RESULT_SIZE when building waitlist")
        void shouldChunkDemographicLoads_whenQueueExceedsMaxSearchResultSize() {
            ClinicalProgram program = activeProgram(70, "Large Clinic Program", true, false);
            List<ClinicalProgramReferral> referrals = new ArrayList<>();
            for (int i = 1; i <= 505; i++) {
                ClinicalProgramReferral ref = new ClinicalProgramReferral();
                ref.setId(i);
                ref.setProgramId(70);
                ref.setDemographicNo(1000 + i);
                ref.setStatus(ClinicalProgramReferral.STATUS_WAITLISTED);
                referrals.add(ref);
            }
            when(programDao.findAllOrdered()).thenReturn(List.of(program));
            when(referralDao.findForWaitlist(any(), any(), any())).thenReturn(referrals);
            when(demographicDao.getDemographics(any())).thenAnswer(inv -> {
                List<Integer> batch = inv.getArgument(0);
                assertThat(batch.size()).isLessThanOrEqualTo(DemographicDao.MAX_SEARCH_RESULT_SIZE);
                List<Demographic> out = new ArrayList<>(batch.size());
                for (Integer id : batch) {
                    out.add(patient(id, "999998"));
                }
                return out;
            });

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);
                var rows = referralManager.getWaitlistRows(loggedInInfo, null, null, null);
                assertThat(rows).hasSize(505);
            }
        }

        @Test
        @DisplayName("should neutrally absorb confidential duplicate referrals for non-staff callers and write audit log")
        void shouldNeutralizeDuplicateOracle_whenNonStaffRefersToConfidentialProgram() {
            ClinicalProgram confidential = activeProgram(80, "Confidential Support", true, true);
            Demographic demo = patient(200, "999998");
            ClinicalProgramReferral existing = new ClinicalProgramReferral();
            existing.setId(901);
            existing.setProgramId(80);
            existing.setDemographicNo(200);
            existing.setStatus(ClinicalProgramReferral.STATUS_ENROLLED);

            when(demographicDao.getDemographicById(200)).thenReturn(demo);
            when(programDao.findForUpdate(80)).thenReturn(confidential);
            when(referralDao.findActiveByProgramAndDemographics(eq(80), any())).thenReturn(existing);
            when(staffDao.isActiveStaff(80, "999998")).thenReturn(false);

            ProgramReferralFormDto form = new ProgramReferralFormDto();
            form.setDemographicNo(200);
            form.setProgramId(80);
            form.setAssignedProviderNo("777777");

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);
                ClinicalProgramReferral absorbed = referralManager.referPatient(loggedInInfo, form);

                // Synthetic status follows waitlistEnabled (WAITLISTED), never leaking existing ENROLLED status
                assertThat(absorbed.getId()).isNull();
                assertThat(absorbed.getStatus()).isEqualTo(ClinicalProgramReferral.STATUS_WAITLISTED);
                verify(referralDao, never()).persist(any());
                verify(staffDao, never()).isActiveStaff(80, "777777");
                logActionMock.verify(() -> LogAction.addLogSynchronousInNewTransaction(
                        eq(loggedInInfo),
                        eq("ClinicalProgramReferral.duplicateSuppressed"),
                        eq("ClinicalProgramReferral"),
                        eq("80"),
                        eq("200"),
                        eq("programId=80,demographicNo=200")));
            }
        }
    }

    @Nested
    @DisplayName("Program Struts 7 action HTTP 405 guards")
    class ProgramActionMethodGuardTests {

        @Test
        @DisplayName("should reject GET on mutator methods across ProgramAdminController, ProgramReferralController, and ProgramWaitlistController")
        void shouldReturn405_whenProgramMutatorsCalledWithGet() throws Exception {
            for (String method : List.of("save", "activate", "deactivate", "addStaff", "removeStaff")) {
                MockHttpServletRequest req = new MockHttpServletRequest("GET", "/programs/ProgramAdmin");
                attachLoggedInInfo(req, loggedInInfo);
                MockHttpServletResponse resp = new MockHttpServletResponse();
                try (MockedStatic<CurrentRequest> sac = mockStatic(CurrentRequest.class)) {
                    sac.when(CurrentRequest::getRequest).thenReturn(req);
                    sac.when(CurrentRequest::getResponse).thenReturn(resp);
                    ProgramAdminController action = newController(ProgramAdminController.class);
                    action.setMethod(method);
                    assertThat(action.execute()).isEqualTo(PageSupport.NONE);
                    assertThat(resp.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                }
            }

            MockHttpServletRequest refReq = new MockHttpServletRequest("GET", "/programs/ProgramReferral");
            attachLoggedInInfo(refReq, loggedInInfo);
            MockHttpServletResponse refResp = new MockHttpServletResponse();
            try (MockedStatic<CurrentRequest> sac = mockStatic(CurrentRequest.class)) {
                sac.when(CurrentRequest::getRequest).thenReturn(refReq);
                sac.when(CurrentRequest::getResponse).thenReturn(refResp);
                ProgramReferralController action = newController(ProgramReferralController.class);
                action.setMethod("refer");
                assertThat(action.execute()).isEqualTo(PageSupport.NONE);
                assertThat(refResp.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            }

            for (String method : List.of("enroll", "hold", "resume", "complete", "decline", "withdraw")) {
                MockHttpServletRequest wlReq = new MockHttpServletRequest("GET", "/programs/ProgramWaitlist");
                attachLoggedInInfo(wlReq, loggedInInfo);
                MockHttpServletResponse wlResp = new MockHttpServletResponse();
                try (MockedStatic<CurrentRequest> sac = mockStatic(CurrentRequest.class)) {
                    sac.when(CurrentRequest::getRequest).thenReturn(wlReq);
                    sac.when(CurrentRequest::getResponse).thenReturn(wlResp);
                    ProgramWaitlistController action = newController(ProgramWaitlistController.class);
                    action.setMethod(method);
                    assertThat(action.execute()).isEqualTo(PageSupport.NONE);
                    assertThat(wlResp.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                }
            }
        }
    }

    private static ClinicalProgram activeProgram(int id, String name, boolean waitlistEnabled, boolean confidential) {
        ClinicalProgram p = new ClinicalProgram();
        p.setId(id);
        p.setName(name);
        p.setActive(true);
        p.setWaitlistEnabled(waitlistEnabled);
        p.setConfidential(confidential);
        return p;
    }

    private static Demographic patient(int demoNo, String mrp) {
        Demographic d = new Demographic();
        d.setDemographicNo(demoNo);
        d.setFirstName("FAKE");
        d.setLastName("Patient");
        d.setProviderNo(mrp);
        return d;
    }

    private static void attachLoggedInInfo(MockHttpServletRequest request, LoggedInInfo info) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(new LoggedInInfo().getLoggedInInfoKey(), info);
        request.setSession(session);
    }
}
