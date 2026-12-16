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
package io.github.carlos_emr.carlos.web;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit coverage for JSP output encoding regressions.
 *
 * @since 2026-05-19
 */
@DisplayName("JSP output encoding")
@Tag("unit")
class JspEncodingRegressionTest {
    private static final String BASEDIR_PROPERTY = "basedir";
    private static final Path JSP_ROOT = resolveProjectPath(Path.of("src/main/webapp/WEB-INF/jsp"));
    private static final Path WEBAPP_ROOT = resolveProjectPath(Path.of("src/main/webapp"));
    private static final String SAFE_ENCODE_IMPORT_PATTERN =
            "<%@\\s*page\\s+import\\s*=\\s*\"io\\.github\\.carlos_emr\\.carlos\\.utility\\.SafeEncode\"\\s*%>";
    private static final String SAFE_TEXTAREA_RENDER_PATTERN =
            "out\\.println\\(\\s*SafeEncode\\.forHtml\\(\\s*aline\\s*\\)\\s*\\);";
    private static final String RAW_TEXTAREA_RENDER_PATTERN = "out\\.println\\(\\s*aline\\s*\\);";

    @Test
    void shouldContainEncodedSessionValues_inJavaScriptStrings() throws Exception {
        String sentJsp = readJsp("mcedt/mailbox/sent.jsp");
        String autoDownloadJsp = readJsp("mcedt/mailbox/autoDownload.jsp");

        assertThat(sentJsp)
                .doesNotContain("'<%= session.getAttribute(\"info\") %>'")
                .contains("SafeEncode.forJavaScript(session.getAttribute(\"info\") == null ? null : session.getAttribute(\"info\").toString())");
        assertThat(autoDownloadJsp)
                .doesNotContain("'<%= session.getAttribute(\"resourceID\") %>'")
                .contains("SafeEncode.forJavaScript(")
                .contains("session.getAttribute(\"resourceID\")");
    }

    /**
     * {@code /closenreload} is reachable before authentication and copies {@code parentAjaxId}
     * straight off the query string into a JavaScript string literal. The legacy {@code forHtml}
     * alias encoded it for the wrong sink: HTML entities are not decoded inside {@code <script>},
     * so it only held because {@code &quot;} happens to be inert there, while backslashes and line
     * terminators passed through unescaped and could still corrupt the literal. {@code javaScript}
     * encodes for the sink that actually parses the value. Pin the context so the alias cannot be
     * reintroduced here.
     */
    @Test
    @DisplayName("should encode closenreload parentAjaxId in the JavaScript string context")
    @Tag("security")
    void shouldEncodeParentAjaxId_inCloseNReloadJavaScriptString() throws Exception {
        String closeNReloadJsp = readJsp("common/closenreload.jsp");

        assertThat(closeNReloadJsp)
                .contains("const parentAjaxId = \"<carlos:encode value='${parentAjaxId}' context=\"javaScriptBlock\"/>\";")
                .doesNotContain("context=\"forHtml\"")
                .doesNotContain("context='forHtml'");
    }

    /**
     * Password-policy character groups are configuration-driven, so they reach the browser as JSP
     * scriptlet output inside JavaScript string literals. They must use the CARLOS null-safe
     * encoder rather than Spring's {@code JavaScriptUtils.javaScriptEscape(...)}: an unset
     * property yields {@code null}, which {@code javaScriptEscape} dereferences, and only
     * {@code SafeEncode} is the repository-standard JSP encoder that CI enforces.
     */
    @Test
    void shouldEncodePasswordPolicyValues_inJavaScriptStrings() throws Exception {
        String forcePasswordResetJsp = readJsp("login/forcepasswordreset.jsp");
        String checkPasswordJsJsp = readWebAsset("js/checkPassword.js.jsp");

        // The forced-reset page reads the groups from PasswordPolicy, the class the server
        // validates with, and writes each one into a JavaScript string through SafeEncode.
        assertThat(forcePasswordResetJsp)
                .doesNotContain("JavaScriptUtils.javaScriptEscape(")
                .doesNotContain("op.getProperty(\"password_group_")
                .contains("SafeEncode.forJavaScript(policy.lowerChars())")
                .contains("SafeEncode.forJavaScript(policy.upperChars())")
                .contains("SafeEncode.forJavaScript(policy.digitChars())")
                .contains("SafeEncode.forJavaScript(policy.specialChars())");
        assertThat(checkPasswordJsJsp)
                .doesNotContain("JavaScriptUtils.javaScriptEscape(")
                .contains("SafeEncode.forJavaScript(op.getProperty(\"password_group_lower_chars\"))")
                .contains("SafeEncode.forJavaScript(op.getProperty(\"password_group_upper_chars\"))")
                .contains("SafeEncode.forJavaScript(op.getProperty(\"password_group_digits\"))")
                .contains("SafeEncode.forJavaScript(op.getProperty(\"password_group_special\"))");
    }

    @Test
    void shouldEncodeProfessionalContactValues_inDataAndFormAttributes() throws Exception {
        String professionalContactJsp = readJsp("demographic/addEditProfessionalContact.jsp");

        assertThat(professionalContactJsp)
                .doesNotContain("var keyword = '${ param.keyword }';")
                .doesNotContain("var firstName = '${ pcontact.firstName }';")
                .doesNotContain("var lastName = '${ pcontact.lastName }';")
                .doesNotContain("var contactId = '${ requestScope.contactId }';")
                .doesNotContain("var demographicContactId = '${ requestScope.demographicContactId }';")
                .doesNotContain("var contactRole = '${ requestScope.contactRole }';")
                .doesNotContain("var contactName = '${ requestScope.contactName }';")
                .doesNotContain("var contactType = '${ requestScope.contactType }';")
                .contains("data-keyword=\"${carlos:forHtmlAttribute(param.keyword)}\"")
                .contains("data-first-name=\"${carlos:forHtmlAttribute(pcontact.firstName)}\"")
                .contains("data-last-name=\"${carlos:forHtmlAttribute(pcontact.lastName)}\"")
                .contains("data-contact-id=\"${carlos:forHtmlAttribute(requestScope.contactId)}\"")
                .contains("data-demographic-contact-id=\"${carlos:forHtmlAttribute(requestScope.demographicContactId)}\"")
                .contains("data-contact-role=\"${carlos:forHtmlAttribute(requestScope.contactRole)}\"")
                .contains("data-contact-name=\"${carlos:forHtmlAttribute(requestScope.contactName)}\"")
                .contains("data-contact-type=\"${carlos:forHtmlAttribute(requestScope.contactType)}\"")
                .contains("value=\"${carlos:forHtmlAttribute(phoneContactType)}\"")
                .contains("value=\"${carlos:forHtmlAttribute(pcontact.lastName)}\"")
                .doesNotContain("value=\"${ param.contactType }\"")
                .doesNotContain("value=\"${ pcontact.lastName }\"");
    }

