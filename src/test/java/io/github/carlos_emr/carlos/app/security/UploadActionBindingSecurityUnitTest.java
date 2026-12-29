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
import io.github.carlos_emr.carlos.app.mvc.form.FormShape;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("upload action binding security")
@Tag("unit")
@Tag("security")
class UploadActionBindingSecurityUnitTest {

    @Test
    @DisplayName("should not fill what an upload brings from an ordinary field of the request")
    void shouldLeaveUploadSetters_outOfTheForm() throws Exception {
        for (BindingMethod binding : uploadBindingMethods().toList()) {
            Class<?> type = Class.forName(binding.className());
            Method method = type.getMethod(binding.methodName(), binding.parameterType());
            String setter = method.getName();
            String field = Character.toLowerCase(setter.charAt(3)) + setter.substring(4);

            assertThat(FormShape.of(type).names()).as("%s#%s", binding.className(), setter)
                    .doesNotContainKeys(field, setter.substring(3));
        }
    }

    @Test
    @DisplayName("should never accept a file as the value of a field")
    void shouldFillNoFile_fromAnyRequest() {
        assertThat(PageControllers.all()).hasSizeGreaterThan(900).allSatisfy(type ->
                assertThat(FormShape.of(type).names().values()).as(type.getName())
                        .doesNotContain(File.class, Path.class, UploadedFile.class));
    }

    @Test
    @DisplayName("should classify every Upload2Action and keep multipart uploads on PathValidationUtils")
    void shouldKeepUploadActionsConsistent_withPathValidationUtilsPattern() throws Exception {
        Set<Path> classifiedActions = Stream.concat(
                        multipartUploadActionSources().map(Path::of),
                        nonMultipartUploadActionSources().map(Path::of))
                .collect(Collectors.toSet());
        Set<Path> discoveredActions;
        try (Stream<Path> paths = Files.walk(Path.of("src/main/java"))) {
            discoveredActions = paths
                    .filter(path -> path.getFileName().toString().endsWith("Upload2Action.java"))
                    .collect(Collectors.toSet());
        }

        assertThat(classifiedActions)
                .as("Every *Upload2Action must be classified as multipart-upload or documented non-multipart")
                .containsExactlyInAnyOrderElementsOf(discoveredActions);

        for (String sourcePath : multipartUploadActionSources().toList()) {
            String source = Files.readString(Path.of(sourcePath));
            String filenameValidationSource = sourcePath.endsWith("DocumentIntakeUpload2Action.java")
                    ? source + "\n" + Files.readString(Path.of(
                            "src/main/java/io/github/carlos_emr/carlos/documentManager/upload/DocumentUploadService.java"))
                    : source;

            assertThat(source)
                    .as("%s must validate uploaded temp files through PathValidationUtils", sourcePath)
                    .containsPattern("PathValidationUtils\\.(validateUpload|validateUploadContent)");
            assertThat(filenameValidationSource)
                    .as("%s must validate client filenames through approved filename validators", sourcePath)
                    .containsPattern("PathValidationUtils\\.(validateStrictFileName|validateFileName|validateGeneratedFileName)");
        }
    }

    private static Stream<String> multipartUploadActionSources() {
        return Stream.of(
                "src/main/java/io/github/carlos_emr/carlos/admin/web/ManageFlowsheetsUpload2Action.java",
                "src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingDocumentErrorReportUpload2Action.java",
                "src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/ScheduleOfBenefitsUpload2Action.java",
                "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/DocumentIntakeUpload2Action.java",
                "src/main/java/io/github/carlos_emr/carlos/eform/upload/HtmlUpload2Action.java",
                "src/main/java/io/github/carlos_emr/carlos/eform/upload/ImageUpload2Action.java",
                "src/main/java/io/github/carlos_emr/carlos/form/pageUtil/FrmXmlUpload2Action.java",
                "src/main/java/io/github/carlos_emr/carlos/integration/mcedt/mailbox/Upload2Action.java",
                "src/main/java/io/github/carlos_emr/carlos/lab/ca/all/pageUtil/InsideLabUpload2Action.java",
                "src/main/java/io/github/carlos_emr/carlos/lab/ca/all/pageUtil/LabUpload2Action.java",
                "src/main/java/io/github/carlos_emr/carlos/lab/ca/bc/PathNet/pageUtil/LabUpload2Action.java",
                "src/main/java/io/github/carlos_emr/carlos/lab/ca/on/CML/Upload/LabUpload2Action.java"
        );
    }

    private static Stream<String> nonMultipartUploadActionSources() {
        return Stream.of(
                // Authenticated CSRF-protected bounded application/octet-stream chunks, not multipart.
                // Owned spool paths/filenames and quotas are enforced by CdsUploadService; no file setters.
                "src/main/java/io/github/carlos_emr/carlos/demographic/cdsimport/web/CdsUpload2Action.java",
                // Raw Base64/request-stream signature upload; validates its generated temp path.
                "src/main/java/io/github/carlos_emr/carlos/signature/action/SaveSignatureUpload2Action.java",
                // MCEDT session submitter; actual mailbox file upload is the sibling mailbox action.
                "src/main/java/io/github/carlos_emr/carlos/integration/mcedt/Upload2Action.java",
                // View gates that render upload forms but do not receive multipart files.
                "src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/ViewBenefitScheduleUpload2Action.java",
                "src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingOnUpload2Action.java",
                "src/main/java/io/github/carlos_emr/carlos/lab/gate/ViewInsideLabUpload2Action.java",
                // Form XML import page gate; the sibling FrmXmlUpload2Action receives multipart data.
                "src/main/java/io/github/carlos_emr/carlos/form/gate/ViewFormXmlUpload2Action.java"
        );
    }

