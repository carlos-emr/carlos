/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.web;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.lab.service.ProviderLinkingRulesService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("admin")
@DisplayName("Page Provider Linking Rules")
class ProviderLinkingRulesJspIntegrationTest {

    private static final AtomicBoolean ENABLED = new AtomicBoolean();
    private static final AtomicBoolean MAY_CHANGE = new AtomicBoolean();

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_admin"), eq("r"), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenAnswer(call -> MAY_CHANGE.get());
        ProviderLinkingRulesService rules = mock(ProviderLinkingRulesService.class);
        when(rules.isEnabled()).thenAnswer(call -> ENABLED.get());
        doAnswer(call -> {
            ENABLED.set(call.getArgument(1));
            return null;
        }).when(rules).setEnabled(any(), anyBoolean());
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/admin/providerLinkingRules.jsp")
                .grantRole("admin", "x", rights)
                .controller(ProviderLinkingRulesController.class, () -> new ProviderLinkingRulesController(rights, rules))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void setUp() {
        ENABLED.set(false);
        MAY_CHANGE.set(true);
    }

    @Test
    void shouldTurnTheSwitch_onAndOffAgain() throws Exception {
        Document page = answer(server.open("/admin/providerLinkingRules"));
        assertThat(page.select("[name=enabled][checked]")).isEmpty();
        assertThat(page.select("#providerLinkingRulesSaved")).isEmpty();

        page.expectFirst("[name=enabled]").attr("checked", "checked");
        page = save(page);

        assertThat(ENABLED).isTrue();
        assertThat(page.select("[name=enabled][checked]")).hasSize(1);
        assertThat(page.select("#providerLinkingRulesSaved")).hasSize(1);

        page.expectFirst("[name=enabled]").removeAttr("checked");
        save(page);

        assertThat(ENABLED).isFalse();
    }

    @Test
    void shouldShowTheSwitchOnly_toWhoMayOnlyRead() throws Exception {
        ENABLED.set(true);
        MAY_CHANGE.set(false);

        Document page = answer(server.open("/admin/providerLinkingRules"));

        assertThat(page.select("[name=enabled][checked][disabled]")).hasSize(1);
        assertThat(page.select("button[type=submit]")).isEmpty();
    }

    private static Document save(Document page) throws Exception {
        String next = server.press(page.expectFirst("#saveProviderLinkingRules"))
                .render(setup -> PageServletFixture.signIn(setup.getSession())).header("Location").orElseThrow();
        return answer(server.open(next.substring(JspRenderServer.CONTEXT_PATH.length())));
    }

    private static Document answer(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> PageServletFixture.signIn(setup.getSession())).assertOk().document();
    }
}
