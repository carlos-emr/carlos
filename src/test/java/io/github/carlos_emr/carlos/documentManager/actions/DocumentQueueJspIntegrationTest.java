/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.nio.file.Path;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.documentManager.DocumentQueueService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("admin")
@DisplayName("Page Add New Queue")
class DocumentQueueJspIntegrationTest {

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_admin"), eq("r"), isNull())).thenReturn(true);
        QueueDao queues = mock(QueueDao.class);
        when(queues.getQueues()).thenReturn(List.of(
                new Hashtable<>(Map.of("id", 1, "queue", "default")), new Hashtable<>(Map.of("id", 2, "queue", "FAKE <b>North</b> & \"South\""))));
        DocumentQueueService queueService = mock(DocumentQueueService.class);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/admin/addQueue.jsp")
                .grantRole("admin", "r", rights)
                .controller(DocumentQueueController.class, () -> new DocumentQueueController(queues, queueService))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldListTheQueues_asTheyAreNamed() throws Exception {
        assertThat(server.open("/admin/ViewAddQueue").render(setup -> {
            PageServletFixture.signIn(setup.getSession());
            setup.getSession().setAttribute("userrole", "admin");
        })
                .assertOk().document().select("ol li").eachText())
                .containsExactly("default", "FAKE <b>North</b> & \"South\"");
    }
}
