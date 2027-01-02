/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.www;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.model.SystemMessage;
import io.github.carlos_emr.carlos.managers.ClinicMessageManager;
import io.github.carlos_emr.carlos.managers.ClinicMessageRefusedException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("admin")
@DisplayName("Pages for the clinic messages")
class ClinicMessageJspIntegrationTest {
    private static final String TEXT = "FAKE \"notice\" & <b>";
    private static final List<SystemMessage> STORED = new ArrayList<>();
    private static final List<String> CALLS = new ArrayList<>();
    private static final SiteDao SITES = mock(SiteDao.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static volatile String session;
    private static String multisites;

    @BeforeAll
    static void startServer() throws Exception {
        multisites = CarlosProperties.getInstance().getProperty("multisites");
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        ClinicMessageManager messages = mock(ClinicMessageManager.class);
        when(messages.getMessagesForAdmin(any())).thenAnswer(_ -> List.copyOf(STORED));
        when(messages.getMessageForEdit(any(), anyInt())).thenAnswer(call -> STORED.stream()
                .filter(message -> message.getId().equals(call.getArgument(1))).findFirst().orElse(null));
        when(messages.saveMessage(any(), nullable(Integer.class), nullable(String.class), nullable(Integer.class),
                any(Date.class))).thenAnswer(call -> {
                    if (call.<String>getArgument(2).isBlank()) {
                        throw new ClinicMessageRefusedException("admin.clinicMessages.msgTextRequired");
                    }
                    CALLS.add("save " + call.getArgument(1) + " " + call.getArgument(2) + " " + call.getArgument(3));
                    return null;
                });
        when(messages.expireMessage(any(), anyInt())).thenAnswer(call -> CALLS.add("expire " + call.getArgument(1)));
        when(messages.deleteMessage(any(), anyInt())).thenAnswer(call -> CALLS.add("delete " + call.getArgument(1)));
        when(messages.getSelectableSites(any())).thenAnswer(_ -> List.of(site(10, "FAKE North"), site(20, "FAKE <South>")));
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/admin/messages/clinicMessageList.jsp", "/WEB-INF/jsp/admin/messages/clinicMessageForm.jsp")
                .grantRole("doctor", "x", rights)
                .controller(ClinicMessageController.class,
                        () -> new ClinicMessageController(messages, new ClinicMessageSiteLoader(messages, SITES), rights))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        multisites(multisites);
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void storeTwoMessages() {
        multisites(null);
        session = null;
        CALLS.clear();
        STORED.clear();
        STORED.add(message(5, "2099-02-03 04:05:00", null));
        STORED.add(message(6, "2020-01-01 00:00:00", 10));
    }

    private static void multisites(String value) {
        if (value == null) {
            CarlosProperties.getInstance().remove("multisites");
        } else {
            CarlosProperties.getInstance().setProperty("multisites", value);
        }
    }

    private static SystemMessage message(int id, String expiry, Integer site) {
        SystemMessage message = new SystemMessage();
        message.setId(id);
        message.setMessage(TEXT);
        message.setExpiryDate(java.sql.Timestamp.valueOf(expiry));
        message.setSiteId(site);
        return message;
    }

    private static Site site(int number, String name) {
        Site site = new Site();
        site.setSiteId(number);
        site.setName(name);
        site.setStatus((byte) 1);
        return site;
    }

    /** Sends a request in the session of the one before it. */
    private static JspRenderServer.RenderedPage send(JspRenderServer.Request request) throws Exception {
        if (session != null) {
            request.header("Cookie", "JSESSIONID=" + session);
        }
        return request.header("Accept-Language", "en").render(setup -> {
            PageServletFixture.signIn(setup.getSession());
            setup.getSession().setAttribute("userrole", "doctor");
            session = setup.getSession().getId();
        });
    }

    private static Document answer(JspRenderServer.Request request) throws Exception {
        return send(request).assertOk().document();
    }

    /** Presses the button, expects that the browser is sent on, and returns the page it gets then. */
    private static Document pressAndFollow(Element button) throws Exception {
        var answer = send(server.press(button));
        assertThat(answer.status()).isEqualTo(302);
        return answer(server.open(answer.header("Location").orElseThrow().substring(JspRenderServer.CONTEXT_PATH.length())));
    }

    private static Element button(Document page, String text) {
        List<Element> buttons = page.select("button, a.btn").stream().filter(button -> button.text().equals(text)).toList();
        assertThat(buttons).hasSize(1);
        return buttons.getFirst();
    }

    @Test
    void shouldListEachMessageAsText_withItsStateAndButtons() throws Exception {
        Document page = answer(server.open("/ClinicMessage"));

        var rows = page.select("tbody tr");
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).select("td").eachText()).startsWith(TEXT).contains("2099-02-03 04:05", "Active", "Edit Expire Now Delete");
        assertThat(rows.get(1).select("td").eachText()).startsWith(TEXT).contains("2020-01-01 00:00", "Expired", "Edit Delete");
        assertThat(page.select("tbody b")).isEmpty();
    }

