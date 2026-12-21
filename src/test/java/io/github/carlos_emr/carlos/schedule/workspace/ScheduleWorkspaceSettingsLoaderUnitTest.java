/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.SELF;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver.ScheduleWorkspacePreferences;

/**
 * The Schedule Workspace settings of one provider (#7452): the stored day sheet preference with
 * the entity's defaults when there is none (a GET never creates the row), hours and slot lengths
 * outside a usable range falling back to those defaults, the provider's user properties and the
 * clinic properties read with the legacy page's rules, and the appointment screen links copied
 * only from a stored preference.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleWorkspaceSettingsLoader")
class ScheduleWorkspaceSettingsLoaderUnitTest {

    private ProviderPreferenceDao preferenceDao;
    private UserPropertyDAO userPropertyDao;
    private ScheduleWorkspacePreferenceResolver resolver;
    private Properties properties;
    private final Map<String, String> user = new HashMap<>();

    @BeforeEach
    void setUp() {
        preferenceDao = mock(ProviderPreferenceDao.class);
        userPropertyDao = mock(UserPropertyDAO.class);
        resolver = mock(ScheduleWorkspacePreferenceResolver.class);
        properties = new Properties();
        when(userPropertyDao.getProviderPropertiesByNames(eq(SELF), any())).thenReturn(user);
        when(resolver.resolve(SELF)).thenReturn(new ScheduleWorkspacePreferences(true, true, false));
    }

    private ScheduleWorkspaceSettings load() {
        return load(false);
    }

    private ScheduleWorkspaceSettings load(boolean multisites) {
        return new ScheduleWorkspaceSettingsLoader(preferenceDao, userPropertyDao, resolver, properties, multisites)
                .load(SELF);
    }

    private ProviderPreference stored(Integer start, Integer end, Integer every) {
        ProviderPreference preference = new ProviderPreference();
        preference.setStartHour(start);
        preference.setEndHour(end);
        preference.setEveryMin(every);
        when(preferenceDao.find(SELF)).thenReturn(preference);
        return preference;
    }

    @Nested
    @DisplayName("without a stored preference")
    class Defaults {

        @Test
        @DisplayName("the entity's defaults and the clinic defaults apply, with no screen links")
        void shouldUseDefaults_whenNoPreferenceStored() {
            ScheduleWorkspaceSettings settings = load();

            assertThat(settings.startHour()).isEqualTo(8);
            assertThat(settings.endHour()).isEqualTo(18);
            assertThat(settings.everyMin()).isEqualTo(15);
            assertThat(settings.myGroupNo()).isEqualTo(ScheduleWorkspaceSettings.DEFAULT_GROUP);
            assertThat(settings.patientNameLength()).isZero();
            assertThat(settings.longNameLength()).isEqualTo(11);
            assertThat(settings.weekendsInWeekView()).isTrue();
            assertThat(settings.showReasonDefault()).isFalse();
            assertThat(settings.toggleReasonByProvider()).isTrue();
            assertThat(settings.receptionistAltView()).isFalse();
            assertThat(settings.showTypeWithReason()).isFalse();
            assertThat(settings.showShortLetters()).isFalse();
            assertThat(settings.showAlertBadge()).isFalse();
            assertThat(settings.showNotesBadge()).isFalse();
            assertThat(settings.showEncounterLink()).isTrue();
            assertThat(settings.displayTimeline()).isTrue();
            assertThat(settings.daySheetButton()).isFalse();
            assertThat(settings.eformInAppointment()).isFalse();
            assertThat(settings.doctorColour()).isFalse();
            assertThat(settings.multisites()).isFalse();
            assertThat(settings.billRegion()).isEmpty();
            assertThat(settings.billingDefaultView()).isEmpty();
            assertThat(settings.refreshSeconds()).isZero();
            assertThat(settings.confirmRiskyDrag()).isTrue();
            assertThat(settings.screenLinks()).isEqualTo(ScheduleWorkspaceSettings.ScreenLinks.NONE);
        }

        @Test
        @DisplayName("no user properties at all reads as none set")
        void shouldUseDefaults_whenUserPropertiesNull() {
            when(userPropertyDao.getProviderPropertiesByNames(eq(SELF), any())).thenReturn(null);

            ScheduleWorkspaceSettings settings = load();

            assertThat(settings.weekendsInWeekView()).isTrue();
            assertThat(settings.showEncounterLink()).isTrue();
            assertThat(settings.patientNameLength()).isZero();
        }

        @Test
        @DisplayName("the risky-drag confirmation comes from the provider's resolved preference")
        void shouldTakeConfirmRiskyDrag_fromResolver() {
            when(resolver.resolve(SELF)).thenReturn(new ScheduleWorkspacePreferences(true, false, true));

            assertThat(load().confirmRiskyDrag()).isFalse();
        }

        @Test
        @DisplayName("the clinic's multisite flag is passed through")
        void shouldReportMultisites_whenClinicMultisite() {
            assertThat(load(true).multisites()).isTrue();
        }

        @Test
        @DisplayName("the provider's user properties are asked for in one query")
        void shouldReadUserProperties_inOneQuery() {
            load();

            verify(userPropertyDao).getProviderPropertiesByNames(SELF, List.of(UserProperty.PATIENT_NAME_LENGTH,
                    UserProperty.SCHEDULE_WEEK_VIEW_WEEKENDS, UserProperty.HIDE_OLD_ECHART_LINK_IN_APPT,
                    UserProperty.SCHEDULE_NAVIGATION_MODE, UserProperty.ENCOUNTER_OPEN_IN_TAB));
            verify(preferenceDao, never()).persist(any());
            verify(preferenceDao, never()).merge(any());
        }
    }

    @Nested
    @DisplayName("hours and slot length")
    class Hours {

        @ParameterizedTest(name = "start {0}, end {1}, every {2} -> {3}-{4} every {5}")
        @CsvSource(nullValues = "null", value = {
                "7,23,10,7,23,10",
                "0,0,1,0,0,1",
                "9,17,120,9,17,120",
                "-1,17,15,8,17,15",
                "24,23,15,8,23,15",
                "9,24,15,9,18,15",
                "null,null,null,8,18,15",
                "9,17,0,9,17,15",
                "9,17,121,9,17,15",
                "9,17,-5,9,17,15",
                "17,9,15,8,18,15",
                "20,null,15,8,18,15"})
        @DisplayName("out-of-range or inverted values fall back to the defaults")
        void shouldFallBack_forOutOfRangeValues(Integer start, Integer end, Integer every, int expectedStart,
                                                int expectedEnd, int expectedEvery) {
            stored(start, end, every);

            ScheduleWorkspaceSettings settings = load();

            assertThat(settings.startHour()).isEqualTo(expectedStart);
            assertThat(settings.endHour()).isEqualTo(expectedEnd);
            assertThat(settings.everyMin()).isEqualTo(expectedEvery);
        }

        @Test
        @DisplayName("a stored group is kept and a blank one is the default")
        void shouldUseStoredGroup_whenNotBlank() {
            stored(8, 18, 15).setMyGroupNo("FAKE Group");
            assertThat(load().myGroupNo()).isEqualTo("FAKE Group");

            stored(8, 18, 15).setMyGroupNo("  ");
            assertThat(load().myGroupNo()).isEqualTo(ScheduleWorkspaceSettings.DEFAULT_GROUP);
        }

        @Test
        @DisplayName("the saved group alone is read as the full load reads it, the default when none is stored")
        void shouldReadSavedGroupAlone_asLoadReadsIt() {
            ScheduleWorkspaceSettingsLoader loader =
                    new ScheduleWorkspaceSettingsLoader(preferenceDao, userPropertyDao, resolver, properties, false);
            assertThat(loader.savedGroup(SELF)).isEqualTo(ScheduleWorkspaceSettings.DEFAULT_GROUP);

            ProviderPreference preference = stored(8, 18, 15);
            preference.setMyGroupNo("FAKE Group");
            assertThat(loader.savedGroup(SELF)).isEqualTo("FAKE Group");

            preference.setMyGroupNo("  ");
            assertThat(loader.savedGroup(SELF)).isEqualTo(ScheduleWorkspaceSettings.DEFAULT_GROUP);
            verifyNoInteractions(userPropertyDao, resolver);
        }
    }

    @Nested
    @DisplayName("user properties")
    class UserProperties {

        @ParameterizedTest(name = "[{0}] -> {1}")
        @CsvSource(nullValues = "null", value = {"null,true", "'',true", "true,true", "TRUE,true", "false,false",
                "' false ',false", "no,false"})
        @DisplayName("weekends show in the week view unless the provider turned them off")
        void shouldShowWeekends_unlessTurnedOff(String stored, boolean expected) {
            if (stored != null) {
                user.put(UserProperty.SCHEDULE_WEEK_VIEW_WEEKENDS, stored);
            }

            assertThat(load().weekendsInWeekView()).isEqualTo(expected);
        }

        @ParameterizedTest(name = "[{0}] -> {1}")
        @CsvSource({"20,20", "' 7 ',7", "-3,0", "FAKE,0", "'',0"})
        @DisplayName("the patient name length is a positive number, else no limit")
        void shouldReadNameLength_asPositiveNumber(String stored, int expected) {
            user.put(UserProperty.PATIENT_NAME_LENGTH, stored);

            assertThat(load().patientNameLength()).isEqualTo(expected);
        }

        @ParameterizedTest(name = "[{0}] -> {1}")
        @CsvSource({"Y,false", "N,true", "y,true"})
        @DisplayName("only Y hides the encounter link")
        void shouldHideEncounterLink_onlyForY(String stored, boolean expected) {
            user.put(UserProperty.HIDE_OLD_ECHART_LINK_IN_APPT, stored);

            assertThat(load().showEncounterLink()).isEqualTo(expected);
        }
    }

    @Nested
    @DisplayName("clinic properties")
    class ClinicProperties {

        @Test
        @DisplayName("each property is read with the legacy page's rule")
        void shouldReadClinicProperties_withLegacyRules() {
            properties.setProperty("APPT_SHOW_FULL_NAME", "TRUE");
            properties.setProperty("SHOW_APPT_REASON", "yes");
            properties.setProperty("TOGGLE_REASON_BY_PROVIDER", "no");
            properties.setProperty("receptionist_alt_view", " yes ");
            properties.setProperty("SHOW_APPT_TYPE_WITH_REASON", "YES");
            properties.setProperty("APPT_SHOW_SHORT_LETTERS", "True");
            properties.setProperty("displayAlertsOnScheduleScreen", "true");
            properties.setProperty("displayNotesOnScheduleScreen", "true");
            properties.setProperty("display_timeline", "false");
            properties.setProperty("view.appointmentdaysheetbutton", "On");
            properties.setProperty("eform_in_appointment", "yes");
            properties.setProperty("ENABLE_APPT_DOC_COLOR", "yes");
            properties.setProperty("billregion", " bc ");
            properties.setProperty("default_view", "FAKE-view");
            properties.setProperty("refresh.appointmentprovideradminday.jsp", "120");

            ScheduleWorkspaceSettings settings = load();

            assertThat(settings.longNameLength()).isEqualTo(25);
            assertThat(settings.showReasonDefault()).isTrue();
            assertThat(settings.toggleReasonByProvider()).isFalse();
            assertThat(settings.receptionistAltView()).isTrue();
            assertThat(settings.showTypeWithReason()).isTrue();
            assertThat(settings.showShortLetters()).isTrue();
            assertThat(settings.showAlertBadge()).isTrue();
            assertThat(settings.showNotesBadge()).isTrue();
            assertThat(settings.displayTimeline()).isFalse();
            assertThat(settings.daySheetButton()).isTrue();
            assertThat(settings.eformInAppointment()).isTrue();
            assertThat(settings.doctorColour()).isTrue();
            assertThat(settings.billRegion()).isEqualTo("BC");
            assertThat(settings.billingDefaultView()).isEqualTo("FAKE-view");
            assertThat(settings.refreshSeconds()).isEqualTo(120);
        }

        @ParameterizedTest(name = "[{0}] -> {1}")
        @CsvSource({"-30,0", "FAKE,0", "0,0", "' 45 ',45"})
        @DisplayName("an invalid or negative refresh interval means no refresh")
        void shouldNotRefresh_forInvalidInterval(String stored, int expected) {
            properties.setProperty("refresh.appointmentprovideradminday.jsp", stored);

            assertThat(load().refreshSeconds()).isEqualTo(expected);
        }

        @ParameterizedTest(name = "[{0}] -> {1}")
        @CsvSource({"true,true", "yes,true", "on,true", "ON,true", "1,false", "no,false", "'',false"})
        @DisplayName("the day sheet button is shown for true, yes or on")
        void shouldShowDaySheetButton_forActiveValues(String stored, boolean expected) {
            properties.setProperty("view.appointmentdaysheetbutton", stored);

            assertThat(load().daySheetButton()).isEqualTo(expected);
        }

        @Test
        @DisplayName("TOGGLE_REASON_BY_PROVIDER is on unless set to something other than yes")
        void shouldToggleReasonByProvider_unlessSetOtherwise() {
            properties.setProperty("TOGGLE_REASON_BY_PROVIDER", " yes ");
            assertThat(load().toggleReasonByProvider()).isTrue();

            properties.setProperty("TOGGLE_REASON_BY_PROVIDER", "YES");
            assertThat(load().toggleReasonByProvider()).isFalse();
        }
    }

    @Nested
    @DisplayName("appointment screen links")
    class ScreenLinks {

        @Test
        @DisplayName("forms are sorted and blanks dropped; eForms and quick links are copied")
        void shouldCopyScreenLinks_fromStoredPreference() {
            ProviderPreference preference = stored(8, 18, 15);
            preference.getAppointmentScreenForms().addAll(List.of("FAKE Zeta", " ", "FAKE Alpha"));
            preference.getAppointmentScreenEForms().add(new ProviderPreference.EformLink(12, null));
            preference.getAppointmentScreenQuickLinks().add(new ProviderPreference.QuickLink(null,
                    "https://fake.example.invalid/"));
            preference.getAppointmentScreenQuickLinks().add(new ProviderPreference.QuickLink("FAKE No Url", null));
            preference.setAppointmentScreenLinkNameDisplayLength(6);

            ScheduleWorkspaceSettings.ScreenLinks links = load().screenLinks();

            assertThat(links.forms()).containsExactly("FAKE Alpha", "FAKE Zeta");
            assertThat(links.eforms()).containsExactly(new ScheduleWorkspaceSettings.ScreenEForm(12, ""));
            assertThat(links.quickLinks()).containsExactly(
                    new ScheduleWorkspaceSettings.ScreenQuickLink("", "https://fake.example.invalid/"));
            assertThat(links.nameLength()).isEqualTo(6);
        }

        @Test
        @DisplayName("a name length below one is read as one")
        void shouldUseOne_forNonPositiveNameLength() {
            stored(8, 18, 15).setAppointmentScreenLinkNameDisplayLength(0);

            assertThat(load().screenLinks().nameLength()).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("navigation mode and resource address")
    class NavigationAndResources {

        @ParameterizedTest(name = "saved {0}, encounter tab {1} -> {2}")
        @CsvSource(nullValues = "null", value = {
                "tab, null, tab",
                "focused, null, focused",
                "popup, yes, popup",
                "junk, yes, popup",
                "null, yes, tab",
                "null, YES, tab",
                "null, no, focused",
                "null, null, focused"})
        @DisplayName("the navigation mode is resolved as the legacy schedule resolves it")
        void shouldResolveNavigationMode_asTheLegacyScheduleDoes(String saved, String encounterTab, String expected) {
            user.put(UserProperty.SCHEDULE_NAVIGATION_MODE, saved);
            user.put(UserProperty.ENCOUNTER_OPEN_IN_TAB, encounterTab);

            assertThat(load().navigationMode()).isEqualTo(expected);
        }

        @Test
        @DisplayName("the resource address is the clinic property when none is stored")
        void shouldUseClinicResourceAddress_whenNoPropertyIsStored() {
            properties.setProperty("resource_base_url", " https://fake-resources.example/ ");

            assertThat(load().resourceBaseUrl()).isEqualTo("https://fake-resources.example/");
        }

        @Test
        @DisplayName("a stored resource_baseurl replaces the clinic property, even when empty")
        void shouldUseStoredResourceAddress_whenOneIsStored() {
            properties.setProperty("resource_base_url", "https://fake-resources.example/");
            UserProperty stored = new UserProperty();
            stored.setName(ScheduleWorkspaceSettingsLoader.RESOURCE_BASE_URL_PROPERTY);
            stored.setValue("https://fake-clinic.example/help");
            when(userPropertyDao.getProp(ScheduleWorkspaceSettingsLoader.RESOURCE_BASE_URL_PROPERTY)).thenReturn(stored);

            assertThat(load().resourceBaseUrl()).isEqualTo("https://fake-clinic.example/help");

            stored.setValue(null);
            assertThat(load().resourceBaseUrl()).isEmpty();
        }

        @Test
        @DisplayName("no resource address at all is blank")
        void shouldReturnBlankResourceAddress_whenNoneIsConfigured() {
            assertThat(load().resourceBaseUrl()).isEmpty();
        }
    }
}
