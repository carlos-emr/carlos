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
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.EChartDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterWindowDao;
import io.github.carlos_emr.carlos.commn.model.EChart;
import io.github.carlos_emr.carlos.encounter.pageUtil.EChartRevisionPersister.Outcome;
import io.github.carlos_emr.carlos.encounter.pageUtil.EChartRevisionPersister.Result;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.server.ResponseStatusException;

import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The legacy encounter editor's save ({@code /encounter/SaveEncounter2}) binds the patient, the
 * revision and the appointment to the submitting chart window (issue #4673). It used to take the
 * patient, the entry metadata and the revision from the login-wide {@code EctSessionBean} and the
 * session's {@code eChartID}, both rewritten whenever another chart was entered, so saving A's
 * editor after opening B appended A's text to B's chart and signed B's appointment.
 *
 * <p>Each refusal is checked to happen before any write: the revision persister and the layout
 * are never touched and the shared bean keeps its contents. The database behaviour of an
 * historical persister is covered by {@link EChartRevisionPersisterIntegrationTest}. Modern mode
 * refuses all legacy write buttons with 410; Exit still stores its own entry provider's layout.</p>
 *
 * @since 2026-10-16
 */
@Tag("unit")
@Tag("encounter")
@DisplayName("Legacy encounter save patient isolation")
class EctSaveEncounterPatientIsolationUnitTest {
    private static final String A = "900001";
    private static final String B = "900002";

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final EChartRevisionPersister persister = mock(EChartRevisionPersister.class);
    private final EncounterLayoutPersister layouts = mock(EncounterLayoutPersister.class);
    private final EChartDao eChartDao = mock(EChartDao.class);
    private final EncounterWindowDao encounterWindowDao = mock(EncounterWindowDao.class);
    private final LoggedInInfo login = mock(LoggedInInfo.class);
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private EctSessionBean other;

    @BeforeEach
    void openAThenEnterB() {
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(eq(login), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(eq(login), anyInt())).thenReturn(true);
        MockHttpSession session = new MockHttpSession();
        LoggedInInfo.setLoggedInInfoIntoSession(session, login);
        session.setAttribute("userfirstname", "Casey");
        session.setAttribute("userlastname", "Clinician");
        request = new MockHttpServletRequest();
        request.setSession(session);
        response = new MockHttpServletResponse();

        // A's legacy editor was opened first; B was entered afterwards, so the login-wide bean is B's.
        EctSessionBean aEntry = entry(A, "111111", "777");
        EncounterPatientContext.rememberEncounter(request, aEntry);
        other = entry(B, "222222", "888");
        other.eChartId = "5002";
        other.encounter = "B's encounter";
        other.status = "t";
        session.setAttribute("EctSessionBean", other);
        session.setAttribute("eChartID", "5002");
        request.removeAttribute("EctSessionBean");

        request.setMethod("POST");
        request.setParameter("demographicNo", A);
        request.setParameter("eChartId", "5001");
        request.setParameter("appointment_no", "777");
        request.setParameter("btnPressed", "Sign,Save and Exit");
        request.setParameter("shTextarea", "A social");
        request.setParameter("fhTextarea", "A family");
        request.setParameter("mhTextarea", "A medical");
        request.setParameter("ocTextarea", "A concerns");
        request.setParameter("reTextarea", "A reminders");
        request.setParameter("enTextarea", "A's encounter");
        request.setParameter("subject", "A reason");
        request.setParameter("rowOneSize", "60");
        request.setParameter("rowTwoSize", "60");
        request.setParameter("rowThreeSize", "378");
        request.setParameter("presBoxSize", "30");
    }

    @Test
    @DisplayName("should reject GET before any write")
    void shouldRejectGet_beforeAnyWrite() throws Exception {
        request.setMethod("GET");

        assertThat(execute()).isNull();

        assertThat(response.getStatus()).isEqualTo(405);
        assertRefusedWithoutWrites();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"missing", "malformed", "zero", "conflicting aliases", "conflicting repeats"})
    @DisplayName("should reject a missing, invalid or conflicting patient before any write")
    void shouldRejectPatient_whenMissingInvalidOrConflicting(String variant) throws Exception {
        request.removeParameter("demographicNo");
        switch (variant) {
            case "malformed" -> request.setParameter("demographicNo", "A");
            case "zero" -> request.setParameter("demographicNo", "0");
            case "conflicting aliases" -> {
                request.setParameter("demographicNo", A);
                request.setParameter("demographic_no", B);
            }
            case "conflicting repeats" -> request.setParameter("demographicNo", A, B);
            default -> {
                // "missing": the request names no patient at all.
            }
        }

        assertThat(execute()).isNull();

        assertThat(response.getStatus()).isEqualTo(400);
        assertRefusedWithoutWrites();
    }

    @Test
    @DisplayName("should refuse a patient the user may not write before any write")
    void shouldRefuse_whenPatientWriteIsDenied() {
        when(security.hasPrivilege(login, "_demographic", "w", A)).thenReturn(false);

        assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        assertRefusedWithoutWrites();
    }

    @Test
    @DisplayName("should refuse a patient whose record is restricted from the user before any write")
    void shouldRefuse_whenPatientRecordIsRestricted() {
        when(security.isAllowedAccessToPatientRecord(login, Integer.parseInt(A))).thenReturn(false);

        assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        assertRefusedWithoutWrites();
    }

    @Test
    @DisplayName("should refuse a chart write the editor would not offer the user before any write")
    void shouldRefuseSave_whenChartWriteIsDenied() {
        // The editor shows Save and the Sign buttons only with _eChart write.
        when(security.hasPrivilege(login, "_eChart", "w", A)).thenReturn(false);

        assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_eChart)");

        assertRefusedWithoutWrites();
    }

    @Test
    @DisplayName("should refuse Verify and Sign without the verify privilege before any write")
    void shouldRefuseVerify_whenVerifyPrivilegeIsDenied() {
        request.setParameter("btnPressed", "Verify and Sign");
        when(security.hasPrivilege(login, "_eChart.verifyButton", "w", A)).thenReturn(false);

        assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_eChart.verifyButton)");

        assertRefusedWithoutWrites();
    }

    @Test
    @DisplayName("should still let Exit store the layout without chart write")
    void shouldExit_whenChartWriteIsDenied() throws Exception {
        request.setParameter("btnPressed", "Exit");
        when(security.hasPrivilege(login, "_eChart", "w", A)).thenReturn(false);

        assertThat(execute()).isEqualTo("encounter/close");

        verifyNoInteractions(persister);
        verify(layouts).save(argThat(layout -> "111111".equals(layout.getProviderNo())
                && layout.getRowThreeSize() == 378));
    }

    @ParameterizedTest(name = "btnPressed={0}")
    @ValueSource(strings = {"", "Delete", "Sign"})
    @DisplayName("should reject an unknown button before any write")
    void shouldRejectButton_whenUnknown(String button) throws Exception {
        request.setParameter("btnPressed", button);

        assertThat(execute()).isNull();

        assertThat(response.getStatus()).isEqualTo(400);
        assertRefusedWithoutWrites();
    }

    @Test
    @DisplayName("should reject a request without a button before any write")
    void shouldRejectButton_whenMissing() throws Exception {
        request.removeParameter("btnPressed");

        assertThat(execute()).isNull();

        assertThat(response.getStatus()).isEqualTo(400);
        assertRefusedWithoutWrites();
    }

    @ParameterizedTest(name = "{0}={1}")
    @org.junit.jupiter.params.provider.CsvSource({"eChartId,latest", "eChartId,-4", "appointment_no,7e2", "appointment_no,99999999999"})
    @DisplayName("should reject a malformed revision or appointment before any write")
    void shouldRejectIdentifier_whenMalformed(String parameter, String value) throws Exception {
        request.setParameter(parameter, value);

        assertThat(execute()).isNull();

        assertThat(response.getStatus()).isEqualTo(400);
        assertRefusedWithoutWrites();
    }

    @ParameterizedTest(name = "button={0}, revision={1}, ajax={2}")
    @MethodSource("retiredWrites")
    @DisplayName("should retire all legacy write buttons without touching either patient's data")
    void shouldRefuseLegacyWrite_whenModernChartIsMandatory(String button, String revision, boolean ajax)
            throws Exception {
        request.setParameter("btnPressed", button);
        if ("missing".equals(revision)) request.removeParameter("eChartId");
        else request.setParameter("eChartId", revision);
        if (ajax) request.setParameter("submitMethod", "ajax");

        assertThat(execute()).isNull();

        assertThat(response.getStatus()).isEqualTo(410);
        assertThat(response.getErrorMessage()).contains("modern chart");
        assertThat(request.getAttribute("refreshOpener")).isNull();
        assertThat(request.getAttribute("unsavedEncounter")).isNull();
        assertRefusedWithoutWrites();
    }

    static Stream<Arguments> retiredWrites() {
        return Stream.of("Save", "AutoSave", "Sign,Save and Exit", "Sign,Save and Bill", "Verify and Sign", "Split Chart")
                .flatMap(button -> Stream.of("", "5001", "5002", "missing")
                        .flatMap(revision -> Stream.of(false, true)
                                .map(ajax -> Arguments.of(button, revision, ajax))));
    }

    @Test
    @DisplayName("should close without saving and keep the layout of A's entry provider on Exit")
    void shouldCloseWithoutSaving_whenExitIsPressed() throws Exception {
        request.setParameter("btnPressed", "Exit");
        request.removeParameter("eChartId");

        assertThat(execute()).isEqualTo("encounter/close");

        verifyNoInteractions(persister);
        verify(layouts).save(argThat(layout -> "111111".equals(layout.getProviderNo())
                && layout.getRowThreeSize() == 378));
        assertSharedBeanUnchanged();
    }

    @Test
    @DisplayName("should keep the editor's own visit after a save when the patient was entered again from another")
    void shouldKeepSubmittedVisit_whenPatientWasEnteredAgainForAnotherVisit() {
        // A's remembered entry is the latest of any of A's windows: here one opened from visit 779.
        EctSessionBean latest = entry(A, "111111", "779");
        latest.reason = "Another visit";
        latest.appointmentDate = "2026-10-20";
        Date visitDay = new GregorianCalendar(2026, Calendar.OCTOBER, 16).getTime();

        EctSaveEncounterController.keepSubmittedVisit(latest,
                new Result(Outcome.SAVED, savedRevision(A, 5003), false, 777, visitDay), "A reason");

        assertThat(latest.appointmentNo).isEqualTo("777");
        assertThat(latest.appointmentDate).isEqualTo("2026-10-16");
        assertThat(latest.reason).isEqualTo("A reason");
    }

    @Test
    @DisplayName("should keep no visit, dated today, after a save from an editor that had none")
    void shouldKeepNoVisit_whenEditorHadNone() {
        // A's remembered entry is another window's visit of A, on another day.
        EctSessionBean latest = entry(A, "111111", "779");
        latest.appointmentDate = "2026-10-20";
        String before = java.time.LocalDate.now().toString();

        EctSaveEncounterController.keepSubmittedVisit(latest,
                new Result(Outcome.SAVED, savedRevision(A, 5003), false, null, null), "");

        assertThat(latest.appointmentNo).isNull();
        // Today, as a chart opened without an appointment is dated: never the other visit's day,
        // which Sign, Save and Bill would put on this bill.
        assertThat(latest.appointmentDate).isIn(before, java.time.LocalDate.now().toString());
        assertThat(latest.reason).isEmpty();
    }

    /**
     * Sign, Save and Bill hands the bill form the save's own appointment, or "0" for none: the
     * form's physician and form switches send it back to the bill setup, which takes digits only,
     * so a missing appointment would have refused the switch with 400.
     */
    @Test
    @DisplayName("should hand the bill form the save's appointment, or 0 for none")
    void shouldHandTheBillDigits_whenTheSaveHasNoAppointment() {
        assertThat(EctSaveEncounterController.billAppointmentNo(
                new Result(Outcome.SAVED, savedRevision(A, 5003), false, null, null))).isEqualTo("0");
        assertThat(EctSaveEncounterController.billAppointmentNo(
                new Result(Outcome.SAVED, savedRevision(A, 5003), true, 777, null))).isEqualTo("777");
    }

    private String execute() throws Exception {
        try (var _ = mockStatic(LogAction.class)) {
            return PageRequests.answer(
                    new EctSaveEncounterController(security, persister, layouts, eChartDao, encounterWindowDao,
                            mock(ProviderDao.class)),
                    "save", security, request, response);
        } catch (ResponseStatusException refused) {
            response.setStatus(refused.getStatusCode().value());
            return null;
        }
    }

    private void assertRefusedWithoutWrites() {
        verifyNoInteractions(persister, layouts);
        assertSharedBeanUnchanged();
    }

    private void assertSharedBeanUnchanged() {
        assertThat(request.getSession().getAttribute("EctSessionBean")).isSameAs(other);
        assertThat(other.demographicNo).isEqualTo(B);
        assertThat(other.eChartId).isEqualTo("5002");
        assertThat(other.encounter).isEqualTo("B's encounter");
        assertThat(other.socialHistory).isNull();
        assertThat(other.eChartTimeStamp).isNull();
        assertThat(request.getSession().getAttribute("eChartID")).isEqualTo("5002");
    }

    private static EctSessionBean entry(String patient, String provider, String appointment) {
        EctSessionBean bean = new EctSessionBean();
        bean.demographicNo = patient;
        bean.providerNo = provider;
        bean.curProviderNo = provider;
        bean.userName = patient.equals(A) ? "A user" : "B user";
        bean.appointmentNo = appointment;
        bean.appointmentDate = "2026-10-16";
        bean.reason = patient.equals(A) ? "A reason" : "B reason";
        return bean;
    }

    private static EChart savedRevision(String patient, int id) {
        EChart chart = new EChart();
        chart.setId(id);
        chart.setDemographicNo(Integer.parseInt(patient));
        return chart;
    }
}
