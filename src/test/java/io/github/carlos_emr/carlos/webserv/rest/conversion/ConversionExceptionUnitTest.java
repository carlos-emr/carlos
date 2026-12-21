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
package io.github.carlos_emr.carlos.webserv.rest.conversion;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Regression tests for conversion exception construction.
 *
 * @since 2026-05-07
 */
@DisplayName("ConversionException regression tests")
@Tag("unit")
@Tag("rest")
@Tag("regression")
class ConversionExceptionUnitTest {

    @Test
    @DisplayName("should preserve message")
    void shouldPreserveMessage_whenConstructedWithMessage() {
        ConversionException exception = new ConversionException("bad transfer object");

        assertThat(exception).hasMessage("bad transfer object");
    }

    @Test
    @DisplayName("should preserve cause")
    void shouldPreserveCause_whenConstructedWithCause() {
        IllegalArgumentException cause = new IllegalArgumentException("bad field");
        ConversionException exception = new ConversionException("bad transfer object", cause);

        assertThat(exception).hasCause(cause);
    }
}
