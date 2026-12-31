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
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/** What the pages of the fee schedule draw from the values that the controller hands them. */
@DisplayName("The pages of the fee schedule of British Columbia")
@Tag("integration")
@Tag("billing")
class FeeSchedulePagesJspIntegrationTest {

    private static final String PAGES = "/WEB-INF/jsp/billing/CA/BC/";
    private static final String EDIT = PAGES + "billingEditCode.jsp";
    private static final String LIST = PAGES + "billingCodeAdjust.jsp";
    private static final String PRIVATE_LIST = PAGES + "billingPrivateCodeAdjust.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(EDIT, LIST, PRIVATE_LIST,
                PAGES + "billingAddCode.jsp", PAGES + "billingAddPrivateCode.jsp").grantRole("doctor", "w").start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document render(String page, String parameter, String value, Map<String, Object> model) throws Exception {
        return server.request(page).parameter(parameter, value).render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            model.forEach(request::setAttribute);
        }).assertOk().document();
    }

    private static BillingService fee(int id, String price) {
        BillingService fee = new BillingService();
        fee.setBillingserviceNo(id);
        fee.setServiceCode("AFAKE");
        fee.setDescription("FAKE <b>service");
        fee.setValue(price);
        fee.setBillingserviceDate(ConversionUtils.fromDateString("2026-01-02"));
        return fee;
    }

    @ParameterizedTest
    @CsvSource({"'', ViewBillingCodeAdjust", "private, ViewBillingPrivateCodeAdjust",
            "https://example.invalid/, ViewBillingCodeAdjust"})
    void shouldShowTheStoredCode_withItsFeesAndTheWayBackToItsList(String whereTo, String list) throws Exception {
        Document page = render(EDIT, "whereTo", whereTo,
                Map.of("serviceCode", fee(12, "20.00"), "fees", List.of(fee(11, "10.00"), fee(12, "20.00"))));

        assertThat(page.select(".TopStatusBar td").first().text()).isEqualTo("Edit Billing Code AFAKE -- FAKE <b>service");
        assertThat(page.getElementById("id1").val()).isEqualTo("11");
        assertThat(page.getElementById("val2").text()).isEqualTo("20.00");
        assertThat(page.getElementById("billservice2").text()).isEqualTo("2026-01-02");
        assertThat(page.getElementById("termdate2").text()).isEmpty();
        assertThat(page.select("form")).singleElement().satisfies(form -> {
            assertThat(form.attr("method")).isEqualTo("get");
            assertThat(form.attr("action")).endsWith("/billing/CA/BC/" + list);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"billingAddCode", "billingAddPrivateCode"})
    void shouldKeepWhatWasTyped_whenTheCodeWasRefused(String page) throws Exception {
        Document refused = render(PAGES + page + ".jsp", "other", "", Map.of("returnMessage", "Code Already in use",
                "serviceCodeForm", new ServiceCodeForm("FAKE1", "FAKE \"service\" <b>", "12,50")));

        assertThat(refused.text()).contains("Code Already in use");
        assertThat(refused.select("input[name=code]").val()).isEqualTo("FAKE1");
        assertThat(refused.select("input[name=desc]").val()).isEqualTo("FAKE \"service\" <b>");
        assertThat(refused.select("input[name=value]").val()).isEqualTo("12,50");

        assertThat(render(PAGES + page + ".jsp", "other", "", Map.of()).select("input[type=text]"))
                .hasSize(3).allSatisfy(field -> assertThat(field.val()).isEmpty());
    }

    @Test
    void shouldLinkEachCodeToItsFees_inBothLists() throws Exception {
        Map<String, Object> model = Map.of("codes", List.of(fee(12, "20.00")), "returnMessage", "Code Added Successfully");

        Document codes = render(LIST, "bCode", "AFAKE", model);
        assertThat(codes.select("a:containsOwn(Edit)").attr("href")).endsWith("/billing/CA/BC/ViewBillingEditCode?codeId=12");
        assertThat(codes.text()).contains("Code Added Successfully", "AFAKE FAKE <b>service 20.00");

        Document privateCodes = render(PRIVATE_LIST, "other", "", model);
        assertThat(privateCodes.select("a:containsOwn(Edit)").attr("href"))
                .isEqualTo("ViewBillingEditCode?codeId=12&whereTo=private");
        assertThat(privateCodes.text()).contains("Code Added Successfully", "AFAKE FAKE <b>service 20.00");
    }

    @Test
    void shouldShowNoList_withoutASearch() throws Exception {
        assertThat(render(LIST, "other", "", Map.of()).select("th")).isEmpty();
        assertThat(render(PRIVATE_LIST, "other", "", Map.of("codes", List.of())).text()).contains("Nothing found to display.");
    }
}
