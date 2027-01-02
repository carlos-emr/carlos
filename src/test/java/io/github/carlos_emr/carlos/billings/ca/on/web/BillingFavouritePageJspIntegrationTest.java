/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnFavouriteViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingFavourite.ServiceLine;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFavouriteService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnFavouriteViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The window of the billing favourites, drawn through its controller. */
@Tag("integration")
@Tag("billing")
class BillingFavouritePageJspIntegrationTest {

    private static final String BILLING = "/carlos/billing/CA/ON/";

    private static final BillingOnFavouriteViewModelAssembler editor = mock(BillingOnFavouriteViewModelAssembler.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_billing"), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/billing/CA/ON/billingONfavourite.jsp")
                .controller(BillingFavouriteController.class,
                        () -> new BillingFavouriteController(editor, mock(BillingFavouriteService.class)))
                .grantRole("doctor", "x", security)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @CsvSource({"true,BillingONFavouriteAdd", "false,BillingONFavouriteSave"})
    void shouldAddOrChangeTheFavourite_afterTheSearch(boolean newName, String saveAddress) throws Exception {
        when(editor.search("FAKE")).thenReturn(new BillingOnFavouriteViewModel("billing.billingOnFavourite.msgCanEdit", "",
                "info", "FAKE", newName, "FAKE", List.of(new ServiceLine("A001A", "2", "0.85"), new ServiceLine("", "", "")),
                List.of("250", "401"), List.of("FAKE <one>")));

        Document window = page(server.open("/billing/CA/ON/BillingONFavouriteSearch").post().parameter("name", "FAKE"));

        assertThat(window.select("form").eachAttr("action")).containsOnly(BILLING + "BillingONFavouriteSearch");
        assertThat(window.select("#btnDelete").attr("formaction")).isEqualTo(BILLING + "BillingONFavouriteDelete");
        assertThat(window.select("#favSelect option").eachAttr("value")).containsExactly("", "FAKE <one>");
        Element form = window.selectFirst("form[name=baseurl]");
        assertThat(form.selectFirst("button").hasAttr("formaction")).as("the Enter key searches").isFalse();
        assertThat(form.select("#btnSave").attr("formaction")).isEqualTo(BILLING + saveAddress);
        assertThat(form.select("input[name=searchedName]").val()).isEqualTo("FAKE");
        assertThat(form.select("input[name=serviceCode]").eachAttr("value")).containsExactly("A001A", "");
        assertThat(form.select("input[name=serviceUnit]").eachAttr("value")).containsExactly("2", "");
        assertThat(form.select("input[name=serviceAt]").eachAttr("value")).containsExactly("0.85", "");
        assertThat(form.select("input[name=dx], input[name=dx1], input[name=dx2]").eachAttr("value"))
                .containsExactly("250", "401", "");
    }

    @Test
    void shouldOfferTwelveEmptyRows_forANewName() throws Exception {
        BillingFavouriteService noFavourites = mock(BillingFavouriteService.class);
        BillingOnFavouriteViewModel nothingFound = new BillingOnFavouriteViewModelAssembler(noFavourites).search("FAKE new");
        when(editor.search("FAKE new")).thenReturn(nothingFound);

        Element form = page(server.open("/billing/CA/ON/BillingONFavouriteSearch").post().parameter("name", "FAKE new"))
                .selectFirst("#baseurl");

        assertThat(form.select("button").eachText()).containsExactly("Search", "Save", "Exit");
        assertThat(form.select("#favName, input[name=searchedName]").eachAttr("value")).containsExactly("FAKE new", "FAKE new");
        assertThat(form.select("#btnSave").attr("formaction")).isEqualTo(BILLING + "BillingONFavouriteAdd");
        for (String field : List.of("serviceCode", "serviceUnit", "serviceAt")) {
            assertThat(form.select("input[name=" + field + "]").eachAttr("value")).as(field).hasSize(12).containsOnly("");
        }
        for (String field : List.of("dx", "dx1", "dx2")) {
            assertThat(form.select("input[name=" + field + "]").eachAttr("value")).as(field).containsExactly("");
        }
    }

    @Test
    void shouldNameTheFavourite_inTheMessage() throws Exception {
        when(editor.beforeSearch()).thenReturn(new BillingOnFavouriteViewModel("billing.billingOnFavourite.msgUpdated",
                "FAKE <b>one</b>", "success", null, false, "", List.of(), List.of(), List.of()));

        Document window = page(server.open("/billing/CA/ON/ViewBillingONFavourite"));

        assertThat(window.select(".alert-success").text()).isEqualTo("FAKE <b>one</b> is updated.");
        assertThat(window.select("input[name=searchedName]").val()).isEmpty();
    }

    @Test
    void shouldAskInTheLanguageOfThePage_whenTheBrowserPrefersAnother() throws Exception {
        when(editor.beforeSearch()).thenReturn(new BillingOnFavouriteViewModel("billing.billingOnFavourite.msgTypeToSearch",
                "", "info", null, false, "", List.of(), List.of(), List.of()));

        Document window = page(server.open("/billing/CA/ON/ViewBillingONFavourite")
                .header("Accept-Language", "en-CA").parameter("request_only_locale", "fr"));

        ResourceBundle french = ResourceBundle.getBundle("oscarResources", Locale.FRENCH);
        assertThat(window.select("html").attr("lang")).isEqualTo("fr");
        assertThat(window.title()).isEqualTo(french.getString("billing.billingOnFavourite.title"));
        Element config = window.selectFirst("#billingFavouriteConfig");
        assertThat(config).isNotNull();
        assertThat(window.select("script:not([src])")).isEmpty();
        assertThat(config.attr("data-confirm-delete")).isEqualTo(french.getString("billing.billingOnFavourite.msgConfirmDelete"));
        assertThat(config.attr("data-confirm-save")).isEqualTo(french.getString("billing.billingOnFavourite.msgConfirmSave"));
        assertThat(config.attr("data-alert-code")).isEqualTo(french.getString("billing.billingOnFavourite.alertInvalidServiceCode"));
        assertThat(config.attr("data-alert-num")).isEqualTo(french.getString("billing.billingOnFavourite.alertInvalidNumber"));
        assertThat(config.attr("data-alert-dx")).isEqualTo(french.getString("billing.billingOnFavourite.alertInvalidDx"));
    }

    private static Document page(JspRenderServer.Request request) throws Exception {
        return request.render(attributes -> { }).assertOk().document();
    }
}
