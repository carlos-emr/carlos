/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.provider.web;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.transaction.PlatformTransactionManager;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter;
import io.github.carlos_emr.carlos.carlosrx.RxPageResolver;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.prescript.web.PatientSelectionController;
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
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleViewRoute;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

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
@ExtendWith(MockInvocationReleaseExtension.class)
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
    void shouldReusePhoneValidationWithoutReadingProperties_whenScheduleGroupSwitchPosts() {
        request.setParameter("mygroup_no", "Group B");
        try (var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(UserPropertyDAO.class)).thenReturn(dao);
            var phones = ProviderPropertyAction.fullFormPhones(request, "999998");
            assertThat(ProviderPropertyAction.fullFormPhones(request, "999998")).isSameAs(phones);
            assertThat(phones.check().refused()).isFalse();
            verifyNoInteractions(dao);
        }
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

    @ParameterizedTest
    @ValueSource(strings = {"encounterWindowWidth", "encounterWindowHeight", "quickChartSize"})
    @DisplayName("the full form clears a window or chart size whose box was emptied")
    void shouldClearSize_whenFullFormPostsItEmpty(String size) {
        request.setParameter(ProviderPropertyAction.FULL_FORM_PARAMETER, "1");
        request.setParameter(size, " ");

        save();

        // Blank is "not set" to the chart, which then opens at its normal size.
        verify(dao).saveProp("999998", size, "");
    }

    @Test
    @DisplayName("the full form still saves a size, and leaves one it does not post")
    void shouldSavePostedSizeOnly_whenFullFormPosts() {
        request.setParameter(ProviderPropertyAction.FULL_FORM_PARAMETER, "1");
        request.setParameter("encounterWindowWidth", " 900 ");

        save();

        verify(dao).saveProp("999998", "encounterWindowWidth", "900");
        verify(dao, never()).saveProp(eq("999998"), eq("encounterWindowHeight"), anyString());
        verify(dao, never()).saveProp(eq("999998"), eq("quickChartSize"), anyString());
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

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {UserProperty.SCHEDULE_WEEK_VIEW_WEEKENDS, UserProperty.SCHEDULE_WORKSPACE_ENABLED,
            UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG, UserProperty.SCHEDULE_NAVIGATION_MODE, UserProperty.DEFAULT_SEX,
            UserProperty.STALE_NOTEDATE, UserProperty.LAB_ACK_COMMENT, UserProperty.PREVENTION_SSO_WARNING})
    @DisplayName("a preference that cannot be saved fails the save instead of looking saved")
    void shouldPassOnFailure_whenPreferenceCannotBeSaved(String property) {
        request.setParameter(ProviderPropertyAction.FULL_FORM_PARAMETER, "1");
        request.setParameter(UserProperty.SCHEDULE_WORKSPACE_ENABLED, "true");
        request.setParameter(UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG, "true");
        request.setParameter(UserProperty.SCHEDULE_NAVIGATION_MODE, UserProperty.SCHEDULE_NAVIGATION_MODE_TAB);
        request.setParameter("default_sex", "F");
        request.setParameter("cme_note_date", "6");
        request.setParameter("prevention_sso_warning", "on");
        PersistenceException refused = new PersistenceException("FAKE database refusal");
        doThrow(refused).when(dao).saveProp(eq("999998"), eq(property), anyString());

        assertThatThrownBy(this::save).isSameAs(refused);
    }

    @Test
    @DisplayName("nothing is saved for a session without a login")
    void shouldRefuse_whenSessionHasNoLogin() {
        assertThatThrownBy(() -> ProviderPropertyAction.updateOrCreateProviderProperties(
                new MockHttpServletRequest("POST", "/carlos/provider/ViewProviderUpdatePreference")))
                .isInstanceOf(SecurityException.class);
        verifyNoInteractions(dao);
    }

    @Test
    void shouldOpenThePatientsRxAfterOptIn_andRejectAStalePopupAfterOptOut() throws Exception {
        request.setParameter(ProviderPropertyAction.FULL_FORM_PARAMETER, "1");
        request.setParameter("provider_no", "999997");
        // Persist only the signed-in provider's choice between the POST and the following GET.
        var saved = new UserProperty();
        Mockito.doAnswer(call -> {
            saved.setValue(call.getArgument(2));
            return null;
        }).when(dao).saveProp(eq("999998"), eq(RxPageResolver.PROPERTY), anyString());
        when(dao.getProp("999998", RxPageResolver.PROPERTY)).thenReturn(saved);
        when(security.hasPrivilege(viewer, "_demographic", "r", null)).thenReturn(true);
        when(security.hasPrivilege(viewer, "_rx", "r", null)).thenReturn(true);
        when(security.hasPrivilege(viewer, "_rx", "r", 2)).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(viewer, 2)).thenReturn(true);
        request.getSession().setAttribute("user", "999998");

        for (boolean enabled : new boolean[] {true, false}) {
            request.setParameter(RxPageResolver.PROPERTY, Boolean.toString(enabled));
            request.setParameter(RxPageResolver.PROPERTY + "_shown", Boolean.toString(!enabled));
            save();
            verify(dao).saveProp("999998", RxPageResolver.PROPERTY, Boolean.toString(enabled));
            verify(dao, never()).saveProp(eq("999997"), eq(RxPageResolver.PROPERTY), anyString());

            var open = new MockHttpServletRequest("GET", "/clinic/carlosrx/prescribe");
            open.setSession(request.getSession());
            open.setServletPath("/carlosrx/prescribe");
            open.setParameter("demographicNo", "2");
            var response = new MockHttpServletResponse();
            var chain = new MockFilterChain();
            try (var spring = mockStatic(SpringUtils.class)) {
                spring.when(() -> SpringUtils.getBean(UserPropertyDAO.class)).thenReturn(dao);
                spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
                new CarlosRxFilter().doFilter(open, response, chain);
                if (enabled) {
                    assertThat(chain.getRequest()).isNotNull();
                    assertOpenPatient((HttpServletRequest) chain.getRequest());
                } else {
                    assertThat(chain.getRequest()).isNull();
                    assertThat(response.getStatus()).isEqualTo(403);
                    assertThat(RxPageResolver.prescribe(viewer)).isEqualTo("/rx/choosePatient");
                }
            }
        }
    }

    private void assertOpenPatient(HttpServletRequest open) {
        try (var patients = mockStatic(RxPatientData.class)) {
            Demographic chart = new Demographic();
            chart.setDemographicNo(2);
            var patient = new RxPatientData.Patient(chart);
            patients.when(() -> RxPatientData.getPatient(viewer, 2)).thenReturn(patient);
            var controller = newController(PatientSelectionController.class);
            assertThat(controller.openInCarlosRx(viewer, open)).isEqualTo("carlosrx/SearchDrug");
            var workspace = RxSessionBeanResolver.find(open.getSession(), 2);
            assertThat(workspace).isNotNull();
            assertThat(workspace.getProviderNo()).isEqualTo("999998");
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"false", "on", "TRUE", ""})
    void shouldLeaveCarlosRxAlone_whenOmittedUnchangedOrMalformed(String value) {
        request.setParameter(ProviderPropertyAction.FULL_FORM_PARAMETER, "1");
        request.setParameter(RxPageResolver.PROPERTY + "_shown", "false");
        if (value != null) request.setParameter(RxPageResolver.PROPERTY, value);

        save();

        verify(dao, never()).saveProp(anyString(), eq(RxPageResolver.PROPERTY), anyString());
    }

    @Test
    @DisplayName("Save stores the Schedule Workspace choice the provider changed on this page (#7452)")
    void shouldSaveScheduleWorkspaceChoice_whenProviderChangedIt() {
        request.setParameter(ProviderPropertyAction.FULL_FORM_PARAMETER, "1");
        request.setParameter(UserProperty.SCHEDULE_WORKSPACE_ENABLED, "true");
        request.setParameter(ProviderPropertyAction.SCHEDULE_WORKSPACE_SHOWN_PARAMETER, "false");
        request.setParameter(UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG, "false");
        request.setParameter(ProviderPropertyAction.SCHEDULE_CONFIRM_RISKY_DRAG_SHOWN_PARAMETER, "true");
        request.getSession().setAttribute(ScheduleViewRoute.LEGACY_CHOICE, Boolean.TRUE);

        save();

        assertThat(request.getSession().getAttribute(ScheduleViewRoute.LEGACY_CHOICE))
                .as("a new choice ends an Open legacy schedule made earlier").isNull();
        verify(dao).saveProp("999998", UserProperty.SCHEDULE_WORKSPACE_ENABLED, "true");
        verify(dao).saveProp("999998", UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG, "false");
    }

    @ParameterizedTest
    @ValueSource(strings = {ProviderPropertyAction.CLINIC_DEFAULT_CHOICE, "true", "false"})
    @DisplayName("Save leaves the workspace choice as stored when it was not changed on this page (#7452)")
    void shouldNotSaveScheduleWorkspace_whenChoiceUnchanged(String shown) {
        request.setParameter(ProviderPropertyAction.FULL_FORM_PARAMETER, "1");
        request.setParameter(UserProperty.SCHEDULE_WORKSPACE_ENABLED, shown);
        request.setParameter(ProviderPropertyAction.SCHEDULE_WORKSPACE_SHOWN_PARAMETER, shown);
        request.getSession().setAttribute(ScheduleViewRoute.LEGACY_CHOICE, Boolean.TRUE);

        save();

        verify(dao, never()).saveProp(eq("999998"), eq(UserProperty.SCHEDULE_WORKSPACE_ENABLED), anyString());
        assertThat(request.getSession().getAttribute(ScheduleViewRoute.LEGACY_CHOICE)).isEqualTo(Boolean.TRUE);
    }

    @Test
    @DisplayName("No is saved for a provider on the clinic default, also when that default is No (#7452)")
    void shouldSaveOwnNo_whenProviderLeavesTheClinicDefault() {
        request.setParameter(ProviderPropertyAction.FULL_FORM_PARAMETER, "1");
        request.setParameter(UserProperty.SCHEDULE_WORKSPACE_ENABLED, "false");
        request.setParameter(ProviderPropertyAction.SCHEDULE_WORKSPACE_SHOWN_PARAMETER,
                ProviderPropertyAction.CLINIC_DEFAULT_CHOICE);

        save();

        verify(dao).saveProp("999998", UserProperty.SCHEDULE_WORKSPACE_ENABLED, "false");
    }

    @Test
    @DisplayName("Clinic default clears the provider's own choice (#7452)")
    void shouldClearOwnChoice_whenProviderChoosesTheClinicDefault() {
        request.setParameter(ProviderPropertyAction.FULL_FORM_PARAMETER, "1");
        request.setParameter(UserProperty.SCHEDULE_WORKSPACE_ENABLED, ProviderPropertyAction.CLINIC_DEFAULT_CHOICE);
        request.setParameter(ProviderPropertyAction.SCHEDULE_WORKSPACE_SHOWN_PARAMETER, "true");
        request.getSession().setAttribute(ScheduleViewRoute.LEGACY_CHOICE, Boolean.TRUE);

        save();

        // Blank is no choice to ScheduleWorkspacePreferenceResolver.
        verify(dao).saveProp("999998", UserProperty.SCHEDULE_WORKSPACE_ENABLED, "");
        assertThat(request.getSession().getAttribute(ScheduleViewRoute.LEGACY_CHOICE)).isNull();
    }

    @Test
    @DisplayName("a Preferences page drawn before confirmation was turned on elsewhere does not turn it off (#7452)")
    void shouldKeepRiskyDragChosenElsewhere_whenUnchanged() {
        request.setParameter(ProviderPropertyAction.FULL_FORM_PARAMETER, "1");
        request.setParameter(UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG, "false");
        request.setParameter(ProviderPropertyAction.SCHEDULE_CONFIRM_RISKY_DRAG_SHOWN_PARAMETER, "false");

        save();

        verify(dao, never()).saveProp(eq("999998"), eq(UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG), anyString());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "yes", "on", "TRUE"})
    @DisplayName("Save ignores a malformed or missing Schedule Workspace value instead of turning it off (#7452)")
    void shouldLeaveScheduleWorkspaceSettings_whenValueMalformed(String value) {
        request.setParameter(ProviderPropertyAction.FULL_FORM_PARAMETER, "1");
        if (value != null) {
            request.setParameter(UserProperty.SCHEDULE_WORKSPACE_ENABLED, value);
            request.setParameter(UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG, value);
        }

        save();

        verify(dao, never()).saveProp(eq("999998"), eq(UserProperty.SCHEDULE_WORKSPACE_ENABLED), anyString());
        verify(dao, never()).saveProp(eq("999998"), eq(UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG), anyString());
    }

    @Test
    @DisplayName("a schedule group switch never touches the Schedule Workspace choices (#6911, #7452)")
    void shouldNotSaveScheduleWorkspace_whenPartialPost() {
        request.setParameter("mygroup_no", "Group A");
        request.setParameter(UserProperty.SCHEDULE_WORKSPACE_ENABLED, "true");
        request.setParameter(UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG, "false");

        save();

        verifyNoInteractions(dao);
    }

    @Test
    @DisplayName("the Preferences page posts both Schedule Workspace choices and their shown values inside the form")
    void shouldPostScheduleWorkspaceFields_fromFullPreferencesForm() throws Exception {
        String page = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/provider/providerpreference.jsp"),
                StandardCharsets.UTF_8);
        int form = page.indexOf("<form name=\"UPDATEPRE\"");
        List<Map<String, String>> inputs = inputs(page.substring(form, page.indexOf("</form>", form)));

        assertThat(posted(inputs, RxPageResolver.PROPERTY)).containsExactlyInAnyOrder("radio=true", "radio=false");
        assertThat(posted(inputs, RxPageResolver.PROPERTY + "_shown"))
                .containsExactly("hidden=${carlos:forHtmlAttribute(carlosRxEnabled)}");
        assertThat(posted(inputs, UserProperty.SCHEDULE_WORKSPACE_ENABLED)).containsExactlyInAnyOrder(
                "radio=" + ProviderPropertyAction.CLINIC_DEFAULT_CHOICE, "radio=true", "radio=false");
        assertThat(posted(inputs, UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG))
                .containsExactlyInAnyOrder("radio=true", "radio=false");
        // The shown values carry the choices the radios were drawn from, so an unchanged form stores
        // neither an older choice over a newer one nor the clinic default as the provider's own.
        assertThat(posted(inputs, ProviderPropertyAction.SCHEDULE_WORKSPACE_SHOWN_PARAMETER))
                .containsExactly("hidden=${carlos:forHtmlAttribute(scheduleWorkspaceChoice)}");
        assertThat(posted(inputs, ProviderPropertyAction.SCHEDULE_CONFIRM_RISKY_DRAG_SHOWN_PARAMETER))
                .containsExactly("hidden=${carlos:forHtmlAttribute(scheduleConfirmRiskyDrag)}");
        assertThat(page).contains("? \"" + ProviderPropertyAction.CLINIC_DEFAULT_CHOICE + "\"");
    }

    /** What the inputs of one name post, as {@code type=value}. */
    private static List<String> posted(List<Map<String, String>> inputs, String name) {
        return inputs.stream().filter(input -> name.equals(input.get("name")))
                .map(input -> input.get("type") + "=" + input.get("value")).toList();
    }

    /** The attributes of every {@code <input>} tag of a JSP fragment, whatever their order. */
    private static List<Map<String, String>> inputs(String markup) {
        Pattern attribute = Pattern.compile("([\\w-]++)\\s*+=\\s*+\"([^\"]*+)\"");
        List<Map<String, String>> found = new ArrayList<>();
        Matcher tag = Pattern.compile("<input\\b([^>]*)>").matcher(markup);
        while (tag.find()) {
            Map<String, String> attributes = new LinkedHashMap<>();
            Matcher pair = attribute.matcher(tag.group(1));
            while (pair.find()) {
                attributes.put(pair.group(1), pair.group(2));
            }
            found.add(attributes);
        }
        return found;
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
            spring.when(() -> SpringUtils.getBean(PlatformTransactionManager.class))
                    .thenReturn(new RecordingTransactionManager());
            ProviderPropertyAction.updateOrCreateProviderProperties(request);
        }
    }

    @Test
    void shouldRefuseAndSaveNothing_whenAChangedValueIsNotANumber() {
        request.setParameter("rx_page_size", "full");
        request.setParameter("rxPhone", "604-555-0123 (mom)");
        save();
        assertThat(request.getAttribute("phoneFormErrors")).isNotNull();
        Mockito.verify(dao, Mockito.never()).saveProp(
                ArgumentMatchers.anyString(), ArgumentMatchers.anyString(), ArgumentMatchers.any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"6045550123", "(604) 555-0123", "1-604-555-0123 x22"})
    void shouldSaveTheStoredForm_forEachUsualStyle(String number) throws Exception {
        request.setParameter("rx_page_size", "full");
        request.setParameter("rxPhone", number);
        save();
        ArgumentCaptor<UserProperty> rows = ArgumentCaptor.forClass(UserProperty.class);
        Mockito.verify(dao, Mockito.atLeastOnce()).saveProp(rows.capture());
        assertThat(rows.getAllValues()).filteredOn(row -> "rxPhone".equals(row.getName())).singleElement()
                .satisfies(row -> assertThat(row.valueAsNumber().stored())
                        .isEqualTo("+16045550123" + (number.endsWith("22") ? ";ext=22" : "")));
    }

    @Test
    void shouldNotClearAnUnrelatedKey_whenTheBulkFormDidNotShowItsValue() {
        var unrelated = property(37, "RXPHONE", "legacy");
        when(dao.getProp("999998", "rxPhone")).thenReturn(unrelated);
        request.setParameter("rx_page_size", "full");
        request.setParameter("rxPhone", UserProperty.displayedValues(List.of(unrelated)).getOrDefault("rxPhone", ""));
        save();
        assertThat(unrelated.storedValue()).isEqualTo("legacy");
        verify(dao, Mockito.never()).saveProp(ArgumentMatchers.any(UserProperty.class));
    }

    @Test
    void shouldArchiveTheNewPhysicalRow_whenDatabaseCollationMatchesAnotherSpelling() {
        var unrelated = property(37, "RXPHONE", "legacy");
        when(dao.getProp("999998", "rxPhone")).thenReturn(unrelated);
        Mockito.doAnswer(call -> {
            UserProperty saved = call.getArgument(0);
            assertThat(saved.getName()).isEqualTo("rxPhone");
            assertThat(saved.storedValue()).isEqualTo("+16045550123");
            saved.setId(38);
            return null;
        }).when(dao).saveProp(ArgumentMatchers.any(UserProperty.class));
        var originals = mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class);
        saveFix("rxPhone", "604_555_0123", originals);
        assertThat(unrelated.storedValue()).isEqualTo("legacy");
        verify(originals).save(ArgumentMatchers.argThat(rows -> rows.size() == 1
                && "+16045550123".equals(rows.getFirst().after())), ArgumentMatchers.eq("38"));
    }

    @Test
    void shouldSaveAndArchiveEquivalentFaxes_withoutReplacingOtherNumbersOrKeys() {
        var first = property(1, "faxnumber", "416-555-0100");
        var same = property(2, "faxnumber", "+14165550100");
        var other = property(3, "faxnumber", "+14165550101");
        var unrelated = property(4, "FAXNUMBER", "+14165550100");
        when(dao.getProp("999998", "faxnumber")).thenReturn(first);
        when(dao.getAllProperties("faxnumber", List.of("999998"))).thenReturn(List.of(unrelated, same, first, other));
        var originals = mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class);
        saveFix("faxnumber", "604_555_0123", originals);
        verify(dao).saveProp(first);
        verify(dao).saveProp(same);
        verify(dao, Mockito.never()).saveProp(other);
        verify(dao, Mockito.never()).saveProp(unrelated);
        assertThat(first.storedValue()).isEqualTo("+16045550123");
        assertThat(same.storedValue()).isEqualTo(first.storedValue());
        for (String key : List.of("1", "2")) {
            verify(originals).save(ArgumentMatchers.argThat(rows -> rows.size() == 1
                    && key.equals(rows.getFirst().rowKey()) && first.storedValue().equals(rows.getFirst().after())),
                    ArgumentMatchers.eq(key));
        }
    }

    private static UserProperty property(int id, String key, String value) {
        var row = new UserProperty();
        row.setId(id);
        row.setName(key);
        row.setProviderNo("999998");
        row.setValue(value);
        return row;
    }

    private void saveFix(String key, String posted, io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao originals) {
        request.setParameter("rx_page_size", "full");
        request.setParameter(key, posted);
        try (var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(UserPropertyDAO.class)).thenReturn(dao);
            spring.when(() -> SpringUtils.getBean(PlatformTransactionManager.class))
                    .thenReturn(new RecordingTransactionManager());
            spring.when(() -> SpringUtils.getBean(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class))
                    .thenReturn(originals);
            var phones = ProviderPropertyAction.fullFormPhones(request, "999998");
            var result = phones.check();
            assertThat(result.refused()).isFalse();
            assertThat(result.serverFixes()).hasSize(1);
            phones.save(result);
        }
    }

    @Test
    void shouldWriteNoContactField_whenNoneWasChanged() {
        request.setParameter("rx_page_size", "full");
        UserProperty old = new UserProperty();
        old.setName("rxPhone");
        old.setValue("old desk");
        Mockito.when(dao.getProp(ArgumentMatchers.anyString(),
                ArgumentMatchers.eq("rxPhone"))).thenReturn(old);
        request.setParameter("rxPhone", "old desk");
        save();
        Mockito.verify(dao, Mockito.never()).saveProp(old);
        assertThat(old.getValue()).isEqualTo("old desk");
    }


    @Test
    void shouldSuppressOnlyTheLegacyCardFax_whenSaveAllClearsIt() {
        request.setParameter("rx_page_size", "full");
        request.setParameter("appointmentCardFax", "");
        UserProperty legacy = new UserProperty();
        legacy.setName("APPT_CARD_FAX");
        legacy.setValue("6045550123");
        when(dao.getProp("999998", "APPT_CARD_FAX")).thenReturn(legacy);
        save();
        verify(dao).saveProp("999998", "appointmentCardFaxLegacySuppressed", "true");
        Mockito.verify(dao, Mockito.never()).saveProp(legacy);
    }

    @Test
    void shouldForgetThatTheCardPhoneWasCleared_whenANewOneIsEntered() {
        var cleared = property(1, "appointmentCardPhoneLegacySuppressed", "true");
        when(dao.getProp("999998", "appointmentCardPhoneLegacySuppressed")).thenReturn(cleared);
        when(dao.getProp("999998", "APPT_CARD_PHONE")).thenReturn(property(2, "APPT_CARD_PHONE", "legacy desk"));
        request.setParameter("rx_page_size", "full");
        request.setParameter("appointmentCardPhone", "6045550123");

        save();

        verify(dao).delete(cleared);
    }

    @Test
    void shouldKeepTheCardPhoneUnderItsOlderName_whenItIsPostedAsShown() {
        when(dao.getProp("999998", "APPT_CARD_PHONE")).thenReturn(property(2, "APPT_CARD_PHONE", "legacy desk"));
        request.setParameter("rx_page_size", "full");
        request.setParameter("appointmentCardPhone", "legacy desk");

        save();

        verify(dao, never()).saveProp(ArgumentMatchers.any(UserProperty.class));
    }

}
