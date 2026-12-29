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
                .controller(AppointmentStatusController.class, () -> new AppointmentStatusController(security, STATUSES))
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

    /** Sends the names and values as the page's own forms do. */
    private static Document post(String language, String... fields) throws Exception {
        JspRenderServer.Request form = server.open("/appointment/apptStatusSetting").post()
                .header("Accept-Language", language);
        for (int field = 0; field < fields.length; field += 2) {
            form.parameter(fields[field], fields[field + 1]);
        }
        return form.render(request -> {
            request.getSession().setAttribute("userrole", "admin");
            request.getSession().setAttribute("user", "999998");
        }).assertOk().document();
    }

    @Test
    void shouldConfirmTheChange_aboveTheList() throws Exception {
        Document page = post("en", "dispatch", "changestatus", "id", "13", "active", "0");

        verify(STATUSES).changeStatus(13, 0);
        assertThat(page.select("ul.actionMessage li").eachText())
                .containsExactly("Appointment status availability updated.");
        assertThat(page.select("ul.errorMessage")).isEmpty();
        assertThat(page.select("td").eachText()).contains("FAKE To do", "FAKE <b>Own</b>");
    }

    @Test
    void shouldSayWhy_whenTheStatusCannotBeSwitchedOff() throws Exception {
        Document page = post("en", "dispatch", "changestatus", "id", "1", "active", "0");

        verify(STATUSES, never()).changeStatus(anyInt(), anyInt());
        assertThat(page.select("ul.errorMessage li").eachText())
                .containsExactly("The selected appointment status cannot be enabled or disabled.");
        assertThat(page.select("ul.actionMessage")).isEmpty();
    }

    @Test
    void shouldSayWhyInTheUsersLanguage_whenTheStatusIsGone() throws Exception {
        Document page = post("fr-CA", "dispatch", "modify", "id", "99");

        assertThat(page.select("ul.errorMessage li").eachText())
                .containsExactly("Le statut de nomination s\u00e9lectionn\u00e9 n'existe plus.");
        assertThat(page.select("td").eachText()).contains("FAKE To do");
    }

    @Test
    void shouldKeepWhatWasTyped_whenTheNewValuesAreRefused() throws Exception {
        String tooLong = "FAKE \"<i>description</i>\" beyond its 30 characters";
        Document page = post("en", "dispatch", "update", "id", "13", "apptDesc", tooLong, "apptColor", "red");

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
        assertThat(post("en", "dispatch", "modify", "id", "13").select("#replaceLegacyColor")).hasSize(1);

        Document page = post("en", "dispatch", "modify", "id", "1");
        assertThat(page.select("#replaceLegacyColor")).isEmpty();
        assertThat(page.select("#apptColor").val()).isEqualTo("#FDFEC7");
        assertThat(page.select("ul.errorMessage, ul.actionMessage")).isEmpty();
    }
}
