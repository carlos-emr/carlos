/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.billing.CA.ON.model.Billing3rdPartyAddress;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnThirdPartyAddressEditViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnThirdPartyBillingAddressSearchViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingThirdPartyService;
import io.github.carlos_emr.carlos.commn.dao.Billing3rdPartyAddressDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Properties;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The window and the editor of the bill-to address book, drawn through their controller. */
@Tag("integration")
@Tag("billing")
class ThirdPartyAddressPagesJspIntegrationTest {

    private static final String WINDOW = "/billing/CA/ON/ViewOnSearch3rdBillAddr";
    private static final String EDITOR = "/billing/CA/ON/OnAddEdit3rdAddr";

    private static final Billing3rdPartyAddressDao stored = mock(Billing3rdPartyAddressDao.class);
    private static final BillingThirdPartyService addresses = mock(BillingThirdPartyService.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_billing"), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/billing/CA/ON/onSearch3rdBillAddr.jsp", "/WEB-INF/jsp/billing/CA/ON/onAddEdit3rdAddr.jsp")
                .controller(ThirdPartyAddressController.class, () -> new ThirdPartyAddressController(addresses,
                        new OnThirdPartyAddressEditViewModelAssembler(addresses),
                        new OnThirdPartyBillingAddressSearchViewModelAssembler(stored)))
                .grantRole("doctor", "x", security)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldSayNothingAboutResults_beforeASearch() throws Exception {
        Document window = page(server.open(WINDOW).parameter("param", "billTo"));

        assertThat(window.select("form[name=titlesearch] input[name=param]").val()).isEqualTo("billTo");
        assertThat(window.select("form[name=titlesearch] input[type=submit]").eachAttr("value")).containsExactly("Search");
        assertThat(window.text()).doesNotContain("Results based on", "No results");
        assertThat(window.select("form[name=nextform] button")).isEmpty();
    }

    @Test
    void shouldSayThatNothingWasFound_afterASearch() throws Exception {
        assertThat(page(search("FAKE nobody")).text()).contains("Results based on keyword(s): FAKE nobody", "No results");
    }

    @Test
    void shouldHandOverTheAddress_asOneScriptText() throws Exception {
        Billing3rdPartyAddress address = new Billing3rdPartyAddress();
        address.setCompanyName("FAKE O'Neil & \"Sons\"");
        address.setAddress("1 FAKE street");
        when(stored.findAddresses("search_name", "company_name", "FAKE O'Neil", "0", "20")).thenReturn(List.of(address));

        assertThat(page(search("FAKE O'Neil")).select("tr[data-on-click=\"billing.thirdPartySearch.pick\"]").eachAttr("data-bill-to"))
                .containsExactly("FAKE O'Neil & \"Sons\"\n1 FAKE street\n");
    }

    @Test
    void shouldAskForTheSameSearch_onTheNextAndThePreviousPage() throws Exception {
        when(stored.findAddresses("search_name", "company_name", "FAKE many", "20", "20"))
                .thenReturn(Collections.nCopies(20, new Billing3rdPartyAddress()));

        Element paging = page(search("FAKE many").parameter("limit1", "20")).selectFirst("form[name=nextform]");

        assertThat(paging.select("button[name=limit1]").eachAttr("value")).containsExactly("0", "40");
        assertThat(paging.select("input[type=hidden]").eachAttr("name")).containsExactly("param", "keyword", "search_mode");
        assertThat(paging.select("input[type=hidden]").eachAttr("value")).containsExactly("billTo", "FAKE many", "search_name");
    }

    @Test
    void shouldAddTheAddress_whenTheSearchHasNotFoundItsName() throws Exception {
        when(addresses.get3rdAddrProp("FAKE new")).thenReturn(new Properties());

        Document editor = page(server.open(EDITOR + "Search").post().parameter("company_name", "FAKE new"));

        assertThat(editor.select("form[name=baseurl]").attr("action")).isEqualTo("/carlos" + EDITOR + "Add");
        assertThat(editor.select("input[name=searchedName]").val()).isEqualTo("FAKE new");
    }

    @Test
    void shouldChangeTheAddress_whenTheSearchHasFoundItsName() throws Exception {
        Properties found = new Properties();
        found.setProperty("id", "37");
        found.setProperty("company_name", "FAKE known");
        when(addresses.get3rdAddrProp("FAKE known")).thenReturn(found);

        Document editor = page(server.open(EDITOR + "Search").post().parameter("company_name", "FAKE known"));

        assertThat(editor.select("form[name=baseurl]").attr("action")).isEqualTo("/carlos" + EDITOR + "Save");
        assertThat(editor.select("input[name=id]").val()).isEqualTo("37");
        assertThat(editor.select("input[name=searchedName]").val()).isEqualTo("FAKE known");
        assertThat(editor.select("input[value=Search]").attr("formaction")).isEqualTo("/carlos" + EDITOR + "Search");
    }

    @Test
    void shouldSendNoSearchedName_beforeASearch() throws Exception {
        assertThat(page(server.open(EDITOR).post()).select("input[name=searchedName]")).isEmpty();
    }

    private static JspRenderServer.Request search(String keyword) {
        return server.open(WINDOW).post().parameter("param", "billTo").parameter("keyword", keyword).parameter("search_mode", "search_name");
    }

    private static Document page(JspRenderServer.Request request) throws Exception {
        return request.render(attributes -> { }).assertOk().document();
    }
}
