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
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.SystemMessageDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.model.SystemMessage;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import java.util.Collections;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for site-aware {@link ClinicMessageManagerImpl}, {@link ClinicMessageController},
 * and the hardened {@link IssueAdminController}.
 *
 * @since 2026-12-13
 */
@Tag("unit")
@Tag("security")
@DisplayName("Clinic messages, clinic record and local members of the messenger")
class ClinicMessageManagerUnitTest extends CarlosUnitTestBase {

    private SystemMessageDao systemMessageDao;
    private SiteDao siteDao;
    private SecurityInfoManager securityInfoManager;
    private ClinicMessageManagerImpl clinicMessageManager;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        systemMessageDao = mock(SystemMessageDao.class);
        siteDao = mock(SiteDao.class);
        securityInfoManager = mock(SecurityInfoManager.class);

        clinicMessageManager = new ClinicMessageManagerImpl(
                systemMessageDao, siteDao, securityInfoManager);

        registerMock(ClinicMessageManager.class, clinicMessageManager);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(SiteDao.class, siteDao);

        Provider provider = new Provider();
        provider.setProviderNo("999998");
        loggedInInfo = new LoggedInInfo();
        loggedInInfo.setLoggedInProvider(provider);
    }

    @Nested
    @DisplayName("ClinicMessageManagerImpl")
    class ClinicMessageManagerTests {

        @Test
        @DisplayName("should refuse site-wide or cross-site save when admin is site-restricted")
        void shouldRefuseOutOfScopeSite_whenAdminIsSiteRestricted() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.systemMessage", "w", null)).thenReturn(true);
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(true);
            Site site10 = new Site();
            site10.setSiteId(10);
            site10.setStatus((byte) 1);
            when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(site10));
            Site site20 = new Site();
            site20.setSiteId(20);
            site20.setStatus((byte) 1);
            when(siteDao.getById(20)).thenReturn(site20);

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

                // Clinic-wide (null siteId) refused for site-restricted admin
                assertThatThrownBy(() -> clinicMessageManager.saveMessage(
                        loggedInInfo, null, "Clinic notice", null, new Date()))
                        .isInstanceOf(SecurityException.class);

                // Another site (20 != 10) refused for site-restricted admin
                assertThatThrownBy(() -> clinicMessageManager.saveMessage(
                        loggedInInfo, null, "Other site notice", 20, new Date()))
                        .isInstanceOf(SecurityException.class);
            }
        }

        @Test
        @DisplayName("should fail closed on schedule banner when site-restricted provider has zero assigned sites")
        void shouldReturnEmptyBanner_whenSiteRestrictedProviderHasNoSites() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(true);
            when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(Collections.emptyList());

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

                assertThat(clinicMessageManager.getActiveMessagesForSchedule(loggedInInfo, null)).isEmpty();
                verify(systemMessageDao, never()).findActiveForSites(any(), any());
            }
        }

        @Test
        @DisplayName("should refuse assigning an inactive site on create while preserving it on edit")
        void shouldRefuseInactiveSiteOnCreate_andPreserveOnEdit() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);
            Site inactiveSite = new Site();
            inactiveSite.setSiteId(30);
            inactiveSite.setStatus((byte) 0);
            when(siteDao.getById(30)).thenReturn(inactiveSite);

            SystemMessage existing = new SystemMessage();
            existing.setSiteId(30);
            existing.setMessage("Old message");
            when(systemMessageDao.find(Integer.valueOf(77))).thenReturn(existing);

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

                assertThatThrownBy(() -> clinicMessageManager.saveMessage(
                        loggedInInfo, null, "New message", 30, new Date()))
                        .isInstanceOfSatisfying(ClinicMessageRefusedException.class, refused ->
                                assertThat(refused.textKey()).isEqualTo("admin.clinicMessages.msgSiteInactive"));

                SystemMessage updated = clinicMessageManager.saveMessage(
                        loggedInInfo, 77, "Updated message", 30, new Date());
                assertThat(updated.getSiteId()).isEqualTo(30);
                assertThat(updated.getMessage()).isEqualTo("Updated message");
            }
        }

        @Test
        @DisplayName("should log opaque IDs without message text when saving a clinic message")
        void shouldLogOpaqueIdOnly_whenSavingClinicMessage() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);

                clinicMessageManager.saveMessage(loggedInInfo, null, "Sensitive clinic text", null, new Date());

                ArgumentCaptor<String> dataCaptor = ArgumentCaptor.forClass(String.class);
                logActionMock.verify(() -> LogAction.addLogSynchronous(
                        eq(loggedInInfo), eq("ClinicMessage.create"), dataCaptor.capture()));
                assertThat(dataCaptor.getValue())
                        .contains("messageId=")
                        .contains("siteId=all")
                        .doesNotContain("Sensitive clinic text");
            }
        }

        @Test
        @DisplayName("should reject non-positive message IDs and expire messages strictly before now")
        void shouldRejectNonPositiveIdAndExpireStrictlyBeforeNow_whenManagingClinicMessages() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);

            try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
                props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);

                assertThatThrownBy(() -> clinicMessageManager.saveMessage(
                        loggedInInfo, 0, "Zero ID", null, new Date()))
                        .isInstanceOfSatisfying(ClinicMessageRefusedException.class, refused ->
                                assertThat(refused.textKey()).isEqualTo("admin.clinicMessages.msgNotFound"));
                assertThatThrownBy(() -> clinicMessageManager.saveMessage(
                        loggedInInfo, -5, "Negative ID", null, new Date()))
                        .isInstanceOfSatisfying(ClinicMessageRefusedException.class, refused ->
                                assertThat(refused.textKey()).isEqualTo("admin.clinicMessages.msgNotFound"));

                SystemMessage existing = new SystemMessage();
                existing.setId(99);
                existing.setMessage("Banner");
                when(systemMessageDao.find(Integer.valueOf(99))).thenReturn(existing);

                long beforeExpire = System.currentTimeMillis();
                assertThat(clinicMessageManager.expireMessage(loggedInInfo, 99)).isTrue();
                assertThat(existing.getExpiryDate().getTime()).isLessThanOrEqualTo(beforeExpire - 500L);
            }
        }
    }

    @Nested
    @DisplayName("Admin DTO binding (#6649) and Messenger local facility guard")
    class AdminDtoBindingAndMessengerTests {

        @Test
        @DisplayName("should enforce POST 405, clinic.id 409 conflict, and allowlisted updates on ClinicManageController")
        void shouldEnforceMethodConflictAndAllowlist_onClinicManageController() throws Exception {
            var clinicDao = mock(io.github.carlos_emr.carlos.commn.dao.ClinicDAO.class);
            var sysPrefsDao = mock(io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao.class);
            registerMock(io.github.carlos_emr.carlos.commn.dao.ClinicDAO.class, clinicDao);
            registerMock(io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao.class, sysPrefsDao);
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);

            // GET update -> 405 with Allow: POST
            MockHttpServletRequest getReq = new MockHttpServletRequest("GET", "/admin/ManageClinic");
            getReq.setParameter("method", "update");
            attachLoggedInInfo(getReq, loggedInInfo);
            MockHttpServletResponse getResp = new MockHttpServletResponse();
            {
                var action = newController(io.github.carlos_emr.carlos.commn.web.ClinicManageController.class);
                assertThat(action.execute(getReq, getResp)).isEqualTo(PageSupport.NONE);
                assertThat(getResp.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                assertThat(getResp.getHeader("Allow")).isEqualTo("POST");
            }

            // POST update with mismatched clinic.id -> 409 Conflict
            var existing = new io.github.carlos_emr.carlos.commn.model.Clinic();
            existing.setId(5);
            existing.setClinicName("Existing Clinic");
            when(clinicDao.getClinic()).thenReturn(existing);

            MockHttpServletRequest conflictReq = new MockHttpServletRequest("POST", "/admin/ManageClinic");
            conflictReq.setParameter("method", "update");
            conflictReq.setParameter("clinic.id", "999");
            attachLoggedInInfo(conflictReq, loggedInInfo);
            MockHttpServletResponse conflictResp = new MockHttpServletResponse();
            {
                var action = newController(io.github.carlos_emr.carlos.commn.web.ClinicManageController.class);
                assertThat(action.execute(conflictReq, conflictResp)).isEqualTo(PageSupport.NONE);
                assertThat(conflictResp.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
                verify(clinicDao, never()).save(any());
            }

            // POST update with matching clinic.id updates allowlisted fields including status 'I'
            MockHttpServletRequest okReq = new MockHttpServletRequest("POST", "/admin/ManageClinic");
            okReq.setParameter("method", "update");
            okReq.setParameter("clinic.id", "5");
            attachLoggedInInfo(okReq, loggedInInfo);
            MockHttpServletResponse okResp = new MockHttpServletResponse();
            {
                var action = newController(io.github.carlos_emr.carlos.commn.web.ClinicManageController.class);
                action.getClinic().setClinicName("Updated Clinic");
                action.getClinic().setStatus("I");
                assertThat(action.execute(okReq, okResp)).isEqualTo(PageSupport.SUCCESS);
                verify(clinicDao).save(existing);
                assertThat(existing.getClinicName()).isEqualTo("Updated Clinic");
                assertThat(existing.getStatus()).isEqualTo("I");
            }
        }

        @Test
        @DisplayName("should expose flat *FormDto types across the clinic and clinical-program actions")
        void shouldExposeFlatFormDtos_acrossClinicAndProgramActions() throws NoSuchMethodException {
            assertThat(io.github.carlos_emr.carlos.commn.web.ClinicManageController.class
                    .getMethod("getClinic").getReturnType())
                    .isEqualTo(io.github.carlos_emr.carlos.commn.dto.ClinicFormDto.class);
            assertThat(io.github.carlos_emr.carlos.programs.web.ProgramAdminController.class
                    .getMethod("getProgramForm").getReturnType())
                    .isEqualTo(io.github.carlos_emr.carlos.programs.dto.ClinicalProgramFormDto.class);
            assertThat(io.github.carlos_emr.carlos.programs.web.ProgramReferralController.class
                    .getMethod("getReferralForm").getReturnType())
                    .isEqualTo(io.github.carlos_emr.carlos.programs.dto.ProgramReferralFormDto.class);
        }

        @Test
        @DisplayName("should return local member data only for facilityId 0 or known local facility and null for remote IDs")
        void shouldResolveOnlyLocalFacilityMembers_inMessengerGroupManager() {
            var providerManager = mock(ProviderManager2.class);
            var oscarCommLocationsDao = mock(io.github.carlos_emr.carlos.commn.dao.OscarCommLocationsDao.class);
            var manager = new MessengerGroupManager();
            org.springframework.test.util.ReflectionTestUtils.setField(manager, "securityInfoManager", securityInfoManager);
            org.springframework.test.util.ReflectionTestUtils.setField(manager, "providerManager", providerManager);
            org.springframework.test.util.ReflectionTestUtils.setField(manager, "oscarCommLocationsDao", oscarCommLocationsDao);
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)).thenReturn(true);
            when(oscarCommLocationsDao.findByCurrent1(1)).thenReturn(List.of());

            Provider localProvider = new Provider();
            localProvider.setProviderNo("999998");
            localProvider.setFirstName("FAKE");
            localProvider.setLastName("Doctor");
            localProvider.setStatus("1");
            when(providerManager.getProviderIfActive(loggedInInfo, "999998")).thenReturn(localProvider);

            io.github.carlos_emr.carlos.utility.ClinicFacilityFallback.resetForTesting();
            var localIdZero = new io.github.carlos_emr.carlos.messenger.data.ContactIdentifier();
            localIdZero.setContactId("999998");
            localIdZero.setFacilityId(0);
            assertThat(manager.getMemberData(loggedInInfo, localIdZero)).isNotNull();

            var localIdOne = new io.github.carlos_emr.carlos.messenger.data.ContactIdentifier();
            localIdOne.setContactId("999998");
            localIdOne.setFacilityId(1);
            assertThat(manager.getMemberData(loggedInInfo, localIdOne)).isNotNull();

            var remoteId = new io.github.carlos_emr.carlos.messenger.data.ContactIdentifier();
            remoteId.setContactId("999998");
            remoteId.setFacilityId(99999);
            assertThat(manager.getMemberData(loggedInInfo, remoteId)).isNull();
        }
    }

    private static void attachLoggedInInfo(MockHttpServletRequest request, LoggedInInfo info) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(new LoggedInInfo().getLoggedInInfoKey(), info);
        request.setSession(session);
    }
}
