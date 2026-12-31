/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.mcedt;

import static io.github.carlos_emr.carlos.test.web.JspRenderServer.CONTEXT_PATH;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ca.ontario.health.edt.EDTDelegate;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.integration.mcedt.gate.ViewMcedtFormController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.FormElement;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The older list adds a local file with the form of the mailbox. No step may contact the Ministry. */
@Tag("integration")
@Tag("mcedt")
class McedtOlderUploadJspIntegrationTest {
    private static final String LIST = "/mcedt/uploads";
    private static final String FORM = "/mcedt/openAddUploadMailbox";
    private static final String ADD = "/mcedt/addUpload";
    private static final String MENU = "/mcedt/kaimcedt";
    private static final String OFFLINE = "/fake-mailbox";
    private static final String DELEGATE = McedtOlderUploadJspIntegrationTest.class.getName() + ".delegate";
    private static final String SETTINGS = McedtOlderUploadJspIntegrationTest.class.getName() + ".settings";
    private static final String CLAIM = "HA1234.001";
    private static final String CONTENT = "FAKE claim\r\nFAKE end";
    private static JspRenderServer server;

    @TempDir
    Path outbox;

    @BeforeAll
    static void start(@TempDir Path base) throws Exception {
        var rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_admin.billing"), eq("r"), isNull(String.class))).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_admin.billing"), eq("w"), isNull(String.class))).thenReturn(true);
        server = JspRenderServer.builder(base)
                .bean(SecurityInfoManager.class, rights)
                .bean(UserPropertyDAO.class, mock(UserPropertyDAO.class))
                .controller(UploadController.class, UploadController::new)
                .controller(ViewMcedtFormController.class, ViewMcedtFormController::new)
                .controller(io.github.carlos_emr.carlos.integration.mcedt.mailbox.UploadController.class,
                        io.github.carlos_emr.carlos.integration.mcedt.mailbox.UploadController::new)
                .controller(io.github.carlos_emr.carlos.integration.mcedt.mailbox.ResourceController.class,
                        io.github.carlos_emr.carlos.integration.mcedt.mailbox.ResourceController::new)
                .servlet(OFFLINE + "/*", new OfflineMailbox())
                .start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) server.close();
    }

    /** Mockito static mocks are local to a thread. Scope both to the whole forward on Tomcat's request thread. */
    private static final class OfflineMailbox extends HttpServlet {
        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response)
                throws ServletException, IOException {
            var delegate = (EDTDelegate) request.getAttribute(DELEGATE);
            try (var factory = mockStatic(DelegateFactory.class); var settings = mockStatic(CarlosProperties.class)) {
                settings.when(CarlosProperties::getInstance).thenReturn((CarlosProperties) request.getAttribute(SETTINGS));
                factory.when(DelegateFactory::getEDTDelegateInstance).thenReturn(delegate);
                factory.when(() -> DelegateFactory.getEDTDelegateInstance(any())).thenReturn(delegate);
                switch (request.getPathInfo()) {
                    case LIST -> request.getRequestDispatcher(LIST).forward(request, response);
                    case FORM -> request.getRequestDispatcher(FORM).forward(request, response);
                    case ADD -> request.getRequestDispatcher(ADD).forward(request, response);
                    case MENU -> request.getRequestDispatcher(MENU).forward(request, response);
                    default -> throw new ServletException("Unexpected mailbox address");
                }
                factory.verifyNoInteractions();
                verifyNoInteractions(delegate);
            }
        }
    }

    private Document render(JspRenderServer.Request page) throws Exception {
        // Create the mock on the test thread. A generated proxy must outlive the servlet class loader.
        var delegate = mock(EDTDelegate.class);
        var properties = mock(CarlosProperties.class);
        when(properties.getProperty("ONEDT_OUTBOX", "")).thenReturn(outbox.toString());
        return page.render(request -> {
            request.setAttribute(SETTINGS, properties);
            request.setAttribute(DELEGATE, delegate);
        }).assertOk().document();
    }

    /** The form that "Add File" of the older list opens. */
    private FormElement addForm() throws Exception {
        Document list = render(server.open(OFFLINE + LIST));
        assertThat(list.select("a[href*=mcedt]").eachText()).containsExactly("Add File");
        String link = list.expectFirst("a[href*=mcedt]").attr("href");
        assertThat(link).isEqualTo(CONTEXT_PATH + FORM);

        FormElement form = (FormElement) render(server.open(OFFLINE + FORM)).expectFirst("form");
        assertThat(form.attr("action")).isEqualTo(CONTEXT_PATH + ADD);
        assertThat(form.attr("method")).isEqualToIgnoringCase("post");
        assertThat(form.attr("enctype")).isEqualTo("multipart/form-data");
        return form;
    }

    /** Sends the file under the name of the form's own field, with the operation that the script of the page fills in. */
    private Document create(String name) throws Exception {
        FormElement form = addForm();
        assertThat(form.formData()).extracting(control -> control.key()).containsExactly("method", "addUploadFile");
        return render(server.open(OFFLINE + ADD).parameter("method", "addUpload")
                .file("addUploadFile", name, "application/octet-stream", CONTENT));
    }

    @Test
    void shouldStageTheSelectedFileAndListIt_whenAddingFromTheOlderList() throws Exception {
        Document result = create(CLAIM);
        try (var files = Files.list(outbox)) {
            assertThat(files).containsExactly(outbox.resolve(CLAIM));
        }
        assertThat(Files.readAllBytes(outbox.resolve(CLAIM))).isEqualTo(CONTENT.getBytes(StandardCharsets.UTF_8));
        assertThat(result.select("ul.tabNavigation a.selected").eachText()).containsExactly("Upload");
        assertThat(result.select("#upload input.fileNames").eachAttr("value")).containsExactly(CLAIM);
        assertThat(result.select("#upload .alert-info").text()).contains(CLAIM);
        assertThat(result.select(".alert-danger")).isEmpty();
    }

    @Test
    void shouldShowTheOutboxWithoutPosting_whenCancelled() throws Exception {
        var cancel = addForm().select("button").last();
        assertThat(cancel.text()).isEqualTo("Cancel");
        assertThat(cancel.attr("onclick")).isEqualTo("return cancel();");
        assertThat(outbox).isEmptyDirectory();

        Document result = render(server.open(OFFLINE + MENU).parameter("tab", "upload"));

        assertThat(result.select("ul.tabNavigation a.selected").eachText()).containsExactly("Upload");
        assertThat(result.select("#upload input.fileNames")).isEmpty();
    }

    @Test
    void shouldExplainTheRefusalAndOfferRetry_whenTheFileIsUnsupported() throws Exception {
        Document result = create("FAKE.txt");
        assertThat(result.select(".alert-danger").text()).contains("FAKE.txt", "not a supported file");
        assertThat(result.expectFirst("form").attr("action")).isEqualTo(CONTEXT_PATH + ADD);
        assertThat(result.select("input[type=file][name=addUploadFile]")).hasSize(1);
        assertThat(outbox).isEmptyDirectory();
    }
}