    private static Stream<BindingMethod> uploadBindingMethods() {
        return Stream.of(
                binding("io.github.carlos_emr.carlos.admin.web.ManageFlowsheetsUpload2Action", "withUploadedFiles", List.class),
                binding("io.github.carlos_emr.carlos.eform.upload.HtmlUpload2Action", "setFormHtml", File.class),
                binding("io.github.carlos_emr.carlos.eform.upload.HtmlUpload2Action", "setFormHtmlContentType", String.class),
                binding("io.github.carlos_emr.carlos.eform.upload.HtmlUpload2Action", "setFormHtmlFileName", String.class),
                binding("io.github.carlos_emr.carlos.eform.upload.ImageUpload2Action", "setImage", File.class),
                binding("io.github.carlos_emr.carlos.eform.upload.ImageUpload2Action", "setImageFileContentType", String.class),
                binding("io.github.carlos_emr.carlos.eform.upload.ImageUpload2Action", "setImageFileName", String.class),
                binding("io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctAddMeasurementStyleSheet2Action", "setFile", File.class),
                binding("io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctAddMeasurementStyleSheet2Action", "setFileFileName", String.class),
                // Letter template upload (issue #3963): set through withUploadedFiles only.
                binding("io.github.carlos_emr.carlos.report.pageUtil.ManagePatientLetters2Action", "setReportFile", File.class),
                binding("io.github.carlos_emr.carlos.report.pageUtil.ManagePatientLetters2Action", "setReportFileFileName", String.class),
                binding("io.github.carlos_emr.carlos.form.pageUtil.FrmXmlUpload2Action", "setFile1", File.class),
                binding("io.github.carlos_emr.carlos.form.pageUtil.FrmXmlUpload2Action", "setFile1ContentType", String.class),
                binding("io.github.carlos_emr.carlos.form.pageUtil.FrmXmlUpload2Action", "setFile1FileName", String.class),
                binding("io.github.carlos_emr.carlos.integration.mcedt.mailbox.Upload2Action", "setAddUploadFile", File.class),
                binding("io.github.carlos_emr.carlos.integration.mcedt.mailbox.Upload2Action", "setAddUploadFileContentType", String.class),
                binding("io.github.carlos_emr.carlos.integration.mcedt.mailbox.Upload2Action", "setAddUploadFileFileName", String.class),
                binding("io.github.carlos_emr.carlos.integration.mcedt.mailbox.Upload2Action", "setFileName", String.class),
                binding("io.github.carlos_emr.carlos.lab.ca.all.pageUtil.InsideLabUpload2Action", "setImportFiles", List.class),
                binding("io.github.carlos_emr.carlos.lab.ca.all.pageUtil.InsideLabUpload2Action", "setImportFilesContentType", List.class),
                binding("io.github.carlos_emr.carlos.lab.ca.all.pageUtil.InsideLabUpload2Action", "setImportFilesFileName", List.class),
                binding("io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabUpload2Action", "setImportFile", File.class),
                binding("io.github.carlos_emr.carlos.lab.ca.bc.PathNet.pageUtil.LabUpload2Action", "setImportFile", File.class),
                binding("io.github.carlos_emr.carlos.lab.ca.on.CML.Upload.LabUpload2Action", "setImportFile", File.class),
                binding("io.github.carlos_emr.carlos.login.UploadLoginText2Action", "setImportFile", File.class),
                binding("io.github.carlos_emr.carlos.provider.web.ProviderSignatureStamp2Action", "setImage", File.class),
                binding("io.github.carlos_emr.carlos.provider.web.ProviderSignatureStamp2Action", "setImageFileContentType", String.class),
                binding("io.github.carlos_emr.carlos.provider.web.ProviderSignatureStamp2Action", "setImageFileName", String.class),
                binding("io.github.carlos_emr.carlos.report.reportByTemplate.actions.UploadTemplates2Action", "setTemplateFile", File.class),
                // MCEDT Update Upload (#2212): set through withUploadedFiles only.
                binding("io.github.carlos_emr.carlos.integration.mcedt.Update2Action", "setContent", File.class),
                // File fields no request ever fills (#2212).
                binding("io.github.carlos_emr.carlos.eform.actions.HtmlEdit2Action", "setUploadFile", File.class),
                binding("io.github.carlos_emr.carlos.documentManager.actions.AddEditHtml2Action", "setDocFile", File.class),
                binding("io.github.carlos_emr.carlos.documentManager.actions.AddEditHtml2Action", "setFiledata", File.class),
                binding("io.github.carlos_emr.carlos.casemgmt.web.CaseManagementView2Action", "setImageFile", File.class)
        );
    }

    private static BindingMethod binding(String className, String methodName, Class<?> parameterType) {
        return new BindingMethod(className, methodName, parameterType);
    }

    private record BindingMethod(String className, String methodName, Class<?> parameterType) {
    }
}
