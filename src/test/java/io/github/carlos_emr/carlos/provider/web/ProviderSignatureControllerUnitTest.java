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
import java.util.Base64;
import javax.imageio.ImageIO;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentMatchers;
import org.mockito.MockedStatic;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.model.ProviderExt;
import io.github.carlos_emr.carlos.commn.dao.ProviderExtDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.ProviderSignatureStampService;
import io.github.carlos_emr.carlos.provider.service.ProviderTextSignatureService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** What a provider can store as the own signature, and what the script of the page is told. */
@Tag("unit")
@Tag("provider")
@DisplayName("ProviderSignatureController")
class ProviderSignatureControllerUnitTest extends CarlosUnitTestBase {

    private static final String SELF = "999998";
    private static final String STAMP = UserProperty.CONSULT_SIGNATURE_PREFIX + SELF + ".png";
    private static final String UPLOAD = "/provider/providerSignatureStampUpload";
    private static final String DRAWN = "/provider/providerSignatureStampSaveDrawn";
    private static final String DELETE = "/provider/providerSignatureStampDelete";
    private static final int KILOBYTE = 1024;

    @TempDir
    private Path pictures;
    private final UserPropertyDAO preferences = mock(UserPropertyDAO.class);
    private final ProviderExtDao texts = mock(ProviderExtDao.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private MockedStatic<CarlosProperties> configured;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        CarlosProperties configuration = mock(CarlosProperties.class);
        when(configuration.getEformImageDirectory()).thenReturn(pictures.toString());
        configured = mockStatic(CarlosProperties.class);
        configured.when(CarlosProperties::getInstance).thenReturn(configuration);
        when(rights.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(true);
        pages = PageServletFixture.with(rights, ProviderSignatureController.class, this::controller);
    }

    @AfterEach
    void tearDown() throws Exception {
        pages.close();
        configured.close();
    }

    private ProviderSignatureController controller() {
        return new ProviderSignatureController(new ProviderTextSignatureService(texts),
                new ProviderSignatureStampService(preferences));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NONE", value = {
            "text/plain, 1", "image/svg+xml, 1", "NONE, 1", "image/png, 2049"})
    void shouldRefuseAFile_withoutChangingTheStamp(String type, int kilobytes) throws Exception {
        MockHttpServletResponse response = upload("FAKE-stamp.png", type, new byte[kilobytes * KILOBYTE]);

        assertThat(response.getStatus()).isEqualTo(400);
        assertNothingStored();
    }

    @Test
    void shouldNameTheReason_forASlightlyTooLargePicture() throws Exception {
        assertRefused(upload("FAKE-stamp.png", "image/png", new byte[2048 * KILOBYTE]), "File too large");
    }

    @Test
    void shouldNameTheReason_forAFileThatIsNoPicture() throws Exception {
        assertRefused(upload("FAKE-stamp.png", "image/png", "FAKE no picture".getBytes(StandardCharsets.UTF_8)),
                "Invalid image file");
    }

    @Test
    void shouldNameTheReason_forAnUnsafeFileName() throws Exception {
        assertRefused(upload(".hidden.png", "image/png", png(20, 10)), "Invalid filename");
    }

    @Test
    void shouldNameTheReason_withoutAFile() throws Exception {
        assertRefused(pages.send(pages.signedIn("POST", UPLOAD)), "No file selected");
    }

    @ParameterizedTest
    @ValueSource(strings = {"image/png", "Image/PNG", "image/png; charset=binary"})
    void shouldStoreAPicture_howeverItsTypeIsWritten(String type) throws Exception {
        MockHttpServletResponse response = upload("FAKE-stamp.png", type, png(20, 10));

        assertThat(response.getContentAsString()).contains("\"success\":true");
        assertThat(storedPicture().getWidth()).isEqualTo(20);
        verify(preferences).saveProp(SELF, UserProperty.PROVIDER_CONSULT_SIGNATURE, STAMP);
    }

    @ParameterizedTest
    @ValueSource(strings = {"data:image/png;base64,", ""})
    void shouldStoreADrawnPicture_withOrWithoutTheDataAddress(String prefix) throws Exception {
        MockHttpServletResponse response = draw(prefix + base64(png(30, 12)));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("\"success\":true");
        assertThat(storedPicture().getWidth()).isEqualTo(30);
        verify(preferences).saveProp(SELF, UserProperty.PROVIDER_CONSULT_SIGNATURE, STAMP);
    }

