/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.admin.service.SecurityRecordUpdateService;
import io.github.carlos_emr.carlos.admin.service.SecurityRecordUpdateService.Outcome;
import io.github.carlos_emr.carlos.admin.service.SecurityRecordUpdateService.UpdateResult;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.www.admin.SecurityUpdatePasswordValidator;

/** What an administrator reads after a save of a login record. */
@Tag("integration")
@Tag("admin")
class SecurityUpdateJspIntegrationTest {
    private static final SecurityRecordUpdateService records = mock(SecurityRecordUpdateService.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        UserAdminTargetValidator targets = mock(UserAdminTargetValidator.class);
        when(targets.mayAdministerLogin(any(), any())).thenReturn(true);
        when(targets.mayAdministerProvider(any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .controller(LoginRecordController.class, () -> new LoginRecordController(mock(SecurityDao.class), targets,
                        records, mock(AccountAccessRevocationService.class), mock(LoginSearchViewModelAssembler.class),
                        mock(io.github.carlos_emr.carlos.admin.service.LoginRecordAddService.class),
                        mock(SecurityAddFormViewModelAssembler.class),
                        mock(SecurityEditFormViewModelAssembler.class)))
                .grantRole("admin", "x", security)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    /** Posts the untouched form of login 41, except for the given fields. */
    private static JspRenderServer.RenderedPage save(Map<String, String> changed) throws Exception {
        String unchanged = SecurityUpdatePasswordValidator.UNCHANGED_PASSWORD;
        Map<String, String> form = new HashMap<>(Map.of("security_no", "41", "user_name", "pwlogin",
                "provider_no", "700123", "password", unchanged, "conPassword", unchanged, "pin", "****", "conPin", "****"));
        form.putAll(changed);
        JspRenderServer.Request request = server.open("/admin/SecurityUpdate").post();
        form.forEach(request::parameter);
        return request.render(setup -> {
            setup.getSession().setAttribute("userrole", "admin");
            setup.getSession().setAttribute("user", "999998");
        });
    }

    @Test
    void shouldConfirmTheSave_withTheProviderOfTheLogin() throws Exception {
        when(records.updateAndRevoke(any(), any())).thenReturn(new UpdateResult(Outcome.ALREADY_STORED, false, "700123"));

        assertThat(save(Map.of()).assertOk().document().select("h2").text())
                .isEqualTo("Security Record Updated Successfully ! 700123");
    }

    @ParameterizedTest
    @CsvSource({
            "user_name, not allowed!, User Name must be 1-30 letters or numbers",
            "conPassword, FAKE-other, You have not confirmed your password",
            "pin, 12, PIN must contain four to six digits",
            "security_no, 0, fail to update"
    })
    void shouldNameTheReason_whenAFieldIsRefused(String field, String value, String reason) throws Exception {
        assertThat(save(Map.of(field, value)).assertOk().document().select("h1").text()).contains(reason);
    }

    @Test
    void shouldOfferToReopenTheRecord_whenAnotherAdministratorSavedFirst() throws Exception {
        when(records.updateAndRevoke(any(), any())).thenReturn(new UpdateResult(Outcome.STALE, false, null));

        JspRenderServer.RenderedPage answer = save(Map.of());

        assertThat(answer.status()).isEqualTo(409);
        assertThat(answer.document().select("#securityEditConflict h1").text()).contains("nothing was saved");
        assertThat(answer.document().select("#securityEditConflictReopen").attr("href"))
                .isEqualTo("/carlos/admin/ViewSecurityUpdateSecurity?keyword=41");
    }
}
