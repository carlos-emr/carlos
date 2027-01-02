/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.www;

import java.nio.file.Path;
import java.util.ArrayList;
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

import io.github.carlos_emr.carlos.admin.service.IssueEditorService;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.services.IssueAdminManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("admin")
@DisplayName("Pages of the issue editor")
class IssueAdminJspIntegrationTest {
    private static final String DESCRIPTION = "FAKE \"issue\" & <b>";
    private static final List<Issue> STORED = new ArrayList<>();

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static volatile String session;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        IssueAdminManager issues = mock(IssueAdminManager.class);
        when(issues.getIssueAdmins()).thenAnswer(_ -> List.copyOf(STORED));
        when(issues.getIssueAdmin(anyString())).thenAnswer(call -> STORED.stream()
                .filter(issue -> issue.getId().toString().equals(call.getArgument(0))).findFirst().orElse(null));
        when(issues.findCandidatesByCode(anyString())).thenAnswer(call -> STORED.stream()
                .filter(issue -> issue.getCode().equals(call.getArgument(0))).toList());
        when(issues.saveIssueAdmin(any())).thenAnswer(call -> {
            Issue issue = call.getArgument(0);
            if (issue.getId() == null) {
                issue.setId(77L);
                STORED.add(issue);
            }
            return issue;
        });
        SecRoleDao roles = mock(SecRoleDao.class);
        when(roles.findAllNames()).thenReturn(List.of("doctor", "FAKE \"role\""));
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/admin/issues/issueAdminList.jsp", "/WEB-INF/jsp/admin/issues/issueAdminForm.jsp")
                .grantRole("doctor", "x", rights)
                .controller(IssueAdminController.class, () -> new IssueAdminController(new IssueEditorService(issues, roles), rights))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void storeOneOfEachKind() {
        session = null;
        STORED.clear();
        STORED.add(issue(12, "FAKE12", Issue.CUSTOM_ISSUE));
        STORED.add(issue(55, "250", "icd9"));
    }

    private static Issue issue(long id, String code, String type) {
        Issue issue = new Issue();
        issue.setId(id);
        issue.setCode(code);
        issue.setDescription(DESCRIPTION);
        issue.setRole("FAKE \"role\"");
        issue.setType(type);
        return issue;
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

    private static Document follow(Element link) throws Exception {
        return answer(server.open(link.attr("href").substring(JspRenderServer.CONTEXT_PATH.length())));
    }

    /** Presses the button, expects that the browser is sent on, and returns the page it gets then. */
    private static Document pressAndFollow(Element button) throws Exception {
        var answer = send(server.press(button));
        assertThat(answer.status()).isEqualTo(302);
        return answer(server.open(answer.header("Location").orElseThrow().substring(JspRenderServer.CONTEXT_PATH.length())));
    }

    private static Element saveButton(Document form) {
        return form.selectFirst("form button[type=submit]");
    }

    @Test
    void shouldOfferEditForTheIssuesOfTheClinicOnly_inTheList() throws Exception {
        Document page = answer(server.open("/issueAdmin"));

        var rows = page.select("tbody tr");
        assertThat(rows.get(0).select("td").eachText()).containsExactly("FAKE12", DESCRIPTION, "FAKE \"role\"", "Custom", "Edit");
        assertThat(rows.get(1).select("td").eachText()).startsWith("250", DESCRIPTION, "FAKE \"role\"", "icd9");
        assertThat(rows.get(1).select("a")).isEmpty();
        assertThat(page.select("tbody b")).isEmpty();
    }

    @Test
    void shouldStoreAndListANewIssue_fromTheEmptyForm() throws Exception {
        Document form = follow(answer(server.open("/issueAdmin")).selectFirst("a.btn-primary"));
        assertThat(form.select("h4").text()).isEqualTo("Add Issue");
        form.selectFirst("[name=code]").attr("value", "FAKE77");
        form.selectFirst("[name=description]").attr("value", DESCRIPTION);
        form.select("[name=role] option").removeAttr("selected");
        form.select("[name=role] option").last().attr("selected", "selected");

        pressAndFollow(saveButton(form));
        Document page = pressAndFollow(saveButton(form));

        assertThat(STORED).hasSize(3);
        assertThat(page.select(".alert-success").text()).isEqualTo("Issue has been saved successfully.");
        assertThat(page.select("tbody tr").last().select("td").eachText())
                .containsExactly("FAKE77", DESCRIPTION, "FAKE \"role\"", "Custom", "Edit");
    }

    @Test
    void shouldChangeTheStoredIssue_fromItsForm() throws Exception {
        Document form = follow(answer(server.open("/issueAdmin")).selectFirst("tbody a"));
        assertThat(form.select("h4").text()).isEqualTo("Edit Issue");
        assertThat(form.select("[name=id], [name=code], [name=description]").eachAttr("value"))
                .containsExactly("12", "FAKE12", DESCRIPTION);
        assertThat(form.select("[name=role] option[selected]").eachText()).containsExactly("FAKE \"role\"");
        form.selectFirst("[name=description]").attr("value", "FAKE changed");

        pressAndFollow(saveButton(form));

        assertThat(STORED).hasSize(2);
        assertThat(STORED.getFirst().getDescription()).isEqualTo("FAKE changed");
    }

    @Test
    void shouldShowTheRefusedFormAgain_withTheReason() throws Exception {
        Document form = answer(server.open("/issueAdminEdit"));
        form.selectFirst("[name=code]").attr("value", "FAKE12");
        form.selectFirst("[name=description]").attr("value", DESCRIPTION);
        form.select("[name=role] option").removeAttr("selected");
        form.select("[name=role] option").get(1).attr("selected", "selected");

        Document again = answer(server.press(saveButton(form)));

        assertThat(again.select(".alert-danger").text()).isEqualTo("Issue code already exists.");
        assertThat(again.select("[name=code], [name=description]").eachAttr("value")).containsExactly("FAKE12", DESCRIPTION);
        assertThat(again.select("[name=role] option[selected]").eachText()).containsExactly("doctor");
    }
}
