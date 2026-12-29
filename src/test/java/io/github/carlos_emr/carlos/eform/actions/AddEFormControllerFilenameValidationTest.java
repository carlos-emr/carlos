/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform.actions;

import io.github.carlos_emr.carlos.utility.FileValidationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("AddEFormController filename validation")
@Tag("unit")
@Tag("security")
class AddEFormControllerFilenameValidationTest {

    @Test
    @DisplayName("should normalize template filename")
    void shouldNormalizeTemplateFilename_whenFilenameIsValid() {
        String result = AddEFormController.validateTemplateFileName("my form.html");

        assertThat(result).isEqualTo("my_form.html");
    }

    @Test
    @DisplayName("should reject hidden template filename")
    void shouldRejectHiddenTemplateFilename_whenFilenameStartsWithDot() {
        assertThatThrownBy(() -> AddEFormController.validateTemplateFileName(".hidden.html"))
                .isInstanceOf(FileValidationException.class)
                .hasMessageContaining("hidden files not allowed");
    }

    @Test
    @DisplayName("should leave missing template filename unchanged")
    void shouldLeaveMissingTemplateFilename_whenFilenameIsMissing() {
        assertThat(AddEFormController.validateTemplateFileName(null)).isNull();
        assertThat(AddEFormController.validateTemplateFileName("")).isEmpty();
    }
}
