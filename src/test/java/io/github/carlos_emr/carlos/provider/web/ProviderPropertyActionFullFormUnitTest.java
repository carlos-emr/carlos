/*
 * Copyright (c) 2026 CARLOS Contributors.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.provider.web;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.chartspace.ChartSpaceLayoutService;
import io.github.carlos_emr.carlos.chartspace.ChartSpaceLayoutValidator;
import io.github.carlos_emr.carlos.commn.dao.ChartSpaceStoredLayoutDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferencePersister;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The yes/no preferences are saved only from the full Preferences form (issue #6911).
 *
 * <p>The schedule's group, site and provider switches post to the same save route with only the
 * fields they change. Every checkbox is stored as "no" when its box is absent, so one switch used to
 * turn off Rx date of birth, the lab acknowledge comment, single-line CPP, the maximised encounter
 * window, weekend view and the immunization warnings.</p>
 *
 * @since 2026-12-08
 */
@Tag("unit")
@DisplayName("ProviderPropertyAction full Preferences form")
class ProviderPropertyActionFullFormUnitTest {

    private UserPropertyDAO dao;
    private SecurityInfoManager security;
    private LoggedInInfo viewer;
    private MockHttpServletRequest request;
    private ChartSpaceStoredLayoutDao storedLayouts;

