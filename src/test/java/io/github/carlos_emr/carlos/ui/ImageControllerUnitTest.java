/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.ui;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.model.ClientImage;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.DigitalSignatureUtils;
import java.util.HexFormat;
import org.springframework.core.io.FileSystemResourceLoader;
import org.springframework.mock.web.MockServletContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.provider.CsvSource;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.dao.ClientImageDAO;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletResponse;
import java.awt.image.BufferedImage;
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
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Pictures that are no files")
@Tag("unit")
class ImageControllerUnitTest extends CarlosUnitTestBase {

    private DigitalSignatureManager digitalSignatureManager;
    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private PageServletFixture pages;

    private ClientImageDAO photos;

    @BeforeEach
    void setUp() {
        photos = mock(ClientImageDAO.class);
        digitalSignatureManager = mock(DigitalSignatureManager.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        // These module-mapping fixtures allow the separate record boundary unless a case says otherwise.
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);

        pages = PageServletFixture.with(securityInfoManager, ImageController.class,
                () -> new ImageController(securityInfoManager, photos, digitalSignatureManager));

        // The pictures that stand for a missing one are files of the application.
        var application = new MockServletContext("src/main/webapp", new FileSystemResourceLoader());
        request = new MockHttpServletRequest(application, "GET", "/carlos/imageRenderingServlet");
        request.setContextPath(PageServletFixture.CONTEXT_PATH);
        request.setServletPath("/imageRenderingServlet");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        request.setParameter("source", "signature_stored");
        request.setParameter("digitalSignatureId", "42");
    }

