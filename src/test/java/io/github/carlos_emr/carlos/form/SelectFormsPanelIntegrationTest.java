/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.form.pageUtil.FrmSelectController;
import io.github.carlos_emr.carlos.form.pageUtil.FrmSetupSelectController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpSession;
import java.nio.file.Path;
import java.util.List;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Administration, Select Forms. A script loads the panel into {@code #dynamic-content}, so the answer to one of its
 * buttons (a POST to {@code /form/select}) must itself carry the panel as it looks after the change: that page hands
 * over to {@code /form/setupSelect}, which draws it. The answer used to come back empty (issue #3377).
 *
 * @since 2026-12-29
 */
@Tag("integration")
@Tag("form")
@DisplayName("The Select Forms panel")
class SelectFormsPanelIntegrationTest {

    @TempDir
    private Path directory;
    private JspRenderServer server;

    @BeforeEach
    void startServer() throws Exception {
        List<EncounterForm> forms = List.of(form("FAKE one", 1), form("FAKE two", 2), form("FAKE hidden", 0));
        EncounterFormDao dao = mock(EncounterFormDao.class);
        when(dao.findAll()).thenReturn(forms);
        when(dao.findByFormName(anyString())).thenAnswer(call ->
                forms.stream().filter(form -> form.getFormName().equals(call.getArgument(0))).toList());
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_form"), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .bean(EncounterFormDao.class, dao)
                .bean(SecurityInfoManager.class, security)
                .controller(FrmSelectController.class, () -> newController(FrmSelectController.class))
                .controller(FrmSetupSelectController.class, () -> newController(FrmSetupSelectController.class))
                .start();
    }

    @AfterEach
    void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static EncounterForm form(String name, int order) {
        EncounterForm form = new EncounterForm();
        form.setFormName(name);
        form.setDisplayOrder(order);
        return form;
    }

    private static List<String> options(Document panel, String list) {
        return panel.select("select[name=" + list + "] option").stream().map(Element::val).toList();
    }

    @Test
    @DisplayName("should show which forms are offered and which are not")
    void shouldShowThePanel_whenItIsOpened() throws Exception {
        Document panel = server.open("/form/setupSelect").render(request -> signIn(request.getSession())).assertOk().document();

        assertThat(options(panel, "selectedDeleteTypes")).containsExactly("FAKE one", "FAKE two");
        assertThat(options(panel, "selectedAddTypes")).containsExactly("FAKE hidden");
        assertThat(panel.select("form#selectForm").attr("action")).isEqualTo("/carlos/form/select");
    }

    @Test
    @DisplayName("should answer the Add button with the panel after the change")
    void shouldAnswerWithTheChangedPanel_afterAdd() throws Exception {
        Document panel = press("add", "selectedAddTypes", "FAKE hidden");

        assertThat(options(panel, "selectedDeleteTypes")).containsExactly("FAKE one", "FAKE two", "FAKE hidden");
        assertThat(options(panel, "selectedAddTypes")).isEmpty();
    }

    @Test
    @DisplayName("should answer the Delete button with the panel after the change")
    void shouldAnswerWithTheChangedPanel_afterDelete() throws Exception {
        Document panel = press("delete", "selectedDeleteTypes", "FAKE one");

        assertThat(options(panel, "selectedDeleteTypes")).containsExactly("FAKE two");
        assertThat(options(panel, "selectedAddTypes")).containsExactly("FAKE one", "FAKE hidden");
    }

    @Test
    @DisplayName("should answer the Move Up button with the panel after the change")
    void shouldAnswerWithTheChangedPanel_afterMoveUp() throws Exception {
        Document panel = press("up", "selectedDeleteTypes", "FAKE two");

        assertThat(options(panel, "selectedDeleteTypes")).containsExactly("FAKE two", "FAKE one");
    }

    /** As the script of the panel sends it. */
    private Document press(String button, String list, String form) throws Exception {
        return server.open("/form/select").post().header("X-Requested-With", "XMLHttpRequest")
                .parameter("forward", button).parameter(list, form)
                .render(request -> signIn(request.getSession())).assertOk().document();
    }

    private static void signIn(HttpSession session) {
        session.setAttribute("user", "999998");
        LoggedInInfo.setLoggedInInfoIntoSession(session, new LoggedInInfo());
    }
}
