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
package io.github.carlos_emr.carlos.chartspace;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.form.engine.history.ChartForms;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.operation.HistoryMarkResolver.Mark;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ChartSpaceBlockController}; no Spring context. The
 * validator is real (built on a mock {@code SecurityInfoManager}) so the
 * check order is exercised end to end; the loader is a mock.
 *
 * @since 2026-10-09
 */
@Tag("unit")
class ChartSpaceBlockControllerUnitTest {

    private static final String SESSION_KEY = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
    private static final ObjectMapper JSON = new ObjectMapper();

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo info;
    private SecurityInfoManager securityInfoManager;
    private CaseManagementManager caseManagementManager;
    private AllergyBlockLoader loader;
    private ChartSpaceBlockController action;
    private ChartSpaceAddActions additions;
    // The legacy navbar gate's role checks: every box allowed unless a test says otherwise.
    private ChartSpaceRoleChecks roles;
    // Widgets of the provider's layout; none unless a test adds one.
    private ChartSpaceWidgetResolver widgets;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);
        request.setMethod("GET");
        info = mock(LoggedInInfo.class);
        session.setAttribute(SESSION_KEY, info);
        securityInfoManager = mock(SecurityInfoManager.class);
        roles = mock(ChartSpaceRoleChecks.class);
        additions = mock(ChartSpaceAddActions.class);
        widgets = mock(ChartSpaceWidgetResolver.class);
        // No widget definition for any key unless a test places one (widgetsOfLayout).
        when(widgets.finder(anyString(), any())).thenReturn((id, key) -> java.util.Optional.empty());
        when(roles.canReadNavbarModule(any(), anyString(), anyInt())).thenReturn(true);
        caseManagementManager = mock(CaseManagementManager.class);
        // Everything the validator checks after _eChart r is granted here; each test still grants _eChart itself.
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        when(securityInfoManager.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("2"))).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(2))).thenReturn(true);
        when(caseManagementManager.isClientInProgramDomain("999998", "2")).thenReturn(true);
        loader = mock(AllergyBlockLoader.class);
        when(loader.blockId()).thenReturn(AllergyBlockLoader.BLOCK_ID);
        // A mock does not run interface default methods; the endpoint calls load(context).
        when(loader.load(any(ChartSpaceBlockContext.class))).thenCallRealMethod();
        action = new ChartSpaceBlockController(new ChartSpaceRequestValidator(securityInfoManager, caseManagementManager),
                new ChartSpaceBlockResolver(List.of(loader)), widgets, roles, additions);
        request.setParameter("id", AllergyBlockLoader.BLOCK_ID);
    }

    private void allowEChartRead() {
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);
    }

    @Test
    void shouldWriteJson_whenAuthorized() throws Exception {
        request.setParameter("demographicNo", "2");
        allowEChartRead();
        String markup = "<img src=x onerror=alert(1)>";
        when(loader.load(info, 2)).thenReturn(new AllergyBlockDto(BlockStatus.OK,
                List.of(new AllergyBlockDto.Item(markup, "3", "Hives", "2020-03-15"))));

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("status").asText()).isEqualTo("OK");
        assertThat(body.get("items").get(0).get("description").asText()).isEqualTo(markup);
        assertThat(body.get("items").get(0).get("severityCode").asText()).isEqualTo("3");
        assertThat(body.get("items").get(0).get("reaction").asText()).isEqualTo("Hives");
        assertThat(body.get("items").get(0).get("startDate").asText()).isEqualTo("2020-03-15");
    }

    @Test
    void shouldWriteNoAccessJson_whenLoaderSaysNoAccess() throws Exception {
        request.setParameter("demographicNo", "2");
        allowEChartRead();
        when(loader.load(info, 2)).thenReturn(new AllergyBlockDto(BlockStatus.NO_ACCESS, List.of()));

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("status").asText()).isEqualTo("NO_ACCESS");
        assertThat(body.get("items").isArray()).isTrue();
        assertThat(body.get("items")).isEmpty();
        assertThat(body.has("add")).isFalse();
        verifyNoInteractions(additions);
    }

    @Test
    void shouldOfferFirstItemInBatch_whenWritableAndEmpty() throws Exception {
        request.setParameter("demographicNo", "2");
        request.setParameter("ids", "allergies");
        allowEChartRead();
        var data = new AllergyBlockDto(BlockStatus.EMPTY, List.of());
        when(loader.load(info, 2)).thenReturn(data);
        when(additions.forBlock(loader, new ChartSpaceBlockContext(info, 2), data))
                .thenReturn(List.of(new ChartSpaceAddActions.Choice(null, null, "rx")));

        action.execute(request, response);

        JsonNode box = JSON.readTree(response.getContentAsString()).at("/blocks/allergies");
        assertThat(box.at("/add/0/editor").asText()).isEqualTo("rx");
        assertThat(box.get("status").asText()).isEqualTo("EMPTY");
    }

    @Test
    void shouldExposeOnlyWritableFormLinksWithThePatientsVisit_whenHistoryIncludesOtherOffers() throws Exception {
        allowEChartRead();
        request.setParameter("demographicNo", "2");
        request.setParameter("id", "forms");
        request.setParameter("appointmentNo", "17");
        when(securityInfoManager.hasPrivilege(info, "_form", "r", "2")).thenReturn(true);
        FormHistory history = mock(FormHistory.class);
        when(history.chart(info, 2)).thenReturn(new ChartForms(List.of(
                new ChartForms.Offer("one", "native", "FAKE form", 1, "/form/open?demographic_no=2", true),
                new ChartForms.Offer("two", "native", "FAKE withheld", 2, "/form/hidden?demographic_no=2", false)),
                List.of(), List.of()));
        OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
        Appointment visit = mock(Appointment.class);
        when(appointments.find(17)).thenReturn(visit);
        when(visit.getDemographicNo()).thenReturn(2);
        action = new ChartSpaceBlockController(new ChartSpaceRequestValidator(securityInfoManager, caseManagementManager),
                new ChartSpaceBlockResolver(List.of(new FormBlockLoader(securityInfoManager, history,
                        (who, form) -> Mark.NONE))), widgets, roles,
                new ChartSpaceAddActions(securityInfoManager, appointments, mock(MeasurementGroupStyleDao.class), mock()));

        try (var privileges = mockStatic(OscarRoleObjectPrivilege.class)) {
            privileges.when(() -> OscarRoleObjectPrivilege.mayOfferWrite(securityInfoManager, info, "_eChart", "_forms", "2"))
                    .thenReturn(true);
            action.execute(request, response);
        }

        verify(history).chart(info, 2);
        JsonNode result = JSON.readTree(response.getContentAsString());
        assertThat(result.get("status").asText()).isEqualTo("EMPTY");
        assertThat(result.get("items")).isEmpty();
        assertThat(result.get("add").size()).isEqualTo(1);
        assertThat(result.at("/add/0/label").asText()).isEqualTo("FAKE form");
        assertThat(result.at("/add/0/path").asText())
                .isEqualTo("/form/open?demographic_no=2&provNo=999998&parentAjaxId=forms&appointmentNo=17");
        assertThat(response.getContentAsString()).doesNotContain("offers", "writable", "withheld", "/form/hidden");
    }

    @Test
    void shouldRefuseCppBeforeLoadingOrOfferingAnEditor_whenOnlyChartAccessIsAllowedOutsideProgramDomain() throws Exception {
        allowEChartRead();
        request.setParameter("demographicNo", "2");
        request.setParameter("id", ChartSpaceCppBlocks.SOCIAL_HISTORY);
        when(caseManagementManager.isClientInProgramDomain("999998", "2")).thenReturn(false);
        CppNoteBlockLoader history = new CppNoteBlockLoader(ChartSpaceCppBlocks.SOCIAL_HISTORY,
                "SocHistory", caseManagementManager, roles);
        action = new ChartSpaceBlockController(new ChartSpaceRequestValidator(securityInfoManager, caseManagementManager),
                new ChartSpaceBlockResolver(List.of(history)), widgets, roles, additions);
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("program_domain.show_echart", "false")).thenReturn("true");
        try (var config = mockStatic(CarlosProperties.class)) {
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class)
                    .hasMessage("patient outside program domain");
        }
        verify(properties).getProperty("program_domain.show_echart", "false");
        verifyNoInteractions(roles, additions);
        assertThat(response.getContentAsString()).isEmpty();
    }

    @Test
    void shouldKeepTheSummaryWithoutAnAction_whenMenuLookupFails() throws Exception {
        request.setParameter("demographicNo", "2");
        allowEChartRead();
        var data = new AllergyBlockDto(BlockStatus.EMPTY, List.of());
        when(loader.load(info, 2)).thenReturn(data);
        when(additions.forBlock(loader, new ChartSpaceBlockContext(info, 2), data))
                .thenThrow(new IllegalStateException("FAKE menu unavailable"));

        action.execute(request, response);

        JsonNode box = JSON.readTree(response.getContentAsString());
        assertThat(box.get("status").asText()).isEqualTo("EMPTY");
        assertThat(box.has("add")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"unknown", "", "Allergies"})
    void shouldReturn404WithoutLoading_whenBlockIdIsUnknown(String id) throws Exception {
        request.setParameter("demographicNo", "2");
        request.setParameter("id", id);
        allowEChartRead();

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getErrorMessage()).as("the requested id is not echoed").isNull();
        verify(loader, never()).load(any(), anyInt());
    }

    @Test
    void shouldServeTheRequestedBlock_whenSeveralAreRegistered() throws Exception {
        MedicationBlockLoader medications = mock(MedicationBlockLoader.class);
        when(medications.blockId()).thenReturn(MedicationBlockLoader.BLOCK_ID);
        when(medications.load(any(ChartSpaceBlockContext.class))).thenCallRealMethod();
        when(medications.load(info, 2)).thenReturn(new MedicationBlockDto(BlockStatus.OK, List.of(
                new MedicationBlockDto.Item("FAKE BRAND", "FAKE DRUG 1 TID", true, true, false, false, false))));
        action = new ChartSpaceBlockController(new ChartSpaceRequestValidator(securityInfoManager, caseManagementManager),
                new ChartSpaceBlockResolver(List.of(loader, medications)), widgets, roles, additions);
        request.setParameter("demographicNo", "2");
        request.setParameter("id", MedicationBlockLoader.BLOCK_ID);
        allowEChartRead();

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("status").asText()).isEqualTo("OK");
        assertThat(body.get("items").get(0).get("instructions").asText()).isEqualTo("FAKE DRUG 1 TID");
        assertThat(body.get("items").get(0).get("longTerm").asBoolean()).isTrue();
        verify(loader, never()).load(any(), anyInt());
    }

    @Test
    void shouldPassTheLoginAndPatient_toTheBlock() throws Exception {
        ChartSpaceBlockLoader roleAware = mock(ChartSpaceBlockLoader.class);
        when(roleAware.blockId()).thenReturn("roleAware");
        when(roleAware.load(any(ChartSpaceBlockContext.class))).thenReturn(new RowBlockDto(BlockStatus.EMPTY, List.of()));
        action = new ChartSpaceBlockController(new ChartSpaceRequestValidator(securityInfoManager, caseManagementManager),
                new ChartSpaceBlockResolver(List.of(roleAware)), widgets, roles, additions);
        request.setParameter("demographicNo", "2");
        request.setParameter("id", "roleAware");
        allowEChartRead();

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        verify(roleAware).load(new ChartSpaceBlockContext(info, 2));
    }

    @Test
    void shouldPassTheChartsProgram_onlyToBlocksThatFilterByIt() throws Exception {
        // The program this session captured for patient 2 (ChartProgramContext.remember).
        request.getSession().setAttribute(
                io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.class.getName() + ".2", "10016");
        ChartSpaceBlockLoader history = mock(ChartSpaceBlockLoader.class);
        when(history.blockId()).thenReturn("history");
        when(history.needsProgram()).thenReturn(true);
        when(history.load(any(ChartSpaceBlockContext.class))).thenReturn(new RowBlockDto(BlockStatus.EMPTY, List.of()));
        ChartSpaceBlockLoader plain = mock(ChartSpaceBlockLoader.class);
        when(plain.blockId()).thenReturn("plain");
        when(plain.load(any(ChartSpaceBlockContext.class))).thenReturn(new RowBlockDto(BlockStatus.EMPTY, List.of()));
        action = new ChartSpaceBlockController(new ChartSpaceRequestValidator(securityInfoManager, caseManagementManager),
                new ChartSpaceBlockResolver(List.of(history, plain)), widgets, roles, additions);
        request.setParameter("demographicNo", "2");
        allowEChartRead();

        request.setParameter("id", "history");
        action.execute(request, response);
        request.setParameter("id", "plain");
        action.execute(request, response);

        verify(history).load(new ChartSpaceBlockContext(info, 2, "10016"));
        verify(plain).load(new ChartSpaceBlockContext(info, 2, null));
    }

    @Test
    void shouldAnswerNoAccessWithoutLoading_whenTheLegacyNavbarGateDeniesTheBox() throws Exception {
        when(roles.canReadNavbarModule(info, "_allergies", 2)).thenReturn(false);
        request.setParameter("demographicNo", "2");
        allowEChartRead();

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(JSON.readTree(response.getContentAsString()).get("status").asText()).isEqualTo("NO_ACCESS");
        verify(loader, never()).load(any(), anyInt());
    }

    @Test
    void shouldGateEveryBoxWithALegacyNavbarCommand_butNotTheHistoryBoxes() {
        assertThat(LegacyNavbarCommands.gateObject(MedicationBlockLoader.BLOCK_ID)).contains("_rx");
        assertThat(LegacyNavbarCommands.gateObject(DecisionSupportBlockLoader.BLOCK_ID)).contains("_guidelines");
        assertThat(LegacyNavbarCommands.gateObject(FamilyDoctorBlockLoader.BLOCK_ID)).contains("_fdoc");
        assertThat(LegacyNavbarCommands.gateObject(EconsultBlockLoader.BLOCK_ID)).contains("_econsult");
        assertThat(LegacyNavbarCommands.gateObject(ChartSpaceCppBlocks.SOCIAL_HISTORY)).isEmpty();
        assertThat(LegacyNavbarCommands.gateObject(null)).isEmpty();
        // Every built block is gated, except the history boxes, which check "_" + issue code themselves.
        java.util.Set<String> history = java.util.Set.of(ChartSpaceCppBlocks.SOCIAL_HISTORY, ChartSpaceCppBlocks.MEDICAL_HISTORY,
                ChartSpaceCppBlocks.CONCERNS, ChartSpaceCppBlocks.REMINDERS, ChartSpaceCppBlocks.FAMILY_HISTORY,
                ChartSpaceCppBlocks.OTHER_MEDS, ChartSpaceCppBlocks.RISK_FACTORS);
        assertThat(LegacyNavbarCommands.blockIds()).containsExactlyInAnyOrderElementsOf(
                ChartSpaceTestBlocks.BUILT.stream().filter(id -> !history.contains(id)).toList());
    }

    private static final String KEY_ECG = "e".repeat(64);
    private static final String KEY_HOLT = "f".repeat(64);

    @Test
    void shouldPassCapturedProgramAndVisitToAWidget_withoutInheritingTheRecordsAddAction() throws Exception {
        request.getSession().setAttribute(
                io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.class.getName() + ".2", "10016");
        ChartSpaceWidgetType type = mock(ChartSpaceWidgetType.class);
        when(type.needsProgram()).thenReturn(true);
        when(type.recordBlockId()).thenReturn(java.util.Optional.of(MeasurementBlockLoader.BLOCK_ID));
        var widget = new ChartSpaceWidget("findings", "FAKE", java.util.Map.of("mtypes", List.of("ECG")));
        widgetsOfLayout("w3", KEY_ECG, new ChartSpaceWidgetResolver.Found(widget, type));
        when(type.load(any(), any())).thenReturn(RowBlockDto.of(List.of()));
        request.setParameter("demographicNo", "2");
        request.setParameter("id", "w3");
        request.setParameter("keys", "w3:" + KEY_ECG);
        request.setParameter("appointmentNo", "17");
        allowEChartRead();

        action.execute(request, response);

        verify(type).load(new ChartSpaceBlockContext(info, 2, "10016", 17), widget.settings());
        verifyNoInteractions(additions);
        assertThat(JSON.readTree(response.getContentAsString()).has("add")).isFalse();
    }

    @Test
    void shouldServeAWidget_withTheDefinitionItsKeyNames() throws Exception {
        ChartSpaceWidgetType type = mock(ChartSpaceWidgetType.class);
        java.util.Map<String, Object> settings = java.util.Map.of("mtype", "ECG");
        widgetsOfLayout("w3", KEY_ECG, new ChartSpaceWidgetResolver.Found(new ChartSpaceWidget("latestResult", "ECG", settings), type));
        when(type.load(any(), any())).thenReturn(new RowBlockDto(BlockStatus.OK,
                List.of(new RowBlockDto.Row("Sinus rhythm", "", "2026-11-14", "", "", List.of()))));
        request.setParameter("demographicNo", "2");
        request.setParameter("id", "w3");
        request.setParameter("keys", "w3:" + KEY_ECG);
        // A request cannot change the widget's settings: only its id and key are read.
        request.setParameter("mtype", "HOLT");
        allowEChartRead();

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        verify(type).load(new ChartSpaceBlockContext(info, 2, null), settings);
        assertThat(JSON.readTree(response.getContentAsString()).at("/widget/settings/mtype").asText()).isEqualTo("ECG");
        assertThat(JSON.readTree(response.getContentAsString()).get("items").get(0).get("title").asText())
                .isEqualTo("Sinus rhythm");
    }

    @Test
    void shouldAnswerChangedWithoutLoading_whenTheKeyNamesNoDefinitionTheSessionOrLayoutHas() throws Exception {
        // The #6446 review: w3 is Blood pressure in the saved layout, the box shows Weight. The box
        // is told it changed; it is never given the saved widget's data under its own heading.
        ChartSpaceWidgetType type = mock(ChartSpaceWidgetType.class);
        widgetsOfLayout("w3", KEY_ECG, new ChartSpaceWidgetResolver.Found(
                new ChartSpaceWidget("latestResult", "ECG", java.util.Map.of("mtype", "ECG")), type));
        request.setParameter("demographicNo", "2");
        request.setParameter("id", "w3");
        request.setParameter("keys", "w3:" + KEY_HOLT);
        allowEChartRead();

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(JSON.readTree(response.getContentAsString()).get("status").asText()).isEqualTo("CHANGED");
        assertThat(JSON.readTree(response.getContentAsString()).get("items")).isEmpty();
        verify(type, never()).load(any(), any());
    }

    @Test
    void shouldAnswerChanged_whenAWidgetIsAskedForWithoutAKey() throws Exception {
        request.setParameter("demographicNo", "2");
        request.setParameter("id", "w3");
        allowEChartRead();

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(JSON.readTree(response.getContentAsString()).get("status").asText()).isEqualTo("CHANGED");
        verify(widgets).finder(eq("999998"), isNull());
    }

    @Test
    void shouldLookUpTheSessionsIssuedWidgets_whenThePageWasGivenSome() throws Exception {
        ChartSpaceIssuedWidgets.issue(request.getSession(), new ChartSpaceLayout(ChartSpaceLayout.CURRENT_VERSION, "default",
                List.of(), List.of("w1"), List.of(), java.util.Map.of(),
                java.util.Map.of("w1", new ChartSpaceWidget("latestResult", "ECG", java.util.Map.of("mtype", "ECG")))));
        request.setParameter("demographicNo", "2");
        request.setParameter("id", "w1");
        allowEChartRead();

        action.execute(request, response);

        verify(widgets).finder("999998", ChartSpaceIssuedWidgets.of(request.getSession()).orElseThrow());
    }

    @Test
    void shouldReturn404WithoutLookingUpWidgets_whenTheIdIsNeitherABlockNorAWidgetId() throws Exception {
        request.setParameter("demographicNo", "2");
        request.setParameter("id", "w0");
        allowEChartRead();

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(404);
        verify(widgets, never()).finder(anyString(), any());
    }

    @Test
    void shouldReadOnlyWellFormedWidgetKeys_fromTheKeysParameter() {
        assertThat(ChartSpaceBlockController.widgetKeys(null)).isEmpty();
        assertThat(ChartSpaceBlockController.widgetKeys("w1:" + KEY_ECG + ",w2:" + KEY_HOLT + ",allergies:" + KEY_ECG
                + ",w3:" + KEY_ECG.toUpperCase(java.util.Locale.ROOT) + ",w4:short,w5" + KEY_ECG + ",:" + KEY_ECG + ",w6:" + KEY_ECG + ":x"))
                .containsOnly(java.util.Map.entry("w1", KEY_ECG), java.util.Map.entry("w2", KEY_HOLT));
        StringBuilder many = new StringBuilder();
        for (int n = 1; n <= ChartSpaceBlockController.MAX_BATCH + 5; n++) {
            many.append("w").append(n).append(':').append(KEY_ECG).append(',');
        }
        assertThat(ChartSpaceBlockController.widgetKeys(many.toString())).hasSize(ChartSpaceBlockController.MAX_BATCH);
    }

    /** Only {@code key} names a definition, {@code found}, and only for {@code id}; anything else finds nothing. */
    private void widgetsOfLayout(String id, String key, ChartSpaceWidgetResolver.Found found) {
        when(widgets.finder(eq("999998"), any())).thenReturn((requested, sent) -> id.equals(requested) && key.equals(sent)
                ? java.util.Optional.of(found) : java.util.Optional.empty());
    }

    @Test
    void shouldAnswerNoAccessWithoutLoading_whenTheRoleIsDeniedTheBoxTheWidgetReadsFrom() throws Exception {
        // A Latest result widget shows measurements: a role the clinic denied the Measurements box
        // reads none through the widget either.
        ChartSpaceWidgetType type = mock(ChartSpaceWidgetType.class);
        when(type.recordBlockId()).thenReturn(java.util.Optional.of(MeasurementBlockLoader.BLOCK_ID));
        widgetsOfLayout("w3", KEY_ECG, new ChartSpaceWidgetResolver.Found(
                new ChartSpaceWidget("latestResult", "BP", java.util.Map.of("mtype", "BP")), type));
        when(roles.canReadNavbarModule(info, "_measurements", 2)).thenReturn(false);
        request.setParameter("demographicNo", "2");
        request.setParameter("id", "w3");
        request.setParameter("keys", "w3:" + KEY_ECG);
        allowEChartRead();

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        verify(type, never()).load(any(), any());
        assertThat(JSON.readTree(response.getContentAsString()).get("status").asText()).isEqualTo("NO_ACCESS");
    }

    @Test
    void shouldLookUpWidgetsOnceAndAnswerEachByItsOwnKey_forABatch() throws Exception {
        ChartSpaceWidgetType type = mock(ChartSpaceWidgetType.class);
        when(type.load(any(), any())).thenReturn(new RowBlockDto(BlockStatus.EMPTY, List.of()));
        java.util.Map<String, ChartSpaceWidgetResolver.Found> byKey = java.util.Map.of(
                KEY_ECG, new ChartSpaceWidgetResolver.Found(
                        new ChartSpaceWidget("latestResult", "A", java.util.Map.of("mtype", "ECG")), type),
                KEY_HOLT, new ChartSpaceWidgetResolver.Found(
                        new ChartSpaceWidget("latestResult", "B", java.util.Map.of("mtype", "HOLT")), type));
        when(widgets.finder(eq("999998"), any())).thenReturn((id, key) -> java.util.Optional.ofNullable(key == null ? null : byKey.get(key)));
        request.setParameter("demographicNo", "2");
        request.removeParameter("id");
        request.setParameter("ids", "w1,w2,w9,nope");
        request.setParameter("keys", "w1:" + KEY_ECG + ",w2:" + KEY_HOLT);
        allowEChartRead();

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        verify(widgets, org.mockito.Mockito.times(1)).finder(eq("999998"), any());
        JsonNode blocks = JSON.readTree(response.getContentAsString()).get("blocks");
        assertThat(blocks.fieldNames()).toIterable().containsExactly("w1", "w2", "w9");
        assertThat(blocks.get("w1").get("status").asText()).isEqualTo("EMPTY");
        assertThat(blocks.get("w2").get("status").asText()).isEqualTo("EMPTY");
        // Each answer names the type and settings it was read for, which the page checks; no title.
        assertThat(blocks.at("/w1/widget/settings/mtype").asText()).isEqualTo("ECG");
        assertThat(blocks.at("/w2/widget/settings/mtype").asText()).isEqualTo("HOLT");
        assertThat(blocks.at("/w1/widget/type").asText()).isEqualTo("latestResult");
        assertThat(blocks.get("w1").get("widget").has("title")).isFalse();
        assertThat(blocks.get("w9").get("status").asText()).as("a widget sent without a key").isEqualTo("CHANGED");
        assertThat(blocks.get("w9").has("widget")).as("nothing read, nothing named").isFalse();
    }

    @Test
    void shouldReturn404WithoutLoading_whenBlockIdIsMissing() throws Exception {
        request.removeParameter("id");
        request.setParameter("demographicNo", "2");
        allowEChartRead();

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(404);
        verify(loader, never()).load(any(), anyInt());
    }

    @Test
    void shouldRefuseBeforeLookingUpTheBlock_whenEChartReadMissing() {
        request.setParameter("demographicNo", "2");
        request.setParameter("id", "unknown");

        assertThatThrownBy(() -> action.execute(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_eChart)");
    }

    @Test
    void shouldThrowSecurityException_whenEChartReadMissing() {
        request.setParameter("demographicNo", "2");

        assertThatThrownBy(() -> action.execute(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_eChart)");
        verify(loader, never()).load(any(), anyInt());
    }

    @Test
    void shouldReturn400_whenDemographicNoInvalid() throws Exception {
        request.setParameter("demographicNo", "abc");

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(securityInfoManager);
        verify(loader, never()).load(any(), anyInt());
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE"})
    void shouldReturn405_forNonGetMethods(String method) throws Exception {
        request.setMethod(method);
        request.setParameter("demographicNo", "2");

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
        verify(loader, never()).load(any(), anyInt());
    }

    @Test
    void shouldMapRoute_withoutResults() {
        PageRoutes.Route route = PageRoutes.of("/encounter/chartspace/block");

        assertThat(route.controllerType()).isEqualTo(ChartSpaceBlockController.class);
        assertThat(route.outcomes()).isEmpty();
    }

    @org.junit.jupiter.api.Nested
    @org.junit.jupiter.api.DisplayName("several boxes in one request (ids=a,b,c)")
    class Batch {

        @BeforeEach
        void asBatch() {
            request.removeParameter("id");
            request.setParameter("demographicNo", "2");
        }

        @Test
        @org.junit.jupiter.api.DisplayName("should answer each known box under its id, leaving out unknown ids and repeats")
        void shouldAnswerKnownBoxes_byId() throws Exception {
            allowEChartRead();
            when(loader.load(info, 2)).thenReturn(new AllergyBlockDto(BlockStatus.OK,
                    List.of(new AllergyBlockDto.Item("FAKE pollen", "3", "", ""))));
            request.setParameter("ids", "allergies,bogus,allergies,<x>");

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            JsonNode blocks = JSON.readTree(response.getContentAsString()).get("blocks");
            assertThat(blocks.size()).isEqualTo(1);
            assertThat(blocks.get("allergies").get("items").get(0).get("description").asText()).isEqualTo("FAKE pollen");
            assertThat(response.getContentAsString()).doesNotContain("bogus").doesNotContain("<x>");
            org.mockito.Mockito.verify(loader).load(info, 2);
        }

        @Test
        @org.junit.jupiter.api.DisplayName("should answer a box whose load fails with ERROR, as a failed single request would")
        void shouldAnswerError_whenOneBoxFails() throws Exception {
            allowEChartRead();
            when(loader.load(info, 2)).thenThrow(new IllegalStateException("FAKE failure"));
            request.setParameter("ids", "allergies");

            action.execute(request, response);

            assertThat(JSON.readTree(response.getContentAsString()).get("blocks").get("allergies").get("status").asText())
                    .isEqualTo("ERROR");
        }

        @Test
        @org.junit.jupiter.api.DisplayName("should apply each box's navbar gate, as alone")
        void shouldApplyGate_perBox() throws Exception {
            allowEChartRead();
            when(roles.canReadNavbarModule(any(), anyString(), anyInt())).thenReturn(false);
            request.setParameter("ids", "allergies");

            action.execute(request, response);

            assertThat(JSON.readTree(response.getContentAsString()).get("blocks").get("allergies").get("status").asText())
                    .isEqualTo("NO_ACCESS");
            org.mockito.Mockito.verify(loader, org.mockito.Mockito.never()).load(any(LoggedInInfo.class), org.mockito.ArgumentMatchers.anyInt());
        }

        @Test
        @org.junit.jupiter.api.DisplayName("should refuse no ids, or more than the most a page asks for, with 400")
        void shouldRefuse_whenIdsEmptyOrTooMany() throws Exception {
            allowEChartRead();
            request.setParameter("ids", ",");
            action.execute(request, response);
            assertThat(response.getStatus()).isEqualTo(400);

            response = new MockHttpServletResponse();
            request.setParameter("ids", String.join(",", java.util.stream.IntStream.rangeClosed(1, ChartSpaceBlockController.MAX_BATCH + 1)
                    .mapToObj(n -> "w" + n).toList()));
            action.execute(request, response);
            assertThat(response.getStatus()).isEqualTo(400);
        }

        @Test
        @org.junit.jupiter.api.DisplayName("should run the patient checks first, loading nothing without eChart access")
        void shouldRefuse_withoutEChartRead() {
            request.setParameter("ids", "allergies");

            org.assertj.core.api.Assertions.assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class);
            org.mockito.Mockito.verify(loader, org.mockito.Mockito.never()).load(any(ChartSpaceBlockContext.class));
        }
    }
}
