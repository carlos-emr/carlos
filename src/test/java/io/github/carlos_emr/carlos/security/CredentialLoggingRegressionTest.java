/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.security;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@DisplayName("Credential logging regression tests")
class CredentialLoggingRegressionTest {

    @Test
    @DisplayName("SOAP login should not log password values")
    void shouldNotLogPasswordValues_forSoapLogin() throws IOException {
        String loginWs = readSource("webserv/LoginWs.java");
        String tokenValidator = readSource("webserv/OscarUsernameTokenValidator.java");

        assertThat(loginWs)
                .doesNotContain("logger.debug(\"Login attempt : p =\" + password)");
        assertThat(tokenValidator)
                .contains("logger.debug(\"SOAP username-token authentication attempt\")")
                .doesNotContain("logger.debug(\"userIdString=\" + usernameToken.getName())")
                .doesNotContain("logger.debug(\"password=\" + usernameToken.getPassword())");
    }

    @Test
    @DisplayName("OAuth token parsing should not log token XML or secrets")
    void shouldNotLogTokenXmlOrSecrets_forOauthTokenParsing() throws Exception {
        String oauthConfig = readSource("app/AppOAuth1Config.java");

        assertThat(oauthConfig)
                .doesNotContain("logger.debug(\"token === \" + str)")
                .doesNotContain("logger.debug(\"token XML length:")
                .doesNotContain("logger.debug(node.getNodeName())")
                .doesNotContain("logger.error(node.getNodeName())");
        String token = java.util.UUID.randomUUID().toString();
        String secret = java.util.UUID.randomUUID().toString();
        String xml = io.github.carlos_emr.carlos.app.AppOAuth1Config.getTokenXML(token, secret);
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(
                io.github.carlos_emr.carlos.app.AppOAuth1Config.class)) {
            assertThat(io.github.carlos_emr.carlos.app.AppOAuth1Config.getKeySecret(xml))
                    .containsEntry("key", token).containsEntry("secret", secret);
            assertThat(String.join("\n", logs.messages())).doesNotContain(token, secret, xml);
        }
    }

    @Test
    @DisplayName("OAuth REST endpoint should not enable Jersey body logging")
    void shouldNotEnableJerseyBodyLogging_forOauthEndpoints() throws IOException {
        String restConfig = readResource("applicationContextREST.xml");
        int oauthEndpointsStart = restConfig.indexOf("<bean id=\"oauthEndpoints\"");
        int oauthEndpointsEnd = restConfig.indexOf("<bean id=\"restServices\"", oauthEndpointsStart);

        assertThat(oauthEndpointsStart).isNotNegative();
        assertThat(oauthEndpointsEnd).isGreaterThan(oauthEndpointsStart);
        assertThat(restConfig.substring(oauthEndpointsStart, oauthEndpointsEnd))
                .contains("RestApplication", "oauthRequestGuardInInterceptor")
                .doesNotContain("LoggingFeature", "LoggingFilter", "PAYLOAD_ANY", "PAYLOAD_TEXT");
        assertThat(readSource("webserv/rest/RestApplication.java"))
                .doesNotContain("LoggingFeature", "LoggingFilter", "PAYLOAD_ANY", "PAYLOAD_TEXT");
    }

    @Test
    @DisplayName("Teleplan password save should log presence only")
    void shouldLogPasswordPresenceOnly_forTeleplanPasswordSave() throws IOException {
        String teleplanDao = readSource("billings/ca/bc/Teleplan/TeleplanUserPassDAO.java");

        assertThat(teleplanDao)
                .contains("log.debug(\"has password: true\")")
                .contains("log.debug(\"has password: false\")")
                .doesNotContain("log.debug(\"has password\" + password)")
                .doesNotContain("log.debug(\"not password\" + password)");
    }

    @Test
    @DisplayName("CML upload should not log the key or data derived from it")
    void shouldNotLogKeyOrDerivedData_forCmlUpload() throws IOException {
        assertThat(readSource("lab/service/CmlLabImportService.java"))
                .contains("CML_UPLOAD_KEY")
                .doesNotContainPattern("LOG\\.\\w+\\([^;]*\\b(key|configured)\\b");
        assertThat(readSource("lab/ca/on/CML/Upload/CmlLabUploadController.java")).doesNotContain("LOG", "getLogger");
    }

    private static String readSource(String relativePath) throws IOException {
        return Files.readString(Path.of("src/main/java/io/github/carlos_emr/carlos", relativePath));
    }

    private static String readResource(String relativePath) throws IOException {
        return Files.readString(Path.of("src/main/resources", relativePath));
    }
}
