/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Sends a signature stamp the way the browser does. A file that is not an image, or is far too
 * large, is refused with status 400 before the stamp of the provider changes.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("provider")
@DisplayName("Signature stamp upload")
class ProviderSignatureStampUploadUnitTest extends CarlosUnitTestBase {

    private static final String STAMP = UserProperty.CONSULT_SIGNATURE_PREFIX + "999998.png";
    private static final int KILOBYTE = 1024;

    @TempDir
    private Path images;
    private final UserPropertyDAO properties = mock(UserPropertyDAO.class);

    @BeforeEach
    void setUp() {
        registerMock(UserPropertyDAO.class, properties);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        registerMock(SecurityInfoManager.class, security);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NONE", value = {
            "text/plain, 1", "image/svg+xml, 1", "NONE, 1", "image/png, 2049"})
    @DisplayName("should answer 400 and keep the old stamp")
    void shouldRefuseFile_withoutChangingTheStamp(String type, int kilobytes) throws Exception {
        MockHttpServletResponse response = send(type, new byte[kilobytes * KILOBYTE]);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(images).isEmptyDirectory();
        verifyNoInteractions(properties);
    }

    @Test
    @DisplayName("should name the reason for a picture that is only somewhat too large")
    void shouldNameReason_forSlightlyTooLargePicture() throws Exception {
        MockHttpServletResponse response = send("image/png", new byte[2048 * KILOBYTE]);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("{\"success\":false,\"error\":\"File too large\"}");
        assertThat(images).isEmptyDirectory();
        verifyNoInteractions(properties);
    }

    @ParameterizedTest
    @ValueSource(strings = {"image/png", "Image/PNG", "image/png; charset=binary"})
    @DisplayName("should store a picture as the provider's stamp, however its type is written")
    void shouldStoreStamp_forPicture(String type) throws Exception {
        ByteArrayOutputStream picture = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(20, 10, BufferedImage.TYPE_INT_RGB), "png", picture);

        MockHttpServletResponse response = send(type, picture.toByteArray());

        assertThat(response.getContentAsString()).contains("\"success\":true");
        assertThat(ImageIO.read(Files.newInputStream(images.resolve(STAMP))).getWidth()).isEqualTo(20);
        verify(properties).saveProp("999998", UserProperty.PROVIDER_CONSULT_SIGNATURE, STAMP);
    }

    private MockHttpServletResponse send(String type, byte[] file) throws Exception {
        CarlosProperties configuration = mock(CarlosProperties.class);
        when(configuration.getEformImageDirectory()).thenReturn(images.toString());
        try (MockedStatic<CarlosProperties> configured = mockStatic(CarlosProperties.class);
                PageServletFixture pages = PageServletFixture.withRegisteredMocks(ProviderSignatureStampController.class)) {
            configured.when(CarlosProperties::getInstance).thenReturn(configuration);
            MockHttpServletRequest request = pages.signedIn("POST", "/provider/providerSignatureStamp");
            request.setContentType("multipart/form-data; boundary=FAKE");
            request.setContent(form(type, file));
            return pages.send(request);
        }
    }

    private static byte[] form(String type, byte[] file) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        String fields = "--FAKE\r\nContent-Disposition: form-data; name=\"method\"\r\n\r\nupload\r\n"
                + "--FAKE\r\nContent-Disposition: form-data; name=\"image\"; filename=\"FAKE-stamp.png\"\r\n"
                + (type == null ? "" : "Content-Type: " + type + "\r\n") + "\r\n";
        body.writeBytes(fields.getBytes(StandardCharsets.UTF_8));
        body.writeBytes(file);
        body.writeBytes("\r\n--FAKE--\r\n".getBytes(StandardCharsets.UTF_8));
        return body.toByteArray();
    }
}
