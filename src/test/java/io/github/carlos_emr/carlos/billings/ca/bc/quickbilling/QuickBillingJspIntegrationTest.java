/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.quickbilling;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.billings.ca.bc.quickbilling.QuickBillingViewModel.Choice;
import io.github.carlos_emr.carlos.billings.ca.bc.quickbilling.QuickBillingViewModel.Row;
import io.github.carlos_emr.carlos.billings.ca.bc.quickbilling.QuickBillingViewModel.Service;
import io.github.carlos_emr.carlos.test.support.FieldNames;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

@Tag("integration")
@Tag("billing")
@DisplayName("The page of BC Quick Billing")
class QuickBillingJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/billing/CA/BC/quickBillingBC.jsp";
    private static final List<Choice> PHYSICIANS = List.of(new Choice("1", "Quick FAKE-<b>One"), new Choice("2", "Quick FAKE-Two"));
    private static final List<Choice> PLACES = List.of(new Choice("A", "A|FAKE Office"), new Choice("H", "H|FAKE Hospital"));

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

    private static Document render(QuickBillingViewModel page) throws Exception {
        return server.render(PAGE, request -> request.setAttribute("page", page)).assertOk().document();
    }

    private static QuickBillingViewModel empty(Integer saved, List<String> problems, QuickBillForm typed) {
        return new QuickBillingViewModel(PHYSICIANS, PLACES, "", "", "", "", false, List.of(), saved, problems, typed);
    }

    @Test
    void shouldAskForTheHeaderFirst_whenTheListIsEmpty() throws Exception {
        Document html = render(empty(null, List.of(), null));

        assertThat(html.select("#providers option").eachText()).containsExactly("- Select Provider -", "Quick FAKE-<b>One",
                "Quick FAKE-Two");
        assertThat(html.select("#visitLocation option").eachAttr("value")).containsExactly("", "A", "H");
        assertThat(html.select("#apeture[hidden]")).hasSize(1);
        assertThat(html.select("#toolBar, #inputList, #saved, #problems")).isEmpty();
        assertThat(html.getElementById("halfBilling").val()).isEqualTo("1.0");
        assertThat(FieldNames.missingOn(html)).isEmpty();
    }

    @Test
    void shouldShowTheListAndLockTheHeader_whenItHasBills() throws Exception {
        Document html = render(new QuickBillingViewModel(PHYSICIANS, PLACES, "2", "H", "16-10-2026", "FAKE-Two, Quick", true,
                List.of(new Row(4, "9876543210", "FAKE-<b>Bill, A", List.of(new Service("00100", "FAKE Visit")), "1234.50", false),
                        new Row(7, "", "FAKE-Bill, B", List.of(new Service("FAKE1", null)), "0.00", true)),
                null, List.of(), null));

        assertThat(html.select("#providers[disabled], #visitLocation[disabled], #visitDate[disabled]")).hasSize(3);
        assertThat(html.select("option[selected]").eachAttr("value")).containsExactly("2", "H");
        assertThat(html.getElementById("visitDate").val()).isEqualTo("16-10-2026");
        assertThat(html.select("#apeture[hidden]")).isEmpty();
        assertThat(html.select("#tableDate, #tableName").eachText()).containsExactly("16-10-2026", "FAKE-Two, Quick");
        List<Element> rows = html.select("#inputList tr:has(button)");
        assertThat(rows.getFirst().select("td").eachText()).containsExactly("9876543210", "FAKE-<b>Bill, A",
                "00100: FAKE Visit", "$1,234.50", "remove");
        assertThat(rows.getFirst().select(".errorStyle")).isEmpty();
        assertThat(rows.getLast().select(".errorStyle").eachText()).containsExactly("HIN not found!",
                "FAKE1: Billing Code Not Found", "$0.00");
        assertThat(html.select("button[form=removeBill][name=bill]").eachAttr("value")).containsExactly("4", "7");
        assertThat(html.select("form").eachAttr("action")).containsExactly("/carlos/quickBillingBCAddBill",
                "/carlos/quickBillingBCRemoveBill", "/carlos/saveQuickBillingBC");
        assertThat(html.getElementById("submitList").attr("form")).isEqualTo("saveBills");
        assertThat(FieldNames.missingOn(html)).isEmpty();
    }

    @Test
    void shouldShowProblemsAndTheTypedLine_whenABillWasNotAdded() throws Exception {
        Document html = render(empty(null, List.of("Not saved: FAKE-<b>Patient2</b>, Quick"),
                new QuickBillForm("1", "A", "16-10-2026", "FAKE-\"Three", 3, "FAKE<b>1", "0.5", "780")));

        assertThat(html.getElementById("problems").text()).isEqualTo("Not saved: FAKE-<b>Patient2</b>, Quick");
        assertThat(html.select("#ptInput input").eachAttr("value")).containsExactly("FAKE-\"Three", "3", "FAKE<b>1", "0.5", "780");
        assertThat(html.select("#apeture[hidden]")).isEmpty();
    }

    @Test
    void shouldSayHowManyWereSaved_afterTheSave() throws Exception {
        assertThat(render(empty(2, List.of(), null)).getElementById("saved").text()).isEqualTo("2 Invoice(s) Saved");
    }
}
