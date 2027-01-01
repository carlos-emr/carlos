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
package io.github.carlos_emr.carlos.messenger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards the messenger attachment-preview JSP migration so merges do not
 * regress the routes behind a controller or accidentally keep conflict markers
 * in the checked-in JSPs.
 */
@DisplayName("Messenger JSP route migration tests")
@Tag("unit")
@Tag("fast")
@Tag("messenger")
class MessengerJspRouteMigrationTest {

    private static final Path ATTACHMENT_FRAMESET =
            Path.of("src/main/webapp/WEB-INF/jsp/messenger/attachmentFrameset.jsp");
    private static final Path GENERATE_PREVIEW =
            Path.of("src/main/webapp/WEB-INF/jsp/messenger/generatePreviewPDF.jsp");
    private static final Path GENERATE_PREVIEW_JS =
            Path.of("src/main/webapp/js/messenger/generatePreviewPdf.js");
    private static final Path PREVIEW_ASSEMBLER =
            Path.of("src/main/java/io/github/carlos_emr/carlos/messenger/pageUtil/PreviewPdfViewModelAssembler.java");
    private static final Path SELF_CLOSE_AND_REFRESH_OPENER =
            Path.of("src/main/webapp/WEB-INF/jsp/messenger/selfCloseAndRefreshOpener.jsp");
    private static final Path SELF_CLOSE_JS =
            Path.of("src/main/webapp/js/messenger/selfCloseAndRefreshOpener.js");
    private static final Path MESSENGER_SCHEDULE_NAV =
            Path.of("src/main/webapp/WEB-INF/jsp/messenger/messengerScheduleNav.jspf");
    private static final Path MESSENGER_SCHEDULE_NAV_SERVICE =
            Path.of("src/main/java/io/github/carlos_emr/carlos/messenger/pageUtil/MessengerScheduleNavService.java");
    private static final Path LEGACY_ADJUST_ATTACHMENTS =
            Path.of("src/main/webapp/messenger/AdjustAttachments.jsp");
    private static final List<Path> MESSENGER_EXIT_PAGES = List.of(
            Path.of("src/main/webapp/WEB-INF/jsp/messenger/DisplayMessages.jsp"),
            Path.of("src/main/webapp/WEB-INF/jsp/messenger/CreateMessage.jsp"),
            Path.of("src/main/webapp/WEB-INF/jsp/messenger/ViewMessage.jsp"),
            Path.of("src/main/webapp/WEB-INF/jsp/messenger/SentMessage.jsp"));

    @Test
    @DisplayName("attachment frameset should target the address of PreviewPDF, which checks the right")
    void attachmentFramesetShouldTargetPreviewAddress() throws Exception {
        String jsp = Files.readString(ATTACHMENT_FRAMESET);

        assertThat(jsp)
                .doesNotContain("<<<<<<<", "=======", ">>>>>>>")
                .contains("/messenger/PreviewPDF?demographic_no=")
                .doesNotContain("generatePreviewPDF.jsp?demographic_no=");
    }

    @Test
    @DisplayName("generate preview JSP should post item keys to Doc2PDF and never captured page HTML")
    void shouldPostItemKeysNotHtml_forGeneratePreviewJsp() throws Exception {
        String jsp = Files.readString(GENERATE_PREVIEW);
        String js = Files.readString(GENERATE_PREVIEW_JS);
        String assembler = Files.readString(PREVIEW_ASSEMBLER);

        assertThat(jsp)
                .doesNotContain("<<<<<<<", "=======", ">>>>>>>")
                .contains("<carlos:scriptPolicy/>")
                .contains("<form id=\"attachForm\" action=\"${pageContext.request.contextPath}/messenger/Doc2PDF\" method=\"post\" data-on-submit=\"messenger.preventSubmit\">")
                .contains("name=\"item\" value=\"demographic\"")
                .contains("name=\"item\" value=\"encounter\"")
                .contains("name=\"item\" value=\"currentEncounter\"")
                .contains("name=\"item\" value=\"prescriptions\"")
                .contains("name=\"previewItem\"")
                .contains("<c:if test=\"${page.canDemographic}\">")
                .contains("<c:if test=\"${page.canCurrentEncounter}\">")
                .contains("<c:if test=\"${page.hasEncounter}\">")
                .contains("<c:if test=\"${page.canPrescriptions}\">")
                .contains("errorPage=\"/WEB-INF/jsp/error/errorpage.jsp\"")
                .doesNotContain("srcText")
                .doesNotContain("srcFrame.document")
                .doesNotContain("uriArray")
                .doesNotContain("titleArray")
                .doesNotContain("/messenger/Doc2PDF.do")
                .doesNotContain("/securityError.jsp?type=_msg")
                .doesNotContain("setAttribute(\"EctSessionBean\"")
                .doesNotContain("new EctSessionBean()");
        assertThat(js)
                .contains("form.action = settings.previewUrl;")
                .contains("form.action = settings.attachUrl;");
        assertThat(assembler)
                .contains("MsgPdfAttachmentResolver.Item.CURRENT_ENCOUNTER, demographicNo")
                .contains("MsgPdfAttachmentResolver.canReadItem(")
                .contains("isAllowedAccessToPatientRecord(user, demographicNo)")
                .contains("new MsgPdfAttachmentResolver(eChartDao).resolve(")
                .contains("ctx + \"/messenger/PreviewChartItem\"")
                .contains("ctx + \"/messenger/Doc2PDF\"");
    }

