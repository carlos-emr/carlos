/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mds.pageUtil;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.Arguments;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData.RoutingNotConfirmedException;
import io.github.carlos_emr.carlos.lab.service.ReportForwardingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@DisplayName("Forwarding reports")
class ReportForwardControllerUnitTest {

    private static final String FILTERS = "providerNo=999998&searchProviderNo=102&status=N";

    private static final String SELECTION = "/oscarMDS/ReportReassign";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ReportForwardingService forwarding = mock(ReportForwardingService.class);
    private PageServletFixture pages;

    @BeforeEach
    void open() {
        when(rights.hasPrivilege(any(), eq("_lab"), eq(SecurityInfoManager.WRITE), isNull())).thenReturn(true);
        pages = PageServletFixture.with(ReportForwardController.class,
                () -> new ReportForwardController(rights, forwarding));
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private MockHttpServletRequest forward(String address) {
        MockHttpServletRequest request = pages.signedIn("POST", address);
        request.setParameter("flaggedLabs", "{\"files\":[\"42:HL7\",\"43:DOC\"]}");
        request.setParameter("selectedProviders", "{\"providers\":[\"101\",\"102\"]}");
        return request;
    }

    private MockHttpServletRequest fromInbox() {
        MockHttpServletRequest request = forward(SELECTION);
        request.setParameter("ajax", "yes");
        return request;
    }

    private void assertAnswer(MockHttpServletResponse answer, int status, String json) throws Exception {
        assertThat(answer.getStatus()).isEqualTo(status);
        assertThat(answer.getContentType()).startsWith("application/json");
        assertThat(new ObjectMapper().readTree(answer.getContentAsString()))
                .isEqualTo(new ObjectMapper().readTree(json));
    }

    private void verifyForwarded() {
        verify(forwarding).forward(argThat(reports -> reports.stream().map(report -> String.join(":", report)).toList()
                .equals(List.of("42:HL7", "43:DOC"))), eq(List.of("101", "102")), any());
    }

    @Test
    void shouldTellTheInboxWhatWasForwarded_afterItsScript() throws Exception {
        assertAnswer(pages.send(fromInbox()), 200, "{\"success\":true,\"files\":[\"42:HL7\",\"43:DOC\"]}");

        verifyForwarded();
    }

    @ParameterizedTest
    @CsvSource({
            "/oscarMDS/ReportReassign, /lab/ViewDemographicLab?" + FILTERS,
            "/oscarMDS/Forward, /oscarMDS/ViewSegmentDisplay?" + FILTERS + "&segmentID=42",
            "/lab/CA/ON/Forward, /lab/CA/ON/ViewCMLDisplay?" + FILTERS + "&segmentID=42",
            "/lab/CA/BC/Forward, /lab/CA/BC/ViewLabDisplay?" + FILTERS + "&segmentID=42"})
    void shouldShowThePageAgain_thatTheReportsWereForwardedFrom(String address, String page) throws Exception {
        MockHttpServletRequest request = forward(address);
        request.setParameter("searchProviderNo", "102");
        request.setParameter("status", "N");

        assertThat(pages.send(request).getRedirectedUrl()).isEqualTo("/carlos" + page);

        verifyForwarded();
    }

    static List<Arguments> failures() {
        return List.of(
                Arguments.of(new SecurityException("FAKE refusal"), 403, "{\"success\":false}"),
                Arguments.of(new IllegalArgumentException("FAKE unknown recipient"), 400, "{\"success\":false}"),
                Arguments.of(new IllegalStateException("FAKE failure"), 500, "{\"success\":false}"),
                Arguments.of(new RoutingNotConfirmedException(new IllegalStateException("FAKE lost commit")), 500,
                        "{\"success\":false,\"accepted\":true}"));
    }

    @ParameterizedTest
    @MethodSource("failures")
    void shouldTellTheInboxWhetherReportsMayHaveBeenForwarded_afterAFailure(RuntimeException failure, int status,
            String json)
            throws Exception {
        doThrow(failure).when(forwarding).forward(any(), any(), any());

        assertAnswer(pages.send(fromInbox()), status, json);
        assertThat(pages.send(forward("/lab/CA/ON/Forward")).getStatus()).isEqualTo(status);
    }

    @Test
    void shouldRefuseBeforeAnythingElse_withoutTheRightForReports() throws Exception {
        when(rights.hasPrivilege(any(), any(), any(), isNull())).thenReturn(false);

        assertAnswer(pages.send(fromInbox()), 403, "{\"success\":false}");
        assertThat(pages.send(forward("/oscarMDS/Forward")).getStatus()).isEqualTo(403);

        verifyNoInteractions(forwarding);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "42", "{}", "null", "{\"files\":\"42:HL7\"}", "{\"files\":[]}", "{\"files\":[42]}",
            "{\"files\":[\"42\"]}",
            "{\"files\":[\"42:HL7:1\"]}", "{\"files\":[\"0:HL7\"]}", "{\"files\":[\"9999999999:HL7\"]}",
                    "{\"files\":[\"x:HL7\"]}",
            "{\"files\":[\"42:hl7\"]}", "{\"files\":[\"42:HL7\",\"43:FAKE\"]}"})
    void shouldRefuseASelection_thatDoesNotNameReports(String files) throws Exception {
        MockHttpServletRequest request = fromInbox();
        request.setParameter("flaggedLabs", files);

        assertAnswer(pages.send(request), 400, "{\"success\":false}");
        verifyNoInteractions(forwarding);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "101", "{\"providers\":[]}", "{\"providers\":[\"\"]}", "{\"providers\":[101]}",
            "{\"providers\":[\"1000011\"]}", "{\"providers\":[\"10 1\"]}", "{\"providers\":[\"<b>\"]}",
                    "{\"other\":[\"101\"]}"})
    void shouldRefuseASelection_thatDoesNotNameProviders(String providers) throws Exception {
        MockHttpServletRequest request = fromInbox();
        request.setParameter("selectedProviders", providers);

        assertAnswer(pages.send(request), 400, "{\"success\":false}");
        verifyNoInteractions(forwarding);
    }

    @Test
    void shouldRefuseASelection_thatWasSentTwice() throws Exception {
        MockHttpServletRequest request = fromInbox();
        request.addParameter("flaggedLabs", "{\"files\":[\"44:HL7\"]}");

        assertAnswer(pages.send(request), 400, "{\"success\":false}");
        verifyNoInteractions(forwarding);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"{\"favorites\":[\"102\",\"103\"]} | 102,103", "{\"favorites\":[]} | ''"})
    void shouldStoreTheFavouriteRecipients_afterForwarding(String sent, String favorites) throws Exception {
        MockHttpServletRequest request = fromInbox();
        request.setParameter("selectedFavorites", sent);

        assertThat(pages.send(request).getStatus()).isEqualTo(200);

        var order = inOrder(forwarding);
        order.verify(forwarding).forward(any(), any(), any());
        order.verify(forwarding).replaceFavorites("999998", favorites.isEmpty() ? List.of()
                : List.of(favorites.split(",")));
    }

    @Test
    void shouldKeepTheFavouriteRecipients_ofAPageThatDoesNotAskForThem() throws Exception {
        assertThat(pages.send(fromInbox()).getStatus()).isEqualTo(200);

        verify(forwarding, never()).replaceFavorites(any(), any());
    }

    @Test
    void shouldForwardNothing_whenTheFavouriteRecipientsAreUnreadable() throws Exception {
        MockHttpServletRequest request = fromInbox();
        request.setParameter("selectedFavorites", "102,103");

        assertAnswer(pages.send(request), 400, "{\"success\":false}");
        verifyNoInteractions(forwarding);
    }

    @Test
    void shouldReportSuccess_whenOnlyTheFavouriteRecipientsAreNotStored() throws Exception {
        doThrow(new IllegalStateException("FAKE failure")).when(forwarding).replaceFavorites(any(), any());
        MockHttpServletRequest request = fromInbox();
        request.setParameter("selectedFavorites", "{\"favorites\":[\"102\"]}");

        assertAnswer(pages.send(request), 200, "{\"success\":true,\"files\":[\"42:HL7\",\"43:DOC\"]}");
    }
}
