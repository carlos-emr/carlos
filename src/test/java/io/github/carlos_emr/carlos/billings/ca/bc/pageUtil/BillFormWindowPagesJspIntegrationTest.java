/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;

/** The pages of the small billing windows of British Columbia, with the values that their controllers hand over. */
@DisplayName("Billing windows of British Columbia")
@Tag("integration")
@Tag("billing")
class BillFormWindowPagesJspIntegrationTest {

    private static final String PAGES = "/WEB-INF/jsp/billing/CA/BC/";
    private static final String SETTLE = PAGES + "settleBG.jsp";
    private static final String CALENDAR = PAGES + "billingCalendarPopup.jsp";

    @TempDir private static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(SETTLE, CALENDAR).grantRole("doctor", "w").start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document open(JspRenderServer.Request page, Map<String, Object> model) throws Exception {
        return page.render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            model.forEach(request::setAttribute);
        }).assertOk().document();
    }

    @Test
    void shouldAskBeforeItSettles_withAFormThatPosts() throws Exception {
        Element form = open(server.request(SETTLE), Map.of()).selectFirst("form");

        assertThat(form.attr("method")).isEqualTo("post");
        assertThat(form.attr("action")).isEqualTo("/carlos/billing/CA/BC/SettleBG");
    }

    /** What the address says is not taken for the result. */
    @Test
    void shouldReportTheResult_onlyWhenThereIsOne() throws Exception {
        assertThat(open(server.request(SETTLE).parameter("settled", "true"), Map.of()).text()).doesNotContain("completed");

        assertThat(open(server.request(SETTLE), Map.of("skippedClaims", List.of())).text())
                .contains("BG claim adjustment completed");

        Document some = open(server.request(SETTLE), Map.of("skippedClaims", List.of(53, 55)));
        assertThat(some.select("[role=alert] li").eachText()).containsExactly("Billing line 53", "Billing line 55");
        assertThat(some.text()).doesNotContain("completed");
    }

    @ParameterizedTest
    @CsvSource({"2026, 12, 1, 2027-1, 31", "2026, 1, -1, 2025-12, 31", "2028, 2, 0, 2028-2, 29"})
    void shouldShowTheMonth_acrossTheTurnOfTheYear(int year, int month, int delta, String shown, int days) throws Exception {
        BcBillingCalendarPopupViewModel calendar = BcBillingCalendarPopupViewModelAssembler.assemble(
                year, month, delta, "service", "anyThing", "anyname");
        Document page = open(server.request(CALENDAR).parameter("type", "service"),
                Map.of("year", year, "month", month, "delta", delta, "calendar", calendar));

        assertThat(page.selectFirst("span.title").text()).isEqualTo(shown);
        assertThat(page.select("a[data-on-click=billing.bc.calendarPopup.pick][data-mode=service]")).hasSize(days);
    }
}
