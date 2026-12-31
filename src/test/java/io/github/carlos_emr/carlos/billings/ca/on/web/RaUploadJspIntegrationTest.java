/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnRaViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnRaService;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaImportService;
import io.github.carlos_emr.carlos.billings.ca.on.service.RaAlreadyImportedException;
import io.github.carlos_emr.carlos.billings.ca.on.service.RaUploadImportService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnRaViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The upload of a remittance advice through a real server: a browser's form, the page servlet, the files on the disk and the
 * page. Only the database is a mock.
 */
@Tag("integration")
@Tag("billing")
class RaUploadJspIntegrationTest {

    private static final String UPLOAD = "/billing/CA/ON/RaUpload";
    private static final String CONTENT = "HR1 FAKE remittance\r\nHR9";
    private static final List<String> SETTINGS =
            List.of("DOCUMENT_DIR", "ONEDT_INBOX", "ONEDT_ARCHIVE", "moh_file_management_enabled");

    private static final SecurityInfoManager RIGHTS = mock(SecurityInfoManager.class);
    private static final BillingOnRaService IMPORTS = mock(BillingOnRaService.class);
    private static final OnRaViewModelAssembler ADVICES = mock(OnRaViewModelAssembler.class);
    private static JspRenderServer server;

    private final Map<String, String> settingsBefore = new HashMap<>();
    @TempDir
    private Path files;
    private Path documents;
    private Path inbox;

    @BeforeAll
    static void start(@TempDir Path base) throws Exception {
        RaUploadController controller =
                new RaUploadController(new RaUploadImportService(new OnRaImportService(IMPORTS)), ADVICES, RIGHTS);
        server = JspRenderServer.builder(base).bean(SecurityInfoManager.class, RIGHTS)
                .controller(RaUploadController.class, () -> controller).start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void setUp() throws IOException {
        reset(RIGHTS, IMPORTS, ADVICES);
        when(RIGHTS.hasPrivilege(any(), eq("_admin.billing"), eq("w"), isNull())).thenReturn(true);
        when(RIGHTS.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(true);
        when(ADVICES.assemble(any(), any())).thenReturn(OnRaViewModel.builder().build());
        documents = Files.createDirectory(files.resolve("documents"));
        inbox = Files.createDirectory(files.resolve("inbox"));
        Files.createDirectory(files.resolve("archive"));
        CarlosProperties properties = CarlosProperties.getInstance();
        SETTINGS.forEach(name -> settingsBefore.put(name, properties.getProperty(name)));
        properties.setProperty("DOCUMENT_DIR", documents.toString());
        properties.setProperty("ONEDT_INBOX", inbox.toString());
        properties.setProperty("ONEDT_ARCHIVE", files.resolve("archive").toString());
        properties.setProperty("moh_file_management_enabled", "true");
    }

    @AfterEach
    void tearDown() {
        settingsBefore.forEach((name, value) -> {
            if (value == null) {
                CarlosProperties.getInstance().remove(name);
            } else {
                CarlosProperties.getInstance().setProperty(name, value);
            }
        });
    }

    private static JspRenderServer.Request upload(String name) {
        return server.open(UPLOAD).parameter("Submit", "Create Report").file("file1", name, "application/octet-stream", CONTENT);
    }

    private static String alerts(Document page) {
        return page.select(".alert").text();
    }

    @Test
    void shouldStoreTheFileToTheByteAndImportIt_whenTheFormIsSent() throws Exception {
        Document page = upload("PA1234.001").render(request -> { }).assertOk().document();

        assertThat(Files.readString(documents.resolve("PA1234.001"))).isEqualTo(CONTENT);
        assertThat(Files.readString(inbox.resolve("PA1234.001"))).isEqualTo(CONTENT);
        verify(IMPORTS).importRAFile(documents.resolve("PA1234.001").toString());
        assertThat(alerts(page)).isEmpty();
        assertThat(page.select("table.report-print-table")).hasSize(1);
    }

    @Test
    void shouldWarnThatTheInboxHasNoCopy_whenItCannotBeMade() throws Exception {
        CarlosProperties.getInstance().setProperty("ONEDT_INBOX", files.resolve("missing").toString());

        Document page = upload("PA1234.001").render(request -> { }).assertOk().document();

        verify(IMPORTS).importRAFile(documents.resolve("PA1234.001").toString());
        assertThat(page.select(".alert-danger")).isEmpty();
        assertThat(page.select(".alert-warning")).singleElement().extracting(Element::text).asString()
                .contains("stored for import", "could not be copied to the Ministry inbox folder");
    }

    @Test
    void shouldWarnThatTheInboxHasNoCopy_whenAnotherFileHasTheName() throws Exception {
        Files.writeString(inbox.resolve("PA1234.001"), "FAKE file of the Ministry");

        Document page = upload("PA1234.001").render(request -> { }).assertOk().document();

        verify(IMPORTS).importRAFile(documents.resolve("PA1234.001").toString());
        assertThat(Files.readString(inbox.resolve("PA1234.001"))).isEqualTo("FAKE file of the Ministry");
        assertThat(page.select(".alert-danger")).isEmpty();
        assertThat(page.select(".alert-warning")).singleElement().extracting(Element::text).asString()
                .contains("already holds a different file with the same name", "Do not replace that file");
    }

    @Test
    void shouldStoreNothing_whenTheUserMayNotBill() throws Exception {
        when(RIGHTS.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(false);

        assertThat(upload("PA1234.001").render(request -> { }).status()).isEqualTo(403);

        assertThat(documents).isEmptyDirectory();
        assertThat(inbox).isEmptyDirectory();
        verifyNoInteractions(IMPORTS);
    }

    @Test
    void shouldSayThatTheImportFailed_whenTheReadingFails() throws Exception {
        doThrow(new IllegalStateException("FAKE database failure")).when(IMPORTS).importRAFile(any());

        assertThat(alerts(upload("PA1234.001").render(request -> { }).assertOk().document())).contains("RA import failed")
                .doesNotContain("FAKE database failure");
    }

    @Test
    void shouldRemoveTheCopy_whenTheAdviceWasImportedBefore() throws Exception {
        Files.writeString(documents.resolve("PA0001.001"), CONTENT);
        doThrow(new RaAlreadyImportedException("PA0001.001", "20261115", "123.45")).when(IMPORTS).importRAFile(any());

        Document page = upload("PA1234.001").render(request -> { }).assertOk().document();

        assertThat(alerts(page)).contains("Remittance advice not imported", "20261115", "123.45", "PA0001.001");
        assertThat(documents.resolve("PA1234.001")).doesNotExist();
        assertThat(documents.resolve("PA0001.001")).exists();
    }

    @Test
    void shouldImportAFileOfTheInbox_whenThePageOfTheMinistryFilesNamesIt() throws Exception {
        Files.writeString(inbox.resolve("PA 100%.001"), CONTENT);

        Document page = server.open("/billing/CA/ON/RaImportFromInbox").post().parameter("filename", "PA 100%.001")
                .render(request -> { }).assertOk().document();

        assertThat(alerts(page)).isEmpty();
        verify(IMPORTS).importRAFile(documents.resolve("PA 100%.001").toString());
    }
}
