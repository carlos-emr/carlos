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

package io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link MappedFormValues}, the reader for {@code value(key)} fields, which the form
 * binder leaves alone.
 */
@Tag("unit")
@Tag("report")
@DisplayName("MappedFormValues")
class MappedFormValuesUnitTest {

    @Test
    @DisplayName("should read the posted value(key) parameter")
    void shouldReturnPostedValue_forMappedKey() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("value(CDMgroup)", "FAKE-OMD-CDM");
        request.addParameter("value(mInstrcsCheckbox01)", "Yes/No");

        assertThat(MappedFormValues.get(request, "CDMgroup")).isEqualTo("FAKE-OMD-CDM");
        assertThat(MappedFormValues.get(request, "mInstrcsCheckbox01")).isEqualTo("Yes/No");
    }

    @Test
    @DisplayName("should return null when the field, key or request is missing")
    void shouldReturnNull_whenAnythingIsMissing() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("CDMgroup", "not-mapped");

        assertThat(MappedFormValues.get(request, "CDMgroup")).isNull();
        assertThat(MappedFormValues.get(request, null)).isNull();
        assertThat(MappedFormValues.get(null, "CDMgroup")).isNull();
    }
}
