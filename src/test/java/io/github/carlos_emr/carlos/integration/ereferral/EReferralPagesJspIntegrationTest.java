/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.ereferral;

import io.github.carlos_emr.carlos.integration.IntegrationPages;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralCorrectionLoader.ChangedValue;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralCorrectionLoader.WaitingCorrection;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralEarlierTexts;
import io.github.carlos_emr.carlos.integration.ereferral.web.EReferralAuditEntryDto;
import io.github.carlos_emr.carlos.integration.ereferral.web.EReferralPatientDto;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Renders the Ontario eReferral pages as Tomcat's Jasper compiles them, with the request
 * attributes their controllers set.
 *
 * @since 2026-12-24
 */
@DisplayName("eReferral pages")
@Tag("integration")
@Tag("ereferral")
class EReferralPagesJspIntegrationTest {

    private static final String QUEUE = "/WEB-INF/jsp/integration/ereferral/workqueue.jsp";
    private static final String DETAIL = "/WEB-INF/jsp/integration/ereferral/detail.jsp";
    private static final String SETTINGS = "/WEB-INF/jsp/integration/ereferral/adminSettings.jsp";
    private static final String AUDIT = "/WEB-INF/jsp/integration/ereferral/auditLog.jsp";
    private static final Path CONSULTATION_LIST = Path.of("src/main/webapp/WEB-INF/jsp/encounter/"
            + "oscarConsultationRequest/ViewConsultationRequests.jsp");

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(QUEUE, DETAIL, SETTINGS, AUDIT).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    @DisplayName("should say that more referrals exist and lead to them, keeping the selection")
    void shouldLinkNextPage_whenMoreReferralsExist() throws Exception {
        Document html = queue(Locale.ENGLISH, request -> {
            request.setAttribute("ereferralRequests", List.of(referral("active")));
            request.setAttribute("ereferralDemographicNo", 1001);
            request.setAttribute("ereferralIncludeClosed", true);
            request.setAttribute("ereferralContinued", true);
            request.setAttribute("ereferralNextAfter", "open_2026-12-01T09:00:30.125_57");
        });

        assertThat(html.text()).contains(text(Locale.ENGLISH, "ereferral.workqueue.more"));
        assertThat(URLDecoder.decode(html.selectFirst("#ereferralNextPage").attr("href"), StandardCharsets.UTF_8))
                .isEqualTo("/carlos/ereferral/viewWorkqueue"
                        + "?demographicNo=1001&includeClosed=true&after=open_2026-12-01T09:00:30.125_57");
        assertThat(html.selectFirst("#ereferralFirstPage").attr("href"))
                .isEqualTo("/carlos/ereferral/viewWorkqueue?demographicNo=1001&includeClosed=true");
        assertThat(html.selectFirst("#ereferralOtherSelection").attr("href"))
                .isEqualTo("/carlos/ereferral/viewWorkqueue?demographicNo=1001");
    }

    @Test
    @DisplayName("should offer the closed referrals and no paging when the open ones fit on the page")
    void shouldOfferClosedReferrals_whenOnlyOpenOnesAreListed() throws Exception {
        Document html = queue(Locale.ENGLISH, request -> {
            request.setAttribute("ereferralRequests", List.of());
            request.setAttribute("ereferralIncludeClosed", false);
            request.setAttribute("ereferralContinued", false);
        });

        assertThat(html.text()).contains(text(Locale.ENGLISH, "ereferral.workqueue.emptyOpen"));
        assertThat(html.selectFirst("#ereferralOtherSelection").attr("href"))
                .isEqualTo("/carlos/ereferral/viewWorkqueue?includeClosed=true");
        assertThat(html.select("#ereferralNextPage, #ereferralFirstPage")).isEmpty();
        assertThat(html.text()).doesNotContain(text(Locale.ENGLISH, "ereferral.workqueue.more"));
    }

