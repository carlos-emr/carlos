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
package io.github.carlos_emr.carlos.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.lab.pageUtil.LabPatientController;
import io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService;
import io.github.carlos_emr.carlos.lab.service.LabPatientUnlinkService;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.mds.web.OpenEChartViewModel;
import io.github.carlos_emr.carlos.mds.web.PatientSearchViewModelAssembler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ui.ExtendedModelMap;

import static org.mockito.Mockito.mock;

/**
 * Pages that link to a patient or a claim by its number: the Open E-Chart page only accepts a numeric
 * patient number (anything else goes to the patient search), and the teleplan reports only link an
 * office number that is numeric. Each test takes the pattern the page itself uses and checks it
 * against numbers and non-numbers.
 *
 * @since 2026-10-08
 */
@DisplayName("Numeric patient and office numbers on lab and teleplan links")
@Tag("unit")
class NumericLinkNumberJspRegressionTest {

    private static final String BASEDIR_PROPERTY = "basedir";
    private static final Path JSP_DIR = resolveProjectPath(Path.of("src/main/webapp/WEB-INF/jsp"));
    /** The pattern in a {@code value.matches("...")} call, as written in the JSP's Java source. */
    private static final Pattern MATCHES_CALL = Pattern.compile("\\.matches\\(\"((?:[^\"\\\\]|\\\\.)*)\"\\)");
    private static final String[] NOT_NUMBERS = {"", " 12", "12 ", "12a", "-12", "1.5", "1e3", "null",
        "12-3", "A12", "12/3", "\u0661\u0662\u0663"};

    @Test
    @DisplayName("should send anything but a patient number to the patient search before the page is drawn")
    void shouldRedirectToPatientSearch_whenPatientNumberIsNotNumeric() throws IOException {
        LabPatientController controller = new LabPatientController(mock(PatientLabRoutingDao.class),
                mock(LabAssignmentReviewService.class), mock(MrpRoutingService.class),
                mock(LabPatientUnlinkService.class), mock(PatientSearchViewModelAssembler.class));
        for (String valid : new String[] {"123", "0042"}) {
            ExtendedModelMap model = new ExtendedModelMap();
            assertThat(controller.showChart(valid, "5", "HL7", null, model)).isEqualTo("oscarMDS/OpenEChart");
            assertThat(((OpenEChartViewModel) model.getAttribute("page")).chartUrl())
                    .startsWith("/encounter/IncomingEncounter?demographicNo=" + valid + "&");
        }
        for (String notANumber : NOT_NUMBERS) {
            ExtendedModelMap model = new ExtendedModelMap();
            assertThat(controller.showChart(notANumber, "5", "HL7", "FAKE", model))
                    .as("redirects \"%s\"", notANumber)
                    .startsWith("redirect:/oscarMDS/ViewPatientSearch?search_mode=search_name&limit1=0&limit2=10");
            assertThat(model.getAttribute("page")).isNull();
        }
        String jsp = read("oscarMDS/OpenEChart.jsp");
        assertThat(jsp).doesNotContain("request.getParameter(\"demographicNo\")");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "billing/CA/BC/genTAS00.jsp",
            "billing/CA/BC/genTAS01.jsp",
            "billing/CA/BC/genTAS00ByOfficeNo.jsp"})
    @DisplayName("should link an office number to its claim only when it is numeric")
    void shouldLinkOfficeNumber_onlyWhenNumeric(String page) throws IOException {
        String assembler = Files.readString(
                Path.of("src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/RemittanceViewModelAssembler.java"));
        String declaration = "boolean numeric = result.getOfficeNo() != null && result.getOfficeNo().matches(";
        int declaredAt = assembler.indexOf(declaration);
        assertThat(declaredAt).as("the assembler decides whether its office number links").isNotNegative();
        assertNumbersOnly(patternAt(assembler, declaredAt));

        String jsp = read(page);
        int linkAt = jsp.indexOf("reprocessBill?billingmaster_no=");
        assertThat(linkAt).as("the claim link").isPositive();
        assertThat(jsp.indexOf("reprocessBill?billingmaster_no=", linkAt + 1)).as("one claim link per row").isNegative();
        assertThat(jsp).contains("<c:when test=\"${row.officeNoLinked()}\"><a href=");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"billing/CA/BC/genTAS00.jsp", "billing/CA/BC/genTAS01.jsp"})
    @DisplayName("should keep a moved payee's numeric folio out of local claim links")
    void shouldLeaveTransferredFolioUnlinked_whenListingRemittanceDetails(String page) throws IOException {
        String assembler = Files.readString(
                Path.of("src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/RemittanceViewModelAssembler.java"));
        int start = assembler.indexOf("boolean officeNoLinked = ");
        assertThat(start).isNotNegative();
        String condition = assembler.substring(start, assembler.indexOf(';', start));
        assertThat(condition).contains("!RECORD_TYPE_TRANSFERRED.equals(s00Type)");
        assertThat(assembler).contains("RECORD_TYPE_TRANSFERRED = \"S00\"");
        assertThat(read(page)).contains("<c:when test=\"${row.officeNoLinked()}\">");
    }

    private static void assertNumbersOnly(Pattern numbers) {
        assertThat("123").matches(numbers);
        assertThat("0042").matches(numbers);
        for (String notANumber : NOT_NUMBERS) {
            assertThat(numbers.matcher(notANumber).matches()).as("accepts \"%s\"", notANumber).isFalse();
        }
    }

    /** The pattern of the first {@code .matches("...")} call at or after {@code from}, unescaped from Java source. */
    private static Pattern patternAt(String jsp, int from) {
        Matcher call = MATCHES_CALL.matcher(jsp);
        assertThat(call.find(from)).as("a .matches(\"...\") check").isTrue();
        return Pattern.compile(call.group(1).replace("\\\\", "\\"));
    }

    private static String read(String page) throws IOException {
        return Files.readString(JSP_DIR.resolve(page), StandardCharsets.UTF_8);
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of(System.getProperty(BASEDIR_PROPERTY, System.getProperty("user.dir")))
                .toAbsolutePath()
                .normalize();
        for (int checkedParents = 0; current != null && checkedParents < 6; checkedParents++) {
            Path candidate = current.resolve(relativePath).normalize();
            if (Files.isRegularFile(candidate) || Files.isDirectory(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Unable to locate " + relativePath + " from "
                + System.getProperty(BASEDIR_PROPERTY, System.getProperty("user.dir")));
    }
}
