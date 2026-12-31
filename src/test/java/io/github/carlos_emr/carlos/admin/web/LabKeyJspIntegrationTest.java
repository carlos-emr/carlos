/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.nio.file.Path;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.admin.service.LabKeyPairService;
import io.github.carlos_emr.carlos.admin.service.LabKeyPairService.ClientKeyStatus;
import io.github.carlos_emr.carlos.admin.service.LabKeyPairService.ClientKeys;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The page of the key pairs, with its form.
 *
 * @since 2026-12-31
 */
@Tag("integration")
@Tag("admin")
@DisplayName("New key pairs for the programs of the labs, in the page")
class LabKeyJspIntegrationTest {

    private static final LabKeyPairService KEYS = mock(LabKeyPairService.class);

    @TempDir
    static Path directory;

    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/admin/keygen/createKey.jsp")
                .grantRole("admin", "x", rights)
                .controller(LabKeyController.class, () -> new LabKeyController(KEYS))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document answer(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> {
            PageServletFixture.signIn(setup.getSession());
            setup.getSession().setAttribute("userrole", "admin");
        }).assertOk().document();
    }

    /** Fills in the form of the page as it stands and presses its button. */
    private static Document create(String name, String type) throws Exception {
        Document page = answer(server.open("/admin/ViewKeygenCreateKey"));
        assertThat(page.expectFirst("#fail").attr("style")).isEqualTo("display:none;");
        assertThat(page.expectFirst("#fail").text()).isEmpty();
        page.expectFirst("#name").val(name);
        page.select("#selection option").removeAttr("selected");
        page.expectFirst("#selection option[value=" + type + "]").attr("selected", "selected");
        return answer(server.press(page.expectFirst("form [type=submit]")));
    }

    @Test
    void shouldShowInRedWhyThereIsNoKeyFile_afterTheFormWasSent() throws Exception {
        when(KEYS.createClientKeys("fake-lab", "GDML")).thenReturn(new ClientKeys(ClientKeyStatus.NAME_TAKEN, null, null));

        Document answer = create("fake-lab", "GDML");

        assertThat(answer.expectFirst("#fail").attr("style")).isEqualTo("display:block;");
        assertThat(answer.expectFirst("#fail span[style='color: red;']").text())
                .isEqualTo("Failed: Key pair has already been created for the service 'fake-lab'");
        assertThat(answer.select("form [type=submit]")).hasSize(1);
    }

    @Test
    void shouldConfirmTheKeyPairOfCarlos_withoutRed() throws Exception {
        when(KEYS.createCarlosKeys()).thenReturn(true);

        Document answer = create("oscar", "ALPHA");

        assertThat(answer.expectFirst("#fail").text()).isEqualTo("CARLOS key pair created successfully");
        assertThat(answer.select("#fail span")).isEmpty();
    }
}
