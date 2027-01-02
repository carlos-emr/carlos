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
package io.github.carlos_emr.carlos.web;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit coverage for JSP JavaScript-context encoding regressions.
 *
 * @since 2026-05-19
 */
@DisplayName("JSP JavaScript encoding")
@Tag("unit")
class JspJavaScriptEncodingRegressionTest {
    private static final String BASEDIR_PROPERTY = "basedir";
    private static final Path JSP_ROOT = resolveProjectPath(Path.of("src/main/webapp/WEB-INF/jsp"));

    @Test
    void shouldEncodeCurrentProgram_inDemographicPaperArchiveJavaScriptString() throws Exception {
        String editJsp = readJsp("demographic/edit.jsp");

        assertThat(editJsp)
                .contains("data-current-program=\"${carlos:forHtmlAttribute(requestScope.currentProgram)}\"")
                .contains("/WEB-INF/jspf/demographic-field-length-limits.jspf")
                .contains("/js/demographic/record-details.js")
                .doesNotContain("data-current-program=\"${requestScope.currentProgram}\"")
                .doesNotContain("jQuery(\"#paper_chart_archived_program\").val('<%=currentProgram%>');");
    }

    @Test
    void shouldContainEncodedInlineHandlers_inJavaScriptAttributeContext() throws Exception {
        String chartNotesJsp = readJsp("casemgmt/ChartNotesAjax.jsp");
        String chartNotesViewModel = Files.readString(
                JSP_ROOT.resolve("../../../java/io/github/carlos_emr/carlos/casemgmt/web/ChartNotesAjaxViewModel.java"),
                java.nio.charset.StandardCharsets.UTF_8);
        String multiPageJsp = readJsp("documentManager/MultiPageDocDisplay.jsp");
        String documentReportJsp = readJsp("documentManager/documentReport.jsp");

        assertThat(chartNotesJsp)
                .doesNotContain("SafeEncode.forHtml(((NoteDisplayNonNote) note).getLinkInfo())")
                .doesNotContain("onclick=")
                .doesNotContain("<%=")
                .contains("data-url=\"${carlos:forHtmlAttribute(note.viewLinkUrl)}\"")
                .contains("data-url=\"${carlos:forHtmlAttribute(note.groupNoteClientUrl)}\"");
        assertThat(chartNotesViewModel)
                .doesNotContain("SafeEncode.forHtml(((NoteDisplayNonNote) note).getLinkInfo())")
                .contains("viewLinkUrl = ctx + ((NoteDisplayNonNote) note).getLinkInfo();");
        assertThat(multiPageJsp)
                .doesNotContain("firstPage('<%=docId%>')")
                .doesNotContain("prevPage('<%=docId%>')")
                .doesNotContain("nextPage('<%=docId%>')")
                .doesNotContain("lastPage('<%=docId%>')")
                .doesNotContain("checkSave('<%=docId%>')")
                .doesNotContain("onclick=")
                .contains("data-on-click=\"documentManager.multiPageDocDisplay.firstPage\"");
        assertThat(documentReportJsp)
                .doesNotContain("'<%=url%>'")
                .doesNotContain("onclick=");
    }

    @Test
    void shouldDeriveDocumentReportCurrentUserFromSession_andGuardOpenerRefresh() throws Exception {
        String addDocumentJsp = readJsp("documentManager/addDocument.jsp");
        String documentReportJsp = readJsp("documentManager/documentReport.jsp");
        String documentReportJs = Files.readString(
                JSP_ROOT.resolve("../../js/documentManager/documentReport.js"), java.nio.charset.StandardCharsets.UTF_8);
        String assembler = Files.readString(
                JSP_ROOT.resolve("../../../java/io/github/carlos_emr/carlos/documentManager/DocumentReportViewModelAssembler.java"),
                java.nio.charset.StandardCharsets.UTF_8);
        String browserController = Files.readString(
                JSP_ROOT.resolve("../../../java/io/github/carlos_emr/carlos/documentManager/actions/DocumentBrowserController.java"),
                java.nio.charset.StandardCharsets.UTF_8);

        assertThat(addDocumentJsp)
                .doesNotContain("request.getParameter(\"curUser\")");
        assertThat(documentReportJsp)
                .doesNotContain("var Url = window.opener.URLs;");
        assertThat(assembler)
                .contains("user.getLoggedInProviderNo()");
        assertThat(browserController)
                .contains("model.addAttribute(\"normalizedFunction\", owner);");
        assertThat(documentReportJs)
                .containsPattern("const\\s+parent\\s*=\\s*window\\.opener")
                .containsPattern("parent\\s*&&\\s*!parent\\.closed")
                .containsPattern("parent\\.URLs\\s*&&\\s*Object\\.prototype\\.hasOwnProperty\\.call\\(\\s*parent\\.URLs")
                .doesNotContain("var Url = window.opener.URLs;");
    }

