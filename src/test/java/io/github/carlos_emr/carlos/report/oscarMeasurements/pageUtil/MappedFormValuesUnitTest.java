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

import io.github.carlos_emr.carlos.app.mvc.form.FormBinder;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link MappedFormValues}, the reader for {@code value(key)} fields, which the form
 * binder leaves alone.
 */
@Tag("unit")
@Tag("report")
@DisplayName("MappedFormValues")
class MappedFormValuesUnitTest {

    /** A form with a map for such names, as the CDM report pages once had. */
    public static final class CdmForm {
        private final Map<String, Object> values = new HashMap<>();
        @FormField
        private String forward;

        public void setValue(String key, Object value) {
            values.put(key, value);
        }

        public void setForward(String forward) {
            this.forward = forward;
        }
    }

    @Test
    @DisplayName("should find the value(key) names the CDM JSPs post in the request, not in the form")
    void shouldStayInTheRequest_forCdmFieldNames() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("value(CDMgroup)", "FAKE-OMD-CDM");
        request.addParameter("value(measurementType0)", "FAKE");
        request.addParameter("value(mInstrcsCheckbox01)", "Yes/No");
        request.addParameter("forward", "patientWhoMetGuideline");
        CdmForm form = new CdmForm();

        assertThat(FormBinder.bind(form, request, Locale.ENGLISH)).isEmpty();

        assertThat(form.forward).isEqualTo("patientWhoMetGuideline");
        assertThat(form.values).isEmpty();
        assertThat(MappedFormValues.get(request, "measurementType0")).isEqualTo("FAKE");
    }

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

    @Test
    @DisplayName("should read the value(key) names through MappedFormValues in every CDM report controller")
    void shouldReadTheRequest_inEveryCdmController() throws Exception {
        Path dir = Path.of("src", "main", "java", "io", "github", "carlos_emr", "carlos", "report",
                "oscarMeasurements", "pageUtil");
        for (String controller : new String[] {
                "RptSelectCDMReportController.java",
                "RptInitializePatientsMetGuidelineCDMReportController.java",
                "RptInitializePatientsInAbnormalRangeCDMReportController.java",
                "RptInitializeFrequencyOfRelevantTestsCDMReportController.java"}) {
            assertThat(Files.readString(dir.resolve(controller), StandardCharsets.UTF_8))
                    .as(controller)
                    .contains("MappedFormValues.get(request,").doesNotContain("getParameter(\"value(");
        }
    }
}