    @Test
    @DisplayName("should show each patient's name, date of birth and chart number in the list")
    void shouldShowPatient_inTheList() throws Exception {
        EReferralRequest second = referral("active");
        second.setDemographicNo(1002);
        EReferralRequest unknown = referral("active");
        unknown.setDemographicNo(1003);

        Document html = queue(Locale.ENGLISH, request -> {
            request.setAttribute("ereferralRequests", List.of(referral("active"), second, unknown));
            request.setAttribute("ereferralPatients", Map.of(
                    1001, new EReferralPatientDto("FAKE-O'DOE, JANE <b>", "1980-02-03", "FAKE-77"),
                    1002, new EReferralPatientDto("FAKE-ROE, SAM", "", "")));
        });

        List<String> headings = html.select("thead th").eachText();
        assertThat(headings).startsWith("Patient", "Date of birth", "Chart no.");
        assertThat(cells(html, 0)).startsWith("FAKE-O'DOE, JANE <b>", "1980-02-03", "FAKE-77");
        assertThat(cells(html, 1)).startsWith("FAKE-ROE, SAM", "-", "-");
        assertThat(cells(html, 2)).startsWith("-", "-", "-");
    }

    @Test
    @DisplayName("should make what the specialist reported as easy to see in the list as the status of the request")
    void shouldMarkTheTaskStatus_inTheList() throws Exception {
        EReferralRequest declined = referral("active");
        declined.setTaskStatus("rejected <b>");
        EReferralRequest unanswered = referral("active");
        unanswered.setTaskStatus(null);

        Document html = queue(Locale.ENGLISH,
                request -> request.setAttribute("ereferralRequests", List.of(declined, unanswered)));

        assertThat(html.select("tbody tr:eq(0) .badge").eachText()).containsExactly("active", "rejected <b>");
        assertThat(html.select("tbody tr:eq(1) .badge").eachText()).containsExactly("active");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should name the patient at the top of the details and in the revoke question")
    void shouldNamePatient_onDetailsAndRevokeQuestion(String language) throws Exception {
        Document html = detail(Locale.forLanguageTag(language), referral("active"),
                new EReferralPatientDto("FAKE-O'DOE, JANE {1} \"J\"", "1980-02-03", "FAKE-77"));

        assertThat(html.selectFirst("main h1").nextElementSibling().id()).isEqualTo("ereferralPatient");
        assertThat(html.selectFirst("#ereferralPatient").text())
                .contains("FAKE-O'DOE, JANE {1} \"J\"", "1980-02-03", "FAKE-77");
        assertThat(html.selectFirst("form[data-confirm-action=revoke]").attr("data-confirm-message"))
                .contains("FAKE-O'DOE, JANE {1} \"J\"", "1980-02-03", "FAKE-77")
                .doesNotContain("{0}", "{2}", "???");
    }

    @Test
    @DisplayName("should still name the patient of a revoked referral and ask without a name when there is none")
    void shouldKeepPatient_onRevokedReferral() throws Exception {
        EReferralRequest revoked = referral(EReferralRequest.STATUS_REVOKED);
        revoked.setRevoked(true);

        Document tombstone = detail(Locale.ENGLISH, revoked,
                new EReferralPatientDto("FAKE-ROE, SAM", "1980-02-03", ""));
        Document unknown = detail(Locale.ENGLISH, referral("active"), null);

        assertThat(tombstone.selectFirst("#ereferralPatient").text())
                .isEqualTo("FAKE-ROE, SAM Date of birth: 1980-02-03 Chart no.: -");
        assertThat(unknown.selectFirst("form[data-confirm-action=revoke]").attr("data-confirm-message"))
                .isEqualTo(text(Locale.ENGLISH, "ereferral.confirm.revoke"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should show the present and the proposed values of a waiting change and ask for a decision")
    void shouldAskForDecision_whileCorrectionWaits(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);
        EReferralRequest referral = referral("active");
        referral.setPendingCorrectionAt(LocalDateTime.of(2027, 1, 4, 14, 30, 0, 125_000_000));
        WaitingCorrection correction = new WaitingCorrection("2027-01-04 09:30 EST", null, List.of(
                new ChangedValue("ereferral.correction.otherPatient", null, null, "FAKE-STRANGER, PAT <b>, 1960-06-06"),
                new ChangedValue("ereferral.correction.name", null, "FAKE-DOE, JANE", "FAKE-DOE, JANET <b>"),
                new ChangedValue(null, "FAKE question <b>", null, "FAKE answer"),
                new ChangedValue("ereferral.correction.otherParts", null, null, "ServiceRequest.occurrenceDateTime")));

        Document html = detail(locale, referral, null, Map.of("ereferralCorrection", correction));

        Element card = html.selectFirst("#ereferralCorrection");
        assertThat(card).isNotNull();
        assertThat(card.text()).contains("2027-01-04 09:30 EST").doesNotContain("???", "{0}");
        assertThat(card.select("tbody th").eachText()).containsExactly(
                text(locale, "ereferral.correction.otherPatient"),
                text(locale, "ereferral.correction.name"), "FAKE question <b>",
                text(locale, "ereferral.correction.otherParts"));
        assertThat(card.select("tbody td").eachText()).containsExactly(
                text(locale, "ereferral.correction.noValue"), "FAKE-STRANGER, PAT <b>, 1960-06-06",
                "FAKE-DOE, JANE", "FAKE-DOE, JANET <b>", text(locale, "ereferral.correction.noValue"), "FAKE answer",
                "ServiceRequest.occurrenceDateTime");
        assertThat(card.selectFirst("form").attr("method")).isEqualTo("post");
        assertThat(card.selectFirst("form").attr("action")).isEqualTo("/carlos/ereferral/decideOnCorrection");
        assertThat(card.selectFirst("input[name=correctionReceived]").val()).isEqualTo("2027-01-04T14:30:00.125");
        assertThat(card.selectFirst("input[name=contentApplied]").val()).as("not known for an older referral").isEmpty();
        assertThat(card.select("button[name=decision]").eachAttr("value")).containsExactly("accept", "keep");
        assertThat(card.select("#ereferralCorrectionNewer")).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should warn that a waiting change is older than the present values")
    void shouldWarn_whenPresentValuesAreNewerThanTheChange(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);
        EReferralRequest referral = referral("active");
        referral.setPendingCorrectionAt(LocalDateTime.of(2027, 1, 4, 14, 30));
        referral.setContentAppliedAt(LocalDateTime.of(2027, 1, 4, 15, 30, 0, 125_000_000));
        WaitingCorrection correction = new WaitingCorrection("2027-01-04 09:30 EST", "2027-01-04 10:30 EST", List.of(
                new ChangedValue("ereferral.detail.priority", null, "urgent", "routine")));

        Element card = detail(locale, referral, null, Map.of("ereferralCorrection", correction))
                .selectFirst("#ereferralCorrection");

        assertThat(card.selectFirst("#ereferralCorrectionNewer").text())
                .contains("2027-01-04 10:30 EST").doesNotContain("???", "{0}", "''");
        assertThat(card.selectFirst("input[name=contentApplied]").val()).isEqualTo("2027-01-04T15:30:00.125");
    }

    @Test
    @DisplayName("should ask for no decision when no change waits")
    void shouldOfferNoDecision_withoutWaitingCorrection() throws Exception {
        Document html = detail(Locale.ENGLISH, referral("active"), null);

        assertThat(html.select("#ereferralCorrection, form[action$=/reconcileCorrection]")).isEmpty();
    }

    @Test
    @DisplayName("should mark the referrals whose change waits for a decision in the list")
    void shouldMarkWaitingCorrection_inTheList() throws Exception {
        EReferralRequest waiting = referral("active");
        waiting.setPendingCorrectionAt(LocalDateTime.of(2027, 1, 4, 14, 30));

        Document html = queue(Locale.ENGLISH, request ->
                request.setAttribute("ereferralRequests", List.of(waiting, referral("active"))));

        String mark = text(Locale.ENGLISH, "ereferral.badge.correctionWaiting");
        assertThat(html.select("tbody tr").get(0).text()).contains("active", mark);
        assertThat(html.select("tbody tr").get(1).text()).doesNotContain(mark);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should show what an amended message said before")
    void shouldShowEarlierText_ofAmendedMessage(String language) throws Exception {
        EReferralCommunication message = new EReferralCommunication();
        message.setFhirCommunicationId("fake-comm-1");
        message.setSenderRole("PROVIDER");
        message.setMessageText("FAKE new text");
        EReferralEarlierTexts.Entry earlier =
                new EReferralEarlierTexts.Entry("FAKE old text <b>", "2027-01-04T14:30:00Z");

        Document html = detail(Locale.forLanguageTag(language), referral("active"), null, Map.of(
                "ereferralCommunications", List.of(message),
                "ereferralEarlierTexts", Map.of("fake-comm-1", List.of(earlier))));

        assertThat(html.select(".card-body p").eachText()).hasSize(2).first().isEqualTo("FAKE new text");
        assertThat(html.select(".card-body p").last().text())
                .contains(earlier.when()).endsWith(" FAKE old text <b>").doesNotContain("???", "{0}");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should say before and after a message is typed that it stays in CARLOS")
    void shouldSayMessageStaysInCarlos_whenNothingIsDelivered(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);

        Document html = thread(locale, false);

        assertThat(html.selectFirst("#ereferralNotDelivered").text())
                .isEqualTo(text(locale, "ereferral.message.notDelivered")).contains("CARLOS");
        assertThat(html.selectFirst("#ereferralMessageText").attr("aria-describedby"))
                .isEqualTo("ereferralNotDelivered");
        assertThat(html.selectFirst("form[action$=/ereferral/sendMessage] button").text())
                .isEqualTo(text(locale, "ereferral.btn.saveMessage")).contains("CARLOS");
        assertThat(html.selectFirst(".card .badge").text()).contains("CARLOS");
    }

    @Test
    @DisplayName("should offer to send the message when CARLOS delivers it")
    void shouldOfferToSend_whenMessagesAreDelivered() throws Exception {
        Document html = thread(Locale.ENGLISH, true);

        assertThat(html.selectFirst("#ereferralNotDelivered")).isNull();
        assertThat(html.selectFirst("form[action$=/ereferral/sendMessage] button").text()).isEqualTo("Send Message");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should say on the settings page where new eReferrals and eConsults are made")
    void shouldSayWhereReferralsAreCreated_onSettingsPage(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);

        Document html = settings(locale);

        assertThat(html.selectFirst("#ereferralHowCreated").text())
                .isEqualTo(text(locale, "ereferral.admin.note.howCreated"))
                .contains("Ocean", "cme_js=ocean", "carlos.properties", "OTNhub", "eChart");
    }

    @Test
    @DisplayName("should offer only switches that have an effect on the settings page")
    void shouldOfferSwitches_onlyForWorkingFeatures() throws Exception {
        assertThat(settings(Locale.ENGLISH).select("form[action$=/saveSettings] input[type=checkbox]").eachAttr("name"))
                .containsExactly("enabled", "directMessagingEnabled", "contextualLaunchEnabled");
    }

    @Test
    @DisplayName("should say in the guide where they are made and which settings OTNhub needs")
    void shouldSayWhereReferralsAreCreated_inTheGuide() throws Exception {
        String guide = Files.readString(Path.of("docs/ereferral-workqueue.md")).replaceAll("\\s+", " ");

        assertThat(guide.substring(guide.indexOf("## Where referrals are created"),
                        guide.indexOf("## What the workqueue shows")))
                .contains("cme_js=ocean", "**eConsult** box in the patient's eChart", "ONE ID")
                .contains(settingNames("ereferral.admin.flag.enabled", "ereferral.admin.flag.contextualLaunchEnabled",
                        "ereferral.admin.label.otnhubLaunchUrl", "ereferral.admin.label.allowedOrigins",
                        "chartspace.header.legacyChart"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should say on the settings page how long a partner can report back")
    void shouldStatePartnerReportingLimit_onSettingsPage(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);
        SmartPlatformConfig defaults = new SmartPlatformConfig();
        String hours = String.valueOf(defaults.getRefreshTokenTtlSeconds() / 3600);
        String minutes = String.valueOf(defaults.getAccessTokenTtlSeconds() / 60);

        Document html = settings(locale);

        assertThat(html.selectFirst("#ereferralPartnerAccess")).isNotNull();
        assertThat(html.selectFirst("#ereferralPartnerAccess").text())
                .isEqualTo(text(locale, "ereferral.admin.note.partnerAccess"))
                .containsSubsequence(hours, "24", "ONE ID", minutes, "60");
    }

    @Test
    @DisplayName("should state the same limit in the guide")
    void shouldStatePartnerReportingLimit_inTheGuide() throws Exception {
        String guide = Files.readString(Path.of("docs/ereferral-workqueue.md")).replaceAll("\\s+", " ");

        assertThat(guide).contains("## How long a partner can report back",
                "8 hours by default, never more than 24 hours",
                "15 minutes by default, never more than 60 minutes",
                "the referral stays as it was");
        assertThat(guide.substring(guide.indexOf("If an answer is overdue")))
                .contains("CARLOS can open only one partner application")
                .contains(settingNames("ereferral.admin.label.otnhubLaunchUrl"));
    }

    @Test
    @DisplayName("should lead from the consultation list to the queue on an Ontario install")
    void shouldLinkQueue_fromConsultationList() throws Exception {
        String assembler = Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/"
                        + "CarlosConsultationListViewModelAssembler.java"));
        String page = Files.readString(CONSULTATION_LIST);

        assertThat(assembler)
                .contains("CarlosProperties.getInstance().isOntarioBillingRegion()")
                .contains("contextPath + \"/ereferral/viewWorkqueue\"");
        int ontario = page.indexOf("<c:if test=\"${page.ontarioBillingRegion}\">");
        int link = page.indexOf("href=\"${carlos:forHtmlAttribute(page.ereferralWorkqueueUrl)}\"");
        assertThat(ontario).isPositive();
        assertThat(link).isGreaterThan(ontario);
        assertThat(page.substring(ontario, link)).doesNotContain("</c:if>");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should tell the clinician that the partner does not know of the revocation, only when that is so")
    void shouldSayPartnerWasNotTold_onRevokedReferral(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);
        EReferralRequest revoked = referral(EReferralRequest.STATUS_REVOKED);
        revoked.setRevoked(true);

        Document notTold = detail(locale, revoked, null, Map.of("ereferralPartnerNotTold", true));
        Document told = detail(locale, revoked, null, Map.of("ereferralPartnerNotTold", false));

        assertThat(notTold.selectFirst("#ereferralPartnerNotTold[role=alert]").text())
                .isEqualTo(text(locale, "ereferral.detail.partnerNotTold")).contains("CARLOS");
        assertThat(told.selectFirst("#ereferralPartnerNotTold")).isNull();
        assertThat(told.text()).contains(text(locale, "ereferral.detail.revokedNotice"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should let the administrator see which referral and partner a waiting notice is for, and why it waits")
    void shouldExplainWaitingNotices_onSettingsPage(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);
        List<EReferralMessageLog> waiting = List.of(
                waiting("DIRECT_MESSAGING_DISABLED", "https://partner.example.test/fhir?a=<b>"),
                waiting("PARTNER_ENDPOINT_UNCONFIGURED", ""), waiting("PARTNER_ADDRESS_CHANGED", ""),
                waiting("PARTNER_ADDRESS_UNKNOWN", ""), waiting("HTTP_422", ""));

        Document html = settings(locale, waiting, "");

        assertThat(cells(html, 0)).startsWith("FAKE-mh", "revoke-service-request", "FAKE-sr-1",
                "https://partner.example.test/fhir?a=<b>");
        assertThat(html.select("tbody td:nth-child(5)").eachText()).containsExactly(
                text(locale, "ereferral.admin.deadLetter.reason.messagingOff"),
                text(locale, "ereferral.admin.deadLetter.reason.noAddress"),
                text(locale, "ereferral.admin.deadLetter.reason.addressChanged"),
                text(locale, "ereferral.admin.deadLetter.reason.addressUnknown"), "HTTP_422");
        assertThat(html.selectFirst("#ereferralNotRequeued")).isNull();
        assertThat(settings(locale, waiting, "0").selectFirst("#ereferralNotRequeued").text())
                .isEqualTo(text(locale, "ereferral.admin.deadLetter.notRequeued"));
        assertThat(settings(locale, waiting, "1").selectFirst("#ereferralNotRequeued")).isNull();
    }

    private static EReferralMessageLog waiting(String reason, String partner) {
        EReferralMessageLog message = new EReferralMessageLog();
        message.setId(1L);
        message.setMessageHeaderId("FAKE-mh");
        message.setEventCode("revoke-service-request");
        message.setServiceRequestRef("FAKE-sr-1");
        message.setPartnerAddress(partner);
        message.setErrorCategory(reason);
        return message;
    }

    private static Document queue(Locale locale, JspRenderServer.RequestSetup setup) throws Exception {
        return render(QUEUE, locale, setup);
    }

    private static Document detail(Locale locale, EReferralRequest referral, EReferralPatientDto patient)
            throws Exception {
        return detail(locale, referral, patient, Map.of());
    }

    private static Document detail(
            Locale locale, EReferralRequest referral, EReferralPatientDto patient, Map<String, Object> others)
            throws Exception {
        return render(DETAIL, locale, request -> {
            request.setAttribute("ereferralRequest", referral);
            request.setAttribute("ereferralPatient", patient);
            request.setAttribute("ereferralCommunications", List.of());
            request.setAttribute("ereferralCanWrite", true);
            others.forEach(request::setAttribute);
        });
    }

    private static Document thread(Locale locale, boolean delivered) throws Exception {
        EReferralCommunication message = new EReferralCommunication();
        message.setFhirCommunicationId("FAKE-comm-1");
        message.setSenderRole("REQUESTER");
        message.setMessageText("FAKE question");
        return render(DETAIL, locale, request -> {
            request.setAttribute("ereferralRequest", referral("active"));
            request.setAttribute("ereferralCommunications", List.of(message));
            request.setAttribute("ereferralDeliveryStates", Map.of("FAKE-comm-1", "ereferral.delivery.notSent"));
            request.setAttribute("ereferralCanSend", true);
            request.setAttribute("ereferralMessagesDelivered", delivered);
            request.setAttribute("ereferralCanWrite", true);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should list who read which patient's record and lead to older entries")
    void shouldListAuditEntries_withTheirPages(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);

        Document html = render(AUDIT, locale, request -> {
            request.setAttribute("auditEntries", List.of(
                    new EReferralAuditEntryDto("2026-12-24 07:05:09", "FAKE-<Doe>, Ada (999998)", 1001, "FAKE-client",
                            "FHIR_READ:Patient", "DENIED", "ACCESS_DENIED", "FAKE-corr"),
                    new EReferralAuditEntryDto("2026-12-24 07:05:08", null, null, null,
                            "SMART_CLIENT_REGISTER", "SUCCESS", null, "FAKE-corr-2")));
            request.setAttribute("auditDemographicNo", "1001");
            request.setAttribute("auditContinued", true);
            request.setAttribute("auditNextAfter", 57L);
        });

        assertThat(cells(html, 0)).containsExactly("2026-12-24 07:05:09", "FAKE-<Doe>, Ada (999998)", "1001",
                "FAKE-client", "FHIR_READ:Patient", "DENIED", "ACCESS_DENIED", "FAKE-corr");
        assertThat(html.select("tbody tr").get(1).select("td")).extracting(Element::text).containsExactly(
                "2026-12-24 07:05:08", "", "", "", "SMART_CLIENT_REGISTER", "SUCCESS", "", "FAKE-corr-2");
        assertThat(html.select("thead th").eachText()).startsWith(text(locale, "ereferral.admin.audit.col.time")).hasSize(8);
        assertThat(html.selectFirst("form[method=get] input[name=demographicNo]").val()).isEqualTo("1001");
        assertThat(html.selectFirst("#auditNextPage").attr("href"))
                .isEqualTo("/carlos/admin/ereferral/viewAuditLog?demographicNo=1001&after=57");
        assertThat(html.selectFirst("#auditFirstPage").attr("href"))
                .isEqualTo("/carlos/admin/ereferral/viewAuditLog?demographicNo=1001");
        assertThat(html.selectFirst("#auditClear").attr("href")).isEqualTo("/carlos/admin/ereferral/viewAuditLog");
        assertThat(html.text()).doesNotContain("???");
    }

    @Test
    @DisplayName("should say that nothing was found, or that the patient number cannot be read")
    void shouldTellNothingFound_fromAWrongPatientNumber() throws Exception {
        Document nothing = render(AUDIT, Locale.ENGLISH, request -> request.setAttribute("auditEntries", List.of()));
        Document wrong = render(AUDIT, Locale.ENGLISH, request -> {
            request.setAttribute("auditEntries", List.of());
            request.setAttribute("auditDemographicNo", "\"><b>FAKE");
            request.setAttribute("auditFilterInvalid", true);
        });

        assertThat(nothing.text()).contains(text(Locale.ENGLISH, "ereferral.admin.audit.empty"));
        assertThat(nothing.select("#auditEntries, #auditFilterError, #auditNextPage, #auditFirstPage")).isEmpty();
        assertThat(wrong.selectFirst("#auditFilterError").text())
                .isEqualTo(text(Locale.ENGLISH, "ereferral.admin.audit.error.patient"));
        assertThat(wrong.text()).doesNotContain(text(Locale.ENGLISH, "ereferral.admin.audit.empty"));
        assertThat(wrong.selectFirst("#auditDemographicNo").val()).isEqualTo("\"><b>FAKE");
        assertThat(wrong.select("b")).isEmpty();
    }

    private static List<String> cells(Document html, int row) {
        return html.select("tbody tr").get(row).select("td").eachText();
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should say that the settings were saved or the message was queued again")
    void shouldShowOutcome_afterSettingsButton(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);

        assertThat(settings(locale, null).select("#ereferralSettingsOutcome")).isEmpty();
        for (String outcome : List.of("ereferral.admin.done.saved", "ereferral.admin.done.requeued")) {
            assertThat(settings(locale, outcome).select("#ereferralSettingsOutcome.alert-success[role=status]").text())
                    .isEqualTo(ResourceBundle.getBundle("oscarResources", locale).getString(outcome));
        }
    }

    private static Document settings(Locale locale) throws Exception {
        return settings(locale, List.of(), "", null);
    }

    private static Document settings(Locale locale, String outcome) throws Exception {
        return settings(locale, List.of(), "", outcome);
    }

    private static Document settings(Locale locale, List<EReferralMessageLog> deadLetters, String requeued)
            throws Exception {
        return settings(locale, deadLetters, requeued, null);
    }

    private static Document settings(Locale locale, List<EReferralMessageLog> deadLetters, String requeued,
            String outcome) throws Exception {
        return server.request(SETTINGS).parameter("requeued", requeued).render(request -> {
            request.setAttribute("ereferralLocale", locale);
            request.setAttribute("ereferralConfig", new EReferralConfig());
            request.setAttribute("deadLetterMessages", deadLetters);
            request.setAttribute("ereferralSettingsOutcome", outcome);
        }).assertOk().document();
    }

    private static Document render(String jsp, Locale locale, JspRenderServer.RequestSetup setup) throws Exception {
        return server.render(jsp, (HttpServletRequest request) -> {
            request.setAttribute("ereferralLocale", locale);
            setup.prepare(request);
        }).assertOk().document();
    }

    private static EReferralRequest referral(String status) {
        EReferralRequest referral = new EReferralRequest();
        referral.setFhirServiceRequestId("FAKE-sr-1");
        referral.setDemographicNo(1001);
        referral.setStatus(status);
        referral.setTaskStatus("received");
        return referral;
    }

    /** The names as the English pages show them, in the bold type the guide gives to settings and links. */
    private static String[] settingNames(String... keys) {
        return Arrays.stream(keys).map(key -> "**" + text(Locale.ENGLISH, key) + "**").toArray(String[]::new);
    }

    private static String text(Locale locale, String key) {
        return ResourceBundle.getBundle("oscarResources", locale).getString(key);
    }
}