    @Test
    void shouldUseGuardedIpAddressVariable_forChartNotesAjax() throws Exception {
        String chartNotesJsp = readJsp("casemgmt/ChartNotesAjax.jsp");
        String chartNotesViewModel = Files.readString(
                JSP_ROOT.resolve("../../../java/io/github/carlos_emr/carlos/casemgmt/web/ChartNotesAjaxViewModel.java"),
                java.nio.charset.StandardCharsets.UTF_8);
        int declarationStart = chartNotesViewModel.indexOf("String noteLockIpAddress");
        int assignmentIndex = chartNotesViewModel.indexOf(
                "noteLockIpAddress = Objects.toString(noteLock.getIpAddress(), \"\");");
        int constructorArgIndex = chartNotesViewModel.indexOf("noteLockIpAddress,", assignmentIndex);
        int confirmStart = chartNotesJsp.indexOf("data-lock-address=");
        int confirmEnd = chartNotesJsp.indexOf("data-single-line=", confirmStart);
        assertThat(declarationStart).isGreaterThanOrEqualTo(0);
        assertThat(assignmentIndex).isGreaterThan(declarationStart).isLessThan(constructorArgIndex);
        assertThat(confirmStart).isGreaterThanOrEqualTo(0);
        assertThat(confirmEnd).isGreaterThan(confirmStart);
        String lockPreparationSnippet = chartNotesViewModel.substring(declarationStart, constructorArgIndex);
        String confirmSnippet = chartNotesJsp.substring(confirmStart, confirmEnd);

        assertThat(lockPreparationSnippet)
                .containsPattern("String\\s+noteLockIpAddress\\s*=\\s*\"\"\\s*;")
                .containsPattern("if\\s*\\(noteLockedBySameUser\\)\\s*\\{")
                .contains("noteLockIpAddress = Objects.toString(noteLock.getIpAddress(), \"\");");
        assertThat(confirmSnippet)
                .contains("${carlos:forHtmlAttribute(page.lockAddress)}")
                .doesNotContain("getIpAddress()")
                .doesNotContain("casemgmtNoteLock");
    }

    @Test
    void shouldNotLockInJavaScriptOnlyEncoding_forInnerHtmlAssignments() throws Exception {
        String viewScriptJsp = readJsp("rx/ViewScript2.jsp");

        // Regression guard: the original unsafe raw interpolation must not return.
        // JS-only encoding into innerHTML is a layered concern flagged in review, so
        // we intentionally do not lock in any specific mitigation here.
        assertThat(viewScriptJsp)
                .doesNotContain("innerHTML = \"<%=vecAddress.get(i)%>\";");
    }

    @Test
    void shouldContainEncodedBillingServiceCalls_inJavaScriptAttributeContext() throws Exception {
        String billingBcJsp = readJsp("billing/CA/BC/billingBC.jsp");
        String billingBcJs = Files.readString(
                JSP_ROOT.resolve("../../js/billing/CA/BC/billingBC.js"), java.nio.charset.StandardCharsets.UTF_8);

        assertThat(billingBcJsp)
                .doesNotContain("\"addSvcCode('\" + billlist1[i].getServiceCode() + \"')\"")
                .doesNotContain("\"addSvcCode('\" + billlist2[i].getServiceCode() + \"')\"")
                .doesNotContain("\"addSvcCode('\" + billlist3[i].getServiceCode() + \"')\"")
                .doesNotContain("onclick=")
                .contains("<carlos:script src=\"/js/billing/CA/BC/billingBC.js\" defer=\"defer\"/>")
                .contains("bcForm.group1Services", "bcForm.group2Services", "bcForm.group3Services");
        // All three favourite service groups encode item.code in the checkbox value and delegate clicks.
        assertThat(billingBcJsp.split("value=\"\\$\\{carlos:forHtmlAttribute\\(item\\.code\\)\\}\"", -1))
                .hasSize(4);
        assertThat(billingBcJsp.split("data-on-click=\"billing\\.bc\\.toggleService\"", -1))
                .hasSize(4);
        assertThat(billingBcJs)
                .contains("'billing.bc.toggleService': function (box)")
                .contains("addSvcCode(box.value, box);");
    }

