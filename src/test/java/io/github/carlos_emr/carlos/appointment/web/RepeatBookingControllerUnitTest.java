/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.appointment.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.appointment.service.RecurringAppointmentService;
import io.github.carlos_emr.carlos.appointment.service.RecurringAppointmentService.Operation;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("unit")
@Tag("appointment")
@DisplayName("Repeats of an appointment")
class RepeatBookingControllerUnitTest {
    private static final String PAGE = "/appointment/appointmenteditrepeatbooking";
    private static final String OF_A_NEW_ONE = "/appointment/appointmentrepeatbooking";
    private static final String VIEW = "/WEB-INF/jsp/appointment/appointmenteditrepeatbooking.jsp";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final RecurringAppointmentService repeats = mock(RecurringAppointmentService.class);
    private PageServletFixture servlet;

    @BeforeEach
    void startServlet() {
        when(rights.hasPrivilege(any(), eq("_appointment"), any(), isNull())).thenReturn(true);
        servlet = PageServletFixture.with(rights, RepeatBookingController.class,
                () -> new RepeatBookingController(repeats, rights));
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
    }

    private MockHttpServletRequest request(String method, String address) {
        MockHttpServletRequest request = servlet.signedIn(method, address);
        request.addPreferredLocale(Locale.ENGLISH);
        request.setParameter("provider_no", "101");
        request.setParameter("appointment_date", "2031-01-31");
        return request;
    }

    private MockHttpServletRequest filled(String operation) {
        MockHttpServletRequest request = request("POST", PAGE + operation);
        request.setParameter("appointment_no", "61");
        request.setParameter("everyNum", "2");
        request.setParameter("everyUnit", "week");
        request.setParameter("endDate", "14/03/2031");
        return request;
    }

    @ParameterizedTest
    @CsvSource({"GET," + PAGE, "POST," + PAGE, "GET," + OF_A_NEW_ONE, "POST," + OF_A_NEW_ONE})
    void shouldShowAnEmptyChoice_forTheFormThatOpensThePage(String method, String address) throws Exception {
        MockHttpServletRequest request = request(method, address);

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(VIEW);

        assertThat(request.getAttribute("stored")).isEqualTo(false);
        assertThat(request.getAttribute("everyNum")).isNull();
        assertThat(request.getAttribute("everyUnit")).isEqualTo("day");
        assertThat(request.getAttribute("endDate")).as("a month after the appointment").isEqualTo("28/02/2031");
        assertThat(request.getAttribute("applied")).isNull();
        verifyNoInteractions(repeats);
    }

