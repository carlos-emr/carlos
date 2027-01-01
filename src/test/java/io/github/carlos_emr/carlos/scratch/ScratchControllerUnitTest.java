/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.scratch;

import java.sql.Timestamp;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ScratchPadDao;
import io.github.carlos_emr.carlos.commn.dao.ScratchPadDao.SaveResult;
import io.github.carlos_emr.carlos.commn.dao.ScratchPadDao.ScratchPadHistoryPage;
import io.github.carlos_emr.carlos.commn.dao.ScratchPadDao.ScratchPadVersionSummary;
import io.github.carlos_emr.carlos.commn.model.ScratchPad;
import io.github.carlos_emr.carlos.test.logging.LogCapture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The scratch pad through the page servlet: what is stored, what is refused, and whose versions a user can reach.
 *
 * @since 2026-05-04
 */
@Tag("unit")
@DisplayName("ScratchController")
class ScratchControllerUnitTest {

    /** The provider that {@link PageServletFixture#signedIn} signs in. */
    private static final String USER = "999998";
    private static final String OTHER_USER = "123456";

    private final ScratchPadDao scratchPadDao = mock(ScratchPadDao.class);
    private final PageServletFixture pages =
            PageServletFixture.with(ScratchController.class,
                    () -> new ScratchController(scratchPadDao, new ScratchPadService(scratchPadDao)));

    @AfterEach
    void closePages() {
        pages.close();
    }

    @Test
    void shouldShowTheCurrentTextAndTheFirstVersions_whenOpened() throws Exception {
        ScratchPad current = version(7, USER, "FAKE note");
        when(scratchPadDao.findByProviderNo(USER)).thenReturn(current);
        when(scratchPadDao.findDateSummaryPageByProviderNo(USER, 0, 50)).thenReturn(
                new ScratchPadHistoryPage(List.of(summary(7), new ScratchPadVersionSummary(3, null)), true, "2026-08-01"));
        MockHttpServletRequest request = pages.signedIn("GET", "/Scratch");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/scratch/index.jsp");
        assertThat(request.getAttribute("scratchPad")).isSameAs(current);
        assertThat(request.getAttribute("versions")).asList().containsExactly(
                new ScratchIndexViewModel.Version("7", "2026-08-01 10:00:00"), new ScratchIndexViewModel.Version("3", ""));
        assertThat(request.getAttribute("hasMoreVersions")).isEqualTo(true);
        assertThat(request.getAttribute("historyDay")).isEqualTo("2026-08-01");
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE note", "", "  A+B %20 &amp; <note>\n"})
    void shouldStoreAndReturnTheText_asItWasTyped(String text) throws Exception {
        when(scratchPadDao.saveIfCurrent(USER, 7, text)).thenReturn(new SaveResult(version(8, USER, text), false));

        MockHttpServletResponse response = pages.send(save("7", text));

        assertThat(response.getContentType()).startsWith("application/json");
        JsonNode answer = json(response);
        assertThat(answer.required("success").booleanValue()).isTrue();
        assertThat(answer.required("id").textValue()).isEqualTo("8");
        assertThat(answer.required("text").textValue()).isEqualTo(text);
    }

    @Test
    void shouldRefuseTheText_whenAnotherWindowHasSaved() throws Exception {
        when(scratchPadDao.saveIfCurrent(USER, 7, "FAKE note")).thenReturn(new SaveResult(version(9, USER, "newer"), true));

        MockHttpServletResponse response = pages.send(save("7", "FAKE note"));

        assertThat(response.getStatus()).isEqualTo(409);
        JsonNode answer = json(response);
        assertThat(answer.required("success").booleanValue()).isFalse();
        assertThat(answer.required("message").textValue()).startsWith("Another window changed this scratchpad.");
        assertThat(answer.has("id")).isFalse();
    }

    /** The script of the page reads the answer as JSON and keeps the text. */
    @Test
    void shouldReportFailureWithoutPrivateDetails_whenPersistenceFails() throws Exception {
        when(scratchPadDao.saveIfCurrent(USER, 7, "FAKE private note"))
                .thenThrow(new IllegalStateException("FAKE private database detail"));

        try (LogCapture log = LogCapture.forLogger(ScratchController.class)) {
            MockHttpServletResponse response = pages.send(save("7", "FAKE private note"));

            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(json(response)).isEqualTo(new ObjectMapper().readTree("""
                    {"success": false, "message":
                     "Scratchpad could not be saved. Your unsaved text has been kept; please retry."}"""));
            assertThat(log.messages()).singleElement().asString().contains("IllegalStateException")
                    .doesNotContain("private");
        }
    }

    @Test
    void shouldRefuseTheText_whenItIsLargerThanTheColumn() throws Exception {
        String threeBytesEach = "\u65e5".repeat(ScratchPad.MAX_TEXT_UTF8_BYTES / 3 + 1);

        MockHttpServletResponse response = pages.send(save("7", threeBytesEach));

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(json(response).required("message").textValue()).contains("16777215 UTF-8 bytes");
        verifyNoInteractions(scratchPadDao);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "-1", "abc", "2147483648"})
    void shouldStoreNothing_whenTheVersionIsNoNumber(String id) throws Exception {
        assertThat(pages.send(save(id, "FAKE note")).getStatus()).isEqualTo(400);

        verifyNoInteractions(scratchPadDao);
    }

