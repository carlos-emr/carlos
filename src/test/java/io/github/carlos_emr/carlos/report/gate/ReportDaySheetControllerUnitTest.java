/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.report.gate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.appointment.service.AppointmentDaySheetService;
import io.github.carlos_emr.carlos.appointment.service.DaySheetLoader;
import io.github.carlos_emr.carlos.appointment.service.DaySheetQuery;
import io.github.carlos_emr.carlos.commn.dao.AppointmentDaySheetRow;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

@Tag("unit")
@Tag("report")
@DisplayName("Day sheet")
class ReportDaySheetControllerUnitTest extends CarlosUnitTestBase {
    private static final String SHEET = "/report/ViewReportdaysheet";
    private static final String ACKNOWLEDGE = "/report/ReportDaySheetAcknowledge";
    private static final String PAGE = "/WEB-INF/jsp/report/reportdaysheet.jsp";
    private static final String DAY = "2026-11-06";

    private final DaySheetLoader daySheets = mock(DaySheetLoader.class);
    private final AppointmentDaySheetService acknowledgements = mock(AppointmentDaySheetService.class);
    private final List<AppointmentDaySheetRow> rows = List.of(row(1, "1000"), row(2, "2000"), row(3, "1000"));
    private SecurityInfoManager security;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);
        when(daySheets.load(any(), any())).thenReturn(rows);
        when(acknowledgements.acknowledge(any(), any())).thenAnswer(call -> call.getArgument(0));
        pages = PageServletFixture.with(security, ReportDaySheetController.class,
                () -> new ReportDaySheetController(daySheets, acknowledgements, security, mock(ProviderDao.class)));
    }

    @AfterEach
    void close() {
        pages.close();
    }

    @ParameterizedTest
    @CsvSource({"GET, new, true", "GET, , true", "HEAD, new, true", "GET, all, false"})
    void shouldOnlyRead_whenTheSheetIsOpened(String method, String mode, boolean newOnly) throws Exception {
        MockHttpServletRequest request = sheet(method);
        if (mode != null) {
            request.setParameter("dsmode", mode);
        }

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        assertThat(shown(request).query())
                .isEqualTo(new DaySheetQuery("P1", DAY, DAY, "8", "20", "name", true, newOnly));
        assertThat(shown(request).rows()).isEqualTo(rows);
        assertThat(shown(request).offersAcknowledgement()).isFalse();
        verifyNoInteractions(acknowledgements);
    }

    @ParameterizedTest
    @CsvSource({"new, true", "all, false"})
    void shouldOfferTheAcknowledgement_onlyForNewAppointments(String mode, boolean offered) throws Exception {
        mayWriteAppointments();
        MockHttpServletRequest request = sheet("GET");
        request.setParameter("dsmode", mode);

        pages.send(request);

        assertThat(shown(request).offersAcknowledgement()).isEqualTo(offered);
    }

    @Test
    void shouldAcknowledgeOnlyWhatThePageShowed_andIsStillTheSame() throws Exception {
        mayWriteAppointments();
        MockHttpServletRequest request = acknowledgement("1:1000", "2:1000", "9:1000");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        verify(acknowledgements).acknowledge(List.of(rows.getFirst()), "999998");
        assertThat(shown(request).rows()).containsExactly(rows.getFirst());
        assertThat(shown(request).skipped()).isEqualTo(2);
        assertThat(shown(request).offersAcknowledgement()).isFalse();
    }

    @Test
    void shouldReadTheNewAppointments_whenTheRequestNamesAnotherList() throws Exception {
        mayWriteAppointments();
        MockHttpServletRequest request = acknowledgement("1:1000");
        request.setParameter("dsmode", "all");

        pages.send(request);

        assertThat(shown(request).query().newOnly()).isTrue();
    }

    @Test
    void shouldRefuseTheAcknowledgement_whenTheUserMayNotWriteAppointments() throws Exception {
        MockHttpServletResponse response = pages.send(acknowledgement("1:1000"));

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(daySheets, acknowledgements);
    }

    @ParameterizedTest
    @CsvSource({"GET, " + SHEET, "POST, " + ACKNOWLEDGE})
    void shouldRefuseTheRequest_whenTheUserMayNotReadReports(String method, String address) throws Exception {
        mayWriteAppointments();
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(false);

        assertThat(pages.send(pages.signedIn(method, address)).getStatus()).isEqualTo(403);

        verifyNoInteractions(daySheets, acknowledgements);
    }

    @ParameterizedTest
    @CsvSource({"GET, " + SHEET, "POST, " + ACKNOWLEDGE})
    void shouldRefuseTheRequest_whenNobodyIsSignedIn(String method, String address) throws Exception {
        assertThat(pages.send(pages.request(method, address)).getStatus()).isEqualTo(403);

        verifyNoInteractions(daySheets, acknowledgements);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "2", "one"})
    void shouldRefuseTheAcknowledgement_whenTheListWasCutShort(String count) throws Exception {
        mayWriteAppointments();
        MockHttpServletRequest request = acknowledgement("1:1000");
        request.removeParameter("displayedAppointmentCount");
        if (count != null) {
            request.setParameter("displayedAppointmentCount", count);
        }

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verify(acknowledgements, never()).acknowledge(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "1:1000,2:2000", "name"})
    void shouldRefuseTheAcknowledgement_whenAnAppointmentCannotBeRead(String appointment) throws Exception {
        mayWriteAppointments();

        assertThat(pages.send(acknowledgement(appointment)).getStatus()).isEqualTo(400);

        verify(acknowledgements, never()).acknowledge(any(), any());
    }

    @ParameterizedTest
    @CsvSource({"GET, " + SHEET, "POST, " + ACKNOWLEDGE})
    void shouldRefuseTheRequest_whenNoProviderIsChosen(String method, String address) throws Exception {
        mayWriteAppointments();
        MockHttpServletRequest request = pages.signedIn(method, address);
        request.setParameter("displayedAppointmentCount", "0");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verify(acknowledgements, never()).acknowledge(any(), any());
    }

    @ParameterizedTest
    @CsvSource({"POST, " + SHEET + ", 405", "GET, " + ACKNOWLEDGE + ", 405", "HEAD, " + ACKNOWLEDGE + ", 405"})
    void shouldRefuseTheMethod_whenTheAddressDoesNotHaveIt(String method, String address, int status) throws Exception {
        assertThat(pages.send(pages.signedIn(method, address)).getStatus()).isEqualTo(status);

        verify(security, never()).hasPrivilege(any(), anyString(), anyString(), any());
        verifyNoInteractions(daySheets, acknowledgements);
    }

    @Test
    void shouldRefuseTheRequestOfAnOldPage_insteadOfShowingAListThatNobodyAcknowledged() throws Exception {
        MockHttpServletRequest request = sheet("GET");
        request.setParameter("acknowledge", "true");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
    }

    private void mayWriteAppointments() {
        when(security.hasPrivilege(any(), eq("_appointment"), eq("w"), isNull())).thenReturn(true);
    }

    private MockHttpServletRequest sheet(String method) {
        return withQuery(pages.signedIn(method, SHEET));
    }

    private MockHttpServletRequest acknowledgement(String... appointments) {
        MockHttpServletRequest request = withQuery(pages.signedIn("POST", ACKNOWLEDGE));
        request.setParameter("displayedAppointment", appointments);
        request.setParameter("displayedAppointmentCount", String.valueOf(appointments.length));
        return request;
    }

    private static MockHttpServletRequest withQuery(MockHttpServletRequest request) {
        request.setParameter("provider_no", "P1");
        request.setParameter("sdate", DAY);
        request.setParameter("edate", DAY);
        request.setParameter("sTime", "8");
        request.setParameter("eTime", "20");
        request.setParameter("orderby", "name");
        request.setParameter("rosteredStatus", "true");
        return request;
    }

    private static DaySheetViewModel shown(MockHttpServletRequest request) {
        return (DaySheetViewModel) request.getAttribute("daySheet");
    }

    private static AppointmentDaySheetRow row(int id, String version) {
        return new AppointmentDaySheetRow(null, null, DAY, "P1", null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, id, version);
    }
}
