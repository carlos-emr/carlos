/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

package io.github.carlos_emr.carlos.eform.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import org.mockito.MockedStatic;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.eform.data.EForm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@DisplayName("EFormRenderPdfHtmlComposer unit tests")
@Tag("unit")
@Tag("fast")
@Tag("eform")
class EFormRenderPdfHtmlComposerUnitTest {

    @Test
    @DisplayName("should prefer the servlet context path over project_home when building the image servlet base")
    void shouldPreferContextPath_whenBuildingImageServletBase() {
        // The context path is where this webapp — and the image servlet — is actually mounted.
        // project_home is a legacy OscarDocument DIRECTORY name and routinely differs from the
        // context (dev: project_home=oscar, context=/carlos); preferring it emitted
        // /oscar/EFormImageViewForPdfGenerationServlet URLs that 404 and blank the render.
        assertThat(EFormRenderPdfHtmlComposer.imageViewServletBase("/oscar", "/carlos"))
                .isEqualTo("/carlos/EFormImageViewForPdfGenerationServlet");
        assertThat(EFormRenderPdfHtmlComposer.imageViewServletBase("oscar", "/carlos"))
                .isEqualTo("/carlos/EFormImageViewForPdfGenerationServlet");
        assertThat(EFormRenderPdfHtmlComposer.imageViewServletBase("", "/carlos"))
                .isEqualTo("/carlos/EFormImageViewForPdfGenerationServlet");
        assertThat(EFormRenderPdfHtmlComposer.imageViewServletBase(null, "/carlos"))
                .isEqualTo("/carlos/EFormImageViewForPdfGenerationServlet");
    }

    @Test
    @DisplayName("should fall back to normalized project_home slashes when no context path is available")
    void shouldFallBackToNormalizedProjectHome_whenContextPathBlank() {
        // Only with no context path at all does project_home apply — and its slashes are normalized
        // so "/" + "/oscar" can never emit a protocol-relative //oscar/... URL that Chromium
        // resolves to host "oscar" (which the dead proxy would then block).
        assertThat(EFormRenderPdfHtmlComposer.imageViewServletBase("/oscar", ""))
                .isEqualTo("/oscar/EFormImageViewForPdfGenerationServlet");
        assertThat(EFormRenderPdfHtmlComposer.imageViewServletBase("oscar/", null))
                .isEqualTo("/oscar/EFormImageViewForPdfGenerationServlet");
        assertThat(EFormRenderPdfHtmlComposer.imageViewServletBase("/oscar/", "/"))
                .isEqualTo("/oscar/EFormImageViewForPdfGenerationServlet");
        // A slashes-only value normalizes to empty with no context path: the servlet name resolves
        // context-relative ("/<name>"), never "//".
        assertThat(EFormRenderPdfHtmlComposer.imageViewServletBase("/", ""))
                .isEqualTo("/EFormImageViewForPdfGenerationServlet");
    }

    @Test
    @DisplayName("should normalize a valid stored signature URL under the current context path")
    void shouldNormalizeValidStoredSignatureUrl_whenContextScoped() {
        String normalized = EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(
                "/carlos/imageRenderingServlet?source=signature_stored&digitalSignatureId=42&r=99",
                "/carlos");

        assertThat(normalized).isEqualTo("/carlos/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=42");
    }

    @Test
    @DisplayName("should normalize a valid stored signature URL without a context path prefix")
    void shouldUseActiveContext_whenSignatureWasSavedAtRoot() {
        String normalized = EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(
                "/imageRenderingServlet?source=signature_stored&digitalSignatureId=7",
                "/carlos");

        assertThat(normalized).isEqualTo("/carlos/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=7");
    }

    @ParameterizedTest
    @CsvSource({"/carlos, /carlos", "'', /carlos", "/oscar, /carlos"})
    @DisplayName("should keep the exact numeric spelling used by the eForm render grant")
    void shouldKeepOriginalId_whenStoredIdHasPadding(String originalContext, String context) {
        String url = originalContext + "/imageRenderingServlet?digitalSignatureId=0007";
        assertThat(EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(url, context))
                .isEqualTo(context + "/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=0007");
    }

    @ParameterizedTest
    @CsvSource({"/carlos/imageRenderingServlet?digitalSignature%49d=%34%32",
            "/carlos/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=42",
            "/carlos/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=42",
            "/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=42"})
    void shouldUseLocalPdfServlet_whenStoredSignatureIsEncodedOrAlreadyMapped(String reference) {
        assertThat(EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(reference, "/carlos"))
                .isEqualTo("/carlos/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=42");
    }

    @ParameterizedTest(name = "invalid signature URL [{index}]")
    @MethodSource("invalidSignatureUrls")
    @DisplayName("should reject invalid signature URLs")
    void shouldRejectInvalidSignatureUrl_whenNormalizingSignatureUrl(String rawUrl) {
        String normalized = EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(rawUrl, "/carlos");

        assertThat(normalized).isNull();
    }

    @Test
    @DisplayName("should HTML attribute encode the generated signature image markup")
    void shouldEncodeSignatureImageMarkup_whenBuildingImageHtml() {
        String markup = EFormRenderPdfHtmlComposer.buildSignatureImageMarkup(
                "/carlos/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=42&foo=bar",
                "1",
                "2",
                "3",
                "4", -1);

        assertThat(markup).contains("src=\"/carlos/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=42&amp;foo=bar\"");
    }

    @Test
    @DisplayName("should place the signature in pixels, which standards mode does not drop (#6927)")
    void shouldGiveSignatureGeometryPixelUnits_whenBuildingImageHtml() {
        String markup = EFormRenderPdfHtmlComposer.buildSignatureImageMarkup(
                "/carlos/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=42",
                "300",
                "850",
                "200",
                "80", -1);

        assertThat(markup)
                .contains("style=\"position:absolute;left:300px;top:850px;width:200px;height:80px;\"")
                .doesNotContainPattern("(?:left|top|width|height):\\d+;");
    }

    @Test
    @DisplayName("should return null for null input")
    void shouldReturnNull_forNullUrl() {
        assertThat(EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(null, "/carlos")).isNull();
    }

    @Test
    @DisplayName("should return null for empty string input")
    void shouldReturnNull_forEmptyUrl() {
        assertThat(EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl("", "/carlos")).isNull();
    }

    @Test
    @DisplayName("should build render-ready HTML from the stored letter content")
    void shouldBuildRenderReadyHtml_whenPreparingPdfHtml() {
        EForm eForm = mock(EForm.class);
        AtomicReference<String> htmlRef = new AtomicReference<>("<div id=\"signatureDisplay\"></div>");
        when(eForm.getDemographicNo()).thenReturn("1");
        when(eForm.getFormHtml()).thenAnswer(invocation -> htmlRef.get());
        doAnswer(invocation -> {
            htmlRef.set(invocation.getArgument(0));
            return null;
        }).when(eForm).setFormHtml(anyString());

        EFormValue letter = new EFormValue();
        letter.setVarName("Letter");
        letter.setVarValue("<div class=\"DoNotPrint\" style=\"color:red\">hide</div><img src=\"../eform/displayImage?imagefile=bg.png\" />");

        String html = EFormRenderPdfHtmlComposer.buildPdfHtml(
                eForm,
                List.of(letter),
                "/carlos",
                "carlos",
                null);

        assertThat(html)
                .contains("/carlos/EFormImageViewForPdfGenerationServlet?imagefile=bg.png")
                .contains("<div class=\"DoNotPrint\" style=\"display:none;color:red\"")
                .contains("width:640px;")
                // The whole pipeline reparses the document more than once (EForm.getDocument(),
                // removeAbsentOptionalStamps); the print rules and the margin marker have to
                // survive all of it, not just wrapLetterHtmlForPrint().
                .contains("@page { margin: 2cm; }")
                .contains("data-carlos-page-margin=\"2cm\"");
    }

    @Test
    @DisplayName("should fold the OSCAR 19 slash after the marker before expanding it onto the render servlet")
    void shouldFoldLeadingSlash_whenExpandingImagePathMarker() {
        // #7050: the render servlet, like the viewer route, must be asked for a base name.
        EForm eForm = mock(EForm.class);
        AtomicReference<String> htmlRef = new AtomicReference<>("<div></div>");
        when(eForm.getDemographicNo()).thenReturn("1");
        when(eForm.getFormHtml()).thenAnswer(invocation -> htmlRef.get());
        doAnswer(invocation -> {
            htmlRef.set(invocation.getArgument(0));
            return null;
        }).when(eForm).setFormHtml(anyString());

        EFormValue letter = new EFormValue();
        letter.setVarName("Letter");
        letter.setVarValue("<img src=\"${oscar_image_path}/NDDS_6month.png\" />");

        String html = EFormRenderPdfHtmlComposer.buildPdfHtml(eForm, List.of(letter), "/carlos", "carlos", null);

        assertThat(html).contains("/carlos/EFormImageViewForPdfGenerationServlet?imagefile=NDDS_6month.png")
                .doesNotContain("imagefile=/");
    }

