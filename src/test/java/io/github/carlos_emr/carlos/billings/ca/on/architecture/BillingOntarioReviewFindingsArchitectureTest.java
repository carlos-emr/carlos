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
package io.github.carlos_emr.carlos.billings.ca.on.architecture;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ViewBillingTAController;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingBatchHeaderDto;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingProviderDto;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingDataLoadException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFileWriteException;
import io.github.carlos_emr.carlos.billings.ca.on.service.MohReportImportService;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.web.BillingDocumentErrorReportUploadController;
import io.github.carlos_emr.carlos.billings.ca.on.web.OnMohLReportController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;

/** Architecture guard coverage for the Ontario billing review-findings refactor boundaries. */
@DisplayName("Ontario billing review finding architecture checks")
@Tag("unit")
@Tag("billing")
class BillingOntarioReviewFindingsArchitectureTest {

    @Test
    void shouldKeepSharedDaoInterfacesFreeOfOntarioDtoTypes_forArchitectureContract() throws Exception {
        List<Path> files = List.of(
                Path.of("src/main/java/io/github/carlos_emr/carlos/commn/dao/OscarAppointmentDao.java"),
                Path.of("src/main/java/io/github/carlos_emr/carlos/commn/dao/RaDetailDao.java"),
                Path.of("src/main/java/io/github/carlos_emr/carlos/commn/dao/ReportProviderDao.java"),
                Path.of("src/main/java/io/github/carlos_emr/carlos/commn/dao/DiagnosticCodeDao.java"));

        for (Path file : files) {
            assertThat(Files.readString(file))
                    .describedAs(file.toString())
                    .doesNotContain("billings.ca.on.dto");
        }
    }

    /** The same exceptions as in OntarioBillingRoutesTest, thrown where Ontario's own pages say nothing useful. */
    @ParameterizedTest
    @ValueSource(classes = {BillingValidationException.class, BillingFileWriteException.class, BillingDataLoadException.class})
    void shouldKeepOntarioErrorPages_outOfBcBilling(Class<? extends Exception> failure) throws Exception {
        ViewBillingTAController controller = mock(ViewBillingTAController.class);
        when(controller.execute()).thenThrow(failure.getConstructor(String.class).newInstance("FAKE detail"));

        MockHttpServletResponse response = answerOf(controller);

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/errorpage.jsp");
        assertThat(response.getStatus()).isEqualTo(500);
    }

    @Test
    void shouldShowTheSharedRefusalPage_forAMissingRightInBcBilling() throws Exception {
        ViewBillingTAController controller = mock(ViewBillingTAController.class);
        when(controller.execute()).thenThrow(new SecurityException("missing required sec object (_billing)"));

        MockHttpServletResponse response = answerOf(controller);

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
        assertThat(response.getStatus()).isEqualTo(403);
    }

