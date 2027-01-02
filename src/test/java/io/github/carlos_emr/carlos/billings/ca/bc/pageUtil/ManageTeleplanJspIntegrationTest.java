/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.test.web.FieldNames;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Renders Manage Teleplan for accounts that hold different billing rights and superuser flags. */
@DisplayName("Manage Teleplan page")
@Tag("integration")
@Tag("billing")
class ManageTeleplanJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/billing/CA/BC/teleplan/ManageTeleplan.jsp";
    private static final String ADDRESS = "/carlos/billing/CA/BC/ManageTeleplan";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    /** The server refuses Get Remittance without the billing administration right, so the page does not offer it. */
    @Test
    void shouldNotOfferGetRemittance_whenTheAccountOnlyHoldsTheBillingRight() throws Exception {
        assertThat(formsOffered(render(true, true, true, false, null)))
                .contains("FetchBillingCodes", "UpdateExplanatoryCodes", "UpdateDiagnosticCodes")
                .doesNotContain("FetchRemittance");
    }

    @Test
    void shouldOfferEveryForm_forTheBillingAdministrationRightAlone() throws Exception {
        assertThat(formsOffered(render(true, true, true, true, null))).containsExactlyInAnyOrder(
                "SetSequenceNumber", "SetUserNameAndPassword", "FetchSequenceNumber", "FetchBillingCodes",
                "UpdateExplanatoryCodes", "UpdateDiagnosticCodes", "ChangePassword", "SetPassword", "FetchRemittance");
    }

    /** The others are refused, so the page does not show them to anybody else. */
    @Test
    void shouldOfferTheLogOnAndTheSequence_onlyToTheBillingSuperuser() throws Exception {
        assertThat(formsOffered(render(true, true, false, true, null))).containsExactlyInAnyOrder(
                "FetchBillingCodes", "UpdateExplanatoryCodes", "UpdateDiagnosticCodes", "FetchRemittance");
    }

    /** The browser does not send a user name or password form with an empty box. */
    @Test
    void shouldRequireTheUserNameAndPasswords_inEachFormThatSavesThem() throws Exception {
        Document page = render(true, true, true, false, null);

        assertThat(fields(page, "SetUserNameAndPassword", "[required]")).containsExactly("user", "pass");
        assertThat(fields(page, "ChangePassword", "[required]")).containsExactly("newpass", "confpass");
        assertThat(fields(page, "SetPassword", "[required]")).containsExactly("newpass");
    }

    @Test
    void shouldNameTheUserNameAndPasswordBoxes_forAScreenReader() throws Exception {
        assertThat(FieldNames.of(render(true, true, true, false, null), "input[required]")).containsExactly(
                "Username:", "Password:", "New Password:", "Confirm Password:", "New Password:");
    }

    /** Teleplan is asked with the stored password, so the page does not ask for the current one. */
    @Test
    void shouldAskOnlyForTheNewPassword_whenTheTeleplanPasswordIsChanged() throws Exception {
        assertThat(fields(render(true, true, true, false, null), "ChangePassword", "")).containsExactly("newpass", "confpass");
    }

    private static List<String> fields(Document page, String operation, String condition) {
        return page.select("form[action=" + ADDRESS + operation + "] input:is([type=text],[type=password])"
                + condition).eachAttr("name");
    }

    @Test
    void shouldOfferOnlyTheLogOnAndTheSequence_whenNoUserNameIsStored() throws Exception {
        assertThat(formsOffered(render(false, true, true, true, null)))
                .containsExactlyInAnyOrder("SetSequenceNumber", "SetUserNameAndPassword");
    }

    @Test
    void shouldShowTheSequenceNumber_ofTheLastClaim() throws Exception {
        assertThat(render(true, false, false, false, null).select(".alert-info").text())
                .contains("Last Sequence # = 262112");
    }

    /** A result is shown as one, line by line, and as text: a code's description is Teleplan's, not markup. */
    @Test
    void shouldShowAResultAsLinesOfText_whenTheControllerReportsOne() throws Exception {
        Document page = render(true, true, false, false, "FAKE RESULT\nZA -- FAKE <b>TEXT</b>");

        assertThat(page.select(".alert-danger")).isEmpty();
        assertThat(page.select(".alert-success [style*=pre-line]")).singleElement()
                .satisfies(result -> assertThat(result.wholeText()).isEqualTo("FAKE RESULT\nZA -- FAKE <b>TEXT</b>"));
    }

    private static List<String> formsOffered(Document page) {
        return page.select("form[method=post]").eachAttr("action").stream().map(address -> address.replace(ADDRESS, ""))
                .toList();
    }

    private static Document render(boolean userNameStored, boolean canWriteBilling, boolean billingSuperuser,
            boolean canFetchRemittance, String message) throws Exception {
        ManageTeleplanViewModel model = new ManageTeleplanViewModel(
                userNameStored, "262112", "T0000", canWriteBilling, billingSuperuser,
                canFetchRemittance, null, message);
        return server.render(PAGE, request -> request.setAttribute("page", model)).assertOk().document();
    }
}
