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
package io.github.carlos_emr.carlos.app.security;

import io.github.carlos_emr.carlos.app.mvc.PageControllers;
import io.github.carlos_emr.carlos.app.mvc.form.FormFields;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("upload action binding security")
@Tag("unit")
@Tag("security")
class UploadActionBindingSecurityUnitTest {

    /** The class that checks the file name of an upload, where the controller leaves that to another one. */
    private static final Map<String, String> NAME_CHECKED_IN = Map.of(
            "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/DocumentIntakeUploadController.java",
            "src/main/java/io/github/carlos_emr/carlos/documentManager/upload/DocumentUploadService.java",
            "src/main/java/io/github/carlos_emr/carlos/integration/mcedt/mailbox/UploadController.java",
            "src/main/java/io/github/carlos_emr/carlos/integration/mcedt/mailbox/OutboxFile.java",
            "src/main/java/io/github/carlos_emr/carlos/lab/ca/all/pageUtil/SignedLabUploadController.java",
            "src/main/java/io/github/carlos_emr/carlos/lab/service/SignedLabImportService.java",
            "src/main/java/io/github/carlos_emr/carlos/lab/ca/bc/PathNet/pageUtil/PathNetLabUploadController.java",
            "src/main/java/io/github/carlos_emr/carlos/lab/service/PathNetLabImportService.java",
            "src/main/java/io/github/carlos_emr/carlos/lab/ca/on/CML/Upload/CmlLabUploadController.java",
            "src/main/java/io/github/carlos_emr/carlos/lab/service/CmlLabImportService.java");

    /** Fewer than there are. A check that found nothing to look at would pass as well. */
    private static final int CONTROLLERS = 600;

    @Test
    @DisplayName("should not fill what an upload brings from an ordinary field of the request")
    void shouldLeaveUploadSetters_outOfTheForm() throws Exception {
        for (BindingMethod binding : uploadBindingMethods().toList()) {
            Class<?> type = Class.forName(binding.className());
            Method method = type.getMethod(binding.methodName(), binding.parameterType());
            String setter = method.getName();
            String field = Character.toLowerCase(setter.charAt(3)) + setter.substring(4);

            assertThat(FormFields.of(type)).as("%s#%s", binding.className(), setter)
                    .doesNotContainKeys(field, setter.substring(3));
        }
    }

    @Test
    @DisplayName("should never accept a file as the value of a field")
    void shouldFillNoFile_fromAnyRequest() {
        assertThat(PageControllers.all()).hasSizeGreaterThan(CONTROLLERS).allSatisfy(type ->
                assertThat(FormFields.of(type).values()).as(type.getName())
                        .doesNotContain(File.class, Path.class, UploadedFile.class));
    }

    @Test
    @DisplayName("should classify every UploadController and keep multipart uploads on PathValidationUtils")
    void shouldKeepUploadActionsConsistent_withPathValidationUtilsPattern() throws Exception {
        Set<Path> classifiedActions = Stream.concat(
                        multipartUploadActionSources().map(Path::of),
                        nonMultipartUploadActionSources().map(Path::of))
                .collect(Collectors.toSet());
        Set<Path> discoveredActions;
        try (Stream<Path> paths = Files.walk(Path.of("src/main/java"))) {
            discoveredActions = paths
                    .filter(path -> path.getFileName().toString().endsWith("UploadController.java"))
                    .collect(Collectors.toSet());
        }

        assertThat(classifiedActions)
                .as("Every *UploadController must be classified as multipart-upload or documented non-multipart")
                .containsExactlyInAnyOrderElementsOf(discoveredActions);

        for (String sourcePath : multipartUploadActionSources().toList()) {
            String source = Files.readString(Path.of(sourcePath));
            String nameCheck = NAME_CHECKED_IN.getOrDefault(sourcePath, sourcePath);

            // Only the page servlet makes a MultipartFile. A File can lie anywhere, so its place is checked.
            if (!source.contains("MultipartFile")) {
                assertThat(source)
                        .as("%s must validate uploaded temp files through PathValidationUtils", sourcePath)
                        .containsPattern("PathValidationUtils\\.(validateUpload|validateUploadContent)");
            }
            assertThat(Files.readString(Path.of(nameCheck)))
                    .as("%s must validate client filenames through approved filename validators", sourcePath)
                    .containsPattern("PathValidationUtils\\.(validateStrictFileName|validateFileName|validateGeneratedFileName)");
        }
    }

    private static Stream<String> multipartUploadActionSources() {
        return Stream.of(
                "src/main/java/io/github/carlos_emr/carlos/admin/web/ManageFlowsheetsUploadController.java",
                "src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingDocumentErrorReportUploadController.java",
                "src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/ScheduleOfBenefitsUploadController.java",
                "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/DocumentIntakeUploadController.java",
                "src/main/java/io/github/carlos_emr/carlos/eform/upload/HtmlUploadController.java",
                "src/main/java/io/github/carlos_emr/carlos/eform/upload/ImageUploadController.java",
                "src/main/java/io/github/carlos_emr/carlos/form/pageUtil/FrmXmlUploadController.java",
                "src/main/java/io/github/carlos_emr/carlos/integration/mcedt/mailbox/UploadController.java",
                "src/main/java/io/github/carlos_emr/carlos/lab/ca/all/pageUtil/InsideLabUploadController.java",
                "src/main/java/io/github/carlos_emr/carlos/lab/ca/all/pageUtil/SignedLabUploadController.java",
                "src/main/java/io/github/carlos_emr/carlos/lab/ca/bc/PathNet/pageUtil/PathNetLabUploadController.java",
                "src/main/java/io/github/carlos_emr/carlos/lab/ca/on/CML/Upload/CmlLabUploadController.java"
        );
    }

