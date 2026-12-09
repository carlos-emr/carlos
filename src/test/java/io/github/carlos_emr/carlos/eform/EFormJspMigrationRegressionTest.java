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
package io.github.carlos_emr.carlos.eform;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Locks the migrated eForm callers onto Struts-backed endpoints and prevents
 * regressions back to dead or publicly reachable JSP routes.
 *
 * @since 2026-04-15
 */
@DisplayName("EForm JSP migration regressions")
@Tag("unit")
@Tag("eform")
@Tag("security")
class EFormJspMigrationRegressionTest {

    private static final Path PATIENT_FORM_LIST_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/eform/efmpatientformlist.jsp");
    private static final Path UPLOAD_PARTIAL_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/eform/partials/upload.jsp");
    private static final Path IMPORT_PARTIAL_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/eform/partials/import.jsp");
    private static final Path EFM_FORM_MANAGER_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/eform/efmformmanager.jsp");
    private static final Path EFM_TOP_NAV_JSPF =
            Path.of("src/main/webapp/WEB-INF/jsp/eform/efmTopNav.jspf");
    private static final Path EFM_FORM_MANAGER_EDIT_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/eform/efmformmanageredit.jsp");
    private static final Path UPLOAD_IMAGE_PARTIAL_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/eform/partials/upload_image.jsp");
    private static final Path EFM_IMAGE_MANAGER_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/eform/efmimagemanager.jsp");
    private static final Path ADMIN_LEFT_NAV_JSPF =
            Path.of("src/main/webapp/WEB-INF/jsp/administration/leftNav.jspf");
    private static final Path STRUTS_EFORM_XML =
            Path.of("src/main/webapp/WEB-INF/classes/struts-eform.xml");
    private static final Path STRUTS_FORM_XML =
            Path.of("src/main/webapp/WEB-INF/classes/struts-form.xml");
    private static final Path STRUTS_XML =
            Path.of("src/main/webapp/WEB-INF/classes/struts.xml");
    private static final Path RTL_ATTACHMENT_ROUTE_FIX_SQL =
            Path.of("database/mysql/updates/update-2026-06-29-rtl-attachment-route-fix.sql");
    private static final Path RTL_MODERNIZE_MIGRATION =
            Path.of("database/mysql/updates/update-2026-03-22-rtl-2026.3.0-modernize.sql");
    private static final Path WEB_XML =
            Path.of("src/main/webapp/WEB-INF/web.xml");
    private static final Path EFORM_FAX_MISSING_CONTENT_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/fax/EFormMissingContent.jsp");
    private static final Pattern STRUTS_ACTION_EXCLUDE_PATTERN = Pattern.compile(
            "<constant name=\"struts\\.action\\.excludePattern\" value=\"([^\"]+)\"\\s*/>");

    @Test
    @DisplayName("should keep the legacy render URL mapped to the renamed browser render page servlet")
    void shouldKeepLegacyRenderUrl_mappedToBrowserRenderPageServlet() throws IOException {
        // The retained /EFormViewForPdfGenerationServlet URL is what the loopback render
        // navigation, the LoginFilter/CSRF exclusions, and the Struts exclude pattern all key on;
        // each of those is tested individually, but only this pin closes the loop on the
        // servlet-name -> renamed-class mapping itself.
        String webXml = Files.readString(WEB_XML, StandardCharsets.UTF_8);

        assertThat(webXml).containsSubsequence(
                "<servlet-name>EFormViewForPdfGenerationServlet</servlet-name>",
                "<servlet-class>io.github.carlos_emr.carlos.eform.util.EFormBrowserRenderPageServlet</servlet-class>");
        assertThat(webXml).containsSubsequence(
                "<servlet-name>EFormViewForPdfGenerationServlet</servlet-name>",
                "<url-pattern>/EFormViewForPdfGenerationServlet</url-pattern>");
    }

    @Test
    @DisplayName("incomplete eForm fax approval should show progress and prevent duplicate submission")
    void shouldPreventDuplicateSubmission_whenApprovingIncompleteEFormFax() throws IOException {
        String jsp = Files.readString(EFORM_FAX_MISSING_CONTENT_JSP, StandardCharsets.UTF_8);

        assertThat(jsp)
                .contains("id=\"approve-incomplete-eform-fax\"")
                .contains("form.dataset.submitting === \"true\"")
                .contains("submit.disabled = true")
                .contains("spinner-border-sm")
                .contains("<output id=\"approve-incomplete-eform-fax-status\"")
                .contains("fax.eformMissingContent.btnPreparingFax")
                .contains("aria-live=\"polite\"")
                .contains("id=\"cancel-incomplete-eform-fax\"")
                .contains("name=\"method\" value=\"cancelStagedEFormFax\"")
                .doesNotContainPattern("(?s)\\b(?:window\\s*\\.\\s*)?history\\s*\\.\\s*back\\s*\\(");
    }

