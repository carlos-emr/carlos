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
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
@Tag("form")
@DisplayName("Mental Health form pages")
class MentalHealthFormPagesJspRegressionTest {

    private static final Path FORM_DIR = Path.of("src/main/webapp/WEB-INF/jsp/form");
    private static String jsp(String name) throws IOException {
        return Files.readString(FORM_DIR.resolve(name), StandardCharsets.UTF_8);
    }

    @ParameterizedTest(name = "Form {0}")
    @CsvSource({"1,formMentalHealthForm1.jsp", "14,formMentalHealthForm14.jsp", "42,formMentalHealthForm42.jsp"})
    @DisplayName("should title each Mental Health Act form after itself, not the lab requisition")
    void shouldTitleForm_afterItself(String number, String name) throws IOException {
        assertThat(jsp(name)).doesNotContain("Laboratory Requisition")
                .contains("<title><fmt:message key=\"form.mentalHealthForm" + number + ".title\"/></title>");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"formMentalHealthForm1.jsp", "formMentalHealthForm14.jsp", "formMentalHealthForm42.jsp"})
    @DisplayName("should post the version opened by the Mental Health Act form")
    void shouldPostSourceVersion_whenSavingMentalHealthActForm(String name) throws IOException {
        // These tables expose lowercase id. Reading ID from the record used to post zero on every edit.
        String page = jsp(name).replaceAll("\\s+", " ");
        assertThat(page).contains("<input type=\"hidden\" name=\"formId\" "
                + "value=\"<carlos:encode value='<%= String.valueOf(formId) %>' context=\"htmlAttribute\"/>\"/>")
                .doesNotContain("name=\"ID\"");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"formMentalHealthForm14.jsp", "formMentalHealthForm42.jsp"})
    @DisplayName("should validate the form's own dates, not the lab requisition's")
    void shouldNotCheckLabRequisitionDates_onSave(String name) throws IOException {
        assertThat(jsp(name)).doesNotContain("b_dateSigned").doesNotContain("o_specimenCollectionDate")
                .contains("<fmt:message key=\"form.mentalHealthAct.invalidDate\" var=\"mentalHealthInvalidDateMessage\"/>");
    }
}
