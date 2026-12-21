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
package io.github.carlos_emr.carlos.webserv.rest.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import jakarta.ws.rs.core.Response;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import io.github.carlos_emr.carlos.commn.exception.AccessDeniedException;
import io.github.carlos_emr.carlos.test.logging.LogCapture;

/**
 * The REST surfaces answer a privilege refusal with HTTP 403 (#2798): the mappers turn the
 * {@code SecurityException} / {@code AccessDeniedException} a guard throws into a 403 without sensitive details and are registered on both CXF servers.
 *
 * @since 2026-10-08
 */
@Tag("unit")
@Tag("rest")
@DisplayName("REST authorization exception mappers")
class RestAuthorizationExceptionMapperUnitTest {

    @Test
    @DisplayName("should answer a SecurityException with a structured 403 and redact exception message from logs")
    void shouldAnswer403_forSecurityExceptionWithRedactedDiagnostics() {
        try (LogCapture log = LogCapture.forLogger(
                io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.SecurityExceptionMapper.class)) {
            Response response = new io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.SecurityExceptionMapper()
                    .toResponse(new SecurityException("access to demographic 12345 is locked"));

            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getEntity()).isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.response.ErrorResponse.class);
            assertThat(((io.github.carlos_emr.carlos.webserv.rest.response.ErrorResponse) response.getEntity()).getCode())
                    .isEqualTo("SECURITY_ERROR");
            assertThat(String.join("\n", log.messages())).doesNotContain("12345");
        }
    }

    @Test
    @DisplayName("should answer AccessDeniedException with a structured 403 without exposing subject id")
    void shouldAnswer403_forAccessDeniedException() {
        try (Response response = new io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.AccessDeniedExceptionMapper()
                .toResponse(new AccessDeniedException("_rx", "w", 4321))) {
            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getEntity()).isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.response.ErrorResponse.class);
            var body = (io.github.carlos_emr.carlos.webserv.rest.response.ErrorResponse) response.getEntity();
            assertThat(body.getCode()).isEqualTo("ACCESS_DENIED");
            assertThat(body.getMessage()).doesNotContain("4321");
        }
    }

    @ParameterizedTest(name = "{0} server {1}")
    @CsvSource({"spring_ws.xml, /rs", "applicationContextREST.xml, /services"})
    @DisplayName("should register application mappers on each REST surface without duplicate Jackson provider")
    void shouldRegisterApplicationMappers_onEachRestSurface(String config, String address) throws Exception {
        List<String> providers = providerClasses(config, address);
        assertThat(providers).doesNotHaveDuplicates()
                .doesNotContain(
                        "io.github.carlos_emr.carlos.webserv.rest.util.SecurityExceptionMapper",
                        "io.github.carlos_emr.carlos.webserv.rest.util.AccessDeniedExceptionMapper",
                        "com.fasterxml.jackson.jakarta.rs.json.JacksonJsonProvider")
                .contains(
                        io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.SecurityExceptionMapper.class.getName(),
                        io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.AccessDeniedExceptionMapper.class.getName(),
                        io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.PatientDirectiveExceptionMapper.class.getName(),
                        io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.IllegalArgumentExceptionMapper.class.getName(),
                        io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.ConversionExceptionMapper.class.getName(),
                        io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.GeneralExceptionMapper.class.getName());
        if ("/rs".equals(address)) {
            assertThat(providers).contains(RestCsrfRequestFilter.class.getName());
        } else {
            assertThat(providers).doesNotContain(RestCsrfRequestFilter.class.getName());
        }
    }

    /** Bean classes declared inside the {@code jaxrs:providers} of the server at {@code address}. */
    private static List<String> providerClasses(String config, String address) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(false);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Document document;
        try (InputStream in = RestAuthorizationExceptionMapperUnitTest.class.getClassLoader().getResourceAsStream(config)) {
            assertThat(in).as("%s on the test classpath", config).isNotNull();
            document = factory.newDocumentBuilder().parse(in);
        }
        NodeList servers = document.getElementsByTagName("jaxrs:server");
        for (int i = 0; i < servers.getLength(); i++) {
            Element server = (Element) servers.item(i);
            if (!address.equals(server.getAttribute("address"))) {
                continue;
            }
            List<String> classes = new ArrayList<>();
            NodeList providers = server.getElementsByTagName("jaxrs:providers");
            for (int p = 0; p < providers.getLength(); p++) {
                NodeList beans = ((Element) providers.item(p)).getElementsByTagName("bean");
                for (int b = 0; b < beans.getLength(); b++) {
                    classes.add(((Element) beans.item(b)).getAttribute("class"));
                }
            }
            return classes;
        }
        throw new AssertionError("no jaxrs:server with address " + address + " in " + config);
    }
    @org.junit.jupiter.api.Test
    void shouldRegisterOnlyRxConflictMapper_onBothRestSurfaces() throws Exception {
        for (String file : java.util.List.of("applicationContextREST.xml", "spring_ws.xml")) {
            String xml = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources", file));
            org.assertj.core.api.Assertions.assertThat(xml).contains("RxConcurrencyExceptionMapper")
                    .doesNotContain("RxOptimisticLockExceptionMapper", "RxJpaOptimisticLockExceptionMapper");
        }
    }
}
