/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanAccountService;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.test.web.FieldNames;
import io.github.carlos_emr.carlos.test.web.JspAccountRights;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Renders Manage Teleplan as the billing superuser, for accounts that hold different billing rights. */
@DisplayName("Manage Teleplan page")
@Tag("integration")
@Tag("billing")
class ManageTeleplanJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/billing/CA/BC/teleplan/ManageTeleplan.jsp";
    private static final String ADDRESS = "/carlos/billing/CA/BC/ManageTeleplan";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static String previousSuperuser;
    private static final JspAccountRights ACCOUNT = new JspAccountRights();

    @BeforeAll
    static void startServer() throws Exception {
        previousSuperuser = CarlosProperties.getInstance().getProperty("BILLING_SUPERUSER");
        CarlosProperties.getInstance().setProperty("BILLING_SUPERUSER", JspAccountRights.PROVIDER_NO);
        server = ACCOUNT.register(JspRenderServer.builder(directory)).jsp(PAGE).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
        if (previousSuperuser == null) {
            CarlosProperties.getInstance().remove("BILLING_SUPERUSER");
        } else {
            CarlosProperties.getInstance().setProperty("BILLING_SUPERUSER", previousSuperuser);
        }
    }

    /** The server refuses Get Remittance without the billing administration right, so the page does not offer it. */
    @Test
    void shouldNotOfferGetRemittance_whenTheAccountOnlyHoldsTheBillingRight() throws Exception {
        assertThat(formsOffered(render(Map.of("_billing", "w", "_admin.billing", "r"))))
                .contains("FetchBillingCodes", "UpdateExplanatoryCodes", "UpdateDiagnosticCodes")
                .doesNotContain("FetchRemittance");
    }

    @Test
    void shouldOfferEveryForm_forTheBillingAdministrationRightAlone() throws Exception {
        assertThat(formsOffered(render(Map.of("_admin.billing", "w")))).containsExactlyInAnyOrder(
                "SetSequenceNumber", "SetUserNameAndPassword", "FetchSequenceNumber", "FetchBillingCodes",
                "UpdateExplanatoryCodes", "UpdateDiagnosticCodes", "ChangePassword", "SetPassword", "FetchRemittance");
    }

    /** The others are refused, so the page does not show them to anybody else. */
    @Test
    void shouldOfferTheLogOnAndTheSequence_onlyToTheBillingSuperuser() throws Exception {
        CarlosProperties.getInstance().setProperty("BILLING_SUPERUSER", "828693");
        try {
            assertThat(formsOffered(render(Map.of("_admin.billing", "w")))).containsExactlyInAnyOrder(
                    "FetchBillingCodes", "UpdateExplanatoryCodes", "UpdateDiagnosticCodes", "FetchRemittance");
        } finally {
            CarlosProperties.getInstance().setProperty("BILLING_SUPERUSER", JspAccountRights.PROVIDER_NO);
        }
    }

    /** The browser does not send a user name or password form with an empty box. */
    @Test
    void shouldRequireTheUserNameAndPasswords_inEachFormThatSavesThem() throws Exception {
        Document page = render(Map.of("_billing", "w"));

        assertThat(fields(page, "SetUserNameAndPassword", "[required]")).containsExactly("user", "pass");
        assertThat(fields(page, "ChangePassword", "[required]")).containsExactly("newpass", "confpass");
        assertThat(fields(page, "SetPassword", "[required]")).containsExactly("newpass");
    }

    @Test
    void shouldNameTheUserNameAndPasswordBoxes_forAScreenReader() throws Exception {
        assertThat(FieldNames.of(render(Map.of("_billing", "w")), "input[required]")).containsExactly(
                "Username:", "Password:", "New Password:", "Confirm Password:", "New Password:");
    }

    /** Teleplan is asked with the stored password, so the page does not ask for the current one. */
    @Test
    void shouldAskOnlyForTheNewPassword_whenTheTeleplanPasswordIsChanged() throws Exception {
        assertThat(fields(render(Map.of("_billing", "w")), "ChangePassword", "")).containsExactly("newpass", "confpass");
    }

    private static List<String> fields(Document page, String operation, String condition) {
        return page.select("form[action=" + ADDRESS + operation + "] input:is([type=text],[type=password])"
                + condition).eachAttr("name");
    }

    @Test
    void shouldOfferOnlyTheLogOnAndTheSequence_whenNoUserNameIsStored() throws Exception {
        ACCOUNT.hold(Map.of("_admin.billing", "w")::get);

        assertThat(formsOffered(render(false, null))).containsExactlyInAnyOrder("SetSequenceNumber", "SetUserNameAndPassword");
    }

    @Test
    void shouldShowTheSequenceNumber_ofTheLastClaim() throws Exception {
        assertThat(render(Map.of("_billing", "r")).select(".alert-info").text()).contains("Last Sequence # = 262112");
    }

    /** A result is shown as one, line by line, and as text: a code's description is Teleplan's, not markup. */
    @Test
    void shouldShowAResultAsLinesOfText_whenTheControllerReportsOne() throws Exception {
        ACCOUNT.hold(Map.of("_billing", "w")::get);

        Document page = render(true, "FAKE RESULT\nZA -- FAKE <b>TEXT</b>");

        assertThat(page.select(".alert-danger")).isEmpty();
        assertThat(page.select(".alert-success [style*=pre-line]")).singleElement()
                .satisfies(result -> assertThat(result.wholeText()).isEqualTo("FAKE RESULT\nZA -- FAKE <b>TEXT</b>"));
    }

    private static List<String> formsOffered(Document page) {
        return page.select("form[method=post]").eachAttr("action").stream().map(address -> address.replace(ADDRESS, ""))
                .toList();
    }

    private static Document render(Map<String, String> held) throws Exception {
        ACCOUNT.hold(held::get);
        return render(true, null);
    }

    private static Document render(boolean userNameStored, String message) throws Exception {
        return server.render(PAGE, request -> {
            ACCOUNT.signIn(request);
            request.setAttribute("teleplanAccount", new TeleplanAccountService.Overview(userNameStored, "262112"));
            request.setAttribute("message", message);
        }).assertOk().document();
    }
}
