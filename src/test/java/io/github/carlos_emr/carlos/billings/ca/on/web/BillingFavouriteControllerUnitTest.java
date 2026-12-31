/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnFavouriteViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFavouriteService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFavouriteService.FavouriteResult;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnFavouriteViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The window of the billing favourites: every operation has an address of its own. */
@DisplayName("BillingFavouriteController")
@Tag("unit")
@Tag("billing")
class BillingFavouriteControllerUnitTest {

    private static final String WINDOW = "/billing/CA/ON/ViewBillingONFavourite";
    private static final String OPERATION = "/billing/CA/ON/BillingONFavourite";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BillingOnFavouriteViewModelAssembler editor = mock(BillingOnFavouriteViewModelAssembler.class);
    private final BillingFavouriteService favourites = mock(BillingFavouriteService.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, BillingFavouriteController.class,
            () -> new BillingFavouriteController(editor, favourites));

    private final BillingOnFavouriteViewModel window = new BillingOnFavouriteViewModel("FAKE.key", "", "info", null, false,
            "", List.of(), List.of(), List.of());
    private final FavouriteResult result = new FavouriteResult("FAKE.key", "success", "Morning");

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), eq("_billing"), any(), isNull())).thenReturn(true);
        when(editor.afterChange(result)).thenReturn(window);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @Test
    void shouldAskForASearch_whenTheWindowIsOpened() throws Exception {
        when(editor.beforeSearch()).thenReturn(window);

        assertShown(pages.signedIn("GET", WINDOW));
    }

    @Test
    void shouldShowTheFavourite_whichWasSearched() throws Exception {
        when(editor.search("Morning")).thenReturn(window);

        assertShown(form("Search"));
    }

    @Test
    void shouldChangeTheFavourite_inTheNameOfTheUser() throws Exception {
        when(favourites.save(sentValues(), "999998")).thenReturn(result);

        assertShown(form("Save"));
    }

    @Test
    void shouldAddTheFavourite_inTheNameOfTheUser() throws Exception {
        when(favourites.add(sentValues(), "999998")).thenReturn(result);

        assertShown(form("Add"));
    }

    /** The page sends all its rows, empty ones as well. Without them the favourite would lose its codes. */
    @ParameterizedTest
    @ValueSource(strings = {"Save", "Add"})
    void shouldAnswer400_whenTheRowsAreMissing(String operation) throws Exception {
        MockHttpServletRequest request = form(operation);
        request.removeParameter("serviceCode");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(editor, favourites);
    }

    @Test
    void shouldDeleteTheFavourite_inTheNameOfTheUser() throws Exception {
        when(favourites.delete("Morning", "999998")).thenReturn(result);

        assertShown(form("Delete"));
    }

    @ParameterizedTest
    @CsvSource({"submit,Save", "submit,Search", "action,addMorning"})
    void shouldAnswer400_whenTheWindowIsAskedForAnOperation(String parameter, String value) throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", WINDOW);
        request.setParameter(parameter, value);

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(editor, favourites);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Search", "Save", "Add", "Delete"})
    void shouldAnswer405_forGet(String operation) throws Exception {
        MockHttpServletResponse response = pages.send(pages.signedIn("GET", OPERATION + operation));

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
    }

    @ParameterizedTest
    @CsvSource({"Search,r", "Save,w", "Add,w", "Delete,w"})
    void shouldAnswer403_withoutTheRight(String operation, String level) throws Exception {
        when(rights.hasPrivilege(any(), eq("_billing"), eq(level), isNull())).thenReturn(false);

        assertThat(pages.send(form(operation)).getStatus()).isEqualTo(403);
        verifyNoInteractions(editor, favourites);
    }

    @Test
    void shouldOpenAndSearch_withTheRightToReadBills() throws Exception {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(false);
        when(editor.beforeSearch()).thenReturn(window);
        when(editor.search("Morning")).thenReturn(window);

        assertShown(pages.signedIn("GET", WINDOW));
        assertShown(form("Search"));
    }

    private MockHttpServletRequest form(String operation) {
        MockHttpServletRequest request = pages.signedIn("POST", OPERATION + operation);
        request.setParameter("searchedName", "Morning");
        request.setParameter("name", "Morning");
        request.setParameter("serviceCode", "A001A", "", "E400B");
        request.setParameter("serviceUnit", "2", "", "1");
        request.setParameter("serviceAt", "", "", "0.85");
        request.setParameter("dx", "250");
        request.setParameter("dx1", "");
        return request;
    }

    private static BillingFavouriteForm sentValues() {
        return new BillingFavouriteForm("Morning", "Morning", List.of("A001A", "", "E400B"), List.of("2", "", "1"),
                List.of("", "", "0.85"), "250", "", "");
    }

    private void assertShown(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/ON/billingONfavourite.jsp");
        assertThat(request.getAttribute("favouriteModel")).isSameAs(window);
    }
}