    @Test
    @DisplayName("should not synthesize a stamp filename when the letter already names one")
    void shouldNotSynthesizeStampFile_whenLetterAlreadyReferencesOne() {
        // A non-billing user (resident, nurse, clerical) signs with the patient's MRP signature, so
        // the stored letter carries consult_sig_<mrp>.png while the SUBMITTING provider is someone
        // else. Synthesizing from the submitter would test the wrong file, find it absent, and mark
        // the render as missing its provider stamp — on a letter whose stamp is present and
        // correctly referenced.
        EForm eForm = mock(EForm.class);
        when(eForm.getProviderNo()).thenReturn("999998");
        String html = "<html><body><img src=\"/carlos/EFormImageViewForPdfGenerationServlet"
                + "?imagefile=consult_sig_111111.png\"></body></html>";

        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(html, eForm, List.of()))
                .as("a literal stamp reference is already granted and checked by the static scan")
                .isEmpty();
    }

    @Test
    void shouldPreserveNestedStamp_whenSubmitterHasNoStampOfTheirOwn(@TempDir Path root) throws IOException {
        Files.writeString(Files.createDirectory(root.resolve("clinic")).resolve("consult_sig_111111.png"), "stamp");
        EForm form = mockEformWithHtml("<img id='StampSignature' "
                + "src='../eform/displayImage.do?imagefile=clinic/consult_sig_111111.png'>");
        when(form.getProviderNo()).thenReturn("999998");
        try (var ignored = imageDirectory(root)) {
            String html = EFormRenderPdfHtmlComposer.buildPdfHtml(form, List.of(), "/carlos", "carlos", null);
            assertThat(html).contains("StampSignature").doesNotContain("carlos-provider-stamp-missing");
            assertThat(EFormRenderPdfHtmlComposer.referencedImageFiles(html))
                    .containsExactly("clinic/consult_sig_111111.png");
        }
    }

    @Test
    void shouldSynthesizeProviderStamp_whenOnlyTheDirectorySharesTheStampPrefix() {
        EForm form = mock(EForm.class);
        when(form.getProviderNo()).thenReturn("123");
        String html = "<img src='/carlos/EFormImageViewForPdfGenerationServlet?imagefile=consult_sig_files/logo.png'>"
                + "<script>x = 'consult_sig_' + ProviderNumber + '.png';</script>";
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(html, form, List.of()))
                .containsExactly("consult_sig_123.png");
    }

    @Test
    void shouldKeepNestedStampScripts_whenOnlyTheFlatScriptIsOptional(@TempDir Path root) throws IOException {
        Files.writeString(Files.createDirectory(root.resolve("clinic")).resolve("stamps.js"), "runClinic();");
        EForm form = mockEformWithHtml("<script src='../eform/displayImage.do?imagefile=stamps.js'></script>"
                + "<script src='/carlos/library/stamps.js'></script>"
                + "<script src='/carlos/library/other.js'></script>"
                + "<script src='../eform/displayImage.do?imagefile=clinic/stamps.js'></script>"
                + "<script src='../eform/displayImage.do?imagefile=missing/stamps.js'></script>");
        try (var ignored = imageDirectory(root)) {
            String html = EFormRenderPdfHtmlComposer.buildPdfHtml(form, List.of(), "/carlos", "carlos", null);
            assertThat(html).contains("/library/other.js").doesNotContain("/library/stamps.js");
            assertThat(EFormRenderPdfHtmlComposer.referencedImageFiles(html))
                    .as("the browser must still request a missing clinic script so it reaches the content gate")
                    .containsExactlyInAnyOrder("clinic/stamps.js", "missing/stamps.js");
        }
    }

    @Test
    void shouldStripOnlyManagedEditorCopies_whenAClinicScriptHasTheSameName(@TempDir Path root) throws IOException {
        Path editor = Files.writeString(root.resolve("editControl2.js"), "function Start(){ runEditor(); }");
        Files.copy(editor, Files.createDirectory(root.resolve("stock")).resolve("editControl2.js"));
        Path clinic = Files.createDirectory(root.resolve("clinic"));
        Files.writeString(clinic.resolve("editControl2.js"), "cache.lookup('clinicField');");
        Files.writeString(clinic.resolve("signatureControl.js"), "fillFields();");
        Path remote = Files.createDirectory(root.resolve("site [2]"));
        Files.writeString(remote.resolve("editControl2.js"), "cache.lookup('visitDate');");
        Files.writeString(Files.createDirectory(root.resolve("large")).resolve("editControl2.js"), " ".repeat(1_048_577));
        EForm form = mockEformWithHtml("<script src='../eform/displayImage.do?imagefile=stock/editControl2.js'></script>"
                + "<script src='../eform/displayImage.do?imagefile=clinic/editControl2.js'></script>"
                + "<script src='../eform/displayImage.do?imagefile=clinic%2FsignatureControl.js'></script>"
                + "<script src='${oscar_image_path}clinic/editControl2.js'></script>"
                + "<script src='${oscar_image_path}site [2]/editControl2.js'></script>"
                + "<script src='${oscar_image_path}large/editControl2.js'></script>"
                + "<script src='${oscar_image_path}missing/editControl2.js'></script>");
        try (var ignored = imageDirectory(root)) {
            String html = EFormRenderPdfHtmlComposer.buildPdfHtml(form, List.of(), "/carlos", "carlos", null);
            assertThat(EFormRenderPdfHtmlComposer.referencedImageFiles(html))
                    .containsExactlyInAnyOrder("clinic/editControl2.js", "clinic/signatureControl.js",
                            "site [2]/editControl2.js", "large/editControl2.js", "missing/editControl2.js");
            assertThat(EFormRenderPdfHtmlComposer.referencedClinicScriptApCacheKeys(html))
                    .containsExactlyInAnyOrder("clinicField", "visitDate");
        }
    }

    @Test
    void shouldPreserveDirectoryForAssembledStamp_whenOnlyAnotherCopyExists(@TempDir Path root) throws IOException {
        EForm form = mock(EForm.class);
        when(form.getProviderNo()).thenReturn("123");
        String html = "<script>img.src='/carlos/EFormImageViewForPdfGenerationServlet"
                + "?imagefile=my%20clinic%2Fconsult_sig_' + ProviderNumber + '.png';</script>";
        var stamps = EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(html, form, List.of());
        assertThat(stamps).containsExactly("my clinic/consult_sig_123.png");
        Files.writeString(root.resolve("consult_sig_123.png"), "other");
        try (var ignored = imageDirectory(root)) {
            assertThat(EFormRenderPdfHtmlComposer.existingImageFiles(stamps)).isEmpty();
            Files.writeString(Files.createDirectory(root.resolve("my clinic")).resolve("consult_sig_123.png"), "stamp");
            assertThat(EFormRenderPdfHtmlComposer.existingImageFiles(stamps)).isEqualTo(stamps);
        }
    }

    @Test
    void shouldGrantAssembledStamp_whenAnotherStampIsReferencedLiterally() {
        EForm form = mock(EForm.class);
        when(form.getProviderNo()).thenReturn("123");
        String prefix = "/carlos/EFormImageViewForPdfGenerationServlet?imagefile=";
        String html = "<img src='/carlos/EFormImageViewForPdfGenerationServlet?other=1'>"
                + "<img src='" + prefix + "clinic/consult_sig_456.png'>"
                + "<script>img.src='" + prefix + "consult_sig_' + ProviderNumber + '.png';</script>";
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(html, form, List.of()))
                .containsExactly("consult_sig_123.png");
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(
                html.replace("imagefile=consult_sig_", "imagefile=dept/consult_sig_"), form, List.of()))
                .containsExactly("dept/consult_sig_123.png");
    }

    @Test
    void shouldRetainLiteralStamp_whenAnUnusedBranchNamesAMissingProviderStamp(@TempDir Path root) throws IOException {
        Files.writeString(Files.createDirectory(root.resolve("clinic")).resolve("consult_sig_456.png"), "stamp");
        String literal = "<img id='StampSignature' src='../eform/displayImage.do?imagefile=clinic/consult_sig_456.png'>";
        for (String directory : List.of("", "other/")) {
            EForm form = mockEformWithHtml(literal + "<script>if (useOther) { img.src='../eform/displayImage.do?imagefile="
                    + directory + "consult_sig_' + ProviderNumber + '.png'; }</script>");
            when(form.getProviderNo()).thenReturn("123");
            try (var ignored = imageDirectory(root)) {
                String html = EFormRenderPdfHtmlComposer.buildPdfHtml(form, List.of(), "/carlos", "carlos", null);
                assertThat(html).contains("StampSignature", "imagefile=clinic/consult_sig_456.png")
                        .doesNotContain("carlos-provider-stamp-missing");
            }
        }
    }

    @Test
    void shouldReportMissingProviderStamp_whenOnlyTheUnfinishedUrlIsPresent(@TempDir Path root) throws IOException {
        String template = "<img id='StampSignature'><script>"
                + "img.src='../eform/displayImage.do?imagefile=consult_sig_' + ProviderNumber + '.png';</script>";
        EForm form = mockEformWithHtml(template);
        when(form.getProviderNo()).thenReturn("123");
        try (var ignored = imageDirectory(root)) {
            String html = EFormRenderPdfHtmlComposer.buildPdfHtml(form, List.of(), "/carlos", "carlos", null);
            assertThat(html).contains("carlos-provider-stamp-missing").doesNotContain("StampSignature");
            Files.writeString(root.resolve("consult_sig_123.png"), "stamp");
            form.setFormHtml(template);
            String present = EFormRenderPdfHtmlComposer.buildPdfHtml(form, List.of(), "/carlos", "carlos", null);
            assertThat(present).contains("StampSignature").doesNotContain("carlos-provider-stamp-missing");
        }
    }

    @Test
    void shouldGrantSplitFilename_whenANestedLiteralIsAlsoAvailable() {
        EForm form = mock(EForm.class);
        when(form.getProviderNo()).thenReturn("123");
        String prefix = "/carlos/EFormImageViewForPdfGenerationServlet?imagefile=";
        String html = "<img src='" + prefix + "clinic/consult_sig_456.png'>"
                + "<script>var name='consult_sig_' + ProviderNumber + '.png'; img.src='" + prefix + "' + name;</script>";
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(html, form, List.of()))
                .containsExactly("consult_sig_123.png");
    }

    @Test
    void shouldKeepTheStampDirectory_whenTheFilenameIsBuiltSeparately() {
        EForm form = mock(EForm.class);
        when(form.getProviderNo()).thenReturn("123");
        String url = "/carlos/EFormImageViewForPdfGenerationServlet?imagefile=";
        String script = "<script>const unrelated = 'icon.png'; const filename = 'consult_sig_' + provider + '.png';"
                + " img.src='" + url + "dept%2F' + filename;"
                + " icon.src='" + url + "icons/' + unrelated;</script>";
        String literal = "<img src='" + url + "staff/consult_sig_456.png'>";
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(script, form, List.of()))
                .containsExactly("dept/consult_sig_123.png");
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(literal + script, form, List.of()))
                .containsExactly("dept/consult_sig_123.png");
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(
                script.replace("dept%2F", "dept/../"), form, List.of())).isEmpty();
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(
                script + "<script>other.src='" + url + "' + filename;</script>", form, List.of()))
                .containsExactlyInAnyOrder("dept/consult_sig_123.png", "consult_sig_123.png");
    }

    @Test
    void shouldGrantOnlyTheReferencedDirectory_whenTheStampPrefixIsConcatenatedInline() {
        EForm form = mock(EForm.class);
        when(form.getProviderNo()).thenReturn("123");
        String url = "/carlos/EFormImageViewForPdfGenerationServlet?imagefile=";
        String html = "<img src='" + url + "unused/'><script>img.src='" + url
                + "dept/' + 'consult_sig_' + provider + '.png';</script>";
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(html, form, List.of()))
                .containsExactly("dept/consult_sig_123.png");
    }

    @Test
    void shouldKeepTheStampDirectory_whenAStampExpressionIsGrouped() {
        EForm form = mock(EForm.class);
        when(form.getProviderNo()).thenReturn("123");
        String url = "/carlos/EFormImageViewForPdfGenerationServlet?imagefile=";
        String literal = "<img src='" + url + "staff/consult_sig_456.png'>";
        String declaration = "var filename = ('consult_sig_' + provider + '.png');";
        for (String operand : List.of("(filename)", "(( filename ))",
                "('consult_sig_' + provider + '.png')", "('consult_sig_') + provider + '.png'")) {
            String script = "<script>" + declaration + "img.src='" + url + "dept/' + " + operand
                    + "; icon.src='" + url + "icons/' + (unrelated);</script>";
            assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(literal + script, form, List.of()))
                    .containsExactly("dept/consult_sig_123.png");
            assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(script, form, List.of()))
                    .containsExactly("dept/consult_sig_123.png");
        }
    }

    @Test
    void shouldRetainBothStampDirectories_whenJoiningFilenamesWithConcat() {
        EForm form = mock(EForm.class);
        when(form.getProviderNo()).thenReturn("123");
        String url = "/carlos/EFormImageViewForPdfGenerationServlet?imagefile=";
        String body = "<img src='" + url + "staff/consult_sig_456.png'>"
                + "<script>var name = 'consult_sig_'.concat(provider, '.png');"
                + " img.src='" + url + "'.concat(name); other.src='" + url + "dept/'.concat(name);"
                + " icon.src='" + url + "icons/'.concat(unrelated);</script>";
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(body, form, List.of()))
                .containsExactlyInAnyOrder("consult_sig_123.png", "dept/consult_sig_123.png");
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(
                body.replace(".concat(provider, '.png')", " + provider + '.png'"), form, List.of()))
                .containsExactlyInAnyOrder("consult_sig_123.png", "dept/consult_sig_123.png");
    }

    @Test
    void shouldKeepTheDirectory_whenConcatReceivesSeparateStampArguments() {
        EForm form = mock(EForm.class);
        when(form.getProviderNo()).thenReturn("123");
        String url = "/carlos/EFormImageViewForPdfGenerationServlet?imagefile=";
        String literal = "<img src='" + url + "staff/consult_sig_456.png'>";
        String script = "<script>img.src='" + url + "dept/'.concat('consult_sig_', provider, '.png');"
                + " icon.src='" + url + "icons/'.concat('icon_', provider, '.png');</script>";
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(script, form, List.of()))
                .containsExactly("dept/consult_sig_123.png");
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(literal + script, form, List.of()))
                .containsExactly("dept/consult_sig_123.png");
        String quoted = script.replace('\'', '"');
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(quoted, form, List.of()))
                .containsExactly("dept/consult_sig_123.png");
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(literal + url + "dept/", form, List.of()))
                .isEmpty();
        String commented = script.replace(", provider, '.png')", ", /* user */ provider /* id */, // ext\n '.png' /* end */)");
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(literal + commented, form, List.of()))
                .containsExactly("dept/consult_sig_123.png");
        String rootAndConditional = commented.replace("dept/", "")
                + "<script>if (other) img.src='" + url + "dept/consult_sig_' + provider + '.png';</script>";
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(rootAndConditional, form, List.of()))
                .containsExactlyInAnyOrder("consult_sig_123.png", "dept/consult_sig_123.png");
        for (String suffix : List.of(" + 'consult_sig_', provider, '.png'", ".concat('consult_sig_', ",
                ".concat('consult_sig_', /* id */ provider, '.png' /* no close */",
                ".concat('consult_sig_', provider, '.jpg')", ".concat('consult_sig_', provider, '.png'")) {
            String incomplete = literal + "<script>img.src='" + url + "dept/'" + suffix;
            assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(incomplete, form, List.of())).isEmpty();
        }
    }

    @Test
    void shouldKeepAnIndependentRootStamp_whenTheJoinIncludesComments() {
        EForm form = mock(EForm.class);
        when(form.getProviderNo()).thenReturn("123");
        String url = "/carlos/EFormImageViewForPdfGenerationServlet?imagefile=";
        String literal = "<img src='" + url + "staff/consult_sig_456.png'>";
        String script = "<script>const name = 'consult_sig_' + provider + '.png';"
                + "img.src='" + url + "' /* provider */ + name;</script>";
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(literal + script, form, List.of()))
                .containsExactly("consult_sig_123.png");
        String conditional = "<script>if (other) img.src='" + url + "dept/consult_sig_' + provider + '.png';</script>";
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(conditional + script, form, List.of()))
                .containsExactlyInAnyOrder("dept/consult_sig_123.png", "consult_sig_123.png");
        String alternate = script.replace("/* provider */ + name", "// provider\n .concat(/*filename*/ name)");
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(literal + alternate, form, List.of()))
                .containsExactly("consult_sig_123.png");
        for (String unfinished : List.of("/*", "// no join")) {
            String broken = script.replace("/* provider */", unfinished);
            assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(literal + broken, form, List.of()))
                    .isEmpty();
        }
    }

    @Test
    void shouldIgnoreAnIncompleteStampOperand_whenAFormEndsDuringConcatenation() {
        EForm form = mock(EForm.class);
        when(form.getProviderNo()).thenReturn("123");
        String url = "/carlos/EFormImageViewForPdfGenerationServlet?imagefile=";
        String truncated = "<img src='" + url + "staff/consult_sig_456.png'>"
                + "<script>img.src='" + url + "dept/' + (";
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(truncated, form, List.of())).isEmpty();
    }

    @Test
    void shouldKeepLiteralStamp_whenThereIsNoProviderBetweenPrefixAndExtension() {
        EForm form = mock(EForm.class);
        when(form.getProviderNo()).thenReturn("123");
        String url = "/carlos/EFormImageViewForPdfGenerationServlet?imagefile=";
        for (String file : List.of("consult_sig_.png", "consult_sig_original.jpg", "dept/consult_sig_.png")) {
            String html = "<img id='StampSignature' src='" + url + file + "'>";
            assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(html, form, List.of())).isEmpty();
        }
    }

    @Test
    void shouldNotSubstituteFlatStamp_whenAssembledPathIsInvalid() {
        EForm form = mock(EForm.class);
        when(form.getProviderNo()).thenReturn("123");
        String html = "<script>img.src='/carlos/EFormImageViewForPdfGenerationServlet"
                + "?imagefile=dept/../consult_sig_' + ProviderNumber + '.png';</script>";
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(html, form, List.of())).isEmpty();
    }

    @Test
    void shouldCollectApKeysFromTheReferencedScriptOnly_whenScriptsShareAName(@TempDir Path root) throws IOException {
        Path folder = Files.createDirectory(root.resolve("my clinic"));
        Files.writeString(folder.resolve("populate.js"), "cache.lookup('clinicKey');");
        Files.writeString(folder.resolve("fields.js"), "cache.lookup('siteKey');");
        Files.writeString(root.resolve("populate.js"), "cache.lookup('otherKey');");
        Files.writeString(root.resolve("flat.js"), "cache.lookup('flatKey');");
        String url = "/carlos/EFormImageViewForPdfGenerationServlet?imagefile=";
        String html = "<script src='" + url + "my%20clinic%2Fpopulate.js'></script>"
                + "<script src='  " + url + "my%20clinic/fields.js  '></script>"
                + "<script src='" + url + "missing/populate.js'></script>"
                + "<script src='" + url + "flat.js'></script>";
        try (var ignored = imageDirectory(root)) {
            assertThat(EFormRenderPdfHtmlComposer.referencedClinicScriptApCacheKeys(html))
                    .containsExactlyInAnyOrder("clinicKey", "siteKey", "flatKey");
        }
    }

    @Test
    void shouldSkipIneligibleClinicScripts_whenCollectingApKeys(@TempDir Path root) throws IOException {
        Path folder = Files.createDirectory(root.resolve("clinic"));
        String text = "cache.lookup('skip');";
        Files.writeString(folder.resolve("large.js"), text + " ".repeat(1_048_576));
        Files.writeString(folder.resolve("data.json"), text);
        Files.writeString(root.resolve("APCache.js"), text);
        Files.writeString(root.resolve("legacy flat.js"), text);
        Files.createSymbolicLink(folder.resolve("link.js"), Files.writeString(root.resolve("source.js"), text));
        String url = "/carlos/EFormImageViewForPdfGenerationServlet?imagefile=clinic/";
        String html = "<script src='/carlos/EFormImageViewForPdfGenerationServlet'></script>"
                + "<script src='/carlos/EFormImageViewForPdfGenerationServlet?imagefile=APCache.js'></script>"
                + "<script src='/carlos/EFormImageViewForPdfGenerationServlet?imagefile=legacy%20flat.js'></script>"
                + "<script src='" + url + "large.js'></script><script src='" + url + "data.json'></script>"
                + "<script src='" + url + "link.js'></script><script src='" + url + "../source.js'></script>";
        try (var ignored = imageDirectory(root)) {
            assertThat(EFormRenderPdfHtmlComposer.referencedClinicScriptApCacheKeys(html)).isEmpty();
        }
    }

    private static MockedStatic<CarlosProperties> imageDirectory(Path root) {
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getEformImageDirectory()).thenReturn(root.toString());
        MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class);
        settings.when(CarlosProperties::getInstance).thenReturn(properties);
        return settings;
    }

    @Test
    @DisplayName("should still synthesize a stamp filename for a script-assembled stamp URL")
    void shouldStillSynthesizeStampFile_whenOnlyAScriptAssemblesTheUrl() {
        // The legacy case this method exists for: the prefix appears only inside a script that
        // concatenates the provider number at runtime, so the static scan cannot see the filename.
        EForm eForm = mock(EForm.class);
        when(eForm.getProviderNo()).thenReturn("999998");
        String html = "<html><body><img id=\"StampSignature\">"
                + "<script>x = '/x?imagefile=consult_sig_' + ProviderNumber + '.png';</script>"
                + "</body></html>";

        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(html, eForm, List.of()))
                .containsExactly("consult_sig_999998.png");
    }

    @Test
    @DisplayName("should re-declare the letter template print rules the editor drops at save time")
    void shouldReDeclareTemplatePrintRules_whenWrappingStoredLetter() {
        // editControlContents() stores body.innerHTML only, so the .rtl template's <head> — and
        // with it "@page { margin: 2cm; }" — never reaches the PDF. Without this the letter
        // printed flush to the paper edge.
        String wrapped = EFormRenderPdfHtmlComposer.wrapLetterHtmlForPrint("<p>Dear Dr. Smith,</p>");

        assertThat(wrapped)
                .contains("media=\"print\"")
                .contains("@page { margin: 2cm; }")
                .contains("* { color: #000000; }")
                .contains(".DoNotPrint { display: none; }")
                .contains("<p>Dear Dr. Smith,</p>");
    }

    @Test
    @DisplayName("should publish the page margin as a body attribute the renderer can read")
    void shouldPublishPageMargin_asBodyAttribute() {
        // EFormBrowserPdfService appends its zero-margin baseline to <head> at print time, so on a
        // specificity tie it beats any @page rule in the document. The attribute is how the letter
        // opts out of that baseline; without it the stylesheet above is silently overridden.
        assertThat(EFormRenderPdfHtmlComposer.wrapLetterHtmlForPrint("<p>x</p>"))
                .contains("data-carlos-page-margin=\"2cm\"");
    }

    @Test
    @DisplayName("should keep the default page margin when the configured override is unusable")
    void shouldKeepDefaultPageMargin_whenOverrideIsUnusable() {
        CarlosProperties properties = mock(CarlosProperties.class);
        try (MockedStatic<CarlosProperties> mocked = mockStatic(CarlosProperties.class)) {
            mocked.when(CarlosProperties::getInstance).thenReturn(properties);

            // The value is interpolated into a stylesheet. Anything that could close the
            // declaration is discarded rather than emitted.
            when(properties.getProperty("eform_rtl_letter_page_margin",
                    EFormRenderPdfHtmlComposer.DEFAULT_LETTER_PAGE_MARGIN))
                    .thenReturn("2cm; } body { display: none } @page { margin: 0");
            assertThat(EFormRenderPdfHtmlComposer.letterPageMargin())
                    .isEqualTo(EFormRenderPdfHtmlComposer.DEFAULT_LETTER_PAGE_MARGIN);

            when(properties.getProperty("eform_rtl_letter_page_margin",
                    EFormRenderPdfHtmlComposer.DEFAULT_LETTER_PAGE_MARGIN))
                    .thenReturn("not-a-length");
            assertThat(EFormRenderPdfHtmlComposer.letterPageMargin())
                    .isEqualTo(EFormRenderPdfHtmlComposer.DEFAULT_LETTER_PAGE_MARGIN);
        }
    }

    @Test
    @DisplayName("should honour a configured page margin when it parses as a CSS length")
    void shouldHonourConfiguredPageMargin_whenItParsesAsCssLength() {
        CarlosProperties properties = mock(CarlosProperties.class);
        try (MockedStatic<CarlosProperties> mocked = mockStatic(CarlosProperties.class)) {
            mocked.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("eform_rtl_letter_page_margin",
                    EFormRenderPdfHtmlComposer.DEFAULT_LETTER_PAGE_MARGIN))
                    .thenReturn("1in 0.75in");

            assertThat(EFormRenderPdfHtmlComposer.wrapLetterHtmlForPrint("<p>x</p>"))
                    .contains("@page { margin: 1in 0.75in; }")
                    .contains("data-carlos-page-margin=\"1in 0.75in\"");
        }
    }

    @Test
    @DisplayName("should render a stored letter as markup rather than printing its escaped tags")
    void shouldRenderStoredLetterAsMarkup_whenSaveRtlEscapedIt() {
        EForm eForm = mockEformWithHtml("<div id=\"signatureDisplay\"></div>");

        // Exactly what saveRTL() writes into the Letter textarea before submit.
        EFormValue letter = eformValue("Letter",
                "&lt;h3&gt;Consultation Letter&lt;/h3&gt;&lt;p&gt;Dear Dr. Smith,&lt;/p&gt;"
                + "&lt;ul&gt;&lt;li&gt;Metformin 500 mg BID&lt;/li&gt;&lt;/ul&gt;");

        String html = EFormRenderPdfHtmlComposer.buildPdfHtml(
                eForm, List.of(letter), "/carlos", "carlos", null);

        assertThat(html)
                .contains("<h3>Consultation Letter</h3>")
                .contains("<li>Metformin 500 mg BID</li>")
                .doesNotContain("&lt;h3&gt;");
    }

    @Test
    @DisplayName("should keep a literal angle bracket literal when the letter double-escaped it")
    void shouldKeepDoubleEscapedTextLiteral_whenDecodingStoredLetter() {
        // "&amp;lt;" is a clinician who typed the characters "&lt;" — it must stay text, not become
        // a tag. This is what the reverse decode order protects.
        assertThat(EFormRenderPdfHtmlComposer.decodeStoredLetter("&amp;lt;p&amp;gt; stays text"))
                .isEqualTo("&lt;p&gt; stays text");
    }

    @Test
    @DisplayName("should strip interaction hooks from a decoded letter")
    void shouldStripInteractionHooks_whenHardeningStoredLetter() {
        String hardened = EFormRenderPdfHtmlComposer.hardenLetterHtml("/carlos", new java.util.ArrayList<>(),
                "<p>Keep this</p><img src=\"bg.png\" onerror=\"steal()\">"
                + "<a href=\"javascript:steal()\">link</a>"
                + "<a href=\"JaVaScript:&#09;steal()\">obfuscated</a>");

        assertThat(hardened)
                .contains("<p>Keep this</p>")
                .doesNotContain("onerror")
                .doesNotContainIgnoringCase("javascript:");
    }

    @Test
    @DisplayName("should strip interaction hooks using ASCII-only case folding")
    void shouldStripInteractionHooks_usingAsciiOnlyCaseFolding() {
        // The filter decides on attacker-influenced markup, so it must fold exactly the way an HTML
        // parser does — over ASCII only. Full Unicode lowering can map non-ASCII code points onto
        // ASCII letters, which would make the filter and the browser disagree about the same input.
        String hardened = EFormRenderPdfHtmlComposer.hardenLetterHtml("/carlos", new java.util.ArrayList<>(),
                "<a href=\"JAVASCRIPT:steal()\">upper</a>"
                + "<a href=\"jAvAsCrIpT:steal()\">mixed</a>"
                + "<a href=\"  java\tscript:steal()\">whitespace split</a>"
                + "<img src=\"bg.png\" ONERROR=\"steal()\" OnLoad=\"steal()\">");

        assertThat(hardened)
                .doesNotContainIgnoringCase("javascript:")
                .doesNotContainIgnoringCase("onerror")
                .doesNotContainIgnoringCase("onload");
        // The Kelvin sign lowercases to ASCII "k" under full Unicode folding but is NOT an ASCII
        // "k" to a browser, so this href is inert and must survive as authored content.
        assertThat(EFormRenderPdfHtmlComposer.hardenLetterHtml("/carlos", new java.util.ArrayList<>(), "<a href=\"Keep.html\">keep</a>"))
                .contains("Keep.html");
    }

    @Test
    @DisplayName("should keep letter structure and inline scripts when hardening a stored letter")
    void shouldKeepStructureAndScripts_whenHardeningStoredLetter() {
        // Scripts stay: applySignatureHtml reads the signature geometry out of the letter's own
        // signatureControl.initialize(...) call, and clinic letters carry image-path fixups inline.
        String hardened = EFormRenderPdfHtmlComposer.hardenLetterHtml("/carlos", new java.util.ArrayList<>(),
                "<div style=\"text-align:center\"><font color=\"#ff0000\" size=\"3\">Red</font></div>"
                + "<table border=\"1\"><tr><td colspan=\"2\">cell</td></tr></table>"
                + "<img src=\"../eform/displayImage?imagefile=sig.png\">"
                + "<script>signatureControl.initialize({height:40})</script>");

        assertThat(hardened)
                .contains("style=\"text-align:center\"")
                .contains("<font color=\"#ff0000\" size=\"3\">")
                .contains("colspan=\"2\"")
                .contains("../eform/displayImage?imagefile=sig.png")
                .contains("signatureControl.initialize({height:40})");
    }

    @Test
    @DisplayName("should remove the WYSIWYG editor and interactive controls from the render surface")
    void shouldRemoveEditorAndInteractiveControls_whenComposingRenderSurface() {
        EForm eForm = mockEformWithHtml(
                "<html><head>"
                + "<script src=\"/carlos/library/eforms/printControl.js\"></script>"
                + "<script src=\"/carlos/library/eforms/faxControl.js\"></script>"
                + "<script src=\"/carlos/library/eforms/imageControl.js\"></script>"
                + "<script src=\"/carlos/library/eforms/APCache.js\"></script>"
                + "</head><body>"
                + "<script src=\"/carlos/eform/displayImage?imagefile=editControl2.js\"></script>"
                + "<script>cfg_width = 720; insertEditControl();</script>"
                + "<div class=\"edit-controllers\" id=\"edit-controllers\"></div>"
                + "<div id=\"keepThis\">saved clinical content</div>"
                + "</body></html>");

        String html = EFormRenderPdfHtmlComposer.buildPdfHtml(
                eForm, List.of(), "/carlos", "carlos", null);

        assertThat(html)
                .doesNotContain("printControl.js")
                .doesNotContain("faxControl.js")
                .doesNotContain("imageControl.js")
                .doesNotContain("editControl2.js")
                // The bootstrap CALL is gone; the shim below still defines a no-op of the same name
                // so a form that invokes it later cannot throw.
                .doesNotContain("insertEditControl();")
                .doesNotContain("edit-controllers");
        // APCache populates clinical field content, so it must survive the strip.
        assertThat(html)
                .contains("APCache.js")
                .contains("saved clinical content")
                .contains("cfg_width = 720;");
    }

    @Test
    @DisplayName("should emit an injected shim that is syntactically valid JavaScript")
    void shouldEmitParsableShim_whenEditorIsStripped() throws Exception {
        // The shim is built by Java string concatenation and injected into EVERY render. A stray
        // brace or comma is invisible to a `contains(...)` assertion but throws a parse error in the
        // browser, taking window.Start and window.cache with it — which the completeness gate then
        // counts as severe console errors and refuses to print. Parse it for real.
        EForm eForm = mockEformWithHtml(
                "<html><head><script src=\"/carlos/library/eforms/APCache.js\"></script></head>"
                + "<body onload=\"Start();\"></body></html>");
        String html = EFormRenderPdfHtmlComposer.buildPdfHtml(
                eForm, List.of(), "/carlos", "carlos", null);

        org.jsoup.nodes.Document document = org.jsoup.Jsoup.parse(html);
        String shim = document.select("script:not([src])").stream()
                .map(org.jsoup.nodes.Element::data)
                .filter(script -> script.contains("w.Start"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("injected shim not found in composed HTML"));

        java.nio.file.Path scratch = java.nio.file.Files.createTempFile("carlos-shim-", ".js");
        try {
            java.nio.file.Files.writeString(scratch, shim, java.nio.charset.StandardCharsets.UTF_8);
            Process check = new ProcessBuilder("node", "--check", scratch.toString())
                    .redirectErrorStream(true).start();
            String output = new String(check.getInputStream().readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8);
            assertThat(check.waitFor())
                    .as("node --check on the injected shim: %s", output)
                    .isZero();
        } finally {
            java.nio.file.Files.deleteIfExists(scratch);
        }
    }

    @Test
    @DisplayName("should shim the load-time globals the stripped editor used to define")
    void shouldShimLoadTimeGlobals_whenEditorIsStripped() {
        // The Rich Text Letter calls Start() from body onload and cache.addMapping({...}) inline,
        // both defined inside editControl2.js. Removing the editor without these turned every such
        // render into two severe console errors, which the completeness gate refuses to print.
        EForm eForm = mockEformWithHtml(
                "<html><head><script src=\"/carlos/library/eforms/APCache.js\"></script></head>"
                + "<body onload=\"Start();\"><script>cache.addMapping({name:'ageGender'});</script>"
                + "</body></html>");

        String html = EFormRenderPdfHtmlComposer.buildPdfHtml(
                eForm, List.of(), "/carlos", "carlos", null);

        assertThat(html)
                .contains("w.Start = w.Start || function Start(){}")
                .contains("typeof createCache === 'function'")
                .contains("w.doHtml = w.doHtml || function doHtml(){}");
        // Ordering is load-bearing: the shim must follow APCache.js (so createCache exists) and
        // precede the form's own inline script (so `cache` is defined before addMapping runs).
        assertThat(html.indexOf("APCache.js")).isLessThan(html.indexOf("w.Start = w.Start"));
        assertThat(html.indexOf("w.Start = w.Start")).isLessThan(html.indexOf("cache.addMapping"));
    }

    @Test
    @DisplayName("should rewrite the image-path marker in attributes only, leaving script literals untouched")
    void shouldRewriteMarkerInAttributesOnly_leavingScriptLiteralsUntouched() {
        EForm eForm = mockEformWithHtml("");
        // The widespread "standalone development" helper strips the URL-encoded marker from image
        // srcs when the page is not https. A blind whole-string replace rewrote the marker inside
        // that script's string literal too, turning the helper into
        // src.replace("<asset-servlet-prefix>","") — which on the HTTP loopback render surface
        // stripped the entire rewritten prefix and blanked every background image.
        EFormValue letter = eformValue("Letter",
                "<img id=\"BGImage1\" src=\"${oscar_image_path}bg.png\" />"
                + "<script>var s1 = document.getElementById('BGImage1').src;"
                + " document.getElementById('BGImage1').src = s1.replace(\"$%7Boscar_image_path%7D\",\"\");</script>");

        String html = EFormRenderPdfHtmlComposer.buildPdfHtml(eForm, List.of(letter), "/carlos", "oscar", null);

        assertThat(html)
                // The attribute reference is rewritten onto the render-asset servlet…
                .contains("/carlos/EFormImageViewForPdfGenerationServlet?imagefile=bg.png")
                // …while the script literal keeps the marker text, so the legacy helper's replace is
                // a harmless no-op at render time instead of a src-destroying prefix strip.
                .contains("s1.replace(\"$%7Boscar_image_path%7D\",\"\")");
    }

    @Test
    @DisplayName("should fall back to the context path for image asset URLs when project_home is blank")
    void shouldFallBackToContextPath_whenProjectHomeBlank() {
        EForm eForm = mockEformWithHtml("");
        EFormValue letter = eformValue("Letter",
                "<img src=\"../eform/displayImage?imagefile=bg.png\" /><img src=\"${oscar_image_path}logo.png\" />");

        // A blank project_home must fall back to the servlet context path — never emit a
        // protocol-relative "//EFormImage..." (which points at an external host) or drop the context
        // prefix entirely.
        String html = EFormRenderPdfHtmlComposer.buildPdfHtml(eForm, List.of(letter), "/carlos", "", null);

        assertThat(html)
                .contains("/carlos/EFormImageViewForPdfGenerationServlet?imagefile=bg.png")
                .contains("/carlos/EFormImageViewForPdfGenerationServlet?imagefile=logo.png")
                .doesNotContain("//EFormImageViewForPdfGenerationServlet");
    }

    @Test
    @DisplayName("should anchor legacy relative share references to the context path")
    void shouldAnchorLegacyShareReferences_toContextPath() {
        EForm eForm = mock(EForm.class);
        AtomicReference<String> htmlRef = new AtomicReference<>(
                "<link href=\"../share/calendar/calendar.css\"/><script src=\"../share/calendar/calendar.js\"></script>");
        when(eForm.getDemographicNo()).thenReturn("1");
        when(eForm.getFormHtml()).thenAnswer(invocation -> htmlRef.get());
        doAnswer(invocation -> {
            htmlRef.set(invocation.getArgument(0));
            return null;
        }).when(eForm).setFormHtml(anyString());

        String html = EFormRenderPdfHtmlComposer.buildPdfHtml(
                eForm,
                List.of(),
                "/carlos",
                "carlos",
                null);

        // Relative "../share/..." resolves against the /eform/ viewer base in normal use, but
        // against the origin ROOT on the render servlet's path — where it 404s and fails the
        // render gates. The composer must anchor these to the context explicitly.
        assertThat(html)
                .contains("href=\"/carlos/share/calendar/calendar.css\"")
                .contains("src=\"/carlos/share/calendar/calendar.js\"")
                .doesNotContain("../share/");
    }

    @Test
    @DisplayName("should extract the exact image files referenced by normalized asset URLs")
    void shouldExtractImageFiles_thatTheFormActuallyReferences() {
        String html = "<img src=\"/carlos/EFormImageViewForPdfGenerationServlet?"
                + "imagefile=background%20one.png&amp;v=1\">"
                + "<link href=\"/carlos/EFormImageViewForPdfGenerationServlet?"
                + "v=1&imagefile=form.css\">"
                + "<img src=\"/carlos/EFormImageViewForPdfGenerationServlet?imagefile=..%2Fsecret.png\">"
                + "<img src=\"/carlos/EFormImageViewForPdfGenerationServlet?imagefile=%ZZ\">"
                + "<img src=\"/other?imagefile=not-authorized.png\">";

        assertThat(EFormRenderPdfHtmlComposer.referencedImageFiles(html))
                .containsExactlyInAnyOrder("background one.png", "form.css");
    }

    @Test
    @DisplayName("should grant only literal APCache lookup and mapping keys")
    void shouldExtractApCacheKeys_fromLiteralLookupsAndMappings() {
        String html = "<script>"
                + "cache.lookup('patient_name');"
                + "cache.lookup(dynamicKey);"
                + "cache.addMapping({name:'patient',values:[\"age\", 'hin']});"
                + "</script>";

        assertThat(EFormRenderPdfHtmlComposer.referencedApCacheKeys(html))
                .containsExactlyInAnyOrder("patient_name", "age", "hin")
                .doesNotContain("dynamicKey", "patient");
    }

    @Test
    @DisplayName("should neutralize interactive signature markers and preserve dependency order")
    void shouldApplySavedViewerProfile_withoutInteractiveBehaviour() {
        EForm eForm = mockEformWithHtml(
                "<html><head><script src=\"/clinic.js\"></script></head><body>"
                + "${oscar_signature_code}"
                + "<script src=\"/library/eforms/signatureControl.jsp\"></script>"
                + "</body></html>");
        when(eForm.getFdid()).thenReturn("77");
        when(eForm.getFid()).thenReturn("8");
        when(eForm.getDemographicNo()).thenReturn("123");

        EFormRenderPdfHtmlComposer.applyRendererViewProfile(
                eForm, "/carlos", eForm.getFdid());
        String html = eForm.getFormHtml();

        assertThat(html)
                .doesNotContain("${oscar_signature_code}")
                .doesNotContain("signatureControl.jsp")
                .doesNotContain("signature.js")
                .contains("signatureControl.initialize=function initialize(){}")
                .contains("window.AddOtherFax=window.AddOtherFax||function AddOtherFax(){return false;};")
                .contains("name=\"fdid\" id=\"fdid\" value=\"77\"")
                .contains("name=\"demographicNo\" id=\"demographicNo\" value=\"123\"")
                .contains("window.__carlosEformPdfRender=true;")
                .contains("/eform/eform-runtime-compat.js");
        assertThat(html.indexOf("/library/jquery/jquery-3.7.1.min.js"))
                .isLessThan(html.indexOf("/library/jquery/jquery-ui-1.14.2.min.js"));
        assertThat(html.indexOf("/library/jquery/jquery-ui-1.14.2.min.js"))
                .isLessThan(html.indexOf("/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"));
        assertThat(html.indexOf("/eform/eform-runtime-compat.js"))
                .isLessThan(html.indexOf("/clinic.js"));
        assertThat(html.indexOf("window.AddOtherFax="))
                .isLessThan(html.indexOf("/clinic.js"));
        assertThat(html.indexOf("window.__carlosEformPdfRender=true;"))
                .isLessThan(html.indexOf("/eform/eform-runtime-compat.js"));
    }

    @Test
    @DisplayName("should not restyle the eForm with Bootstrap CSS on the PDF render surface")
    void shouldOmitBootstrapStylesheet_whenApplyingSavedViewerProfile() {
        // Issue #3944: Bootstrap's reboot (body margin and font, box-sizing on every element, table
        // and heading margins) moved legacy absolutely positioned fields in the saved PDF. The
        // render surface has no toolbar or alert, so it needs no Bootstrap CSS; the script bundle
        // stays for clinic form code that calls Bootstrap's JavaScript.
        EForm eForm = mockEformWithHtml(
                "<html><head><title>Requisition</title><link rel=\"stylesheet\" href=\"/clinic.css\"></head>"
                + "<body><form><p>Field</p></form></body></html>");
        when(eForm.getFid()).thenReturn("8");
        when(eForm.getDemographicNo()).thenReturn("123");

        EFormRenderPdfHtmlComposer.applyRendererViewProfile(eForm, "/carlos", "77");
        org.jsoup.nodes.Document rendered = org.jsoup.Jsoup.parse(eForm.getFormHtml());

        assertThat(rendered.select("link[rel=stylesheet]"))
                .extracting(link -> link.attr("href"))
                .noneMatch(href -> href.contains("bootstrap"))
                .contains("/clinic.css", "/carlos/library/jquery/jquery-ui-1.14.2.min.css");
        assertThat(rendered.select("script[src$=/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js]"))
                .hasSize(1);
    }

    @Test
    @DisplayName("should retain the generated fax timer target after stripping interactive controls")
    void shouldKeepFaxTimerTarget_whenRenderingGeneratedForm() {
        EForm eForm = mockEformWithHtml("<html><head><script src=\"/library/eforms/faxControl.js\"></script>"
                + "</head><body onload=\"setFaxNo()\"><form id=\"FormName\">"
                + "<script>function setFaxNo(){setTimeout('document.getElementById(\\\"otherFaxInput\\\").value=\\\"555-0100\\\"',1000);}</script>"
                + "</form></body></html>");

        EFormRenderPdfHtmlComposer.applyRendererViewProfile(eForm, "/carlos", "77");
        org.jsoup.nodes.Document rendered = org.jsoup.Jsoup.parse(eForm.getFormHtml());

        assertThat(rendered.select("script[src$=faxControl.js]")).isEmpty();
        assertThat(rendered.select("#otherFaxInput")).hasSize(1);
        assertThat(rendered.selectFirst("#otherFaxInput").attr("type")).isEqualTo("hidden");
        assertThat(rendered.selectFirst("form #otherFaxInput")).isNotNull();
    }

    @Test
    @DisplayName("should not duplicate a fax timer target supplied by the stored form")
    void shouldPreserveExistingFaxTimerTarget_whenRendering() {
        EForm eForm = mockEformWithHtml("<html><body><form><input id=\"otherFaxInput\" value=\"555-0110\"></form></body></html>");

        EFormRenderPdfHtmlComposer.applyRendererViewProfile(eForm, "/carlos", "77");
        org.jsoup.nodes.Document rendered = org.jsoup.Jsoup.parse(eForm.getFormHtml());

        assertThat(rendered.select("#otherFaxInput")).hasSize(1);
        assertThat(rendered.selectFirst("#otherFaxInput").val()).isEqualTo("555-0110");
    }

    @Test
    @DisplayName("should keep the bootstrap grant out of image asset URLs")
    void shouldKeepRenderTokenOutOfAssetUrls_whenBrowserRenderingImageBearingForm() {
        EForm eForm = mock(EForm.class);
        AtomicReference<String> htmlRef = new AtomicReference<>("");
        when(eForm.getDemographicNo()).thenReturn("1");
        when(eForm.getFormHtml()).thenAnswer(invocation -> htmlRef.get());
        doAnswer(invocation -> {
            htmlRef.set(invocation.getArgument(0));
            return null;
        }).when(eForm).setFormHtml(anyString());

        EFormValue letter = new EFormValue();
        letter.setVarName("Letter");
        letter.setVarValue("<img src=\"../eform/displayImage?imagefile=bg.png\" />"
                + "<img src=\"${oscar_image_path}logo.png\" />");

        String html = EFormRenderPdfHtmlComposer.buildPdfHtml(
                eForm,
                List.of(letter),
                "/carlos",
                "carlos",
                EFormRenderTokenService.RenderToken.fromRequestValue("grant-abc123"));

        // Subresources use the renderer-only HttpOnly cookie. The bootstrap token must never enter
        // authored HTML, referrers, browser diagnostics, or asset URLs.
        assertThat(html)
                .contains("/carlos/EFormImageViewForPdfGenerationServlet?imagefile=bg.png")
                .contains("/EFormImageViewForPdfGenerationServlet?imagefile=logo.png")
                .doesNotContain("renderToken")
                .doesNotContain("grant-abc123");
    }

    @Test
    @DisplayName("should never reflect a request token into composed HTML")
    void shouldNeverReflectRenderToken_whenTokenCarriesMetacharacters() {
        EForm eForm = mock(EForm.class);
        AtomicReference<String> htmlRef = new AtomicReference<>("");
        when(eForm.getDemographicNo()).thenReturn("1");
        when(eForm.getFormHtml()).thenAnswer(invocation -> htmlRef.get());
        doAnswer(invocation -> {
            htmlRef.set(invocation.getArgument(0));
            return null;
        }).when(eForm).setFormHtml(anyString());

        EFormValue letter = new EFormValue();
        letter.setVarName("Letter");
        letter.setVarValue("<img src=\"${oscar_image_path}logo.png\" />");

        // A well-formed grant is URL-safe base64; a token carrying HTML/query metacharacters must be
        // neutralized before it reaches the src attribute (defence in depth over the upstream grant check).
        String html = EFormRenderPdfHtmlComposer.buildPdfHtml(
                eForm,
                List.of(letter),
                "/carlos",
                "carlos",
                EFormRenderTokenService.RenderToken.fromRequestValue("\"><script>alert(1)</script>"));

        assertThat(html)
                .doesNotContain("<script>alert(1)</script>")
                .doesNotContain("renderToken")
                .doesNotContain("%22%3E")
                .contains("EFormImageViewForPdfGenerationServlet?imagefile=logo.png");
    }

    @Test
    @DisplayName("should apply stored signature when signature value appears before letter content")
    void shouldApplySignature_whenSignatureValuePrecedesLetter() {
        EForm eForm = mock(EForm.class);
        AtomicReference<String> htmlRef = new AtomicReference<>("");
        when(eForm.getDemographicNo()).thenReturn("1");
        when(eForm.getFormHtml()).thenAnswer(invocation -> htmlRef.get());
        doAnswer(invocation -> {
            htmlRef.set(invocation.getArgument(0));
            return null;
        }).when(eForm).setFormHtml(anyString());

        EFormValue signature = new EFormValue();
        signature.setVarName("signatureValue");
        signature.setVarValue("/carlos/imageRenderingServlet?source=signature_stored&digitalSignatureId=42");
        EFormValue letter = new EFormValue();
        letter.setVarName("Letter");
        letter.setVarValue("<script>signatureControl.initialize({eform:true, height:40, width:120, top:10, left:20})</script><div id=\"signatureDisplay\"></div>");

        String html = EFormRenderPdfHtmlComposer.buildPdfHtml(
                eForm,
                List.of(signature, letter),
                "/carlos",
                "carlos",
                null);

        assertThat(html)
                .contains("/carlos/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=42")
                .contains("position:absolute;left:20px;top:10px;width:120px;height:40px;")
                .doesNotContain("<div id=\"signatureDisplay\"></div>");
    }

    @ParameterizedTest
    @CsvSource({"/oscar, /carlos, &", "/oscar_19, /clinic, &", "/oscar, '', &",
            "/oscar, /carlos, &amp;", "'', /carlos, &amp;"})
    @DisplayName("should render an imported pad signature under the active servlet context")
    void shouldRenderOriginalSignature_whenPadContextChanged(String originalContext, String context, String separator) {
        EForm eForm = mockEformWithHtml("<script>signatureControl.initialize({eform:true, height:40, width:120, top:10, left:20})</script>"
                + "<div id=\"signatureDisplay\"></div>");
        String original = originalContext + "/imageRenderingServlet?source=signature_stored" + separator
                + "digitalSignatureId=42" + separator + "r=501";
        EFormValue signature = eformValue("signatureValue", original);

        String html = composeCheckingRequiredSignatures(eForm, List.of(signature), context,
                List.of(context + "/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=42"));

        assertThat(html)
                .contains("src=\"" + context + "/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=42\"")
                .contains("data-carlos-required-signature=\"0\"")
                .doesNotContain("imageRenderingServlet?", "r=501");
        assertThat(signature.getVarValue()).isEqualTo(original);
    }

    private static String composeCheckingRequiredSignatures(EForm form, List<EFormValue> values,
                                                             String context, List<String> expected) {
        var grants = EFormRenderTokenService.getInstance();
        try (var lease = grants.lease(4321, "999998")) {
            String html = EFormRenderPdfHtmlComposer.buildPdfHtml(form, values, context, "carlos", lease.token());
            assertThat(grants.peek(lease.token()).requiredSignatures()).isEqualTo(expected);
            return html;
        }
    }

    @Test
    void shouldKeepNativeApproval_whenOnlyUnrelatedFieldsAreEncoded() {
        EForm form = mockEformWithHtml("<script>signatureControl.initialize({eform:true, height:40, width:120, top:10, left:20})</script>"
                + "<div id=\"signatureDisplay\"></div>");
        EFormValue pad = eformValue("signatureValue",
                "/carlos/imageRenderingServlet?r=a%20b&digitalSignatureId=42&amp;other=123");
        assertThat(composeCheckingRequiredSignatures(form, List.of(pad), "/carlos", List.of()))
                .contains("digitalSignatureId=42").doesNotContain("data-carlos-required-signature");
    }

    @Test
    void shouldMapEachEmbeddedSignature_whenReopeningAnImportedRichTextLetter() {
        String original = "&lt;p&gt;Keep /imageRenderingServlet in the text&lt;/p&gt;"
                + "&lt;img width=&quot;200&quot; src=&quot;/oscar/imageRenderingServlet?source=signature_stored&amp;amp;digitalSignatureId=42&quot;&gt;"
                + "&lt;img src=&quot;/oscar_19/imageRenderingServlet?digitalSignatureId=007&quot;&gt;"
                + "&lt;img src=&quot;/carlos/imageRenderingServlet?source=clinic_logo&quot;&gt;";
        EFormValue letter = eformValue("Letter", original);

        String html = composeCheckingRequiredSignatures(mockEformWithHtml(""), List.of(letter), "/clinic",
                List.of("/clinic/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=42",
                        "/clinic/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=007"));

        var doc = org.jsoup.Jsoup.parse(html);
        assertThat(doc.select("img").eachAttr("src")).containsExactly(
                "/clinic/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=42",
                "/clinic/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=007",
                "/carlos/imageRenderingServlet?source=clinic_logo");
        assertThat(doc.select("img").eachAttr("data-carlos-required-signature")).containsExactly("0", "1");
        assertThat(doc.selectFirst("img").attr("width")).isEqualTo("200");
        assertThat(doc.text()).contains("Keep /imageRenderingServlet in the text");
        assertThat(letter.getVarValue()).isEqualTo(original);
    }

    @ParameterizedTest
    @CsvSource({"source=signature_stored&amp;digitalSignatureId=42&amp;digitalSignatureId=43",
            "digitalSignatureId=42&amp;digitalSignatureId=43"})
    void shouldStopRendering_whenAnEmbeddedSignatureIsAmbiguous(String query) {
        EFormValue letter = eformValue("Letter", "<img src='/oscar/imageRenderingServlet?" + query + "'>");
        EForm form = mockEformWithHtml("");
        assertThatThrownBy(() -> EFormRenderPdfHtmlComposer.buildPdfHtml(form, List.of(letter), "/carlos", "carlos", null))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("letter signature");
    }

    @Test
    void shouldRetainExistingOmissionMarker_whenNativePadPlaceholderIsMissing() {
        EForm form = mockEformWithHtml("<script>signatureControl.initialize({eform:true, height:40, width:120, top:10, left:20})</script>");
        EFormValue sig = eformValue("signatureValue", "/carlos/imageRenderingServlet?digitalSignatureId=42");
        assertThat(EFormRenderPdfHtmlComposer.buildPdfHtml(form, List.of(sig), "/carlos", "carlos", null))
                .contains("carlos-signature-unrendered").doesNotContain("data-carlos-required-signature");
    }

    @Test
    void shouldStopRendering_whenImportedPadPlaceholderIsMissing() {
        EForm form = mockEformWithHtml("<script>signatureControl.initialize({eform:true, height:40, width:120, top:10, left:20})</script>");
        EFormValue sig = eformValue("signatureValue", "/oscar/imageRenderingServlet?digitalSignatureId=42");
        assertThatThrownBy(() -> EFormRenderPdfHtmlComposer.buildPdfHtml(form, List.of(sig), "/carlos", "carlos", null))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("placeholder");
    }

    @Test
    @DisplayName("should fail the render when a stored signature URL cannot be normalized")
    void shouldThrow_whenStoredSignatureUrlInvalid() {
        EForm eForm = mockEformWithHtml("<html>signatureControl.initialize({eform:true, height:80, width:200, top:10, left:20})<div id=\"signatureDisplay\"></div></html>");
        EFormValue sig = eformValue("signatureValue", "https://evil.example/steal.png");

        assertThatThrownBy(() -> EFormRenderPdfHtmlComposer.buildPdfHtml(eForm, List.of(sig), "/carlos", "carlos", null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("signature");
    }

    @Test
    @DisplayName("should fail the render when the signature geometry cannot be located in the form")
    void shouldThrow_whenSignatureGeometryUnmatched() {
        EForm eForm = mockEformWithHtml("<html><div id=\"signatureDisplay\"></div></html>"); // no initialize(...) call
        EFormValue sig = eformValue("signatureValue", "/carlos/imageRenderingServlet?digitalSignatureId=42");

        assertThatThrownBy(() -> EFormRenderPdfHtmlComposer.buildPdfHtml(eForm, List.of(sig), "/carlos", "carlos", null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("signature");
    }

    @Test
    @DisplayName("should skip splicing silently for a blank signature value")
    void shouldSkipSplice_forBlankSignatureValue() {
        EForm eForm = mockEformWithHtml("<html><div id=\"signatureDisplay\"></div></html>");
        EFormValue sig = eformValue("signatureValue", "   ");

        assertThatCode(() -> EFormRenderPdfHtmlComposer.buildPdfHtml(eForm, List.of(sig), "/carlos", "carlos", null))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("should throw a defined error when the fdid has no stored form HTML")
    void shouldThrowIllegalState_whenFormHtmlMissing() {
        EForm eForm = mockEformWithHtml(null);

        assertThatThrownBy(() -> EFormRenderPdfHtmlComposer.buildPdfHtml(eForm, List.of(), "/carlos", "carlos", null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("form HTML");
    }

    /**
     * Builds a mocked {@link EForm} backed by an {@link AtomicReference}-held HTML buffer, reusing
     * the get/set idiom used throughout this test class so {@code buildPdfHtml}'s interleaved
     * {@code getFormHtml}/{@code setFormHtml} calls observe a consistent, mutable HTML string.
     */
    private static EForm mockEformWithHtml(String initialHtml) {
        EForm eForm = mock(EForm.class);
        AtomicReference<String> htmlRef = new AtomicReference<>(initialHtml);
        when(eForm.getDemographicNo()).thenReturn("1");
        when(eForm.getFormHtml()).thenAnswer(invocation -> htmlRef.get());
        doAnswer(invocation -> {
            htmlRef.set(invocation.getArgument(0));
            return null;
        }).when(eForm).setFormHtml(anyString());
        return eForm;
    }

    /** Builds an {@link EFormValue} with the given stored variable name/value pair. */
    private static EFormValue eformValue(String varName, String varValue) {
        EFormValue value = new EFormValue();
        value.setVarName(varName);
        value.setVarValue(varValue);
        return value;
    }

    private static Stream<String> invalidSignatureUrls() {
        return Stream.of(
                "javascript:alert(1)",
                "//oscar/imageRenderingServlet?digitalSignatureId=7",
                "https://example.invalid/oscar/imageRenderingServlet?digitalSignatureId=7",
                "/one/two/imageRenderingServlet?digitalSignatureId=7",
                "/../imageRenderingServlet?digitalSignatureId=7",
                "/oscar/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=7",
                "/oscar/imageRenderingServlet?digitalSignatureId=7&digitalSignatureId=8",
                "/oscar/imageRenderingServlet?digitalSignatureId=7&amp;digitalSignatureId=8",
                "/oscar/imageRenderingServlet",
                "/oscar/imageRenderingServlet?digitalSignatureId",
                "/oscar/imageRenderingServlet?digitalSignatureId=7&digitalSignature%49d=8",
                "/oscar/imageRenderingServlet?digitalSignatureId=%3A",
                "/oscar/imageRenderingServlet?digitalSignatureId=%3",
                "/oscar/imageRenderingServlet?digitalSignatureId=2147483648",
                "/oscar/imageRenderingServlet?digitalSignatureId=000",
                "/oscar/imageRenderingServlet?digitalSignatureId=0",
                "/oscar/imageRenderingServlet?digitalSignatureId=7#fragment",
                "https://evil.example/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=5",
                "/carlos/imageRenderingServlet?source=signature_stored&digitalSignatureId=12\" onerror=\"alert(1)",
                "/carlos/imageRenderingServlet?source=signature_preview&signatureRequestId=temp123"
        );
    }

    @Test
    @DisplayName("should authorize the signature stamp a legacy script builds at runtime")
    void shouldAuthorizeSignatureStamp_builtAtRuntime() {
        // The grant is built by scanning the composed HTML, which cannot see a URL the page
        // assembles later. A widespread legacy stamp script concatenates the provider number onto
        // "consult_sig_", so the assembled filename was never granted and the image servlet refused
        // it with 403 - counted as missing content, blocking the render even when the signature was
        // present. This was the single largest content-side blocker across the shared-form corpus.
        String html = "<script>document.getElementById('StampSignature').src ="
                + " \"/x?imagefile=consult_sig_\" + ProviderNumber + \".png\";</script>";
        EForm eform = new EForm();
        eform.setProviderNo("999998");

        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(html, eform, List.of()))
                .containsExactly("consult_sig_999998.png");
    }

    @Test
    @DisplayName("should prefer the form's stored current_user_id for the signature stamp")
    void shouldPreferStoredCurrentUserId_forSignatureStamp() {
        // current_user_id is an oscarDB field the server populated at save time, so it names the
        // provider whose stamp the page will actually request.
        String html = "<img id=\"StampSignature\"><script>x='consult_sig_'+id;</script>";
        EForm eform = new EForm();
        eform.setProviderNo("111111");
        EFormValue storedProvider = new EFormValue();
        storedProvider.setVarName("current_user_id");
        storedProvider.setVarValue("222222");

        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(
                        html, eform, List.of(storedProvider)))
                .containsExactly("consult_sig_222222.png");
    }

    @Test
    @DisplayName("should not widen the grant for a form that shows no stamp or a non-numeric provider")
    void shouldNotWidenGrant_withoutStampIntentOrNumericProvider() {
        EForm eform = new EForm();
        eform.setProviderNo("999998");
        // No stamp reference in the document: nothing extra may be authorized.
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(
                "<p>no stamp here</p>", eform, List.of())).isEmpty();

        // A filename becomes an authorization grant, so the provider number is constrained to the
        // shape it can legitimately have rather than trusted.
        EForm traversal = new EForm();
        traversal.setProviderNo("../../etc/passwd");
        assertThat(EFormRenderPdfHtmlComposer.runtimeSignatureStampFiles(
                "consult_sig_", traversal, List.of())).isEmpty();
    }

    @Test
    @DisplayName("should report an absent provider stamp as its own condition, not a 404")
    void shouldReportAbsentProviderStamp_asItsOwnCondition() {
        // The stamp URL is built by the form's own script at load time, so there is no src to
        // rewrite - blanking the element the script targets is what stops the request. Left alone it
        // 404s and lands in the report as an unexplained failed content resource, which a clinician
        // cannot act on.
        String html = "<html><body><img id=\"StampSignature\">"
                + "<script>x='consult_sig_'+id;</script></body></html>";

        String marked = EFormRenderPdfHtmlComposer.markProviderStampMissing(html);

        assertThat(marked).contains("carlos-provider-stamp-missing");
        assertThat(marked).doesNotContain("StampSignature");
    }

    @Test
    @DisplayName("should treat an unreadable image directory as unable to prove a stamp absent")
    void shouldTreatUnreadableImageDirectory_asUnableToProveAbsent() {
        // Same guard removeAbsentOptionalStamps uses: a lookup failure is not evidence of absence,
        // so the name stays granted and the render fails the ordinary way rather than on a guess.
        //
        // The input must be NON-EMPTY. This previously passed Set.of(), so the loop body never ran
        // and the catch block the test is named for was never entered — the assertion held for
        // `return Set.of();`, for `return fileNames;`, and for the loop with the catch deleted.
        // Verified by mutation: inverting the catch to fail-closed left the whole class green.
        //
        // Force the lookup failure deterministically: point the eForm image directory at a path
        // that cannot exist so DisplayImage2Action.getImageFile throws. Relying on the bare-JVM
        // default was suite-order dependent — once an earlier test populated the CarlosProperties
        // singleton the directory resolved, getImageFile stopped throwing, and this test asserted
        // against the wrong branch. Asserting the name is RETAINED is what makes the fail-open
        // behaviour falsifiable: were the catch removed or inverted, the result would be empty and
        // this fails. Inverting it in production would make every provider stamp look absent,
        // stripping #StampSignature from every rendered document and flagging every render.
        CarlosProperties mockProperties = mock(CarlosProperties.class);
        when(mockProperties.getEformImageDirectory())
                .thenReturn("/nonexistent-eform-image-dir-for-unit-test");
        try (MockedStatic<CarlosProperties> carlosPropertiesMock = mockStatic(CarlosProperties.class)) {
            carlosPropertiesMock.when(CarlosProperties::getInstance).thenReturn(mockProperties);

            assertThat(EFormRenderPdfHtmlComposer.existingImageFiles(
                    java.util.Set.of("consult_sig_999999.png")))
                    .describedAs("a lookup failure must not be read as proof the stamp is absent")
                    .containsExactly("consult_sig_999999.png");

            assertThat(EFormRenderPdfHtmlComposer.existingImageFiles(java.util.Set.of()))
                    .describedAs("no names in, no names out")
                    .isEmpty();
        }
    }

}
