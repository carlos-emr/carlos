/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.email.action;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Renders parts of {@code emailCompose.jsp} as it stands: what the window shows after a send (the
 * result panel and the script that closes the window) and the note on a proposed password.
 */
@Tag("integration")
@Tag("email")
@DisplayName("Email compose send result")
class EmailComposeSendResultJspIntegrationTest {
    private static final Path COMPOSE = Path.of("src/main/webapp/WEB-INF/jsp/email/emailCompose.jsp");
    private static final Path COMPOSE_JS = Path.of("src/main/webapp/js/email/emailCompose.js");
    private static final String PAGE = "/WEB-INF/jsp/test/emailSendResult.jsp";
    private static final String PASSWORD_PAGE = "/WEB-INF/jsp/test/emailPasswordNote.jsp";
    private static final String HEADER = """
            <%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
            <%@ taglib uri="jakarta.tags.core" prefix="c" %>
            <%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
            <%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
            <%@ taglib uri="carlos" prefix="carlos" %>
            <fmt:setBundle basename="oscarResources"/>
            """;

    @TempDir
    static Path directory;
    private static final String FORM_MESSAGES = "/WEB-INF/jsp/test/emailFormMessages.jsp";
    private static final String CONSENT = "/WEB-INF/jsp/test/emailConsent.jsp";
    private static final String BUTTONS = "/WEB-INF/jsp/test/emailButtons.jsp";
    private static final String ENCRYPTION = "/WEB-INF/jsp/test/emailEncryption.jsp";
    private static JspRenderServer server;
    private static String composeScript;

