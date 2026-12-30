/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.encounter.immunization.pageUtil;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ConfigImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.ImmunizationsDao;
import io.github.carlos_emr.carlos.commn.model.ConfigImmunization;
import io.github.carlos_emr.carlos.commn.model.Immunizations;
import io.github.carlos_emr.carlos.encounter.immunization.config.data.EctImmImmunizationSetWriter;
import io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil.EctImmCreateImmunizationSetConfigController;
import io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil.EctImmCreateImmunizationSetConfigForm;
import io.github.carlos_emr.carlos.encounter.immunization.data.EctImmImmunizationData;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.UtilMisc;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The legacy immunization schedule writes the patient its own request names (issue #4673).
 * Adding a template ({@code saveConfig}) used to write into the patient of the login-wide
 * {@code EctSessionBean}, whichever chart was entered last in any window, and record that entry's
 * provider; deleting or restoring a set ({@code deleteSchedule}) posted its patient under a name
 * the redisplayed schedule did not read, so the page fell back to that bean and showed the other
 * patient's schedule. Creating a template recorded the bean's provider as its author. Saving the
 * schedule ({@code saveSchedule}) now checks its patient as the other two writes do.
 *
 * @since 2026-10-16
 */
@Tag("unit")
@Tag("prevention")
@DisplayName("Immunization schedule patient isolation")
class ImmunizationSchedulePatientIsolationUnitTest extends CarlosUnitTestBase {
    private static final String A = "900001";
    private static final String B = "900002";

    private SecurityInfoManager security;
    private LoggedInInfo login;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private EctSessionBean other;

    @BeforeEach
    void enterAnotherChartLast() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        // EctImmImmunizationData resolves these in its static initializer.
        createAndRegisterMock(ImmunizationsDao.class);
        createAndRegisterMock(ProviderDao.class);
        ConfigImmunizationDao templates = createAndRegisterMock(ConfigImmunizationDao.class);
        ConfigImmunization template = new ConfigImmunization();
        template.setXmlDoc("<immunizationSet name=\"Fixture set\" headers=\"true\"><columnList/><rowList/></immunizationSet>");
        when(templates.find(11)).thenReturn(template);

        login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(eq(login), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(eq(login), anyInt())).thenReturn(true);

        MockHttpSession session = new MockHttpSession();
        LoggedInInfo.setLoggedInInfoIntoSession(session, login);
        other = new EctSessionBean();
        other.demographicNo = B;
        other.providerNo = "222222";
        session.setAttribute("EctSessionBean", other);
        request = new MockHttpServletRequest();
        request.setSession(session);
        request.setMethod("POST");
        response = new MockHttpServletResponse();
    }

    @Test
    @DisplayName("should add the chosen template to the requested patient's schedule, by the logged-in provider")
    void shouldSaveConfigToRequestedPatient_whenAnotherChartWasEnteredLast() throws Exception {
        request.setParameter("demographic_no", A);
        request.setParameter("chkSet", "11");

        try (MockedConstruction<EctImmImmunizationData> schedules = mockConstruction(EctImmImmunizationData.class,
                (data, context) -> when(data.saveImmunizations(anyString(), anyString(), anyString(), anyInt()))
                        .thenReturn(true))) {
            assertThat(newController(EctImmSaveConfigController.class).execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            EctImmImmunizationData data = schedules.constructed().getFirst();
            verify(data).getCurrentSchedule(A);
            verify(data).saveImmunizations(eq(A), eq("999998"), contains("Fixture set"), eq(0));
            verify(data, never()).getCurrentSchedule(B);
            verify(data, never()).saveImmunizations(eq(B), anyString(), anyString(), anyInt());
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"missing", "conflicting", "legacy demoNo only"})
    @DisplayName("should refuse to add a template without one unambiguous patient")
    void shouldRejectSaveConfig_whenPatientIsMissingOrConflicting(String variant) throws Exception {
        request.setParameter("chkSet", "11");
        switch (variant) {
            case "conflicting" -> {
                request.setParameter("demographic_no", A);
                request.setParameter("demographicNo", B);
            }
            case "legacy demoNo only" -> request.setParameter("demoNo", A);
            default -> {
                // "missing": the request names no patient at all.
            }
        }

        try (MockedConstruction<EctImmImmunizationData> schedules = mockConstruction(EctImmImmunizationData.class)) {
            assertThat(newController(EctImmSaveConfigController.class).execute(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(schedules.constructed()).isEmpty();
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"patient write privilege", "patient record access"})
    @DisplayName("should refuse to add a template to a patient the user may not write or open")
    void shouldRefuseSaveConfig_whenPatientAccessIsDenied(String deniedBy) {
        request.setParameter("demographic_no", A);
        request.setParameter("chkSet", "11");
        denyPatientAccess(deniedBy);

        try (MockedConstruction<EctImmImmunizationData> schedules = mockConstruction(EctImmImmunizationData.class)) {
            assertThatThrownBy(() -> newController(EctImmSaveConfigController.class).execute(request, response))
                    .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_demographic)");
            assertThat(schedules.constructed()).isEmpty();
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"delete", "restore"})
    @DisplayName("should change only the requested patient's set with prevention write and no demographic write")
    void shouldChangeRequestedPatientSet_whenPreventionWriteIsGranted(String method) throws Exception {
        when(security.hasPrivilege(eq(login), eq("_demographic"), eq("w"), nullable(String.class))).thenReturn(false);
        prepareSetChange(method);
        Immunizations current = new Immunizations();
        current.setId(5);
        String initialStatus = "restore".equals(method) ? " status=\"deleted\"" : "";
        current.setImmunizations("<immunizations><immunizationSet name=\"Fixture set\""
                + initialStatus + "/></immunizations>");

        try (MockedConstruction<EctImmImmunizationData> schedules = mockConstruction(EctImmImmunizationData.class,
                (data, context) -> {
                    when(data.getCurrentSchedule(A)).thenReturn(current);
                    when(data.saveImmunizations(anyString(), anyString(), anyString(), anyInt())).thenReturn(true);
                })) {
            assertThat(changeSet()).isEqualTo(PageSupport.SUCCESS);

            EctImmImmunizationData data = schedules.constructed().getFirst();
            var savedXml = org.mockito.ArgumentCaptor.forClass(String.class);
            verify(data).saveImmunizations(eq(A), eq("999998"), savedXml.capture(), eq(5));
            assertThat(savedXml.getValue()).contains("name=\"Fixture set\"");
            if ("delete".equals(method)) {
                assertThat(savedXml.getValue()).contains("status=\"deleted\"");
            } else {
                assertThat(savedXml.getValue()).doesNotContain("status=");
            }
            verify(data, never()).getCurrentSchedule(B);
            verify(data, never()).saveImmunizations(eq(B), anyString(), anyString(), anyInt());
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"missing", "conflicting", "legacy demoNo only"})
    @DisplayName("should refuse to delete a set without one unambiguous patient")
    void shouldRejectDelete_whenPatientIsMissingOrConflicting(String variant) throws Exception {
        request.setParameter("method", "delete");
        request.setParameter("tblSet", "0");
        request.setParameter("scheduleVersion", "5");
        switch (variant) {
            case "conflicting" -> request.setParameter("demographic_no", A, B);
            case "legacy demoNo only" -> request.setParameter("demoNo", A);
            default -> {
                // "missing": the request names no patient at all.
            }
        }

        try (MockedConstruction<EctImmImmunizationData> schedules = mockConstruction(EctImmImmunizationData.class)) {
            assertThat(newController(EctImmDeleteImmScheduleController.class).execute(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(400);
            for (EctImmImmunizationData data : schedules.constructed()) {
                verify(data, never()).saveImmunizations(anyString(), anyString(), anyString(), anyInt());
            }
        }
    }

    @ParameterizedTest(name = "{0} denied by {1}")
    @CsvSource({
            "delete, prevention write", "restore, prevention write",
            "delete, patient prevention write", "restore, patient prevention write",
            "delete, patient record access", "restore, patient record access"
    })
    @DisplayName("should refuse schedule changes despite demographic write when prevention or record access is denied")
    void shouldRefuseSetChange_whenPreventionOrPatientAccessIsDenied(String method, String deniedBy) {
        prepareSetChange(method);
        switch (deniedBy) {
            case "prevention write" ->
                    when(security.hasPrivilege(login, "_prevention", "w", null)).thenReturn(false);
            case "patient prevention write" ->
                    when(security.hasPrivilege(login, "_prevention", "w", A)).thenReturn(false);
            case "patient record access" ->
                    when(security.isAllowedAccessToPatientRecord(login, Integer.parseInt(A))).thenReturn(false);
            default -> throw new IllegalArgumentException(deniedBy);
        }

        try (MockedConstruction<EctImmImmunizationData> schedules = mockConstruction(EctImmImmunizationData.class)) {
            assertThatThrownBy(this::changeSet)
                    .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_prevention)");
            assertThat(schedules.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should save the schedule of the requested patient using server-side XML and ignore forged xmlDoc")
    void shouldSaveScheduleOfRequestedPatient_whenAnotherChartWasEnteredLast() throws Exception {
        prepareScheduleSave();
        request.setParameter("demographic_no", A);
        // Forged client xmlDoc attempts to inject script into column/row structure; server must ignore it.
        request.setParameter("xmlDoc", UtilMisc.encode64("<immunizations><immunizationSet name=\"Injected\">"
                + "<columnList><column name=\"');alert(1);//\"/></columnList>"
                + "<row name=\"Forged\"><cell index=\"0\"/></row></immunizationSet></immunizations>"));
        Immunizations current = new Immunizations();
        current.setId(5);
        current.setImmunizations("<immunizations><immunizationSet name=\"Fixture set\">"
                + "<row name=\"Fixture vaccine\"><cell index=\"0\"/></row></immunizationSet></immunizations>");

        try (MockedConstruction<EctImmImmunizationData> schedules = mockConstruction(EctImmImmunizationData.class,
                (data, context) -> {
                    when(data.getCurrentSchedule(A)).thenReturn(current);
                    when(data.saveImmunizations(anyString(), anyString(), anyString(), anyInt()))
                            .thenReturn(true);
                })) {
            assertThat(newController(EctImmSaveScheduleController.class).execute(request, response)).isEqualTo("reload");

            EctImmImmunizationData data = schedules.constructed().getFirst();
            verify(data).getCurrentSchedule(A);
            verify(data).saveImmunizations(eq(A), eq("999998"), contains("lot=\"FAKE-LOT\""), eq(5));
            verify(data, never()).saveImmunizations(eq(A), anyString(), contains("alert(1)"), anyInt());
            verify(data, never()).saveImmunizations(eq(A), anyString(), contains("Forged"), anyInt());
            verify(data, never()).saveImmunizations(eq(B), anyString(), anyString(), anyInt());
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"version mismatch", "no schedule", "null id", "null xml"})
    @DisplayName("should return 409 conflict when server-side schedule is missing or version mismatches")
    void shouldReturnConflict_whenServerScheduleVersionMismatches(String variant) throws Exception {
        prepareScheduleSave();
        request.setParameter("demographic_no", A);
        Immunizations current;
        switch (variant) {
            case "no schedule" -> current = null;
            case "null id" -> {
                current = new Immunizations();
                current.setId(null);
                current.setImmunizations("<immunizations/>");
            }
            case "null xml" -> {
                current = new Immunizations();
                current.setId(5);
                current.setImmunizations(null);
            }
            default -> {
                current = new Immunizations();
                current.setId(9);
                current.setImmunizations("<immunizations><immunizationSet name=\"Fixture set\"/></immunizations>");
            }
        }

        try (MockedConstruction<EctImmImmunizationData> schedules = mockConstruction(EctImmImmunizationData.class,
                (data, context) -> when(data.getCurrentSchedule(A)).thenReturn(current))) {
            assertThat(newController(EctImmSaveScheduleController.class).execute(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(409);
            verify(schedules.constructed().getFirst(), never())
                    .saveImmunizations(anyString(), anyString(), anyString(), anyInt());
        }
    }

    @Test
    @DisplayName("should populate blank row name, cell fields, and row comments from form parameters")
    void shouldPopulateBlankRowName_whenSubmittedOnServerSchedule() throws Exception {
        prepareScheduleSave();
        request.setParameter("demographic_no", A);
        request.setParameter("tdSet0_Row0_name_text", "Custom Vaccine");
        request.setParameter("tdSet0_Row0_Col0_givenDate", "2026-12-01");
        request.setParameter("tdSet0_Row0_Col0_refusedDate", "");
        request.setParameter("tdSet0_Row0_Col0_provider", "999998");
        request.setParameter("tdSet0_Row0_Col0_comments", "Right deltoid");
        request.setParameter("tdSet0_Row0_comments_text", "updated");
        request.setParameter("tdSet0_Row1_comments_text", "added");
        Immunizations current = new Immunizations();
        current.setId(5);
        current.setImmunizations("<immunizations><immunizationSet name=\"Fixture set\">"
                + "<row name=\"\"><cell index=\"0\" providers=\"legacy\"/><comments>old</comments></row>"
                + "<row name=\"\"><cell index=\"0\"/></row>"
                + "</immunizationSet></immunizations>");

        org.mockito.ArgumentCaptor<String> savedXml = org.mockito.ArgumentCaptor.forClass(String.class);
        try (MockedConstruction<EctImmImmunizationData> schedules = mockConstruction(EctImmImmunizationData.class,
                (data, context) -> {
                    when(data.getCurrentSchedule(A)).thenReturn(current);
                    when(data.saveImmunizations(anyString(), anyString(), anyString(), anyInt())).thenReturn(true);
                })) {
            assertThat(newController(EctImmSaveScheduleController.class).execute(request, response)).isEqualTo("reload");

            verify(schedules.constructed().getFirst())
                    .saveImmunizations(eq(A), eq("999998"), savedXml.capture(), eq(5));
            String xml = savedXml.getValue();
            assertThat(xml).contains("name=\"Custom Vaccine\"");
            assertThat(xml).contains("givenDate=\"2026-12-01\"");
            assertThat(xml).contains("provider=\"999998\"");
            assertThat(xml).doesNotContain("providers=");
            assertThat(xml).contains("comments=\"Right deltoid\"");
            assertThat(xml).contains("<comments>updated</comments>");
            assertThat(xml).contains("<comments>added</comments>");
        }
    }

    @Test
    @DisplayName("should preserve existing cell attributes and row comments when omitted from a partial save")
    void shouldPreserveExistingCellData_whenParametersOmittedFromPartialSave() throws Exception {
        request.setMethod("POST");
        request.setParameter("scheduleVersion", "5");
        request.setParameter("demographic_no", A);
        // Submit only lot for cell 0; omit givenDate, refusedDate, provider, comments, and row comments.
        request.setParameter("tdSet0_Row0_Col0_lot", "NEW-LOT");
        Immunizations current = new Immunizations();
        current.setId(5);
        current.setImmunizations("<immunizations><immunizationSet name=\"Fixture set\">"
                + "<row name=\"MMR\"><cell index=\"0\" givenDate=\"2025-01-15\" refusedDate=\"\" "
                + "lot=\"OLD-LOT\" provider=\"999998\" comments=\"Left arm\"/><comments>Existing row note</comments></row>"
                + "</immunizationSet></immunizations>");

        org.mockito.ArgumentCaptor<String> savedXml = org.mockito.ArgumentCaptor.forClass(String.class);
        try (MockedConstruction<EctImmImmunizationData> schedules = mockConstruction(EctImmImmunizationData.class,
                (data, context) -> {
                    when(data.getCurrentSchedule(A)).thenReturn(current);
                    when(data.saveImmunizations(anyString(), anyString(), anyString(), anyInt())).thenReturn(true);
                })) {
            assertThat(newController(EctImmSaveScheduleController.class).execute(request, response)).isEqualTo("reload");

            verify(schedules.constructed().getFirst())
                    .saveImmunizations(eq(A), eq("999998"), savedXml.capture(), eq(5));
            String xml = savedXml.getValue();
            assertThat(xml).contains("lot=\"NEW-LOT\"");
            assertThat(xml).contains("givenDate=\"2025-01-15\"");
            assertThat(xml).contains("provider=\"999998\"");
            assertThat(xml).contains("comments=\"Left arm\"");
            assertThat(xml).contains("<comments>Existing row note</comments>");
        }
    }

    @Test
    @DisplayName("should preserve unsupported and unchanged comment subtrees while saving other edits")
    void shouldKeepStoredMarkup_whenSavingAnUnrelatedDose() throws Exception {
        prepareScheduleSave();
        request.setParameter("demographic_no", A);
        // An old page could submit an empty string when the HTML child failed to serialize.
        request.setParameter("tdSet0_Row0_comments_text", "");
        request.setParameter("tdSet0_Row1_comments_text", "<?xml version=\"1.0\" encoding=\"UTF-8\"?><b>note</b>");
        request.setParameter("tdSet0_Row2_comments_text", "");
        request.setParameter("tdSet0_Row3_comments_text", "firstsecondthird");
        request.setParameter("tdSet0_Row4_comments_text", "edited");
        String qualified = "<html xmlns=\"urn:medical\">note</html>";
        String displayed = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" + qualified;
        request.setParameter("tdSet0_Row5_comments_text", displayed);
        request.setParameter("tdSet0_Row6_comments_text", "updated");
        String multiline = "<comments>first&#xD;second\nthird</comments>";
        String legacy = "<comments>before<html><b>value</b></html>after</comments>";
        Immunizations current = new Immunizations();
        current.setId(5);
        current.setImmunizations("<immunizations><immunizationSet><columnList/><rowList>"
                + "<row><cell index=\"0\"/>" + legacy + "</row>"
                + "<row><comments><b>note</b></comments></row>"
                + "<row><comments>clear me</comments></row>"
                + "<row>" + multiline + "</row>"
                + "<row>" + multiline + "</row>"
                + "<row><comments>" + qualified + "</comments></row>"
                + "<row><comments>" + qualified + "</comments></row>"
                + "</rowList></immunizationSet></immunizations>");

        var savedXml = org.mockito.ArgumentCaptor.forClass(String.class);
        try (MockedConstruction<EctImmImmunizationData> schedules = mockConstruction(EctImmImmunizationData.class,
                (data, context) -> {
                    when(data.getCurrentSchedule(A)).thenReturn(current);
                    when(data.saveImmunizations(anyString(), anyString(), anyString(), anyInt())).thenReturn(true);
                })) {
            assertThat(newController(EctImmSaveScheduleController.class).execute(request, response)).isEqualTo("reload");
            verify(schedules.constructed().getFirst())
                    .saveImmunizations(eq(A), eq("999998"), savedXml.capture(), eq(5));
            assertThat(savedXml.getValue()).contains("lot=\"FAKE-LOT\"", legacy,
                    "<row><comments><b>note</b></comments></row>", "<row><comments/></row>",
                    "<row>" + multiline + "</row><row><comments>edited</comments></row>",
                    "<row><comments>" + qualified + "</comments></row><row><comments>updated</comments></row>")
                    .doesNotContain("clear me");
        }
    }

    @Test
    @DisplayName("should refuse to replace a stored schedule when serialization fails")
    void shouldRejectSave_whenScheduleCannotBeSerialized() throws Exception {
        prepareScheduleSave();
        request.setParameter("demographic_no", A);
        request.setParameter("tdSet0_Row0_comments_text", "invalid\ud800");
        Immunizations current = new Immunizations();
        current.setId(5);
        current.setImmunizations("<immunizations><immunizationSet><row/></immunizationSet></immunizations>");

        try (MockedConstruction<EctImmImmunizationData> schedules = mockConstruction(EctImmImmunizationData.class,
                (data, context) -> when(data.getCurrentSchedule(A)).thenReturn(current))) {
            assertThat(newController(EctImmSaveScheduleController.class).execute(request, response)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
            verify(schedules.constructed().getFirst(), never())
                    .saveImmunizations(anyString(), anyString(), anyString(), anyInt());
        }
    }

    @Test
    @DisplayName("should return 500 when stored schedule XML cannot be parsed")
    void shouldReturnServerError_whenStoredScheduleXmlIsMalformed() throws Exception {
        prepareScheduleSave();
        request.setParameter("demographic_no", A);
        Immunizations current = new Immunizations();
        current.setId(5);
        current.setImmunizations("<not-valid-xml");

        try (MockedConstruction<EctImmImmunizationData> schedules = mockConstruction(EctImmImmunizationData.class,
                (data, context) -> when(data.getCurrentSchedule(A)).thenReturn(current))) {
            assertThat(newController(EctImmSaveScheduleController.class).execute(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(500);
            verify(schedules.constructed().getFirst(), never())
                    .saveImmunizations(anyString(), anyString(), anyString(), anyInt());
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"missing", "conflicting", "legacy demoNo only"})
    @DisplayName("should refuse to save a schedule without one unambiguous patient")
    void shouldRejectSaveSchedule_whenPatientIsMissingOrConflicting(String variant) throws Exception {
        prepareScheduleSave();
        switch (variant) {
            case "conflicting" -> request.setParameter("demographic_no", A, B);
            case "legacy demoNo only" -> request.setParameter("demoNo", A);
            default -> {
                // "missing": the request names no patient at all.
            }
        }

        try (MockedConstruction<EctImmImmunizationData> schedules = mockConstruction(EctImmImmunizationData.class)) {
            assertThat(newController(EctImmSaveScheduleController.class).execute(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(schedules.constructed()).isEmpty();
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"patient write privilege", "patient record access"})
    @DisplayName("should refuse to save the schedule of a patient the user may not write or open")
    void shouldRefuseSaveSchedule_whenPatientAccessIsDenied(String deniedBy) {
        prepareScheduleSave();
        request.setParameter("demographic_no", A);
        denyPatientAccess(deniedBy);

        try (MockedConstruction<EctImmImmunizationData> schedules = mockConstruction(EctImmImmunizationData.class)) {
            assertThatThrownBy(() -> newController(EctImmSaveScheduleController.class).execute(request, response))
                    .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_demographic)");
            assertThat(schedules.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should record the logged-in provider as a new template's author, not another chart's entry provider")
    void shouldAuthorTemplateAsLoggedInProvider_whenAnotherChartWasEnteredLast() throws Exception {
        request.setParameter("heading0D1", "Dose 1");
        request.setParameter("immunization1D0", "Fixture vaccine");

        try (MockedConstruction<EctImmImmunizationSetWriter> writers = mockConstruction(EctImmImmunizationSetWriter.class)) {
            EctImmCreateImmunizationSetConfigController action = newController(EctImmCreateImmunizationSetConfigController.class);
            EctImmCreateImmunizationSetConfigForm form = new EctImmCreateImmunizationSetConfigForm();
            form.setName("Fixture template");
            assertThat(action.execute(request, form)).isEqualTo(PageSupport.SUCCESS);

            verify(writers.constructed().getFirst()).doWrite(anyInt(), any(), any(), any(), eq("Fixture template"), eq("999998"));
        }
    }

    @Test
    @DisplayName("should create a template when no chart was ever entered in this login")
    void shouldAuthorTemplate_whenNoChartWasEntered() throws Exception {
        request.getSession().removeAttribute("EctSessionBean");
        request.setParameter("heading0D1", "Dose 1");
        request.setParameter("immunization1D0", "Fixture vaccine");

        try (MockedConstruction<EctImmImmunizationSetWriter> writers = mockConstruction(EctImmImmunizationSetWriter.class)) {
            EctImmCreateImmunizationSetConfigController action = newController(EctImmCreateImmunizationSetConfigController.class);
            EctImmCreateImmunizationSetConfigForm form = new EctImmCreateImmunizationSetConfigForm();
            form.setName("Fixture template");
            assertThat(action.execute(request, form)).isEqualTo(PageSupport.SUCCESS);

            verify(writers.constructed().getFirst()).doWrite(anyInt(), any(), any(), any(), eq("Fixture template"), eq("999998"));
        }
    }

    private String changeSet() throws Exception {
        var controller = newController(EctImmDeleteImmScheduleController.class);
        DeclaredRights.check(controller, "execute", security, request);
        return controller.execute(request, response);
    }

    private void prepareSetChange(String method) {
        request.setParameter("demographic_no", A);
        request.setParameter("method", method);
        request.setParameter("tblSet", "0");
        request.setParameter("scheduleVersion", "5");
    }

    /** Schedule.jsp's save post, but for its patient: one set, one row, one dose with a lot. */
    private void prepareScheduleSave() {
        request.setParameter("scheduleVersion", "5");
        request.setParameter("xmlDoc", UtilMisc.encode64("<immunizations><immunizationSet name=\"Fixture set\">"
                + "<row name=\"Fixture vaccine\"><cell index=\"0\"/></row></immunizationSet></immunizations>"));
        request.setParameter("tdSet0_Row0_Col0_lot", "FAKE-LOT");
    }

    /** Each half of the actions' patient check refuses on its own. */
    private void denyPatientAccess(String deniedBy) {
        if ("patient write privilege".equals(deniedBy)) {
            when(security.hasPrivilege(login, "_demographic", "w", A)).thenReturn(false);
        } else {
            when(security.isAllowedAccessToPatientRecord(login, Integer.parseInt(A))).thenReturn(false);
        }
    }

}
