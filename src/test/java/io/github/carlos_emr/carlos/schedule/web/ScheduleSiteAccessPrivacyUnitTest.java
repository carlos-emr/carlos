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
package io.github.carlos_emr.carlos.schedule.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.ui.ExtendedModelMap;

import io.github.carlos_emr.RscheduleBean;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.RScheduleDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.ScheduleDateOverrideService;
import io.github.carlos_emr.carlos.schedule.service.ScheduleHolidayService;
import io.github.carlos_emr.carlos.schedule.service.ScheduleTemplateService;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

/**
 * Verifies {@code _site_access_privacy} enforcement on {@link ScheduleSiteAccessValidator} and
 * every provider-scoped schedule editor/viewer action when multisite mode is enabled.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("security")
@Tag("schedule")
@DisplayName("Schedule editor _site_access_privacy enforcement")
class ScheduleSiteAccessPrivacyUnitTest extends CarlosWebTestBase {

    private static final String CALLER_PROVIDER = "1001";
    private static final String SAME_SITE_PROVIDER = "1002";
    private static final String OTHER_SITE_PROVIDER = "2001";

    @Mock
    private SiteDao mockSiteDao;

    @Mock
    private ScheduleDateOverrideService mockOverrideService;

    @Mock
    private ScheduleTemplateService mockTemplateService;

    private Site clinicA;
    private Site clinicB;

    @BeforeEach
    void initSitePrivacyMocks() {
        MockitoAnnotations.openMocks(this);
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        replaceSpringUtilsBean(SiteDao.class, mockSiteDao);
        replaceSpringUtilsBean(ScheduleDateOverrideService.class, mockOverrideService);

        String key = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
        setSessionAttribute(key, mockLoggedInInfo);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(CALLER_PROVIDER);

        clinicA = new Site("Clinic A", "A", "#ffffff", (byte) 1);
        clinicA.setSiteId(1);
        clinicB = new Site("Clinic B", "B", "#eeeeee", (byte) 1);
        clinicB.setSiteId(2);

        when(mockSiteDao.getActiveSitesByProviderNo(CALLER_PROVIDER)).thenReturn(List.of(clinicA));
        when(mockSiteDao.getActiveSitesByProviderNo(SAME_SITE_PROVIDER)).thenReturn(List.of(clinicA));
        when(mockSiteDao.getActiveSitesByProviderNo(OTHER_SITE_PROVIDER)).thenReturn(List.of(clinicB));

        allowPrivilege("_admin.schedule", "w");
        allowPrivilege("_appointment", "w");
        allowPrivilege("_appointment", "r");
        allowPrivilege("_site_access_privacy", SecurityInfoManager.READ);
    }

    private ScheduleTemplateApplyingController weekSetting() {
        return new ScheduleTemplateApplyingController(mockSecurityInfoManager, mockSiteDao, mockTemplateService,
                new ScheduleTemplateApplyingViewModelAssembler(
                        mock(RScheduleDao.class), mock(ScheduleTemplateDao.class), mockSiteDao,
                        mockSecurityInfoManager));
    }

    private ScheduleDatePopupController datePopup() {
        return new ScheduleDatePopupController(mockSecurityInfoManager, mockSiteDao,
                new ScheduleDatePopupViewModelAssembler(
                        mock(ScheduleTemplateDao.class), mock(ScheduleDateDao.class), mockSiteDao));
    }

    private ScheduleDisplayTemplateController displayTemplate(ScheduleTemplateDao templates) {
        return new ScheduleDisplayTemplateController(mockSecurityInfoManager, mockSiteDao,
                new ScheduleDisplayTemplateViewModelAssembler(templates, mock(ScheduleTemplateCodeDao.class)));
    }

    private ScheduleFlipViewController flipView() {
        return new ScheduleFlipViewController(mockSecurityInfoManager, mockSiteDao,
                new ScheduleFlipViewViewModelAssembler(
                        mock(ProviderDao.class), mock(MyGroupDao.class), mock(OscarAppointmentDao.class),
                        mock(ScheduleTemplateDao.class), mock(ScheduleTemplateCodeDao.class), mockSiteDao));
    }

    private ScheduleCreateDateController calendar() {
        return new ScheduleCreateDateController(mockSecurityInfoManager, mockSiteDao, mockTemplateService,
                mock(ScheduleDateDao.class), mock(ScheduleHolidayService.class));
    }

    private static WeekSettingForm weekSettingOf(String provider) {
        return new WeekSettingForm(provider, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    private String saveDate(String provider, String site) throws Exception {
        return new ScheduleDateSaveController(mockSecurityInfoManager, mockSiteDao, mockOverrideService).save(
                new ScheduleDateForm(provider, "2031-05-14", "1", site, null), mockLoggedInInfo, mockRequest, mockResponse);
    }

    @Test
    @DisplayName("should deny cross-site provider across all provider-scoped schedule actions when multisite and _site_access_privacy are active")
    void shouldThrowSecurityException_whenTargetProviderOutsideCallersSites() throws Exception {
        try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

            // TemplateApplying
            assertThatThrownBy(() -> weekSetting().show(OTHER_SITE_PROVIDER, "", null, null, null,
                    mockLoggedInInfo, Locale.ENGLISH, mockRequest, mockResponse, new ExtendedModelMap()))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");
            assertThatThrownBy(() -> weekSetting().deletePeriod(OTHER_SITE_PROVIDER, "", "2031-05-14", mockLoggedInInfo,
                    mockRequest, mockResponse))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");
            verifyNoInteractions(mockTemplateService);

            // CreateDate
            assertThatThrownBy(() -> calendar().show(OTHER_SITE_PROVIDER, "", null, null, 0, mockLoggedInInfo, mockRequest,
                    mockResponse, new ExtendedModelMap()))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");
            assertThatThrownBy(() -> calendar().apply(weekSettingOf(OTHER_SITE_PROVIDER), PageRequests.noProblems(),
                    mockLoggedInInfo, mockRequest, mockResponse, new ExtendedModelMap()))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");

            // DatePopup
            assertThatThrownBy(() -> datePopup()
                    .show(OTHER_SITE_PROVIDER, null, null, null, mockLoggedInInfo, new ExtendedModelMap()))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");

            // DateSave
            assertThatThrownBy(() -> saveDate(OTHER_SITE_PROVIDER, null))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");
            verifyNoInteractions(mockOverrideService);

            // DisplayTemplate
            assertThatThrownBy(() -> displayTemplate(mock(ScheduleTemplateDao.class))
                    .show(OTHER_SITE_PROVIDER, "FAKE", mockLoggedInInfo, mockRequest, mockResponse, new ExtendedModelMap()))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");

            // FlipView
            assertThatThrownBy(() -> flipView()
                    .show(OTHER_SITE_PROVIDER, null, null, null, mockLoggedInInfo, Locale.ENGLISH,
                            mockRequest, mockResponse, new ExtendedModelMap()))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");

            // DateFinal
            assertThatThrownBy(() -> new ScheduleDateFinalController(mockSecurityInfoManager, mockSiteDao)
                    .show(OTHER_SITE_PROVIDER, mockLoggedInInfo))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");
        }
    }

    @Test
    @DisplayName("should allow same-site provider, own provider, and Public template under _site_access_privacy")
    void shouldAllowAccess_whenProviderSharesSiteOrIsSelfOrPublic() throws Exception {
        try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

            assertThat(weekSetting().show(SAME_SITE_PROVIDER, "", null, null, null,
                    mockLoggedInInfo, Locale.ENGLISH, mockRequest, mockResponse, new ExtendedModelMap()))
                    .isEqualTo("schedule/scheduletemplateapplying");
            calendar().apply(weekSettingOf(SAME_SITE_PROVIDER), PageRequests.noProblems(), mockLoggedInInfo,
                    mockRequest, mockResponse, new ExtendedModelMap());
            assertThat(mockRequest.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).as("past the check of the site")
                    .isEqualTo("error.refusal.scheduleTemplateChanged");
            assertThat(datePopup().show(SAME_SITE_PROVIDER, null, null, null, mockLoggedInInfo, new ExtendedModelMap()))
                    .isEqualTo("schedule/scheduledatepopup");
            assertThat(flipView().show(SAME_SITE_PROVIDER, null, null, null, mockLoggedInInfo, Locale.ENGLISH,
                    mockRequest, mockResponse, new ExtendedModelMap()))
                    .isEqualTo("schedule/scheduleflipview");
            assertThat(new ScheduleDateFinalController(mockSecurityInfoManager, mockSiteDao).show(SAME_SITE_PROVIDER, mockLoggedInInfo))
                    .isEqualTo("schedule/scheduledatefinal");

            // Self provider is always allowed without SiteDao lookup
            assertThat(weekSetting().show(CALLER_PROVIDER, "", null, null, null,
                    mockLoggedInInfo, Locale.ENGLISH, mockRequest, mockResponse, new ExtendedModelMap()))
                    .isEqualTo("schedule/scheduletemplateapplying");

            // Public template allowed on template actions
            ScheduleTemplateDao templates = mock(ScheduleTemplateDao.class);
            ScheduleTemplate stub = new ScheduleTemplate();
            stub.setTimecode("6".repeat(24));
            when(templates.findByProviderNoAndName("Public", "FAKE")).thenReturn(List.of(stub));
            assertThat(displayTemplate(templates).show("Public", "FAKE", mockLoggedInInfo, mockRequest, mockResponse,
                    new ExtendedModelMap()))
                    .isEqualTo("schedule/scheduleDisplayTemplate");
        }
    }

    @Test
    @DisplayName("should reject saving a schedule override with another clinic's site name under _site_access_privacy")
    void shouldRejectForeignSiteReason_inScheduleDateSave() throws Exception {
        try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

            setSessionAttribute("scheduleRscheduleBean",
                    new RscheduleBean(SAME_SITE_PROVIDER, "2031-01-01", "2031-12-31", "1", "4", "", "<WED>0900-1700</WED>", "FAKE"));
            setSessionAttribute("scheduleDateBeanProvider", SAME_SITE_PROVIDER);

            assertThatThrownBy(() -> saveDate(SAME_SITE_PROVIDER, "Clinic B"))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");
            verifyNoInteractions(mockOverrideService);

            // Allowed site name succeeds
            when(mockOverrideService.replaceOverride(any(), any(), any())).thenReturn(true);
            assertThat(saveDate(SAME_SITE_PROVIDER, "Clinic A")).isEqualTo("schedule/scheduledatesave");
        }
    }

    @Test
    @DisplayName("should not enforce site restriction when multisite mode is disabled or user lacks _site_access_privacy")
    void shouldAllowCrossProvider_whenMultisiteOffOrNotSiteRestricted() throws Exception {
        try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);

            assertThat(weekSetting().show(OTHER_SITE_PROVIDER, "", null, null, null,
                    mockLoggedInInfo, Locale.ENGLISH, mockRequest, mockResponse, new ExtendedModelMap()))
                    .isEqualTo("schedule/scheduletemplateapplying");

            // Multisite ON, but caller has no _site_access_privacy
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class),
                    eq("_site_access_privacy"), eq(SecurityInfoManager.READ), isNull())).thenReturn(false);
            assertThat(weekSetting().show(OTHER_SITE_PROVIDER, "", null, null, null,
                    mockLoggedInInfo, Locale.ENGLISH, mockRequest, mockResponse, new ExtendedModelMap()))
                    .isEqualTo("schedule/scheduletemplateapplying");
        }
    }

    @Test
    @DisplayName("should fail closed when provider parameter is missing or blank under _site_access_privacy")
    void shouldThrowSecurityException_whenProviderParameterMissingOrBlank() {
        try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

            // Missing provider_no on FlipView (prevents JSP fallback to default provider 174)
            ScheduleFlipViewController flipView = flipView();
            assertThatThrownBy(() -> flipView.show(null, null, null, null, mockLoggedInInfo, Locale.ENGLISH,
                    mockRequest, mockResponse, new ExtendedModelMap()))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");

            // Blank provider_no on CreateDate
            assertThatThrownBy(() -> calendar().show("   ", "", null, null, 0, mockLoggedInInfo, mockRequest, mockResponse,
                    new ExtendedModelMap()))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");

            // Missing providerid on DisplayTemplate
            ScheduleDisplayTemplateController displayTemplate = displayTemplate(mock(ScheduleTemplateDao.class));
            assertThatThrownBy(() -> displayTemplate.show(null, "FAKE", mockLoggedInInfo, mockRequest, mockResponse,
                    new ExtendedModelMap()))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");

            // Blank targetProviderNo in requireSiteNameAccess
            assertThatThrownBy(() -> ScheduleSiteAccessValidator.requireSiteNameAccess(
                    mockSecurityInfoManager, mockSiteDao, mockLoggedInInfo, " ", "Clinic A"))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");
        }
    }

    @Test
    @DisplayName("should reject override location outside target provider sites even when caller belongs to that site")
    void shouldRejectSiteOutsideTargetProviderSites_inScheduleDateSave() throws Exception {
        try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

            // Caller belongs to both Clinic A and Clinic B; target provider belongs only to Clinic A
            when(mockSiteDao.getActiveSitesByProviderNo(CALLER_PROVIDER)).thenReturn(List.of(clinicA, clinicB));
            when(mockSiteDao.getActiveSitesByProviderNo(SAME_SITE_PROVIDER)).thenReturn(List.of(clinicA));

            setSessionAttribute("scheduleRscheduleBean",
                    new RscheduleBean(SAME_SITE_PROVIDER, "2031-01-01", "2031-12-31", "1", "4", "", "<WED>0900-1700</WED>", "FAKE"));
            setSessionAttribute("scheduleDateBeanProvider", SAME_SITE_PROVIDER);

            assertThatThrownBy(() -> saveDate(SAME_SITE_PROVIDER, "Clinic B"))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");
            verifyNoInteractions(mockOverrideService);

            // Shared site (Clinic A) succeeds
            when(mockOverrideService.replaceOverride(any(), any(), any())).thenReturn(true);
            assertThat(saveDate(SAME_SITE_PROVIDER, "Clinic A")).isEqualTo("schedule/scheduledatesave");

            // Self-edit with own site (Clinic B) succeeds without extra target lookup
            setSessionAttribute("scheduleRscheduleBean",
                    new RscheduleBean(CALLER_PROVIDER, "2031-01-01", "2031-12-31", "1", "4", "", "<WED>0900-1700</WED>", "FAKE"));
            setSessionAttribute("scheduleDateBeanProvider", CALLER_PROVIDER);
            assertThat(saveDate(CALLER_PROVIDER, "Clinic B")).isEqualTo("schedule/scheduledatesave");

            // Blank and NONE site names remain permitted as unscoped schedule reasons
            ScheduleSiteAccessValidator.requireSiteNameAccess(
                    mockSecurityInfoManager, mockSiteDao, mockLoggedInInfo, SAME_SITE_PROVIDER, "NONE");
            ScheduleSiteAccessValidator.requireSiteNameAccess(
                    mockSecurityInfoManager, mockSiteDao, mockLoggedInInfo, SAME_SITE_PROVIDER, "   ");

            // Exact matching preserves stored site names containing surrounding whitespace
            Site paddedSite = new Site("Clinic C ", "C", "#dddddd", (byte) 1);
            paddedSite.setSiteId(3);
            when(mockSiteDao.getActiveSitesByProviderNo(CALLER_PROVIDER)).thenReturn(List.of(paddedSite));
            when(mockSiteDao.getActiveSitesByProviderNo(SAME_SITE_PROVIDER)).thenReturn(List.of(paddedSite));
            ScheduleSiteAccessValidator.requireSiteNameAccess(
                    mockSecurityInfoManager, mockSiteDao, mockLoggedInInfo, SAME_SITE_PROVIDER, "Clinic C ");

            // Blank logged-in provider fails closed
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("  ");
            assertThatThrownBy(() -> ScheduleSiteAccessValidator.requireProviderAccess(
                    mockSecurityInfoManager, mockSiteDao, mockLoggedInInfo, SAME_SITE_PROVIDER, false))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");
        }
    }
}