    @Test
    void shouldNameTheReason_forADrawingThatCannotBeUsed() throws Exception {
        assertRefused(draw(""), "No signature data");
        assertRefused(draw("data:image/png;base64,not Base64!"), "Invalid signature data");
        assertRefused(draw(base64(new byte[513 * KILOBYTE])), "Signature data too large");
        assertRefused(draw(base64("FAKE".getBytes(StandardCharsets.UTF_8))), "Invalid image data");
        assertRefused(draw(base64(png(1001, 10))), "Invalid image data");
        assertRefused(draw(base64(png(10, 401))), "Invalid image data");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/carlos", "/carlos-test", "/carlos space", "/quote\"context", "/日本語"})
    void shouldAnswerWithTheAddressOfThePicture_forEveryContextPath(String contextPath) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", DRAWN);
        request.setContextPath(contextPath);
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn(SELF);

        controller().saveDrawnStamp(base64(png(20, 10)), user, request, response);

        var json = new ObjectMapper().readTree(response.getContentAsByteArray());
        assertThat(json.get("success").booleanValue()).isTrue();
        assertThat(json.get("imageUrl").textValue()).isEqualTo(contextPath + "/provider/providerSignatureImage");
    }

    @Test
    void shouldSayThatNothingWasStored_whenTheDatabaseFails() throws Exception {
        doThrow(new DataAccessResourceFailureException("FAKE")).when(preferences)
                .saveProp(anyString(), anyString(), anyString());

        MockHttpServletResponse response = draw(base64(png(20, 10)));

        assertThat(response.getContentAsString())
                .isEqualTo("{\"success\":false,\"error\":\"Could not save signature preference\"}");
        assertThat(pictures).isEmptyDirectory();
    }

    @Test
    void shouldRemoveTheFileAndThePreference_onDelete() throws Exception {
        UserProperty preference = new UserProperty();
        when(preferences.getProp(SELF, UserProperty.PROVIDER_CONSULT_SIGNATURE)).thenReturn(preference);
        Files.write(pictures.resolve(STAMP), png(20, 10));

        MockHttpServletResponse response = pages.send(pages.signedIn("POST", DELETE));

        assertThat(response.getContentAsString()).isEqualTo("{\"success\":true}");
        assertThat(pictures).isEmptyDirectory();
        verify(preferences).delete(preference);
    }

    @ParameterizedTest
    @ValueSource(strings = {UPLOAD, DRAWN, DELETE, "/EnterSignature"})
    void shouldChangeNothing_forAGetRequest(String address) throws Exception {
        assertThat(pages.send(pages.signedIn("GET", address)).getStatus()).isEqualTo(405);
        assertNothingStored();
        verifyNoInteractions(texts);
    }

    @ParameterizedTest
    @CsvSource({"POST," + UPLOAD, "POST," + DRAWN, "POST," + DELETE, "POST,/EnterSignature", "GET,/provider/ViewEditSignature"})
    void shouldRefuseEverything_withoutTheRightToChangePreferences(String method, String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_pref"), eq("r"), isNull())).thenReturn(true);

        assertThat(pages.send(pages.signedIn(method, address)).getStatus()).isEqualTo(403);
        assertNothingStored();
        verifyNoInteractions(texts);
    }

    @Test
    void shouldStoreTheTypedText_asSignature() throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", "/EnterSignature");
        request.setParameter("signature", "FAKE Signature");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/provider/providerSignature.jsp");
        assertThat(request.getAttribute("signature")).isEqualTo("FAKE Signature");
        verify(texts).persist(ArgumentMatchers.<ProviderExt>argThat(stored ->
                SELF.equals(stored.getProviderNo()) && "FAKE Signature".equals(stored.getSignature())));
    }

    private MockHttpServletResponse draw(String signatureData) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", DRAWN);
        request.setParameter("signatureData", signatureData);
        return pages.send(request);
    }

    private MockHttpServletResponse upload(String name, String type, byte[] file) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", UPLOAD);
        request.setContentType("multipart/form-data; boundary=FAKE");
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.writeBytes(("--FAKE\r\nContent-Disposition: form-data; name=\"image\"; filename=\"" + name + "\"\r\n"
                + (type == null ? "" : "Content-Type: " + type + "\r\n") + "\r\n").getBytes(StandardCharsets.UTF_8));
        body.writeBytes(file);
        body.writeBytes("\r\n--FAKE--\r\n".getBytes(StandardCharsets.UTF_8));
        request.setContent(body.toByteArray());
        return pages.send(request);
    }

    private void assertRefused(MockHttpServletResponse response, String reason) throws Exception {
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("{\"success\":false,\"error\":\"" + reason + "\"}");
        assertNothingStored();
    }

    private void assertNothingStored() {
        assertThat(pictures).isEmptyDirectory();
        verifyNoInteractions(preferences);
    }

    private BufferedImage storedPicture() throws IOException {
        return ImageIO.read(pictures.resolve(STAMP).toFile());
    }

    private static String base64(byte[] content) {
        return Base64.getEncoder().encodeToString(content);
    }

    private static byte[] png(int width, int height) throws IOException {
        ByteArrayOutputStream picture = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", picture);
        return picture.toByteArray();
    }
}