    @BeforeAll
    static void startServer() throws Exception {
        String source = Files.readString(COMPOSE);
        composeScript = Files.readString(COMPOSE_JS);
        String chartNoteMissingAttr = between(source, "data-chart-note-missing=\"", "data-open-eform=");
        String panel = between(source, "<%-- the confirmation tags. --%>", "</body>");
        String passwordNote = between(source, "<div class=\"error-message\" id=\"emailPDFPasswordError\">", "</c:otherwise>");
        String consent = "<form>" + between(source, "<div class=\"card-footer\">", "</div>");
        server = JspRenderServer.builder(directory)
                .file(FORM_MESSAGES, HEADER + between(source, "<c:if test=\"${requestScope.recipientCheckUnavailable}\">",
                        "<c:if test=\"${ not empty emailLengthViolations }\">"))
                .file(CONSENT, HEADER + consent + "</div></form>")
                .file(PAGE, HEADER + """
                        <fmt:message key="email.compose.msg.windowClosing" var="emailComposeWindowClosing"/>
                        <div id="bodyrow" """ + chartNoteMissingAttr + "><div>" + panel)
                .file(PASSWORD_PAGE, HEADER + "<form><div><div>" + passwordNote + "</form>")
                .file(BUTTONS, HEADER + """
                        <fmt:message key="email.compose.btn.close" var="emailComposeClose"/>
                        <fmt:message key="email.compose.btn.cancel" var="emailComposeCancel"/>
                        <fmt:message key="email.compose.btn.send" var="emailComposeSend"/>
                        <form>""" + between(source, "<div class=\"container mt-4\" id=\"form-control-buttons\">", "</form>") + "</form>")
                .file(ENCRYPTION, HEADER + "<form>" + between(source,
                        "<div class=\"card-body ${ isEmailEncrypted ? '' : 'd-none' }\" id=\"encryptionOptions\">",
                        "<div class=\"card mt-4\">") + "</form>")
                .jsp(PAGE, FORM_MESSAGES, PASSWORD_PAGE, CONSENT, BUTTONS, ENCRYPTION)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static String between(String source, String start, String end) {
        int from = source.indexOf(start);
        int to = source.indexOf(end, from);
        assertThat(from).as(start).isNotNegative();
        assertThat(to).as(end).isGreaterThan(from);
        return source.substring(from, to);
    }

    private static org.jsoup.nodes.Document result(boolean noteMissing) throws Exception {
        EmailLog log = new EmailLog();
        log.setStatus(EmailLog.EmailStatus.SUCCESS);
        log.setToEmail(new String[]{"recipient@example.invalid"});
        log.setChartNoteMissing(noteMissing);
        return server.render(PAGE, request -> {
            request.setAttribute("isEmailSuccessful", true);
            request.setAttribute("emailLog", log);
        }).assertOk().document();
    }

    @Test
    @DisplayName("should say that the note is missing and keep the window open")
    void shouldWarnAndStayOpen_whenTheNoteIsMissing() throws Exception {
        var page = result(true);

        assertThat(page.select("#successMessage").text())
                .isEqualTo("Your email to recipient@example.invalid was accepted by the mail server.");
        assertThat(page.select("#chartNoteMissingMessage[role=alert]").text())
                .contains("could not be added to the patient's chart", "Do not send the email again");
        assertThat(page.select("#windowCloseMessage")).isEmpty();
        assertThat(page.select("#bodyrow").attr("data-chart-note-missing")).isEqualTo("true");
        assertThat(composeScript)
                .contains("if (isSuccessful === 'true' && config.chartNoteMissing !== 'true')")
                .contains("if (document.getElementById('chartNoteMissingMessage'))");
    }

    @Test
    @DisplayName("should ask to check first, and not call the email unsent, when the delivery is unconfirmed")
    void shouldAskToCheckFirst_whenDeliveryIsUnconfirmed() throws Exception {
        EmailLog log = new EmailLog();
        log.setStatus(EmailLog.EmailStatus.UNCONFIRMED);
        log.setToEmail(new String[]{"recipient@example.invalid"});
        log.setErrorMessage("FAKE advice to check first");

        var page = server.render(PAGE, request -> {
            request.setAttribute("isEmailSuccessful", false);
            request.setAttribute("emailLog", log);
        }).assertOk().document();

        assertThat(page.select("#deliveryUnconfirmedMessage[role=alert]").text())
                .contains("recipient@example.invalid", "FAKE advice to check first");
        assertThat(page.body().text()).doesNotContain("NOT sent", "try again");
        assertThat(page.select("#windowCloseMessage")).isEmpty();
    }

    @Test
    @DisplayName("should say above the form why the last send failed")
    void shouldSayWhyAboveTheForm_afterAFailedSend() throws Exception {
        EmailLog log = new EmailLog();
        log.setStatus(EmailLog.EmailStatus.FAILED);
        log.setToEmail(new String[]{"recipient@example.invalid"});
        log.setErrorMessage("FAKE <reason>");

        var page = server.render(FORM_MESSAGES, request -> request.setAttribute("failedEmailLog", log))
                .assertOk().document();

        assertThat(page.select("#emailNotSentMessage[role=alert]").text())
                .contains("recipient@example.invalid", "was NOT sent", "FAKE <reason>");
    }

    @Test
    @DisplayName("should say that a refused email stays unsent until the consent in the chart is changed")
    void shouldNameTheRefusal_beforeAndAfterTrying() throws Exception {
        var opened = server.render(FORM_MESSAGES, request -> request.setAttribute("emailConsentStatus", "Explicit Opt-Out"))
                .assertOk().document().select("#emailConsentRefusedMessage[role=alert]").text();
        assertThat(opened).contains("refused email", "until the consent in the chart is changed").doesNotContain("was not sent");

        var tried = server.render(FORM_MESSAGES, request -> {
            request.setAttribute("emailConsentStatus", "Explicit Opt-Out");
            request.setAttribute("emailConsentRefused", true);
        }).assertOk().document().select("#emailConsentRefusedMessage[role=alert]").text();
        assertThat(tried).contains("was not sent", "refused email", "until the consent in the chart is changed");
    }

    @ParameterizedTest
    @CsvSource({"Explicit Opt-In,Explicit Opt-In", "Implied Opt-In,Implied Opt-In", "Explicit Opt-Out,Explicit Opt-Out", "Unknown,Unknown"})
    @DisplayName("should show the recorded consent beside the addresses, and refuse nothing without a refusal")
    void shouldShowTheRecordedConsent_besideTheAddresses(String status, String shown) throws Exception {
        var footer = server.render(CONSENT, request -> {
            request.setAttribute("emailConsentName", "FAKE consent");
            request.setAttribute("emailConsentStatus", status);
        }).assertOk().document();
        assertThat(footer.select(".card-footer").text()).isEqualTo("FAKE consent: " + shown);
        assertThat(footer.select("input[name=emailConsentStatus]").eachAttr("value")).containsExactly(status);

        assertThat(server.render(FORM_MESSAGES, request -> request.setAttribute("emailConsentStatus", status))
                .assertOk().document().select("#emailConsentRefusedMessage")).hasSize("Explicit Opt-Out".equals(status) ? 1 : 0);
    }

    @Test
    @DisplayName("should say that an attachment of the sent email is left out")
    void shouldSayThatAnAttachmentIsMissing_whenItIsNoLongerThePatients() throws Exception {
        assertThat(server.render(FORM_MESSAGES, request -> request.setAttribute("emailAttachmentsLeftOut", true))
                .assertOk().document().select("#emailAttachmentsLeftOutMessage[role=alert]").text())
                .contains("no longer in this patient's chart", "left out");
    }

    @Test
    @DisplayName("should say nothing above the form before the first send")
    void shouldSayNothingAboveTheForm_beforeTheFirstSend() throws Exception {
        assertThat(server.render(FORM_MESSAGES, _ -> { }).assertOk().document().select("[role=alert]")).isEmpty();
    }

    @Test
    @DisplayName("should confirm the send and close the window when the note was written")
    void shouldConfirmAndClose_whenTheNoteWasWritten() throws Exception {
        var page = result(false);

        assertThat(page.select("#successMessage").text())
                .isEqualTo("Your email to recipient@example.invalid was accepted by the mail server.");
        assertThat(page.select("#chartNoteMissingMessage")).isEmpty();
        assertThat(page.select("#windowCloseMessage")).hasSize(1);
        assertThat(page.select("#bodyrow").attr("data-chart-note-missing")).isEqualTo("false");
        String closeBranch = between(composeScript,
                "if (isSuccessful === 'true' && config.chartNoteMissing !== 'true') {",
                "return;");
        assertThat(closeBranch).contains("window.close()");
    }

    @Test
    @DisplayName("should send along that the password was proposed, so that a refused send can say it again")
    void shouldPostTheProposal_withTheNoteAboutIt() throws Exception {
        var proposed = server.render(PASSWORD_PAGE, request -> request.setAttribute("emailPasswordProposed", true))
                .assertOk().document();
        assertThat(proposed.select("form #emailPDFPasswordProposed").text()).contains("give it to the patient");
        assertThat(proposed.select("form input[type=hidden][name=emailPasswordProposed]").eachAttr("value"))
                .containsExactly("true");

        var chosen = server.render(PASSWORD_PAGE, request -> request.setAttribute("emailPasswordProposed", false))
                .assertOk().document();
        assertThat(chosen.select("#emailPDFPasswordProposed, input[name=emailPasswordProposed]")).isEmpty();
    }

    @Test
    @DisplayName("should show the encrypted message and the password only to those who may write email")
    void shouldSayWhoSeesTheEncryptedPart_whenTheEmailIsOnlyViewed() throws Exception {
        var composed = server.render(ENCRYPTION, request -> {
            request.setAttribute("isEmailEncrypted", true);
            request.setAttribute("encryptedMessageEmail", "FAKE-encrypted message");
            request.setAttribute("emailPDFPassword", "FAKE-own password");
        }).assertOk().document();
        assertThat(composed.select("#encryptedMessage").val()).isEqualTo("FAKE-encrypted message");
        assertThat(composed.select("#emailPDFPassword").val()).isEqualTo("FAKE-own password");
        assertThat(composed.select("#encryptedPartNotShownMessage")).isEmpty();

        var viewed = server.render(ENCRYPTION, request -> {
            request.setAttribute("isEmailEncrypted", true);
            request.setAttribute("emailViewOnly", true);
            request.setAttribute("emailPDFPasswordClue", "FAKE-own clue");
        }).assertOk().document();
        assertThat(viewed.select("#encryptedPartNotShownMessage").text())
                .isEqualTo("This window shows the encrypted message and the password only to users who may write email.");
        assertThat(viewed.select("#encryptedMessage, #emailPDFPassword")).isEmpty();
        assertThat(viewed.select("#emailPDFPasswordClue").val()).isEqualTo("FAKE-own clue");
    }

    @Test
    @DisplayName("should offer Send while composing, and only Close when a sent email is viewed from the chart")
    void shouldOfferOnlyClose_whenTheEmailIsOnlyViewed() throws Exception {
        assertThat(server.render(BUTTONS, _ -> { }).assertOk().document().select("button").eachText())
                .containsExactly("Send", "Cancel");
        assertThat(server.render(BUTTONS, request -> request.setAttribute("emailViewOnly", true))
                .assertOk().document().select("button").eachText()).containsExactly("Close");
    }
}