    @Test
    @DisplayName("patient eForm list should not reference the missing PHR action and should keep live view/delete actions")
    void patientEFormListShouldNotReferenceMissingPhrAction() throws IOException {
        String jsp = Files.readString(PATIENT_FORM_LIST_JSP, StandardCharsets.UTF_8);

        assertThat(jsp).doesNotContain("efmpatientformlistSendPhrAction.jsp");
        assertThat(jsp).doesNotContain("id=\"sendToPhrForm\"");
        assertThat(jsp).contains("efmshowform_data?fdid=");
        assertThat(jsp).contains("/eform/removeEForm");
    }

    @Test
    @DisplayName("struts eForm config should forward only to internal WEB-INF views, not invented WEB-INF .do routes")
    void strutsEFormConfigShouldNotForwardToWebInfDoRoutes() throws IOException {
        String struts = Files.readString(STRUTS_EFORM_XML, StandardCharsets.UTF_8);

        assertThat(struts).doesNotContainPattern("/WEB-INF/jsp/eform/[^<\"]+\\.do");
        assertThat(struts).contains("<action name=\"eform/efmshowform_data\"");
        assertThat(struts).contains("<action name=\"eform/efmformadd_data\"");
    }

    @Test
    @DisplayName("addEForm results should render the internal eForm JSP directly so POST save flows do not hit the GET-only gate")
    void shouldRenderInternalShowFormJsp_whenAddEFormReturnsResults() throws IOException {
        String struts = Files.readString(STRUTS_EFORM_XML, StandardCharsets.UTF_8);
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/eform/efmshowform_data.jsp"), StandardCharsets.UTF_8);

        assertThat(struts)
                .contains("<action name=\"eform/addEForm\" class=\"io.github.carlos_emr.carlos.eform.actions.AddEForm2Action\">")
                .contains("<result name=\"close\">/WEB-INF/jsp/eform/efmshowform_data.jsp</result>")
                .contains("<result name=\"download\">/WEB-INF/jsp/eform/efmshowform_data.jsp</result>")
                .contains("<result name=\"error\">/WEB-INF/jsp/eform/efmshowform_data.jsp</result>");
        assertThat(jsp).contains("request.getParameter(\"error\") != null ? request.getParameter(\"error\") : (String) request.getAttribute(\"error\")");
    }


    @Test
    @DisplayName("admin eForm preview should resolve image placeholders through the active request context")
    void shouldUseRequestContextForImagePath_whenAdminEFormPreviewRenders() throws IOException {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/eform/efmshowform_data.jsp"), StandardCharsets.UTF_8);

        assertThat(jsp).contains("eForm.setImagePath(request.getContextPath());")
                .doesNotContain("eForm.setImagePath();");
    }

    @Test
    @DisplayName("saved eForm previews should resolve image placeholders through the active request context")
    void shouldResolveImagePath_whenSavedEFormPreviewRenders() throws IOException {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/eform/efmshowform_data.jsp"), StandardCharsets.UTF_8);

        assertThat(jsp).containsPattern(
                "(?s)eForm = new EForm\\(fdid\\);\\s*"
                        + "eForm\\.setContextPath\\(request\\.getContextPath\\(\\)\\);\\s*"
                        + "eForm\\.setOscarOPEN\\(request\\.getContextPath\\(\\) \\+ \"/eform/efmshowform_data\", session, signedInProvider\\);\\s*"
                        + "eForm\\.setImagePath\\(request\\.getContextPath\\(\\)\\);");
    }

    @Test
    @DisplayName("oscarOPEN buttons should open the public eForm routes, not the internal JSP that renders the page")
    void shouldOpenPublicRoutes_whenOscarOpenButtonsRender() throws IOException {
        String add = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/eform/efmformadd_data.jsp"), StandardCharsets.UTF_8);
        String show = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/eform/efmshowform_data.jsp"), StandardCharsets.UTF_8);

        // Both pages are forwarded to from their actions, so request.getRequestURI() is the
        // /WEB-INF/jsp/... path, which the browser cannot open.
        assertThat(add + show).doesNotContain("setOscarOPEN(request.getRequestURI())");
        assertThat(add).contains(
                "thisEForm.setOscarOPEN(request.getContextPath() + \"/eform/efmformadd_data\", session, provider_no);");
        assertThat(show.split(Pattern.quote(
                "eForm.setOscarOPEN(request.getContextPath() + \"/eform/efmshowform_data\", session, signedInProvider);"), -1))
                .as("the saved-copy view and the admin preview").hasSize(3);
    }

