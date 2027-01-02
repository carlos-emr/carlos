/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.appt.status.web;

import io.github.carlos_emr.carlos.appt.status.service.AppointmentStatusMgr;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The list and the editor of the appointment statuses from the request to the drawn page: what a user
 * reads after a change and after a refusal, and what the editor still holds.
 */
@Tag("integration")
@Tag("appointment")
class AppointmentStatusJspIntegrationTest {
    private static final AppointmentStatusMgr STATUSES = mock(AppointmentStatusMgr.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/appointment/appointmentstatussetting.jsp",
                        "/WEB-INF/jsp/appointment/appointmentstatusedit.jsp")
                .controller(AppointmentStatusController.class, () -> new AppointmentStatusController(STATUSES))
                .grantRole("admin", "x", security)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void storeTwoStatuses() {
        reset(STATUSES);
        AppointmentStatus fixed = status(1, "t", "FAKE To do", "#FDFEC7", 0);
        AppointmentStatus own = status(13, "a", "FAKE <b>Own</b>", "3ea4e1", 1);
        when(STATUSES.getAllStatus()).thenReturn(List.of(fixed, own));
        when(STATUSES.checkStatusUsuage(any())).thenReturn(-1);
        when(STATUSES.getStatus(1)).thenReturn(fixed);
        when(STATUSES.getStatus(13)).thenReturn(own);
    }

    private static AppointmentStatus status(int id, String code, String description, String colour, int editable) {
        AppointmentStatus status = new AppointmentStatus();
        status.setId(id);
        status.setStatus(code);
        status.setDescription(description);
        status.setColor(colour);
        status.setActive(1);
        status.setEditable(editable);
        return status;
    }

    private static Document open(String address) throws Exception {
        return answer(server.open(address), "en");
    }

    private static Document answer(JspRenderServer.Request request, String language) throws Exception {
        return request.header("Accept-Language", language).render(sent -> {
            sent.getSession().setAttribute("userrole", "admin");
            sent.getSession().setAttribute("user", "999998");
        }).assertOk().document();
    }

    @Test
    void shouldConfirmTheChange_aboveTheList() throws Exception {
        Document list = open("/appointment/apptStatusSetting");

        Document page = answer(server.press(list.selectFirst("form:has(input[name=id][value=13]) button")), "en");

        verify(STATUSES).changeStatus(13, 0);
        assertThat(page.select("ul.actionMessage li").eachText())
                .containsExactly("Appointment status availability updated.");
        assertThat(page.select("ul.errorMessage")).isEmpty();
        assertThat(page.select("td").eachText()).contains("FAKE To do", "FAKE <b>Own</b>");
    }

    @Test
    void shouldResetAllStatuses_whenTheLinkAboveTheListIsPressed() throws Exception {
        Document list = open("/appointment/apptStatusSetting");

        Document page = answer(server.press(list.selectFirst(".status-reset button")), "en");

        verify(STATUSES).reset();
        assertThat(page.select("ul.actionMessage li")).hasSize(1);
    }

    @Test
    void shouldSayWhy_whenTheStatusCannotBeSwitchedOff() throws Exception {
        assertThat(open("/appointment/apptStatusSetting").select("form:has(input[name=id][value=1])")).isEmpty();

        Document page = answer(server.open("/appointment/apptStatusSettingSetActive").post()
                .parameter("id", "1").parameter("active", "0"), "en");

        verify(STATUSES, never()).changeStatus(anyInt(), anyInt());
        assertThat(page.select("ul.errorMessage li").eachText())
                .containsExactly("The selected appointment status cannot be enabled or disabled.");
        assertThat(page.select("ul.actionMessage")).isEmpty();
    }

    @Test
    void shouldSayWhyInTheUsersLanguage_whenTheStatusIsGone() throws Exception {
        Document page = answer(server.open("/appointment/apptStatusSettingEdit?id=99"), "fr-CA");

        assertThat(page.select("ul.errorMessage li").eachText())
                .containsExactly("Le statut de nomination s\u00e9lectionn\u00e9 n'existe plus.");
        assertThat(page.select("td").eachText()).contains("FAKE To do");
    }

    @Test
    void shouldStoreTheTypedValues_whenTheEditorIsSent() throws Exception {
        Document editor = openEditor(13);
        editor.getElementById("apptDesc").val("FAKE new");
        editor.getElementById("apptColor").val("#ABCDEF");
        editor.getElementById("replaceLegacyColor").attr("checked", true);

        Document page = answer(server.press(editor.selectFirst("input[type=submit]")), "en");

        verify(STATUSES).modifyStatus(13, "FAKE new", "#ABCDEF");
        assertThat(page.select("ul.actionMessage li")).hasSize(1);
    }

    @Test
    void shouldKeepWhatWasTyped_whenTheNewValuesAreRefused() throws Exception {
        String tooLong = "FAKE \"<i>description</i>\" beyond its 30 characters";
        Document editor = openEditor(13);
        editor.getElementById("apptDesc").val(tooLong);
        editor.getElementById("apptColor").val("red");

        Document page = answer(server.press(editor.selectFirst("input[type=submit]")), "en");

        verify(STATUSES, never()).modifyStatus(anyInt(), any(), any());
        assertThat(page.select("ul.errorMessage li").eachText()).containsExactly(
                "Description must be 30 characters or fewer.",
                "Colour must be a six-digit hexadecimal value such as #3ea4e1.");
        assertThat(page.select("input[name=id]").val()).isEqualTo("13");
        assertThat(page.select("#apptStatus").val()).isEqualTo("a");
        assertThat(page.select("#apptDesc").val()).isEqualTo(tooLong);
        assertThat(page.select("#old_color").val()).isEqualTo("3ea4e1");
        assertThat(page.select("#apptColor").val()).isEqualTo("red");
        assertThat(page.select("form i")).isEmpty();
    }

    /** Only a stored colour that no colour field can show asks whether it may be replaced. */
    @Test
    void shouldAskAboutReplacing_onlyForAStoredColourInTheOldForm() throws Exception {
        assertThat(openEditor(13).select("#replaceLegacyColor")).hasSize(1);

        Document page = openEditor(1);
        assertThat(page.select("#replaceLegacyColor")).isEmpty();
        assertThat(page.select("#apptColor").val()).isEqualTo("#FDFEC7");
        assertThat(page.select("ul.errorMessage, ul.actionMessage")).isEmpty();
    }

    /** Follows the link in the list. */
    private static Document openEditor(int id) throws Exception {
        String link = open("/appointment/apptStatusSetting").select("td a").eachAttr("href").stream()
                .filter(address -> address.endsWith("?id=" + id)).findFirst().orElseThrow();
        return open(link.substring("/carlos".length()));
    }
}
