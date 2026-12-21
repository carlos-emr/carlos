/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 *
 * Maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.utility;

import org.junit.jupiter.api.*;
import static org.assertj.core.api.Assertions.*;

/**
 * Unit tests for {@link PDFGenerationException} custom exception.
 *
 * @since 2026-03-31
 */
@DisplayName("PDFGenerationException Unit Tests")
@Tag("unit") @Tag("fast") @Tag("utility")
class PDFGenerationExceptionUnitTest {

    @Test
    @DisplayName("should create with message")
    void shouldCreate_withMessage() {
        PDFGenerationException ex = new PDFGenerationException("PDF failed");
        assertThat(ex.getMessage()).isEqualTo("PDF failed");
    }

    @Test
    @DisplayName("should create with message and cause")
    void shouldCreate_withMessageAndCause() {
        RuntimeException cause = new RuntimeException("root cause");
        PDFGenerationException ex = new PDFGenerationException("PDF failed", cause);
        assertThat(ex.getMessage()).isEqualTo("PDF failed");
        assertThat(ex.getCause()).isSameAs(cause);
    }

    @Test
    @DisplayName("should be an Exception")
    void shouldBeException_forTheTypeContract() {
        assertThat(new PDFGenerationException("test")).isInstanceOf(Exception.class);
    }
}
