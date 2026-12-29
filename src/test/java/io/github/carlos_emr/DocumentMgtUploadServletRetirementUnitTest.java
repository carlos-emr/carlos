/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The legacy {@code /servlet/io.github.carlos_emr.DocumentMgtUploadServlet} upload endpoint is
 * retired. It wrote any multipart upload into {@code DOCUMENT_DIR} without checking for a session
 * or any document right, no page posted to it, and its {@code DOC_FORWARD} target page no longer
 * exists; {@link DocumentUploadServlet} and the addresses of the document manager are the gated
 * upload paths. Keeping it from coming back keeps an ungated write into the document store closed.
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("security")
@Tag("document")
@DisplayName("Retired ungated document-manager upload servlet")
class DocumentMgtUploadServletRetirementUnitTest {

    private static final String RETIRED_CLASS = "io.github.carlos_emr.DocumentMgtUploadServlet";

    @Test
    @DisplayName("should not declare or map the retired upload servlet in web.xml")
    void shouldNotMapRetiredUploadServlet_inDeploymentDescriptor() throws IOException {
        String descriptor = Files.readString(Path.of("src/main/webapp/WEB-INF/web.xml"));

        assertThat(descriptor)
                .doesNotContain(RETIRED_CLASS)
                .doesNotContain("/servlet/io.github.carlos_emr.DocumentMgtUploadServlet")
                .doesNotContain("<servlet-name>UploadDocument</servlet-name>");
    }

    @Test
    @DisplayName("should not ship the retired upload servlet class")
    void shouldNotShipRetiredUploadServlet_onClasspath() {
        assertThatThrownBy(() -> Class.forName(RETIRED_CLASS))
                .isInstanceOf(ClassNotFoundException.class);
    }

    @Test
    @DisplayName("should not ship the default DOC_FORWARD only the retired servlet read")
    void shouldNotShipDocForwardDefault_inCarlosProperties() throws IOException {
        String properties = Files.readString(Path.of("src/main/resources/carlos.properties"));

        assertThat(properties).doesNotContainPattern("(?m)^\\s*DOC_FORWARD\\s*[:=]");
    }
}