    @Test
    @DisplayName("should encode bill status table fields in HTML and JavaScript attribute contexts")
    @Tag("security")
    void shouldContainEncodedBillingStatusNamesAndDescriptions_inSafeContexts() throws Exception {
        String billStatusJsp = readJsp("billing/CA/BC/billStatus.jsp");
        String billStatusJs = Files.readString(
                JSP_ROOT.resolve("../../js/billing/CA/BC/billStatus.js"), java.nio.charset.StandardCharsets.UTF_8);

        assertThat(billStatusJsp)
                .doesNotContain("<a href=\"javascript: setDemographic('<%=b.demoNo%>');\"><%=b.demoName%>")
                .doesNotContain("<td><%=b.providerLastName%>,<%=b.providerFirstName%>")
                .doesNotContain("<td title=\"<%=msp.getStatusDesc(b.reason)%>\"><%=msp.getStatusDesc(b.reason) == null ? \"&nbsp\" : msp.getStatusDesc(b.reason)%>")
                .doesNotContain("SafeEncode.forJavaScriptAttribute(String.valueOf(b.demoNo))")
                .doesNotContain("onclick=")
                .doesNotContain("javascript:")
                .contains("<carlos:script src=\"/js/billing/CA/BC/billStatus.js\" defer=\"defer\"/>")
                .contains("data-on-click=\"billing.bc.billStatus.setDemographic\"")
                .contains("data-demo-no=\"${carlos:forHtmlAttribute(row.demoNo())}\"")
                .contains("<carlos:encode value=\"${row.demoName()}\" context=\"html\"/>")
                .contains("<carlos:encode value=\"${row.providerLastName()}\" context=\"html\"/>")
                .contains("<carlos:encode value=\"${row.providerFirstName()}\" context=\"html\"/>")
                .contains("title=\"${carlos:forHtmlAttribute(row.statusDesc())}\"")
                .contains("<c:when test=\"${row.statusDesc() == null}\">&nbsp;</c:when>"
                        + "<c:otherwise><carlos:encode value=\"${row.statusDesc()}\" context=\"html\"/></c:otherwise>");
        assertThat(billStatusJs)
                .contains("'billing.bc.billStatus.setDemographic': function (control, event)")
                .contains("document.serviceform.demographicNo.value = control.dataset.demoNo || '';");
    }

    @Test
    void shouldContainEncodedMeasurementGroupNames_inHtmlBodyContext() throws Exception {
        String addGroupJsp = readJsp("encounter/oscarMeasurements/AddMeasurementGroup.jsp");
        String editGroupJsp = readJsp("encounter/oscarMeasurements/EditMeasurementGroup.jsp");

        assertThat(addGroupJsp)
                .doesNotContain("<%= session.getAttribute(\"groupName\") %>")
                .contains("<carlos:encode value='<%= groupName %>' context=\"html\"/>")
                .doesNotContainPattern(">(?:\\s*)<%=\\s*groupName\\s*%>(?:\\s*)<");
        assertThat(editGroupJsp)
                .doesNotContain("<%= session.getAttribute(\"groupName\") %>")
                .contains("<carlos:encode value='<%= groupName %>' context=\"html\"/>")
                .doesNotContainPattern(">(?:\\s*)<%=\\s*groupName\\s*%>(?:\\s*)<");
    }

    @Test
    @DisplayName("should encode provider values in lab forwarding rules JSP")
    @Tag("security")
    void shouldEncodeProviderValues_inLabForwardingRulesJsp() throws Exception {
        String jsp = readJsp("admin/labforwardingrules.jsp");

        assertThat(jsp)
                .doesNotContain("<option value=\"<%= prov_no %>\"")
                .doesNotContain("removeProvider(")
                .contains("<option value=\"${carlos:forHtmlAttribute(prov.providerNo)}\"")
                .contains("<carlos:encode value=\"${prov.firstName}\"/>")
                .contains("<carlos:encode value=\"${prov.lastName}\"/>")
                .contains("data-provider-no=\"${carlos:forHtmlAttribute(prov.providerNo)}\"")
                .contains("data-provider-name=\"${carlos:forHtmlAttribute(prov.firstName)} ${carlos:forHtmlAttribute(prov.lastName)}\"");
    }

