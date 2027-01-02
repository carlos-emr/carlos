/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.immunization.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.encounter.immunization.service.ImmunizationSchedulePersister;
import io.github.carlos_emr.carlos.encounter.immunization.service.ImmunizationSchedulePersister.Outcome;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The patient is the one of the request, never the one whose chart the same login entered last in any window
 * (issue #4673). The author is the user who is signed in.
 *
 * @since 2026-10-16
 */
@Tag("unit")
@Tag("prevention")
@DisplayName("Immunization schedule of a patient")
class ImmunizationScheduleControllerUnitTest {

    private static final String AREA = "/encounter/immunization/";
    private static final int A = 900001;
    private static final int B = 900002;
    private static final String SCHEDULE_OF_A = "/carlos/encounter/immunization/loadSchedule?demographic_no=" + A;

    private final ImmunizationSchedulePersister schedules = mock(ImmunizationSchedulePersister.class);
    private final ImmunizationScheduleViewModelAssembler viewModels = mock(ImmunizationScheduleViewModelAssembler.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final CarlosImmunizationScheduleViewModel scheduleVm = new CarlosImmunizationScheduleViewModel(
            String.valueOf(A), "FAKE-Last", "Test", "F", "40", 5, false,
            "/carlos/encounter/immunization/loadConfig?demographic_no=" + A,
            "/carlos/encounter/immunization/showAllSets?demographic_no=" + A,
            "/carlos/encounter/immunization/ViewScheduleEdit",
            "/carlos/encounter/immunization/deleteScheduleSet",
            "/carlos/encounter/immunization/restoreScheduleSet",
            List.of());
    private final CarlosImmunizationScheduleConfigViewModel configVm = new CarlosImmunizationScheduleConfigViewModel(
            String.valueOf(A), "FAKE-Last", "Test", "F", "40",
            "/carlos/encounter/immunization/loadSchedule?demographic_no=" + A,
            "/carlos/encounter/immunization/config/initConfig",
            List.of());
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void open() {
        when(rights.hasPrivilege(any(), anyString(), anyString(), ArgumentMatchers.<String>any())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        when(viewModels.assembleSchedule(any(), eq(String.valueOf(A)), anyString(), anyBoolean()))
                .thenReturn(Optional.of(scheduleVm));
        when(viewModels.assembleScheduleConfig(any(), eq(String.valueOf(A)), anyString()))
                .thenReturn(configVm);
        answerWith(Outcome.STORED);
        pages = PageServletFixture.with(rights, ImmunizationScheduleController.class,
                () -> new ImmunizationScheduleController(rights, schedules, viewModels));
    }

    private void answerWith(Outcome outcome) {
        when(schedules.addSets(anyInt(), any(), any())).thenReturn(outcome);
        when(schedules.save(anyInt(), any(), anyInt(), any())).thenReturn(outcome);
        when(schedules.markSet(anyInt(), any(), anyInt(), anyInt(), anyBoolean())).thenReturn(outcome);
    }

    @AfterEach
    void close() {
        pages.close();
    }

    /** @param parameters name and value in turn; a name can be repeated */
    private MockHttpServletResponse send(String method, String address, Object... parameters) throws Exception {
        request = pages.signedIn(method, AREA + address);
        EctSessionBean lastChart = new EctSessionBean();
        lastChart.demographicNo = String.valueOf(B);
        lastChart.providerNo = "222222";
        request.getSession().setAttribute("EctSessionBean", lastChart);
        for (int i = 0; i < parameters.length; i += 2) {
            request.addParameter(parameters[i].toString(), parameters[i + 1].toString());
        }
        return pages.send(request);
    }

    // The pages

    @ParameterizedTest
    @CsvSource({"loadSchedule,Schedule,false", "showAllSets,Schedule,true", "loadConfig,ScheduleConfig,false"})
    void shouldShowThePage_withItsAssembledViewModel(String address, String page, boolean showDeleted) throws Exception {
        assertThat(send("GET", address, "demographic_no", A).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/encounter/immunization/" + page + ".jsp");
        if (address.equals("loadConfig")) {
            assertThat(request.getAttribute("page")).isSameAs(configVm);
            verify(viewModels).assembleScheduleConfig(any(), eq(String.valueOf(A)), anyString());
        } else {
            assertThat(request.getAttribute("page")).isSameAs(scheduleVm);
            verify(viewModels).assembleSchedule(any(), eq(String.valueOf(A)), anyString(), eq(showDeleted));
        }
        assertThat(send("POST", address, "demographic_no", A).getStatus()).isEqualTo(405);
    }

    @Test
    void shouldRedirectToLoadConfig_whenPatientHasNoSchedule() throws Exception {
        when(viewModels.assembleSchedule(any(), eq(String.valueOf(A)), anyString(), eq(false)))
                .thenReturn(Optional.empty());

        MockHttpServletResponse response = send("GET", "loadSchedule", "demographic_no", A);

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/encounter/immunization/loadConfig?demographic_no=" + A);
    }

    @ParameterizedTest
    @ValueSource(strings = {"loadSchedule", "showAllSets", "loadConfig"})
    void shouldRefuseThePage_withoutChartReadRight(String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_eChart"), eq("r"), isNull())).thenReturn(false);

        assertThat(send("GET", address, "demographic_no", A).getStatus()).isEqualTo(403);
        verifyNoInteractions(viewModels);
    }

    @ParameterizedTest
    @ValueSource(strings = {"loadSchedule", "showAllSets", "loadConfig"})
    void shouldRefuseThePage_withoutExactlyOnePatient(String address) throws Exception {
        assertThat(send("GET", address).getStatus()).isEqualTo(400);
        assertThat(send("GET", address, "demographic_no", "x").getStatus()).isEqualTo(400);
        assertThat(send("GET", address, "demographic_no", A, "demographicNo", B).getStatus()).isEqualTo(400);
        verifyNoInteractions(viewModels);
    }

    // Rights and methods

    @ParameterizedTest
    @ValueSource(strings = {"saveConfig", "saveSchedule", "deleteScheduleSet", "restoreScheduleSet"})
    void shouldAnswerPostOnly_forAChange(String address) throws Exception {
        for (String method : List.of("GET", "HEAD")) {
            assertThat(send(method, address, "demographic_no", A, "scheduleVersion", 5, "tblSet", 0, "chkSet", 11)
                    .getStatus()).isEqualTo(405);
        }
        verifyNoInteractions(schedules);
    }

    @ParameterizedTest
    @CsvSource({"GET,loadSchedule,_prevention", "GET,showAllSets,_demographic", "GET,loadConfig,_prevention",
        "POST,saveConfig,_demographic", "POST,saveSchedule,_demographic",
        "POST,deleteScheduleSet,_prevention", "POST,restoreScheduleSet,_prevention"})
    void shouldRefuseUser_withoutTheRight(String method, String address, String object) throws Exception {
        when(rights.hasPrivilege(any(), eq(object), eq("w"), isNull())).thenReturn(false);

        assertThat(send(method, address, "demographic_no", A, "scheduleVersion", 5, "tblSet", 0).getStatus())
                .isEqualTo(403);
        verifyNoInteractions(schedules);
    }

    /** The answer to a change is the schedule: who may not see it would get a 403 for something that was stored. */
    @ParameterizedTest
    @ValueSource(strings = {"saveConfig", "saveSchedule"})
    void shouldStoreNothing_whenTheUserMayNotSeeTheScheduleAfterwards(String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_prevention"), eq("w"), isNull())).thenReturn(false);

        assertThat(change(address, "demographic_no", A).getStatus()).isEqualTo(403);
        verifyNoInteractions(schedules);
    }

    @ParameterizedTest
    @CsvSource({"saveConfig,_demographic", "saveSchedule,_demographic",
        "deleteScheduleSet,_prevention", "restoreScheduleSet,_prevention"})
    void shouldRefuseUser_withoutTheRightForThePatient(String address, String object) throws Exception {
        when(rights.hasPrivilege(any(), eq(object), eq("w"), eq(String.valueOf(A)))).thenReturn(false);

        assertThat(change(address, "demographic_no", A).getStatus()).isEqualTo(403);
        verifyNoInteractions(schedules);
    }

    @ParameterizedTest
    @ValueSource(strings = {"saveConfig", "saveSchedule", "deleteScheduleSet", "restoreScheduleSet"})
    void shouldRefuseUser_whoMayNotOpenTheRecord(String address) throws Exception {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(A))).thenReturn(false);

        assertThat(change(address, "demographic_no", A).getStatus()).isEqualTo(403);
        verifyNoInteractions(schedules);
    }

    @ParameterizedTest
    @ValueSource(strings = {"deleteScheduleSet", "restoreScheduleSet"})
    void shouldMarkTheSet_withoutARightForTheRecordData(String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("w"), ArgumentMatchers.<String>any())).thenReturn(false);

        assertThat(change(address, "demographic_no", A).getRedirectedUrl()).isEqualTo(SCHEDULE_OF_A);
        verify(schedules).markSet(A, "999998", 5, 0, address.startsWith("delete"));
    }

    /** Sends everything that a change needs, except the patient. */
    private MockHttpServletResponse change(String address, Object... patient) throws Exception {
        Object[] parameters = new Object[patient.length + 6];
        System.arraycopy(patient, 0, parameters, 0, patient.length);
        System.arraycopy(new Object[]{"scheduleVersion", 5, "tblSet", 0, "chkSet", 11}, 0,
                parameters, patient.length, 6);
        return send("POST", address, parameters);
    }

    // The patient

    @ParameterizedTest
    @ValueSource(strings = {"saveConfig", "saveSchedule", "deleteScheduleSet", "restoreScheduleSet"})
    void shouldRefuseTheChange_withoutExactlyOnePatient(String address) throws Exception {
        assertThat(change(address).getStatus()).isEqualTo(400);
        assertThat(change(address, "demoNo", A).getStatus()).isEqualTo(400);
        assertThat(change(address, "demographic_no", "x").getStatus()).isEqualTo(400);
        assertThat(change(address, "demographic_no", A, "demographic_no", B).getStatus()).isEqualTo(400);
        assertThat(change(address, "demographic_no", A, "demographicNo", B).getStatus()).isEqualTo(400);
        verifyNoInteractions(schedules);
    }

    // The changes

    @Test
    void shouldAddTheTickedSets_toTheSchedule() throws Exception {
        assertThat(send("POST", "saveConfig", "demographic_no", A, "chkSet", 11, "chkSet", 12).getRedirectedUrl())
                .isEqualTo(SCHEDULE_OF_A);
        verify(schedules).addSets(A, "999998", List.of(11, 12));
    }

    @Test
    void shouldShowTheSchedule_whenNoSetIsTicked() throws Exception {
        assertThat(send("POST", "saveConfig", "demographic_no", A).getRedirectedUrl()).isEqualTo(SCHEDULE_OF_A);
        verifyNoInteractions(schedules);
    }

    @Test
    void shouldHandOverTheFields_whenTheDosesAreSaved() throws Exception {
        assertThat(send("POST", "saveSchedule", "demographic_no", A, "scheduleVersion", 5,
                "tdSet0_Row0_Col0_lot", "FAKE-LOT").getRedirectedUrl()).isEqualTo(SCHEDULE_OF_A);

        ArgumentCaptor<UnaryOperator<String>> fields = ArgumentCaptor.captor();
        verify(schedules).save(eq(A), eq("999998"), eq(5), fields.capture());
        assertThat(fields.getValue().apply("tdSet0_Row0_Col0_lot")).isEqualTo("FAKE-LOT");
        assertThat(fields.getValue().apply("tdSet0_Row0_Col0_comments")).isNull();
    }

    @ParameterizedTest
    @CsvSource({"saveSchedule,,0", "saveSchedule,x,0", "deleteScheduleSet,,0", "deleteScheduleSet,x,0",
        "deleteScheduleSet,5,", "restoreScheduleSet,5,x"})
    void shouldRefuseTheChange_whenVersionOrSetIsMissing(String address, String version, String set) throws Exception {
        assertThat(send("POST", address, "demographic_no", A, "scheduleVersion", version == null ? "" : version,
                "tblSet", set == null ? "" : set).getStatus()).isEqualTo(400);
        assertThat(send("POST", address, "demographic_no", A).getStatus()).isEqualTo(400);
        verifyNoInteractions(schedules);
    }

    @ParameterizedTest
    @EnumSource(value = Outcome.class, names = "STORED", mode = EnumSource.Mode.EXCLUDE)
    void shouldSayWhy_whenNothingWasStored(Outcome outcome) throws Exception {
        answerWith(outcome);

        for (String address : List.of("saveConfig", "saveSchedule", "deleteScheduleSet", "restoreScheduleSet")) {
            assertThat(change(address, "demographic_no", A).getStatus())
                    .isEqualTo(outcome == Outcome.CHANGED_MEANWHILE ? 409 : 400);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"Save", "ShowAll", "Configure"})
    void shouldRefuseTheRequest_thatNamesAnAction(String action) throws Exception {
        assertThat(send("POST", "saveSchedule", "demographic_no", A, "scheduleVersion", 5, "hdnAction", action)
                .getStatus()).isEqualTo(400);
        verifyNoInteractions(schedules);
    }
}