    private static MockHttpServletResponse answerOf(ViewBillingTAController controller) throws Exception {
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("billregion", "")).thenReturn("BC");
        SecurityInfoManager everyRight = mock(SecurityInfoManager.class);
        when(everyRight.hasPrivilege(any(), any(), any(), isNull())).thenReturn(true);
        try (PageServletFixture pages = PageServletFixture.with(everyRight, ViewBillingTAController.class, () -> controller);
             MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class)) {
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            return pages.send(pages.signedIn("GET", "/billing/CA/BC/ViewBillingTA"));
        }
    }

    @Test
    void shouldKeepPeripheralCopyrightProseIntact_forArchitectureContract() throws Exception {
        assertThat(Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/commn/dao/DemographicDaoImpl.java")))
                .contains("This software was written for")
                .contains("Centre for Research on Inner City Health, St. Michael's Hospital,")
                .contains("Modifications made by Magenta Health in 2024.");
        assertThat(Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/utility/SpringUtils.java")))
                .contains("This software was written for")
                .contains("Centre for Research on Inner City Health, St. Michael's Hospital,");
        assertThat(Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/webserv/rest/ScheduleService.java")))
                .contains("This software was written for the")
                .contains("Department of Family Medicine")
                .contains("McMaster University");
    }

    @Test
    void shouldKeepClaimDtos_asCamelCaseRecords() throws Exception {
        String header = Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/billings/ca/on/dto/BillingClaimHeaderDto.java"));
        String item = Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/billings/ca/on/dto/BillingClaimItemDto.java"));

        assertThat(header)
                .contains("public record BillingClaimHeaderDto")
                .doesNotContain("getTransc_id")
                .doesNotContain("getRef_num");
        assertThat(item)
                .contains("public record BillingClaimItemDto")
                .doesNotContain("getTransc_id")
                .doesNotContain("getService_date");
    }

    @Test
    void shouldKeepLegacyOntarioDtosUsingCamelCaseFields_withCompatibilityAccessors() {
        assertThat(Arrays.stream(BillingProviderDto.class.getDeclaredFields())
                .map(Field::getName))
                .doesNotContain("hso_no")
                .contains("hsoNo");
        assertThat(Arrays.stream(BillingBatchHeaderDto.class.getDeclaredFields())
                .map(Field::getName))
                .doesNotContain("disk_id", "transc_id", "rec_id", "spec_id",
                        "moh_office", "batch_id", "group_num", "provider_reg_num",
                        "h_count", "r_count", "t_count", "batch_date")
                .contains("diskId", "transcId", "recId", "specId", "mohOffice",
                        "batchId", "groupNum", "providerRegNum", "hCount",
                        "rCount", "tCount", "batchDate");

        BillingProviderDto provider = new BillingProviderDto();
        provider.setHsoNo("HSO");
        assertThat(provider.getHso_no()).isEqualTo("HSO");
        provider.setHso_no("LEGACY");
        assertThat(provider.getHsoNo()).isEqualTo("LEGACY");

        BillingBatchHeaderDto header = new BillingBatchHeaderDto();
        header.setDiskId("42");
        header.setTransc_id("BH");
        header.setMohOffice("G");
        header.setBatch_date("2026-05-01");
        assertThat(header.getDisk_id()).isEqualTo("42");
        assertThat(header.getTranscId()).isEqualTo("BH");
        assertThat(header.getMoh_office()).isEqualTo("G");
        assertThat(header.getBatchDate()).isEqualTo("2026-05-01");
    }

    @Test
    void shouldKeepBillingDataLoadExceptionContextKeysFreeOfPhi_forArchitectureContract() throws Exception {
        List<String> forbiddenPhiKeys = List.of(
                "\"hin\"",
                "\"healthCard\"",
                "\"healthcard\"",
                "\"firstName\"",
                "\"lastName\"",
                "\"patientName\"",
                "\"address\"",
                "\"diagnosis\"",
                "\"diagCode\"");

        try (Stream<Path> paths = Files.walk(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/billings/ca/on"))) {
            for (Path file : paths.filter(path -> path.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file);
                if (!source.contains("BillingDataLoadException")) {
                    continue;
                }
                assertThat(source)
                        .describedAs("BillingDataLoadException context in %s must use PHI-safe keys", file)
                        .doesNotContain(forbiddenPhiKeys.toArray(String[]::new));
            }
        }
    }

    @Test
    void shouldAnswerForwardsBetweenPages_forDocumentUploadCompatibility(@TempDir Path directory) throws Exception {
        // A servlet answers forwards as well as requests; a filter would have to name FORWARD.
        assertThat(Files.readString(Path.of("src/main/webapp/WEB-INF/web.xml")))
                .containsSubsequence("<servlet-mapping>", "<servlet-name>pages</servlet-name>", "<url-pattern>/</url-pattern>",
                        "</servlet-mapping>");
        Path inbox = Files.createDirectory(directory.resolve("FAKE-inbox"));
        Files.writeString(inbox.resolve("LEES0001.123"), "FAKE outside use report");
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), isNull())).thenReturn(true);
        OnMohLReportController report = mock(OnMohLReportController.class);
        when(report.show(any(), any(), any(), any(), any(), any())).thenAnswer(call -> {
            Object name = call.<HttpServletRequest>getArgument(3).getAttribute("filename");
            call.<HttpServletResponse>getArgument(4).getWriter().write("The page for " + name);
            return null;
        });
        CarlosProperties properties = CarlosProperties.getInstance();
        Object before = properties.setProperty("ONEDT_INBOX", inbox.toString());

        try (JspRenderServer server = JspRenderServer.builder(directory)
                .bean(SecurityInfoManager.class, rights)
                .controller(BillingDocumentErrorReportUploadController.class,
                        () -> new BillingDocumentErrorReportUploadController(
                                new MohReportImportService(null, null, null, null, null)))
                .controller(OnMohLReportController.class, () -> report).start()) {
            JspRenderServer.RenderedPage page = server.open("/oscarBilling/DocumentErrorReportOpen").post()
                    .parameter("filename", "LEES0001.123").render(request -> { });

            assertThat(page.status()).isEqualTo(200);
            assertThat(page.body()).isEqualTo("The page for LEES0001.123");
        } finally {
            if (before == null) {
                properties.remove("ONEDT_INBOX");
            } else {
                properties.setProperty("ONEDT_INBOX", (String) before);
            }
        }
    }
}