    @Test
    void shouldStoreNothing_whenTheTextIsMissing() throws Exception {
        assertThat(pages.send(save("7", null)).getStatus()).isEqualTo(400);

        verifyNoInteractions(scratchPadDao);
    }

    @Test
    void shouldShowAnOlderVersion_whenItIsTheUsersOwn() throws Exception {
        ScratchPad version = version(7, USER, "FAKE note");
        when(scratchPadDao.find(7)).thenReturn(version);
        MockHttpServletRequest request = withId(pages.signedIn("GET", "/ScratchShowVersion"));

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/scratch/version.jsp");
        assertThat(request.getAttribute("version")).isSameAs(version);
        assertThat(request.getAttribute("written")).isEqualTo("2026-08-01 10:00:00");
    }

    @Test
    void shouldTakeTheVersionOutOfTheHistory_whenTheUserDeletesIt() throws Exception {
        ScratchPad version = version(7, USER, "FAKE note");
        when(scratchPadDao.find(7)).thenReturn(version);

        JsonNode answer = json(pages.send(withId(pages.signedIn("POST", "/ScratchDeleteVersion"))));

        verify(scratchPadDao).merge(version);
        assertThat(version.isStatus()).isFalse();
        assertThat(answer.required("success").booleanValue()).isTrue();
        assertThat(answer.required("id").textValue()).isEqualTo("7");
        assertThat(answer.required("version").textValue()).isEqualTo(version.getDateTime().toInstant().toString());
    }

    @Test
    void shouldReportDeleteFailure_whenPersistenceFails() throws Exception {
        when(scratchPadDao.find(7)).thenReturn(version(7, USER, "FAKE private note"));
        doThrow(new IllegalStateException("FAKE private database detail")).when(scratchPadDao).merge(any());

        try (LogCapture log = LogCapture.forLogger(ScratchController.class)) {
            MockHttpServletResponse response = pages.send(withId(pages.signedIn("POST", "/ScratchDeleteVersion")));

            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(json(response).required("success").booleanValue()).isFalse();
            assertThat(response.getContentAsString()).doesNotContain("private");
            assertThat(log.messages()).singleElement().asString().contains("IllegalStateException")
                    .doesNotContain("private");
        }
    }

