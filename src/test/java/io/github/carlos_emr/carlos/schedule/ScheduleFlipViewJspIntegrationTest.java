/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.web.ScheduleFlipViewController;
import io.github.carlos_emr.carlos.schedule.web.ScheduleFlipViewViewModelAssembler;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import java.nio.file.Path;
import java.sql.Date;
import java.sql.Time;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Renders the provider availability page (Flip View) and reads what the browser gets: the provider list,
 * the bookings counted in each time and what each time hands to the booking form.
 */
@Tag("integration")
@Tag("schedule")
@DisplayName("Provider availability page (Flip View)")
class ScheduleFlipViewJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/schedule/scheduleflipview.jsp";
    private static final String SHOWN = "101";
    private static final String COLLEAGUE = "102";
    private static final String CLERK = "103";
    /** A number no provider record holds. */
    private static final String UNKNOWN = "199";
    private static final String GROUP = "FAKE-group";
    private static final String OWN_GROUP = "FAKE-own";
    private static final LocalDate FIRST_DAY = LocalDate.of(2027, 2, 1);

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    /** The provider's rows in the appointment table. */
    private static final List<Appointment> VISITS = new ArrayList<>();

    @BeforeAll
    static void startServer() throws Exception {
        ProviderDao providers = mock(ProviderDao.class);
        Provider shown = provider(SHOWN, "FAKE-Shown");
        when(providers.getProvider(SHOWN)).thenReturn(shown);
        MyGroupDao groups = mock(MyGroupDao.class);
        when(groups.getGroupByGroupNo(GROUP)).thenReturn(List.of(member(COLLEAGUE, "FAKE-Other"), member(CLERK, "FAKE-Clerk")));
        when(groups.getGroupByGroupNo(OWN_GROUP)).thenReturn(List.of(member(COLLEAGUE, "FAKE-Other"), member(SHOWN, "FAKE-Shown")));

        OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
        when(appointments.search_appt(any(), any(), eq(SHOWN))).thenAnswer(call -> VISITS.stream()
                .filter(visit -> !day(visit.getAppointmentDate()).isBefore(day(call.getArgument(0)))
                        && !day(visit.getAppointmentDate()).isAfter(day(call.getArgument(1))))
                .toList());

        ScheduleTemplate template = new ScheduleTemplate();
        template.setTimecode("6".repeat(24)); // one-hour places all day
        ScheduleTemplateDao templates = mock(ScheduleTemplateDao.class);
        when(templates.findSchedules(any(), any(), eq(SHOWN))).thenAnswer(call -> FIRST_DAY.datesUntil(FIRST_DAY.plusDays(31))
                .map(date -> {
                    ScheduleDate schedule = new ScheduleDate();
                    schedule.setDate(Date.valueOf(date));
                    return new Object[]{template, schedule};
                }).toList());
        ScheduleTemplateCode hour = new ScheduleTemplateCode();
        hour.setCode('6');
        hour.setDuration("60");
        hour.setColor("#BFEFFF");
        hour.setConfirm("No");
        hour.setBookinglimit(1);
        ScheduleTemplateCodeDao codes = mock(ScheduleTemplateCodeDao.class);
        when(codes.findAll()).thenAnswer(call -> new ArrayList<>(List.of(hour)));

        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_appointment"), eq("r"), org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
        SiteDao sites = mock(SiteDao.class);
        ScheduleFlipViewViewModelAssembler assembler = new ScheduleFlipViewViewModelAssembler(
                providers, groups, appointments, templates, codes, sites);

        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .bean(SecurityInfoManager.class, rights)
                .bean(AppointmentArchiveDao.class, mock(AppointmentArchiveDao.class))
                .controller(ScheduleFlipViewController.class,
                        () -> new ScheduleFlipViewController(rights, sites, assembler))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
    }

    @BeforeEach
    void clearVisits() {
        VISITS.clear();
    }

    @Test
    void shouldNameTheShownProviderFirst_whenOutsideTheUsersGroup() throws Exception {
        Document page = open(SHOWN, GROUP);

        assertThat(providerNumbers(page)).containsExactly(SHOWN, COLLEAGUE, CLERK);
        assertSelected(page, SHOWN, "FAKE-Shown,D");
    }

    @Test
    void shouldNameTheShownProvider_withoutAGroup() throws Exception {
        Document page = open(SHOWN, ".default");

        assertThat(providerNumbers(page)).containsExactly(SHOWN);
        assertSelected(page, SHOWN, "FAKE-Shown,D");
    }

    @Test
    void shouldListTheShownProviderOnce_whenInTheUsersGroup() throws Exception {
        Document page = open(SHOWN, OWN_GROUP);

        assertThat(providerNumbers(page)).containsExactly(SHOWN, COLLEAGUE);
        assertSelected(page, SHOWN, "FAKE-Shown,D");
    }

    @Test
    void shouldShowTheNumber_whenTheProviderIsNotOnFile() throws Exception {
        Document page = open(UNKNOWN, GROUP);

        assertThat(providerNumbers(page)).containsExactly(UNKNOWN, COLLEAGUE, CLERK);
        assertSelected(page, UNKNOWN, UNKNOWN);
    }

    @Test
    void shouldBookTheLengthOfTheTime_whenItIsFullOrOverbooked() throws Exception {
        visit(FIRST_DAY, "10:00", "10:59");
        for (int i = 0; i < 2; i++) visit(FIRST_DAY, "13:00", "13:59");
        for (int i = 0; i < 3; i++) visit(FIRST_DAY, "15:00", "15:59");
        Document page = open(SHOWN, GROUP);

        assertThat(mark(page, FIRST_DAY, "9:00")).isEqualTo("6");
        assertThat(mark(page, FIRST_DAY, "10:00")).isEqualTo("-");
        assertThat(mark(page, FIRST_DAY, "13:00")).isEqualTo("|");
        assertThat(mark(page, FIRST_DAY, "15:00")).isEqualTo("||");
        for (String time : List.of("9:00", "10:00", "10:45", "13:00", "15:00")) {
            assertThat(bookingLength(page, FIRST_DAY, time)).as(time).isEqualTo("60");
        }
    }

    @Test
    void shouldCountAVisitOnBothDays_whenItRunsPastMidnight() throws Exception {
        visit(FIRST_DAY, "16:30", "01:00");
        visit(FIRST_DAY, "19:00", "19:14");
        Document page = open(SHOWN, GROUP);

        for (String time : List.of("0:00", "0:45", "9:00", "16:15")) {
            assertThat(bookings(page, FIRST_DAY, time)).as("own day " + time).isEmpty();
        }
        for (String time : List.of("16:30", "18:45", "19:15", "23:45")) {
            assertThat(bookings(page, FIRST_DAY, time)).as("own day " + time).isEqualTo("1");
            assertThat(mark(page, FIRST_DAY, time)).as("own day " + time).isEqualTo("-");
        }
        assertThat(bookings(page, FIRST_DAY, "19:00")).isEqualTo("2");
        LocalDate nextDay = FIRST_DAY.plusDays(1);
        for (String time : List.of("0:00", "0:45", "1:00")) {
            assertThat(bookings(page, nextDay, time)).as("next day " + time).isEqualTo("1");
        }
        for (String time : List.of("1:15", "16:30", "23:45")) {
            assertThat(bookings(page, nextDay, time)).as("next day " + time).isEmpty();
        }
    }

    @Test
    void shouldCountTheVisitOfTheNightBefore_onTheFirstDayShown() throws Exception {
        visit(FIRST_DAY.minusDays(1), "18:00", "08:30");
        visit(FIRST_DAY.minusDays(1), "09:00", "09:59");
        Document page = open(SHOWN, GROUP);

        assertThat(bookings(page, FIRST_DAY, "0:00")).isEqualTo("1");
        assertThat(bookings(page, FIRST_DAY, "8:15")).isEqualTo("1");
        assertThat(bookings(page, FIRST_DAY, "8:30")).isEqualTo("1");
        assertThat(bookings(page, FIRST_DAY, "8:45")).isEmpty();
        assertThat(bookings(page, FIRST_DAY, "9:00")).isEmpty();
    }

    @Test
    void shouldCountASingleOccupiedMinute_whenItFallsOnASlotBoundary() throws Exception {
        visit(FIRST_DAY, "09:00", "09:00");
        Document page = open(SHOWN, GROUP);

        assertThat(bookings(page, FIRST_DAY, "8:45")).isEmpty();
        assertThat(bookings(page, FIRST_DAY, "9:00")).isEqualTo("1");
        assertThat(bookings(page, FIRST_DAY, "9:15")).isEmpty();
    }

    private static Document open(String provider, String group) throws Exception {
        return server.open("/schedule/FlipView")
                .parameter("originalpage", "/carlos/provider/providercontrol")
                .parameter("provider_no", provider)
                .parameter("startDate", FIRST_DAY.toString())
                .render(request -> {
                    ProviderPreference preference = new ProviderPreference();
                    preference.setStartHour(0);
                    preference.setEndHour(24);
                    preference.setEveryMin(15);
                    preference.setMyGroupNo(group);
                    request.getSession().setAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, preference);
                })
                .assertOk()
                .document();
    }

    private static List<String> providerNumbers(Document page) {
        return page.select("#flipViewProvider option").eachAttr("value");
    }

    private static void assertSelected(Document page, String number, String name) {
        assertThat(page.select("#flipViewProvider option[selected]")).singleElement().satisfies(option -> {
            assertThat(option.val()).isEqualTo(number);
            assertThat(option.text()).isEqualTo(name);
        });
    }

    /** The cell of one time, found by what its button hands to the booking form. */
    private static Element slot(Document page, LocalDate date, String time) {
        String startTime = LocalTime.parse(time.length() == 4 ? "0" + time : time).toString();
        List<Element> buttons = page.select("button.flipview-slot").stream()
                .filter(button -> String.valueOf(date.getYear()).equals(button.attr("data-year"))
                        && String.valueOf(date.getMonthValue()).equals(button.attr("data-month"))
                        && String.valueOf(date.getDayOfMonth()).equals(button.attr("data-day"))
                        && startTime.equals(button.attr("data-start-time")))
                .toList();
        assertThat(buttons).as(date + " " + time).hasSize(1);
        return buttons.get(0).closest("td[title=" + time + "]");
    }

    private static String mark(Document page, LocalDate date, String time) {
        return slot(page, date, time).selectFirst("button").text().trim();
    }

    private static String bookings(Document page, LocalDate date, String time) {
        return slot(page, date, time).selectFirst("tr td:nth-child(2)").text().trim();
    }

    private static String bookingLength(Document page, LocalDate date, String time) {
        return slot(page, date, time).selectFirst("button").attr("data-duration");
    }

    private static void visit(LocalDate date, String start, String end) {
        Appointment visit = new Appointment();
        visit.setProviderNo(SHOWN);
        visit.setAppointmentDate(Date.valueOf(date));
        visit.setStartTime(Time.valueOf(start + ":00"));
        visit.setEndTime(Time.valueOf(end + ":00"));
        visit.setStatus("t");
        VISITS.add(visit);
    }

    /** The day a DATE column or a date parameter names. */
    private static LocalDate day(java.util.Date date) {
        return new Date(date.getTime()).toLocalDate();
    }

    private static Provider provider(String number, String lastName) {
        Provider provider = new Provider(number);
        provider.setLastName(lastName);
        provider.setFirstName("Dana");
        return provider;
    }

    private static MyGroup member(String number, String lastName) {
        return new MyGroup(new MyGroupPrimaryKey(GROUP, number), lastName, "Dana");
    }
}
