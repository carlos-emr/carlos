/*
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
package io.github.carlos_emr.carlos.schedule.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.HScheduleDate;
import io.github.carlos_emr.RscheduleBean;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.ScheduleDateOverrideService;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import java.sql.Date;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.util.WebUtils;

@Tag("unit")
@Tag("schedule")
@DisplayName("One date of a provider's schedule")
class ScheduleDateSaveControllerUnitTest {
    private static final String PROVIDER = "999998";
    private static final String OTHER_PROVIDER = "999997";
    private static final Date DATE = Date.valueOf("2031-05-14");
    private static final String DAY = "2031-05-14";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ScheduleDateOverrideService overrides = mock(ScheduleDateOverrideService.class);
    /** The override as the database holds it. */
    private final AtomicReference<ScheduleDate> committed = new AtomicReference<>();
    /** The days that the calendar of the session draws. */
    private final Hashtable<String, Object> days = new Hashtable<>();
    private PageServletFixture servlet;

    @BeforeEach
    void startServlet() {
        when(rights.hasPrivilege(any(), eq("_appointment"), eq("w"), isNull())).thenReturn(true);
        when(overrides.replaceOverride(any(), any(), any())).thenAnswer(call -> {
            committed.set(call.getArgument(2));
            return true;
        });
        when(overrides.currentOverride(any(), any())).thenAnswer(_ -> committed.get());
        servlet = PageServletFixture.with(rights, ScheduleDateSaveController.class,
                () -> new ScheduleDateSaveController(rights, mock(SiteDao.class), overrides));
        days.put(DAY, new HScheduleDate("0", "c", "before", "", "FAKE"));
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
    }

    private static RscheduleBean rule(String provider, boolean coversDate) {
        return new RscheduleBean(provider, "2031-01-01", "2032-12-31", "1", coversDate ? "4" : "", "",
                "<WED>0900-1700</WED>", "FAKE");
    }

    /** What the popup sends, from a session in which the calendar of the provider is open. */
    private MockHttpServletRequest request(String operation) {
        MockHttpServletRequest request = servlet.signedIn("POST", "/schedule/Date" + operation);
        request.setParameter("provider_no", PROVIDER);
        request.setParameter("date", DAY);
        request.setParameter("available", "1");
        request.setParameter("reason", "Half day");
        request.setParameter("hour", "0800");
        request.getSession().setAttribute("scheduleRscheduleBean", rule(PROVIDER, false));
        request.getSession().setAttribute("scheduleDateBeanProvider", PROVIDER);
        request.getSession().setAttribute("scheduleDateBean", days);
        return request;
    }

    private void shouldRefuse(MockHttpServletRequest request, int status, String reason) throws Exception {
        MockHttpServletResponse response = servlet.send(request);

        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getForwardedUrl()).isNull();
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo(reason);
        verifyNoInteractions(overrides);
        assertThat(shown(DAY).reason).isEqualTo("before");
    }

    private void shouldAnswer(MockHttpServletRequest request) throws Exception {
        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/schedule/scheduledatesave.jsp");
    }

    private HScheduleDate shown(String day) {
        return (HScheduleDate) days.get(day);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Save", "Delete"})
    void shouldRefuseEverybody_withoutTheRightToWriteAppointments(String operation) throws Exception {
        when(rights.hasPrivilege(any(), any(), any(), any())).thenAnswer(call -> !"w".equals(call.getArgument(2)));

        assertThat(servlet.send(request(operation)).getStatus()).isEqualTo(403);
        verifyNoInteractions(overrides);
    }

    @ParameterizedTest
    @CsvSource({"GET,Save", "HEAD,Save", "GET,Delete", "HEAD,Delete"})
    void shouldChangeNothing_byGetOrHead(String method, String operation) throws Exception {
        MockHttpServletRequest request = request(operation);
        request.setMethod(method);

        assertThat(servlet.send(request).getStatus()).isEqualTo(405);
        verifyNoInteractions(overrides);
    }

    /** A popup of an older page sends "Delete" to the address of Save. */
    @ParameterizedTest
    @ValueSource(strings = {"Save", "Delete", ""})
    void shouldRefuseTheNameOfAButton_atTheAddressOfSave(String button) throws Exception {
        MockHttpServletRequest request = request("Save");
        request.setParameter("Submit", button);

        assertThat(servlet.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(overrides);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2031-02-30", "2031-2-29", "2031-13-01", "2031-00-10", "2031-05-00", "14/05/2031", "2031-05-14x"})
    void shouldRefuseADate_thatIsNotInTheCalendar(String date) throws Exception {
        for (String operation : List.of("Save", "Delete")) {
            MockHttpServletRequest request = request(operation);
            request.setParameter("date", date);
            shouldRefuse(request, 400, "error.refusal.scheduleDateInvalid");
        }
    }

    @ParameterizedTest
    @CsvSource({"provider_no,", "provider_no,'  '", "date,", "date,''"})
    void shouldRefuseTheRequest_withoutAProviderOrADate(String field, String value) throws Exception {
        for (String operation : List.of("Save", "Delete")) {
            MockHttpServletRequest request = request(operation);
            if (value == null) {
                request.removeParameter(field);
            } else {
                request.setParameter(field, value);
            }
            shouldRefuse(request, 400, "error.refusal.scheduleDateIncomplete");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "2", "10", "available"})
    void shouldRefuseToSave_withoutAnAvailability(String available) throws Exception {
        MockHttpServletRequest request = request("Save");
        request.setParameter("available", available);
        shouldRefuse(request, 400, "error.refusal.scheduleAvailability");
        request = request("Save");
        request.removeParameter("available");
        shouldRefuse(request, 400, "error.refusal.scheduleAvailability");
    }

    /** Another tab has opened the calendar of another provider since this popup was drawn. */
    @ParameterizedTest
    @CsvSource({"Save,scheduleRscheduleBean", "Delete,scheduleRscheduleBean", "Save,scheduleDateBeanProvider",
        "Delete,scheduleDateBeanProvider"})
    void shouldRefuseTheRequest_whenTheCalendarOfAnotherProviderIsOpen(String operation, String part) throws Exception {
        MockHttpServletRequest request = request(operation);
        request.getSession().setAttribute(part, "scheduleDateBeanProvider".equals(part) ? OTHER_PROVIDER : rule(OTHER_PROVIDER, true));
        shouldRefuse(request, 409, "error.refusal.scheduleCalendarChanged");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Save", "Delete"})
    void shouldRefuseTheRequest_whenNoCalendarIsOpen(String operation) throws Exception {
        MockHttpServletRequest request = request(operation);
        request.getSession().removeAttribute("scheduleRscheduleBean");
        shouldRefuse(request, 409, "error.refusal.scheduleCalendarChanged");
    }

    @Test
    void shouldRefuseToSave_whenTheProviderDoesNotExist() throws Exception {
        when(overrides.replaceOverride(any(), any(), any())).thenReturn(false);
        MockHttpServletRequest request = request("Save");

        assertThat(servlet.send(request).getStatus()).isEqualTo(400);

        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.refusal.scheduleDateIncomplete");
        assertThat(shown(DAY).reason).isEqualTo("before");
        verify(overrides, never()).currentOverride(any(), any());
    }

    @Test
    void shouldStoreTheOverrideAndShowIt_whenItIsSaved() throws Exception {
        shouldAnswer(request("Save"));

        verify(overrides).replaceOverride(eq(PROVIDER), eq(DATE), any());
        assertThat(committed.get().getReason()).isEqualTo("Half day");
        assertThat(committed.get().getAvailable()).isEqualTo('1');
        assertThat(committed.get().getPriority()).isEqualTo('c');
        assertThat(committed.get().getHour()).isEqualTo("0800");
        assertThat(shown(DAY).reason).isEqualTo("Half day");
    }

    /** The popup writes month and day without a zero, and the calendar looks its days up with one. */
    @Test
    void shouldShowTheChange_ofADateWithoutZeros() throws Exception {
        days.clear();
        days.put("2032-02-09", new HScheduleDate("1", "c", "stale", "0800", "FAKE"));
        MockHttpServletRequest request = request("Save");
        request.setParameter("date", "2032-2-9");
        request.setParameter("available", "0");
        shouldAnswer(request);

        verify(overrides).replaceOverride(eq(PROVIDER), eq(Date.valueOf("2032-02-09")), any());
        assertThat(days).containsOnlyKeys("2032-02-09");
        assertThat(shown("2032-02-09").available).isEqualTo("0");

        request = request("Delete");
        request.setParameter("date", "2032-2-9");
        shouldAnswer(request);

        verify(overrides).replaceOverride(PROVIDER, Date.valueOf("2032-02-09"), null);
        assertThat(days).isEmpty();
    }

    @Test
    void shouldFallBackToTheRule_whenTheOverrideIsDeleted() throws Exception {
        MockHttpServletRequest request = request("Delete");
        request.getSession().setAttribute("scheduleRscheduleBean", rule(PROVIDER, true));

        shouldAnswer(request);

        assertThat(committed.get().getPriority()).isEqualTo('b');
        assertThat(committed.get().getAvailable()).isEqualTo('1');
        assertThat(committed.get().getHour()).isEqualTo("0900-1700");
        assertThat(days).doesNotContainKey(DAY);
    }

    @Test
    void shouldLeaveNothing_whenTheRuleDoesNotCoverTheDeletedDate() throws Exception {
        shouldAnswer(request("Delete"));

        verify(overrides).replaceOverride(PROVIDER, DATE, null);
        assertThat(days).doesNotContainKey(DAY);
    }

    /** The calendar passes the check, and then a template in another tab replaces the rule of the session. */
    @Test
    void shouldUseTheRuleOfTheProvider_whenAnotherTabChangesItDuringDelete() throws Exception {
        MockHttpServletRequest request = request("Delete");
        RscheduleBean rule = rule(PROVIDER, true);
        MockHttpSession session = spy((MockHttpSession) request.getSession());
        session.setAttribute("scheduleRscheduleBean", rule);
        doAnswer(call -> {
            rule.setRscheduleBean(OTHER_PROVIDER, "2031-01-01", "2031-12-31", "1", "4", "", "<WED>1200-1300</WED>", "FAKE");
            return call.callRealMethod();
        }).when(session).getAttribute("userlastname");
        request.setSession(session);

        shouldAnswer(request);

        assertThat(rule.provider_no).isEqualTo(OTHER_PROVIDER);
        assertThat(committed.get().getProviderNo()).isEqualTo(PROVIDER);
        assertThat(committed.get().getHour()).isEqualTo("0900-1700");
    }

    /** The second request commits and refreshes the calendar between the commit and the refresh of the first. */
    @Test
    void shouldShowTheLastCommittedOverride_whenAnEarlierSaveRefreshesLast() throws Exception {
        MockHttpServletRequest second = request("Save");
        second.setParameter("reason", "Second save");
        MockHttpServletRequest first = request("Save");
        first.setParameter("reason", "First save");
        first.setSession(second.getSession());
        when(overrides.replaceOverride(any(), any(), any())).thenAnswer(call -> {
            boolean outer = committed.getAndSet(call.getArgument(2)) == null;
            if (outer) {
                shouldAnswer(second);
            }
            return true;
        });

        shouldAnswer(first);

        assertThat(committed.get().getReason()).isEqualTo("Second save");
        assertThat(shown(DAY).reason).isEqualTo("Second save");
    }

    @Test
    void shouldReadTheOverrideBack_underTheMutexOfTheSession() throws Exception {
        MockHttpServletRequest request = request("Save");
        List<Boolean> locked = new ArrayList<>();
        when(overrides.currentOverride(PROVIDER, DATE)).thenAnswer(_ -> {
            locked.add(Thread.holdsLock(WebUtils.getSessionMutex(request.getSession())));
            return committed.get();
        });

        shouldAnswer(request);

        assertThat(locked).containsExactly(true);
    }

    @Test
    void shouldAcknowledgeTheSave_whenItCannotBeReadBack() throws Exception {
        when(overrides.currentOverride(any(), any())).thenThrow(new IllegalStateException("synthetic read failure"));
        MockHttpServletRequest request = request("Save");

        shouldAnswer(request);

        assertThat(committed.get().getReason()).isEqualTo("Half day");
        assertThat(shown(DAY).reason).isEqualTo("before");
        assertThat(request.getSession().getAttribute("scheduleDateBeanStale")).isEqualTo(Boolean.TRUE);
    }

    @Test
    void shouldKeepTheCalendar_whenTheOverrideCannotBeReplaced() throws Exception {
        when(overrides.replaceOverride(any(), any(), any())).thenThrow(new IllegalStateException("synthetic failure"));

        MockHttpServletResponse response = servlet.send(request("Delete"));

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(shown(DAY).reason).isEqualTo("before");
    }
}
