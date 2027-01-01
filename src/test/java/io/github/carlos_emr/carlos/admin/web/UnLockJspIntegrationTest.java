/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.web;

import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.admin.service.AccountLockService;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("admin")
@DisplayName("Page that unlocks accounts")
class UnLockJspIntegrationTest {
    private static final String ENTRY = "fake'o\"<b>";

    @TempDir
    static Path directory;
    private static final AccountLockService LOCKS = mock(AccountLockService.class);
    /** What the role holds on every object: {@code x} is every right. */
    private static String privilege;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        Secuserrole role = new Secuserrole();
        role.setRoleName("doctor");
        when(rights.getRoles(any())).thenReturn(List.of(role));
        SecObjPrivilegeDao stored = mock(SecObjPrivilegeDao.class);
        when(stored.findByObjectNames(any())).thenAnswer(call ->
                JspRenderServer.privilegeDaoGranting("doctor", privilege).findByObjectNames(call.getArgument(0)));
        when(LOCKS.listFor(any())).thenReturn(List.of(ENTRY, "192.0.2.2"));
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/admin/unLock.jsp")
                .bean(SecurityInfoManager.class, rights)
                .bean(SecObjPrivilegeDao.class, stored)
                .controller(UnLockController.class, () -> new UnLockController(LOCKS))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void grantEveryRight() {
        privilege = "x";
        when(LOCKS.canUnlock(any())).thenReturn(true);
    }

    private static Document answer(JspRenderServer.Request request, String language) throws Exception {
        return request.header("Accept-Language", language).render(setup -> {
            PageServletFixture.signIn(setup.getSession());
            setup.getSession().setAttribute("userrole", "doctor");
        })
                .assertOk().document();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '#', value = {
            "en | true  | Account unlocked: ",
            "en | false | Account was not in the lock list (it may have already been unlocked): ",
            "fr | true  | Compte déverrouillé : ",
            "pt-BR | true  | Conta desbloqueada: "})
    void shouldNameTheEntry_whenItWasUnlocked(String language, boolean unlocked, String text) throws Exception {
        when(LOCKS.unlock(any(), eq(ENTRY), anyString())).thenReturn(unlocked);
        Document page = answer(server.open("/admin/UnLock"), language);
        assertThat(page.select("select[name=userName] option").eachAttr("value")).containsExactly(ENTRY, "192.0.2.2");
        assertThat(page.select(".alert-success")).isEmpty();

        Document answer = answer(server.press(page.expectFirst("form [type=submit]")), language);

        assertThat(answer.expectFirst(".alert-success").text()).isEqualTo(text.strip() + " " + ENTRY);
        assertThat(answer.select("select[name=userName] option")).hasSize(2);
    }

    @Test
    void shouldOfferTheButton_onlyToThoseWhoMayUnlock() throws Exception {
        assertThat(answer(server.open("/admin/UnLock"), "en").select("form [type=submit]")).hasSize(1);

        privilege = "r";
        when(LOCKS.canUnlock(any())).thenReturn(false);
        Document page = answer(server.open("/admin/UnLock"), "en");

        assertThat(page.select("select[name=userName] option")).hasSize(2);
        assertThat(page.select("form [type=submit]")).isEmpty();
    }
}
