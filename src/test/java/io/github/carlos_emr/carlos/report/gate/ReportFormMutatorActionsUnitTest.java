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

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ReportConfigDao;
import io.github.carlos_emr.carlos.commn.dao.ReportItemDao;
import io.github.carlos_emr.carlos.commn.model.ReportConfig;
import io.github.carlos_emr.carlos.commn.model.ReportItem;
import io.github.carlos_emr.carlos.commn.service.ReportConfigurationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.service.ReportFieldService;
import io.github.carlos_emr.carlos.report.service.ReportFieldService.Field;
import io.github.carlos_emr.carlos.report.service.ReportListService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The pages that set up the configured reports ({@link ReportFormController}, {@link ReportFormFieldsController}): who may
 * change them, that only a POST does, and that only a field that the table has is ever stored (#6628, #6882).
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("report")
@Tag("security")
@DisplayName("Configured-report builder: POST-only write enforcement")
class ReportFormMutatorActionsUnitTest {

    private static final int REPORT = 7;

    private final ReportItemDao reports = mock(ReportItemDao.class);
    private final ReportConfigDao configured = mock(ReportConfigDao.class);
    private final ReportConfigurationService configuration = mock(ReportConfigurationService.class);
    private final ReportFieldService fields = mock(ReportFieldService.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ReportFormController list = new ReportFormController(new ReportListService(reports));
    private final ReportFormFieldsController fieldPages = new ReportFormFieldsController(reports, configured, configuration, fields);
    private PageServletFixture listPages;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        ReportItem report = new ReportItem();
        report.setId(REPORT);
        report.setReportName("FAKE report");
        when(reports.find(REPORT)).thenReturn(report);
        when(fields.isReportTable("formBCAR")).thenReturn(true);
        when(fields.fields("formBCAR")).thenReturn(List.of(new Field("pg1_ethOrig", "Ethnic Origin"), new Field("pg1_age", "")));
        when(fields.fields("demographic")).thenReturn(List.of(new Field("city", "City")));
        listPages = PageServletFixture.with(rights, ReportFormController.class, () -> list);
        pages = PageServletFixture.with(rights, ReportFormFieldsController.class, () -> fieldPages);
    }

    @AfterEach
    void tearDown() {
        listPages.close();
        pages.close();
    }

    @ParameterizedTest
    @CsvSource({"show,r", "add,w", "delete,w", "restore,w"})
    void shouldNeedTheRight_forTheListOfReports(String handler, String level) {
        DeclaredRights.assertNeeds(list, handler, level, "_report", "_admin.reporting");
    }

    @ParameterizedTest
    @CsvSource({"showFormFields,r", "selectForm,r", "addFormField,w", "removeFormField,w", "showPatientFields,r",
            "addPatientField,w", "removePatientField,w", "showCaptions,r", "saveCaption,w", "showOrder,r", "move,w"})
    void shouldNeedTheRight_forTheFieldsOfAReport(String handler, String level) {
        DeclaredRights.assertNeeds(fieldPages, handler, level, "_report", "_admin.reporting");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/report/ReportFormRecordAdd", "/report/ReportFormRecordDelete", "/report/ReportFormRecordRestore",
            "/report/ReportFormConfigAddField", "/report/ReportFormConfigDeleteField", "/report/ReportFormDemoConfigAddField",
            "/report/ReportFormDemoConfigDeleteField", "/report/ReportFormCaptionSave", "/report/ReportFormOrderMove"})
    @DisplayName("should change nothing for a GET or a PUT")
    void shouldChangeNothing_withoutPost(String address) throws Exception {
        for (String method : new String[]{"GET", "PUT"}) {
            MockHttpServletResponse response = send(method, address, "id", "7", "tableName", "formBCAR", "selField", "pg1_age",
                    "selConfig", "11", "name", "pg1_age", "caption", "Age", "nameSelected", "11", "target", "12");

            assertThat(response.getStatus()).as(method).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(configuration, reports);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/report/ViewReportFormConfig", "/report/ViewReportFormDemoConfig", "/report/ViewReportFormCaption",
            "/report/ViewReportFormOrder", "/report/ViewReportFormRecord"})
    @DisplayName("should refuse the parameter submit on the address of a page")
    void shouldRefuseTheFormerParameter_onTheAddressOfThePage(String address) throws Exception {
        assertThat(send("GET", address, "id", "7", "tableName", "formBCAR").getStatus()).isEqualTo(200);
        assertThat(send("GET", address, "id", "7", "tableName", "formBCAR", "submit", "Add").getStatus()).isEqualTo(400);
        assertThat(send("POST", address, "id", "7", "tableName", "formBCAR", "submit", "Delete").getStatus()).isEqualTo(405);
        verifyNoInteractions(configuration);
        verify(reports, never()).updateStatus(anyInt(), anyInt());
    }

    @Test
    @DisplayName("should show the first form of the report when none is named")
    void shouldShowTheFirstForm_whenNoneIsNamed() throws Exception {
        when(configured.findFormTableNames(REPORT)).thenReturn(List.of("formBCAR", "formRourke"));
        when(configured.findByReportIdAndSave(REPORT, "default")).thenReturn(List.of(stored(11, "demographic", "city", " City "),
                stored(12, "formBCAR", "pg1_age", "Age")));
        MockHttpServletRequest request = sent("GET", "/report/ViewReportFormConfig", "id", "7");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/report/reportFormConfig.jsp");

        assertThat(request.getAttribute("tableName")).isEqualTo("formBCAR");
        // The field "pg1_age" is offered again, since the report shows it under another caption.
        assertThat(request.getAttribute("availableFields")).isEqualTo(fields.fields("formBCAR"));

        request = sent("GET", "/report/ViewReportFormDemoConfig", "id", "7");
        pages.send(request);
        assertThat(request.getAttribute("availableFields")).isEqualTo(List.of());
    }

    @ParameterizedTest
    @CsvSource({"formBCAR,formBCAR", "mysql.user,''", "security,''"})
    @DisplayName("should show the chosen form only if it is one")
    void shouldShowTheChosenTable_onlyForAForm(String chosen, String shown) throws Exception {
        MockHttpServletRequest request = sent("POST", "/report/ReportFormConfigSelectTable", "id", "7", "tableName", "", "selTable", chosen);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/report/reportFormConfig.jsp");

        assertThat(request.getAttribute("tableName")).isEqualTo(shown);
    }

    @Test
    @DisplayName("should store a field of the table with its caption")
    void shouldStoreTheField_withTheCaptionThatTheClinicGaveIt() throws Exception {
        assertThat(send("POST", "/report/ReportFormConfigAddField", "id", "7", "tableName", "formBCAR", "selField", "pg1_ethOrig")
                .getForwardedUrl()).isEqualTo("/WEB-INF/jsp/report/reportFormConfig.jsp");
        assertThat(send("POST", "/report/ReportFormDemoConfigAddField", "id", "7", "selField", "city")
                .getForwardedUrl()).isEqualTo("/WEB-INF/jsp/report/reportFormDemoConfig.jsp");

        ArgumentCaptor<ReportConfig> added = ArgumentCaptor.forClass(ReportConfig.class);
        verify(configuration, times(2)).insertWithOrder(added.capture());
        assertThat(added.getAllValues()).extracting(ReportConfig::getReportId, ReportConfig::getTableName, ReportConfig::getName,
                        ReportConfig::getCaption, ReportConfig::getSave)
                .containsExactly(tuple(REPORT, "formBCAR", "pg1_ethOrig", "Ethnic Origin", "default"),
                        tuple(REPORT, "demographic", "city", "City", "default"));
    }

    @ParameterizedTest
    @CsvSource({"mysql.user,password", "security,password", "formBCAR,bad_col", "formBCAR,'pg1_age;DROP'", "formBCAR,'pg1_age,bad_col'",
            "formBCAR,demographic_no"})
    @DisplayName("should refuse a field that the page does not offer and write nothing")
    void shouldRefuseTheField_whenTheTableDoesNotOfferIt(String table, String column) throws Exception {
        assertThat(send("POST", "/report/ReportFormConfigAddField", "id", "7", "tableName", table, "selField", column).getStatus()).isEqualTo(400);
        assertThat(send("POST", "/report/ReportFormCaptionSave", "id", "7", "tableName", table, "name", column, "caption", "x")
                .getStatus()).isEqualTo(400);
        assertThat(send("POST", "/report/ReportFormDemoConfigAddField", "id", "7", "selField", column).getStatus()).isEqualTo(400);

        verifyNoInteractions(configuration);
    }

    @Test
    @DisplayName("should refuse the request when one of two fields does not exist")
    void shouldWriteNothing_whenTwoFieldsAreSent() throws Exception {
        MockHttpServletRequest request = sent("POST", "/report/ReportFormConfigAddField", "id", "7", "tableName", "formBCAR");
        request.setParameter("selField", "pg1_age", "bad_col");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(configuration);
    }

    @ParameterizedTest
    @CsvSource({"-5,404", "8,404", "abc,400", "'',400"})
    @DisplayName("should store nothing for a report that does not exist")
    void shouldStoreNothing_withoutTheReport(String id, int status) throws Exception {
        assertThat(send("POST", "/report/ReportFormConfigAddField", "id", id, "tableName", "formBCAR", "selField", "pg1_age").getStatus())
                .isEqualTo(status);
        assertThat(send("GET", "/report/ViewReportFormConfig", "id", id).getStatus()).isEqualTo(status);

        verifyNoInteractions(configuration);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/report/ReportFormConfigDeleteField", "/report/ReportFormDemoConfigDeleteField"})
    @DisplayName("should take out the chosen field, also one of the other page")
    void shouldTakeOutTheChosenField_ofAnyTable(String address) throws Exception {
        when(configured.findByReportIdAndSave(REPORT, "default")).thenReturn(List.of(stored(11, "demographic", "city", "City"),
                stored(12, "formBCAR", "pg1_age", "Age")));

        assertThat(send("POST", address, "id", "7", "tableName", "formBCAR", "selConfig", "11").getStatus()).isEqualTo(200);
        assertThat(send("POST", address, "id", "7", "tableName", "formBCAR", "selConfig", "12").getStatus()).isEqualTo(200);

        verify(configuration).deleteMatching(REPORT, "city", "City", "demographic", "default");
        verify(configuration).deleteMatching(REPORT, "pg1_age", "Age", "formBCAR", "default");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/report/ReportFormConfigAddField", "/report/ReportFormConfigDeleteField",
            "/report/ReportFormDemoConfigAddField", "/report/ReportFormDemoConfigDeleteField"})
    @DisplayName("should show the page again when no field is chosen, or one that is gone")
    void shouldShowThePageAgain_withoutAField(String address) throws Exception {
        assertThat(send("POST", address, "id", "7", "tableName", "").getStatus()).isEqualTo(200);
        assertThat(send("POST", address, "id", "7", "tableName", "", "selConfig", "99").getStatus()).isEqualTo(200);

        verifyNoInteractions(configuration);
    }

    @Test
    @DisplayName("should store the caption of a field")
    void shouldStoreTheCaption_ofAField() throws Exception {
        assertThat(send("POST", "/report/ReportFormCaptionSave", "id", "7", "tableName", "formBCAR", "name", "pg1_age", "caption", "Patient | Age")
                .getForwardedUrl()).isEqualTo("/WEB-INF/jsp/report/reportFormCaption.jsp");

        verify(configuration).saveCaption("formBCAR", "pg1_age", "Patient | Age");
    }

    @Test
    @DisplayName("should move a field before another one")
    void shouldMoveTheField_beforeTheTarget() throws Exception {
        assertThat(send("POST", "/report/ReportFormOrderMove", "id", "7", "nameSelected", "11", "target", "12").getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/report/reportFormOrder.jsp");
        send("POST", "/report/ReportFormOrderMove", "id", "7", "save", "FAKE variant", "nameSelected", "11", "target", "12");

        verify(configuration).moveBefore(REPORT, "default", 11, 12);
        verify(configuration).moveBefore(REPORT, "FAKE variant", 11, 12);
        assertThat(send("POST", "/report/ReportFormOrderMove", "id", "7", "nameSelected", "x", "target", "12").getStatus()).isEqualTo(400);
        assertThat(send("POST", "/report/ReportFormOrderMove", "id", "7", "target", "12").getStatus()).isEqualTo(400);
    }

    @Test
    @DisplayName("should add, delete and restore a report")
    void shouldChangeTheList_ofTheReports() throws Exception {
        assertThat(sendToList("POST", "/report/ReportFormRecordAdd", "name", "Quarterly Care").getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/report/reportFormRecord.jsp");
        sendToList("POST", "/report/ReportFormRecordDelete", "id", "7");
        sendToList("POST", "/report/ReportFormRecordRestore", "id", "8");

        ArgumentCaptor<ReportItem> added = ArgumentCaptor.forClass(ReportItem.class);
        verify(reports).persist(added.capture());
        assertThat(added.getValue().getReportName()).isEqualTo("Quarterly Care");
        assertThat(added.getValue().getStatus()).isEqualTo(1);
        verify(reports).updateStatus(7, 0);
        verify(reports).updateStatus(8, 1);
        assertThat(sendToList("POST", "/report/ReportFormRecordDelete", "id", "not-a-number").getStatus()).isEqualTo(400);
        assertThat(sendToList("POST", "/report/ReportFormRecordRestore").getStatus()).isEqualTo(400);
    }

    @Test
    @DisplayName("should show the deleted reports on request")
    void shouldShowTheDeletedReports_onRequest() throws Exception {
        sendToList("GET", "/report/ViewReportFormRecord");
        verify(reports).findByStatus(1);

        sendToList("GET", "/report/ViewReportFormRecord", "undelete", "true");
        verify(reports).findByStatus(0);
    }

    private static ReportConfig stored(int id, String table, String name, String caption) {
        ReportConfig field = new ReportConfig();
        field.setId(id);
        field.setReportId(REPORT);
        field.setTableName(table);
        field.setName(name);
        field.setCaption(caption);
        return field;
    }

    private MockHttpServletResponse sendToList(String method, String address, String... parameters) throws Exception {
        return listPages.send(sent(method, address, parameters));
    }

    private MockHttpServletResponse send(String method, String address, String... parameters) throws Exception {
        return (address.contains("FormRecord") ? listPages : pages).send(sent(method, address, parameters));
    }

    private MockHttpServletRequest sent(String method, String address, String... parameters) {
        MockHttpServletRequest request = pages.signedIn(method, address);
        for (int i = 0; i < parameters.length; i += 2) {
            request.setParameter(parameters[i], parameters[i + 1]);
        }
        return request;
    }
}
