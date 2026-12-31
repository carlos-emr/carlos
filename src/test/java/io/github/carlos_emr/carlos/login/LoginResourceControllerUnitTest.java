/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.login;

import java.nio.file.Files;
import java.nio.file.Path;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("security")
@DisplayName("Pictures of the sign-in page")
class LoginResourceControllerUnitTest {

    private static final byte[] PICTURE = {(byte) 0x89, 'P', 'N', 'G'};

    private final PageServletFixture pages =
            PageServletFixture.with(LoginResourceController.class, LoginResourceController::new);

    @TempDir
    private Path documents;
    private Path folder;
    private String formerDocuments;

    @BeforeEach
    void prepareFolder() throws Exception {
        formerDocuments = CarlosProperties.getInstance().getProperty("BASE_DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("BASE_DOCUMENT_DIR", documents.toString());
        folder = Files.createDirectory(documents.resolve("login"));
    }

    @AfterEach
    void restoreFolder() {
        pages.close();
        if (formerDocuments == null) {
            CarlosProperties.getInstance().remove("BASE_DOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("BASE_DOCUMENT_DIR", formerDocuments);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"image/png", "image/jpeg", "image/gif", "image/webp", "image/x-icon", "image/vnd.microsoft.icon"})
    void shouldSendThePicture_withoutSignIn(String type) throws Exception {
        Files.write(folder.resolve("clinicLogo.fake"), PICTURE);

        MockHttpServletResponse answer = get("/loginResource/clinicLogo.fake", type);

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getContentAsByteArray()).isEqualTo(PICTURE);
        // ResponseDefaultsFilter and the page servlet give every answer the character set.
        assertThat(answer.getContentType()).isEqualTo(type + ";charset=UTF-8");
        assertThat(answer.getContentLength()).isEqualTo(PICTURE.length);
        assertThat(answer.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    @Test
    void shouldSendThePicture_forAnotherWebSite() throws Exception {
        Files.write(folder.resolve("clinicLogo.png"), PICTURE);
        MockHttpServletRequest request = request("GET", "/loginResource/clinicLogo.png", "image/png");
        request.addHeader("Sec-Fetch-Site", "cross-site");
        request.addHeader("Sec-Fetch-Mode", "no-cors");
        request.addHeader("Sec-Fetch-Dest", "image");

        assertThat(pages.send(request).getContentAsByteArray()).isEqualTo(PICTURE);
    }

    @Test
    void shouldKeepTheHeadersOfTheFilters_whenThePictureIsSent() throws Exception {
        Files.write(folder.resolve("clinicLogo.png"), PICTURE);
        MockHttpServletResponse answer = new MockHttpServletResponse();
        answer.setHeader("X-Frame-Options", "SAMEORIGIN");

        new LoginResourceController().send(request("GET", "/loginResource/clinicLogo.png", "image/png"), answer);

        assertThat(answer.getHeader("X-Frame-Options")).isEqualTo("SAMEORIGIN");
    }

    @Test
    void shouldUseOnlyTheLastPart_ofALongerAddress() throws Exception {
        Files.write(folder.resolve("clinicLogo.png"), PICTURE);

        assertThat(get("/loginResource/a/b/clinicLogo.png", "image/png").getContentAsByteArray()).isEqualTo(PICTURE);
    }

    @Test
    void shouldAnswerWithoutContent_whenTheClinicHasNoPicture() throws Exception {
        assertThat(get("/loginResource/clinicLogo.png", "image/png").getStatus()).isEqualTo(204);
    }

    /** The answer is the same whether the file is there or not. */
    @ParameterizedTest
    @ValueSource(strings = {"image/svg+xml", "image/bmp", "image/tiff", "image/x-unknown", "text/plain", ""})
    void shouldNotFind_whatIsNoPlainPicture(String type) throws Exception {
        Files.write(folder.resolve("there.fake"), PICTURE);

        assertThat(get("/loginResource/there.fake", type).getStatus()).isEqualTo(404);
        assertThat(get("/loginResource/missing.fake", type).getStatus()).isEqualTo(404);
    }

    @Test
    void shouldNotFind_aFolder() throws Exception {
        Files.createDirectory(folder.resolve("folder.png"));

        assertThat(get("/loginResource/folder.png", "image/png").getStatus()).isEqualTo(404);
    }

    @ParameterizedTest
    @CsvSource({"/loginResource/", "/loginResource/a..b.png", "/loginResource/.env", "/loginResource/FAKE-private.jsp"})
    void shouldRefuseTheName_withoutWritingItIntoTheLog(String address) throws Exception {
        Files.writeString(folder.resolve(".env"), "FAKE setting");

        try (LogCapture log = LogCapture.forLogger(LoginResourceController.class)) {
            MockHttpServletResponse answer = get(address, "image/png");

            assertThat(answer.getStatus()).isEqualTo(400);
            assertThat(answer.getContentAsByteArray()).isEmpty();
            assertThat(String.join(" ", log.messages())).doesNotContain("FAKE-private");
        }
    }

    @Test
    void shouldRefuseToChangeAnything_withPost() throws Exception {
        MockHttpServletResponse answer = pages.send(request("POST", "/loginResource/clinicLogo.png", "image/png"));

        assertThat(answer.getStatus()).isEqualTo(405);
        assertThat(answer.getHeader("Allow")).contains("GET").doesNotContain("POST");
    }

    private MockHttpServletResponse get(String address, String type) throws Exception {
        return pages.send(request("GET", address, type));
    }

    /** @param type what the server takes the file for, or nothing if it does not know the ending */
    private MockHttpServletRequest request(String method, String address, String type) {
        MockHttpServletRequest request = pages.request(method, address);
        if (!type.isEmpty()) {
            String ending = address.substring(address.lastIndexOf('.') + 1);
            ((MockServletContext) request.getServletContext()).addMimeType(ending, MediaType.valueOf(type));
        }
        return request;
    }
}
