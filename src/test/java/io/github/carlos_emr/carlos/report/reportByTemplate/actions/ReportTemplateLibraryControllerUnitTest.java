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
package io.github.carlos_emr.carlos.report.reportByTemplate.actions;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.ui.ExtendedModelMap;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportObjectGeneric;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The library and the editor of the report templates (carlos-emr/carlos#4133): a template is added, changed and deleted
 * by a POST of somebody who may write {@code _admin} or {@code _admin.reporting}. A refused save hands the submitted
 * document back to the editor.
 */
@Tag("unit")
@Tag("report")
@Tag("security")
class ReportTemplateLibraryControllerUnitTest {

    private static final String BASE = "/oscarReport/reportByTemplate/";
    private static final String XML = "<report title=\"FAKE\" description=\"FAKE\"><query>SELECT 1</query></report>";
    private static final String REFUSED_XML = XML.replace("SELECT 1", "DELETE FROM demographic");
    private static final String REFUSAL = "Error: The <query> was refused: Only SELECT statements are allowed";
    private static final String EDITOR = "/WEB-INF/jsp/oscarReport/reportByTemplate/addEditTemplate.jsp";
    private static final String CONFIGURATION = "/WEB-INF/jsp/oscarReport/reportByTemplate/reportConfiguration.jsp";
    private static final String LIBRARY = "/WEB-INF/jsp/oscarReport/reportByTemplate/homePage.jsp";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ReportManager templates = mock(ReportManager.class);
    private final ReportTemplateLibraryController controller = new ReportTemplateLibraryController(templates, null, rights);
    private final ReportObjectGeneric stored = new ReportObjectGeneric("7", "FAKE title", "FAKE description");
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        pages = PageServletFixture.with(rights, ReportTemplateLibraryController.class, () -> controller);
        when(templates.getReportTemplateNoParam("7")).thenReturn(stored);
        when(templates.getTemplateXml("7")).thenReturn("FAKE stored text");
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"addTemplate", "updateTemplate", "deleteTemplate", "uploadNewTemplate", "uploadChangedTemplate"})
    void shouldReturn405_beforeATemplateChangesOnGet(String operation) throws Exception {
        grantReaderAndAuthor();

        for (String method : new String[]{"GET", "HEAD", "PUT"}) {
            MockHttpServletResponse response = send(method, operation, "templateid", "7", "xmltext", XML);
            assertThat(response.getStatus()).as(method).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(templates);
    }

    /** The right to write reports is not the right to write templates. */
    @ParameterizedTest
    @ValueSource(strings = {"addTemplate", "updateTemplate", "deleteTemplate", "uploadNewTemplate", "uploadChangedTemplate"})
    void shouldRefuseTheChange_whenCallerHoldsOnlyReportWrite(String operation) throws Exception {
        grant("_report", "r");
        grant("_report", "w");
        grant("_admin.reporting", "r");
        grant("_admin", "r");

        assertThat(send("POST", operation, "templateid", "7", "xmltext", XML).getStatus()).isEqualTo(403);
        verifyNoInteractions(templates);
    }

    @ParameterizedTest
    @ValueSource(strings = {"add", "update", "delete", "uploadNew", "uploadChanged"})
    void shouldAskForAdministratorWrite_forEachChange(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "w", "_admin", "_admin.reporting");
    }

    /** The former addresses took the operation in a parameter. */
    @ParameterizedTest
    @ValueSource(strings = {"addEditTemplatesAction", "uploadTemplates"})
    void shouldNotAnswer_onTheFormerAddresses(String address) throws Exception {
        grantReaderAndAuthor();

        assertThat(send("POST", address, "action", "add", "xmltext", XML).getStatus()).isEqualTo(404);
        verifyNoInteractions(templates);
    }

    @Test
    void shouldOpenTheConfiguration_forWhoeverReadsReports() throws Exception {
        assertThat(send("GET", "ViewReportConfiguration", "templateid", "7").getStatus()).isEqualTo(403);

        grant("_report", "r");

        assertThat(send("GET", "ViewReportConfiguration", "templateid", "7").getForwardedUrl()).isEqualTo(CONFIGURATION);
        assertThat(send("POST", "ViewReportConfiguration", "templateid", "7").getStatus()).isEqualTo(405);
    }

    /** The page shows what stands in {@code errormsg}. */
    @Test
    void shouldSayThatTheServiceIsGone_onTheAddressOfTheExport() throws Exception {
        grant("_report", "r");

        assertThat(send("GET", "exportTemplateAction", "templateid", "7").getForwardedUrl()).isEqualTo(CONFIGURATION);

        assertThat(request.getAttribute("errormsg"))
                .isEqualTo("The K2A export service has been discontinued and is no longer available");
        DeclaredRights.assertNeeds(controller, "exportToService", "r", "_admin", "_report");
    }

    /** It showed a result without a run. */
    @Test
    void shouldNotAnswer_onTheAddressOfTheResultPage() throws Exception {
        grantReaderAndAuthor();

        assertThat(send("GET", "ViewResultReport").getStatus()).isEqualTo(404);
    }

    @Test
    void shouldOpenTheConfiguration_whenEditSavedWithDone() throws Exception {
        grantReaderAndAuthor();
        when(templates.updateTemplate(eq("u-1"), eq("7"), eq(XML), any())).thenReturn("Saved Successfully");

        MockHttpServletResponse response = send("POST", "updateTemplate", "templateid", "7", "uuid", "u-1", "xmltext", XML,
                "opentext", "1", "done", "Done");

        assertThat(response.getForwardedUrl()).isEqualTo(CONFIGURATION);
        assertThat(request.getAttribute("templateid")).isEqualTo("7");
    }

    @Test
    void shouldStayOnTheEditor_whenTheAuthorMayNotReadReports() throws Exception {
        grant("_admin.reporting", "w");
        when(templates.updateTemplate(any(), eq("7"), eq(XML), any())).thenReturn("Saved Successfully");

        assertThat(send("POST", "updateTemplate", "templateid", "7", "xmltext", XML, "done", "Done").getForwardedUrl())
                .isEqualTo(EDITOR);
        assertThat(request.getAttribute("message")).isEqualTo("Saved Successfully");
    }

    @Test
    void shouldReshowSubmittedXml_whenSaveRefused() throws Exception {
        grantReaderAndAuthor();
        when(templates.updateTemplate(any(), eq("7"), eq(REFUSED_XML), any())).thenReturn(REFUSAL);

        MockHttpServletResponse response = send("POST", "updateTemplate", "templateid", "7", "xmltext", REFUSED_XML,
                "opentext", "1", "done", "Done");

        assertThat(response.getForwardedUrl()).isEqualTo(EDITOR);
        assertThat(request.getAttribute("message")).isEqualTo(REFUSAL);
        assertThat(request.getAttribute("templatexml")).isEqualTo(REFUSED_XML);
        assertThat(request.getAttribute("opentext")).isEqualTo("1");
        assertThat(request.getAttribute("action")).isEqualTo("edit");
        assertThat(request.getAttribute("curreport")).isSameAs(stored);
    }

    @Test
    void shouldStayOnEditor_whenAddSaved() throws Exception {
        grantReaderAndAuthor();
        when(templates.addTemplate(eq(""), eq(XML), any())).thenReturn("Saved Successfully");

        MockHttpServletResponse response = send("POST", "addTemplate", "xmltext", XML, "uuid", "", "templateid", "", "opentext", "1");

        assertThat(response.getForwardedUrl()).isEqualTo(EDITOR);
        assertThat(request.getAttribute("message")).isEqualTo("Saved Successfully");
        assertThat(request.getAttribute("action")).isEqualTo("add");
        assertThat(request.getAttribute("templatexml")).isNull();
        assertThat(request.getAttribute("opentext")).isEqualTo("1");
    }

    @Test
    void shouldReportFailure_whenDeleteFails() throws Exception {
        grantReaderAndAuthor();
        when(templates.deleteTemplate(eq("7"), any())).thenReturn("Error: Template not found");

        assertThat(send("POST", "deleteTemplate", "templateid", "7").getForwardedUrl()).isEqualTo(EDITOR);
        assertThat(request.getAttribute("message")).isEqualTo("Error: Template not found");
    }

    @Test
    void shouldDeleteForTheSignedInUser_whenPosted() throws Exception {
        grantReaderAndAuthor();
        when(templates.deleteTemplate(eq("7"), any())).thenReturn("");

        assertThat(send("POST", "deleteTemplate", "templateid", "7").getForwardedUrl()).isEqualTo(LIBRARY);
        verify(templates).deleteTemplate("7", LoggedInInfo.getLoggedInInfoFromSession(request));
        verify(templates).findRefusedTemplates();
    }

    @Test
    void shouldAnswer400_whenNoTemplateIsNamedForTheDeletion() throws Exception {
        grantReaderAndAuthor();

        assertThat(send("POST", "deleteTemplate").getStatus()).isEqualTo(400);
        verify(templates, never()).deleteTemplate(any(), any());
    }

    /** The library needs the right to read reports. The editor then starts a new template, not the deleted one. */
    @Test
    void shouldConfirmDeletionInTheEditor_whenAuthorLacksReportRead() throws Exception {
        grant("_admin.reporting", "w");
        when(templates.deleteTemplate(eq("7"), any())).thenReturn("");

        assertThat(send("POST", "deleteTemplate", "templateid", "7").getForwardedUrl()).isEqualTo(EDITOR);
        assertThat(request.getAttribute("message")).isEqualTo("Deleted Successfully");
        assertThat(request.getAttribute("action")).isEqualTo("add");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ViewHomePage", "ViewAddEditTemplate"})
    void shouldRefuseTheTemplatePages_whenUserCanNeitherReadReportsNorAuthorTemplates(String address) throws Exception {
        assertThat(send("GET", address).getStatus()).isEqualTo(403);
        verifyNoInteractions(templates);
    }

    @Test
    void shouldOpenTheEditor_whenAuthorCannotReadReports() throws Exception {
        grantReadOnly("_admin.reporting", "w");

        assertThat(send("GET", "ViewAddEditTemplate").getForwardedUrl()).isEqualTo(EDITOR);
        assertThat(request.getAttribute("action")).isEqualTo("add");
        verifyNoInteractions(templates);
    }

    @Test
    void shouldShowTheStoredTemplate_inTheEditorOfAReportReader() throws Exception {
        grant("_report", "r");

        assertThat(send("GET", "ViewAddEditTemplate", "templateid", "7", "opentext", "1").getForwardedUrl()).isEqualTo(EDITOR);
        assertThat(request.getAttribute("action")).isEqualTo("edit");
        assertThat(request.getAttribute("templateid")).isEqualTo("7");
        assertThat(request.getAttribute("curreport")).isSameAs(stored);
        assertThat(request.getAttribute("templatexml")).isEqualTo("FAKE stored text");
        assertThat(request.getAttribute("message")).isNull();
    }

    /** Only an author can do something about a template that may not run any more. */
    @Test
    void shouldCheckTemplateConfiguration_whenReportReaderCanAlsoAuthor() throws Exception {
        grant("_report", "r");
        assertThat(send("GET", "ViewHomePage").getForwardedUrl()).isEqualTo(LIBRARY);
        verify(templates, never()).findRefusedTemplates();

        grantReadOnly("_admin.reporting", "w");
        assertThat(send("GET", "ViewHomePage").getForwardedUrl()).isEqualTo(LIBRARY);
        verify(templates).findRefusedTemplates();
    }

    @Test
    void shouldOpenTemplateLibrary_whenOnlyDelegatedAuthoringIsAllowed() throws Exception {
        grantReadOnly("_admin.reporting", "w");

        assertThat(send("GET", "ViewHomePage").getForwardedUrl()).isEqualTo(LIBRARY);
        verify(templates).findRefusedTemplates();
        assertThat(send("GET", "ViewListTemplates").getStatus()).isEqualTo(403);
        assertThat(send("GET", "ViewViewTemplate").getStatus()).isEqualTo(403);
    }

    @Test
    void shouldShowTheListAndOneTemplate_toAReportReader() throws Exception {
        grant("_report", "r");

        assertThat(send("GET", "ViewListTemplates").getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/oscarReport/reportByTemplate/listTemplates.jsp");
        assertThat(send("GET", "ViewViewTemplate", "templateid", "7").getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/oscarReport/reportByTemplate/viewTemplate.jsp");
    }

    @Test
    void shouldPassTheUploadedDocument_whenAddingAndEditingTemplates() throws Exception {
        LoggedInInfo user = mock(LoggedInInfo.class);
        String umlaut = XML.replace("SELECT 1", "SELECT 'é'");
        when(templates.saveUploadedTemplate(null, umlaut, user)).thenReturn("added");
        when(templates.saveUploadedTemplate("7", umlaut, user)).thenReturn("updated");

        ExtendedModelMap added = new ExtendedModelMap();
        controller.uploadNew(file(umlaut), user, added);
        ExtendedModelMap changed = new ExtendedModelMap();
        controller.uploadChanged(file(umlaut), "7", user, changed);

        assertThat(added).containsEntry("message", "added").containsEntry("action", "add");
        assertThat(changed).containsEntry("message", "updated").containsEntry("action", "edit")
                .containsEntry("templatexml", "FAKE stored text");
    }

    @Test
    void shouldReshowUploadedXml_whenUploadRefused() throws Exception {
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(templates.saveUploadedTemplate(null, REFUSED_XML, user)).thenReturn(REFUSAL);

        ExtendedModelMap model = new ExtendedModelMap();
        controller.uploadNew(file(REFUSED_XML), user, model);

        assertThat(model).containsEntry("message", REFUSAL).containsEntry("templatexml", REFUSED_XML)
                .containsEntry("opentext", "1");
    }

    @ParameterizedTest
    @CsvSource({"'',Error: The uploaded template file is empty", ",Error: No file uploaded"})
    void shouldNameAMissingOrEmptyFile_insteadOfParsingNothing(String content, String message) throws Exception {
        ExtendedModelMap model = new ExtendedModelMap();
        controller.uploadNew(content == null ? null : file(content), mock(LoggedInInfo.class), model);

        assertThat(model).containsEntry("message", message).doesNotContainKey("templatexml")
                .containsEntry("opentext", null);
        verifyNoInteractions(templates);
    }

    private static MockMultipartFile file(String content) {
        return new MockMultipartFile("templateFile", content.getBytes(StandardCharsets.UTF_8));
    }

    private void grantReaderAndAuthor() {
        grant("_report", "r");
        grant("_admin.reporting", "w");
        grantReadOnly("_admin.reporting", "w");
    }

    private void grant(String object, String level) {
        when(rights.hasPrivilege(any(), eq(object), eq(level), any())).thenReturn(true);
    }

    private void grantReadOnly(String object, String level) {
        when(rights.hasPrivilegeReadOnly(any(), eq(object), eq(level), any())).thenReturn(true);
    }

    private MockHttpServletResponse send(String method, String address, String... fields) throws Exception {
        request = pages.signedIn(method, BASE + address);
        for (int i = 0; i < fields.length; i += 2) {
            request.addParameter(fields[i], fields[i + 1]);
        }
        return pages.send(request);
    }
}
