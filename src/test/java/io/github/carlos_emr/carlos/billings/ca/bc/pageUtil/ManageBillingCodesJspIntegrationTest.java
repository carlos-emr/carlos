/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.test.web.JspAccountRights;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Renders the list from which a user chooses the codes and prices of MSP that CARLOS takes over. */
@DisplayName("Billing codes of Teleplan")
@Tag("integration")
@Tag("billing")
class ManageBillingCodesJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/billing/CA/BC/teleplan/ManageBillingCodes.jsp";

    /** The form sends the chosen line back, so a sign in it must not end the value: the code would lose its text. */
    @Test
    void shouldSendBackAndShowTheWholeLine_forTextWithSignsOfMarkup(@TempDir Path directory) throws Exception {
        String text = "%-50s".formatted("FAKE \"VISIT\" <b>OUT</b> OF OFFICE & HOURS");
        BillingService known = new BillingService();
        known.setValue("30.00");
        BillingServiceDao codes = mock(BillingServiceDao.class);
        when(codes.searchBillingCode("00100", "BC")).thenReturn(known);
        JspAccountRights account = new JspAccountRights();
        account.hold(Map.of("_admin.billing", "w")::get);

        try (JspRenderServer server = account.register(JspRenderServer.builder(directory)).jsp(PAGE)
                .bean(BillingServiceDao.class, codes).start()) {
            Document page = server.render(PAGE, request -> {
                account.signIn(request);
                request.setAttribute("codes", List.of(new HashMap<>(
                        Map.of("code", "00100", "fee", new BigDecimal("31.50"), "desc", text))));
            }).assertOk().document();

            assertThat(page.select("form input[name=codes]")).singleElement()
                    .satisfies(line -> assertThat(line.attr("value")).isEqualTo("00100   31.50" + text));
            assertThat(page.select("tr.up td").eachText())
                    .containsExactly("00100", "30.00", "31.50", text.trim(), "up");
        }
    }
}
