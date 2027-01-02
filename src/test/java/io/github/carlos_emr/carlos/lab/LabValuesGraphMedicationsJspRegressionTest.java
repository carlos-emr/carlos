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
package io.github.carlos_emr.carlos.lab;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import io.github.carlos_emr.carlos.lab.pageUtil.LabValuesController;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * #6325 review: the lab graph page lists the patient's prescriptions, which needs the prescription read
 * right on that patient. The controller decides ({@code LabValuesController.MEDICATIONS_ALLOWED}); the page
 * must keep the prescription query, the picker and the drugs on the graph image inside that decision.
 * A source-pattern guard, because the repository has no JSP render test for this page.
 */
@Tag("unit")
@Tag("lab")
@Tag("security")
@DisplayName("Lab graph page leaves medications out without the prescription right")
class LabValuesGraphMedicationsJspRegressionTest {

    private static final String JSP = "src/main/webapp/WEB-INF/jsp/lab/CA/ON/labValuesGraph.jsp";
    private static final String ASSEMBLER =
            "src/main/java/io/github/carlos_emr/carlos/lab/pageUtil/LabValuesGraphViewModelAssembler.java";
    private static final String CONTROLLER =
            "src/main/java/io/github/carlos_emr/carlos/lab/pageUtil/LabValuesController.java";

    private static String read(String relative) throws IOException {
        Path root = Path.of(System.getProperty("basedir", System.getProperty("user.dir")));
        return Files.readString(root.resolve(relative), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("should pass the gate's decision into the view model assembler")
    void shouldReadTheGatesDecision_fromTheRequestAttribute() throws IOException {
        String controller = read(CONTROLLER);
        String page = read(JSP);

        assertThat(controller).contains("model.addAttribute(MEDICATIONS_ALLOWED, medicationsAllowed);")
                .contains("medicationsAllowed");
        assertThat(page).contains("test=\"${page.medicationsAllowed}\"");
    }

    @Test
    @DisplayName("should run the prescription query and draw the picker only inside the medicationsAllowed block")
    void shouldKeepTheQueryAndPicker_insideTheDecision() throws IOException {
        String assembler = read(ASSEMBLER);
        int blockStart = assembler.indexOf("if (medicationsAllowed) {");
        int query = assembler.indexOf("getUniquePrescriptionsByPatient");
        int outline = assembler.indexOf("getFullOutLine()");
        int returnStmt = assembler.indexOf("return new LabValuesGraphViewModel(", query);

        assertThat(blockStart).as("the gate's decision opens a block").isNotNegative();
        assertThat(query).as("the query").isGreaterThan(blockStart);
        assertThat(outline).as("the prescription outline").isGreaterThan(blockStart);
        assertThat(query).isLessThan(returnStmt);
        assertThat(assembler.indexOf("getUniquePrescriptionsByPatient", query + 1)).as("no second, unguarded query")
                .isNegative();
        assertThat(assembler.indexOf("getFullOutLine()", outline + 1)).as("no second, unguarded outline").isNegative();

        String page = read(JSP);
        int jspGate = page.indexOf("<c:if test=\"${page.medicationsAllowed}\">");
        int picker = page.indexOf("name=\"drug\"");
        int formEnd = page.indexOf("</form>", picker);
        int jspEnd = page.indexOf("</c:if>", formEnd);
        assertThat(jspGate).isNotNegative();
        assertThat(picker).isGreaterThan(jspGate);
        assertThat(formEnd).isLessThan(jspEnd);
    }

    @Test
    @DisplayName("should drop drug parameters from the graph image address without the right")
    void shouldDropDrugsFromTheGraphImage_withoutTheRight() throws IOException {
        String assembler = read(ASSEMBLER);
        int gate = assembler.indexOf("if (medicationsAllowed) {");
        int drugs = assembler.indexOf("for (String drug : requestedDrugs)");

        assertThat(gate).isNotNegative();
        assertThat(drugs).isGreaterThan(gate);
    }
}