    @AfterEach
    void close() {
        pages.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"png", "jpeg", "gif"})
    void shouldServeOnlyTheConfiguredLogoWithItsImageType(String format, @TempDir Path directory) throws Exception {
        Path logo = directory.resolve("clinic-logo");
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), format, logo.toFile());

        requestClinicLogo(logo.toString());

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getContentType()).isEqualTo("image/" + format + ";charset=UTF-8");
        assertThat(response.getContentAsByteArray()).containsExactly(Files.readAllBytes(logo));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void shouldReturnNotFoundWhenNoClinicLogoIsConfigured(String setting) throws Exception {
        requestClinicLogo(setting);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldReturnNotFoundWhenTheConfiguredLogoIsMissing(@TempDir Path directory) throws Exception {
        requestClinicLogo(directory.resolve("missing.png").toString());

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
    }

    @Test
    void shouldRequireASignedInProviderForTheClinicLogo() throws Exception {
        request.getSession().removeAttribute(new LoggedInInfo().LOGGED_IN_INFO_KEY);
        requestClinicLogo(null);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
    }

    private void requestClinicLogo(String setting) throws Exception {
        request.setParameter("source", "clinic_logo");
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("CLINIC_LOGO_FILE")).thenReturn(setting);
        try (var configuration = mockStatic(CarlosProperties.class)) {
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            response = pages.send(request);
        }
    }

    @Test
    @DisplayName("should render stored consultation signature when consult read is granted for the demographic")
    void shouldRenderConsultSignature_whenConsultReadGrantedForDemographic() throws Exception {
        DigitalSignature metadata = metadata(ModuleType.CONSULTATION, 123);
        DigitalSignature signature = signature();
        when(digitalSignatureManager.getDigitalSignatureMetadata(42)).thenReturn(metadata);
        when(digitalSignatureManager.getDigitalSignature(42)).thenReturn(signature);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, "123"))
                .thenReturn(true);

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getContentType()).isEqualTo("image/jpeg;charset=UTF-8");
        assertThat(response.getContentAsByteArray()).isEqualTo(signature.getSignatureImage());
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, "123");
    }

    @Test
    @DisplayName("should forbid stored consultation signature when consult read is denied for the demographic")
    void shouldForbidConsultSignature_whenConsultReadDeniedForDemographic() throws Exception {
        when(digitalSignatureManager.getDigitalSignatureMetadata(42)).thenReturn(metadata(ModuleType.CONSULTATION, 123));
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, "123"))
                .thenReturn(false);

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(response.getContentAsByteArray()).isEmpty();
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, "123");
        verify(digitalSignatureManager, never()).getDigitalSignature(42);
    }

    @Test
    @DisplayName("should forbid stored consultation signature when demographic context is missing")
    void shouldForbidConsultSignature_whenDemographicContextMissing() throws Exception {
        when(digitalSignatureManager.getDigitalSignatureMetadata(42)).thenReturn(metadata(ModuleType.CONSULTATION, null));

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        verifyNoInteractions(securityInfoManager);
        verify(digitalSignatureManager, never()).getDigitalSignature(42);
    }

    @Test
    @DisplayName("should render stored prescription signature when rx read is granted for the demographic")
    void shouldRenderPrescriptionSignature_whenRxReadGrantedForDemographic() throws Exception {
        DigitalSignature signature = signature();
        when(digitalSignatureManager.getDigitalSignatureMetadata(42)).thenReturn(metadata(ModuleType.PRESCRIPTION, 123));
        when(digitalSignatureManager.getDigitalSignature(42)).thenReturn(signature);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_rx", SecurityInfoManager.READ, "123"))
                .thenReturn(true);

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getContentAsByteArray()).isEqualTo(signature.getSignatureImage());
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_rx", SecurityInfoManager.READ, "123");
    }

    @Test
    @DisplayName("should forbid stored eForm signature when eForm read is denied for the demographic")
    void shouldForbidEformSignature_whenEformReadDeniedForDemographic() throws Exception {
        when(digitalSignatureManager.getDigitalSignatureMetadata(42)).thenReturn(metadata(ModuleType.E_FORM, 123));
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, "123"))
                .thenReturn(false);

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, "123");
        verify(digitalSignatureManager, never()).getDigitalSignature(42);
    }

    @Test
    @DisplayName("should forbid stored signature when module type is missing")
    void shouldForbidStoredSignature_whenModuleTypeMissing() throws Exception {
        when(digitalSignatureManager.getDigitalSignatureMetadata(42)).thenReturn(metadata(null, 123));

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        verifyNoInteractions(securityInfoManager);
        verify(digitalSignatureManager, never()).getDigitalSignature(42);
    }

    @Test
    @DisplayName("should forbid stored signature when logged in info is missing")
    void shouldForbidStoredSignature_whenLoggedInInfoMissing() throws Exception {
        request.getSession().removeAttribute(new LoggedInInfo().LOGGED_IN_INFO_KEY);
        when(digitalSignatureManager.getDigitalSignatureMetadata(42))
                .thenReturn(metadata(ModuleType.CONSULTATION, 123));

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        verifyNoInteractions(securityInfoManager);
        verify(digitalSignatureManager, never()).getDigitalSignature(42);
    }

    @Test
    @DisplayName("should return not found when digital signature id is missing")
    void shouldReturnNotFound_whenDigitalSignatureIdMissing() throws Exception {
        request.removeParameter("digitalSignatureId");

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verifyNoInteractions(digitalSignatureManager, securityInfoManager);
    }

    @Test
    @DisplayName("should return not found when digital signature id is empty")
    void shouldReturnNotFound_whenDigitalSignatureIdEmpty() throws Exception {
        request.setParameter("digitalSignatureId", "");

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verifyNoInteractions(digitalSignatureManager, securityInfoManager);
    }

    @Test
    @DisplayName("should return not found when digital signature id is non-numeric")
    void shouldReturnNotFound_whenDigitalSignatureIdNonNumeric() throws Exception {
        request.setParameter("digitalSignatureId", "not-a-number");

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verifyNoInteractions(digitalSignatureManager, securityInfoManager);
    }

    @Test
    @DisplayName("should return not found when signature metadata is missing")
    void shouldReturnNotFound_whenSignatureMetadataMissing() throws Exception {
        when(digitalSignatureManager.getDigitalSignatureMetadata(42)).thenReturn(null);

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verifyNoInteractions(securityInfoManager);
        verify(digitalSignatureManager, never()).getDigitalSignature(42);
    }

    @Test
    @DisplayName("should return not found when full signature is missing after authorization")
    void shouldReturnNotFound_whenFullSignatureMissingAfterAuthorization() throws Exception {
        when(digitalSignatureManager.getDigitalSignatureMetadata(42))
                .thenReturn(metadata(ModuleType.CONSULTATION, 123));
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, "123"))
                .thenReturn(true);
        when(digitalSignatureManager.getDigitalSignature(42)).thenReturn(null);

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, "123");
    }

    @Test
    @DisplayName("should return not found when signature image is missing after authorization")
    void shouldReturnNotFound_whenSignatureImageMissingAfterAuthorization() throws Exception {
        when(digitalSignatureManager.getDigitalSignatureMetadata(42))
                .thenReturn(metadata(ModuleType.CONSULTATION, 123));
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, "123"))
                .thenReturn(true);
        when(digitalSignatureManager.getDigitalSignature(42)).thenReturn(new DigitalSignature());

        response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, "123");
    }

    @Test
    @DisplayName("should send the picture that stands for a missing photo when the patient has none")
    void shouldSendTheStandIn_whenThePatientHasNoPhoto() throws Exception {
        allowChart();
        photo("local_client", null);

        assertThat(response.getContentType()).isEqualTo("image/jpeg;charset=UTF-8");
        assertThat(response.getContentAsByteArray()).isEqualTo(Files.readAllBytes(Path.of("src/main/webapp/images/defaultG_img.jpg")));
        assertThat(response.getContentLength()).isEqualTo(response.getContentAsByteArray().length);
    }

    @ParameterizedTest
    @DisplayName("should send the stand-in when a stored photo cannot be shown")
    @CsvSource(nullValues = "none", value = {"none, photo", "bmp, photo", "jpg, ''", "jpg, none"})
    void shouldSendTheStandIn_whenTheStoredPhotoCannotBeShown(String type, String data) throws Exception {
        allowChart();
        ClientImage stored = new ClientImage();
        stored.setImage_type(type);
        stored.setImage_data(data == null ? null : data.getBytes(StandardCharsets.UTF_8));
        photo("local_client", stored);

        assertThat(response.getContentAsByteArray()).isEqualTo(Files.readAllBytes(Path.of("src/main/webapp/images/defaultG_img.jpg")));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"unknown", "LOCAL_CLIENT", "<script>"})
    @DisplayName("should refuse a request for a kind of picture that does not exist")
    void shouldRefuseTheRequest_forAnUnknownKindOfPicture(String kind) throws Exception {
        photo(kind, null);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(photos, digitalSignatureManager);
    }

    private void allowChart() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", SecurityInfoManager.READ, "123")).thenReturn(true);
    }

    private void photo(String source, ClientImage stored) throws Exception {
        when(photos.getClientImage(123)).thenReturn(stored);
        if (source == null) {
            request.removeParameter("source");
        } else {
            request.setParameter("source", source);
        }
        request.setParameter("clientId", "123");
        response = pages.send(request);
    }

    @Nested
    @DisplayName("A signature that is not saved yet")
    class Drawn {

        private static final byte[] PNG_BYTES = {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a, 1, 2, 3};

        private String pad;

        @BeforeEach
        void openPad() {
            when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", "w", (String) null)).thenReturn(true);
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", "w", "42")).thenReturn(true);
            pad = DigitalSignatureUtils.issue(request.getSession(), "999998", ModuleType.CONSULTATION, 42);
            request.setParameter("source", "signature_preview");
            request.setParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, pad);
        }

        @Test
        @DisplayName("should send exactly what was drawn, and only in the session it was drawn in")
        void shouldReturnExactPngBytes_forTheSessionThatDrewThem() throws Exception {
            DigitalSignatureUtils.find(request.getSession(), "999998", pad).write(PNG_BYTES);

            response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentType()).isEqualTo("image/png;charset=UTF-8");
            assertThat(response.getContentAsByteArray()).containsExactly(PNG_BYTES);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("private, no-store");
            request.getSession().invalidate();
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
            assertThat(pages.send(request).getStatus()).isEqualTo(404);
        }

        @Test
        @DisplayName("should send an empty picture as long as nothing is drawn")
        void shouldSendAnEmptyPicture_whenNothingIsDrawn() throws Exception {
            response = pages.send(request);

            assertThat(response.getContentType()).isEqualTo("image/gif;charset=UTF-8");
            assertThat(response.getContentAsByteArray()).isEqualTo(Files.readAllBytes(Path.of("src/main/webapp/images/1x1.gif")));
        }

        @Test
        @DisplayName("should not log the name of an unknown signature")
        void shouldRejectPrivateSignatureTraversal_withoutLoggingItsValue() throws Exception {
            request.setParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, "../FAKE-PRIVATE-PATIENT");
            try (var logs = LogCapture.forLogger(ImageController.class)) {
                response = pages.send(request);
                assertThat(response.getStatus()).isEqualTo(404);
                assertThat(logs.events()).isNotEmpty();
                assertThat(String.join("\n", logs.messages())).doesNotContain("FAKE-PRIVATE-PATIENT");
                assertThat(logs.events()).allSatisfy(event -> assertThat(event.getThrown()).isNull());
            }
        }
    }

    @ParameterizedTest
    @DisplayName("should tell the format by the first bytes")
    @CsvSource({"89504e470d0a1a0a010203, png", "ffd8ff, jpeg", "474946383961, gif", "474946383761, gif", "474946383861, jpeg",
            "010203, jpeg", "'', jpeg"})
    void shouldDetectTheFormat_byTheFirstBytes(String bytes, String format) {
        assertThat(ImageController.format(HexFormat.of().parseHex(bytes))).isEqualTo(format);
    }

    private static DigitalSignature metadata(ModuleType moduleType, Integer demographicId) {
        DigitalSignature signature = new DigitalSignature();
        signature.setModuleType(moduleType);
        signature.setDemographicId(demographicId);
        return signature;
    }

    private static DigitalSignature signature() {
        DigitalSignature signature = new DigitalSignature();
        signature.setSignatureImage("signature-image".getBytes(StandardCharsets.UTF_8));
        return signature;
    }
}