    @Test
    @DisplayName("consultation request eForm links should keep using the shared saved-form route")
    void shouldUseSharedShowFormRoute_whenConsultationRequestLinksSavedEforms() throws IOException {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp"),
                StandardCharsets.UTF_8);

        assertThat(jsp).contains("/eform/efmshowform_data?fdid=");
    }

    @Test
    @DisplayName("eForm admin nav should use a Bootstrap button dropdown for Create eForm")
    void shouldUseBootstrapButtonDropdown_whenRenderingEFormTopNav() throws IOException {
        String jsp = Files.readString(EFM_TOP_NAV_JSPF, StandardCharsets.UTF_8);

        assertThat(jsp)
                .contains("<button type=\"button\"")
                .contains("data-bs-toggle=\"dropdown\"")
                .contains("aria-haspopup=\"true\"")
                .contains("aria-expanded=\"false\"")
                .contains("<fmt:message key=\"eform.create\"/>")
                .doesNotContain("Create eForm")
                .doesNotContain("<a href=\"javascript:void(0);\" class=\"dropdown-toggle\"");
    }

    @Test
    @DisplayName("eForm editor save should return the popup to the library without navigating the main CARLOS window")
    void shouldRedirectCurrentWindow_whenAdminEditorSaveSucceeds() throws IOException {
        String jsp = Files.readString(EFM_FORM_MANAGER_EDIT_JSP, StandardCharsets.UTF_8);

        assertThat(jsp)
                .contains("window.location.href = '<%=request.getContextPath()%>/eform/efmformmanager';")
                .doesNotContain("window.opener.location.href = '<%=request.getContextPath()%>/administration?show=Forms';");
    }

    @Test
    @DisplayName("eForm uploads and imports should preserve explicit schedule navigation")
    void shouldPreserveScheduleNavigation_throughEFormUploadAndImport() throws IOException {
        String manager = Files.readString(EFM_FORM_MANAGER_JSP, StandardCharsets.UTF_8);
        String upload = Files.readString(UPLOAD_PARTIAL_JSP, StandardCharsets.UTF_8);
        String importJsp = Files.readString(IMPORT_PARTIAL_JSP, StandardCharsets.UTF_8);

        assertThat(manager)
                .contains("/eform/partials/upload${param.scheduleNav eq '1' ? '?scheduleNav=1' : ''}")
                .contains("/eform/partials/import${param.scheduleNav eq '1' ? '?scheduleNav=1' : ''}");

        for (String partial : List.of(upload, importJsp)) {
            assertThat(partial)
                    .contains("<c:if test=\"${param.scheduleNav eq '1'}\">")
                    .contains("<input type=\"hidden\" name=\"scheduleNav\" value=\"1\"")
                    .contains("/administration?show=Forms${param.scheduleNav eq '1' ? '&scheduleNav=1' : ''}")
                    .doesNotContain("/administration?show=Forms&scheduleNav=1\"");
        }
    }

    @Test
    @DisplayName("eForm image upload should preserve explicit schedule navigation")
    void shouldPreserveScheduleNavigation_throughEFormImageUpload() throws IOException {
        String imageManager = Files.readString(EFM_IMAGE_MANAGER_JSP, StandardCharsets.UTF_8);
        String uploadImage = Files.readString(UPLOAD_IMAGE_PARTIAL_JSP, StandardCharsets.UTF_8);
        String topNav = Files.readString(EFM_TOP_NAV_JSPF, StandardCharsets.UTF_8);

        // scheduleNav=1 is what makes the administration shell render its top nav bar. Uploading
        // an eForm image ends in a top-level navigation, so every hop from the shell to the Image
        // Library to the upload panel and back has to carry the flag, or the operator lands on an
        // administration page with no way back to the schedule. upload.jsp/import.jsp already did;
        // this path did not.
        assertThat(topNav)
                .contains("String efmScheduleNavSuffix = \"1\".equals(request.getParameter(\"scheduleNav\"))")
                .contains("/eform/efmimagemanager<%= efmScheduleNavSuffix %>");
        assertThat(imageManager)
                .contains("/eform/partials/upload_image<%= \"1\".equals(request.getParameter(\"scheduleNav\"))");
        assertThat(uploadImage)
                .contains("<c:if test=\"${param.scheduleNav eq '1'}\">")
                .contains("<input type=\"hidden\" name=\"scheduleNav\" value=\"1\"")
                .contains("/administration?show=ImageUpload${param.scheduleNav eq '1' ? '&scheduleNav=1' : ''}")
                .doesNotContain("/administration?show=ImageUpload\"");
    }

    @Test
    @DisplayName("administration deep links should survive an entry whose panel is named differently")
    void shouldSurviveMismatchedPanelName_whenDeepLinkingIntoAdministration() throws IOException {
        String leftNav = Files.readString(ADMIN_LEFT_NAV_JSPF, StandardCharsets.UTF_8);

        // ?show=X selects an ANCHOR by its .defaultX class, but expanded #collapseX -- and
        // .defaultImageUpload lives inside #collapseForms, so #collapseImageUpload does not exist.
        // getOrCreateInstance(null) threw BEFORE the content load below it, and the whole deep link
        // died in the catch: an empty content pane with no explanation. That is what every eForm
        // image upload landed on.
        assertThat(leftNav)
                .contains("$target.closest('.accordion-collapse').get(0)")
                .contains("if (panel) {")
                .doesNotContain("bootstrap.Collapse.getOrCreateInstance(document.getElementById('collapse'+show)).show();");
    }

    @Test
    @DisplayName("struts eForm config should keep both extensionless and legacy displayImage routes")
    void shouldKeepDisplayImageCompatibilityRoutes_whenReadingStrutsEFormConfig() throws IOException {
        String struts = Files.readString(STRUTS_EFORM_XML, StandardCharsets.UTF_8);

        assertThat(struts).contains("<action name=\"eform/displayImage\"");
        assertThat(struts).contains("<action name=\"eform/displayImage.do\"");
    }

    @Test
    @DisplayName("struts eForm config should keep the legacy .do routes the OSCAR 19 Rourke eForm calls")
    void shouldKeepRourkeEFormCompatibilityRoutes_whenReadingStrutsEFormConfig() throws Exception {
        Map<String, Element> actions = strutsEFormActions();

        // rbr2014.js posts its growth graphs to efmPrintPDF.do and, after Sign & Save, opens the
        // next well-baby form at efmOpenEformByName.do. Each alias must reach the same action as
        // its extensionless route. Read the parsed mappings, not the file's text: an alias inside
        // a comment, or one left behind when its extensionless route changes class or results,
        // has to fail here.
        Map<String, String> actionClassByRoute = Map.of(
                "eform/efmPrintPDF", "io.github.carlos_emr.carlos.eform.actions.PrintPDF2Action",
                "eform/efmOpenEformByName", "io.github.carlos_emr.carlos.eform.actions.OpenEFormByName2Action");

        actionClassByRoute.forEach((route, actionClass) -> {
            assertThat(actions.keySet()).as("struts-eform.xml action routes").contains(route, route + ".do");
            assertThat(actions.get(route).getAttribute("class")).as("%s action class", route).isEqualTo(actionClass);
            assertThat(wiringOf(actions.get(route + ".do")))
                    .as("%s.do must be wired exactly as %s", route, route)
                    .isEqualTo(wiringOf(actions.get(route)));
        });
    }

    @Test
    @DisplayName("struts eForm config should keep the rtlPreventions.do alias the shipped letter calls")
    void shouldKeepRtlPreventionsCompatibilityRoute_whenReadingStrutsEFormConfig() throws IOException {
        String struts = Files.readString(STRUTS_EFORM_XML, StandardCharsets.UTF_8);
        String letterMigration = Files.readString(RTL_MODERNIZE_MIGRATION, StandardCharsets.UTF_8);

        // The stored form_html hardcodes the .do spelling; the alias must exist as long as it does.
        // The relative URL form appears only in the stored form_html, not in the file's SQL comment.
        assertThat(letterMigration).contains("../eform/rtlPreventions.do");
        assertThat(struts).contains("<action name=\"eform/rtlPreventions\"");
        assertThat(struts).contains("<action name=\"eform/rtlPreventions.do\"");
    }

    @Test
    @DisplayName("struts eForm config should keep the legacy Rich Text Letter template JSP compatibility route")
    void shouldKeepLegacyRichTextLetterTemplateCompatibilityRoute_whenReadingStrutsConfigs()
            throws IOException {
        String struts = Files.readString(STRUTS_EFORM_XML, StandardCharsets.UTF_8);
        String globalStruts = Files.readString(STRUTS_XML, StandardCharsets.UTF_8);
        Matcher matcher = STRUTS_ACTION_EXCLUDE_PATTERN.matcher(globalStruts);

        assertThat(struts).contains("<action name=\"eform/efmformrtl_templates\"");
        assertThat(struts).contains("<action name=\"eform/efmformrtl_templates.jsp\"");
        assertThat(matcher.find()).isTrue();

        Pattern excludePattern = Pattern.compile(matcher.group(1));
        assertThat(excludePattern.matcher("/eform/efmformrtl_templates.jsp").matches()).isFalse();
        assertThat(excludePattern.matcher("/carlos/eform/efmformrtl_templates.jsp").matches()).isFalse();
        assertThat(excludePattern.matcher("/eform/other.jsp").matches()).isTrue();
    }

    @Test
    @DisplayName("struts global config should let rendering servlet routes reach web.xml mappings")
    void shouldExcludeRenderingServletRoutes_whenReadingStrutsGlobalConfig() throws IOException {
        String globalStruts = Files.readString(STRUTS_XML, StandardCharsets.UTF_8);
        Matcher matcher = STRUTS_ACTION_EXCLUDE_PATTERN.matcher(globalStruts);

        assertThat(matcher.find()).isTrue();

        Pattern excludePattern = Pattern.compile(matcher.group(1));
        assertThat(excludePattern.matcher("/imageRenderingServlet").matches()).isTrue();
        assertThat(excludePattern.matcher("/carlos/imageRenderingServlet").matches()).isTrue();
        assertThat(excludePattern.matcher("/EFormSignatureViewForPdfGenerationServlet").matches()).isTrue();
        assertThat(excludePattern.matcher("/carlos/EFormSignatureViewForPdfGenerationServlet").matches()).isTrue();
        assertThat(excludePattern.matcher("/contentRenderingServlet/document/1").matches()).isTrue();
        assertThat(excludePattern.matcher("/carlos/contentRenderingServlet/document/1").matches()).isTrue();

        // The signature-control library page must reach Struts (its compatibility-alias action),
        // not be excluded as a static .jsp — otherwise legacy eForms 404 loading the signature pad.
        assertThat(excludePattern.matcher("/library/eforms/signatureControl.jsp").matches()).isFalse();
        assertThat(excludePattern.matcher("/carlos/library/eforms/signatureControl.jsp").matches()).isFalse();
        // A different library .jsp stays excluded.
        assertThat(excludePattern.matcher("/library/eforms/other.jsp").matches()).isTrue();
    }

    @Test
    @DisplayName("struts form config should forward only to internal WEB-INF views, not invented WEB-INF .do routes")
    void strutsFormConfigShouldNotForwardToWebInfDoRoutes() throws IOException {
        String struts = Files.readString(STRUTS_FORM_XML, StandardCharsets.UTF_8);

        assertThat(struts).doesNotContainPattern("/WEB-INF/jsp/form/[^<\"]+\\.do");
        assertThat(struts).contains("<action name=\"form/xmlUpload\"");
        assertThat(struts).contains("<action name=\"form/formname\"");
    }

    @Test
    @DisplayName("Rich Text Letter attachment migration should use gated routes and saved hidden inputs")
    void shouldUseGatedAttachmentRoutesAndSavedHiddenInputs_whenUpdatingRichTextLetterTemplate()
            throws IOException {
        String sql = Files.readString(RTL_ATTACHMENT_ROUTE_FIX_SQL, StandardCharsets.UTF_8);

        assertThat(sql)
                .contains("../eform/attachEform.jsp")
                .contains("../eform/attachEform")
                .contains("../eform/displayAttachedFiles.jsp")
                .contains("../eform/displayAttachedFiles")
                .contains("document.getElementById(\"fdid\")")
                .contains("document.getElementById(\"demographicNo\")")
                .contains("gup(\"fid\")")
                .contains("gup(\"demographic_no\")");
    }

    @Test
    @DisplayName("attachment popup checkboxes should expose accessible names through aria-labelledby")
    void shouldExposeAccessibleAttachmentCheckboxNames_whenRenderingAttachPopup() throws IOException {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/eform/attachEform.jsp"), StandardCharsets.UTF_8);

        assertThat(jsp)
                .contains("SafeEncode.forHtmlAttribute(labLabelId + \" \" + labDateId)")
                .contains("SafeEncode.forHtmlAttribute(labVersionLabelId + \" \" + labVersionDateId)")
                .contains("SafeEncode.forHtmlAttribute(hrmLabelId + \" \" + hrmDateId)")
                .contains("SafeEncode.forHtmlAttribute(eformLabelId)")
                .contains("SafeEncode.forHtmlAttribute(formLabelId + \" \" + formDateId)");
    }

    @Test
    @DisplayName("attachment popup should preserve already-attached older encounter form revisions")
    void shouldPreserveAlreadyAttachedOlderEncounterForms_whenRenderingAttachPopup() throws IOException {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/eform/attachEform.jsp"), StandardCharsets.UTF_8);

        assertThat(jsp)
                .contains("getEncounterFormsbyDemographicNumber(loggedInInfo, demographicNo, false, true)")
                .contains("getEncounterFormsbyDemographicNumber(loggedInInfo, demographicNo, true, true)")
                .contains("List<EctFormData.PatientForm> attachedOlderForms = new ArrayList<>()")
                .contains("!currentFormIds.contains(attachedFormId)")
                .contains("allForms.isEmpty() && attachedOlderForms.isEmpty()")
                .contains("Earlier version");
    }

    @Test
    @DisplayName("attachment popup should HTML-attribute encode generated ids and values")
    void shouldEncodeAttachmentCheckboxAttributes_whenRenderingAttachPopup() throws IOException {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/eform/attachEform.jsp"), StandardCharsets.UTF_8);

        assertThat(jsp)
                .contains("SafeEncode.forHtmlAttribute(documentCheckboxId)")
                .contains("SafeEncode.forHtmlAttribute(documentId)")
                .contains("SafeEncode.forHtmlAttribute(labCheckboxId)")
                .contains("SafeEncode.forHtmlAttribute(labVersionCheckboxId)")
                .contains("SafeEncode.forHtmlAttribute(hrmCheckboxId)")
                .contains("SafeEncode.forHtmlAttribute(eformCheckboxId)")
                .contains("SafeEncode.forHtmlAttribute(formCheckboxId)");
    }

    @Test
    @DisplayName("attached file sidebar should gate category lookups by category privileges")
    void shouldGateAttachedSidebarLookupsByCategoryPrivilege_whenRenderingDisplayAttachedFiles() throws IOException {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/eform/displayAttachedFiles.jsp"), StandardCharsets.UTF_8);

        assertThat(jsp)
                .contains("hasPrivilege(loggedInInfo, \"_edoc\", \"r\", null)")
                .contains("hasPrivilege(loggedInInfo, \"_lab\", \"r\", null)")
                .contains("hasPrivilege(loggedInInfo, \"_hrm\", \"r\", null)")
                .contains("hasPrivilege(loggedInInfo, \"_eform\", \"r\", null)")
                .contains("hasPrivilege(loggedInInfo, \"_form\", \"r\", null)")
                .contains("Collections.emptyList()");
    }

    @Test
    @DisplayName("admin nav Create eForm dropdown should use a button element with aria-expanded and proper Bootstrap 5 nav-item structure")
    void shouldUseButtonToggle_forCreateEFormDropdown() throws IOException {
        String nav = Files.readString(EFM_TOP_NAV_JSPF, StandardCharsets.UTF_8);

        assertThat(nav)
            .containsSubsequence(
                "<li class=\"nav-item dropdown\">",
                "<button type=\"button\"",
                "class=\"contentLink nav-link dropdown-toggle\"",
                "data-bs-toggle=\"dropdown\"",
                "aria-haspopup=\"true\"",
                "aria-expanded=\"false\"",
                "<fmt:message key=\"eform.create\"/>")
            .doesNotContain("javascript:void(0)")
            .doesNotContain("Create eForm");
    }

    @Test
    @DisplayName("eForm editor should navigate current window to eForm library after save, not the opener window")
    void shouldNavigateCurrentWindow_afterSave() throws IOException {
        String jsp = Files.readString(EFM_FORM_MANAGER_EDIT_JSP, StandardCharsets.UTF_8);

        // window.opener.location navigates the main CARLOS window (opener of the admin popup),
        // which would replace Schedule/Search/Inbox with the admin page — "losing the Carlos menu"
        assertThat(jsp)
            .doesNotContain("window.opener.location.href")
            .doesNotContain("window.opener.location")
            .contains("window.location.href");
    }

    @Test
    @DisplayName("import partial should encode import and action errors")
    void shouldEncodeImportErrors_whenRenderingUploadMetadata() throws IOException {
        String jsp = Files.readString(IMPORT_PARTIAL_JSP, StandardCharsets.UTF_8);

        assertThat(jsp).contains("<%@ taglib uri=\"carlos\" prefix=\"carlos\" %>");
        // The multipart-rejection loop was renamed from `error` to `uploadError` when it moved
        // OUT of the importErrors guard: reaching this page through the action's "input" result
        // means the action never ran, so importErrors is never set and a block nested inside its
        // guard could not report the rejection. The encoding requirement is what this test is
        // for, and it still holds on both loops.
        assertThat(jsp).contains("<carlos:encode value='<%= uploadError %>' context=\"html\"/>");
        assertThat(jsp).contains("<carlos:encode value='<%= importError %>' context=\"html\"/>");
        assertThat(jsp).doesNotContain("<li><%= uploadError %></li>");
        assertThat(jsp).doesNotContain("<li><%= error %></li>");
        assertThat(jsp).doesNotContain("<%=importError%>");
    }

    @Test
    @DisplayName("upload partial JS strings containing localized messages should use carlos:forJavaScript so neither apostrophes nor double quotes in any locale break JavaScript")
    void shouldUseJavaScriptEncoding_forLocalizedMessagesInCheckFormAndDisable() throws IOException {
        // Two locales expose two different failure modes if messages are placed raw in JS strings:
        //   Polish (msgFileMissing): kliknąć przycisk "Prześlij" — double quotes break a double-quoted string
        //   French (msgFileMissing): Veuillez d'abord... — apostrophe breaks a single-quoted string
        // The safe solution for both is to capture the message into a JSTL var and encode it with
        // ${carlos:forJavaScript(var)}, which escapes backslashes, quotes, and control characters.
        String jsp = Files.readString(UPLOAD_PARTIAL_JSP, StandardCharsets.UTF_8);

        assertThat(jsp)
            .doesNotContain("alert(\"<fmt:message")
            .doesNotContain("alert('<fmt:message")
            .doesNotContain(".subm.value = \"<fmt:message")
            .doesNotContain(".subm.value = '<fmt:message")
            .contains("<fmt:message key=\"eform.uploadhtml.msgFileMissing\" var=")
            .contains("<fmt:message key=\"eform.uploadimages.processing\" var=")
            .containsPattern("alert\\(\"\\$\\{carlos:forJavaScript\\([^)]+\\)\\}\"\\)")
            .containsPattern("\\.subm\\.value = \"\\$\\{carlos:forJavaScript\\([^)]+\\)\\}\"");
    }

    @Test
    @DisplayName("eForm host pages should load DOMPurify ahead of jQuery so the editor's sanitize gate works")
    void shouldLoadDomPurifyBeforeJquery_onEformHostPages() throws IOException {
        // editControl2.js routes every innerHTML write through sanitizeHtml(), which returns null
        // when DOMPurify is absent and falls back to textContent. The clinician then sees their
        // saved letter as escaped markup, and the NEXT save stores it double-encoded — silent
        // corruption of stored clinical content.
        //
        // Position is load-bearing and counter-intuitive: addHeadJavascript PREPENDS ("For
        // Javascript: First is last"), so the call listed AFTER jQuery is emitted BEFORE it.
        // Sorting this block alphabetically would reintroduce the corruption, so pin the order.
        for (Path hostPage : List.of(
                Path.of("src/main/webapp/WEB-INF/jsp/eform/efmshowform_data.jsp"),
                Path.of("src/main/webapp/WEB-INF/jsp/eform/efmformadd_data.jsp"))) {
            String jsp = Files.readString(hostPage, StandardCharsets.UTF_8);

            assertThat(jsp)
                    .as("%s must load DOMPurify", hostPage)
                    .contains("/library/dompurify/purify.min.js");
            assertThat(jsp.indexOf("/library/jquery/jquery-3.7.1.min.js"))
                    .as("%s: DOMPurify must be registered after jQuery, so it is emitted before it",
                            hostPage)
                    .isLessThan(jsp.indexOf("/library/dompurify/purify.min.js"));
        }
    }

    @Test
    @DisplayName("eForm host pages should load the jQuery compatibility script directly after jQuery")
    void shouldLoadJqueryCompatDirectlyAfterJquery_onEformHostPages() throws IOException {
        // jquery-compat.js restores the jQuery 1.x APIs legacy eForm scripts call, and does
        // nothing at all when it runs before jQuery is defined. addHeadJavascript PREPENDS, so on
        // the new-form page, where it was registered after jQuery, it was emitted before it: a
        // silent no-op. The saved-form page did not load it at all.
        for (Path hostPage : List.of(
                Path.of("src/main/webapp/WEB-INF/jsp/eform/efmshowform_data.jsp"),
                Path.of("src/main/webapp/WEB-INF/jsp/eform/efmformadd_data.jsp"))) {
            List<String> emitted = headScriptsInDocumentOrder(Files.readString(hostPage, StandardCharsets.UTF_8));

            int jquery = emitted.indexOf("/library/jquery/jquery-3.7.1.min.js");
            assertThat(jquery).as("%s must load jQuery", hostPage).isNotNegative();
            assertThat(emitted.indexOf("/library/jquery/jquery-compat.js"))
                    .as("%s: the compatibility script must be the script right after jQuery, ahead of"
                            + " every plugin; emitted order is %s", hostPage, emitted)
                    .isEqualTo(jquery + 1);
        }
    }

    @Test
    @DisplayName("eForm host pages should keep the jQuery UI copy for the toolbar before the form's scripts")
    void shouldKeepJqueryUiCopyForToolbar_onEformHostPages() throws IOException {
        // A form that loads its own jQuery (the OSCAR 19 Rourke Baby Record) replaces window.jQuery
        // with a copy that has no jQuery UI; the toolbar's Attach dialog then had no .dialog().
        // eform_page_jquery.js keeps CARLOS's copy, so it must run after jQuery UI has extended it
        // and, as a head script, before any of the template's own scripts.
        for (Path hostPage : List.of(
                Path.of("src/main/webapp/WEB-INF/jsp/eform/efmshowform_data.jsp"),
                Path.of("src/main/webapp/WEB-INF/jsp/eform/efmformadd_data.jsp"))) {
            List<String> emitted = headScriptsInDocumentOrder(Files.readString(hostPage, StandardCharsets.UTF_8));

            int jqueryUi = emitted.indexOf("/library/jquery/jquery-ui-1.14.2.min.js");
            assertThat(jqueryUi).as("%s must load jQuery UI", hostPage).isNotNegative();
            assertThat(emitted.indexOf("/eform/eformFloatingToolbar/eform_page_jquery.js"))
                    .as("%s: the jQuery keeper must be the head script right after jQuery UI; emitted order is %s",
                            hostPage, emitted)
                    .isEqualTo(jqueryUi + 1);
        }
    }

    /**
     * The context-relative head scripts a renderer registers, in the order the browser loads them:
     * {@code EForm.addHeadJavascript} inserts each one ahead of those already added, so document
     * order is the reverse of the JSP's call order.
     */
    private static List<String> headScriptsInDocumentOrder(String jsp) {
        List<String> scripts = new ArrayList<>();
        java.util.regex.Matcher call = java.util.regex.Pattern.compile(
                "\\.addHeadJavascript\\(\\s*request\\.getContextPath\\(\\)\\s*\\+\\s*\"([^\"]+)\"").matcher(jsp);
        while (call.find()) {
            scripts.add(0, call.group(1));
        }
        return scripts;
    }

    /** Every {@code <action>} of struts-eform.xml by route name, as Struts itself reads the file. */
    private static Map<String, Element> strutsEFormActions() throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        // A trusted local file, but its DOCTYPE names the Struts DTD on the web: parse it without
        // fetching anything, so the test never depends on the network.
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        DocumentBuilder builder = factory.newDocumentBuilder();
        builder.setEntityResolver((publicId, systemId) -> new InputSource(new StringReader("")));

        Map<String, Element> actions = new LinkedHashMap<>();
        try (InputStream in = Files.newInputStream(STRUTS_EFORM_XML)) {
            NodeList nodes = builder.parse(in).getElementsByTagName("action");
            for (int i = 0; i < nodes.getLength(); i++) {
                Element action = (Element) nodes.item(i);
                assertThat(actions.put(action.getAttribute("name"), action))
                        .as("struts-eform.xml maps %s more than once", action.getAttribute("name"))
                        .isNull();
            }
        }
        return actions;
    }

    /** What an action mapping does apart from its route name: its attributes, then each child element. */
    private static List<String> wiringOf(Element action) {
        List<String> wiring = new ArrayList<>();
        wiring.add(attributesOf(action).toString());
        NodeList children = action.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (children.item(i) instanceof Element child) {
                wiring.add(child.getTagName() + attributesOf(child) + "=" + child.getTextContent().strip());
            }
        }
        return wiring;
    }

    private static Map<String, String> attributesOf(Element element) {
        Map<String, String> attributes = new TreeMap<>();
        NamedNodeMap nodes = element.getAttributes();
        for (int i = 0; i < nodes.getLength(); i++) {
            Node attribute = nodes.item(i);
            if (!(element.getTagName().equals("action") && attribute.getNodeName().equals("name"))) {
                attributes.put(attribute.getNodeName(), attribute.getNodeValue());
            }
        }
        return attributes;
    }
}
