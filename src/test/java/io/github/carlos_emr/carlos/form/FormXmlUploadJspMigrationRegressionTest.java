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
package io.github.carlos_emr.carlos.form;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.form.gate.FormViewRoutes;
import io.github.carlos_emr.carlos.form.gate.ViewFormController;
import io.github.carlos_emr.carlos.form.pageUtil.FrmXmlUploadController;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Locks the "Import Form Data" admin entrypoint onto the routed page and
 * prevents regressions back to the removed public JSP path after the forms
 * JSP migration.
 *
 * <p>Covers the acceptance criteria for the XML upload entrypoint fix:
 * admin navigation opens the XML upload page via the routed URL,
 * {@code /form/formXmlUpload.jsp} is no longer referenced from production
 * callers, and the upload form still POSTs to the processing action.</p>
 *
 * @since 2026-04-21
 */
@DisplayName("Form XML upload JSP migration regressions")
@Tag("unit")
@Tag("form")
@Tag("security")
class FormXmlUploadJspMigrationRegressionTest extends CarlosUnitTestBase {

    private static final Path LEFT_NAV_JSPF =
            Path.of("src/main/webapp/WEB-INF/jsp/administration/leftNav.jspf");
    private static final Path ADMIN_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/admin/admin.jsp");
    private static final Path FORM_XML_UPLOAD_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/form/formXmlUpload.jsp");
    private static final Path FORM_XML_UPLOAD_SUCCESS_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/form/formXmlUploadSuccess.jsp");

    @Test
    @DisplayName("admin leftNav should link to the routed /form/formXmlUpload page, not the removed public JSP")
    void shouldLinkToRoutedPage_fromAdminLeftNav() throws IOException {
        String jsp = Files.readString(LEFT_NAV_JSPF, StandardCharsets.UTF_8);
        String assembler = Files.readString(
                Path.of("src/main/java/io/github/carlos_emr/carlos/admin/web/AdministrationIndexViewModelAssembler.java"),
                StandardCharsets.UTF_8);

        assertThat(jsp).doesNotContain("/form/formXmlUpload.jsp");
        assertThat(jsp).contains("/form/formXmlUpload");
        assertThat(jsp).contains("<c:if test=\"${page.canWriteAdminEform}\">");
        assertThat(assembler).contains("boolean canWriteAdminEform = hasAny(user, SecurityInfoManager.WRITE, \"_admin\", \"_admin.eform\");");
    }

    @Test
    @DisplayName("admin.jsp should link to the routed /form/formXmlUpload page, not the removed public JSP")
    void shouldLinkToRoutedPage_fromAdminJsp() throws IOException {
        String jsp = Files.readString(ADMIN_JSP, StandardCharsets.UTF_8);
        String assembler = Files.readString(
                Path.of("src/main/java/io/github/carlos_emr/carlos/admin/web/AdminMenuViewModelAssembler.java"),
                StandardCharsets.UTF_8);

        assertThat(jsp).doesNotContain("/form/formXmlUpload.jsp");
        assertThat(jsp).contains("/form/formXmlUpload");
        assertThat(jsp).contains("<c:if test=\"${page.canWriteFormsEforms}\">");
        assertThat(assembler).contains("hasAny(rights, user, SecurityInfoManager.WRITE, \"_admin\", \"_admin.eform\")");
    }

    @Test
    @DisplayName("formXmlUpload page should POST uploads to the /form/xmlUpload processing action")
    void shouldPostUploads_toXmlUploadProcessingAction() throws IOException {
        String jsp = Files.readString(FORM_XML_UPLOAD_JSP, StandardCharsets.UTF_8);

        assertThat(jsp).contains("/form/xmlUpload");
        assertThat(jsp).contains("enctype=\"multipart/form-data\"");
        assertThat(jsp).containsPattern("(?is)<form\\b[^>]*\\bmethod\\s*=\\s*['\"]post['\"]");
        assertThat(jsp).doesNotContain("<security:oscarSec");
        assertThat(jsp).doesNotContain("objectName=\"_form\" rights=\"r\"");
        assertThat(Files.readString(Path.of("src/main/java/io/github/carlos_emr/carlos/form/pageUtil/FrmXmlUploadController.java"), StandardCharsets.UTF_8))
                .contains("@RequiresPrivilege(value = {\"_admin.eform\", \"_admin\"}, level = SecurityInfoManager.WRITE)");
    }