    @Test
    void shouldNameTheSiteOfAMessage_atAClinicWithSites() throws Exception {
        multisites("on");
        when(SITES.getAllSites()).thenReturn(List.of(site(10, "FAKE North")));

        Document page = answer(server.open("/ClinicMessage"));

        assertThat(page.select("thead th").eachText()).containsSequence("Message", "Site", "Created");
        assertThat(page.select("tbody tr td:nth-child(2)").eachText()).containsExactly("All Clinics", "FAKE North");
    }

    @Test
    void shouldEndAMessage_withItsButton() throws Exception {
        Document page = pressAndFollow(button(answer(server.open("/ClinicMessage")), "Expire Now"));

        assertThat(CALLS).containsExactly("expire 5");
        assertThat(page.select(".alert-success").text()).isEqualTo("Clinic message expired.");
    }

    @Test
    void shouldDeleteAMessage_withItsButton() throws Exception {
        STORED.removeFirst();

        Document page = pressAndFollow(button(answer(server.open("/ClinicMessage")), "Delete"));

        assertThat(CALLS).containsExactly("delete 6");
        assertThat(page.select(".alert-success").text()).isEqualTo("Clinic message deleted.");
    }

    @Test
    void shouldStoreWhatTheEmptyFormOffers_afterATextWasEntered() throws Exception {
        Document form = answer(server.open(button(answer(server.open("/ClinicMessage")), "Add Clinic Message").attr("href")
                .substring(JspRenderServer.CONTEXT_PATH.length())));
        assertThat(form.select("h4").text()).isEqualTo("New Clinic Message");
        form.selectFirst("textarea[name=message]").text(TEXT);

        pressAndFollow(button(form, "Save Message"));
        Document page = pressAndFollow(button(form, "Save Message"));

        assertThat(CALLS).containsExactly("save null " + TEXT + " null");
        assertThat(page.select(".alert-success").text()).isEqualTo("Clinic message saved.");
    }

    @Test
    void shouldSendTheNumberAndTheSiteOfTheStoredMessage_fromItsForm() throws Exception {
        multisites("on");
        Document form = answer(server.open("/ClinicMessageEdit").parameter("id", "6"));
        assertThat(form.select("h4").text()).isEqualTo("Edit Clinic Message");
        assertThat(form.select("select[name=siteId] option").eachText()).containsExactly("All Clinics", "FAKE North", "FAKE <South>");
        assertThat(form.select("select[name=siteId] option[selected]").eachText()).containsExactly("FAKE North");
        assertThat(form.select("[name=expiryDate], [name=expiryTime]").eachAttr("value")).containsExactly("2020-01-01", "00:00");

        pressAndFollow(button(form, "Save Message"));

        assertThat(CALLS).containsExactly("save 6 " + TEXT + " 10");
    }

    @Test
    void shouldShowTheRefusedFormAgain_withTheReason() throws Exception {
        Document form = answer(server.open("/ClinicMessageEdit"));
        form.selectFirst("[name=expiryTime]").attr("value", "21:22");

        Document again = answer(server.press(button(form, "Save Message")));

        assertThat(again.select(".alert-danger").text()).isEqualTo("Message text is required.");
        assertThat(again.select("[name=expiryTime]").attr("value")).isEqualTo("21:22");
        assertThat(CALLS).isEmpty();
    }
}
