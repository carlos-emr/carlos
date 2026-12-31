/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.appt.web;

import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.appt.service.AppointmentTypeService;
import io.github.carlos_emr.carlos.commn.dao.AppointmentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.AppointmentType;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The list of appointment types with its form, used as an administrator does. */
@Tag("integration")
@Tag("appointment")
@DisplayName("Page of the appointment types")
class AppointmentTypeListJspIntegrationTest {

    private static final AppointmentTypeDao TYPES = mock(AppointmentTypeDao.class);
    private static final SiteDao SITES = mock(SiteDao.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    private final AppointmentType consult = type(7, "FAKE <b>Consult</b>", 60, "FAKE Closed Site");

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/appointment/appointmentTypeList.jsp")
                .controller(AppointmentTypeController.class, 
                        () -> new AppointmentTypeController(TYPES, SITES, new AppointmentTypeService(TYPES)))
                .bean(SecurityInfoManager.class, security)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void storeTwoTypes() {
        reset(TYPES, SITES);
        when(TYPES.listAll()).thenReturn(List.of(consult, type(8, "FAKE Follow Up", 15, null)));
        // the DAO has a lookup for int, which the editor calls, and one for Integer, which the save calls
        when(TYPES.find(7)).thenReturn(consult);
        when(TYPES.find(Integer.valueOf(7))).thenReturn(consult);
    }

    @Test
    void shouldListTheTypes_belowAnEmptyForm() throws Exception {
        Document page = open("/appointment/appointmentTypeAction");

        assertThat(page.select("tr:has(> th > .delete-appointment-type) > td").eachText())
                .containsExactly("FAKE <b>Consult</b>", "FAKE Follow Up");
        assertThat(page.getElementById("appointmentTypeName").val()).isEmpty();
        assertThat(page.getElementById("appointmentTypeDuration").val()).isEmpty();
        assertThat(page.select("input[name=id]").val()).isEmpty();
        assertThat(page.getElementById("appointmentTypeLocation").tagName()).isEqualTo("input");
    }

    @Test
    void shouldStoreWhatWasTyped_whenATypeIsEdited() throws Exception {
        String edit = open("/appointment/appointmentTypeAction").selectFirst("a:contains(Edit)").attr("href");
        Document editor = open(edit.substring("/carlos".length()));
        assertThat(editor.getElementById("appointmentTypeName").val()).isEqualTo("FAKE <b>Consult</b>");
        assertThat(editor.getElementById("appointmentTypeDuration").val()).isEqualTo("60");
        editor.getElementById("appointmentTypeName").val("FAKE Changed");
        editor.getElementById("appointmentTypeNotes").text("FAKE notes");

        assertThat(press(editor.selectFirst("input[type=submit]")).status()).isEqualTo(302);

        verify(TYPES).merge(consult);
        assertThat(consult.getName()).isEqualTo("FAKE Changed");
        assertThat(consult.getNotes()).isEqualTo("FAKE notes");
        assertThat(consult.getLocation()).isEqualTo("FAKE Closed Site");
    }

    @Test
    void shouldShowTheRefusedValuesAgain_whenATypeCannotBeSaved() throws Exception {
        Document form = open("/appointment/appointmentTypeAction");
        form.getElementById("appointmentTypeName").val("FAKE \"New\"");
        form.getElementById("appointmentTypeDuration").val("30:00");

        Document page = press(form.selectFirst("input[type=submit]")).assertOk().document();

        assertThat(page.select(".errorMessage li").eachText())
                .containsExactly("Duration must be a whole number of minutes between 1 and 1440.");
        assertThat(page.getElementById("appointmentTypeName").val()).isEqualTo("FAKE \"New\"");
        assertThat(page.getElementById("appointmentTypeDuration").val()).isEqualTo("30:00");
    }

    @Test
    void shouldDeleteTheType_ofTheRow() throws Exception {
        when(TYPES.remove(8)).thenReturn(true);
        Document page = open("/appointment/appointmentTypeAction");

        assertThat(press(page.select(".delete-appointment-type button").last()).status()).isEqualTo(302);

        verify(TYPES).remove(8);
    }

    /** The site of a stored type can be closed since. It stays chosen, so that a change of another field keeps it. */
    @Test
    void shouldOfferTheStoredSite_whenItIsClosed() throws Exception {
        CarlosProperties.getInstance().setProperty("multisites", "on");
        try {
            Site open = new Site();
            open.setName("FAKE Open Site");
            when(SITES.getAllActiveSites()).thenReturn(List.of(open));

            Element location = open("/appointment/appointmentTypeEdit?no=7").getElementById("appointmentTypeLocation");

            assertThat(location.select("option").eachAttr("value"))
                    .containsExactly("", "FAKE Open Site", "FAKE Closed Site");
            assertThat(location.select("option[selected]").val()).isEqualTo("FAKE Closed Site");
        } finally {
            CarlosProperties.getInstance().remove("multisites");
        }
    }

    private static Document open(String address) throws Exception {
        return server.open(address).render(request -> { }).assertOk().document();
    }

    private static JspRenderServer.RenderedPage press(Element button) throws Exception {
        return server.press(button).render(request -> { });
    }

    private static AppointmentType type(int id, String name, int duration, String location) {
        AppointmentType type = new AppointmentType();
        ReflectionTestUtils.setField(type, "id", id);
        type.setName(name);
        type.setDuration(duration);
        type.setLocation(location);
        return type;
    }
}
