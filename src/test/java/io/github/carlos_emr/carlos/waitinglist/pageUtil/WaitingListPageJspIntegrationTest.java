/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.waitinglist.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.waitinglist.bean.WLPatientWaitingListBean;
import io.github.carlos_emr.carlos.waitinglist.bean.WLWaitingListBeanHandler;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Renders the waiting-list page as {@code WLSetupDisplayWaitingListController} answers an update it did not save. */
@Tag("integration")
@Tag("waitinglist")
@DisplayName("Waiting-list page after a refused update")
class WaitingListPageJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/waitinglist/DisplayWaitingList.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE)
                .bean(WaitingListNameDao.class, mock(WaitingListNameDao.class)).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
    }

    /** The page after the row of patient 102 was posted, with two patients now on the list. */
    private static Document page(Consumer<HttpServletRequest> outcome) throws Exception {
        return server.request(PAGE).post()
                .parameter("wlNoteSelected", "waitingListBean[1].note")
                .parameter("demographicNumSelected", "waitingListBean[1].demographicNo")
                .parameter("waitingListBean[1].demographicNo", "102")
                .render(request -> {
                    var session = request.getSession();
                    session.setAttribute("user", "999998");
                    ProviderPreference preference = new ProviderPreference();
                    preference.setMyGroupNo("FAKE");
                    session.setAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, preference);
                    WLWaitingListBeanHandler list = mock(WLWaitingListBeanHandler.class);
                    when(list.getWaitingList()).thenReturn(List.of(patient("101", "1"), patient("102", "2")));
                    session.setAttribute("waitingList", list);
                    request.setAttribute("WLId", "7");
                    outcome.accept(request);
                }).assertOk().document();
    }

    private static WLPatientWaitingListBean patient(String number, String position) {
        return new WLPatientWaitingListBean(number, "7", position, "FAKE Patient " + number, "", "FAKE saved " + number, "2026-01-05");
    }

    @Test
    void shouldMarkTheDateBoxAndKeepWhatWasTyped_whenTheDateIsRefused() throws Exception {
        Document page = page(request -> {
            request.setAttribute(WLSetupDisplayWaitingListController.NOTE_ERRORS, List.of("FAKE date <refusal>"));
            request.setAttribute(WLSetupDisplayWaitingListController.DATE_REFUSED, Boolean.TRUE);
            request.setAttribute(WLSetupDisplayWaitingListController.NOTE_SUBMITTED, "FAKE typed");
            request.setAttribute(WLSetupDisplayWaitingListController.DATE_SUBMITTED, "05/02/2026");
        });

        assertThat(page.select("[data-carlos-waiting-list-note-error]").text()).isEqualTo("FAKE date <refusal>");
        Element date = page.getElementById("waitingListOnListSince_1");
        assertThat(date.val()).isEqualTo("05/02/2026");
        assertThat(date.attr("aria-invalid")).isEqualTo("true");
        assertThat(page.getElementById(date.attr("aria-describedby")).text()).isEqualTo("FAKE date <refusal>");
        assertThat(page.getElementById("waitingListNote_1").wholeText().strip()).isEqualTo("FAKE typed");
        assertThat(page.getElementById("waitingListOnListSince_0").hasAttr("aria-invalid")).isFalse();
    }

    @Test
    void shouldSayThatThePatientIsOffTheListAndShowTheTypedNote_whenTheEntryIsGone() throws Exception {
        Document page = page(request -> {
            request.setAttribute(WLSetupDisplayWaitingListController.ENTRY_GONE, Boolean.TRUE);
            request.setAttribute(WLSetupDisplayWaitingListController.NOTE_SUBMITTED, "FAKE typed <b>note</b>\nsecond line");
        });

        Element alert = page.selectFirst("[data-carlos-waiting-list-entry-gone]");
        assertThat(alert.attr("role")).isEqualTo("alert");
        assertThat(alert.text()).contains("no longer on this waiting list", "not saved", "FAKE typed <b>note</b>");
        assertThat(alert.select("b")).isEmpty();
        // The rows of the other patients show what is stored.
        assertThat(page.getElementById("waitingListNote_1").wholeText().strip()).isEqualTo("FAKE saved 102");
        assertThat(page.select("[aria-invalid]")).isEmpty();
    }

    @Test
    void shouldShowNoNoteLine_whenTheEntryIsGoneAndNoNoteWasTyped() throws Exception {
        Document page = page(request -> request.setAttribute(WLSetupDisplayWaitingListController.ENTRY_GONE, Boolean.TRUE));

        assertThat(page.selectFirst("[data-carlos-waiting-list-entry-gone]").text()).endsWith("not saved.");
        assertThat(page(request -> { }).select("[role=alert]")).isEmpty();
    }

    @Test
    void shouldSayWhyNothingWasSaved_whenTheMasterRecordPostedAnUnreadableDate() throws Exception {
        Document page = server.request("/WEB-INF/jsp/demographic/demographicupdatearecord.jsp").post().render(request -> {
            request.getSession().setAttribute("user", "999998");
            request.setAttribute("invalidWaitingListDate", Boolean.TRUE);
        }).assertOk().document();

        assertThat(page.select("[role=alert]").text()).contains("Date of Request", "yyyy-mm-dd", "Nothing was saved");
        assertThat(page.select("button[data-record-click=back]")).hasSize(1);
        assertThat(page.select("form")).isEmpty();
    }

    @Test
    void shouldNotMarkTheDateBox_whenOnlyTheNoteIsRefused() throws Exception {
        Document page = page(request -> {
            request.setAttribute(WLSetupDisplayWaitingListController.NOTE_ERRORS, List.of("FAKE note refusal"));
            request.setAttribute(WLSetupDisplayWaitingListController.NOTE_SUBMITTED, "FAKE typed");
            request.setAttribute(WLSetupDisplayWaitingListController.DATE_SUBMITTED, "2026-01-05");
        });

        assertThat(page.getElementById("waitingListNote_1").attr("aria-invalid")).isEqualTo("true");
        assertThat(page.getElementById("waitingListOnListSince_1").hasAttr("aria-invalid")).isFalse();
    }
}
