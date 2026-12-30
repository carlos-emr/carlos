/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.CONTEXT;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.OTHER;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.SELF;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.TODAY;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.loggedIn;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.settings;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import com.fasterxml.jackson.core.type.TypeReference;

import io.github.carlos_emr.carlos.appt.status.service.impl.AppointmentStatusMgrImpl;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleAppointmentComposer.CellContext;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleAppointmentComposer.CellRights;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleDayDataLoader.ScheduleDayData;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleDayDataLoader.TicklerKey;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.AppointmentEventDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.BadgeDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.LinkDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.TooltipLineDto;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * An appointment cell of the Schedule Workspace (#7452). A patient the caller may not read becomes
 * a restricted block with its column and times only: no name, reason, notes, status, hover line,
 * marker or link. A readable cell carries the legacy name, hover lines, markers and links, each
 * shown under the same privilege and clinic setting as the legacy day page, and the week view
 * leaves out the encounter, billing and Rx links.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleAppointmentComposer")
class ScheduleAppointmentComposerUnitTest {

    private static final int PATIENT = 4242;
    private static final CellRights ALL_RIGHTS = new CellRights(true, true, true, true, true);
    private static final CellRights NO_RIGHTS = new CellRights(false, false, false, false, false);

    private final ScheduleAppointmentComposer composer = new ScheduleAppointmentComposer();
    private final LoggedInInfo info = loggedIn(SELF);
    private MockedStatic<AppointmentStatusMgrImpl> statuses;

    @BeforeEach
    void setUp() {
        List<AppointmentStatus> rows = List.of(status("t", "FAKE To Do", "#FDFEC7", "starbill.gif", "TD", "255"),
                status("H", "FAKE Here", "#00ee00", "here.gif", null, null),
                status("C", "FAKE Cancelled", "#999999", "cancel.gif", null, null),
                status("N", "FAKE No Show", "#cccccc", "noshow.gif", null, null),
                status("B", "FAKE Billed", "#3ea4e1", "billed.gif", null, null));
        statuses = mockStatic(AppointmentStatusMgrImpl.class);
        statuses.when(AppointmentStatusMgrImpl::getCachedActiveStatuses).thenReturn(rows);
        statuses.when(AppointmentStatusMgrImpl::getCachedAllStatuses).thenReturn(rows);
    }

    @AfterEach
    void tearDown() {
        statuses.close();
    }

    private static AppointmentStatus status(String code, String description, String colour, String icon,
                                            String shortLetters, String shortColour) {
        AppointmentStatus status = new AppointmentStatus();
        status.setStatus(code);
        status.setDescription(description);
        status.setColor(colour);
        status.setIcon(icon);
        status.setActive(1);
        status.setShortLetters(shortLetters);
        status.setShortLetterColour(shortColour);
        return status;
    }

    private static Appointment appointment(int demographicNo, String status) {
        Appointment appointment = new Appointment();
        appointment.setId(77);
        appointment.setProviderNo(OTHER);
        appointment.setAppointmentDate(ScheduleWallClock.date(TODAY));
        appointment.setStartTime(ScheduleWallClock.time(LocalTime.of(9, 0)));
        appointment.setEndTime(ScheduleWallClock.time(LocalTime.of(9, 14)));
        appointment.setDemographicNo(demographicNo);
        appointment.setStatus(status);
        appointment.setName("FAKE-Booking, Name");
        appointment.setReason("FAKE cough");
        appointment.setNotes("FAKE booking note");
        appointment.setType("FAKE Phone");
        appointment.setLocation("FAKE Clinic");
        return appointment;
    }

    private static Demographic patient() {
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(PATIENT);
        demographic.setLastName("fake patient");
        demographic.setFirstName("FAKE ALEX");
        demographic.setAlias("fake al");
        demographic.setPronoun("they/them");
        demographic.setYearOfBirth("1980");
        demographic.setMonthOfBirth("12");
        demographic.setDateOfBirth("21");
        demographic.setVer("##");
        demographic.setRosterStatus("FS");
        demographic.setProviderNo(SELF);
        demographic.setHin("9999999999");
        return demographic;
    }

    private static DemographicCust custom() {
        DemographicCust custom = new DemographicCust();
        custom.setId(PATIENT);
        custom.setAlert("FAKE alert text");
        custom.setNotes("<unotes>FAKE patient note</unotes>");
        return custom;
    }

    /** Every patient source filled for {@link #PATIENT}. */
    private static ScheduleDayData fullData() {
        return new ScheduleDayData(Map.of(PATIENT, patient()), Map.of(PATIENT, custom()),
                Map.of(new TicklerKey(PATIENT, TODAY), List.of("FAKE tickler one", "FAKE tickler two")),
                Map.of(PATIENT, "[flu=FAKE flu shot due]\n[covid=FAKE booster due]"), Map.of(SELF, "#123456"),
                List.of());
    }

    private static ScheduleDayData noData() {
        return new ScheduleDayData(Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), List.of());
    }

    private CellContext context(ScheduleWorkspaceMode mode, ScheduleWorkspaceSettings settings, CellRights rights,
                                ScheduleSiteScope sites, Map<Integer, String> reasonLabels, ScheduleDayData data) {
        ScheduleWorkspaceRequest request = ScheduleWorkspaceFixtures.range(info, mode, TODAY, mode.maxDays());
        return new CellContext(CONTEXT, info, request, settings, sites, TODAY, ScheduleMessages.of(Locale.ENGLISH),
                rights, reasonLabels, data, 0, "/rx/choosePatient");
    }

    private CellContext dayContext(ScheduleWorkspaceSettings settings, CellRights rights, ScheduleDayData data) {
        return context(ScheduleWorkspaceMode.DAY, settings, rights, ScheduleSiteScope.SINGLE_SITE, Map.of(), data);
    }

    private static List<String> kinds(List<LinkDto> links) {
        return links.stream().map(LinkDto::kind).toList();
    }

    private static LinkDto link(AppointmentEventDto event, String kind) {
        return event.links().stream().filter(link -> link.kind().equals(kind)).findFirst()
                .orElseThrow(() -> new AssertionError("no " + kind + " link"));
    }

    @Nested
    @DisplayName("a patient the caller may not read")
    class Restricted {

        @Test
        @DisplayName("sends the column and times only, so the slot reads as taken without saying by whom")
        void shouldSendOnlyColumnAndTimes_forRestrictedPatient() throws Exception {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), true,
                    dayContext(settings().badges().eformInAppointment().doctorColour().multisites().build(),
                            ALL_RIGHTS, fullData()));

            assertThat(event.id()).isEqualTo("77");
            assertThat(event.resourceId()).isEqualTo(OTHER);
            assertThat(event.start()).isEqualTo("2026-12-21T09:00:00");
            assertThat(event.end()).isEqualTo("2026-12-21T09:15:00");
            assertThat(event.restricted()).isTrue();
            assertThat(event.editable()).isFalse();
            assertThat(event.valid()).isTrue();
            assertThat(event.name()).isNull();
            assertThat(event.reason()).isNull();
            assertThat(event.notes()).isNull();
            assertThat(event.type()).isNull();
            assertThat(event.status()).isNull();
            assertThat(event.demographicNo()).isNull();
            assertThat(event.appointmentNo()).isNull();
            assertThat(event.age()).isNull();
            assertThat(event.tooltip()).isNull();
            assertThat(event.badges()).isNull();
            assertThat(event.links()).isNull();
            assertThat(event.site()).isNull();
            assertThat(event.doctorColour()).isNull();
            assertThat(event.birthday()).isNull();
        }

        @Test
        @DisplayName("its JSON holds only the id, column, times and flags, and no patient or booking text")
        void shouldWriteNoPatientText_forRestrictedPatient() throws Exception {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), true,
                    dayContext(settings().build(), ALL_RIGHTS, fullData()));

            String json = ScheduleWorkspaceFixtures.mapper().writeValueAsString(event);
            Map<String, Object> fields = ScheduleWorkspaceFixtures.mapper().readValue(json, new TypeReference<>() {
            });

            assertThat(fields).containsOnlyKeys("id", "resourceId", "start", "end", "restricted", "editable", "valid");
            assertThat(json).doesNotContain("FAKE").doesNotContain(String.valueOf(PATIENT));
        }

        @Test
        @DisplayName("is built without reading the status table")
        void shouldNotReadStatuses_forRestrictedPatient() {
            composer.compose(appointment(PATIENT, "t"), true, dayContext(settings().build(), ALL_RIGHTS, noData()));

            statuses.verifyNoInteractions();
        }
    }

    @Nested
    @DisplayName("a readable patient")
    class Readable {

        @Test
        @DisplayName("the age is the patient's age on the page's today, not on the server's clock")
        void shouldGiveAge_asOfPageToday() {
            // Turns ten the day after the fixture's today: still nine on the page, whatever day it runs.
            Demographic turningTen = patient();
            turningTen.setYearOfBirth("2016");
            turningTen.setMonthOfBirth("12");
            turningTen.setDateOfBirth("22");
            ScheduleDayData data = new ScheduleDayData(Map.of(PATIENT, turningTen), Map.of(), Map.of(), Map.of(),
                    Map.of(), List.of());

            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                    dayContext(settings().build(), ALL_RIGHTS, data));

            assertThat(event.age()).startsWith("9");
            assertThat(event.birthday()).isFalse();
        }

        @Test
        @DisplayName("is named last, first (alias); pronoun, with age, birthday and editable times")
        void shouldNamePatient_asLegacyCell() {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                    dayContext(settings().build(), ALL_RIGHTS, fullData()));

            assertThat(event.restricted()).isFalse();
            assertThat(event.name()).isEqualTo("Fake Patient, Fake Alex (Fake Al); they/them");
            assertThat(event.age()).isNotBlank();
            assertThat(event.birthday()).isTrue();
            assertThat(event.editable()).isTrue();
            assertThat(event.appointmentNo()).isEqualTo(77);
            assertThat(event.demographicNo()).isEqualTo(PATIENT);
            assertThat(event.editVersion()).isNotBlank();
            assertThat(event.cancelled()).isFalse();
            assertThat(event.billed()).isFalse();
        }

        @Test
        @DisplayName("takes its status name, colour, icon and next status from the status table")
        void shouldDescribeStatus_fromStatusTable() {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                    dayContext(settings().build(), ALL_RIGHTS, fullData()));

            assertThat(event.status()).isEqualTo("t");
            assertThat(event.nextStatus()).isEqualTo("H");
            assertThat(event.statusTitle()).isEqualTo("FAKE To Do");
            assertThat(event.statusIcon()).isEqualTo("/images/starbill.gif");
            assertThat(event.background()).isEqualTo("#FDFEC7");
            assertThat(event.shortLetters()).isNull();
            assertThat(event.shortLetterColour()).isNull();
        }

        @Test
        @DisplayName("shows the status's short letters and their colour when the clinic does")
        void shouldShowShortLetters_whenConfigured() {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                    dayContext(settings().showShortLetters().build(), ALL_RIGHTS, fullData()));

            assertThat(event.shortLetters()).isEqualTo("TD");
            // The stored decimal 255 is blue: #0000FF, not the unpadded #FF the legacy helper gives.
            assertThat(event.shortLetterColour()).isEqualTo("#0000FF");
        }

        @ParameterizedTest(name = "[{0}] -> {1}")
        @CsvSource(nullValues = "null", value = {"#FF,#0000FF", "#ABC,#000ABC", "#FF0000,#FF0000",
                "#ffff0000,#FF0000", "#0,#000000", "null,#FFFFFF", "'',#FFFFFF", "FF0000,#FFFFFF",
                "#GG,#FFFFFF", "#123456789,#FFFFFF"})
        @DisplayName("turns the legacy helper's unpadded hex into a #RRGGBB colour, white when there is none")
        void shouldPadLetterColour_toSixDigits(String stored, String css) {
            assertThat(ScheduleAppointmentComposer.letterColour(stored)).isEqualTo(css);
        }

        @Test
        @DisplayName("cuts the cell's name to the view's limit and keeps it whole in the tooltip")
        void shouldCutCellName_toLimitAndKeepTooltipWhole() {
            ScheduleWorkspaceSettings settings = settings().build();
            ScheduleWorkspaceRequest request = ScheduleWorkspaceFixtures.range(info, ScheduleWorkspaceMode.DAY, TODAY, 1);
            CellContext limited = new CellContext(CONTEXT, info, request, settings, ScheduleSiteScope.SINGLE_SITE, TODAY,
                    ScheduleMessages.of(Locale.ENGLISH), ALL_RIGHTS, Map.of(), fullData(), 11, "/rx/choosePatient");

            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false, limited);

            assertThat(event.name()).isEqualTo("Fake Patien");
            assertThat(event.tooltip().get(0).text()).startsWith("Fake Patient, Fake Alex (Fake Al); they/them - ");
        }

        @ParameterizedTest(name = "own {0}, clinic {1} -> {2}")
        @CsvSource({"0,11,11", "0,25,25", "5,11,5", "5,25,5", "40,11,40", "0,0,1", "-3,11,11"})
        @DisplayName("the provider's own limit wins; otherwise the clinic's long length")
        void shouldPickNameLength_asLegacyDaySheet(int own, int clinic, int expected) {
            assertThat(ScheduleAppointmentComposer.nameLength(settings().nameLengths(own, clinic).build()))
                    .isEqualTo(expected);
        }

        @Test
        @DisplayName("lists the hover lines in the legacy order")
        void shouldOrderTooltipLines_asLegacyPage() {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                    dayContext(settings().build(), ALL_RIGHTS, fullData()));

            assertThat(event.tooltip()).extracting(TooltipLineDto::kind).containsExactly("name", "time", "type",
                    "reason", "notes", "tickler", "alert", "patientNotes", "prevention");
            assertThat(event.tooltip().get(0).text()).startsWith("Fake Patient, Fake Alex (Fake Al); they/them - ");
            assertThat(event.tooltip()).contains(new TooltipLineDto("time", "9:00-9:14"),
                    new TooltipLineDto("tickler", "FAKE tickler one\nFAKE tickler two"),
                    new TooltipLineDto("patientNotes", "FAKE patient note"),
                    new TooltipLineDto("prevention", "FAKE flu shot due\nFAKE booster due"));
        }

        @Test
        @DisplayName("marks ticklers, alerts, notes, version, roster and preventions when shown")
        void shouldAddBadges_whenSourcesPresent() {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                    dayContext(settings().badges().build(), ALL_RIGHTS, fullData()));

            assertThat(event.badges()).extracting(BadgeDto::kind).containsExactly("tickler", "alert", "notes",
                    "version", "feeForService", "prevention");
            assertThat(event.badges()).extracting(BadgeDto::text).containsExactly("!", "A", "N", "*", "$", "");
        }

        @Test
        @DisplayName("leaves out the version and roster markers without the doctor link right")
        void shouldOmitDoctorBadges_withoutDoctorLink() {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                    dayContext(settings().doctorColour().build(), NO_RIGHTS, fullData()));

            assertThat(event.badges()).extracting(BadgeDto::kind).containsExactly("tickler", "prevention");
            assertThat(event.doctorColour()).isNull();
        }

        @Test
        @DisplayName("marks a not-rostered patient with #")
        void shouldMarkNotRostered_forNrRoster() {
            Demographic demographic = patient();
            demographic.setRosterStatus("NR");
            demographic.setVer("FAKE");
            ScheduleDayData data = new ScheduleDayData(Map.of(PATIENT, demographic), Map.of(), Map.of(), Map.of(),
                    Map.of(), List.of());

            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                    dayContext(settings().build(), ALL_RIGHTS, data));

            assertThat(event.badges()).extracting(BadgeDto::kind, BadgeDto::text)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple("notRostered", "#"));
        }

        @ParameterizedTest(name = "{0} gives {1}")
        @CsvSource({"fs, feeForService, $", "Fs, feeForService, $", "PL, notRostered, #", "pl, notRostered, #",
                "nr, notRostered, #"})
        @DisplayName("reads the roster status without case, as the legacy day sheet does")
        void shouldMarkRosterStatus_withoutCase(String roster, String kind, String text) {
            Demographic demographic = patient();
            demographic.setRosterStatus(roster);
            demographic.setVer("FAKE");
            ScheduleDayData data = new ScheduleDayData(Map.of(PATIENT, demographic), Map.of(), Map.of(), Map.of(),
                    Map.of(), List.of());

            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                    dayContext(settings().build(), ALL_RIGHTS, data));

            assertThat(event.badges()).extracting(BadgeDto::kind, BadgeDto::text)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple(kind, text));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"RO", "TE", "", "FSX"})
        @DisplayName("gives no roster marker for any other roster status")
        void shouldOmitRosterMarker_forOtherRosterStatus(String roster) {
            Demographic demographic = patient();
            demographic.setRosterStatus(roster);
            demographic.setVer("FAKE");
            ScheduleDayData data = new ScheduleDayData(Map.of(PATIENT, demographic), Map.of(), Map.of(), Map.of(),
                    Map.of(), List.of());

            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                    dayContext(settings().build(), ALL_RIGHTS, data));

            assertThat(event.badges()).isEmpty();
        }

        @Test
        @DisplayName("shows the MRP colour when the clinic does and the caller has the doctor link right")
        void shouldShowDoctorColour_whenConfiguredAndAllowed() {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                    dayContext(settings().doctorColour().build(), ALL_RIGHTS, fullData()));

            assertThat(event.doctorColour()).isEqualTo("#123456");
        }

        @Test
        @DisplayName("prefixes the reason with its code label and, when configured, the type")
        void shouldPrefixReason_withCodeLabelAndType() {
            Appointment appointment = appointment(PATIENT, "t");
            appointment.setReasonCode(3);
            Map<Integer, String> labels = Map.of(3, "FAKE Follow-up");

            AppointmentEventDto plain = composer.compose(appointment, false, context(ScheduleWorkspaceMode.DAY,
                    settings().build(), ALL_RIGHTS, ScheduleSiteScope.SINGLE_SITE, labels, fullData()));
            AppointmentEventDto typed = composer.compose(appointment, false, context(ScheduleWorkspaceMode.DAY,
                    settings().showTypeWithReason().build(), ALL_RIGHTS, ScheduleSiteScope.SINGLE_SITE, labels,
                    fullData()));

            assertThat(plain.reason()).isEqualTo("FAKE Follow-up FAKE cough");
            assertThat(typed.reason()).isEqualTo("FAKE Phone : FAKE Follow-up FAKE cough");
        }

        @Test
        @DisplayName("names its site and the site colour only in a multisite clinic")
        void shouldNameSite_onlyWhenMultisite() {
            ScheduleSiteScope sites = new ScheduleSiteScope(true, List.of("FAKE Clinic"), null,
                    Map.of("FAKE Clinic", "#00ff00"), Map.of(), List.of(), List.of());

            AppointmentEventDto multi = composer.compose(appointment(PATIENT, "t"), false, context(
                    ScheduleWorkspaceMode.DAY, settings().multisites().build(), ALL_RIGHTS, sites, Map.of(),
                    fullData()));
            AppointmentEventDto single = composer.compose(appointment(PATIENT, "t"), false,
                    dayContext(settings().build(), ALL_RIGHTS, fullData()));

            assertThat(multi.site()).isEqualTo("FAKE Clinic");
            assertThat(multi.siteColour()).isEqualTo("#00ff00");
            assertThat(single.site()).isNull();
            assertThat(single.siteColour()).isNull();
        }

        @Test
        @DisplayName("a visit that runs past midnight ends on the next date and cannot be dragged")
        void shouldNotBeEditable_whenItRunsPastMidnight() {
            Appointment appointment = appointment(PATIENT, "t");
            appointment.setEndTime(ScheduleWallClock.time(LocalTime.of(8, 0)));

            AppointmentEventDto event = composer.compose(appointment, false,
                    dayContext(settings().build(), ALL_RIGHTS, fullData()));

            assertThat(event.valid()).isTrue();
            assertThat(event.editable()).isFalse();
            assertThat(event.start()).isEqualTo("2026-12-21T09:00:00");
            assertThat(event.end()).isEqualTo("2026-12-22T08:01:00");
        }

        @Test
        @DisplayName("cannot be dragged without the appointment write right")
        void shouldNotBeEditable_withoutEditRight() {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                    dayContext(settings().build(), NO_RIGHTS, fullData()));

            assertThat(event.editable()).isFalse();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"C", "CS", "CV", "N", "NS", "NV"})
        @DisplayName("a cancelled or no-show status is marked cancelled")
        void shouldMarkCancelled_forCancelledStatus(String status) {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, status), false,
                    dayContext(settings().build(), ALL_RIGHTS, fullData()));

            assertThat(event.cancelled()).isTrue();
            assertThat(event.billed()).isFalse();
        }

        @Test
        @DisplayName("a status with surrounding spaces is read trimmed")
        void shouldTrimStatus_forPaddedValue() {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, " C "), false,
                    dayContext(settings().build(), ALL_RIGHTS, fullData()));

            assertThat(event.status()).isEqualTo("C");
            assertThat(event.cancelled()).isTrue();
        }
    }

    @Nested
    @DisplayName("links")
    class Links {

        @Test
        @DisplayName("every right and setting on: the legacy links in the legacy order")
        void shouldListAllLinks_withEveryRight() {
            ScheduleWorkspaceSettings.ScreenLinks screen = new ScheduleWorkspaceSettings.ScreenLinks(
                    List.of("FAKE Form"), List.of(new ScheduleWorkspaceSettings.ScreenEForm(5, "FAKE eForm")),
                    List.of(new ScheduleWorkspaceSettings.ScreenQuickLink("FAKE Link",
                            "${contextPath}/fake?demo=${demographicId}")), 4);

            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                    dayContext(settings().eformInAppointment().screenLinks(screen).build(), ALL_RIGHTS, fullData()));

            assertThat(kinds(event.links())).containsExactly("edit", "tickler", "eformLibrary", "encounter", "billing", "master",
                    "rx", "program", "form", "eform", "quickLink");
            assertThat(link(event, "form").label()).isEqualTo("FAKE");
            assertThat(link(event, "quickLink").url()).isEqualTo("/carlos/fake?demo=4242");
        }

        @Test
        @DisplayName("the edit link opens the legacy edit page for the appointment")
        void shouldBuildEditLink_forAppointment() {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                    dayContext(settings().build(), NO_RIGHTS, fullData()));

            assertThat(link(event, "edit").url()).isEqualTo("/carlos/appointment/editappointment?appointment_no=77"
                    + "&provider_no=999997&year=2026&month=12&day=21&start_time=9%3A0&demographic_no=4242"
                    + "&dboperation=search");
        }

        @Test
        @DisplayName("without rights or settings a patient cell offers only the edit link")
        void shouldOfferOnlyEdit_withoutRights() {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                    dayContext(settings().hideEncounterLink().build(), NO_RIGHTS, noData()));

            assertThat(kinds(event.links())).containsExactly("edit");
        }

        @Test
        @DisplayName("the week view leaves out the encounter, billing and Rx links")
        void shouldOmitEncounterBillingAndRx_inWeekView() {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false, context(
                    ScheduleWorkspaceMode.WEEK, settings().build(), ALL_RIGHTS, ScheduleSiteScope.SINGLE_SITE,
                    Map.of(), noData()));

            assertThat(kinds(event.links())).containsExactly("edit", "master", "program");
        }

        @Test
        @DisplayName("an unassigned booking shows its own name, marked as the legacy cell does, and only the edit link")
        void shouldOfferOnlyEdit_forUnassignedBooking() {
            ScheduleWorkspaceSettings.ScreenLinks screen = new ScheduleWorkspaceSettings.ScreenLinks(
                    List.of("FAKE Form"), List.of(), List.of(), 10);

            AppointmentEventDto event = composer.compose(appointment(0, "t"), false, dayContext(
                    settings().eformInAppointment().screenLinks(screen).build(), ALL_RIGHTS, fullData()));

            assertThat(event.name()).isEqualTo(".FAKE-BOOKING, NAME");
            assertThat(event.tooltip()).filteredOn(line -> "name".equals(line.kind()))
                    .extracting(ScheduleRangeDto.TooltipLineDto::text).containsExactly("FAKE-Booking, Name");
            assertThat(event.demographicNo()).isZero();
            assertThat(event.age()).isNull();
            assertThat(event.birthday()).isFalse();
            assertThat(kinds(event.links())).containsExactly("edit");
            assertThat(event.badges()).isEmpty();
        }

        @Test
        @DisplayName("a billed appointment offers to reverse the bill in the clinic's region")
        void shouldOfferUnbill_forBilledAppointment() {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, "B"), false,
                    dayContext(settings().billRegion("BC").build(), ALL_RIGHTS, fullData()));

            assertThat(event.billed()).isTrue();
            assertThat(kinds(event.links())).contains("unbill").doesNotContain("billing");
            assertThat(link(event, "unbill").label()).isEqualTo("-B");
            assertThat(link(event, "unbill").url())
                    .isEqualTo("/carlos/billing/CA/BC/BillingDeleteWithoutNo?status=B&appointment_no=77");
        }

        @Test
        @DisplayName("a bill reversal without a configured region uses Ontario's")
        void shouldUseOntario_whenBillRegionEmpty() {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, "B"), false,
                    dayContext(settings().billRegion("").build(), ALL_RIGHTS, fullData()));

            assertThat(link(event, "unbill").url()).startsWith("/carlos/billing/CA/ON/BillingDeleteWithoutNo?");
        }

        @Test
        @DisplayName("an unbilled appointment opens the billing form for it")
        void shouldOpenBillingForm_forUnbilledAppointment() {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                    dayContext(settings().build(), ALL_RIGHTS, fullData()));

            assertThat(link(event, "billing").url()).startsWith("/carlos/billing?billRegion=ON&billForm=&hotclick=")
                    .contains("&appointment_no=77&").contains("&demographic_no=4242&")
                    .contains("&appointment_date=2026-12-21&start_time=09%3A00%3A00&bNewForm=1");
        }

        @Test
        @DisplayName("a quick link exposing the health number warns, and an unsafe address is dropped")
        void shouldWarnOrDrop_forQuickLinks() {
            ScheduleWorkspaceSettings.ScreenLinks screen = new ScheduleWorkspaceSettings.ScreenLinks(List.of(),
                    List.of(), List.of(new ScheduleWorkspaceSettings.ScreenQuickLink("FAKE Hin",
                            "https://fake.example.invalid/look?hin=${demographicHin}"),
                    new ScheduleWorkspaceSettings.ScreenQuickLink("FAKE Old",
                            "http://fake.example.invalid/look?ver=${demographicVer}"),
                    new ScheduleWorkspaceSettings.ScreenQuickLink("FAKE Script", "javascript:alert(1)")), 25);

            ScheduleDayData data = new ScheduleDayData(Map.of(PATIENT, patient()), Map.of(), Map.of(), Map.of(),
                    Map.of(), List.of());

            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                    dayContext(settings().hideEncounterLink().screenLinks(screen).build(), NO_RIGHTS, data));

            assertThat(kinds(event.links())).containsExactly("edit", "quickLink", "blockedQuickLink");
            LinkDto blocked = link(event, "blockedQuickLink");
            assertThat(blocked.label()).isEqualTo("FAKE Old");
            assertThat(blocked.title()).contains("HTTPS");
            assertThat(blocked.url()).isNull();
            LinkDto quick = link(event, "quickLink");
            assertThat(quick.warning()).isTrue();
            assertThat(quick.title()).isEqualTo("WARNING-The health number is exposed in FAKE Hin");
            assertThat(quick.url()).isEqualTo("https://fake.example.invalid/look?hin=9999999999");
        }

        @Test
        @DisplayName("the referral's and the health number warning's hover text are in the page's language")
        void shouldTranslateHoverText_forAFrenchPage() {
            ScheduleWorkspaceSettings.ScreenLinks screen = new ScheduleWorkspaceSettings.ScreenLinks(List.of(),
                    List.of(), List.of(new ScheduleWorkspaceSettings.ScreenQuickLink("FAKE $1 Hin",
                            "https://fake.example.invalid/look?hin=${demographicHin}")), 25);
            CellContext english = dayContext(settings().screenLinks(screen).build(), ALL_RIGHTS, fullData());
            CellContext french = new CellContext(english.contextPath(), english.loggedInInfo(), english.request(),
                    english.settings(), english.sites(), english.today(), ScheduleMessages.of(Locale.FRENCH),
                    english.rights(), english.reasonLabels(), english.data(), 0, english.rxPath());

            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false, french);

            assertThat(link(event, "program").title()).isEqualTo("Orienter vers un programme clinique");
            assertThat(link(event, "quickLink").title())
                    .isEqualTo("ATTENTION \u2013 Le num\u00e9ro d'assurance maladie est expos\u00e9 dans FAKE $1 Hin");
        }

        @Test
        @DisplayName("the encounter link carries the caller, the column, the reason and the clinic's today")
        void shouldBuildEncounterLink_forDayView() {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                    dayContext(settings().build(), ALL_RIGHTS, fullData()));

            assertThat(link(event, "encounter").url()).startsWith("/carlos/encounter/IncomingEncounter?providerNo="
                            + SELF + "&appointmentNo=77&demographicNo=4242&curProviderNo=999997&reason=FAKE+cough")
                    .contains("&userName=FAKE-First+FAKE-Doctor&curDate=2026-12-21&appointmentDate=2026-12-21")
                    .contains("&startTime=09%3A00%3A00&status=t");
        }

        @Test
        @DisplayName("a visit early in the year keeps its date: the chart only takes two-digit months and days")
        void shouldWriteFullDates_forSingleDigitMonthAndDay() {
            Appointment january = appointment(PATIENT, "t");
            january.setAppointmentDate(ScheduleWallClock.date(LocalDate.of(2027, 1, 5)));

            AppointmentEventDto event = composer.compose(january, false,
                    dayContext(settings().build(), ALL_RIGHTS, fullData()));

            assertThat(link(event, "encounter").url()).contains("&appointmentDate=2027-01-05&");
            assertThat(link(event, "billing").url()).contains("&appointment_date=2027-01-05&");
        }
    }

    @Nested
    @DisplayName("helpers")
    class Helpers {

        @Test
        @DisplayName("the hover time range has unpadded hours and padded minutes")
        void shouldFormatRange_asLegacyHoverLine() {
            assertThat(ScheduleAppointmentComposer.range(LocalTime.of(9, 0), LocalTime.of(9, 14)))
                    .isEqualTo("9:00-9:14");
            assertThat(ScheduleAppointmentComposer.range(LocalTime.of(13, 5), LocalTime.of(14, 0)))
                    .isEqualTo("13:05-14:00");
            assertThat(ScheduleAppointmentComposer.range(null, LocalTime.NOON)).isEmpty();
        }

        @Test
        @DisplayName("prevention warnings become one line per entry")
        void shouldListPreventionEntries_asLines() {
            assertThat(ScheduleAppointmentComposer.preventionText("[a=FAKE one]\r\n[b=FAKE two][c=FAKE three]"))
                    .isEqualTo("FAKE one\nFAKE two\nFAKE three");
            assertThat(ScheduleAppointmentComposer.preventionText("  ")).isEmpty();
            assertThat(ScheduleAppointmentComposer.preventionText(null)).isEmpty();
        }

        @Test
        @DisplayName("a booking without a patient or a name is unnamed")
        void shouldReturnEmptyName_forUnnamedBooking() {
            Appointment appointment = new Appointment();

            assertThat(ScheduleAppointmentComposer.name(appointment, null)).isEmpty();
        }

        @Test
        @DisplayName("a patient without alias or pronoun is last, first")
        void shouldNamePatient_withoutAliasOrPronoun() {
            Demographic demographic = new Demographic();
            demographic.setLastName("FAKE-PATIENT");
            demographic.setFirstName("anna");

            assertThat(ScheduleAppointmentComposer.name(new Appointment(), demographic))
                    .isEqualTo("Fake-patient, Anna");
        }
    }

    @Test
    @DisplayName("a row without a date is refused rather than drawn somewhere")
    void shouldRefuse_whenAppointmentHasNoDate() {
        Appointment undated = appointment(PATIENT, "t");
        undated.setAppointmentDate(null);
        ScheduleDayData data = new ScheduleDayData(Map.of(PATIENT, patient()), Map.of(), Map.of(), Map.of(),
                Map.of(), List.of());
        CellContext context = dayContext(settings().build(), NO_RIGHTS, data);

        assertThatThrownBy(() -> composer.compose(undated, false, context))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("the ticklers of another date are not shown on this date's cell")
    void shouldIgnoreTicklers_ofOtherDates() {
        Map<TicklerKey, List<String>> ticklers = new HashMap<>();
        ticklers.put(new TicklerKey(PATIENT, LocalDate.of(2026, 12, 22)), List.of("FAKE tomorrow"));
        ScheduleDayData data = new ScheduleDayData(Map.of(PATIENT, patient()), Map.of(), ticklers, Map.of(),
                Map.of(), List.of());

        AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                dayContext(settings().build(), NO_RIGHTS, data));

        assertThat(event.badges()).isEmpty();
        assertThat(event.tooltip()).extracting(TooltipLineDto::kind).doesNotContain("tickler");
        assertThat(kinds(event.links())).doesNotContain("tickler");
    }

    @Test
    @DisplayName("the tickler marker opens the patient's ticklers, as on the legacy day sheet, in the week view too")
    void shouldLinkTicklers_whenPatientHasThem() {
        for (ScheduleWorkspaceMode mode : List.of(ScheduleWorkspaceMode.DAY, ScheduleWorkspaceMode.WEEK)) {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false, context(mode,
                    settings().build(), NO_RIGHTS, ScheduleSiteScope.SINGLE_SITE, Map.of(), fullData()));

            assertThat(event.links()).filteredOn(link -> "tickler".equals(link.kind())).singleElement()
                    .satisfies(link -> {
                        assertThat(link.url()).isEqualTo(CONTEXT + "/tickler/ViewTicklerMain?demoview=" + PATIENT);
                        assertThat(link.label()).isNull();
                        assertThat(link.width()).isEqualTo(1200);
                        assertThat(link.height()).isEqualTo(800);
                    });
        }
    }

    @Test
    @DisplayName("a tickler without a message has the marker and its link too, as on the legacy day sheet")
    void shouldMarkTickler_withoutMessage() {
        ScheduleDayData data = new ScheduleDayData(Map.of(PATIENT, patient()), Map.of(),
                Map.of(new TicklerKey(PATIENT, TODAY), List.of()), Map.of(), Map.of(), List.of());

        AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                dayContext(settings().build(), NO_RIGHTS, data));

        assertThat(event.badges()).extracting(BadgeDto::kind).containsExactly("tickler");
        assertThat(kinds(event.links())).contains("tickler");
        assertThat(event.tooltip()).extracting(TooltipLineDto::kind).doesNotContain("tickler");
    }

    @Test
    @DisplayName("a visit whose patient's stored birth date is not a date is still drawn, without age or birthday")
    void shouldComposeWithoutAge_whenBirthDateMalformed() {
        Demographic patient = patient();
        patient.setMonthOfBirth("FAKE");
        patient.setDateOfBirth("21");

        AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false, dayContext(settings().build(),
                NO_RIGHTS, new ScheduleDayData(Map.of(PATIENT, patient), Map.of(), Map.of(), Map.of(), Map.of(),
                        List.of())));

        assertThat(event.name()).startsWith("Fake Patient");
        assertThat(event.age()).isNull();
        assertThat(event.birthday()).isFalse();
    }

    @Test
    @DisplayName("a record with only its required fields is drawn from what it has, without the word null")
    void shouldComposeFromBlankFields_whenOptionalValuesMissing() {
        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setLastName("FAKE-PATIENT");
        patient.setFirstName("anna");
        patient.setAlias("");
        patient.setPronoun("");
        DemographicCust custom = new DemographicCust();
        custom.setId(PATIENT);
        Appointment appointment = appointment(PATIENT, "t");
        appointment.setType(null);
        appointment.setNotes(null);
        appointment.setReasonCode(9);

        AppointmentEventDto event = composer.compose(appointment, false, dayContext(
                settings().badges().showTypeWithReason().doctorColour().build(), ALL_RIGHTS,
                new ScheduleDayData(Map.of(PATIENT, patient), Map.of(PATIENT, custom), Map.of(), Map.of(),
                        Map.of(SELF, "#123456"), List.of())));

        assertThat(event.name()).isEqualTo("Fake-patient, Anna");
        assertThat(event.reason()).as("a code without a label adds nothing").isEqualTo("FAKE cough");
        assertThat(event.type()).isEmpty();
        assertThat(event.notes()).isEmpty();
        assertThat(event.badges()).isEmpty();
        assertThat(event.doctorColour()).as("a patient without a doctor").isNull();
        assertThat(event.birthday()).isFalse();
        assertThat(event.tooltip()).extracting(TooltipLineDto::kind)
                .doesNotContain("type", "notes", "alert", "patientNotes", "prevention");
        assertThat(event.tooltip()).extracting(TooltipLineDto::text).noneMatch(text -> text.contains("null"));
        assertThat(event.links()).extracting(LinkDto::url).noneMatch(url -> url.contains("null"));
    }

    @Test
    @DisplayName("no alert or patient-note marker appears for a patient who has neither")
    void shouldOmitAlertAndNotes_whenPatientHasNone() {
        ScheduleDayData data = new ScheduleDayData(Map.of(PATIENT, patient()), Map.of(), Map.of(), Map.of(),
                Map.of(), List.of());

        AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                dayContext(settings().badges().build(), NO_RIGHTS, data));

        assertThat(event.badges()).isEmpty();
    }

    @Test
    @DisplayName("a birthday needs both the month and the day")
    void shouldMarkBirthday_onlyOnMonthAndDay() {
        assertThat(birthdayOf("12", "21")).isTrue();
        assertThat(birthdayOf("11", "21")).isFalse();
        assertThat(birthdayOf("12", "20")).isFalse();
        assertThat(birthdayOf("12", null)).isFalse();
    }

    private boolean birthdayOf(String month, String day) {
        Demographic patient = patient();
        patient.setMonthOfBirth(month);
        patient.setDateOfBirth(day);
        return composer.compose(appointment(PATIENT, "t"), false, dayContext(settings().build(), NO_RIGHTS,
                new ScheduleDayData(Map.of(PATIENT, patient), Map.of(), Map.of(), Map.of(), Map.of(), List.of())))
                .birthday();
    }

    @Test
    @DisplayName("a visit without a start time is a fixed marker whose links say midnight, as on the legacy page")
    void shouldLinkToMidnight_whenStartTimeMissing() {
        Appointment appointment = appointment(PATIENT, "t");
        appointment.setStartTime(null);

        AppointmentEventDto event = composer.compose(appointment, false,
                dayContext(settings().build(), ALL_RIGHTS, fullData()));

        assertThat(event.valid()).isFalse();
        assertThat(event.editable()).isFalse();
        assertThat(event.tooltip()).extracting(TooltipLineDto::kind).doesNotContain("time");
        assertThat(link(event, "edit").url()).contains("&start_time=0%3A0&");
        assertThat(link(event, "encounter").url()).contains("&startTime=00%3A00%3A00&");
        assertThat(ScheduleAppointmentComposer.range(LocalTime.NOON, null)).isEmpty();
    }

    @Test
    @DisplayName("a quick link fills in what the record and the login hold, and leaves out what they do not")
    void shouldFillQuickLink_withStoredValuesOnly() {
        ScheduleWorkspaceSettings.ScreenLinks screen = new ScheduleWorkspaceSettings.ScreenLinks(List.of(),
                List.of(), List.of(new ScheduleWorkspaceSettings.ScreenQuickLink("FAKE Card",
                        "https://fake.example.invalid/${providerOhip}/look?ver=${demographicVer}&hin=${demographicHin}")),
                25);
        Demographic bare = patient();
        bare.setHin(null);
        bare.setVer(null);
        LoggedInInfo biller = loggedIn(SELF);
        biller.getLoggedInProvider().setOhipNo(" 123456 ");

        assertThat(quickLinkUrl(screen, biller, patient()))
                .isEqualTo("https://fake.example.invalid/123456/look?ver=%23%23&hin=9999999999");
        assertThat(quickLinkUrl(screen, info, bare)).isEqualTo("https://fake.example.invalid//look?ver=&hin=");
        assertThat(quickLinkUrl(screen, info, null)).as("a patient record that is gone")
                .isEqualTo("https://fake.example.invalid//look?ver=&hin=");
    }

    @Test
    @ResourceLock("java.util.Locale.default")
    @DisplayName("times and colours keep plain digits on a server whose locale has others")
    void shouldKeepPlainDigits_whenServerLocaleHasOthers() throws Throwable {
        ScheduleWorkspaceFixtures.withArabicDigits(() -> {
            AppointmentEventDto event = composer.compose(appointment(PATIENT, "t"), false,
                    dayContext(settings().build(), ALL_RIGHTS, fullData()));

            assertThat(link(event, "billing").url()).contains("&start_time=09%3A00%3A00&");
            assertThat(ScheduleAppointmentComposer.range(LocalTime.of(9, 0), LocalTime.of(9, 14))).isEqualTo("9:00-9:14");
            assertThat(ScheduleAppointmentComposer.letterColour("#FF")).isEqualTo("#0000FF");
        });
    }

    private String quickLinkUrl(ScheduleWorkspaceSettings.ScreenLinks screen, LoggedInInfo caller, Demographic patient) {
        ScheduleDayData data = new ScheduleDayData(patient == null ? Map.of() : Map.of(PATIENT, patient), Map.of(),
                Map.of(), Map.of(), Map.of(), List.of());
        CellContext context = new CellContext(CONTEXT, caller,
                ScheduleWorkspaceFixtures.range(caller, ScheduleWorkspaceMode.DAY, TODAY, 1),
                settings().screenLinks(screen).build(), ScheduleSiteScope.SINGLE_SITE, TODAY,
                ScheduleMessages.of(Locale.ENGLISH), NO_RIGHTS, Map.of(), data, 0, "/rx/choosePatient");
        return link(composer.compose(appointment(PATIENT, "t"), false, context), "quickLink").url();
    }
}