    private static Stream<String> nonMultipartUploadActionSources() {
        return Stream.of(
                // Authenticated CSRF-protected bounded application/octet-stream chunks, not multipart.
                // Owned spool paths/filenames and quotas are enforced by CdsUploadService; no file setters.
                "src/main/java/io/github/carlos_emr/carlos/demographic/cdsimport/web/CdsUploadController.java",
                // Raw Base64/request-stream signature upload; validates its generated temp path.
                "src/main/java/io/github/carlos_emr/carlos/signature/action/SaveSignatureUploadController.java",
                // Sends files that were uploaded before; the upload itself is in the mailbox package.
                "src/main/java/io/github/carlos_emr/carlos/integration/mcedt/UploadController.java",
                // Sends the files of the outbox to the Ministry; it receives none.
                "src/main/java/io/github/carlos_emr/carlos/integration/mcedt/mailbox/AutomaticUploadController.java",
                // View gates that render upload forms but do not receive multipart files.
                "src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/ViewBenefitScheduleUploadController.java",
                "src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingOnUploadController.java",
                "src/main/java/io/github/carlos_emr/carlos/lab/gate/ViewInsideLabUploadController.java",
                // Form XML import page gate; the sibling FrmXmlUploadController receives multipart data.
                "src/main/java/io/github/carlos_emr/carlos/form/gate/ViewFormXmlUploadController.java"
        );
    }

    private static Stream<BindingMethod> uploadBindingMethods() {
        return Stream.of(
                binding("io.github.carlos_emr.carlos.admin.web.ManageFlowsheetsUploadController", "withUploadedFiles", List.class),
                binding("io.github.carlos_emr.carlos.eform.upload.HtmlUploadController", "setFormHtml", File.class),
                binding("io.github.carlos_emr.carlos.eform.upload.HtmlUploadController", "setFormHtmlContentType", String.class),
                binding("io.github.carlos_emr.carlos.eform.upload.HtmlUploadController", "setFormHtmlFileName", String.class),
                binding("io.github.carlos_emr.carlos.eform.upload.ImageUploadController", "setImage", File.class),
                binding("io.github.carlos_emr.carlos.eform.upload.ImageUploadController", "setImageFileContentType", String.class),
                binding("io.github.carlos_emr.carlos.eform.upload.ImageUploadController", "setImageFileName", String.class),
                binding("io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctAddMeasurementStyleSheetController", "setFile", File.class),
                binding("io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctAddMeasurementStyleSheetController", "setFileFileName", String.class),
                // Letter template upload (issue #3963): set through withUploadedFiles only.
                binding("io.github.carlos_emr.carlos.report.pageUtil.ManagePatientLettersController", "setReportFile", File.class),
                binding("io.github.carlos_emr.carlos.report.pageUtil.ManagePatientLettersController", "setReportFileFileName", String.class),
                binding("io.github.carlos_emr.carlos.form.pageUtil.FrmXmlUploadController", "setFile1", File.class),
                binding("io.github.carlos_emr.carlos.form.pageUtil.FrmXmlUploadController", "setFile1ContentType", String.class),
                binding("io.github.carlos_emr.carlos.form.pageUtil.FrmXmlUploadController", "setFile1FileName", String.class),
                binding("io.github.carlos_emr.carlos.lab.ca.all.pageUtil.InsideLabUploadController", "setImportFiles", List.class),
                binding("io.github.carlos_emr.carlos.lab.ca.all.pageUtil.InsideLabUploadController", "setImportFilesContentType", List.class),
                binding("io.github.carlos_emr.carlos.lab.ca.all.pageUtil.InsideLabUploadController", "setImportFilesFileName", List.class),
                binding("io.github.carlos_emr.carlos.provider.web.ProviderSignatureStampController", "setImage", File.class),
                binding("io.github.carlos_emr.carlos.provider.web.ProviderSignatureStampController", "setImageFileContentType", String.class),
                binding("io.github.carlos_emr.carlos.provider.web.ProviderSignatureStampController", "setImageFileName", String.class),
                binding("io.github.carlos_emr.carlos.report.reportByTemplate.actions.UploadTemplatesController", "setTemplateFile", File.class),
                // File fields no request ever fills (#2212).
                binding("io.github.carlos_emr.carlos.eform.actions.HtmlEditController", "setUploadFile", File.class),
                binding("io.github.carlos_emr.carlos.documentManager.actions.AddEditHtmlController", "setDocFile", File.class),
                binding("io.github.carlos_emr.carlos.documentManager.actions.AddEditHtmlController", "setFiledata", File.class),
                binding("io.github.carlos_emr.carlos.casemgmt.web.CaseManagementViewController", "setImageFile", File.class)
        );
    }

    private static BindingMethod binding(String className, String methodName, Class<?> parameterType) {
        return new BindingMethod(className, methodName, parameterType);
    }

    private record BindingMethod(String className, String methodName, Class<?> parameterType) {
    }
}