    @Test
    @DisplayName("formXmlUpload page should include a CSRF token in its upload form")
    void shouldIncludeCsrfToken_inXmlUploadForm() throws IOException {
        String jsp = Files.readString(FORM_XML_UPLOAD_JSP, StandardCharsets.UTF_8);

        assertThat(jsp).contains("<%@ taglib uri=\"https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld\" prefix=\"csrf\" %>")
                .contains("name=\"<csrf:tokenname/>\"")
                .contains("value=\"<csrf:tokenvalue/>\"")
                .contains("action=\"${pageContext.request.contextPath}/form/xmlUpload\"")
                .containsPattern("(?is)<form\\b[^>]*\\bmethod\\s*=\\s*['\"]post['\"]")
                .contains("enctype=\"multipart/form-data\"");
    }

    @Test
    @DisplayName("FormViewRoutes should map legacy /form/formXmlUpload.jsp onto the routed page")
    void shouldResolveLegacyFormXmlUploadJsp_toRoutedActionPath() {
        assertThat(FormViewRoutes.resolveActionPath("/form/formXmlUpload.jsp"))
                .isEqualTo("/form/formXmlUpload");
    }

    @Test
    @DisplayName("successful form XML imports should confirm completion before returning to Administration")
    void shouldConfirmSuccessfulImport_andReturnToAdministration() throws IOException {
        String jsp = Files.readString(FORM_XML_UPLOAD_SUCCESS_JSP, StandardCharsets.UTF_8);
        String script = Files.readString(Path.of("src/main/webapp/js/form/carlosFormXmlUploadSuccess.js"), StandardCharsets.UTF_8);

        assertThat(PageRoutes.of("/form/xmlUpload").pages()).containsExactlyInAnyOrder(
                "/WEB-INF/jsp/form/formXmlUploadSuccess.jsp", "/WEB-INF/jsp/form/formXmlUpload.jsp");
        assertThat(jsp).contains("fmt:setBundle basename=\"oscarResources\"")
                .contains("fmt:message key=\"form.xmlUploadSuccess.heading\"")
                .contains("href=\"${carlos:forHtmlAttribute(pageContext.request.contextPath)}/administration\"")
                .contains("data-redirect-url=\"${carlos:forHtmlAttribute(pageContext.request.contextPath)}/administration\"")
                .contains("<carlos:script src=\"/js/form/carlosFormXmlUploadSuccess.js\" defer=\"defer\"/>")
                .doesNotContain("http-equiv=\"refresh\"");
        assertThat(script).contains("setTimeout(")
                .contains("window.location.href = redirectUrl");
    }

    /** The page has an address below {@code /form/}, where every other address is a page of a form and asks for a patient. */
    @Test
    @DisplayName("the import page should have its own gate, not the one of the form pages")
    void shouldUseItsOwnGate_notTheOneOfTheFormPages() throws Exception {
        authorizeEndpoint("w", "_admin.eform");

        try (PageServletFixture pages = importPageAndFormPages()) {
            assertThat(pages.send(pages.signedIn("GET", "/form/formXmlUpload")).getForwardedUrl())
                    .isEqualTo("/WEB-INF/jsp/form/formXmlUpload.jsp");
            assertThat(pages.send(pages.signedIn("GET", "/form/formXmlUploads")).getStatus())
                    .as("an address that only the form pages have").isEqualTo(404);
        }
    }

    @Test
    @DisplayName("the import page should refuse somebody who may only read forms, with the page that says so")
    void shouldRefuseTheImportPage_withoutTheAdministrationRight() throws Exception {
        authorizeEndpoint("r", "_form");

        try (PageServletFixture pages = importPageAndFormPages()) {
            MockHttpServletResponse response = pages.send(pages.signedIn("GET", "/form/formXmlUpload"));

            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
        }
    }

    private static PageServletFixture importPageAndFormPages() {
        return PageServletFixture.withRegisteredMocks(ViewFormController.class, FrmXmlUploadController.class);
    }

    @Test
    @DisplayName("the processing action should keep its own address, and show the import page again after a refused file")
    void shouldKeepXmlUploadProcessingAction_atItsAddress() {
        PageRoutes.Route xmlUpload = PageRoutes.of("/form/xmlUpload");

        assertThat(xmlUpload.controllerType()).isEqualTo(FrmXmlUploadController.class);
        assertThat(xmlUpload.pages()).contains("/WEB-INF/jsp/form/formXmlUpload.jsp");
    }
}
