/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;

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

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** @since 2026-11-09 */
@Tag("unit")
@Tag("admin")
@DisplayName("Entries of the lookup lists")
class LookupListControllerUnitTest extends CarlosUnitTestBase {
    private static final String PAGE = "/WEB-INF/jsp/admin/lookUpLists/index.jsp";
    private static final String ADD = "/lookupListManagerAddItem";
    private static final String REMOVE = "/lookupListManagerRemoveItem";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final LookupListManager lists = mock(LookupListManager.class);
    private final List<LookupList> all = List.of(new LookupList());
    private PageServletFixture servlet;

    @BeforeEach
    void startServlet() {
        when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(true);
        when(lists.findAllActiveLookupLists(any())).thenReturn(all);
        servlet = PageServletFixture.with(rights, LookupListController.class, () -> new LookupListController(lists));
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
    }

    private MockHttpServletRequest change(String method, String address) {
        MockHttpServletRequest request = servlet.signedIn(method, address);
        request.setParameter("lookupListItemId", "23");
        request.setParameter("lookupListId", "9");
        request.setParameter("lookupListItemLabel", "N & <role>");
        return request;
    }

    @Test
    void shouldShowAllLists_forTheMenuEntry() throws Exception {
        MockHttpServletRequest request = servlet.signedIn("GET", "/lookupListManagerAll");

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(request.getAttribute("lookupLists")).isSameAs(all);
    }

    @Test
    void shouldShowOneList_byItsName() throws Exception {
        LookupList list = new LookupList();
        when(lists.findLookupListByName(any(), eq("consultApptInst"))).thenReturn(list);
        MockHttpServletRequest request = servlet.signedIn("GET", "/lookupListManagerSingle");
        request.setParameter("listName", "consultApptInst");

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(request.getAttribute("lookupListSingle")).isSameAs(list);
        assertThat(request.getAttribute("lookupLists")).isNull();
    }

    @Test
    void shouldAnswerWithAllLists_whenAnEntryIsAdded() throws Exception {
        MockHttpServletRequest request = change("POST", ADD);

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(PAGE);

        verify(lists).addLookupListItem(argThat(user -> "999998".equals(user.getLoggedInProviderNo())), eq(9), eq("N & <role>"));
        assertThat(request.getAttribute("lookupLists")).isSameAs(all);
    }

    /** Opens the page, and gives back the entry as its script sends it. */
    private MockHttpServletRequest entryFromThePage() throws Exception {
        MockHttpServletRequest page = servlet.signedIn("GET", "/lookupListManagerAll");
        servlet.send(page);
        MockHttpServletRequest entry = change("POST", ADD);
        entry.setSession(page.getSession());
        entry.setParameter(FormSubmissionGuard.PARAMETER, (String) page.getAttribute("submissionToken"));
        return entry;
    }

    private MockHttpServletRequest again(MockHttpServletRequest first) {
        MockHttpServletRequest second = change("POST", ADD);
        second.setSession(first.getSession());
        second.setParameter(FormSubmissionGuard.PARAMETER, first.getParameter(FormSubmissionGuard.PARAMETER));
        return second;
    }

    @Test
    void shouldStoreAnEntryOnce_whenItIsSentTwice() throws Exception {
        MockHttpServletRequest first = entryFromThePage();
        MockHttpServletRequest second = again(first);

        for (MockHttpServletRequest request : List.of(first, second)) {
            assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(PAGE);
            assertThat(request.getAttribute("lookupLists")).isSameAs(all);
        }

        verify(lists).addLookupListItem(any(), eq(9), eq("N & <role>"));
        assertThat(second.getAttribute("submissionToken")).isNotNull().isNotEqualTo(first.getParameter(FormSubmissionGuard.PARAMETER));
    }

    /** Each answer brings the token for the next entry, so the same text can be added on purpose. */
    @Test
    void shouldStoreTheNextEntry_withTheTokenOfTheAnswer() throws Exception {
        MockHttpServletRequest first = entryFromThePage();
        servlet.send(first);
        MockHttpServletRequest next = again(first);
        next.setParameter(FormSubmissionGuard.PARAMETER, (String) first.getAttribute("submissionToken"));

        servlet.send(next);

        verify(lists, times(2)).addLookupListItem(any(), eq(9), eq("N & <role>"));
    }

    @Test
    void shouldRefuseAnotherEntry_withATokenThatIsUsed() throws Exception {
        MockHttpServletRequest first = entryFromThePage();
        servlet.send(first);
        MockHttpServletRequest second = again(first);
        second.setParameter("lookupListItemLabel", "FAKE other");

        MockHttpServletResponse response = servlet.send(second);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/formSubmissionRefused.jsp");
        verify(lists).addLookupListItem(any(), anyInt(), anyString());
    }

    @Test
    void shouldAddNothing_withoutAText() throws Exception {
        MockHttpServletRequest request = change("POST", ADD);
        request.setParameter("lookupListItemLabel", "");

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(PAGE);

        verify(lists, never()).addLookupListItem(any(), anyInt(), anyString());
    }

    @Test
    void shouldAnswerWithAllLists_whenAnEntryIsRemoved() throws Exception {
        MockHttpServletRequest request = change("POST", REMOVE);

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(PAGE);

        verify(lists).removeLookupListItem(any(), eq(23));
        assertThat(request.getAttribute("lookupLists")).isSameAs(all);
    }

    @ParameterizedTest
    @CsvSource({ADD + ",lookupListId", REMOVE + ",lookupListItemId"})
    void shouldAnswer400_forANumberThatIsNoNumber(String address, String field) throws Exception {
        MockHttpServletRequest request = change("POST", address);
        request.setParameter(field, "x");
        assertThat(servlet.send(request).getStatus()).isEqualTo(400);

        request = change("POST", address);
        request.removeParameter(field);
        assertThat(servlet.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(lists);
    }

    @ParameterizedTest
    @CsvSource({"GET," + ADD, "HEAD," + ADD, "GET," + REMOVE, "HEAD," + REMOVE})
    void shouldChangeNothing_forARequestThatOnlyReads(String method, String address) throws Exception {
        MockHttpServletResponse response = servlet.send(change(method, address));

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(lists);
    }

    @ParameterizedTest
    @ValueSource(strings = {ADD, REMOVE})
    void shouldChangeNothing_withoutTheRight(String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(false);

        assertThat(servlet.send(change("POST", address)).getStatus()).isEqualTo(403);
        verifyNoInteractions(lists);
    }
}
