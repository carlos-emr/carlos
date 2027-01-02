/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.provider.web;

import static io.github.carlos_emr.carlos.provider.web.ProviderPreferencePages.control;
import static io.github.carlos_emr.carlos.provider.web.ProviderPreferencePages.enter;
import static io.github.carlos_emr.carlos.provider.web.ProviderPreferencePages.entered;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.billings.ca.on.dto.UniqueServiceTypeRow;
import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** The settings that the Preferences page shows and stores with one Save, each under the name its readers ask for. */
@Tag("integration")
@Tag("provider")
@DisplayName("Settings on the Preferences page")
class ProviderPreferenceSettingsJspIntegrationTest {
    /** Names with characters that mean something in a page. */
    private static final String TEAM = "FAKE \"Team\" <B>";
    private static final String EFORM_GROUP = "FAKE 'group' & <i>";

    @TempDir
    static Path directory;
    private static ProviderPreferencePages pages;

    @BeforeAll
    static void openPages() throws Exception {
        pages = new ProviderPreferencePages(directory);
        when(pages.providers.getActiveTeams()).thenReturn(List.of("FAKE Team A", TEAM));
        when(pages.billingForms.getUniqueServiceTypes("A")).thenReturn(List.of(
                new UniqueServiceTypeRow("MFP", "FAKE Family practice"), new UniqueServiceTypeRow("PRI", "FAKE <b>Primary</b> care")));
        when(pages.eFormGroups.findActiveGroupCounts(null)).thenReturn(List.of(new EFormGroupDao.GroupCount(EFORM_GROUP, 2L)));
    }

    @AfterAll
    static void closePages() throws Exception {
        if (pages != null) {
            pages.close();
        }
    }

    @BeforeEach
    void startWithoutSettings() {
        pages.settings.clear();
        pages.preference.setDefaultServiceType(null);
    }

    /** A setting, one of its values, and what is stored for "none". */
    static Stream<Arguments> settings() {
        return Stream.of(
                arguments(UserProperty.STALE_NOTEDATE, "-6", "-12"),
                arguments(UserProperty.STALE_FORMAT, "yes", "no"),
                arguments(UserProperty.CPP_SINGLE_LINE, "yes", "no"),
                arguments("encounterWindowWidth", "1200", ""),
                arguments("encounterWindowHeight", "800", ""),
                arguments("encounterWindowMaximize", "yes", "no"),
                arguments("quickChartSize", "640", ""),
                arguments(UserProperty.RX_PAGE_SIZE, "PageSize.A6", ""),
                arguments(UserProperty.RX_DEFAULT_QUANTITY, "30", ""),
                arguments(UserProperty.RX_SHOW_PATIENT_DOB, "yes", "no"),
                arguments(UserProperty.DEFAULT_SEX, "F", ""),
                arguments(UserProperty.HC_TYPE, "US-NY", ""),
                arguments(UserProperty.CONSULTATION_TIME_PERIOD_WARNING, "3", ""),
                arguments(UserProperty.CONSULTATION_TEAM_WARNING, TEAM, ""),
                arguments(UserProperty.WORKLOAD_MANAGEMENT, "PRI", ""),
                arguments(UserProperty.CONSULTATION_REQ_PASTE_FMT, "multi", ""),
                arguments(UserProperty.EFORM_FAVOURITE_GROUP, EFORM_GROUP, ""),
                arguments(UserProperty.LAB_ACK_COMMENT, "yes", "no"),
                arguments(UserProperty.PATIENT_NAME_LENGTH, "12", ""),
                arguments(UserProperty.DISPLAY_DOCUMENT_AS, "Image", ""),
                arguments(UserProperty.EDOC_BROWSER_IN_DOCUMENT_REPORT, "yes", "no"),
                arguments(UserProperty.EDOC_BROWSER_IN_MASTER_FILE, "yes", "no"),
                arguments(UserProperty.DASHBOARD_SHARE, "yes", "no"),
                arguments(UserProperty.PREVENTION_SSO_WARNING, "true", "false"),
                arguments(UserProperty.PREVENTION_ISPA_WARNING, "true", "false"),
                arguments(UserProperty.PREVENTION_NON_ISPA_WARNING, "true", "false"),
                arguments("appointmentCardName", "FAKE Clinic", ""),
                arguments("appointmentCardPhone", "604-555-0123", ""),
                arguments("appointmentCardFax", "604-555-0124", ""),
                arguments("rxAddress", "100 \"FAKE\" <b>Street</b>", ""),
                arguments("rxCity", "FAKE 'North' & Co", ""),
                arguments("rxProvince", "BC", ""),
                arguments("rxPostal", "V0V 0V0", ""),
                arguments("rxPhone", "604-555-0125", ""),
                arguments("faxnumber", "604-555-0126", ""));
    }

