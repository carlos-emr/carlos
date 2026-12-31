/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The page that asks for the name and the size of a new immunization set. */
@Tag("unit")
@Tag("prevention")
@DisplayName("Name and size of a new immunization set")
class EctImmCreateImmunizationSetInitControllerUnitTest {

    private static final String PAGES = "/WEB-INF/jsp/encounter/immunization/config/";

    private MockHttpServletRequest request;

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "NULL", value = {
            "NULL|NULL|NULL|You must enter a Set Name;You must enter a Row Number;You must enter a Column number",
            "FAKE set|0|3|Row value must be greater than 0", "' '|3|3|You must enter a Set Name",
            "FAKE set|3|x|You must enter a numeric value for the Columns",
            "FAKE set|x|-1|You must enter a numeric value for the Rows;Column value must be greater than 0",
            "FAKE set|' 3'|1.5|You must enter a numeric value for the Rows;You must enter a numeric value for the Columns",
            "FAKE set|2147483648|-0|You must enter a numeric value for the Rows;Column value must be greater than 0",
            "FAKE set|' '||You must enter a Row Number;You must enter a Column number"})
    @DisplayName("should show the form again with the reasons")
    void shouldShowFormAgain_whenValueCannotBeUsed(String name, String rows, String columns, String reasons)
            throws Exception {
        MockHttpServletResponse answer = send(true, name, rows, columns);

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getForwardedUrl()).isEqualTo(PAGES + "CreateImmunizationSetInit.jsp");
        assertThat(((Map<?, ?>) request.getAttribute("fieldErrors")).values()).asString()
                .isEqualTo(Stream.of(reasons.split(";")).map(List::of).toList().toString());
    }

    @Test
    @DisplayName("should go on to the table with the chosen size")
    void shouldGoOn_withUsableValues() throws Exception {
        assertThat(send(true, "FAKE set", "2147483647", "+1").getForwardedUrl())
                .isEqualTo(PAGES + "CreateImmunizationSetConfig.jsp");
        MockHttpServletResponse answer = send(true, "FAKE set", "2", "3");

        assertThat(answer.getForwardedUrl()).isEqualTo(PAGES + "CreateImmunizationSetConfig.jsp");
        assertThat(request.getAttribute("name")).isEqualTo("FAKE set");
        assertThat(request.getAttribute("rows")).isEqualTo("2");
        assertThat(request.getAttribute("cols")).isEqualTo("3");
    }

    @Test
    @DisplayName("should refuse a user without the right before the values are looked at")
    void shouldRefuseUser_beforeValuesAreChecked() throws Exception {
        assertThat(send(false, null, null, null).getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("fieldErrors")).isNull();
    }

    private MockHttpServletResponse send(boolean allowed, String name, String rows, String columns) throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_prevention"), eq("w"), isNull())).thenReturn(allowed);
        try (PageServletFixture pages = PageServletFixture.with(rights,
                EctImmCreateImmunizationSetInitController.class, EctImmCreateImmunizationSetInitController::new)) {
            request = pages.signedIn("POST", "/encounter/immunization/config/CreateInitImmunization");
            add("setName", name);
            add("numRows", rows);
            add("numCols", columns);
            return pages.send(request);
        }
    }

    private void add(String field, String text) {
        if (text != null) {
            request.addParameter(field, text);
        }
    }
}
