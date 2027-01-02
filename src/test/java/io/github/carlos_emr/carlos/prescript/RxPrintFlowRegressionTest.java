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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.prescript.web.PatientSelectionController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Rx print flow regression Tests")
@Tag("unit")
@Tag("fast")
@Tag("prescript")
class RxPrintFlowRegressionTest {

    private static final Path PRINT_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/rx/Print.jsp");
    private static final Path CHOOSE_DRUG_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/rx/ChooseDrug.jsp");
    private static final Path CHOOSE_DRUG_JS =
            Path.of("src/main/webapp/js/rx/chooseDrug.js");

    @Test
    void shouldRoutePrintSearchAgainThroughRxSearchPatient() throws Exception {
        String printJsp = Files.readString(PRINT_JSP, StandardCharsets.UTF_8);

        assertThat(printJsp)
                .contains("${carlos:forHtmlAttribute(pageContext.request.contextPath)}/rx/searchPatient")
                .contains("type=\"text\" name=\"surname\"")
                .contains("${carlos:forHtmlAttribute(pageContext.request.contextPath)}/rx/ViewPrint")
                .doesNotContain("SearchPatient.jsp")
                .doesNotContain("type=\"checkbox\" name=\"surname\"")
                .doesNotContain("${pageContext.request.contextPath}/rx/choosePatient\" method=\"post\"")
                .doesNotContain("${carlos:forHtmlAttribute(pageContext.request.contextPath)}/rx/choosePatient\" method=\"post\"");

        PageRoutes.Route searchPatient = PageRoutes.of("/rx/searchPatient");
        assertThat(searchPatient.controllerType()).isEqualTo(PatientSelectionController.class);
        assertThat(searchPatient.page()).isEqualTo("/WEB-INF/jsp/rx/Print.jsp");
    }

    @Test
    void shouldKeepIdBasedDrugInfoLookupOnBnPath() throws Exception {
        String chooseDrugJsp = Files.readString(CHOOSE_DRUG_JSP, StandardCharsets.UTF_8);
        String chooseDrugJs = Files.readString(CHOOSE_DRUG_JS, StandardCharsets.UTF_8);

        assertThat(chooseDrugJsp)
                .contains("/js/rx/chooseDrug.js")
                .contains("<c:param name=\"BN\" value=\"${drug.pKey}\"/>")
                .contains("data-on-click=\"rx-choose.info-bn\"")
                .contains("data-drug=\"${carlos:forHtmlAttribute(drug.pKey)}\"")
                .doesNotContain("<c:param name=\"GN\" value=\"${drug.pKey}\"/>")
                .doesNotContain("drugInfo?GN=");

        assertThat(chooseDrugJs)
                .contains("'rx-choose.info-bn': function (control, event) {\n"
                        + "            event.preventDefault();\n"
                        + "            openDrugInfo('BN', control.dataset.drug);\n"
                        + "        }")
                .doesNotContain("drugInfo?GN=");
    }
}
