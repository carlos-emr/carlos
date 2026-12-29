/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.casemgmt.model.ClientImage;
import io.github.carlos_emr.carlos.casemgmt.service.ClientImageManager;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** The upload of a patient's photo from the posted file to the drawn popup. */
@Tag("integration")
@Tag("casemgmt")
class ClientImageUploadJspIntegrationTest {
    private static final String PATIENT = "1001";
    private static final ClientImageManager IMAGES = mock(ClientImageManager.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), eq(Integer.valueOf(PATIENT)))).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .controller(ClientImageController.class, () -> newController(ClientImageController.class))
                .grantRole("doctor", "x", security)
                .bean(ClientImageManager.class, IMAGES)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void forgetEarlierPhotos() {
        reset(IMAGES);
    }

    private static JspRenderServer.RenderedPage upload(String name, String type, String content) throws Exception {
        return send(form().file("clientImage", name, type, content));
    }

    private static JspRenderServer.Request form() {
        return server.open("/ClientImage").parameter("method", "saveImage").parameter("demographicNo", PATIENT);
    }

    private static JspRenderServer.RenderedPage send(JspRenderServer.Request form) throws Exception {
        return form.render(request -> {
            LoggedInInfo login = new LoggedInInfo();
            login.setLoggedInProvider(new Provider("999998"));
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
        });
    }

    /** Both files are refused before the controller runs; the popup stays with its patient. */
    @ParameterizedTest
    @CsvSource({"FAKE.jpg, image/jpeg, '', The file \"FAKE.jpg\" is empty.",
            "FAKE.png, image/png, FAKE, Only GIF and JPG image types are allowed for the client photo."})
    void shouldSayWhyAndKeepThePatient_whenThePhotoIsRefused(String name, String type, String content, String reason)
            throws Exception {
        JspRenderServer.RenderedPage answer = upload(name, type, content);

        assertThat(answer.status()).isEqualTo(400);
        assertThat(answer.failure()).isEmpty();
        Document page = answer.document();
        assertThat(page.select(".alert-danger ul.errorMessage li").eachText()).containsExactly(reason);
        assertThat(page.select("form input[name=demographicNo]").eachAttr("value")).containsExactly(PATIENT, PATIENT);
        assertThat(page.select("script").html()).doesNotContain("opener.location.reload()");
        verifyNoInteractions(IMAGES);
    }

    @Test
    void shouldCloseTheWindow_afterThePhotoIsStored() throws Exception {
        assertStored(upload("FAKE.jpg", "image/jpeg", "FAKE photo"));
    }

    /** The name decides what kind of picture is stored. Only the file itself brings it, whatever else the form says. */
    @ParameterizedTest
    @ValueSource(strings = {"", "FAKE.gif", "FAKE.exe"})
    void shouldKeepTheNameOfTheFile_whenTextFieldsHaveAnother(String text) throws Exception {
        assertStored(send(form().parameter("clientImage", text).parameter("clientImageFileName", text)
                .parameter("ClientImageFileName", text).file("clientImage", "FAKE.jpg", "image/jpeg", "FAKE photo")));
    }

    private static void assertStored(JspRenderServer.RenderedPage answer) {
        Document page = answer.assertOk().document();
        ArgumentCaptor<ClientImage> photo = ArgumentCaptor.forClass(ClientImage.class);
        verify(IMAGES).saveClientImage(photo.capture());
        assertThat(photo.getValue().getDemographic_no()).isEqualTo(Integer.parseInt(PATIENT));
        assertThat(photo.getValue().getImage_type()).isEqualTo("jpeg");
        assertThat(photo.getValue().getImage_data()).isEqualTo("FAKE photo".getBytes(StandardCharsets.UTF_8));
        assertThat(page.select(".alert-danger")).isEmpty();
        assertThat(page.select("script").html()).containsSubsequence("opener.location.reload();", "self.close();");
    }
}
