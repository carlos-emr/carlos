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
import ca.ontario.health.edt.ResourceAccess;
import ca.ontario.health.edt.TypeListData;
import ca.ontario.health.edt.TypeListResult;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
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

/** The older form stages a local file in the mailbox. Neither action may contact the Ministry. */
@Tag("integration")
@Tag("mcedt")
class McedtOlderUploadJspIntegrationTest {
    private static final String LIST = "/mcedt/uploads";
    private static final String ADD = "/mcedt/addUpload";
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
        when(rights.hasPrivilege(any(), eq(McedtSecurity.PRIVILEGE), eq("r"), isNull(String.class))).thenReturn(true);
        when(rights.hasPrivilege(any(), eq(McedtSecurity.PRIVILEGE), eq("w"), isNull(String.class))).thenReturn(true);
        server = JspRenderServer.builder(base)
                .bean(SecurityInfoManager.class, rights)
                .bean(UserPropertyDAO.class, mock(UserPropertyDAO.class))
                .controller(UploadController.class, UploadController::new)
                .controller(io.github.carlos_emr.carlos.integration.mcedt.mailbox.UploadController.class,
                        io.github.carlos_emr.carlos.integration.mcedt.mailbox.UploadController::new)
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
                    case ADD -> request.getRequestDispatcher(ADD).forward(request, response);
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
        var type = new TypeListData();
        type.setResourceType("CL");
        type.setDescriptionEn("FAKE claim");
        type.setAccess(ResourceAccess.UPLOAD);
        var types = new TypeListResult();
        types.getData().add(type);
        return page.render(request -> {
            request.setAttribute(SETTINGS, properties);
            request.setAttribute(DELEGATE, delegate);
            request.getSession().setAttribute(McedtConstants.SESSION_KEY_TYPE_LIST, types);
        }).assertOk().document();
    }

    private FormElement olderForm() throws Exception {
        Document page = render(server.open(OFFLINE + LIST).post().parameter("method", "addNew"));
        FormElement form = (FormElement) page.expectFirst("form#form");
        assertThat(form.attr("action")).isEqualTo(CONTEXT_PATH + ADD);
        assertThat(form.attr("method")).isEqualToIgnoringCase("post");
        assertThat(form.attr("enctype")).isEqualTo("multipart/form-data");
        assertThat(form.select("select[name=resourceType] option").eachAttr("value")).containsExactly("CL");
        form.expectFirst("input[name=description]").val("FAKE description");
        return form;
    }

    /** Send the successful controls as rendered, including the operation and the original file field name. */
    private Document create(String name) throws Exception {
        FormElement form = olderForm();
        String field = form.expectFirst("input[type=file]").attr("name");
        assertThat(field).isEqualTo("content");
        var post = server.open(OFFLINE + form.attr("action").substring(CONTEXT_PATH.length()));
        for (var control : form.formData()) {
            if (!control.key().equals(field)) post.parameter(control.key(), control.value());
        }
        return render(post.file(field, name, "application/octet-stream", CONTENT));
    }

    @Test
    void shouldStageTheSelectedFileAndListIt_whenCreatingFromTheOlderForm() throws Exception {
        Document result = create(CLAIM);
        try (var files = Files.list(outbox)) {
            assertThat(files).containsExactly(outbox.resolve(CLAIM));
        }
        assertThat(Files.readAllBytes(outbox.resolve(CLAIM))).isEqualTo(CONTENT.getBytes(StandardCharsets.UTF_8));
        assertThat(result.select("a.selected[href='#upload']")).hasSize(1);
        assertThat(result.select("#upload input[name=choice]").eachAttr("value")).containsExactly(CLAIM);
        assertThat(result.select("#upload .alert-info").text()).contains(CLAIM);
        assertThat(result.select(".alert-danger")).isEmpty();
    }

    @Test
    void shouldReturnToTheOlderListWithoutPosting_whenCancelled() throws Exception {
        var cancel = olderForm().expectFirst("a[href]");
        assertThat(cancel.text()).isEqualTo("Cancel");
        assertThat(cancel.hasAttr("onclick")).isFalse();
        assertThat(cancel.attr("href")).isEqualTo(CONTEXT_PATH + LIST);
        Document result = render(server.open(OFFLINE + cancel.attr("href").substring(CONTEXT_PATH.length())));
        assertThat(result.expectFirst("form#form").attr("action")).isEqualTo(CONTEXT_PATH + LIST);
        assertThat(result.select("button[onclick*=addNew]").eachText()).containsExactly("Add File");
        assertThat(outbox).isEmptyDirectory();
    }

    @Test
    void shouldExplainTheRefusalAndOfferRetry_whenTheFileIsUnsupported() throws Exception {
        Document result = create("FAKE.txt");
        assertThat(result.select(".alert-danger").text()).contains("FAKE.txt", "not a supported file");
        assertThat(result.expectFirst("form#formAddUpload").attr("action")).isEqualTo(CONTEXT_PATH + ADD);
        assertThat(result.select("input[type=file][name=addUploadFile]")).hasSize(1);
        assertThat(outbox).isEmptyDirectory();
    }
}