    @Test
    @DisplayName("attachment frameset should have no hidden source frame to capture pages into")
    void shouldHaveNoSourceFrame_inAttachmentFrameset() throws Exception {
        String jsp = Files.readString(ATTACHMENT_FRAMESET);

        assertThat(jsp)
                .contains("<iframe name=\"main\"")
                .doesNotContain("<frameset")
                .doesNotContain("name=\"srcFrame\"");
    }

    @Test
    @DisplayName("attachment frameset should encode the locale lang attribute")
    void attachmentFramesetShouldEncodeLocaleLangAttribute() throws Exception {
        String jsp = Files.readString(ATTACHMENT_FRAMESET);

        assertThat(jsp)
                .contains("<%@ taglib uri=\"carlos\" prefix=\"carlos\" %>")
                .contains("<html lang=\"${carlos:forHtmlAttribute(pageContext.request.locale.language)}\">")
                .doesNotContain("<%@ taglib uri=\"owasp.encoder.jakarta\" prefix=\"e\" %>")
                .doesNotContain("<html lang=\"${pageContext.request.locale.language}\">");
    }

    @Test
    @DisplayName("generate preview JSP should localize its labels and encode the locale lang attribute")
    void shouldLocalizeLabels_inGeneratePreviewJsp() throws Exception {
        String jsp = Files.readString(GENERATE_PREVIEW);

        assertThat(jsp)
                .contains("<fmt:message key=\"messenger.generatePreviewPDF.information\" var=\"informationLabel\"/>")
                .contains("<fmt:message key=\"messenger.generatePreviewPDF.currentEncounter\" var=\"currentEncounterTitle\"/>")
                .contains("<fmt:message key=\"messenger.generatePreviewPDF.secEncounters\"/>")
                .contains("<html lang=\"${carlos:forHtmlAttribute(page.language)}\">")
                .doesNotContain("<%@ taglib uri=\"owasp.encoder.jakarta\" prefix=\"e\" %>")
                .doesNotContain("pageContext.request.locale.language");
        assertThat(jsp.indexOf("<fmt:setLocale value=\"${page.locale}\"/>"))
                .as("the negotiated locale is set before the bundle")
                .isGreaterThan(0)
                .isLessThan(jsp.indexOf("<fmt:setBundle basename=\"oscarResources\"/>"));
    }

    @Test
    @DisplayName("preview PDF assembler should look the patient up only when the demographic item is offered")
    void shouldGateDemographicLookup_onDemographicItem() throws Exception {
        String assembler = Files.readString(PREVIEW_ASSEMBLER);

        assertThat(assembler).containsOnlyOnce("getDemographic(user, canonicalNo)");
        int gate = assembler.indexOf("if (canDemographic) {");
        assertThat(gate).as("the gate follows the privilege check")
                .isGreaterThan(assembler.indexOf("boolean canDemographic ="));
        int blockEnd = assembler.indexOf("\n        }\n", gate);
        assertThat(blockEnd).as("the demographic gate is closed").isGreaterThan(gate);
        assertThat(assembler.substring(gate, blockEnd))
                .as("the lookup sits inside the demographic item's gate")
                .contains("getDemographic(user, canonicalNo)");
    }

    @Test
    @DisplayName("self-close helper should always close the popup in finally")
    void selfCloseHelperShouldAlwaysClosePopup() throws Exception {
        String jsp = Files.readString(SELF_CLOSE_AND_REFRESH_OPENER);
        String js = Files.readString(SELF_CLOSE_JS);

        assertThat(jsp)
                .contains("<carlos:scriptPolicy/>")
                .contains("<carlos:script src=\"/js/messenger/selfCloseAndRefreshOpener.js\" defer=\"defer\"/>");
        assertThat(js)
                .contains("try {")
                .contains("} catch {")
                .contains("} finally {")
                .contains("!popupOpener.closed")
                .contains("(window.top || window).close();");
    }

    @Test
    @DisplayName("messenger exit controls should be hidden only in same-tab schedule navigation")
    void shouldHideExitControls_whenSameTabScheduleNavigation() throws Exception {
        String helper = Files.readString(MESSENGER_SCHEDULE_NAV);
        String service = Files.readString(MESSENGER_SCHEDULE_NAV_SERVICE);

        assertThat(helper)
                .contains("page.scheduleNav.showScheduleNav")
                .contains("/WEB-INF/jsp/provider/mainMenu.jsp");
        assertThat(service)
                .contains("UserProperty.resolveScheduleNavigationMode")
                .contains("UserProperty.SCHEDULE_NAVIGATION_MODE_FOCUSED")
                .contains("boolean showExitButton = !UserProperty.SCHEDULE_NAVIGATION_MODE_FOCUSED.equals(mode);")
                .doesNotContain("UserProperty.SCHEDULE_NAVIGATION_MODE_TAB.equals(");

        for (Path page : MESSENGER_EXIT_PAGES) {
            String jsp = Files.readString(page);

            assertThat(jsp)
                    .contains("<carlos:scriptPolicy/>")
                    .contains("<%@ include file=\"messengerScheduleNav.jspf\" %>")
                    .contains("page.scheduleNav.showExitButton")
                    .contains("data-on-click=\"messenger.exit\"");
        }
    }

    @Test
    @DisplayName("legacy AdjustAttachments JSP should stay removed")
    void legacyAdjustAttachmentsJspShouldStayRemoved() {
        assertThat(LEGACY_ADJUST_ATTACHMENTS)
                .doesNotExist();
    }
}
