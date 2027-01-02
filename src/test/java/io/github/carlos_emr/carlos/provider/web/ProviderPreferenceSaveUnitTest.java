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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionDefinition;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter;
import io.github.carlos_emr.carlos.carlosrx.RxPageResolver;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.chartspace.ChartSpaceLayoutService;
import io.github.carlos_emr.carlos.chartspace.ChartSpaceLayoutValidator;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ChartSpaceStoredLayoutDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicPharmacyDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference.EformLink;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference.QuickLink;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferencePersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.prescript.web.PatientSelectionController;
import io.github.carlos_emr.carlos.provider.service.AppointmentQuickLinkService;
import io.github.carlos_emr.carlos.provider.service.ProviderPreferenceService;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleViewRoute;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * What one save of the Preferences page stores: all of the form, or nothing.
 *
 * <p>The schedule's group, site and provider switches post to the same address with only the fields they change. Every box
 * without a tick is stored as "no", so only the form of the whole page may store them (issue #6911).</p>
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("provider")
@DisplayName("Saving the Preferences page")
@ExtendWith(MockInvocationReleaseExtension.class)
class ProviderPreferenceSaveUnitTest {

    private static final String PROVIDER = "999998";

    private final UserPropertyDAO dao = mock(UserPropertyDAO.class);
    private final ProviderPreferenceDao preferences = mock(ProviderPreferenceDao.class);
    private final PhoneOriginalDao originals = mock(PhoneOriginalDao.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final EFormDao eForms = mock(EFormDao.class);
    private final SiteDao sites = mock(SiteDao.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final ChartSpaceStoredLayoutDao storedLayouts = mock(ChartSpaceStoredLayoutDao.class);
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();
    private final ProviderPreference preference = new ProviderPreference();
    private final LoggedInInfo viewer = mock(LoggedInInfo.class);
    private PageServletFixture pages;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        preference.setProviderNo(PROVIDER);
        when(preferences.findForUpdate(PROVIDER)).thenReturn(preference);
        when(viewer.getLoggedInProviderNo()).thenReturn(PROVIDER);
        when(security.hasPrivilege(viewer, "_pref", "w", null)).thenReturn(true);
        ProviderPreferenceService service = transactions.around(new ProviderPreferenceService(preferences, dao, originals,
                providers, eForms, new EchartDisplayPreferencePersister(dao),
                new ChartSpaceLayoutService(dao, mock(SystemPreferencesDao.class), storedLayouts,
                        mock(ChartSpaceLayoutValidator.class))));
        pages = PageServletFixture.with(security, ProviderPreferencesController.class,
                () -> new ProviderPreferencesController(mock(AppointmentQuickLinkService.class), service,
                        mock(ProviderPreferenceViewModelAssembler.class), sites, security));
        request = newForm();
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    private MockHttpServletRequest newForm() {
        MockHttpServletRequest form = pages.signedIn("POST", "/provider/ViewProviderUpdatePreference");
        LoggedInInfo.setLoggedInInfoIntoSession(form.getSession(), viewer);
        form.addHeader("Accept-Language", "en");
        return form;
    }

    private void save() throws Exception {
        response = pages.send(request);
    }

    /** Two windows of one provider wait for each other, so that none adds a second row. */
    @Test
    void shouldStoreTheWarningLevelInOneTransaction_afterLockingTheProvider() throws Exception {
        request = pages.signedIn("POST", "/provider/rxInteractionWarningLevel");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), viewer);
        request.setParameter("value", "4");

        save();

        var order = inOrder(dao);
        order.verify(dao).lockProviderPreferences(PROVIDER);
        order.verify(dao).saveProp(PROVIDER, "rxInteractionWarningLevel", "4");
        assertThat(transactions.commits).isEqualTo(1);
    }

    private void saveWholePage() throws Exception {
        request.setParameter(ProviderPreferencesForm.WHOLE_PAGE, "1");
        save();
    }

    private void assertSaved() {
        assertThat(request.getAttribute("page")).isEqualTo(new PreferencesSavedViewModel(true, ""));
    }

    private void assertRefused(String reason) {
        assertThat(request.getAttribute("page")).isEqualTo(new PreferencesSavedViewModel(false, ""));
        assertThat((List<?>) request.getAttribute("actionErrors")).asString().contains(reason);
        verifyNoInteractions(preferences);
        assertNoSettingStored();
    }

    private void assertNoSettingStored() {
        verify(dao, never()).saveProp(anyString(), anyString(), any());
        verify(dao, never()).saveProp(any(UserProperty.class));
        verifyNoInteractions(originals, storedLayouts);
    }

    @Test
    @DisplayName("a schedule group switch writes no property")
    void shouldWriteNoProperty_whenScheduleGroupSwitchPosts() throws Exception {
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

        assertNoSettingStored();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "true", "yes"})
    @DisplayName("only the full form's own marker value counts")
    void shouldWriteNoProperty_whenMarkerValueIsNotTheFullForms(String marker) throws Exception {
        request.setParameter(ProviderPreferencesForm.WHOLE_PAGE, marker);

        save();

        assertNoSettingStored();
    }

    @Test
    @DisplayName("the full form still turns an unticked box off")
    void shouldSaveUncheckedBoxesAsNo_whenFullFormPosts() throws Exception {
        request.setParameter("lab_ack_comment", "on");

        saveWholePage();

        verify(dao).saveProp("999998", UserProperty.LAB_ACK_COMMENT, "yes");
        verify(dao).saveProp("999998", UserProperty.RX_SHOW_PATIENT_DOB, "no");
        verify(dao).saveProp("999998", UserProperty.CPP_SINGLE_LINE, "no");
        verify(dao).saveProp("999998", UserProperty.SCHEDULE_WEEK_VIEW_WEEKENDS, "false");
        verify(dao).saveProp("999998", UserProperty.PREVENTION_SSO_WARNING, "false");
    }

    @ParameterizedTest
    @ValueSource(strings = {"encounterWindowWidth", "encounterWindowHeight", "quickChartSize"})
    @DisplayName("the full form clears a window or chart size whose box was emptied")
    void shouldClearSize_whenFullFormPostsItEmpty(String size) throws Exception {
        request.setParameter(size, " ");

        saveWholePage();

        // Blank is "not set" to the chart, which then opens at its normal size.
        verify(dao).saveProp("999998", size, "");
    }

    @Test
    @DisplayName("the full form still saves a size, and leaves one it does not post")
    void shouldSavePostedSizeOnly_whenFullFormPosts() throws Exception {
        request.setParameter("encounterWindowWidth", " 900 ");

        saveWholePage();

        verify(dao).saveProp("999998", "encounterWindowWidth", "900");
        verify(dao, never()).saveProp(eq("999998"), eq("encounterWindowHeight"), anyString());
        verify(dao, never()).saveProp(eq("999998"), eq("quickChartSize"), anyString());
    }

    @Test
    @DisplayName("a Preferences page opened before the marker existed is still saved as the full form")
    void shouldSaveUncheckedBoxesAsNo_whenPreferencesPageFromBeforeTheMarkerPosts() throws Exception {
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
        assertThat(page).contains("<select name=\"" + ProviderPreferencesForm.ONLY_ON_THE_WHOLE_PAGE + "\"");
        for (String schedule : List.of("appointmentprovideradminday.jsp", "appointmentprovideradminmonth.jsp",
                "receptionistfindprovider.jsp")) {
            assertThat(Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/provider/" + schedule),
                    StandardCharsets.UTF_8)).doesNotContain(ProviderPreferencesForm.ONLY_ON_THE_WHOLE_PAGE);
        }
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
                .contains("<input type=\"hidden\" name=\"" + ProviderPreferencesForm.WHOLE_PAGE
                        + "\" value=\"1\">");
        for (String schedulePage : new String[] {"appointmentprovideradminday.jsp", "appointmentprovideradminmonth.jsp",
                "receptionistfindprovider.jsp"}) {
            assertThat(Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/provider", schedulePage),
                    StandardCharsets.UTF_8))
                    .as("%s switches group or site without the full form's marker", schedulePage)
                    .doesNotContain(ProviderPreferencesForm.WHOLE_PAGE);
        }
    }

    @Test
    @DisplayName("Save keeps a layout chosen in the template editor after the page was drawn")
    void shouldKeepLayoutChosenElsewhere_whenSelectUnchanged() throws Exception {
        request.setParameter(ChartSpaceLayoutService.PROVIDER_PROPERTY, "");
        request.setParameter(ProviderPreferencesForm.CHART_LAYOUT_SHOWN, "");

        saveWholePage();

        verify(dao, never()).saveProp(eq("999998"), eq(ChartSpaceLayoutService.PROVIDER_PROPERTY), anyString());
        verifyNoInteractions(storedLayouts);
    }

    @Test
    @DisplayName("Save changes the layout, dropping the customised one, when the provider chose another here")
    void shouldSaveLayoutChoice_whenSelectChanged() throws Exception {
        request.setParameter(ChartSpaceLayoutService.PROVIDER_PROPERTY, "eyeCare");
        request.setParameter(ProviderPreferencesForm.CHART_LAYOUT_SHOWN, "");

        saveWholePage();

        verify(dao).saveProp("999998", ChartSpaceLayoutService.PROVIDER_PROPERTY, "eyeCare");
        verify(storedLayouts).deleteProvider("999998");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {UserProperty.SCHEDULE_WEEK_VIEW_WEEKENDS, UserProperty.SCHEDULE_WORKSPACE_ENABLED,
            UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG, UserProperty.SCHEDULE_NAVIGATION_MODE, UserProperty.DEFAULT_SEX,
            UserProperty.STALE_NOTEDATE, UserProperty.LAB_ACK_COMMENT, UserProperty.PREVENTION_SSO_WARNING})
    @DisplayName("a preference that cannot be saved fails the save instead of looking saved")
    void shouldPassOnFailure_whenPreferenceCannotBeSaved(String property) throws Exception {
        request.setParameter(ProviderPreferencesForm.WHOLE_PAGE, "1");
        request.setParameter(UserProperty.SCHEDULE_WORKSPACE_ENABLED, "true");
        request.setParameter(UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG, "true");
        request.setParameter(UserProperty.SCHEDULE_NAVIGATION_MODE, UserProperty.SCHEDULE_NAVIGATION_MODE_TAB);
        request.setParameter("default_sex", "F");
        request.setParameter("cme_note_date", "6");
        request.setParameter("prevention_sso_warning", "on");
        PersistenceException refused = new PersistenceException("FAKE database refusal");
        doThrow(refused).when(dao).saveProp(eq("999998"), eq(property), anyString());

        saveWholePage();

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(transactions.rollbacks).isOne();
        assertThat(request.getSession().getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE)).isNull();
    }

    @Test
    void shouldOpenThePatientsRxAfterOptIn_andRejectAStalePopupAfterOptOut() throws Exception {
        request.setParameter(ProviderPreferencesForm.WHOLE_PAGE, "1");
        request.setParameter("provider_no", "999997");
        // Persist only the signed-in provider's choice between the POST and the following GET.
        var saved = new UserProperty();
        doAnswer(call -> {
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
                spring.when(() -> SpringUtils.getBean(DemographicPharmacyDao.class))
                        .thenReturn(mock(DemographicPharmacyDao.class));
                spring.when(() -> SpringUtils.getBean(CaseManagementManager.class))
                        .thenReturn(mock(CaseManagementManager.class));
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
    void shouldLeaveCarlosRxAlone_whenOmittedUnchangedOrMalformed(String value) throws Exception {
        request.setParameter(RxPageResolver.PROPERTY + "_shown", "false");
        if (value != null) request.setParameter(RxPageResolver.PROPERTY, value);

        saveWholePage();

        verify(dao, never()).saveProp(anyString(), eq(RxPageResolver.PROPERTY), anyString());
    }

    @Test
    @DisplayName("Save stores the Schedule Workspace choice the provider changed on this page (#7452)")
    void shouldSaveScheduleWorkspaceChoice_whenProviderChangedIt() throws Exception {
        request.setParameter(UserProperty.SCHEDULE_WORKSPACE_ENABLED, "true");
        request.setParameter(ProviderPreferencesForm.WORKSPACE_SHOWN, "false");
        request.setParameter(UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG, "false");
        request.setParameter(ProviderPreferencesForm.CONFIRM_RISKY_DRAG_SHOWN, "true");
        request.getSession().setAttribute(ScheduleViewRoute.LEGACY_CHOICE, Boolean.TRUE);

        saveWholePage();

        assertThat(request.getSession().getAttribute(ScheduleViewRoute.LEGACY_CHOICE))
                .as("a new choice ends an Open legacy schedule made earlier").isNull();
        verify(dao).saveProp("999998", UserProperty.SCHEDULE_WORKSPACE_ENABLED, "true");
        verify(dao).saveProp("999998", UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG, "false");
    }

    @ParameterizedTest
    @ValueSource(strings = {ProviderPreferencesForm.CLINIC_DEFAULT, "true", "false"})
    @DisplayName("Save leaves the workspace choice as stored when it was not changed on this page (#7452)")
    void shouldNotSaveScheduleWorkspace_whenChoiceUnchanged(String shown) throws Exception {
        request.setParameter(UserProperty.SCHEDULE_WORKSPACE_ENABLED, shown);
        request.setParameter(ProviderPreferencesForm.WORKSPACE_SHOWN, shown);
        request.getSession().setAttribute(ScheduleViewRoute.LEGACY_CHOICE, Boolean.TRUE);

        saveWholePage();

        verify(dao, never()).saveProp(eq("999998"), eq(UserProperty.SCHEDULE_WORKSPACE_ENABLED), anyString());
        assertThat(request.getSession().getAttribute(ScheduleViewRoute.LEGACY_CHOICE)).isEqualTo(Boolean.TRUE);
    }

    @Test
    @DisplayName("No is saved for a provider on the clinic default, also when that default is No (#7452)")
    void shouldSaveOwnNo_whenProviderLeavesTheClinicDefault() throws Exception {
        request.setParameter(UserProperty.SCHEDULE_WORKSPACE_ENABLED, "false");
        request.setParameter(ProviderPreferencesForm.WORKSPACE_SHOWN,
                ProviderPreferencesForm.CLINIC_DEFAULT);

        saveWholePage();

        verify(dao).saveProp("999998", UserProperty.SCHEDULE_WORKSPACE_ENABLED, "false");
    }

    @Test
    @DisplayName("Clinic default clears the provider's own choice (#7452)")
    void shouldClearOwnChoice_whenProviderChoosesTheClinicDefault() throws Exception {
        request.setParameter(UserProperty.SCHEDULE_WORKSPACE_ENABLED, ProviderPreferencesForm.CLINIC_DEFAULT);
        request.setParameter(ProviderPreferencesForm.WORKSPACE_SHOWN, "true");
        request.getSession().setAttribute(ScheduleViewRoute.LEGACY_CHOICE, Boolean.TRUE);

        saveWholePage();

        // Blank is no choice to ScheduleWorkspacePreferenceResolver.
        verify(dao).saveProp("999998", UserProperty.SCHEDULE_WORKSPACE_ENABLED, "");
        assertThat(request.getSession().getAttribute(ScheduleViewRoute.LEGACY_CHOICE)).isNull();
    }

    @Test
    @DisplayName("a Preferences page drawn before confirmation was turned on elsewhere does not turn it off (#7452)")
    void shouldKeepRiskyDragChosenElsewhere_whenUnchanged() throws Exception {
        request.setParameter(UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG, "false");
        request.setParameter(ProviderPreferencesForm.CONFIRM_RISKY_DRAG_SHOWN, "false");

        saveWholePage();

        verify(dao, never()).saveProp(eq("999998"), eq(UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG), anyString());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "yes", "on", "TRUE"})
    @DisplayName("Save ignores a malformed or missing Schedule Workspace value instead of turning it off (#7452)")
    void shouldLeaveScheduleWorkspaceSettings_whenValueMalformed(String value) throws Exception {
        if (value != null) {
            request.setParameter(UserProperty.SCHEDULE_WORKSPACE_ENABLED, value);
            request.setParameter(UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG, value);
        }

        saveWholePage();

        verify(dao, never()).saveProp(eq("999998"), eq(UserProperty.SCHEDULE_WORKSPACE_ENABLED), anyString());
        verify(dao, never()).saveProp(eq("999998"), eq(UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG), anyString());
    }

    @Test
    @DisplayName("a schedule group switch never touches the Schedule Workspace choices (#6911, #7452)")
    void shouldNotSaveScheduleWorkspace_whenPartialPost() throws Exception {
        request.setParameter("mygroup_no", "Group A");
        request.setParameter(UserProperty.SCHEDULE_WORKSPACE_ENABLED, "true");
        request.setParameter(UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG, "false");

        save();

        assertNoSettingStored();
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
                .containsExactly("hidden=${carlos:forHtmlAttribute(page.settings.carlosRxEnabled)}");
        assertThat(posted(inputs, UserProperty.SCHEDULE_WORKSPACE_ENABLED)).containsExactlyInAnyOrder(
                "radio=" + ProviderPreferencesForm.CLINIC_DEFAULT, "radio=true", "radio=false");
        assertThat(posted(inputs, UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG))
                .containsExactlyInAnyOrder("radio=true", "radio=false");
        // The shown values carry the choices the radios were drawn from, so an unchanged form stores
        // neither an older choice over a newer one nor the clinic default as the provider's own.
        assertThat(posted(inputs, ProviderPreferencesForm.WORKSPACE_SHOWN))
                .containsExactly("hidden=${carlos:forHtmlAttribute(page.options.scheduleWorkspaceChoice)}");
        assertThat(posted(inputs, ProviderPreferencesForm.CONFIRM_RISKY_DRAG_SHOWN))
                .containsExactly("hidden=${carlos:forHtmlAttribute(page.options.scheduleConfirmRiskyDrag)}");
        assertThat(Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/provider/web/ProviderPreferenceViewModelAssembler.java"),
                StandardCharsets.UTF_8)).contains("ProviderPreferencesForm.CLINIC_DEFAULT");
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

    @Test
    void shouldRefuseAndSaveNothing_whenAChangedValueIsNotANumber() throws Exception {
        request.setParameter("rx_page_size", "full");
        request.setParameter("rxPhone", "604-555-0123 (mom)");
        save();
        assertThat(request.getAttribute("phoneFormErrors")).isNotNull();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/phoneFormError.jsp");
        verifyNoInteractions(preferences);
        assertNoSettingStored();
    }

    @ParameterizedTest
    @ValueSource(strings = {"6045550123", "(604) 555-0123", "1-604-555-0123 x22"})
    void shouldSaveTheStoredForm_forEachUsualStyle(String number) throws Exception {
        request.setParameter("rx_page_size", "full");
        request.setParameter("rxPhone", number);
        save();
        ArgumentCaptor<UserProperty> rows = ArgumentCaptor.forClass(UserProperty.class);
        verify(dao, atLeastOnce()).saveProp(rows.capture());
        assertThat(rows.getAllValues()).filteredOn(row -> "rxPhone".equals(row.getName())).singleElement()
                .satisfies(row -> assertThat(row.valueAsNumber().stored())
                        .isEqualTo("+16045550123" + (number.endsWith("22") ? ";ext=22" : "")));
    }

    @Test
    void shouldNotClearAnUnrelatedKey_whenTheBulkFormDidNotShowItsValue() throws Exception {
        var unrelated = property(37, "RXPHONE", "legacy");
        when(dao.getProp("999998", "rxPhone")).thenReturn(unrelated);
        request.setParameter("rx_page_size", "full");
        request.setParameter("rxPhone", UserProperty.displayedValues(List.of(unrelated)).getOrDefault("rxPhone", ""));
        save();
        assertThat(unrelated.storedValue()).isEqualTo("legacy");
        verify(dao, never()).saveProp(any(UserProperty.class));
    }

    @Test
    void shouldArchiveTheNewPhysicalRow_whenDatabaseCollationMatchesAnotherSpelling() throws Exception {
        var unrelated = property(37, "RXPHONE", "legacy");
        when(dao.getProp("999998", "rxPhone")).thenReturn(unrelated);
        doAnswer(call -> {
            UserProperty saved = call.getArgument(0);
            assertThat(saved.getName()).isEqualTo("rxPhone");
            assertThat(saved.storedValue()).isEqualTo("+16045550123");
            saved.setId(38);
            return null;
        }).when(dao).saveProp(any(UserProperty.class));
        request.setParameter("rxPhone", "604_555_0123");
        saveWholePage();
        assertThat(unrelated.storedValue()).isEqualTo("legacy");
        verify(originals).save(argThat(rows -> rows.size() == 1
                && "+16045550123".equals(rows.getFirst().after())), eq("38"));
    }

    @Test
    void shouldSaveAndArchiveEquivalentFaxes_withoutReplacingOtherNumbersOrKeys() throws Exception {
        var first = property(1, "faxnumber", "416-555-0100");
        var same = property(2, "faxnumber", "+14165550100");
        var other = property(3, "faxnumber", "+14165550101");
        var unrelated = property(4, "FAXNUMBER", "+14165550100");
        when(dao.getProp("999998", "faxnumber")).thenReturn(first);
        when(dao.getAllProperties("faxnumber", List.of("999998"))).thenReturn(List.of(unrelated, same, first, other));
        request.setParameter("faxnumber", "604_555_0123");
        saveWholePage();
        verify(dao).saveProp(first);
        verify(dao).saveProp(same);
        verify(dao, never()).saveProp(other);
        verify(dao, never()).saveProp(unrelated);
        assertThat(first.storedValue()).isEqualTo("+16045550123");
        assertThat(same.storedValue()).isEqualTo(first.storedValue());
        for (String key : List.of("1", "2")) {
            verify(originals).save(argThat(rows -> rows.size() == 1
                    && key.equals(rows.getFirst().rowKey()) && first.storedValue().equals(rows.getFirst().after())),
                    eq(key));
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

    @Test
    void shouldWriteNoContactField_whenNoneWasChanged() throws Exception {
        request.setParameter("rx_page_size", "full");
        UserProperty old = new UserProperty();
        old.setName("rxPhone");
        old.setValue("old desk");
        when(dao.getProp(anyString(),
                eq("rxPhone"))).thenReturn(old);
        request.setParameter("rxPhone", "old desk");
        save();
        verify(dao, never()).saveProp(old);
        assertThat(old.getValue()).isEqualTo("old desk");
    }

    @Test
    void shouldSuppressOnlyTheLegacyCardFax_whenSaveAllClearsIt() throws Exception {
        request.setParameter("rx_page_size", "full");
        request.setParameter("appointmentCardFax", "");
        UserProperty legacy = new UserProperty();
        legacy.setName("APPT_CARD_FAX");
        legacy.setValue("6045550123");
        when(dao.getProp("999998", "APPT_CARD_FAX")).thenReturn(legacy);
        save();
        verify(dao).saveProp("999998", "appointmentCardFaxLegacySuppressed", "true");
        verify(dao, never()).saveProp(legacy);
    }

    @Test
    void shouldForgetThatTheCardPhoneWasCleared_whenANewOneIsEntered() throws Exception {
        var cleared = property(1, "appointmentCardPhoneLegacySuppressed", "true");
        when(dao.getProp("999998", "appointmentCardPhoneLegacySuppressed")).thenReturn(cleared);
        when(dao.getProp("999998", "APPT_CARD_PHONE")).thenReturn(property(2, "APPT_CARD_PHONE", "legacy desk"));
        request.setParameter("rx_page_size", "full");
        request.setParameter("appointmentCardPhone", "6045550123");

        save();

        verify(dao).delete(cleared);
    }

    @Test
    void shouldKeepTheCardPhoneUnderItsOlderName_whenItIsPostedAsShown() throws Exception {
        when(dao.getProp("999998", "APPT_CARD_PHONE")).thenReturn(property(2, "APPT_CARD_PHONE", "legacy desk"));
        request.setParameter("rx_page_size", "full");
        request.setParameter("appointmentCardPhone", "legacy desk");

        save();

        verify(dao, never()).saveProp(any(UserProperty.class));
    }

    /** The settings of the chart have names of their own, so they are read beside the form. */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"true", "false"})
    void shouldStoreAChartSetting_onlyWithAnAnswer(String sent) throws Exception {
        if (sent != null) {
            request.setParameter(UserProperty.ECHART_GROUP_DOCUMENTS_BY_TYPE, sent);
        }

        saveWholePage();

        if (sent == null || sent.isBlank()) {
            verify(dao, never()).saveProp(eq(PROVIDER), eq(UserProperty.ECHART_GROUP_DOCUMENTS_BY_TYPE), anyString());
        } else {
            verify(dao).saveProp(PROVIDER, UserProperty.ECHART_GROUP_DOCUMENTS_BY_TYPE, sent);
        }
    }

    /** Pages outside the schedule read the older setting, which only the choice of tabs switches on. */
    @ParameterizedTest
    @CsvSource({"focused, focused, no", "tab, tab, yes", "popup, popup, no", "unexpected, popup, no"})
    void shouldStoreHowLinksOpen_andTellThePage(String sent, String stored, String inTabs) throws Exception {
        request.setParameter(UserProperty.SCHEDULE_NAVIGATION_MODE, sent);

        saveWholePage();

        verify(dao).saveProp(PROVIDER, UserProperty.SCHEDULE_NAVIGATION_MODE, stored);
        verify(dao).saveProp(PROVIDER, UserProperty.ENCOUNTER_OPEN_IN_TAB, inTabs);
        assertThat(request.getAttribute("page")).isEqualTo(new PreferencesSavedViewModel(true, stored));
    }

    @Test
    void shouldKeepHowLinksOpen_whenItIsNotSent() throws Exception {
        saveWholePage();

        verify(dao, never()).saveProp(eq(PROVIDER), eq(UserProperty.SCHEDULE_NAVIGATION_MODE), anyString());
        verify(dao, never()).saveProp(eq(PROVIDER), eq(UserProperty.ENCOUNTER_OPEN_IN_TAB), anyString());
        assertSaved();
    }

    @Test
    void shouldKeepShortcutsAndQrCode_whenTheScheduleSwitchesTheGroup() throws Exception {
        showOnAppointments("FAKE form", 7);
        request.setParameter("mygroup_no", "Group B");
        request.setParameter("site", "Main");

        save();

        assertThat(preference.getMyGroupNo()).isEqualTo("Group B");
        assertThat(preference.isPrintQrCodeOnPrescriptions()).isTrue();
        assertThat(preference.getAppointmentScreenForms()).containsExactly("FAKE form");
        assertThat(preference.getAppointmentScreenEForms()).extracting(EformLink::getAppointmentScreenEForm).containsExactly(7);
        verify(preferences).merge(preference);
        assertSaved();
    }

    @Test
    void shouldClearShortcutsAndQrCode_whenTheWholePageHasNone() throws Exception {
        showOnAppointments("FAKE form", 7);
        request.setParameter("encounterFormName", "FAKE other form");

        saveWholePage();

        assertThat(preference.isPrintQrCodeOnPrescriptions()).isFalse();
        assertThat(preference.getAppointmentScreenForms()).containsExactly("FAKE other form");
        assertThat(preference.getAppointmentScreenEForms()).isEmpty();
        verify(preferences).merge(preference);
    }

    private void showOnAppointments(String form, int eForm) {
        preference.setPrintQrCodeOnPrescriptions(true);
        preference.getAppointmentScreenForms().add(form);
        preference.getAppointmentScreenEForms().add(new EformLink(eForm, "FAKE eForm"));
    }

    @Test
    void shouldStoreTheEFormsThatExist_withTheirNames() throws Exception {
        EForm requisition = new EForm();
        ReflectionTestUtils.setField(requisition, "id", 7);
        requisition.setFormName("FAKE requisition");
        when(eForms.find((Object) 7)).thenReturn(requisition);
        request.setParameter("eformId", "7", "8");

        saveWholePage();

        assertThat(preference.getAppointmentScreenEForms())
                .extracting(EformLink::getAppointmentScreenEForm, EformLink::geteFormName)
                .containsExactly(tuple(7, "FAKE requisition"));
    }

    /** NULL, not an empty text: the day sheet shows its default schedule only for a group that is not there. */
    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void shouldForgetDxCodeAndGroup_whenTheyAreEmptiedOnTheWholePage(String emptied) throws Exception {
        preference.setDefaultDxCode("250");
        preference.setMyGroupNo("Group A");
        request.setParameter("dxCode", emptied);
        request.setParameter("mygroup_no", emptied);

        saveWholePage();

        assertThat(preference.getDefaultDxCode()).isNull();
        assertThat(preference.getMyGroupNo()).isNull();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldKeepDxCodeAndGroup_whenTheyAreNotEmptiedThere(boolean wholePage) throws Exception {
        preference.setDefaultDxCode("250");
        preference.setMyGroupNo("Group A");
        if (wholePage) {
            saveWholePage();
        } else {
            request.setParameter("dxCode", "");
            request.setParameter("mygroup_no", "");
            save();
        }

        assertThat(preference.getDefaultDxCode()).isEqualTo("250");
        assertThat(preference.getMyGroupNo()).isEqualTo("Group A");
        assertSaved();
    }

    /** No page sends these, so a save of something else must not reset them. */
    @Test
    void shouldKeepWhatNoFieldIsFor_whenSomethingElseIsSaved() throws Exception {
        QuickLink link = new QuickLink("FAKE link", "http://example.invalid/?ver=${demographicVer}");
        preference.getAppointmentScreenQuickLinks().add(link);
        preference.setNewTicklerWarningWindow("enabled");
        preference.setDefaultCaisiPmm("enabled");
        preference.setDefaultDoNotDeleteBilling(1);
        request.setParameter("mygroup_no", "Group B");

        saveWholePage();

        assertThat(preference.getAppointmentScreenQuickLinks()).containsExactly(link);
        assertThat(preference.getNewTicklerWarningWindow()).isEqualTo("enabled");
        assertThat(preference.getDefaultCaisiPmm()).isEqualTo("enabled");
        assertThat(preference.getDefaultDoNotDeleteBilling()).isOne();
    }

    @ParameterizedTest
    @CsvSource({"start_hour, 18, end_hour, 18, Start hour must be earlier", "start_hour, 9, end_hour, 24, valid numbers",
            "start_hour, -1, end_hour, 18, valid numbers", "start_hour, eight, end_hour, 18, valid numbers",
            "every_min, ten, dxCode, 250, valid numbers",
            "appointmentScreenFormsNameDisplayLength, -1, dxCode, 250, must be zero or greater",
            "appointmentScreenFormsNameDisplayLength, long, dxCode, 250, must be zero or greater",
            "dxCode, 05320, every_min, 10, at most 4 characters",
            "consultation_time_period_warning, 0, every_min, 10, Invalid consultation warning period"})
    void shouldStoreNothing_whenAValueBreaksItsRule(String field, String value, String other, String otherValue, String reason)
            throws Exception {
        request.setParameter(field, value);
        request.setParameter(other, otherValue);

        saveWholePage();

        assertRefused(reason);
    }

    @ParameterizedTest
    @CsvSource({"0, 1", "15, 15", "500, 120"})
    void shouldKeepThePeriod_withinWhatTheScheduleCanDraw(String sent, int stored) throws Exception {
        request.setParameter("every_min", sent);
        request.setParameter("start_hour", "7");
        request.setParameter("end_hour", " 20 ");
        request.setParameter("dxCode", " 0532 ");
        request.setParameter("appointmentScreenFormsNameDisplayLength", "0");

        save();

        assertThat(preference.getEveryMin()).isEqualTo(stored);
        assertThat(preference.getStartHour()).isEqualTo(7);
        assertThat(preference.getEndHour()).isEqualTo(20);
        assertThat(preference.getDefaultDxCode()).isEqualTo("0532");
        assertThat(preference.getAppointmentScreenLinkNameDisplayLength()).isZero();
    }

    @Test
    void shouldStoreARowWithTheDefaults_whenThereIsNone() throws Exception {
        when(preferences.findForUpdate(PROVIDER)).thenReturn(null);
        request.setParameter("mygroup_no", "Group B");

        save();

        ArgumentCaptor<ProviderPreference> added = ArgumentCaptor.forClass(ProviderPreference.class);
        verify(preferences).persist(added.capture());
        assertThat(added.getValue().getProviderNo()).isEqualTo(PROVIDER);
        assertThat(added.getValue().getMyGroupNo()).isEqualTo("Group B");
        assertThat(added.getValue().getStartHour()).isEqualTo(8);
    }

    /** Two windows of one provider: the second save waits, and then sees what the first has added. */
    @Test
    void shouldLockTheProvider_beforeItReadsWhatIsStored() throws Exception {
        request.setParameter("rxPhone", "6045550123");

        saveWholePage();

        InOrder order = inOrder(dao, preferences);
        order.verify(dao).lockProviderPreferences(PROVIDER);
        order.verify(dao).getProp(PROVIDER, "rxPhone");
        order.verify(preferences).findForUpdate(PROVIDER);
        assertThat(transactions.begun).isOne();
        assertThat(transactions.commits).isOne();
        assertThat(transactions.lastIsolationLevel).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @Test
    void shouldRememberTheStoredPreferences_forTheSchedule() throws Exception {
        request.setParameter("default_servicetype", "MFP");

        save();

        assertThat(request.getSession().getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE))
                .isInstanceOfSatisfying(ProviderPreference.class, remembered -> {
                    assertThat(remembered).isNotSameAs(preference);
                    assertThat(remembered.getDefaultServiceType()).isEqualTo("MFP");
                });
        assertThat(request.getSession().getAttribute("default_servicetype")).isEqualTo("MFP");
    }

    @Test
    void shouldStoreWhoseTicklersWarn_forAProviderThatExists() throws Exception {
        when(providers.providerExists("101")).thenReturn(true);
        request.setParameter("ticklerforproviderno", " 101 ");

        save();

        verify(dao).saveProp(PROVIDER, UserProperty.PROVIDER_FOR_TICKLER_WARNING, "101");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "null"})
    void shouldAskForNoProvider_whenNoneIsNamed(String none) throws Exception {
        request.setParameter("ticklerforproviderno", none);

        save();

        verifyNoInteractions(providers);
        assertNoSettingStored();
        assertSaved();
    }

    @Test
    void shouldStoreNothing_whenTheProviderForTicklersDoesNotExist() throws Exception {
        request.setParameter("ticklerforproviderno", "FAKE");

        saveWholePage();

        assertRefused("Invalid provider number. Please contact support with ID: ");
    }

    @Test
    void shouldRememberOnlyAClinic_thatThisLoginIsOffered() throws Exception {
        Site offered = new Site();
        offered.setName("Main");
        when(sites.getActiveSitesByProviderNo(PROVIDER)).thenReturn(List.of(offered));
        when(sites.getAllActiveSites()).thenReturn(List.of(offered));
        try (var clinic = mockStatic(IsPropertiesOn.class)) {
            clinic.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
            assertThat(siteAfter("Main")).isEqualTo("Main");
            assertThat(siteAfter("Elsewhere")).isNull();
            assertThat(siteAfter("none")).isNull();
            clinic.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);
            assertThat(siteAfter("Main")).isNull();
        }
    }

    private Object siteAfter(String chosen) throws Exception {
        request = newForm();
        request.getSession().setAttribute("site_selected", "before");
        request.setParameter("site", chosen);
        save();
        return request.getSession().getAttribute("site_selected");
    }

    @Test
    void shouldStoreNothing_whenTheClinicsCannotBeRead() throws Exception {
        when(sites.getActiveSitesByProviderNo(any())).thenThrow(new PersistenceException("FAKE database refusal"));
        when(sites.getAllActiveSites()).thenThrow(new PersistenceException("FAKE database refusal"));
        request.setParameter("site", "Main");
        try (var clinic = mockStatic(IsPropertiesOn.class)) {
            clinic.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
            save();
        }

        assertThat(response.getStatus()).isEqualTo(500);
        verifyNoInteractions(preferences);
        assertNoSettingStored();
    }

    @Test
    void shouldStoreNothing_whenTheProgramIsNotOffered() throws Exception {
        request.setParameter("case_program_id", "42");

        saveWholePage();

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(request.getSession().getAttribute("case_program_id")).isNull();
        verifyNoInteractions(preferences);
        assertNoSettingStored();
    }

    @Test
    void shouldRememberTheProgram_onceThePreferencesAreStored() throws Exception {
        request.setParameter("case_program_id", "0");

        save();

        assertThat(request.getSession().getAttribute("case_program_id")).isEqualTo("0");
        assertSaved();
    }
}
