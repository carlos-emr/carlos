/*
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.login;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link LoginResourceBean} branding loading and URI scheme sanitization.
 *
 * @since 2026-12-27
 */
@Tag("unit")
@Tag("login")
@DisplayName("LoginResourceBean Unit Tests")
class LoginResourceBeanUnitTest extends CarlosUnitTestBase {

    @TempDir
    Path tempDir;

    private String originalBaseDocDir;
    private String originalEconsultUrl;

    @BeforeEach
    void setUp() {
        createAndRegisterMock(PropertyDao.class);
        CarlosProperties props = CarlosProperties.getInstance();
        originalBaseDocDir = props.getProperty("BASE_DOCUMENT_DIR");
        originalEconsultUrl = props.getProperty("backendEconsultUrl");
        props.setProperty("BASE_DOCUMENT_DIR", tempDir.toAbsolutePath().toString());
        props.remove("backendEconsultUrl");
    }

    @AfterEach
    void tearDown() {
        restoreProperty("BASE_DOCUMENT_DIR", originalBaseDocDir);
        restoreProperty("backendEconsultUrl", originalEconsultUrl);
    }

    @Test
    @DisplayName("should load branding fields and sanitize links from login .env file")
    void shouldLoadBrandingAndSanitizeLinks_whenEnvFileExists() throws Exception {
        Path loginDir = Files.createDirectories(tempDir.resolve("login"));
        Files.writeString(loginDir.resolve(".env"), String.join("\n",
                "clinicName=FAKE Clinic",
                "clinicText=FAKE Welcome",
                "clinicLink=https://clinic.example.org/home",
                "supportName=FAKE Support",
                "supportText=Call FAKE Helpdesk",
                "supportLink=javascript:alert(1)",
                "tabName=FAKE EMR Login"), StandardCharsets.UTF_8);
        CarlosProperties.getInstance().setProperty("backendEconsultUrl", "https://econsult.example.org/launch");

        LoginResourceBean bean = new LoginResourceBean();

        assertThat(bean.getClinicName()).isEqualTo("FAKE Clinic");
        assertThat(bean.getClinicText()).isEqualTo("FAKE Welcome");
        assertThat(bean.getClinicLink()).isEqualTo("https://clinic.example.org/home");
        assertThat(bean.getSupportName()).isEqualTo("FAKE Support");
        assertThat(bean.getSupportText()).isEqualTo("Call FAKE Helpdesk");
        assertThat(bean.getSupportLink()).isNull();
        assertThat(bean.getTabName()).isEqualTo("FAKE EMR Login");
        assertThat(bean.getEconsultURL()).isEqualTo("https://econsult.example.org/launch");
        assertThat(bean.getAcceptableUseAgreementManager()).isNotNull();

        bean.setClinicName("ignored");
        bean.setClinicText("ignored");
        bean.setClinicLink("https://evil.example");
        bean.setSupportName("ignored");
        bean.setSupportText("ignored");
        bean.setSupportLink("https://evil.example");
        bean.setTabName("ignored");
        bean.setEconsultURL("https://evil.example");
        bean.setAcceptableUseAgreementManager(null);

        assertThat(bean.getClinicName()).isNull();
        assertThat(bean.getClinicText()).isNull();
        assertThat(bean.getClinicLink()).isNull();
        assertThat(bean.getSupportName()).isNull();
        assertThat(bean.getSupportText()).isNull();
        assertThat(bean.getSupportLink()).isNull();
        assertThat(bean.getTabName()).isEqualTo("ignored");
        assertThat(bean.getEconsultURL()).isNull();
        assertThat(bean.getAcceptableUseAgreementManager()).isNull();
    }

    @Test
    @DisplayName("should keep a percent-encoded international clinic link from the login .env file")
    void shouldPreserveClinicLink_whenEnvUsesEncodedInternationalHost() throws Exception {
        Path loginDir = Files.createDirectories(tempDir.resolve("login"));
        String link = "https://sant%C3%A9.example.ca:8443/aide?q=%20#contact";
        Files.writeString(loginDir.resolve(".env"), "clinicLink=" + link, StandardCharsets.US_ASCII);

        assertThat(new LoginResourceBean().getClinicLink()).isEqualTo(link);
    }

    @Test
    @DisplayName("should leave branding fields null when login .env file is absent")
    void shouldLeaveBrandingFieldsNull_whenEnvFileAbsent() {
        CarlosProperties.getInstance().setProperty("backendEconsultUrl", "javascript:alert(1)");

        LoginResourceBean bean = new LoginResourceBean();

        assertThat(bean.getClinicName()).isNull();
        assertThat(bean.getClinicText()).isNull();
        assertThat(bean.getClinicLink()).isNull();
        assertThat(bean.getSupportName()).isNull();
        assertThat(bean.getSupportText()).isNull();
        assertThat(bean.getSupportLink()).isNull();
        assertThat(bean.getTabName()).isNull();
        assertThat(bean.getEconsultURL()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://example.org",
            "http://clinic.example.org:8443/support?lang=en",
            "https://santé.example.ca:8443/aide?q=%20#contact",
            "  https://trimmed.example.org/help  "
    })
    @DisplayName("should accept trimmed http and https URLs with non-blank hosts")
    void shouldAcceptHttpAndHttpsUrls_withNonBlankHost(String candidate) {
        assertThat(LoginResourceBean.sanitizeHttpUrl(candidate)).isEqualTo(candidate.trim());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "   ",
            "javascript:alert(1)",
            "JAVASCRIPT:alert(1)",
            "data:text/html,<script>alert(1)</script>",
            "vbscript:msgbox(1)",
            "//evil.example/path",
            "/relative/path",
            "http:///no-host",
            "https://bad host/with spaces",
            "https://bad_host.example.ca/",
            "https://bad%20host.example.ca/",
            "https://santé.example.ca:invalid/",
            "https://-santé.example.ca/"
    })
    @DisplayName("should reject non-http schemes, relative URLs, and malformed URIs")
    void shouldRejectDisallowedOrMalformedUrls_inSanitizeHttpUrl(String candidate) {
        assertThat(LoginResourceBean.sanitizeHttpUrl(candidate)).isNull();
        assertThat(LoginResourceBean.sanitizeHttpUrl(null)).isNull();
    }

    private static void restoreProperty(String key, String originalValue) {
        if (originalValue == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, originalValue);
        }
    }
}
