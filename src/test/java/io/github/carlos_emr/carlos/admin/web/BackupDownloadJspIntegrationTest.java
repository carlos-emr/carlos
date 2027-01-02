/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.service.BackupFileLoader;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("admin")
@DisplayName("Page Database/Document Download")
class BackupDownloadJspIntegrationTest {

    @TempDir
    static Path pages;
    private static JspRenderServer server;

    @TempDir
    private Path directory;
    private String configuredBefore;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        server = JspRenderServer.builder(pages)
                .jsp("/WEB-INF/jsp/admin/adminbackupdownload.jsp")
                .grantRole("doctor", "x", rights)
                .controller(BackupDownloadController.class, () -> new BackupDownloadController(new BackupFileLoader()))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void rememberTheProperty() {
        configuredBefore = CarlosProperties.getInstance().getProperty("backup_path");
        configure(directory.toString());
    }

    @AfterEach
    void restoreTheProperty() {
        configure(configuredBefore);
    }

    private static void configure(String path) {
        if (path == null) {
            CarlosProperties.getInstance().remove("backup_path");
        } else {
            CarlosProperties.getInstance().setProperty("backup_path", path);
        }
    }

    private static Document open() throws Exception {
        return server.open("/admin/ViewAdminBackupDownload")
                .render(setup -> PageServletFixture.signIn(setup.getSession())).assertOk().document();
    }

    private void store(String name, int size, String time) throws Exception {
        Path file = Files.write(directory.resolve(name), new byte[size]);
        Files.setLastModifiedTime(file, FileTime.from(Instant.parse(time)));
    }

    @Test
    void shouldListTheBackups_newestFirst() throws Exception {
        store("FAKE-old.sql", 10, "2026-01-01T00:00:00Z");
        store("FAKE-new & <b>.sql", 2048, "2026-02-01T00:00:00Z");
        store(".FAKE-hidden", 1, "2026-03-01T00:00:00Z");
        Files.createDirectory(directory.resolve("FAKE-directory"));

        Document page = open();

        assertThat(page.select("tbody a").eachText()).containsExactly("FAKE-new & <b>.sql", "FAKE-old.sql");
        assertThat(page.select("tbody a").eachAttr("href")).containsExactly(
                "/carlos/servlet/BackupDownload?filename=FAKE-new%20%26%20%3Cb%3E.sql",
                "/carlos/servlet/BackupDownload?filename=FAKE-old.sql");
        assertThat(page.select("tbody td[title]").eachAttr("title")).containsExactly("2048 bytes", "10 bytes");
        assertThat(page.select("tbody td[title]").eachText()).containsExactly("2 KB", "10 bytes");
    }

    @Test
    void shouldSayThatThePropertyIsMissing_withoutADirectory() throws Exception {
        configure(null);

        assertThat(open().expectFirst(".alert-danger").text()).contains("backup_path missing in properties");
    }

    @Test
    void shouldSayThatTheDirectoryIsMissing_whenItDoesNotExist() throws Exception {
        configure(directory.resolve("FAKE-missing").toString());

        assertThat(open().expectFirst(".alert-danger").text()).contains("Backup directory not found");
    }

    @Test
    void shouldSayThatThereAreNoFiles_whenTheDirectoryIsEmpty() throws Exception {
        assertThat(open().expectFirst(".alert-danger").text())
                .contains("No files found in " + directory + ". Please correct backup_path.");
    }
}