    /** Stored values that no entry of the list has any more. */
    static Stream<Arguments> valuesWithoutAnEntry() {
        return Stream.of(
                arguments(UserProperty.CONSULTATION_TEAM_WARNING, "FAKE former team"),
                arguments(UserProperty.WORKLOAD_MANAGEMENT, "FAKE-OFF"),
                arguments(UserProperty.EFORM_FAVOURITE_GROUP, "FAKE renamed group"),
                arguments(UserProperty.HC_TYPE, "YK"));
    }

    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource({"settings", "valuesWithoutAnEntry"})
    void shouldShowAndKeepTheStoredValue_whenSomethingElseIsSaved(String setting, String value) throws Exception {
        pages.settings.put(setting, value);

        Document page = pages.open();
        assertThat(entered(page, setting)).isEqualTo(value);
        pages.save(page);

        assertThat(pages.settings).containsEntry(setting, value);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("settings")
    void shouldStoreTheValue_whenItIsEntered(String setting, String value) throws Exception {
        Document page = pages.open();
        enter(page, setting, value);
        pages.save(page);

        assertThat(pages.settings).containsEntry(setting, value);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("settings")
    void shouldForgetTheValue_whenItIsCleared(String setting, String value, String none) throws Exception {
        pages.settings.put(setting, value);

        Document page = pages.open();
        enter(page, setting, none);
        pages.save(page);

        assertThat(pages.settings).containsEntry(setting, none);
        assertThat(entered(pages.open(), setting)).isNotEqualTo(value);
    }

    @Test
    void shouldKeepTheDefaultBillingForm_whenItIsSwitchedOff() throws Exception {
        pages.preference.setDefaultServiceType("FAKE-OFF");

        pages.save(pages.open());

        assertThat(pages.preference.getDefaultServiceType()).isEqualTo("FAKE-OFF");
    }

    @Test
    @DisplayName("the chart shows the notes of one year in full when nothing is stored")
    void shouldShowTwelveMonths_withoutAStoredStaleDate() throws Exception {
        assertThat(entered(pages.open(), UserProperty.STALE_NOTEDATE)).isEqualTo("-12");

        // A row without a value is no choice either.
        pages.settings.put(UserProperty.STALE_NOTEDATE, null);
        assertThat(entered(pages.open(), UserProperty.STALE_NOTEDATE)).isEqualTo("-12");
    }

    @Test
    @DisplayName("a quantity stored under the name of earlier versions can be cleared")
    void shouldForgetTheQuantityOfTheFormerName_whenItIsCleared() throws Exception {
        pages.settings.put("rxDefaultQuantityProperty", "30");

        Document page = pages.open();
        assertThat(entered(page, UserProperty.RX_DEFAULT_QUANTITY)).isEqualTo("30");
        enter(page, UserProperty.RX_DEFAULT_QUANTITY, "");
        pages.save(page);

        assertThat(entered(pages.open(), UserProperty.RX_DEFAULT_QUANTITY)).isEmpty();
    }

    @Test
    void shouldSaveNothing_whenTheConsultationPeriodIsNoNumber() throws Exception {
        Document page = pages.open();
        enter(page, UserProperty.CONSULTATION_TIME_PERIOD_WARNING, "6 months");
        enter(page, UserProperty.PATIENT_NAME_LENGTH, "12");

        assertThat(pages.send(page).text()).contains("Failed to save your preferences")
                .contains("Invalid consultation warning period in months");
        assertThat(pages.settings).isEmpty();
    }

    @Test
    void shouldShowTheScheduleSettings_thatAreStored() throws Exception {
        pages.preference.setMyGroupNo("FAKE \"A\"");
        Document page = pages.open();
        assertThat(entered(page, "start_hour")).isEqualTo("8");
        assertThat(entered(page, "end_hour")).isEqualTo("18");
        assertThat(entered(page, "every_min")).isEqualTo("15");
        assertThat(entered(page, "mygroup_no")).isEqualTo("FAKE \"A\"");

        enter(page, "start_hour", "7");
        enter(page, "mygroup_no", "");
        pages.save(page);

        assertThat(entered(pages.open(), "start_hour")).isEqualTo("7");
        assertThat(entered(pages.open(), "mygroup_no")).isEmpty();
        pages.preference.setStartHour(8);
    }

    @Test
    void shouldGiveTheNumberOfTheRequest_whenTheProviderForTicklersDoesNotExist() throws Exception {
        pages.settings.put(UserProperty.PROVIDER_FOR_TICKLER_WARNING, "FAKE");

        assertThat(pages.send(pages.open()).text()).contains("Failed to save your preferences")
                .containsPattern("Please contact support with ID: \\S+ Please close this window");
    }

    @Test
    void shouldOfferTeamsAndBillingForms_byName() throws Exception {
        Document page = pages.open();

        assertThat(control(page, UserProperty.CONSULTATION_TEAM_WARNING).select("option").eachText())
                .containsExactly("None", "All teams", "FAKE Team A", TEAM);
        assertThat(control(page, UserProperty.WORKLOAD_MANAGEMENT).select("option").eachText())
                .containsExactly("None", "FAKE Family practice", "FAKE <b>Primary</b> care");
    }
}
