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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;

import io.github.carlos_emr.RscheduleBean;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.ScheduleDateOverrideService;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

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

    @Test
    @DisplayName("should deny cross-site provider across all provider-scoped schedule actions when multisite and _site_access_privacy are active")
    void shouldThrowSecurityException_whenTargetProviderOutsideCallersSites() throws Exception {
        try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

            // TemplateApplying
            mockRequest.setMethod("POST");
            addRequestParameter("provider_no", OTHER_SITE_PROVIDER);
            addRequestParameter("delete", "1");
            assertThatThrownBy(() -> executeAction(new ScheduleTemplateApplyingController(mockSecurityInfoManager)))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");

            // CreateDate
            addRequestParameter("bFirstDisp", "1");
            assertThatThrownBy(() -> executeAction(new ScheduleCreateDateController(mockSecurityInfoManager)))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");

            // DatePopup
            assertThatThrownBy(() -> executeAction(new ScheduleDatePopupController(mockSecurityInfoManager)))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");

            // DateSave
            addRequestParameter("date", "2031-05-14");
            addRequestParameter("Submit", "Save");
            addRequestParameter("available", "1");
            assertThatThrownBy(() -> executeAction(new ScheduleDateSaveController(mockSecurityInfoManager, mockOverrideService)))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");
            verifyNoInteractions(mockOverrideService);

            // EditTemplate
            addRequestParameter("providerid", OTHER_SITE_PROVIDER);
            addRequestParameter("dboperation", "Save");
            assertThatThrownBy(() -> executeAction(new ScheduleEditTemplateController(mockSecurityInfoManager)))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");

            // DisplayTemplate
            assertThatThrownBy(() -> executeAction(new ScheduleDisplayTemplateController(mockSecurityInfoManager)))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");

            // FlipView
            assertThatThrownBy(() -> executeAction(new ScheduleFlipViewController(mockSecurityInfoManager)))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");

            // DateFinal
            assertThatThrownBy(() -> executeAction(new ScheduleDateFinalController(mockSecurityInfoManager)))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");
        }
    }

    @Test
    @DisplayName("should allow same-site provider, own provider, and Public template under _site_access_privacy")
    void shouldAllowAccess_whenProviderSharesSiteOrIsSelfOrPublic() throws Exception {
        try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

            mockRequest.setMethod("POST");
            addRequestParameter("provider_no", SAME_SITE_PROVIDER);
            addRequestParameter("bFirstDisp", "1");
            assertThat(executeAction(new ScheduleTemplateApplyingController(mockSecurityInfoManager)))
                    .isEqualTo(PageSupport.SUCCESS);
            assertThat(executeAction(new ScheduleCreateDateController(mockSecurityInfoManager)))
                    .isEqualTo(PageSupport.SUCCESS);
            assertThat(executeAction(new ScheduleDatePopupController(mockSecurityInfoManager)))
                    .isEqualTo(PageSupport.SUCCESS);
            assertThat(executeAction(new ScheduleFlipViewController(mockSecurityInfoManager)))
                    .isEqualTo(PageSupport.SUCCESS);
            assertThat(executeAction(new ScheduleDateFinalController(mockSecurityInfoManager)))
                    .isEqualTo(PageSupport.SUCCESS);

            // Self provider is always allowed without SiteDao lookup
            addRequestParameter("provider_no", CALLER_PROVIDER);
            assertThat(executeAction(new ScheduleTemplateApplyingController(mockSecurityInfoManager)))
                    .isEqualTo(PageSupport.SUCCESS);

            // Public template allowed on template actions
            addRequestParameter("providerid", "Public");
            addRequestParameter("dboperation", "Save");
            assertThat(executeAction(new ScheduleEditTemplateController(mockSecurityInfoManager)))
                    .isEqualTo(PageSupport.SUCCESS);
            assertThat(executeAction(new ScheduleDisplayTemplateController(mockSecurityInfoManager)))
                    .isEqualTo(PageSupport.SUCCESS);
        }
    }

    @Test
    @DisplayName("should reject saving a schedule override with another clinic's site name under _site_access_privacy")
    void shouldRejectForeignSiteReason_inScheduleDateSave() throws Exception {
        try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

            mockRequest.setMethod("POST");
            addRequestParameter("provider_no", SAME_SITE_PROVIDER);
            addRequestParameter("date", "2031-05-14");
            addRequestParameter("Submit", "Save");
            addRequestParameter("available", "1");
            addRequestParameter("reason", "Clinic B");
            setSessionAttribute("scheduleRscheduleBean",
                    new RscheduleBean(SAME_SITE_PROVIDER, "2031-01-01", "2031-12-31", "1", "4", "", "<WED>0900-1700</WED>", "FAKE"));
            setSessionAttribute("scheduleDateBeanProvider", SAME_SITE_PROVIDER);

            assertThatThrownBy(() -> executeAction(new ScheduleDateSaveController(mockSecurityInfoManager, mockOverrideService)))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");
            verifyNoInteractions(mockOverrideService);

            // Allowed site name succeeds
            when(mockOverrideService.replaceOverride(any(), any(), any())).thenReturn(true);
            addRequestParameter("reason", "Clinic A");
            assertThat(executeAction(new ScheduleDateSaveController(mockSecurityInfoManager, mockOverrideService)))
                    .isEqualTo(PageSupport.SUCCESS);
        }
    }

    @Test
    @DisplayName("should not enforce site restriction when multisite mode is disabled or user lacks _site_access_privacy")
    void shouldAllowCrossProvider_whenMultisiteOffOrNotSiteRestricted() throws Exception {
        try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);

            mockRequest.setMethod("POST");
            addRequestParameter("provider_no", OTHER_SITE_PROVIDER);
            assertThat(executeAction(new ScheduleTemplateApplyingController(mockSecurityInfoManager)))
                    .isEqualTo(PageSupport.SUCCESS);

            // Multisite ON, but caller has no _site_access_privacy
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class),
                    eq("_site_access_privacy"), eq(SecurityInfoManager.READ), isNull())).thenReturn(false);
            assertThat(executeAction(new ScheduleTemplateApplyingController(mockSecurityInfoManager)))
                    .isEqualTo(PageSupport.SUCCESS);
        }
    }

    @Test
    @DisplayName("should fail closed when provider parameter is missing or blank under _site_access_privacy")
    void shouldThrowSecurityException_whenProviderParameterMissingOrBlank() {
        try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

            // Missing provider_no on FlipView (prevents JSP fallback to default provider 174)
            ScheduleFlipViewController flipView = new ScheduleFlipViewController(mockSecurityInfoManager);
            assertThatThrownBy(() -> executeAction(flipView))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");

            // Blank provider_no on CreateDate
            mockRequest.setMethod("POST");
            addRequestParameter("bFirstDisp", "1");
            addRequestParameter("provider_no", "   ");
            ScheduleCreateDateController createDate = new ScheduleCreateDateController(mockSecurityInfoManager);
            assertThatThrownBy(() -> executeAction(createDate))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");

            // Missing providerid on DisplayTemplate
            ScheduleDisplayTemplateController displayTemplate = new ScheduleDisplayTemplateController(mockSecurityInfoManager);
            assertThatThrownBy(() -> executeAction(displayTemplate))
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

            mockRequest.setMethod("POST");
            addRequestParameter("provider_no", SAME_SITE_PROVIDER);
            addRequestParameter("date", "2031-05-14");
            addRequestParameter("Submit", "Save");
            addRequestParameter("available", "1");
            addRequestParameter("reason", "Clinic B");
            setSessionAttribute("scheduleRscheduleBean",
                    new RscheduleBean(SAME_SITE_PROVIDER, "2031-01-01", "2031-12-31", "1", "4", "", "<WED>0900-1700</WED>", "FAKE"));
            setSessionAttribute("scheduleDateBeanProvider", SAME_SITE_PROVIDER);

            ScheduleDateSaveController saveAction = new ScheduleDateSaveController(mockSecurityInfoManager, mockOverrideService);
            assertThatThrownBy(() -> executeAction(saveAction))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_site_access_privacy)");
            verifyNoInteractions(mockOverrideService);

            // Shared site (Clinic A) succeeds
            when(mockOverrideService.replaceOverride(any(), any(), any())).thenReturn(true);
            addRequestParameter("reason", "Clinic A");
            assertThat(executeAction(new ScheduleDateSaveController(mockSecurityInfoManager, mockOverrideService)))
                    .isEqualTo(PageSupport.SUCCESS);

            // Self-edit with own site (Clinic B) succeeds without extra target lookup
            addRequestParameter("provider_no", CALLER_PROVIDER);
            addRequestParameter("reason", "Clinic B");
            setSessionAttribute("scheduleRscheduleBean",
                    new RscheduleBean(CALLER_PROVIDER, "2031-01-01", "2031-12-31", "1", "4", "", "<WED>0900-1700</WED>", "FAKE"));
            setSessionAttribute("scheduleDateBeanProvider", CALLER_PROVIDER);
            assertThat(executeAction(new ScheduleDateSaveController(mockSecurityInfoManager, mockOverrideService)))
                    .isEqualTo(PageSupport.SUCCESS);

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