    @Test
    void shouldEndToday_whenTheFormNamesNoDateOfAnAppointment() throws Exception {
        MockHttpServletRequest request = request("GET", PAGE);
        request.setParameter("appointment_date", "soon");

        servlet.send(request);

        assertThat(request.getAttribute("endDate")).isIn(
                List.of(LocalDate.now(), LocalDate.now().minusDays(1)).stream()
                        .map(day -> day.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))).toList());
    }

    @Test
    void shouldAskForTheRightToChange_whenTheAppointmentIsStored() throws Exception {
        MockHttpServletRequest request = request("POST", PAGE);
        request.setParameter("appointment_no", "61");
        servlet.send(request);
        assertThat(request.getAttribute("stored")).isEqualTo(true);
        when(rights.hasPrivilege(any(), eq("_appointment"), eq("u"), isNull())).thenReturn(false);

        assertThat(servlet.send(request).getStatus()).isEqualTo(403);
        assertThat(servlet.send(request("POST", PAGE)).getForwardedUrl()).isEqualTo(VIEW);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Add", "Update", "Cancel", "Delete"})
    void shouldRefuseEverybody_whoMayOnlyReadTheSchedule(String operation) throws Exception {
        when(rights.hasPrivilege(any(), any(), any(), any())).thenAnswer(call -> "r".equals(call.getArgument(2)));

        assertThat(servlet.send(filled(operation)).getStatus()).isEqualTo(403);
        verifyNoInteractions(repeats);
    }

    @ParameterizedTest
    @CsvSource({"GET,Add", "HEAD,Add", "GET,Update", "GET,Cancel", "GET,Delete", "HEAD,Delete"})
    void shouldChangeNothing_withoutAPost(String method, String operation) throws Exception {
        MockHttpServletResponse response = servlet.send(request(method, PAGE + operation));

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(repeats);
    }

    @ParameterizedTest
    @ValueSource(strings = {PAGE, OF_A_NEW_ONE})
    void shouldRefuseTheFieldThatNamedTheAction_atTheAddressOfThePage(String address) throws Exception {
        MockHttpServletRequest request = request("POST", address);
        request.setParameter("groupappt", "Group Delete");

        assertThat(servlet.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(repeats);
    }

    @ParameterizedTest
    @CsvSource({"Add,ADD,created", "Update,UPDATE,updated", "Cancel,CANCEL,cancelled", "Delete,DELETE,deleted"})
    void shouldApplyTheOperationOfTheAddress_andSayHowManyItChanged(String address, Operation operation, String done)
            throws Exception {
        MockHttpServletRequest request = filled(address);
        request.getSession().setAttribute("programId_oscarView", "10016");
        when(repeats.apply(any(), any(), any(), any(), anyInt())).thenReturn(3);

        MockHttpServletResponse response = servlet.send(request);

        verify(repeats).apply(any(LoggedInInfo.class), eq(operation),
                eq(new AppointmentForm(61, null, "101", null, "2031-01-31", null, null, null, null, null, null, null, null,
                        null, null, null, null, null, null, null)),
                eq(new RecurrenceForm(2, "week", "14/03/2031")), eq(10016));
        assertThat(response.getForwardedUrl()).isEqualTo(VIEW);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute("applied")).isEqualTo(true);
        assertThat(request.getAttribute("message")).isEqualTo("3 appointment(s) " + done + ".");
    }

    @Test
    void shouldSayThatTheRepeatsExist_whenNoneWasCreated() throws Exception {
        MockHttpServletRequest request = filled("Add");

        servlet.send(request);

        assertThat(request.getAttribute("message"))
                .isEqualTo("No appointments created: repeats already exist for the selected dates.");
    }

    @Test
    void shouldShowTheReasonAndKeepTheChoice_whenTheFormIsRefused() throws Exception {
        MockHttpServletRequest request = filled("Update");
        when(repeats.apply(any(), any(), any(), any(), anyInt())).thenThrow(new IllegalArgumentException("Choose a time."));

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(VIEW);

        assertThat(request.getAttribute("message")).isEqualTo("Choose a time.");
        assertThat(request.getAttribute("applied")).isNull();
        assertThat(request.getAttribute("stored")).isEqualTo(true);
        assertThat(request.getAttribute("everyNum")).isEqualTo(2);
        assertThat(request.getAttribute("everyUnit")).isEqualTo("week");
        assertThat(request.getAttribute("endDate")).isEqualTo("14/03/2031");
    }

    @Test
    void shouldAnswer409_whenTheAppointmentChangedSinceTheFormWasOpened() throws Exception {
        MockHttpServletRequest request = filled("Update");
        when(repeats.apply(any(), any(), any(), any(), anyInt()))
                .thenThrow(new AppointmentUpdateException(AppointmentUpdateException.Reason.STALE_VERSION));

        MockHttpServletResponse response = servlet.send(request);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getForwardedUrl()).isEqualTo(VIEW);
        assertThat((String) request.getAttribute("message")).isNotBlank();
        assertThat(request.getAttribute("applied")).isNull();
    }

    static Stream<RuntimeException> refusals() {
        return Stream.of(new SecurityException("missing required sec object (_appointment d)"),
                new RestForbiddenException("Appointment access denied"));
    }

    @ParameterizedTest
    @MethodSource("refusals")
    void shouldAnswer403_whenTheServiceFindsARightMissing(RuntimeException refusal) throws Exception {
        when(repeats.apply(any(), any(), any(), any(), anyInt())).thenThrow(refusal);

        assertThat(servlet.send(filled("Delete")).getStatus()).isEqualTo(403);
    }

    @Test
    void shouldSayThatNothingWasSaved_andKeepTheTextOfTheFailureOutOfPageAndLog() throws Exception {
        MockHttpServletRequest request = filled("Add");
        when(repeats.apply(any(), any(), any(), any(), anyInt()))
                .thenThrow(new IllegalStateException("could not insert FAKE-Patient"));

        try (LogCapture log = LogCapture.forLogger(RepeatBookingController.class)) {
            assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(VIEW);
            assertThat(log.messages()).singleElement().asString().contains("IllegalStateException").doesNotContain("FAKE-Patient");
        }
        assertThat((String) request.getAttribute("message")).contains("No changes were saved").doesNotContain("FAKE-Patient");
        assertThat(request.getAttribute("applied")).isNull();
    }

    @Test
    void shouldAnswer400_forANumberThatIsNone() throws Exception {
        MockHttpServletRequest request = filled("Delete");
        request.setParameter("appointment_no", "61 OR 1=1");

        assertThat(servlet.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(repeats);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "1.5", "99999999999", "1,2", "2days"})
    void shouldShowTheFormAgain_whenEveryNumCannotBeRead(String badEveryNum) throws Exception {
        MockHttpServletRequest request = filled("Add");
        request.setParameter("everyNum", badEveryNum);

        MockHttpServletResponse response = servlet.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(VIEW);
        String expected = "The value in the field \"Every\" could not be read.";
        assertThat(request.getAttribute("fieldErrors")).isEqualTo(Map.of("everyNum", List.of(expected)));
        assertThat(request.getAttribute("message")).isEqualTo(expected);
        assertThat(request.getAttribute("fieldErrors").toString()).doesNotContain(badEveryNum);
        assertThat(request.getAttribute("stored")).isEqualTo(true);
        assertThat(request.getAttribute("everyNum")).isNull();
        assertThat(request.getAttribute("everyUnit")).isEqualTo("week");
        assertThat(request.getAttribute("endDate")).isEqualTo("14/03/2031");
        assertThat(request.getAttribute("applied")).isNull();
        verifyNoInteractions(repeats);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void shouldShowTheFormAgain_whenEveryNumIsMissing(String missingEveryNum) throws Exception {
        MockHttpServletRequest request = filled("Add");
        if (missingEveryNum == null) {
            request.removeParameter("everyNum");
        } else {
            request.setParameter("everyNum", missingEveryNum);
        }

        MockHttpServletResponse response = servlet.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(VIEW);
        assertThat(request.getAttribute("fieldErrors")).isEqualTo(Map.of("everyNum", List.of("Every is required")));
        assertThat(request.getAttribute("message")).isEqualTo("Every is required");
        assertThat(request.getAttribute("everyNum")).isNull();
        assertThat(request.getAttribute("everyUnit")).isEqualTo("week");
        assertThat(request.getAttribute("endDate")).isEqualTo("14/03/2031");
        verifyNoInteractions(repeats);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "0", "12"})
    void shouldShowTheFormAgain_whenEveryNumIsOutOfRange(String outOfRange) throws Exception {
        MockHttpServletRequest request = filled("Update");
        request.setParameter("everyNum", outOfRange);

        MockHttpServletResponse response = servlet.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(VIEW);
        assertThat(request.getAttribute("fieldErrors")).isEqualTo(Map.of("everyNum", List.of("Every is invalid")));
        assertThat(request.getAttribute("message")).isEqualTo("Every is invalid");
        assertThat(request.getAttribute("everyNum")).isEqualTo(Integer.valueOf(outOfRange));
        assertThat(request.getAttribute("everyUnit")).isEqualTo("week");
        assertThat(request.getAttribute("endDate")).isEqualTo("14/03/2031");
        assertThat(request.getAttribute("stored")).isEqualTo(true);
        assertThat(request.getAttribute("applied")).isNull();
        verifyNoInteractions(repeats);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "NULL,How often? is required",
            "'',How often? is required",
            "'   ',How often? is required",
            "fortnight,How often? is invalid",
            "DAY,How often? is invalid"
    }, nullValues = "NULL")
    void shouldShowTheFormAgain_whenEveryUnitIsMissingOrUnknown(String everyUnit, String expected) throws Exception {
        MockHttpServletRequest request = filled("Add");
        if (everyUnit == null) {
            request.removeParameter("everyUnit");
        } else {
            request.setParameter("everyUnit", everyUnit);
        }

        MockHttpServletResponse response = servlet.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(VIEW);
        assertThat(request.getAttribute("fieldErrors")).isEqualTo(Map.of("everyUnit", List.of(expected)));
        assertThat(request.getAttribute("message")).isEqualTo(expected);
        assertThat(request.getAttribute("everyNum")).isEqualTo(2);
        assertThat(request.getAttribute("endDate")).isEqualTo("14/03/2031");
        verifyNoInteractions(repeats);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "NULL,End on is required",
            "'',End on is required",
            "'   ',End on is required",
            "2031-03-14,The date of End on is invalid",
            "soon,The date of End on is invalid",
            "1/3/2031,The date of End on is invalid"
    }, nullValues = "NULL")
    void shouldShowTheFormAgain_whenEndDateIsMissingOrMalformed(String endDate, String expected) throws Exception {
        MockHttpServletRequest request = filled("Add");
        if (endDate == null) {
            request.removeParameter("endDate");
        } else {
            request.setParameter("endDate", endDate);
        }

        MockHttpServletResponse response = servlet.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(VIEW);
        assertThat(request.getAttribute("fieldErrors")).isEqualTo(Map.of("endDate", List.of(expected)));
        assertThat(request.getAttribute("message")).isEqualTo(expected);
        assertThat(request.getAttribute("everyNum")).isEqualTo(2);
        assertThat(request.getAttribute("everyUnit")).isEqualTo("week");
        verifyNoInteractions(repeats);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Add", "Update", "Cancel"})
    void shouldAnswer403BeforeValidating_whenTheUserLacksTheUpdateRight(String operation) throws Exception {
        when(rights.hasPrivilege(any(), eq("_appointment"), eq("u"), isNull())).thenReturn(false);
        MockHttpServletRequest request = filled(operation);
        request.setParameter("everyNum", "abc");

        assertThat(servlet.send(request).getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("fieldErrors")).isNull();
        assertThat(request.getAttribute("message")).isNull();
        verifyNoInteractions(repeats);
    }

    @Test
    void shouldAnswer403BeforeValidating_whenTheUserLacksTheDeleteRight() throws Exception {
        when(rights.hasPrivilege(any(), eq("_appointment"), eq("d"), isNull())).thenReturn(false);
        MockHttpServletRequest request = filled("Delete");
        request.setParameter("everyNum", "abc");

        assertThat(servlet.send(request).getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("fieldErrors")).isNull();
        assertThat(request.getAttribute("message")).isNull();
        verifyNoInteractions(repeats);
    }

    @ParameterizedTest
    @CsvSource({"1,day", "11,year"})
    void shouldApplyTheOperation_atTheRecurrenceBoundaries(String everyNum, String everyUnit) throws Exception {
        MockHttpServletRequest request = filled("Add");
        request.removeParameter("appointment_no");
        request.setParameter("everyNum", everyNum);
        request.setParameter("everyUnit", everyUnit);
        when(rights.hasPrivilege(any(), eq("_appointment"), eq("u"), isNull())).thenReturn(false);
        when(repeats.apply(any(), any(), any(), any(), anyInt())).thenReturn(2);

        MockHttpServletResponse response = servlet.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute("applied")).isEqualTo(true);
        verify(repeats).apply(any(LoggedInInfo.class), eq(Operation.ADD), any(AppointmentForm.class),
                eq(new RecurrenceForm(Integer.valueOf(everyNum), everyUnit, "14/03/2031")), eq(0));
    }

    @Test
    void shouldAnswer400_whenOpeningThePageWithAnUnreadableEveryNum() throws Exception {
        MockHttpServletRequest request = request("GET", PAGE);
        request.setParameter("everyNum", "abc");

        assertThat(servlet.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(repeats);
    }
}
