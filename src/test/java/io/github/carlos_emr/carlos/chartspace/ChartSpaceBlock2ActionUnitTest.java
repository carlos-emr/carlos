/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ActionContext;
import org.junit.jupiter.api.AfterEach;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ChartSpaceBlock2Action}; no Spring context. The
 * validator is real (built on a mock {@code SecurityInfoManager}) so the
 * check order is exercised end to end; the loader is a mock.
 *
 * @since 2026-10-09
 */
@Tag("unit")
class ChartSpaceBlock2ActionUnitTest {

    private static final String SESSION_KEY = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
    private static final ObjectMapper JSON = new ObjectMapper();

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo info;
    private SecurityInfoManager securityInfoManager;
    private CaseManagementManager caseManagementManager;
    private AllergyBlockLoader loader;
    private ChartSpaceBlock2Action action;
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
        ActionContext.of().withServletRequest(request).withServletResponse(response).bind();
        securityInfoManager = mock(SecurityInfoManager.class);
        roles = mock(ChartSpaceRoleChecks.class);
        widgets = mock(ChartSpaceWidgetResolver.class);
        when(roles.hasReadAccess(anyString(), anyString())).thenReturn(true);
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
        action = new ChartSpaceBlock2Action(new ChartSpaceRequestValidator(securityInfoManager, caseManagementManager),
                new ChartSpaceBlockResolver(List.of(loader)), widgets, roles);
        request.setParameter("id", AllergyBlockLoader.BLOCK_ID);
    }

    @AfterEach
    void tearDown() {
        ActionContext.clear();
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

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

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

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("status").asText()).isEqualTo("NO_ACCESS");
        assertThat(body.get("items").isArray()).isTrue();
        assertThat(body.get("items")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"unknown", "", "Allergies"})
    void shouldReturn404WithoutLoading_whenBlockIdIsUnknown(String id) throws Exception {
        request.setParameter("demographicNo", "2");
        request.setParameter("id", id);
        allowEChartRead();

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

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
        action = new ChartSpaceBlock2Action(new ChartSpaceRequestValidator(securityInfoManager, caseManagementManager),
                new ChartSpaceBlockResolver(List.of(loader, medications)), widgets, roles);
        request.setParameter("demographicNo", "2");
        request.setParameter("id", MedicationBlockLoader.BLOCK_ID);
        allowEChartRead();

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("status").asText()).isEqualTo("OK");
        assertThat(body.get("items").get(0).get("instructions").asText()).isEqualTo("FAKE DRUG 1 TID");
        assertThat(body.get("items").get(0).get("longTerm").asBoolean()).isTrue();
        verify(loader, never()).load(any(), anyInt());
    }

    @Test
    void shouldPassTheSessionRoleNames_asTheLegacyEchartBuildsThem() throws Exception {
        request.getSession().setAttribute("userrole", "doctor,admin");
        request.getSession().setAttribute("user", "999998");
        ChartSpaceBlockLoader roleAware = mock(ChartSpaceBlockLoader.class);
        when(roleAware.blockId()).thenReturn("roleAware");
        when(roleAware.load(any(ChartSpaceBlockContext.class))).thenReturn(new RowBlockDto(BlockStatus.EMPTY, List.of()));
        action = new ChartSpaceBlock2Action(new ChartSpaceRequestValidator(securityInfoManager, caseManagementManager),
                new ChartSpaceBlockResolver(List.of(roleAware)), widgets, roles);
        request.setParameter("demographicNo", "2");
        request.setParameter("id", "roleAware");
        allowEChartRead();

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        verify(roleAware).load(new ChartSpaceBlockContext(info, 2, "doctor,admin,999998"));
    }

    @Test
    void shouldPassTheChartsProgram_onlyToBlocksThatFilterByIt() throws Exception {
        // The program this session captured for patient 2 (ChartProgramContext.remember).
        request.getSession().setAttribute(
                io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.class.getName() + ".2", "10016");
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        ChartSpaceBlockLoader history = mock(ChartSpaceBlockLoader.class);
        when(history.blockId()).thenReturn("history");
        when(history.needsProgram()).thenReturn(true);
        when(history.load(any(ChartSpaceBlockContext.class))).thenReturn(new RowBlockDto(BlockStatus.EMPTY, List.of()));
        ChartSpaceBlockLoader plain = mock(ChartSpaceBlockLoader.class);
        when(plain.blockId()).thenReturn("plain");
        when(plain.load(any(ChartSpaceBlockContext.class))).thenReturn(new RowBlockDto(BlockStatus.EMPTY, List.of()));
        action = new ChartSpaceBlock2Action(new ChartSpaceRequestValidator(securityInfoManager, caseManagementManager),
                new ChartSpaceBlockResolver(List.of(history, plain)), widgets, roles);
        request.setParameter("demographicNo", "2");
        allowEChartRead();

        request.setParameter("id", "history");
        action.execute();
        request.setParameter("id", "plain");
        action.execute();

        verify(history).load(new ChartSpaceBlockContext(info, 2, "doctor,999998", "10016"));
        verify(plain).load(new ChartSpaceBlockContext(info, 2, "doctor,999998", null));
    }

    @Test
    void shouldAnswerNoAccessWithoutLoading_whenTheLegacyNavbarGateDeniesTheBox() throws Exception {
        request.getSession().setAttribute("userrole", "receptionist");
        request.getSession().setAttribute("user", "999998");
        when(roles.hasReadAccess("_allergies", "receptionist,999998")).thenReturn(false);
        request.setParameter("demographicNo", "2");
        allowEChartRead();

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(JSON.readTree(response.getContentAsString()).get("status").asText()).isEqualTo("NO_ACCESS");
        verify(loader, never()).load(any(), anyInt());
    }

    @Test
    void shouldGateEveryBoxWithALegacyNavbarCommand_butNotTheHistoryBoxes() {
        assertThat(LegacyNavbarCommands.gateObject(MedicationBlockLoader.BLOCK_ID)).contains("_rx");
        assertThat(LegacyNavbarCommands.gateObject(DecisionSupportBlockLoader.BLOCK_ID)).contains("_guidelines");
        assertThat(LegacyNavbarCommands.gateObject(FamilyDoctorBlockLoader.BLOCK_ID)).contains("_fdoc");
        assertThat(LegacyNavbarCommands.gateObject(ChartSpaceCppBlocks.SOCIAL_HISTORY)).isEmpty();
        assertThat(LegacyNavbarCommands.gateObject(null)).isEmpty();
        // Every built block is gated, except the history boxes, which check "_" + issue code themselves.
        java.util.Set<String> history = java.util.Set.of(ChartSpaceCppBlocks.SOCIAL_HISTORY, ChartSpaceCppBlocks.MEDICAL_HISTORY,
                ChartSpaceCppBlocks.CONCERNS, ChartSpaceCppBlocks.REMINDERS, ChartSpaceCppBlocks.FAMILY_HISTORY,
                ChartSpaceCppBlocks.OTHER_MEDS, ChartSpaceCppBlocks.RISK_FACTORS);
        assertThat(LegacyNavbarCommands.blockIds()).containsExactlyInAnyOrderElementsOf(
                ChartSpaceTestBlocks.BUILT.stream().filter(id -> !history.contains(id)).toList());
    }

    @Test
    void shouldServeAWidget_withTheSettingsOfTheProvidersOwnLayout() throws Exception {
        ChartSpaceWidgetType type = mock(ChartSpaceWidgetType.class);
        java.util.Map<String, Object> settings = java.util.Map.of("mtype", "ECG");
        when(widgets.find("999998", "w3")).thenReturn(java.util.Optional.of(
                new ChartSpaceWidgetResolver.Found(new ChartSpaceWidget("latestResult", "ECG", settings), type)));
        when(type.load(any(), any())).thenReturn(new RowBlockDto(BlockStatus.OK,
                List.of(new RowBlockDto.Row("Sinus rhythm", "", "2026-11-14", "", "", List.of()))));
        request.setParameter("demographicNo", "2");
        request.setParameter("id", "w3");
        // A request cannot change the widget's settings: only its id is read.
        request.setParameter("mtype", "HOLT");
        allowEChartRead();

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        verify(type).load(new ChartSpaceBlockContext(info, 2, "null,null", null), settings);
        assertThat(JSON.readTree(response.getContentAsString()).get("items").get(0).get("title").asText())
                .isEqualTo("Sinus rhythm");
    }

    @Test
    void shouldReturn404WithoutLoading_whenBlockIdIsMissing() throws Exception {
        request.removeParameter("id");
        request.setParameter("demographicNo", "2");
        allowEChartRead();

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(404);
        verify(loader, never()).load(any(), anyInt());
    }

    @Test
    void shouldRefuseBeforeLookingUpTheBlock_whenEChartReadMissing() {
        request.setParameter("demographicNo", "2");
        request.setParameter("id", "unknown");

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_eChart)");
    }

    @Test
    void shouldThrowSecurityException_whenEChartReadMissing() {
        request.setParameter("demographicNo", "2");

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_eChart)");
        verify(loader, never()).load(any(), anyInt());
    }

    @Test
    void shouldReturn400_whenDemographicNoInvalid() throws Exception {
        request.setParameter("demographicNo", "abc");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(securityInfoManager);
        verify(loader, never()).load(any(), anyInt());
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE"})
    void shouldReturn405_forNonGetMethods(String method) throws Exception {
        request.setMethod(method);
        request.setParameter("demographicNo", "2");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
        verify(loader, never()).load(any(), anyInt());
    }

    @Test
    void shouldMapRoute_withoutResults() throws Exception {
        var action = ViewChartSpace2ActionIntegrationTest.findAction(
                ViewChartSpace2ActionIntegrationTest.parseStrutsConfig(
                        ViewChartSpace2ActionIntegrationTest.ENCOUNTER_CONFIG),
                "encounter/chartspace/block");

        assertThat(action).as("encounter/chartspace/block action mapping").isNotNull();
        assertThat(action.getAttribute("class")).isEqualTo(ChartSpaceBlock2Action.SPRING_BEAN_NAME);
        assertThat(action.getElementsByTagName("result").getLength()).isZero();
    }
}
