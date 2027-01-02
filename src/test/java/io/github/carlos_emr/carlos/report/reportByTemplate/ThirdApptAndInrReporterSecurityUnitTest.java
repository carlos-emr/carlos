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
package io.github.carlos_emr.carlos.report.reportByTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.Date;
import java.sql.Time;
import java.time.Duration;
import java.util.Collections;
import java.util.List;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ReportTemplatesDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplatePrimaryKey;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * Security and termination regression tests for {@link ThirdApptTimeReporter},
 * {@link INRReporter}, and {@link DepressionContinuityReporter} CSV formula neutralization
 * (source #6628, consolidated in #6882).
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("report")
@Tag("security")
@DisplayName("ThirdApptTimeReporter, INRReporter, and DepressionContinuityReporter hardening")
class ThirdApptAndInrReporterSecurityUnitTest extends CarlosUnitTestBase {

    private ReportManager reportManager;
    private ScheduleTemplateDao scheduleTemplateDao;
    private OscarAppointmentDao appointmentDao;
    private DxresearchDAO dxresearchDao;
    private BillingONCHeader1Dao billingDao;

    @BeforeEach
    void setUp() {
        reportManager = mock(ReportManager.class);
        scheduleTemplateDao = createAndRegisterMock(ScheduleTemplateDao.class);
        appointmentDao = createAndRegisterMock(OscarAppointmentDao.class);
        dxresearchDao = createAndRegisterMock(DxresearchDAO.class);
        billingDao = createAndRegisterMock(BillingONCHeader1Dao.class);
        createAndRegisterMock(ReportTemplatesDao.class);
        createAndRegisterMock(SecurityInfoManager.class);
    }

    private ThirdApptTimeReporter thirdApptReporter() {
        return new ThirdApptTimeReporter(reportManager, scheduleTemplateDao, appointmentDao);
    }

    private INRReporter inrReporter() {
        return new INRReporter(reportManager, dxresearchDao);
    }

    private DepressionContinuityReporter continuityReporter() {
        return new DepressionContinuityReporter(reportManager, billingDao, appointmentDao);
    }

    @Test
    @DisplayName("ThirdApptTimeReporter terminates deterministically when fewer than 3 slots exist")
    void shouldTerminateWithoutInfiniteLoop_whenFewerThanThreeSlotsMatch() {
        ScheduleTemplate template = new ScheduleTemplate();
        template.setId(new ScheduleTemplatePrimaryKey("999998", "Default"));
        // 24 one-hour slots; only 1 slot has symbol 'A'
        template.setTimecode("A_______________________");
        ScheduleDate schedDate = new ScheduleDate();
        schedDate.setProviderNo("999998");
        schedDate.setDate(Date.valueOf("2026-08-01"));

        when(scheduleTemplateDao.findSchedules(any(), eq(List.of("999998"))))
                .thenReturn(Collections.singletonList(new Object[]{template, schedDate}));
        when(appointmentDao.findByProviderAndDayandNotStatus(eq("999998"), any(), eq("C")))
                .thenReturn(Collections.emptyList());

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("templateId", "1");
        request.setParameter("date_from", "2026-08-01");
        request.setParameter("scheduleSymbols:list", "A");
        request.setParameter("provider_no:list", "999998");
        request.setParameter("apptLength", "60");

        boolean result = Assertions.assertTimeout(Duration.ofSeconds(2),
                () -> thirdApptReporter().generateReport(request));

        assertThat(result).isTrue();
        assertThat((String) request.getAttribute("resultsethtml"))
                .contains("There are no 3rd appointments available");
        assertThat((String) request.getAttribute("csv")).isEmpty();
    }

    @Test
    @DisplayName("ThirdApptTimeReporter computes third appointment across days and skips booked appointments")
    void shouldComputeThirdAppointmentDate_whenThreeOpenSlotsExist() {
        ScheduleTemplate template = new ScheduleTemplate();
        template.setId(new ScheduleTemplatePrimaryKey("999998", "Default"));
        template.setTimecode("AA______________________");
        ScheduleDate day1 = new ScheduleDate();
        day1.setProviderNo("999998");
        day1.setDate(Date.valueOf("2026-08-01"));
        ScheduleDate day2 = new ScheduleDate();
        day2.setProviderNo("999998");
        day2.setDate(Date.valueOf("2026-08-03"));

        Appointment bookedFirstSlot = new Appointment();
        bookedFirstSlot.setStartTime(Time.valueOf("00:00:00"));
        bookedFirstSlot.setEndTime(Time.valueOf("00:59:00"));

        when(scheduleTemplateDao.findSchedules(any(), eq(List.of("999998"))))
                .thenReturn(List.of(new Object[]{template, day1}, new Object[]{template, day2}));
        when(appointmentDao.findByProviderAndDayandNotStatus("999998", Date.valueOf("2026-08-01"), "C"))
                .thenReturn(List.of(bookedFirstSlot));
        when(appointmentDao.findByProviderAndDayandNotStatus("999998", Date.valueOf("2026-08-03"), "C"))
                .thenReturn(List.of());

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("templateId", "1");
        request.setParameter("date_from", "2026-08-01");
        request.setParameter("scheduleSymbols:list", "A");
        request.setParameter("provider_no:list", "999998");
        request.setParameter("apptLength", "60");

        assertThat(thirdApptReporter().generateReport(request)).isTrue();
        assertThat((String) request.getAttribute("resultsethtml")).contains("2026-08-03").contains("<td>2</td>");
        assertThat((String) request.getAttribute("csv")).contains("Request Date,2026-08-01,3rd Appointment Date,2026-08-03,Days Waiting,2");
    }

    @Test
    @DisplayName("ThirdApptTimeReporter reads each typed symbol and provider without the spaces around it")
    void shouldCountTheOpenSlots_whenTheListsAreTypedWithSpaces() {
        ScheduleTemplate template = new ScheduleTemplate();
        template.setId(new ScheduleTemplatePrimaryKey("999998", "Default"));
        template.setTimecode("BBB_____________________");
        ScheduleDate day = new ScheduleDate();
        day.setProviderNo("999998");
        day.setDate(Date.valueOf("2026-08-01"));
        when(scheduleTemplateDao.findSchedules(any(), eq(List.of("999997", "999998"))))
                .thenReturn(List.<Object[]>of(new Object[]{template, day}));
        when(appointmentDao.findByProviderAndDayandNotStatus("999998", Date.valueOf("2026-08-01"), "C"))
                .thenReturn(List.of());

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("templateId", "1");
        request.setParameter("date_from", "2026-08-01");
        request.setParameter("scheduleSymbols:list", "A, B");
        request.setParameter("provider_no:list", " 999997 , 999998,");
        request.setParameter("apptLength", "60");

        assertThat(thirdApptReporter().generateReport(request)).isTrue();
        assertThat((String) request.getAttribute("csv"))
                .contains("Request Date,2026-08-01,3rd Appointment Date,2026-08-01,Days Waiting,0");
    }

    @Test
    @DisplayName("ThirdApptTimeReporter asks for a symbol when the symbol list holds only commas and spaces")
    void shouldAskForASymbol_whenTheSymbolListHoldsOnlyCommasAndSpaces() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("templateId", "1");
        request.setParameter("date_from", "2026-08-01");
        request.setParameter("scheduleSymbols:list", " , ");
        request.setParameter("provider_no:list", "999998");
        request.setParameter("apptLength", "60");

        assertThat(thirdApptReporter().generateReport(request)).isFalse();
        assertThat((String) request.getAttribute("errormsg")).contains("at least one schedule symbol must be set");
        verifyNoInteractions(scheduleTemplateDao, appointmentDao);
    }

    @Test
    @DisplayName("ThirdApptTimeReporter asks for the providers when the request has no provider list field")
    void shouldAskForTheProviders_whenTheRequestHasNoProviderListField() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("templateId", "1");
        request.setParameter("date_from", "2026-08-01");
        request.setParameter("scheduleSymbols:list", "A");
        request.setParameter("apptLength", "60");

        assertThat(thirdApptReporter().generateReport(request)).isFalse();
        assertThat((String) request.getAttribute("errormsg")).contains("providers must be set");
        verifyNoInteractions(scheduleTemplateDao, appointmentDao);
    }

    @Test
    void shouldCountOnlyContinuousOpenSlots() {
        ScheduleTemplate template = new ScheduleTemplate();
        template.setTimecode("A".repeat(8) + "_".repeat(88));
        ScheduleDate schedule = new ScheduleDate();
        schedule.setProviderNo("999998");
        schedule.setDate(Date.valueOf("2026-08-01"));
        Appointment booked = new Appointment();
        booked.setStartTime(Time.valueOf("00:15:00"));
        booked.setEndTime(Time.valueOf("00:40:00"));
        when(scheduleTemplateDao.findSchedules(any(), eq(List.of("999998"))))
                .thenReturn(List.<Object[]>of(new Object[]{template, schedule}));
        when(appointmentDao.findByProviderAndDayandNotStatus("999998", schedule.getDate(), "C"))
                .thenReturn(List.of(booked));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("templateId", "1");
        request.setParameter("date_from", "2026-08-01");
        request.setParameter("scheduleSymbols:list", "A");
        request.setParameter("provider_no:list", "999998");
        request.setParameter("apptLength", "30");

        assertThat(thirdApptReporter().generateReport(request)).isTrue();
        assertThat((String) request.getAttribute("resultsethtml")).contains("There are no 3rd appointments available");
    }

    @Test
    void shouldCountAQuarterHourOnlyWhenItIsFreeFromStartToFinish() {
        var template = new ScheduleTemplate();
        template.setTimecode("_".repeat(36) + "AAA" + "_".repeat(57));
        var schedule = new ScheduleDate();
        schedule.setProviderNo("999998");
        schedule.setDate(Date.valueOf("2026-08-01"));
        var booked = new Appointment();
        booked.setStartTime(Time.valueOf("09:05:00"));
        booked.setEndTime(Time.valueOf("09:09:00"));
        when(scheduleTemplateDao.findSchedules(any(), eq(List.of("999998"))))
                .thenReturn(List.<Object[]>of(new Object[]{template, schedule}));
        when(appointmentDao.findByProviderAndDayandNotStatus("999998", schedule.getDate(), "C"))
                .thenReturn(List.of(booked));
        var request = new MockHttpServletRequest();
        request.setParameter("templateId", "1");
        request.setParameter("date_from", "2026-08-01");
        request.setParameter("scheduleSymbols:list", "A");
        request.setParameter("provider_no:list", "999998");
        request.setParameter("apptLength", "15");

        assertThat(thirdApptReporter().generateReport(request)).isTrue();
        assertThat((String) request.getAttribute("resultsethtml")).contains("There are no 3rd appointments available");

        booked.setStartTime(Time.valueOf("08:50:00"));
        booked.setEndTime(Time.valueOf("09:00:01"));
        assertThat(thirdApptReporter().generateReport(request)).isTrue();
        assertThat((String) request.getAttribute("resultsethtml")).contains("There are no 3rd appointments available");

        booked.setEndTime(Time.valueOf("09:00:00"));
        assertThat(thirdApptReporter().generateReport(request)).isTrue();
        assertThat((String) request.getAttribute("csv")).contains("3rd Appointment Date,2026-08-01,Days Waiting,0");

        when(scheduleTemplateDao.findSchedules(any(), eq(List.of("999998"))))
                .thenThrow(new IllegalStateException("Lookup failed"));
        assertThat(thirdApptReporter().generateReport(request)).isFalse();
        assertThat(request.getAttribute("errormsg")).isEqualTo("Could not load appointment availability. Please try again.");
    }

    @Test
    @DisplayName("ThirdApptTimeReporter rejects invalid apptLength or missing date_from")
    void shouldRejectInvalidParameters_inThirdApptTimeReporter() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("templateId", "1");
        request.setParameter("date_from", "2026-08-01");
        request.setParameter("scheduleSymbols:list", "A");
        request.setParameter("provider_no:list", "999998");
        request.setParameter("apptLength", "0");

        assertThat(thirdApptReporter().generateReport(request)).isFalse();
        assertThat((String) request.getAttribute("errormsg")).contains("positive integer");
    }

    @Test
    @DisplayName("INRReporter HTML-encodes stored XSS payloads and neutralizes CSV formula prefixes")
    void shouldEncodeHtmlAndNeutralizeCsvFormulas_inInrReporter() {
        Demographic demo = new Demographic();
        demo.setDemographicNo(42);
        demo.setLastName("=CMD|' /C calc'!A0<script>alert(1)</script>");
        demo.setFirstName("+SUM(1,2)<b>bold</b>");
        demo.setYearOfBirth("1980");
        demo.setMonthOfBirth("01");
        demo.setDateOfBirth("15");
        demo.setProviderNo("999998");

        Measurement m1 = new Measurement();
        m1.setDataField("@HYPERLINK(\"http://evil\")<img src=x onerror=alert(1)>");
        m1.setDateObserved(Date.valueOf("2026-07-01"));
        Dxresearch dx1 = new Dxresearch();
        dx1.setDxresearchCode("42731");

        Measurement m2 = new Measurement();
        m2.setDataField("-2+3");
        m2.setDateObserved(Date.valueOf("2026-07-15"));
        Dxresearch dx2 = new Dxresearch();
        dx2.setDxresearchCode("V5861");

        when(dxresearchDao.getDataForInrReport(any(), any()))
                .thenReturn(List.of(new Object[]{demo, m1, dx1}, new Object[]{demo, m2, dx2}));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("templateId", "2");
        request.setParameter("from_date", "2026-07-01");
        request.setParameter("to_date", "2026-07-31");

        assertThat(inrReporter().generateReport(request)).isTrue();

        String html = (String) request.getAttribute("resultsethtml");
        var doc = Jsoup.parse(html);
        assertThat(doc.select("script, img, b")).isEmpty();
        assertThat(html).contains("&lt;script&gt;alert(1)&lt;/script&gt;")
                .contains("&lt;img src=x onerror=alert(1)&gt;");

        String csv = (String) request.getAttribute("csv");
        assertThat(csv).contains("\"\t=CMD|' /C calc'!A0<script>alert(1)</script>\"")
                .contains("\"\t+SUM(1,2)<b>bold</b>\"")
                .contains("\"\t@HYPERLINK(\"\"http://evil\"\")<img src=x onerror=alert(1)>\"")
                .contains("\"\t-2+3\"");
        assertThat((String) request.getAttribute("sql")).isEqualTo(" -- MIGRATED TO JPA -- ");
    }

    @Test
    @DisplayName("DepressionContinuityReporter neutralizes spreadsheet formulas in CSV export")
    void shouldNeutralizeCsvFormulas_inDepressionContinuityReporter() {
        Demographic patient = new Demographic();
        patient.setDemographicNo(55);
        BillingONItem item = new BillingONItem();
        item.setDx("=311");
        item.setServiceDate(Date.valueOf("2026-01-03"));
        when(billingDao.findDemographicsAndBillingsByDxAndServiceDates(anyList(), any(), any()))
                .thenReturn(Collections.singletonList(new Object[]{patient, new BillingONCHeader1(), item}));
        when(appointmentDao.findAppointmentsByDemographicIds(anySet(), any(), any()))
                .thenReturn(Collections.singletonList(new Object[]{
                        Date.valueOf("2026-03-04"), "+Seen", "@Family", "A007A", "=DRUG()", "-Prescriber", 55, null, null
                }));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("templateId", "3");
        request.setParameter("diag_date_from", "2026-01-01");
        request.setParameter("diag_date_to", "2026-01-31");
        request.setParameter("visit_date_from", "2026-03-01");
        request.setParameter("visit_date_to", "2026-03-31");
        request.setParameter("dxCodes:list", "311");

        assertThat(continuityReporter().generateReport(request)).isTrue();
        String csv = (String) request.getAttribute("csv");
        assertThat(csv).contains("\"\t=311\"")
                .contains("\"\t+Seen\"")
                .contains("\"\t@Family\"")
                .contains("\"\t=DRUG()\"")
                .contains("\"\t-Prescriber\"");
    }
}
