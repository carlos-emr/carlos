/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.form.pageUtil.SelectFormsController;
import io.github.carlos_emr.carlos.form.service.EncounterFormMenuPersister;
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

/**
 * Administration, Select Forms. A script puts the panel into {@code #dynamic-content}, so the answer to each of its
 * buttons must itself carry the panel as it looks after the change (issue #3377).
 *
 * @since 2026-12-29
 */
@Tag("integration")
@Tag("form")
@DisplayName("The Select Forms panel")
class SelectFormsPanelIntegrationTest {

    private static final String HIDDEN = "FAKE \"hidden\", <b>& more</b>";

    @TempDir
    private Path directory;
    private JspRenderServer server;

    @BeforeEach
    void startServer() throws Exception {
        List<EncounterForm> forms = List.of(form("FAKE one", 1), form("FAKE two", 2), form(HIDDEN, 0));
        EncounterFormDao dao = mock(EncounterFormDao.class);
        when(dao.findAll()).thenReturn(forms);
        when(dao.findAllForUpdate()).thenReturn(forms);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_form"), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .bean(EncounterFormDao.class, dao)
                .bean(SecurityInfoManager.class, security)
                .controller(SelectFormsController.class,
                        () -> new SelectFormsController(dao, new EncounterFormMenuPersister(dao)))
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
        Document panel = server.open("/form/setupSelect")
                .render(request -> signIn(request.getSession())).assertOk().document();

        assertThat(options(panel, "selectedDeleteTypes")).containsExactly("FAKE one", "FAKE two");
        assertThat(options(panel, "selectedAddTypes")).containsExactly(HIDDEN);
        assertThat(panel.select("select[name=selectedAddTypes] option").text()).isEqualTo(HIDDEN);
        assertThat(panel.select("form#selectForm .function"))
                .extracting(Element::id, button -> button.attr("formaction"))
                .containsExactlyInAnyOrder(tuple("add", "/carlos/form/ShowForms"),
                        tuple("delete", "/carlos/form/HideForms"),
                        tuple("up", "/carlos/form/MoveFormsUp"), tuple("down", "/carlos/form/MoveFormsDown"));
    }

    @Test
    @DisplayName("should answer the Add button with the panel after the change")
    void shouldAnswerWithTheChangedPanel_afterAdd() throws Exception {
        Document panel = press("/form/ShowForms", "selectedAddTypes", HIDDEN);

        assertThat(options(panel, "selectedDeleteTypes")).containsExactly("FAKE one", "FAKE two", HIDDEN);
        assertThat(options(panel, "selectedAddTypes")).isEmpty();
    }

    @Test
    @DisplayName("should answer the Delete button with the panel after the change")
    void shouldAnswerWithTheChangedPanel_afterDelete() throws Exception {
        Document panel = press("/form/HideForms", "selectedDeleteTypes", "FAKE one");

        assertThat(options(panel, "selectedDeleteTypes")).containsExactly("FAKE two");
        assertThat(options(panel, "selectedAddTypes")).containsExactly("FAKE one", HIDDEN);
    }

    @Test
    @DisplayName("should answer the Move Up button with the panel after the change")
    void shouldAnswerWithTheChangedPanel_afterMoveUp() throws Exception {
        Document panel = press("/form/MoveFormsUp", "selectedDeleteTypes", "FAKE two");

        assertThat(options(panel, "selectedDeleteTypes")).containsExactly("FAKE two", "FAKE one");
    }

    @Test
    @DisplayName("should answer the Move Down button with the panel after the change, the form still selected")
    void shouldAnswerWithTheChangedPanel_afterMoveDown() throws Exception {
        Document panel = server.open("/form/MoveFormsDown").post().parameter("selectedDeleteTypes", "FAKE one")
                .parameter("savedDeleteSelection", "FAKE one")
                .render(request -> signIn(request.getSession())).assertOk().document();

        assertThat(options(panel, "selectedDeleteTypes")).containsExactly("FAKE two", "FAKE one");
        assertThat(panel.select("option[selected]")).extracting(Element::val).containsExactly("FAKE one");
    }

    /** As the script of the panel sends it. */
    private Document press(String address, String list, String form) throws Exception {
        return server.open(address).post().header("X-Requested-With", "XMLHttpRequest").parameter(list, form)
                .render(request -> signIn(request.getSession())).assertOk().document();
    }

    private static void signIn(HttpSession session) {
        session.setAttribute("user", "999998");
        LoggedInInfo.setLoggedInInfoIntoSession(session, new LoggedInInfo());
    }
}