    @Test
    @DisplayName("should encode decision textarea file content in HTML body context")
    @Tag("security")
    void shouldEncodeDecisionTextareaFileContent_inHtmlBodyContext() throws Exception {
        for (String jspPath : List.of("decision/annualreview/riskedit.jsp", "decision/annualreview/checklistedit.jsp")) {
            assertThat(readJsp(jspPath))
                    .as(jspPath)
                    .contains("<label for=\"annualReviewXml\">", "<textarea id=\"annualReviewXml\"",
                            "<carlos:encode value=\"${page.xml}\"/></textarea>")
                    .doesNotContain("${page.xml}<", "<%=");
        }
        for (String jspPath : List.of("decision/antenatal/obarriskedit_99_12.jsp",
                "decision/antenatal/obarchecklistedit_99_12.jsp")) {
            assertThat(readJsp(jspPath))
                    .as(jspPath)
                    .contains("<carlos:encode value=\"${xml}\"/></textarea>")
                    .doesNotContain("${xml}<", "<%=");
        }
    }

    @Test
    @DisplayName("should encode billing settings custom clinic info textarea in HTML body context")
    @Tag("security")
    void shouldEncodeBillingSettingsCustomClinicInfoTextarea_inHtmlBodyContext() throws Exception {
        String textarea = readJsp("admin/billingSettings.jsp").split("<textarea ", 2)[1].split("</textarea>", 2)[0];

        assertThat(textarea)
                .endsWith("><carlos:encode value=\"${settings.customClinicInfo ? settings.clinicInfo : clinicAddress}\"/>");
    }

    @Test
    @DisplayName("should render MOH archive session messages on the MOH files page")
    @Tag("security")
    void shouldRenderMohMessages_onViewMohFilesPage() throws Exception {
        String jsp = readJsp("billing/CA/ON/viewMOHFiles.jsp");

        assertThat(jsp)
                .contains("${mohFilesViewModel.errorMessages}")
                .contains("${mohFilesViewModel.infoMessages}")
                .contains("<carlos:encode value=\"${errMsg}\" context=\"html\"/>")
                .contains("<carlos:encode value=\"${infoMsg}\" context=\"html\"/>")
                .doesNotContain("WebUtils.popErrorMessagesAsAlert(session)");
    }

    @Test
    @DisplayName("should encode measurement data cells in HTML body context")
    @Tag("security")
    void shouldEncodeMeasurementData_onDisplayHistoryPage() throws Exception {
        String jsp = readJsp("encounter/oscarMeasurements/DisplayHistory.jsp");

        assertThat(jsp)
                .contains("<%@ taglib uri=\"carlos\" prefix=\"carlos\" %>")
                .contains("${carlos:forHtmlContent(data.dataField)}")
                .contains("${carlos:forHtmlContent(data.comments)}")
                .doesNotContain("${data.dataField}</td>")
                .doesNotContain("${data.comments}</td>")
                .doesNotContain("${carlos:forHtml(data.dataField)}")
                .doesNotContain("${carlos:forHtml(data.comments)}");
    }

    @Test
    @DisplayName("should render Teleplan eligibility lines without storing HTML in Msgs")
    @Tag("security")
    void shouldRenderTeleplanEligibilityLines_onCheckEligibilityPage() throws Exception {
        String jsp = readJsp("billing/CA/BC/checkEligibility.jsp");

        assertThat(jsp)
                .contains("${page.hasMsgLines}")
                .contains("${page.msgLines}")
                .contains("<span style=\"color:red; font-weight:bold;\">")
                .contains("<carlos:encode value=\"${line.text}\" context=\"html\"/>")
                .contains("<carlos:encode value=\"${page.msgs}\" context=\"html\"/>")
                .contains("<carlos:encode value=\"${page.result}\" context=\"html\"/>")
                .contains("<carlos:encode value=\"${page.error}\" context=\"html\"/>");
        assertThat(jsp.replaceAll("(?s)<%--.*?--%>", "").replaceAll("(?s)<%@.*?%>", ""))
                .doesNotContain("<%");
    }

    private static String readJsp(String relativePath) throws Exception {
        return Files.readString(JSP_ROOT.resolve(relativePath));
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of(System.getProperty(BASEDIR_PROPERTY, System.getProperty("user.dir")))
                .toAbsolutePath()
                .normalize();
        for (int checkedParents = 0; current != null && checkedParents < 6; checkedParents++) {
            Path candidate = current.resolve(relativePath).normalize();
            if (Files.isRegularFile(candidate) || Files.isDirectory(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Unable to locate " + relativePath + " from "
                + System.getProperty(BASEDIR_PROPERTY, System.getProperty("user.dir")));
    }
}
