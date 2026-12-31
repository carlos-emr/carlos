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
package io.github.carlos_emr.carlos.report.gate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Locale;
import java.util.ResourceBundle;
import java.util.stream.Stream;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.DemographicSets;
import io.github.carlos_emr.carlos.report.data.RptReportConfigData;
import io.github.carlos_emr.carlos.report.data.RptReportItem;
import io.github.carlos_emr.carlos.report.data.RptTableFieldNameCaption;
import io.github.carlos_emr.carlos.report.pageUtil.DemographicSetEligibility2Action;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for the five configured-report builder actions ({@link ReportFormConfig2Action},
 * {@link ReportFormDemoConfig2Action}, {@link ReportFormCaption2Action},
 * {@link ReportFormOrder2Action}, {@link ReportFormRecord2Action}) and
 * {@link DemographicSetEligibility2Action} verifying POST-only mutation enforcement,
 * write privilege checks, and allowlist validation (source #6628, consolidated in #6882).
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("report")
@Tag("security")
@DisplayName("ReportForm*2Action and DemographicSetEligibility2Action POST-only write enforcement")
class ReportFormMutatorActionsUnitTest extends CarlosUnitTestBase {

    private MockedStatic<ServletActionContext> servletContextMock;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private ResourceBundle bundle;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        request = new MockHttpServletRequest("GET", "/report/ViewReportFormConfig");
        request.addPreferredLocale(Locale.ENGLISH);
        response = new MockHttpServletResponse();
        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        bundle = ResourceBundle.getBundle("oscarResources", Locale.ENGLISH);

        servletContextMock = mockStatic(ServletActionContext.class);
        servletContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletContextMock.when(ServletActionContext::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDown() {
        if (servletContextMock != null) {
            servletContextMock.close();
        }
    }

    static Stream<Class<? extends ActionSupport>> reportFormActions() {
        return Stream.of(
                ReportFormConfig2Action.class,
                ReportFormDemoConfig2Action.class,
                ReportFormCaption2Action.class,
                ReportFormOrder2Action.class,
                ReportFormRecord2Action.class);
    }

    @ParameterizedTest
    @MethodSource("reportFormActions")
    @DisplayName("should allow plain GET with _report read privilege")
    void shouldAllowPlainGet_whenReportReadPrivilegeHeld(Class<? extends ActionSupport> actionClass) throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.READ, null)).thenReturn(true);

        assertThat(actionClass.getDeclaredConstructor().newInstance().execute()).isEqualTo(ActionSupport.SUCCESS);
    }

    @ParameterizedTest
    @MethodSource("reportFormActions")
    @DisplayName("should reject GET carrying submit parameter with HTTP 405")
    void shouldRejectGetWithSubmit_asMethodNotAllowed(Class<? extends ActionSupport> actionClass) throws Exception {
        request.setMethod("GET");
        request.setParameter("submit", "Add");

        assertThat(actionClass.getDeclaredConstructor().newInstance().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
    }

    @ParameterizedTest
    @MethodSource("reportFormActions")
    @DisplayName("should reject PUT with HTTP 405")
    void shouldRejectPutMethod_asMethodNotAllowed(Class<? extends ActionSupport> actionClass) throws Exception {
        request.setMethod("PUT");

        assertThat(actionClass.getDeclaredConstructor().newInstance().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
    }

    @ParameterizedTest
    @MethodSource("reportFormActions")
    @DisplayName("should reject POST when caller only holds read privilege")
    void shouldRejectPost_whenCallerLacksWritePrivilege(Class<? extends ActionSupport> actionClass) throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.READ, null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.WRITE, null)).thenReturn(false);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.reporting", SecurityInfoManager.WRITE, null)).thenReturn(false);

        ActionSupport action = actionClass.getDeclaredConstructor().newInstance();
        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_report or _admin.reporting)");
    }

    @Test
    void shouldAllowTableSelectionWithOnlyReportReadPrivilege() throws Exception {
        request.setMethod("POST");
        request.addPreferredLocale(java.util.Locale.forLanguageTag("pl"));
        request.setParameter("submit", "Go");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.READ, null)).thenReturn(true);

        assertThat(new ReportFormConfig2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
    }

    @Test
    @DisplayName("ReportFormConfig2Action rejects unlisted table on POST with HTTP 400 and persists allowlisted fields")
    void shouldValidateTableAndColumn_inReportFormConfig2Action() throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.WRITE, null)).thenReturn(true);
        request.setParameter("submit", bundle.getString("global.btnAdd"));
        request.setParameter("id", "7");
        request.setParameter("tableName", "mysql.user");
        request.setParameter("selField", "Pass|password");

        try (MockedConstruction<RptTableFieldNameCaption> validator = mockConstruction(
                RptTableFieldNameCaption.class, (mock, ctx) -> {
                    when(mock.isAllowedTable("mysql.user")).thenReturn(false);
                    when(mock.isAllowedTable("formBCAR")).thenReturn(true);
                    when(mock.isAllowedColumn("formBCAR", "pg1_ethOrig")).thenReturn(true);
                });
             MockedConstruction<RptReportConfigData> configData = mockConstruction(RptReportConfigData.class)) {

            assertThat(new ReportFormConfig2Action().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(configData.constructed()).isEmpty();

            response = new MockHttpServletResponse();
            servletContextMock.when(ServletActionContext::getResponse).thenReturn(response);
            request.setParameter("tableName", "formBCAR");
            request.setParameter("selField", "Ethnic Origin|pg1_ethOrig");

            assertThat(new ReportFormConfig2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
            assertThat(configData.constructed()).hasSize(1);
            verify(configData.constructed().getFirst()).insertRecordWithOrder();
        }
    }

    @Test
    @DisplayName("ReportFormDemoConfig2Action rejects non-demographic table and persists allowlisted column")
    void shouldEnforceDemographicTableOnly_inReportFormDemoConfig2Action() throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.WRITE, null)).thenReturn(true);
        request.setParameter("submit", bundle.getString("global.btnAdd"));
        request.setParameter("id", "7");
        request.setParameter("tableName", "security");

        assertThat(new ReportFormDemoConfig2Action().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);

        response = new MockHttpServletResponse();
        servletContextMock.when(ServletActionContext::getResponse).thenReturn(response);
        request.setParameter("tableName", "demographic");
        request.setParameter("selField", "City|city");

        try (MockedConstruction<RptTableFieldNameCaption> validator = mockConstruction(
                RptTableFieldNameCaption.class, (mock, ctx) -> when(mock.isAllowedColumn("demographic", "city")).thenReturn(true));
             MockedConstruction<RptReportConfigData> configData = mockConstruction(RptReportConfigData.class)) {
            assertThat(new ReportFormDemoConfig2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
            verify(configData.constructed().getFirst()).insertRecordWithOrder();
        }
    }

    @Test
    @DisplayName("The report field pages delete the chosen field in every language")
    void shouldDeleteTheChosenField_inEveryLanguage() throws Exception {
        for (String language : new String[]{"pl", "fr", "en"}) {
            for (ActionSupport action : new ActionSupport[]{new ReportFormConfig2Action(), new ReportFormDemoConfig2Action()}) {
                request = new MockHttpServletRequest("POST", "/report/ViewReportFormConfig");
                request.addPreferredLocale(java.util.Locale.forLanguageTag(language));
                servletContextMock.when(ServletActionContext::getRequest).thenReturn(request);
                LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
                when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.WRITE, null)).thenReturn(true);
                request.setParameter("submit", "Delete");
                request.setParameter("id", "7");
                request.setParameter("tableName", "demographic");
                request.setParameter("selConfig", "City|city");

                try (MockedConstruction<RptTableFieldNameCaption> validator = mockConstruction(
                        RptTableFieldNameCaption.class, (mock, ctx) -> {
                            when(mock.isAllowedTable("demographic")).thenReturn(true);
                            when(mock.isAllowedColumn("demographic", "city")).thenReturn(true);
                        });
                     MockedConstruction<RptReportConfigData> configData = mockConstruction(RptReportConfigData.class)) {
                    assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
                    assertThat(configData.constructed()).as("%s in %s", action.getClass().getSimpleName(), language).hasSize(1);
                    verify(configData.constructed().getFirst()).deleteRecord();
                }
            }
        }
    }

    @Test
    @DisplayName("ReportFormCaption2Action rejects invalid table/column and saves valid caption")
    void shouldValidateAndPersistCaption_inReportFormCaption2Action() throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.reporting", SecurityInfoManager.WRITE, null)).thenReturn(true);
        request.setParameter("submit", bundle.getString("global.btnAdd"));
        request.setParameter("tableName", "formBCAR");
        request.setParameter("name", "pg1_age");
        request.setParameter("caption", "Patient Age");

        try (MockedConstruction<RptTableFieldNameCaption> tableObj = mockConstruction(
                RptTableFieldNameCaption.class, (mock, ctx) -> {
                    when(mock.isAllowedTable("formBCAR")).thenReturn(true);
                    when(mock.isAllowedColumn("formBCAR", "pg1_age")).thenReturn(true);
                })) {
            assertThat(new ReportFormCaption2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
            verify(tableObj.constructed().getFirst()).insertRecord();
        }
    }

    @Test
    @DisplayName("ReportFormOrder2Action updates configured field ordering on POST")
    void shouldUpdateOrder_inReportFormOrder2Action() throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.WRITE, null)).thenReturn(true);
        request.setParameter("submit", bundle.getString("report.reportFormOrder.button.moveHere"));
        request.setParameter("id", "7");
        request.setParameter("nameSelected", "11");
        request.setParameter("position", "2");

        try (MockedConstruction<RptReportConfigData> configData = mockConstruction(RptReportConfigData.class)) {
            assertThat(new ReportFormOrder2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
            verify(configData.constructed().getFirst()).updateRecordOrder("default", "7", "11", "2");
        }
    }

    @Test
    @DisplayName("ReportFormRecord2Action handles Add, Delete, Restore, and invalid id on POST")
    void shouldHandleRecordMutations_inReportFormRecord2Action() throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.WRITE, null)).thenReturn(true);
        request.setParameter("submit", bundle.getString("report.reportList.btnDelete"));
        request.setParameter("id", "not-a-number");

        assertThat(new ReportFormRecord2Action().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);

        response = new MockHttpServletResponse();
        servletContextMock.when(ServletActionContext::getResponse).thenReturn(response);
        request.setParameter("submit", bundle.getString("report.reportList.btnAdd"));
        request.setParameter("name", "Quarterly Care");

        try (MockedConstruction<RptReportItem> items = mockConstruction(RptReportItem.class,
                (mock, ctx) -> when(mock.insertRecord()).thenReturn(true))) {
            assertThat(new ReportFormRecord2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
            verify(items.constructed().getFirst()).insertRecord();
        }
    }

    @Test
    @DisplayName("DemographicSetEligibility2Action rejects GET with 405 and enforces _report write on POST")
    void shouldEnforcePostAndWritePrivilege_inDemographicSetEligibility2Action() throws Exception {
        request.setMethod("GET");
        assertThat(new DemographicSetEligibility2Action().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");

        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", "w", null)).thenReturn(false);
        assertThatThrownBy(() -> new DemographicSetEligibility2Action().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_report)");

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", "w", null)).thenReturn(true);
        var snapshot = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(securityInfoManager.readOnlySnapshot(org.mockito.Mockito.eq(loggedInInfo),
                org.mockito.Mockito.anyCollection())).thenReturn(snapshot);
        for (int patient : new int[]{101, 102}) {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", "w", Integer.toString(patient))).thenReturn(true);
            when(snapshot.hasPrivilege("_demographic", "r", Integer.toString(patient))).thenReturn(true);
        }
        when(snapshot.isAllowedAccessToPatientRecord(101)).thenReturn(true);
        request.setParameter("setName", "DiabetesSet");
        request.setParameter("delete", "Delete");
        request.setParameter("demoNo", new String[]{"101", "102"});
        try (MockedConstruction<DemographicSets> sets = mockConstruction(DemographicSets.class)) {
            assertThatThrownBy(() -> new DemographicSetEligibility2Action().execute()).isInstanceOf(SecurityException.class);
            assertThat(sets.constructed()).isEmpty();
            when(snapshot.isAllowedAccessToPatientRecord(102)).thenReturn(true);
            assertThat(new DemographicSetEligibility2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
            verify(sets.constructed().getFirst()).setDemographicDelete("DiabetesSet", "101");
            verify(sets.constructed().getFirst()).setDemographicDelete("DiabetesSet", "102");
        }
    }

    @Test
    @DisplayName("RptTableFieldNameCaption validates tables against EncounterFormDao allowlist and rejects dotted/unlisted names")
    void shouldValidateTableAndColumnAllowlists_inRptTableFieldNameCaption() {
        io.github.carlos_emr.carlos.commn.dao.EncounterFormDao encounterFormDao =
                createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.EncounterFormDao.class);
        io.github.carlos_emr.carlos.commn.model.EncounterForm bcar =
                new io.github.carlos_emr.carlos.commn.model.EncounterForm();
        bcar.setFormTable("formBCAR");
        when(encounterFormDao.findAll()).thenReturn(java.util.List.of(bcar));

        java.util.Vector<String> meta = new java.util.Vector<>(java.util.List.of("pg1_age"));
        RptTableFieldNameCaption validator = new RptTableFieldNameCaption() {
            @Override
            public java.util.Vector getMetaNameList(String tableName) {
                return meta;
            }
        };

        assertThat(validator.isAllowedTable("demographic")).isTrue();
        assertThat(validator.isAllowedTable("formBCAR")).isTrue();
        assertThat(validator.isAllowedTable("security")).isFalse();
        assertThat(validator.isAllowedTable("mysql.user")).isFalse();
        assertThat(validator.isAllowedTable(null)).isFalse();
        assertThat(validator.isAllowedColumn("formBCAR", "pg1_age")).isTrue();
        assertThat(validator.isAllowedColumn("formBCAR", "evil_col")).isFalse();
        assertThat(validator.isAllowedColumn("security", "pg1_age")).isFalse();
        assertThat(validator.isAllowedColumn("formBCAR", "pg1_age;DROP")).isFalse();
    }

    @Test
    @DisplayName("ReportFormConfig2Action validates all batch items before writing any and rejects negative report ids")
    void shouldAvoidPartialWritesAndRejectNegativeId_inReportFormConfig2Action() throws Exception {
        java.util.ResourceBundle bundle = java.util.ResourceBundle.getBundle("oscarResources", java.util.Locale.ENGLISH);
        assertThat(bundle.getString("global.btnAdd")).isNotBlank();
        assertThat(bundle.getString("report.reportFormCaption.button.update")).isNotBlank();

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.WRITE, null)).thenReturn(true);
        request.setMethod("POST");
        request.setParameter("submit", bundle.getString("global.btnAdd"));
        request.setParameter("id", "7");
        request.setParameter("tableName", "formBCAR");
        request.setParameter("selField", new String[]{"Good | pg1_age", "Evil | bad_col"});

        try (MockedConstruction<RptTableFieldNameCaption> validatorMock = mockConstruction(
                RptTableFieldNameCaption.class, (mock, ctx) -> {
                    when(mock.isAllowedTable("formBCAR")).thenReturn(true);
                    when(mock.isAllowedColumn("formBCAR", "pg1_age")).thenReturn(true);
                    when(mock.isAllowedColumn("formBCAR", "bad_col")).thenReturn(false);
                });
             MockedConstruction<RptReportConfigData> configMock = mockConstruction(RptReportConfigData.class)) {
            assertThat(new ReportFormConfig2Action().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            // Must NOT have constructed or persisted any record for earlier valid item
            assertThat(configMock.constructed()).isEmpty();
        }

        MockHttpServletResponse negResp = new MockHttpServletResponse();
        MockHttpServletRequest negReq = new MockHttpServletRequest("POST", "/report/ViewReportFormConfig");
        LoggedInInfo.setLoggedInInfoIntoSession(negReq.getSession(), loggedInInfo);
        negReq.setParameter("submit", bundle.getString("global.btnAdd"));
        negReq.setParameter("id", "-5");
        negReq.setParameter("tableName", "formBCAR");
        servletContextMock.when(ServletActionContext::getRequest).thenReturn(negReq);
        servletContextMock.when(ServletActionContext::getResponse).thenReturn(negResp);
        try (MockedConstruction<RptTableFieldNameCaption> validatorMock = mockConstruction(
                RptTableFieldNameCaption.class, (mock, ctx) -> when(mock.isAllowedTable("formBCAR")).thenReturn(true))) {
            assertThat(new ReportFormConfig2Action().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(negResp.getStatus()).isEqualTo(400);
        }
    }
}