    @Test
    void shouldEncodeCurrentProgram_inDemographicPaperArchiveDataAttribute() throws Exception {
        String editJsp = readJsp("demographic/edit.jsp");

        assertThat(editJsp)
                .containsPattern(SAFE_ENCODE_IMPORT_PATTERN)
                .contains("data-current-program=\"<%= SafeEncode.forHtmlAttribute(currentProgram) %>\"")
                .doesNotContain("jQuery(\"#paper_chart_archived_program\").val('<%=currentProgram%>');");
    }

    @Test
    void shouldContainEncodedInlineHandlers_inJavaScriptAttributeContext() throws Exception {
        String chartNotesJsp = readJsp("casemgmt/ChartNotesAjax.jsp");
        String multiPageJsp = readJsp("documentManager/MultiPageDocDisplay.jsp");
        String documentReportJsp = readJsp("documentManager/documentReport.jsp");

        assertThat(chartNotesJsp)
                .doesNotContain("SafeEncode.forHtml(((NoteDisplayNonNote) note).getLinkInfo())")
                .contains("data-url=\"<carlos:encode value='<%= url %>' context=\"htmlAttribute\"/>\"");
        assertThat(multiPageJsp)
                .doesNotContain("firstPage('<%=docId%>')")
                .doesNotContain("prevPage('<%=docId%>')")
                .doesNotContain("nextPage('<%=docId%>')")
                .doesNotContain("lastPage('<%=docId%>')")
                .doesNotContain("checkSave('<%=docId%>')")
                .contains("context='javaScriptAttribute'");
        assertThat(documentReportJsp)
                .doesNotContain("'<%=url%>'")
                .contains("context='javaScriptAttribute'");
    }

    @Test
    void shouldDeriveDocumentReportCurrentUserFromSession_andGuardOpenerRefresh() throws Exception {
        String addDocumentJsp = readJsp("documentManager/addDocument.jsp");
        String documentReportJsp = readJsp("documentManager/documentReport.jsp");

        // Assert intent (whitespace-tolerant patterns), not exact source formatting. The
        // doesNotContain guards are the durable regression net: curUser must not be read from a
        // request parameter, and the opener URL map must not be dereferenced unguarded.
        assertThat(addDocumentJsp)
                .containsPattern("curUser\\s*=\\s*user_no\\s*!=\\s*null")
                .doesNotContain("request.getParameter(\"curUser\")");
        assertThat(documentReportJsp)
                .containsPattern("curUser\\s*=\\s*LoggedInInfo\\.getLoggedInInfoFromSession\\(request\\)\\.getLoggedInProviderNo\\(\\)")
                .containsPattern("var\\s+parent\\s*=\\s*window\\.opener")
                .containsPattern("parent\\s*&&\\s*!parent\\.closed")
                .containsPattern("parent\\.URLs\\s*&&\\s*Object\\.prototype\\.hasOwnProperty\\.call\\(\\s*parent\\.URLs")
                // Gate forwards the validated lowercased function token; the JSP must prefer it so a
                // mixed-case "function" param cannot skip the case-sensitive "demographic" branch.
                .containsPattern("getAttribute\\(\\s*\"normalizedFunction\"\\s*\\)")
                .doesNotContain("var Url = window.opener.URLs;");
    }

    @Test
    void shouldUseGuardedIpAddressVariable_forChartNotesAjax() throws Exception {
        String chartNotesJsp = readJsp("casemgmt/ChartNotesAjax.jsp");
        int declarationStart = chartNotesJsp.indexOf("String noteLockIpAddress");
        int assignmentIndex = chartNotesJsp.indexOf("noteLockIpAddress = casemgmtNoteLock.getIpAddress();");
        int confirmStart = chartNotesJsp.indexOf("data-lock-address=");
        int confirmEnd = chartNotesJsp.indexOf("data-single-line=", confirmStart);
        assertThat(declarationStart).isGreaterThanOrEqualTo(0);
        assertThat(assignmentIndex).isGreaterThan(declarationStart).isLessThan(confirmStart);
        assertThat(confirmStart).isGreaterThanOrEqualTo(0);
        assertThat(confirmEnd).isGreaterThan(confirmStart);
        String lockPreparationSnippet = chartNotesJsp.substring(declarationStart, confirmStart);
        String confirmSnippet = chartNotesJsp.substring(confirmStart, confirmEnd);

        assertThat(lockPreparationSnippet)
                .containsPattern("String\\s+noteLockIpAddress\\s*=\\s*\"\"\\s*;")
                .containsPattern("if\\s*\\(noteLockedBySameUser\\)\\s*\\{")
                .contains("noteLockIpAddress = casemgmtNoteLock.getIpAddress();");
        assertThat(confirmSnippet)
                .contains("<carlos:encode value='<%= noteLockIpAddress %>' context=\"htmlAttribute\"/>")
                .doesNotContain("casemgmtNoteLock.getIpAddress()");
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

        assertThat(billingBcJsp)
                .doesNotContain("\"addSvcCode('\" + billlist1[i].getServiceCode() + \"')\"")
                .doesNotContain("\"addSvcCode('\" + billlist2[i].getServiceCode() + \"')\"")
                .doesNotContain("\"addSvcCode('\" + billlist3[i].getServiceCode() + \"')\"")
                .contains("SafeEncode.forJavaScriptAttribute(billlist1[i].getServiceCode())")
                .contains("SafeEncode.forJavaScriptAttribute(billlist2[i].getServiceCode())")
                // Group 3 writes its handler inline with the null-safe tag (issue #6996).
                .contains("onclick=\"addSvcCode('<carlos:encode value='<%= billlist3[i].getServiceCode() %>'"
                        + " context=\"javaScriptAttribute\"/>', this)\"");
    }