    @BeforeEach
    void setUp() {
        dao = mock(UserPropertyDAO.class);
        storedLayouts = mock(ChartSpaceStoredLayoutDao.class);
        security = mock(SecurityInfoManager.class);
        viewer = mock(LoggedInInfo.class);
        when(viewer.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(viewer, "_pref", "w", null)).thenReturn(true);
        request = new MockHttpServletRequest("POST", "/carlos/provider/ViewProviderUpdatePreference");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), viewer);
    }

    @Test
    @DisplayName("a schedule group switch writes no property")
    void shouldWriteNoProperty_whenScheduleGroupSwitchPosts() {
        // What appointmentprovideradminday.jsp posts when another group is chosen.
        request.setParameter("provider_no", "999998");
        request.setParameter("start_hour", "8");
        request.setParameter("end_hour", "18");
        request.setParameter("every_min", "15");
        request.setParameter("color_template", "deepblue");
        request.setParameter("dboperation", "updatepreference");
        request.setParameter("displaymode", "updatepreference");
        request.setParameter("mygroup_no", "Group A");

        save();

        verifyNoInteractions(dao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "true", "yes"})
    @DisplayName("only the full form's own marker value counts")
    void shouldWriteNoProperty_whenMarkerValueIsNotTheFullForms(String marker) {
        request.setParameter(ProviderPropertyAction.FULL_FORM_PARAMETER, marker);

        save();

        verifyNoInteractions(dao);
    }

    @Test
    @DisplayName("the full form still turns an unticked box off")
    void shouldSaveUncheckedBoxesAsNo_whenFullFormPosts() {
        request.setParameter(ProviderPropertyAction.FULL_FORM_PARAMETER, "1");
        request.setParameter("lab_ack_comment", "on");

        save();

        verify(dao).saveProp("999998", UserProperty.LAB_ACK_COMMENT, "yes");
        verify(dao).saveProp("999998", UserProperty.RX_SHOW_PATIENT_DOB, "no");
        verify(dao).saveProp("999998", UserProperty.CPP_SINGLE_LINE, "no");
        verify(dao).saveProp("999998", UserProperty.SCHEDULE_WEEK_VIEW_WEEKENDS, "false");
        verify(dao).saveProp("999998", UserProperty.PREVENTION_SSO_WARNING, "false");
    }

    @Test
    @DisplayName("a Preferences page opened before the marker existed is still saved as the full form")
    void shouldSaveUncheckedBoxesAsNo_whenPreferencesPageFromBeforeTheMarkerPosts() {
        // The page as it was before the upgrade: every field, no marker.
        request.setParameter("rx_page_size", "10");
        request.setParameter("lab_ack_comment", "on");

        save();

        verify(dao).saveProp("999998", UserProperty.LAB_ACK_COMMENT, "yes");
        verify(dao).saveProp("999998", UserProperty.RX_SHOW_PATIENT_DOB, "no");
    }

    @Test
    @DisplayName("the field that marks an older Preferences page is one the page always posts")
    void shouldPostFullFormOnlyField_fromFullPreferencesFormOnly() throws Exception {
        String page = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/provider/providerpreference.jsp"),
                StandardCharsets.UTF_8);
        assertThat(page).contains("<select name=\"" + ProviderPropertyAction.FULL_FORM_ONLY_FIELD + "\"");
        for (String schedule : List.of("appointmentprovideradminday.jsp", "appointmentprovideradminmonth.jsp",
                "receptionistfindprovider.jsp")) {
            assertThat(Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/provider/" + schedule),
                    StandardCharsets.UTF_8)).doesNotContain(ProviderPropertyAction.FULL_FORM_ONLY_FIELD);
        }
    }

    @Test
    @DisplayName("a partial post without the preference right is still refused")
    void shouldRefuse_whenPrivilegeMissingEvenWithoutMarker() {
        when(security.hasPrivilege(viewer, "_pref", "w", null)).thenReturn(false);

        try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            assertThatThrownBy(() -> ProviderPropertyAction.updateOrCreateProviderProperties(request))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_pref w)");
        }
        verifyNoInteractions(dao);
    }

    @Test
    @DisplayName("the Preferences page posts the marker the save looks for")
    void shouldPostMarker_fromFullPreferencesForm() throws Exception {
        String page = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/provider/providerpreference.jsp"),
                StandardCharsets.UTF_8);
        int form = page.indexOf("<form name=\"UPDATEPRE\"");
        int end = page.indexOf("</form>", form);
        assertThat(form).as("the full Preferences form").isPositive();
        assertThat(page.substring(form, end))
                .contains("<input type=\"hidden\" name=\"" + ProviderPropertyAction.FULL_FORM_PARAMETER
                        + "\" value=\"1\">");
        for (String schedulePage : new String[] {"appointmentprovideradminday.jsp", "appointmentprovideradminmonth.jsp",
                "receptionistfindprovider.jsp"}) {
            assertThat(Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/provider", schedulePage),
                    StandardCharsets.UTF_8))
                    .as("%s switches group or site without the full form's marker", schedulePage)
                    .doesNotContain(ProviderPropertyAction.FULL_FORM_PARAMETER);
        }
    }

    @Test
    @DisplayName("Save keeps a layout chosen in the template editor after the page was drawn")
    void shouldKeepLayoutChosenElsewhere_whenSelectUnchanged() {
        request.setParameter(ProviderPropertyAction.FULL_FORM_PARAMETER, "1");
        request.setParameter(ChartSpaceLayoutService.PROVIDER_PROPERTY, "");
        request.setParameter(ProviderPropertyAction.CHARTSPACE_LAYOUT_SHOWN, "");

        save();

        verify(dao, never()).saveProp(eq("999998"), eq(ChartSpaceLayoutService.PROVIDER_PROPERTY), anyString());
        verifyNoInteractions(storedLayouts);
    }

    @Test
    @DisplayName("Save changes the layout, dropping the customised one, when the provider chose another here")
    void shouldSaveLayoutChoice_whenSelectChanged() {
        request.setParameter(ProviderPropertyAction.FULL_FORM_PARAMETER, "1");
        request.setParameter(ChartSpaceLayoutService.PROVIDER_PROPERTY, "eyeCare");
        request.setParameter(ProviderPropertyAction.CHARTSPACE_LAYOUT_SHOWN, "");

        save();

        verify(dao).saveProp("999998", ChartSpaceLayoutService.PROVIDER_PROPERTY, "eyeCare");
        verify(storedLayouts).deleteProvider("999998");
    }

    private void save() {
        try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            spring.when(() -> SpringUtils.getBean(UserPropertyDAO.class)).thenReturn(dao);
            // The full form also saves the eChart display settings and the ChartSpace layout (#4349).
            spring.when(() -> SpringUtils.getBean(EchartDisplayPreferencePersister.class))
                    .thenReturn(new EchartDisplayPreferencePersister(dao));
            spring.when(() -> SpringUtils.getBean(ChartSpaceLayoutService.class))
                    .thenReturn(new ChartSpaceLayoutService(dao, mock(SystemPreferencesDao.class),
                            storedLayouts, mock(ChartSpaceLayoutValidator.class)));
            ProviderPropertyAction.updateOrCreateProviderProperties(request);
        }
    }
}
