/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.BackupFileLoader;
import io.github.carlos_emr.carlos.admin.service.BackupFileLoader.BackupFile;
import io.github.carlos_emr.carlos.admin.service.BackupFileLoader.Backups;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Backups of the server")
@Tag("unit")
@Tag("fast")
@Tag("admin")
class BackupDownloadControllerUnitTest extends CarlosUnitTestBase {

    private static final String PAGE = "/admin/ViewAdminBackupDownload";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BackupFileLoader backups = mock(BackupFileLoader.class);
    private PageServletFixture servlet;

    @BeforeEach
    void startServlet() {
        servlet = PageServletFixture.with(rights, BackupDownloadController.class,
                () -> new BackupDownloadController(backups));
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
    }

    private void grant(String object) {
        when(rights.hasPrivilege(any(), eq(object), eq("r"), isNull())).thenReturn(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_admin.backup"})
    void shouldListTheBackups_withEitherRight(String object) throws Exception {
        grant(object);
        Backups stored = new Backups(List.of(new BackupFile("FAKE.sql", 10)), null, "/FAKE");
        when(backups.list()).thenReturn(stored);
        MockHttpServletRequest request = servlet.signedIn("GET", PAGE);

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/adminbackupdownload.jsp");

        assertThat(request.getAttribute("backups")).isSameAs(stored);
    }

    @Test
    void shouldListNothing_withoutTheRight() throws Exception {
        assertThat(servlet.send(servlet.signedIn("GET", PAGE)).getStatus()).isEqualTo(403);

        verifyNoInteractions(backups);
    }

    @Test
    void shouldRefuseAPost_toThePage() throws Exception {
        grant("_admin");

        MockHttpServletResponse response = servlet.send(servlet.signedIn("POST", PAGE));

        assertThat(response.getStatus()).isEqualTo(405);
    }
}