    @ParameterizedTest
    @CsvSource({"GET,/ScratchShowVersion,true", "POST,/ScratchDeleteVersion,true",
            "GET,/ScratchShowVersion,false", "POST,/ScratchDeleteVersion,false"})
    void shouldAnswerNotFound_whenTheVersionIsOfAnotherUserOrGone(String method, String address, boolean exists)
            throws Exception {
        ScratchPad foreign = version(7, OTHER_USER, "FAKE note");
        when(scratchPadDao.find(7)).thenReturn(exists ? foreign : null);
        MockHttpServletRequest request = withId(pages.signedIn(method, address));
        request.setParameter("providerNo", OTHER_USER);

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(request.getAttribute("version")).isNull();
        assertThat(foreign.isStatus()).isTrue();
        verify(scratchPadDao, never()).merge(any());
    }

    @Test
    void shouldListTheNextVersions_whenTheDayIsStillTheSame() throws Exception {
        when(scratchPadDao.findDateSummaryPageByProviderNo(USER, 50, 200, "2026-08-01")).thenReturn(
                new ScratchPadHistoryPage(List.of(summary(10), new ScratchPadVersionSummary(9, null)), true, "2026-08-01"));

        assertThat(pages.send(list("50", "200", "2026-08-01")).getContentAsString()).isEqualTo("""
                {"success":true,"versions":[{"id":"10","label":"2026-08-01 10:00:00"},{"id":"9","label":""}],\
                "hasMore":true,"historyDay":"2026-08-01","historyReset":false,"nextOffset":52}""");
    }

    @Test
    void shouldBeginTheListAgain_whenTheDayHasChanged() throws Exception {
        when(scratchPadDao.findDateSummaryPageByProviderNo(USER, 50, 50, "2026-08-01")).thenReturn(
                new ScratchPadHistoryPage(List.of(summary(10)), false, "2026-08-02"));

        JsonNode answer = json(pages.send(list("50", "50", "2026-08-01")));

        assertThat(answer.required("historyDay").textValue()).isEqualTo("2026-08-02");
        assertThat(answer.required("historyReset").booleanValue()).isTrue();
        assertThat(answer.required("nextOffset").intValue()).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"-1,50,2026-08-01", "0,0,2026-08-01", "0,201,2026-08-01", "abc,50,2026-08-01", "0,50,"})
    void shouldListNothing_whenAValueIsMissingOrOutOfRange(String offset, String limit, String day) throws Exception {
        assertThat(pages.send(list(offset, limit, day)).getStatus()).isEqualTo(400);

        verifyNoInteractions(scratchPadDao);
    }

    private MockHttpServletRequest save(String id, String text) {
        MockHttpServletRequest request = pages.signedIn("POST", "/Scratch");
        set(request, "id", id);
        set(request, "scratchpad", text);
        return request;
    }

    private MockHttpServletRequest list(String offset, String limit, String historyDay) {
        MockHttpServletRequest request = pages.signedIn("GET", "/ScratchListVersions");
        set(request, "offset", offset);
        set(request, "limit", limit);
        set(request, "historyDay", historyDay);
        return request;
    }

    private static MockHttpServletRequest withId(MockHttpServletRequest request) {
        request.setParameter("id", "7");
        return request;
    }

    private static void set(MockHttpServletRequest request, String name, String value) {
        if (value != null) {
            request.setParameter(name, value);
        }
    }

    private static ScratchPad version(int id, String providerNo, String text) {
        ScratchPad version = new ScratchPad();
        version.setId(id);
        version.setProviderNo(providerNo);
        version.setText(text);
        version.setDateTime(Timestamp.valueOf("2026-08-01 10:00:00"));
        return version;
    }

    private static ScratchPadVersionSummary summary(int id) {
        return new ScratchPadVersionSummary(id, Timestamp.valueOf("2026-08-01 10:00:00"));
    }

    private static JsonNode json(MockHttpServletResponse response) throws Exception {
        return new ObjectMapper().readTree(response.getContentAsString());
    }
}