    @Test
    @DisplayName("should encode bill status table fields in HTML and JavaScript attribute contexts")
    @Tag("security")
    void shouldContainEncodedBillingStatusNamesAndDescriptions_inSafeContexts() throws Exception {
        String billStatusJsp = readJsp("billing/CA/BC/billStatus.jsp");

        assertThat(billStatusJsp)
                .doesNotContain("<a href=\"javascript: setDemographic('<%=b.demoNo%>');\"><%=b.demoName%>")
                .doesNotContain("<td><%=b.providerLastName%>,<%=b.providerFirstName%>")
                .doesNotContain("<td title=\"<%=msp.getStatusDesc(b.reason)%>\"><%=msp.getStatusDesc(b.reason) == null ? \"&nbsp\" : msp.getStatusDesc(b.reason)%>")
                .doesNotContain("SafeEncode.forJavaScriptAttribute(String.valueOf(b.demoNo))")
                .contains("SafeEncode.forJavaScriptAttribute(b.demoNo)")
                .contains("SafeEncode.forHtml(b.demoName)")
                .contains("SafeEncode.forHtml(b.providerLastName)")
                .contains("SafeEncode.forHtml(b.providerFirstName)")
                .contains("String statusDesc = msp.getStatusDesc(b.reason);")
                .contains("title=\"<%=SafeEncode.forHtmlAttribute(statusDesc)%>\"")
                .contains("statusDesc == null ? \"&nbsp;\" : SafeEncode.forHtml(statusDesc)");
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
    void shouldEncodeExportSelections_inHtmlContexts() throws Exception {
        String demographicExportJsp = readJsp("demographic/demographicExport.jsp");
        String rourkeExportJsp = readJsp("demographic/rourkeExport.jsp");

        assertThat(demographicExportJsp)
                .doesNotContain("<option value=\"<%=setName%>\"><%=setName%>")
                .doesNotContain("<option value=\"<%=p.getProviderNo()%>\"><%=p.getFormattedName()%>")
                .containsPattern(carlosEncodePattern("setName", "htmlAttribute"))
                .containsPattern(carlosEncodePattern("setName", "html"))
                .containsPattern(carlosEncodePattern("p\\.getProviderNo\\(\\)", "htmlAttribute"))
                .containsPattern(carlosEncodePattern("p\\.getFormattedName\\(\\)", "html"));
        assertThat(rourkeExportJsp)
                .doesNotContain("<option value=\"<%=setName%>\"><%=setName%>")
                .containsPattern(safeEncodePattern("setName", "forHtmlAttribute"))
                .containsPattern(carlosEncodePattern("setName", "html"));
    }

    @Test
    @DisplayName("should encode demographic personal form PHI in HTML attribute context")
    @Tag("security")
    void shouldEncodeDemographicPersonalFormPhi_inHtmlAttributeContext() throws Exception {
        String jsp = readJsp("demographic/edit-form-personal.jsp");

        assertThat(jsp)
                .contains(
                        "value=\"<carlos:encode value='<%= StringUtils.trimToEmpty(demographic.getPostal()) %>' context=\"htmlAttribute\"/>\"")
                .contains(
                        "value=\"<carlos:encode value='<%= StringUtils.trimToEmpty(StringUtils.trimToEmpty(demographic.getPhone())) %>' context=\"htmlAttribute\"/>\"")
                .contains(
                        "value=\"<carlos:encode value='<%= StringUtils.trimToEmpty(demographic.getPhone2()) %>' context=\"htmlAttribute\"/>\"")
                .contains(
                        "value=\"<carlos:encode value='<%= StringUtils.trimToEmpty(demographic.getHin()) %>' context=\"htmlAttribute\"/>\"")
                .contains(
                        "value=\"<carlos:encode value='<%= StringUtils.trimToEmpty(demographic.getVer()) %>' context=\"htmlAttribute\"/>\"")
                .doesNotContain("value=\"<%=StringUtils.trimToEmpty(demographic.getPostal())%>\"")
                .doesNotContain("value=\"<%=StringUtils.trimToEmpty(StringUtils.trimToEmpty(demographic.getPhone()))%>\"")
                .doesNotContain("value=\"<%=StringUtils.trimToEmpty(demographic.getPhone2())%>\"")
                .doesNotContain("value=\"<%=StringUtils.trimToEmpty(demographic.getHin())%>\"")
                .doesNotContain("value=\"<%=StringUtils.trimToEmpty(demographic.getVer())%>\"");
    }

    @Test
    void shouldEncodeRourkeExportHistoryFields_inUriAndHtmlContexts() throws Exception {
        String rourkeExportJsp = readJsp("demographic/rourkeExport.jsp");

        assertThat(rourkeExportJsp)
                .doesNotContain("zipFile=<%=file%>'><%=file %>")
                .doesNotContain("method=getFile&zipFile=")
                .contains("method=getFile&amp;zipFile=")
                .doesNotContain("<td><%=dataExport.getUser()%>")
                .doesNotContain("<td><%=dataExport.getType()%>")
                .containsPattern("<td>\\s*" + carlosEncodePattern("dataExport\\.getUser\\(\\)", "html") + "\\s*</td>")
                .containsPattern("<td>\\s*" + carlosEncodePattern("dataExport\\.getType\\(\\)", "html") + "\\s*</td>");

        int zipFileIndex = rourkeExportJsp.indexOf("zipFile=");
        assertThat(zipFileIndex).isGreaterThanOrEqualTo(0);
        int downloadAnchorStart = rourkeExportJsp.lastIndexOf("<a", zipFileIndex);
        assertThat(downloadAnchorStart).isGreaterThanOrEqualTo(0);
        int downloadAnchorEnd = rourkeExportJsp.indexOf("</a>", zipFileIndex);
        assertThat(downloadAnchorEnd).isGreaterThan(zipFileIndex);
        String downloadAnchorSnippet = rourkeExportJsp.substring(downloadAnchorStart, downloadAnchorEnd + "</a>".length());

        assertThat(downloadAnchorSnippet)
                .containsPattern("zipFile=\\s*<%=\\s*SafeEncode\\.forUriComponent\\(\\s*file\\s*\\)\\s*%>")
                .containsPattern(carlosEncodePattern("file", "html"));
    }

    @Test
    void shouldContainEncodedEncounterPrintFields_inHtmlBodyContext() throws Exception {
        String encounterPrintJsp = readJsp("encounter/encounterPrint.jsp");
        String echartHistoryPrintJsp = readJsp("encounter/echarthistoryprint.jsp");

        assertThat(encounterPrintJsp)
                .containsPattern(carlosEncodePattern(Pattern.quote("bean.patientLastName"), "html"))
                .containsPattern(carlosEncodePattern(Pattern.quote("bean.patientFirstName"), "html"))
                .containsPattern(carlosEncodePattern(Pattern.quote("bean.patientSex"), "html"))
                .containsPattern(carlosEncodePattern(Pattern.quote("bean.patientAge"), "html"))
                .containsPattern(carlosEncodePattern(Pattern.quote("providerBean.getProperty(bean.familyDoctorNo == null ? \"\" : bean.familyDoctorNo, \"\")"), "html"))
                .containsPattern(carlosEncodePattern(Pattern.quote("bean.socialHistory"), "html"))
                .containsPattern(carlosEncodePattern(Pattern.quote("bean.familyHistory"), "html"))
                .containsPattern(carlosEncodePattern(Pattern.quote("bean.medicalHistory"), "html"))
                .containsPattern(carlosEncodePattern(Pattern.quote("bean.ongoingConcerns"), "html"))
                .containsPattern(carlosEncodePattern(Pattern.quote("bean.reminders"), "html"))
                .containsPattern(carlosEncodePattern(Pattern.quote("bean.encounter"), "html"))
                .doesNotContainPattern("<pre[^>]*>\\s*<%=\\s*bean\\.(socialHistory|familyHistory|medicalHistory|ongoingConcerns|reminders|encounter)\\s*%>");

        assertThat(echartHistoryPrintJsp)
                .contains("<%@ taglib uri=\"carlos\" prefix=\"carlos\" %>")
                .containsPattern(carlosEncodePattern(Pattern.quote("bean.patientLastName"), "html"))
                .containsPattern(carlosEncodePattern(Pattern.quote("bean.patientFirstName"), "html"))
                .containsPattern(carlosEncodePattern(Pattern.quote("bean.patientSex"), "html"))
                .containsPattern(carlosEncodePattern(Pattern.quote("bean.patientAge"), "html"))
                .containsPattern(carlosEncodePattern(Pattern.quote("providerBean.getProperty(bean.familyDoctorNo == null ? \"\" : bean.familyDoctorNo, \"\")"), "html"))
                .containsPattern(carlosEncodePattern(Pattern.quote("bean.socialHistory"), "html"))
                .containsPattern(carlosEncodePattern(Pattern.quote("bean.familyHistory"), "html"))
                .containsPattern(carlosEncodePattern(Pattern.quote("bean.medicalHistory"), "html"))
                .containsPattern(carlosEncodePattern(Pattern.quote("bean.ongoingConcerns"), "html"))
                .containsPattern(carlosEncodePattern(Pattern.quote("bean.reminders"), "html"))
                .containsPattern(carlosEncodePattern(Pattern.quote("bean.encounter"), "html"))
                .doesNotContainPattern("<pre[^>]*>\\s*<%=\\s*bean\\.(socialHistory|familyHistory|medicalHistory|ongoingConcerns|reminders|encounter)\\s*%>");
    }

    /**
     * Rx favorites are provider-authored free text that is replayed into form controls the next
     * time the favorites editor is opened, so an unencoded favorite name, custom drug name or
     * special-instruction body is a stored XSS sink. The textarea assertion matters most: a raw
     * value there can close the element with a literal {@code </textarea>} and escape into markup.
     */
    @Test
    @DisplayName("should encode Rx favorites fields in HTML and HTML attribute contexts")
    @Tag("security")
    void shouldEncodeRxFavoritesFields_inHtmlAndHtmlAttributeContexts() throws Exception {
        String editFavoritesJsp = readJsp("rx/EditFavorites2.jsp");
        String copyFavoritesJsp = readJsp("rx/CopyFavorites2.jsp");

        assertThat(editFavoritesJsp)
                .containsPattern(SAFE_ENCODE_IMPORT_PATTERN)
                .containsPattern(safeEncodePattern("f\\.getFavoriteName\\(\\)", "forHtmlAttribute"))
                .containsPattern(safeEncodePattern("f\\.getCustomName\\(\\)", "forHtmlAttribute"))
                .containsPattern(safeEncodePattern("s\\.trim\\(\\)", "forHtmlContent"))
                .doesNotContainPattern("value\\s*=\\s*\"<%=\\s*f\\.getFavoriteName\\(\\)\\s*%>\"")
                .doesNotContainPattern("value\\s*=\\s*\"<%=\\s*f\\.getCustomName\\(\\)\\s*%>\"")
                .doesNotContainPattern("<textarea[^>]*name=\"fldSpecial<%= i%>\"[^>]*>\\s*<%=\\s*s\\.trim\\(\\)\\s*%>");

        // The copy page is release #3908's checkbox design: it lists the chosen provider's shared
        // favourites read-only and posts only ids and checkboxes, so the stored text is output only.
        assertThat(copyFavoritesJsp)
                .contains("<%@ taglib uri=\"carlos\" prefix=\"carlos\" %>")
                .containsPattern(carlosEncodePattern("sharedProviderNo", "htmlAttribute"))
                .contains("<carlos:encode value='<%= sharedProvider.getFormattedName() %>'/>")
                // EL output is not auto-escaped in JSP, so every favourite field is encoded.
                .contains("<carlos:encode value=\"${fav.favoriteName}\"/>")
                .contains("value=\"${carlos:forHtmlAttribute(fav.id)}\"")
                .contains("<carlos:encode value=\"${isCustom ? fav.customName : fav.bn}\"/>")
                .contains("${carlos:forHtmlContent(fav.gn)}")
                .contains("<carlos:encode value='<%= DoseText.of((float) copyFavorite.getTakeMin()) %>'/>")
                .contains("<carlos:encode value='<%= DoseText.of((float) copyFavorite.getTakeMax()) %>'/>")
                .contains("<c:out value=\"${fav.special}\"/>")
                .doesNotContainPattern("value\\s*=\\s*\"<%=\\s*sharedProviderNo\\s*%>\"")
                .doesNotContainPattern("<input[^>]*value\\s*=\\s*\"\\$\\{fav\\.")
                .doesNotContainPattern("</b>\\s*\\$\\{fav\\.");
    }

    /**
     * {@code rx/TopLinks.jsp} is statically included by most prescribing pages and renders
     * request parameters straight into the page, so a reflected value reaches HTML body,
     * HTML attribute, URL and JavaScript-in-attribute contexts from one request.
     */
    @Test
    @DisplayName("should encode TopLinks request parameters in their rendered contexts")
    @Tag("security")
    void shouldEncodeTopLinksRequestParameters_inHtmlAndJavaScriptContexts() throws Exception {
        String topLinksJsp = readJsp("rx/TopLinks.jsp");

        assertThat(topLinksJsp)
                .contains("<%@ taglib uri=\"carlos\" prefix=\"carlos\" %>")
                .contains("<%@ taglib uri=\"jakarta.tags.functions\" prefix=\"fn\" %>")
                // tableId is normalized to a single id token, then attribute-encoded. The
                // computation lives in a variable so the id attribute holds no literal
                // spaces, which is what CodeQL's malformed-id check reads. fn:replace, not
                // fn:replaceAll: an EL quoted string cannot carry a regex escape like \\s.
                .contains("value=\"${ not empty param.tableId ? fn:replace(param.tableId, ' ', '_') : 'topLink' }\"")
                .doesNotContain("fn:replaceAll(param.tableId")
                .contains("<table id=\"${carlos:forHtmlAttribute(topLinkTableId)}\" role=\"presentation\">")
                .contains("demographic_no=${ carlos:forUriComponent(param.demographicNo) }&appointment=")
                .contains("${carlos:forHtmlContent(param.title)}")
                .contains("${carlos:forHtmlContent(param.patientName)}")
                .contains("${carlos:forHtmlContent(param.sex)}")
                .contains("${carlos:forHtmlContent(param.age)}")
                .contains("${carlos:forHtmlContent(param.phone)}")
                // The URL is HTML-attribute encoded, then passed by this.href without interpolation.
                .contains("href=\"${carlos:forHtmlAttribute(url)}\" onclick=\"popupPage(700,1000,this.href); return false;\"")
                .doesNotContain("id=\"${ not empty param.tableId ? param.tableId : 'topLink' }\"")
                .doesNotContain("demographic_no=${ param.demographicNo }")
                .doesNotContain("<core:out value=\"${ param.title }\"/>")
                .doesNotContain("<core:out value=\"${ param.patientName }\"/>")
                .doesNotContain("${ param.sex }")
                .doesNotContain("${ param.age }")
                .doesNotContain("${ param.phone }")
                .doesNotContain("'${ url }'");
    }

    @Test
    @DisplayName("should encode provider values in lab forwarding rules JSP")
    @Tag("security")
    void shouldEncodeProviderValues_inLabForwardingRulesJsp() throws Exception {
        String jsp = readJsp("admin/labforwardingrules.jsp");

        assertThat(jsp)
                .doesNotContain("<option value=\"<%= prov_no %>\"")
                .doesNotContain("removeProvider('<%= (String) ((ArrayList) frwdProviders.get(i)).get(0) %>'")
                .contains("<option value=\"<carlos:encode value='<%= prov_no %>' context=\"htmlAttribute\"/>\"")
                .contains("<option value=\"<carlos:encode value='<%= prov_no %>' context=\"htmlAttribute\"/>\"><carlos:encode "
                        + "value='<%= (String) ((ArrayList) providers.get(i)).get(1) %>' context=\"html\"/>")
                .contains("<td><carlos:encode value='<%= (String) ((ArrayList) frwdProviders.get(i)).get(1) %>' context=\"html\"/> "
                        + "<carlos:encode value='<%= (String) ((ArrayList) frwdProviders.get(i)).get(2) %>' context=\"html\"/>")
                .contains("removeProvider('<carlos:encode value='<%= (String) ((ArrayList) frwdProviders.get(i)).get(0) %>' "
                        + "context=\"javaScriptAttribute\"/>', '<carlos:encode value='<%= (String) ((ArrayList) frwdProviders.get(i)).get(1) %>' "
                        + "context=\"javaScriptAttribute\"/> <carlos:encode value='<%= (String) ((ArrayList) frwdProviders.get(i)).get(2) %>' "
                        + "context=\"javaScriptAttribute\"/>')");
    }

    @Test
    @DisplayName("should encode decision textarea file content in HTML body context")
    @Tag("security")
    void shouldEncodeDecisionTextareaFileContent_inHtmlBodyContext() throws Exception {
        List<String> decisionTextareaEditors = List.of(
                "decision/antenatal/obarriskedit_99_12.jsp",
                "decision/annualreview/riskedit.jsp",
                "decision/annualreview/checklistedit.jsp");

        for (String jspPath : decisionTextareaEditors) {
            assertThat(readJsp(jspPath))
                    .as(jspPath)
                    .containsPattern(SAFE_ENCODE_IMPORT_PATTERN)
                    .containsPattern(jspPath.contains("/annualreview/")
                            ? "<%= SafeEncode\\.forHtmlContent\\(editorXml\\) %></textarea>"
                            : SAFE_TEXTAREA_RENDER_PATTERN)
                    .doesNotContainPattern(RAW_TEXTAREA_RENDER_PATTERN);
        }
    }

    @Test
    @DisplayName("should make a symlinked antenatal risk override visibly read-only")
    @Tag("security")
    void shouldMakeSymlinkedAntenatalRiskOverride_readOnly() throws Exception {
        String jsp = readJsp("decision/antenatal/obarriskedit_99_12.jsp");

        assertThat(jsp)
                .contains("Files.isSymbolicLink(configuredOverride)")
                .contains("<% if (!readOnlyOverride) { %>")
                .contains("readOnlyOverride ? \" readonly\" : \"\"")
                .contains("configured through a symbolic link and is read-only here")
                .contains("Files.exists(configuredOverride, LinkOption.NOFOLLOW_LINKS)")
                .contains("configured risk-list target is not a readable regular file")
                .contains("configured document directory is unavailable or not writable");
    }

    @Test
    @DisplayName("should encode billing settings custom clinic info textarea in HTML body context")
    @Tag("security")
    void shouldEncodeBillingSettingsCustomClinicInfoTextarea_inHtmlBodyContext() throws Exception {
        String billingSettingsJsp = readJsp("admin/billingSettings.jsp");

        assertThat(billingSettingsJsp)
                .contains("${carlos:forHtmlContent(\"on\" eq dataBean[\"invoice_use_custom_clinic_info\"] ? dataBean[\"invoice_custom_clinic_info\"] : clinicData.label)}")
                .doesNotContain("${\"on\" eq dataBean[\"invoice_use_custom_clinic_info\"] ? dataBean[\"invoice_custom_clinic_info\"] : clinicData.label }");
    }

    @Test
    @DisplayName("should render MOH archive session messages on the MOH files page")
    @Tag("security")
    void shouldRenderMohMessages_onViewMohFilesPage() throws Exception {
        String jsp = readJsp("billing/CA/ON/viewMOHFiles.jsp");

        assertThat(jsp)
                .contains("WebUtils.popErrorAndInfoMessagesAsHtml(session)")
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
                .contains("List<String> msgLines")
                .contains("request.getAttribute(\"MsgsLines\")")
                .contains("<span style=\"color:red; font-weight:bold;\">")
                .contains("<carlos:encode value='<%= safeLine %>' context=\"html\"/>")
                .contains("<carlos:encode value='<%= msgs %>' context=\"html\"/>");
    }

    /**
     * Rx prescribing screens replay clinician-entered and vendor-supplied free text: drug search
     * results, prescription outlines, discontinue reasons, outside-provider names, allergy
     * descriptions/reactions and provider favorite names. Favorite names in particular are accepted
     * from the {@code favoriteName} request parameter and persisted, so an unencoded name is a
     * stored XSS sink on every Rx screen that renders the sidebar.
     *
     * <p>Both sidebar variants are asserted together: {@code SideLinksEditFavorites2.jsp} is
     * included by the write/allergy screens and {@code SideLinksNoEditFavorites*.jsp} by the
     * read-only ones, and they render the identical values.
     */
    @Test
    @DisplayName("should encode Rx prescribing and sidebar fields in HTML and HTML attribute contexts")
    @Tag("security")
    void shouldEncodeRxPrescribingFields_inHtmlAndHtmlAttributeContexts() throws Exception {
        String listDrugsJsp = readJsp("rx/ListDrugs.jsp");
        String chooseDrugJsp = readJsp("rx/ChooseDrug.jsp");
        String selectPharmacyJsp = readJsp("rx/SelectPharmacy2.jsp");

        assertThat(listDrugsJsp)
                .containsPattern(carlosEncodePattern(
                        "RxPrescriptionData\\.getFullOutLine\\(prescriptDrug\\.getSpecial\\(\\)\\)"
                                + "\\.replaceAll\\(\";\", \" \"\\)",
                        "html"))
                .containsPattern(carlosEncodePattern("prescriptDrug\\.getArchivedReason\\(\\)", "html"))
                .containsPattern(carlosEncodePattern("prescriptDrug\\.getOutsideProviderName\\(\\)", "html"))
                .doesNotContainPattern(">\\s*<%=\\s*RxPrescriptionData\\.getFullOutLine\\(")
                .doesNotContainPattern(">\\s*<%=\\s*prescriptDrug\\.getArchivedReason\\(\\)\\s*%>")
                .doesNotContainPattern(">\\s*<%=\\s*prescriptDrug\\.getOutsideProviderName\\(\\)\\s*%>")
                // displayDrugReason() feeds both a title attribute and HTML body, so it must pick the
                // encoder that matches the caller's context and must never append a raw fallback code.
                .contains("sb.append(title ? SafeEncode.forHtmlAttribute(codeDescr) : SafeEncode.forHtml(codeDescr));")
                .contains("sb.append(title ? SafeEncode.forHtmlAttribute(drugReason.getCode())"
                        + " : SafeEncode.forHtml(drugReason.getCode()));")
                .doesNotContain("sb.append(drugReason.getCode());");

        assertThat(chooseDrugJsp)
                .containsPattern(SAFE_ENCODE_IMPORT_PATTERN)
                .contains("out.write(SafeEncode.forHtmlContent(drugSearch.errorMessage));")
                .doesNotContain("out.write(drugSearch.errorMessage);")
                .containsPattern("title=\"" + carlosEncodePattern("t\\.name", "htmlAttribute") + "\"")
                .containsPattern(carlosEncodePattern("getMaxVal\\(t\\.name\\)", "html"))
                .containsPattern("title=\"" + carlosEncodePattern("brandName", "htmlAttribute") + "\"")
                .containsPattern(carlosEncodePattern("brandName", "html"))
                // The AFHC drug-class list renders the same search-result names as the generic and
                // brand lists, so it has to be encoded too.
                .containsPattern(carlosEncodePattern("t\\.name", "html"))
                .doesNotContainPattern("title\\s*=\\s*\"<%=\\s*(?:t\\.name|brandName)\\s*%>\"")
                .doesNotContainPattern(">\\s*<%=\\s*(?:t\\.name|brandName|getMaxVal\\(t\\.name\\))\\s*%>");

        assertThat(selectPharmacyJsp)
                .containsPattern(carlosEncodePattern("surname", "html"))
                .containsPattern(carlosEncodePattern("firstName", "html"))
                .doesNotContainPattern("<%=\\s*surname\\s*%>,\\s*<%=\\s*firstName\\s*%>");

        for (String sidebar : List.of(
                "rx/SideLinksEditFavorites2.jsp",
                "rx/SideLinksNoEditFavorites.jsp",
                "rx/SideLinksNoEditFavorites2.jsp")) {
            String sidebarJsp = readJsp(sidebar);
            assertThat(sidebarJsp)
                    .as(sidebar)
                    .contains("<%@ taglib uri=\"carlos\" prefix=\"carlos\" %>")
                    .containsPattern(carlosEncodePattern("allergies\\[j\\]\\.getDescription\\(\\)", "htmlAttribute"))
                    .containsPattern(carlosEncodePattern("allergies\\[j\\]\\.getReaction\\(\\)", "htmlAttribute"))
                    .containsPattern(carlosEncodePattern(
                            "allergies\\[j\\]\\.getShortDesc\\(13, 8, \"\\.\\.\\.\"\\)", "html"))
                    .doesNotContainPattern(
                            "title\\s*=\\s*\"<%=\\s*allergies\\[j\\]\\.getDescription\\(\\)\\s*%>")
                    // The negative lookbehind keeps these from matching the scriptlet inside a
                    // <carlos:encode value='<%= ... %>'/> wrapper: only a bare sink should fail.
                    .doesNotContainPattern("(?<!value=')<%=\\s*allergies\\[j\\]\\.getShortDesc\\(")
                    .doesNotContainPattern("title\\s*=\\s*\"<%=\\s*favorites\\[j\\]\\.getFavoriteName\\(\\)\\s*%>\"")
                    .doesNotContainPattern("(?<!value=')<%=\\s*favorites\\[j\\]\\.getFavoriteName\\(\\)");
            if (sidebar.equals("rx/SideLinksEditFavorites2.jsp")) {
                assertThat(sidebarJsp)
                        .contains("title=\"<carlos:encode value='<%= favorite.name() %>' context=\"htmlAttribute\"/>\"")
                        .contains("<carlos:encode value='<%= favorite.name() != null && favorite.name().length() > 13 ? favorite.name().substring(0, 10) + \"...\" : favorite.name() %>'/>")
                        .doesNotContain("<%= favorite.name() %></button>");
            } else {
                assertThat(sidebarJsp)
                        .containsPattern(carlosEncodePattern("favorites\\[j\\]\\.getFavoriteName\\(\\)", "htmlAttribute"))
                        .containsPattern(carlosEncodePattern("favorites\\[j\\]\\.getFavoriteName\\(\\)", "html"))
                        .containsPattern(carlosEncodePattern(
                                "favorites\\[j\\]\\.getFavoriteName\\(\\)\\.substring\\(0, 10\\) \\+ \"\\.\\.\\.\"", "html"));
            }
        }
    }

    /**
     * {@code rx/WriteScript.jsp} is the prescribing form. Provider-entered drug metadata reaches
     * HTML body, HTML attribute and URL-query sinks on the same render, and the ODB formulary
     * links nest the DIN inside a JavaScript string inside an {@code onclick} attribute.
     * {@code forUriComponent} percent-encodes everything outside the unreserved set, so a single
     * encode covers all three nesting layers of those links.
     */
    @Test
    @DisplayName("should encode Rx prescribing form values in HTML, attribute and URI contexts")
    @Tag("security")
    void shouldEncodeWriteScriptValues_inHtmlAttributeAndUriContexts() throws Exception {
        String writeScriptJsp = readJsp("rx/WriteScript.jsp");

        assertThat(writeScriptJsp)
                .contains("<%@ taglib uri=\"carlos\" prefix=\"carlos\" %>")
                .containsPattern(carlosEncodePattern("patient\\.getFirstName\\(\\)", "html"))
                .containsPattern(carlosEncodePattern("patient\\.getSurname\\(\\)", "html"))
                .containsPattern(carlosEncodePattern("thisForm\\.getGenericName\\(\\)", "html"))
                .containsPattern(carlosEncodePattern("thisForm\\.getBrandName\\(\\)", "html"))
                .containsPattern(carlosEncodePattern("thisForm\\.getRegionalIdentifier\\(\\)", "htmlAttribute"))
                .containsPattern(carlosEncodePattern("compString", "htmlAttribute"))
                .containsPattern(carlosEncodePattern("spec\\[i\\]", "htmlAttribute"))
                .containsPattern(carlosEncodePattern("spec\\[i\\]", "html"))
                .containsPattern(carlosEncodePattern("freq\\[i\\]\\.getFreqCode\\(\\)", "htmlAttribute"))
                .containsPattern(carlosEncodePattern("freq\\[i\\]\\.getFreqCode\\(\\)", "html"))
                .containsPattern(carlosEncodePattern("allerg\\.getDescription\\(\\)", "html"))
                .containsPattern(carlosEncodePattern("allerg\\.getReaction\\(\\)", "html"))
                .containsPattern(carlosEncodePattern("regionalIdentifier", "uriComponent"))
                // The negative lookbehind is what keeps these assertions from contradicting the
                // positive ones above: the same scriptlet nested inside a
                // <carlos:encode value='<%= ... %>'/> wrapper is preceded by "value='", so only a
                // bare sink can match.
                .doesNotContainPattern("(?<!value=')<%=\\s*spec\\[i\\]\\s*%>")
                .doesNotContainPattern("(?<!value=')<%=\\s*freq\\[i\\]\\.getFreqCode\\(\\)\\s*%>")
                .doesNotContainPattern("(?<!value=')<%=\\s*compString\\s*%>")
                .doesNotContainPattern("(?<!value=')<%=\\s*regionalIdentifier\\s*%>")
                .doesNotContain("for <%= patient.getFirstName() %> <%= patient.getSurname() %>")
                // The field dump used to be an HTML comment, so its scriptlets still executed and
                // wrote raw prescription values into the response body. As a JSP comment nothing
                // inside it is evaluated, which is why the DIN assignment it used to hide has to
                // stay live above it for the ODB links and the Limited Use lookup.
                .contains("<%--\nDemographicNo:")
                .doesNotContain("<!--\nDemographicNo:")
                .contains("        regionalIdentifier = thisForm.getRegionalIdentifier();")
                .doesNotContain("<% regionalIdentifier = thisForm.getRegionalIdentifier(); %>");
    }

    /**
     * {@code rx/ViewScript2.jsp} and {@code rx/InteractionDisplay.jsp} render stored drug names,
     * interaction commentary and the address book straight into the script view. The generic name
     * additionally reaches a JavaScript string inside an {@code href="javascript:..."} attribute.
     */
    @Test
    @DisplayName("should encode Rx script view and interaction values in HTML and JavaScript contexts")
    @Tag("security")
    void shouldEncodeRxScriptViewValues_inHtmlAndJavaScriptContexts() throws Exception {
        String viewScriptJsp = readJsp("rx/ViewScript2.jsp");
        String interactionDisplayJsp = readJsp("rx/InteractionDisplay.jsp");
        String showPreviousPrintsJsp = readJsp("rx/ShowPreviousPrints.jsp");
        String sideLinksJsp = readJsp("rx/SideLinksNoEditFavorites2.jsp");

        assertThat(viewScriptJsp)
                .containsPattern(carlosEncodePattern("rx\\.getGenericName\\(\\)", "javaScriptAttribute"))
                .containsPattern(carlosEncodePattern("rx\\.getGenericName\\(\\)", "html"))
                .containsPattern(carlosEncodePattern("rx\\.getBrandName\\(\\)", "html"))
                .containsPattern(carlosEncodePattern("te", "html"))
                .contains("SafeEncode.forJavaScript(pharmacy.getFax())")
                // No raw-sink assertion for te: the page-size <select> lower down reuses the same
                // local name for hardcoded literals ("A4 page", ...), so a file-wide negative would
                // fail on markup that is not a sink at all.
                .doesNotContain("href=\"javascript:ShowDrugInfo('<%= rx.getGenericName() %>');\"");

        assertThat(interactionDisplayJsp)
                .contains("<%@ taglib uri=\"carlos\" prefix=\"carlos\" %>")
                .containsPattern(carlosEncodePattern("interactions\\[i\\]\\.affectingdrug", "html"))
                .containsPattern(carlosEncodePattern("interactions\\[i\\]\\.affecteddrug", "html"))
                .containsPattern(carlosEncodePattern("interactions\\[i\\]\\.comment", "html"))
                .doesNotContain("<%=interactions[i].comment%>")
                .doesNotContain("<%=interactions[i].affectingdrug%>");

        assertThat(showPreviousPrintsJsp)
                .contains("<%@ taglib uri=\"carlos\" prefix=\"carlos\" %>")
                .containsPattern(carlosEncodePattern("providerName", "html"))
                .containsPattern(carlosEncodePattern("drp", "html"))
                .containsPattern(carlosEncodePattern(
                        "providerDao\\.getProvider\\(originalProviderNo\\)\\.getFormattedName\\(\\)", "html"))
                .doesNotContainPattern("(?<!value=')<%=providerName %>")
                .doesNotContainPattern("(?<!value=')<%=drp%>");

        // The favorite id is an int, so it cannot itself carry markup; it is still encoded so the
        // handler stays safe if the column ever widens to a free-text key.
        assertThat(sideLinksJsp)
                .containsPattern(carlosEncodePattern(
                        "String\\.valueOf\\(favorites\\[j\\]\\.getFavoriteId\\(\\)\\)", "javaScriptAttribute"))
                .doesNotContain("onclick=\"goSD3('<%= favorites[j].getFavoriteId() %>');\"");
    }

    /**
     * The Rx record, drug-profile print and preview pages render stored prescription data, patient
     * demographics and clinic configuration. Two things are pinned here beyond the encoder calls:
     *
     * <ul>
     *   <li>{@code CarlosEncodeTag.setValue} takes a {@code String} and Jasper passes a scripting
     *       expression to the typed setter without EL coercion, so every non-{@code String}
     *       expression has to be converted before it reaches the tag or the page cannot compile.</li>
     *   <li>{@code Preview2.jsp} splits the prescription body on the stash separator {@code ";"}
     *       and encodes each segment on its own. Encoding first and replacing {@code ";"} afterwards
     *       would cut the entity references the encoder emits ({@code &amp;} -> {@code &amp<br />}).</li>
     * </ul>
     */
    @Test
    @DisplayName("should encode Rx record, profile and preview values in HTML and attribute contexts")
    @Tag("security")
    void shouldEncodeRxRecordAndPreviewValues_inHtmlAndAttributeContexts() throws Exception {
        String displayRxRecordJsp = readJsp("rx/DisplayRxRecord.jsp");
        String printDrugProfileJsp = readJsp("rx/PrintDrugProfile2.jsp");
        String previewJsp = readJsp("rx/Preview2.jsp");
        String selectReasonJsp = readJsp("rx/SelectReason.jsp");
        String chooseAllergyJsp = readJsp("rx/ChooseAllergy2.jsp");

        assertThat(displayRxRecordJsp)
                .contains("<%@ taglib uri=\"carlos\" prefix=\"carlos\" %>")
                .contains("SafeEncode.forHtmlContent(drug.getCdsCurrentness() == null")
                .contains("? providerDao.getProviderName(drug.getProviderNo())")
                .contains(": drug.getOutsideProviderName() == null ? \"Unknown source prescriber\" : drug.getOutsideProviderName()) %>")
                .containsPattern(safeEncodePattern("drug\\.getDosageDisplay\\(\\)", "forHtmlContent"))
                .containsPattern(safeEncodePattern("drug\\.getComment\\(\\)", "forHtmlContent"))
                .contains("${carlos:forHtml(pharmacy.name)}")
                .contains("${carlos:forHtml(ProblemCode)}")
                .doesNotContain("${ pharmacy.name }")
                .doesNotContain("${ ProblemCode }")
                // Date, Integer, Boolean and boolean getters converted for the String-typed setter.
                .contains("String.valueOf(drug.getEndDate())")
                .contains("String.valueOf(drug.getRepeat())")
                .contains("Boolean.toString(drug.isNoSubs())")
                .contains("drug.getRefillDuration() != null ? String.valueOf(drug.getRefillDuration()) : \"\"")
                .contains("drug.getRefillQuantity() != null ? String.valueOf(drug.getRefillQuantity()) : \"\"")
                .contains("drug.getShortTerm() != null ? String.valueOf(drug.getShortTerm()) : \"\"");

        assertThat(printDrugProfileJsp)
                .containsPattern(carlosEncodePattern("surname", "html"))
                .containsPattern(carlosEncodePattern("firstName", "html"))
                .contains("${carlos:forHtmlContent(pageScope.profilePatient.hin)}")
                .contains("${carlos:forHtmlContent(pageScope.profilePatient.sex)}")
                .doesNotContain("<%=surname%>, <%=firstName%>")
                .doesNotContain("${patient.hin}")
                // drug.getRxDate() is a java.util.Date.
                .containsPattern(carlosEncodePattern("String\\.valueOf\\(drug\\.getRxDate\\(\\)\\)", "html"));

        assertThat(previewJsp)
                // RxPrescriptionData.fullOutLineToHtml encodes each ';'-separated segment (release #3908).
                .contains("RxPrescriptionData.fullOutLineToHtml(rawOutLine)")
                .contains("<%=fullOutLineHtml%>")
                .doesNotContain("<%=fullOutLine%>")
                .containsPattern(carlosEncodePattern("strRxNoNewLines\\.toString\\(\\)", "htmlAttribute"))
                .containsPattern(carlosEncodePattern("finalPhone", "html"))
                .containsPattern(carlosEncodePattern("finalFax", "html"))
                .containsPattern(carlosEncodePattern("doctorName", "html"))
                .containsPattern(carlosEncodePattern("provider\\.getClinicAddress\\(\\)", "html"))
                .contains("${carlos:forHtml(infirmaryView_programAddress)}")
                .contains("${carlos:forHtmlAttribute(bandNumber)}")
                // RX_FOOTER and FORMS_PROMOTEXT are documented as footer text, not markup.
                .contains("out.write(SafeEncode.forHtml(io.github.carlos_emr.CarlosProperties"
                        + ".getInstance().getProperty(\"RX_FOOTER\")));")
                .contains("SafeEncode.forHtml(io.github.carlos_emr.CarlosProperties"
                        + ".getInstance().getProperty(\"FORMS_PROMOTEXT\"))")
                .doesNotContain("<%= io.github.carlos_emr.CarlosProperties.getInstance()"
                        + ".getProperty(\"FORMS_PROMOTEXT\") %>")
                .doesNotContain("value=\"<%= strRxNoNewLines.toString() %>\"")
                // rx.getPrintDate() is a java.util.Date.
                .contains("String.valueOf(rx.getPrintDate())");

        assertThat(selectReasonJsp)
                .containsPattern(carlosEncodePattern("drugReason\\.getCodingSystem\\(\\)", "html"))
                .containsPattern(carlosEncodePattern("drugReason\\.getCode\\(\\)", "html"))
                .containsPattern(carlosEncodePattern("dx\\.getDxresearchCode\\(\\)", "html"))
                .doesNotContain("<%=request.getAttribute(\"message\") %>")
                .doesNotContain("<%=drugReason.getCodingSystem() %>")
                // request.getAttribute is Object, getDateCoded a Date and getId an Integer.
                .contains("String.valueOf(request.getAttribute(\"message\"))")
                .contains("String.valueOf(drugReason.getDateCoded())")
                .contains("String.valueOf(drugReason.getId())");

        assertThat(chooseAllergyJsp)
                .contains("<%@ taglib uri=\"carlos\" prefix=\"carlos\" %>")
                .contains("${carlos:forHtml(allergy.value.description)}")
                .contains("${carlos:forHtml(allergy.description)}")
                .contains("${carlos:forHtml(drugClass[1])}")
                .doesNotContain("${allergy.value.description}")
                .doesNotContain("${allergy.description}")
                .doesNotContain("${drugClass[1]}");
    }

    /**
     * The write-script screen renders clinician-entered prescription text straight from the
     * database: the pharmacy {@code comment} lands in an HTML attribute, and the discontinue
     * {@code archivedReason} / {@code archivedDate} land inside JavaScript string literals that
     * drive the "continue this drug?" confirmation. Each sink needs the encoder matching its own
     * context, so this pins both the encoded forms and the raw scriptlets they replaced.
     */
    @Test
    @DisplayName("should encode prescribe.jsp stored text in HTML attribute and JavaScript contexts")
    @Tag("security")
    void shouldEncodePrescribeStoredText_inHtmlAttributeAndJavaScriptContexts() throws Exception {
        String prescribeJsp = readJsp("rx/prescribe.jsp");

        assertThat(prescribeJsp)
                .contains("<%@ taglib uri=\"carlos\" prefix=\"carlos\" %>")
                .containsPattern("value\\s*=\\s*\"" + carlosEncodePattern("comment", "htmlAttribute") + "\"")
                .containsPattern("var\\s+archR\\s*=\\s*'"
                        + carlosEncodePattern("archivedReason", "javaScriptBlock") + "'")
                .containsPattern("var\\s+archD\\s*=\\s*'"
                        + carlosEncodePattern("archivedDate", "javaScriptBlock") + "'")
                // The confirmation text reuses the encoded variables rather than re-emitting the
                // stored values, so each value has exactly one sink.
                .contains("(archD ? ' on ' + archD : '') + ' because of ' + archR")
                .doesNotContainPattern("value\\s*=\\s*\"<%=\\s*comment\\s*%>\"")
                // The negative lookbehind keeps these from matching the scriptlet inside a
                // <carlos:encode value='<%= ... %>'/> wrapper: only a bare sink should fail.
                .doesNotContainPattern("(?<!value=')<%=\\s*archivedReason\\s*%>")
                .doesNotContainPattern("(?<!value=')<%=\\s*archivedDate\\s*%>");
    }

    private static String readJsp(String relativePath) throws Exception {
        return Files.readString(JSP_ROOT.resolve(relativePath));
    }

    /** Reads a JSP served directly from the webapp root (outside {@code WEB-INF/jsp}). */
    private static String readWebAsset(String relativePath) throws Exception {
        return Files.readString(WEBAPP_ROOT.resolve(relativePath));
    }

    private static String carlosEncodePattern(String scriptletExpressionPattern, String context) {
        String expression = "\\s*<%=\\s*" + scriptletExpressionPattern + "\\s*%>\\s*";
        String scriptletValue = "value\\s*=\\s*(?:'" + expression + "'|\"" + expression + "\")";
        String contextAttribute = "context\\s*=\\s*(?:'" + context + "'|\"" + context + "\")";
        String explicit = "(?:<carlos:encode\\s+(?:(?:" + scriptletValue + "\\s+" + contextAttribute
                + ")|(?:" + contextAttribute + "\\s+" + scriptletValue + "))\\s*/>)";
        // CarlosEncodeTag defaults to HTML content encoding when context is absent.
        return "html".equals(context)
                ? "(?:" + explicit + "|<carlos:encode\\s+" + scriptletValue + "\\s*/>)"
                : explicit;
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

    private static String safeEncodePattern(String scriptletExpressionPattern, String method) {
        return "<%=\\s*SafeEncode\\."
                + method
                + "\\(\\s*"
                + scriptletExpressionPattern
                + "\\s*\\)\\s*%>";
    }
}
