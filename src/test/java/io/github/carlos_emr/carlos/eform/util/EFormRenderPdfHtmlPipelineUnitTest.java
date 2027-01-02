/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.documentManager.ConvertToEdoc;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Unit tests for the 9-stage Batch 4a HTML composition pipeline, RTL sanitizer, signature splicer,
 * DOM-scoped asset rewriter, passive view profile, and render-grant scanner.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("eform")
@Isolated("Mutates global CarlosProperties during context-path and image-directory tests")
@DisplayName("EFormRenderPdfHtmlPipeline Unit Tests")
class EFormRenderPdfHtmlPipelineUnitTest extends CarlosUnitTestBase {

    private static final String EFORM_IMAGES_DIR_PROP = "EFORM_IMAGES_DIR";
    private static final String RENDER_ADDRESS = "/carlos/EFormImageViewForPdfGenerationServlet?imagefile=";
    private static final String PROJECT_HOME_PROP = "project_home";
    private static final String SAVED_VIEW_PROFILE_PROP = "eform_pdf_browser_saved_view_profile_enabled";

    private EFormDao eFormDao;

    @BeforeEach
    void setUp() {
        createAndRegisterMock(NioFileManager.class);
        eFormDao = createAndRegisterMock(EFormDao.class);
    }

    @Test
    void shouldNormalizeContextPathWithoutProjectHomeFallback_whenExplicitRootPassed() {
        String prevHome = CarlosProperties.getInstance().getProperty(PROJECT_HOME_PROP);
        CarlosProperties.getInstance().setProperty(PROJECT_HOME_PROP, "carlos");
        try {
            assertThat(EFormRenderLoopbackSupport.resolveEffectiveContextPath("")).isEmpty();
            assertThat(EFormRenderLoopbackSupport.resolveEffectiveContextPath("/")).isEmpty();
            assertThat(EFormRenderLoopbackSupport.resolveEffectiveContextPath(" /carlos/ ")).isEqualTo("/carlos");
            assertThat(EFormRenderLoopbackSupport.resolveEffectiveContextPath(null)).isEqualTo("/carlos");
        } finally {
            restoreProperty(PROJECT_HOME_PROP, prevHome);
        }
    }

    @Test
    void shouldHardenRichTextLetterAndPreserveDoubleEscapes_inStage1() {
        String encodedLetter = "&lt;p onclick=&quot;evil()&quot;&gt;Escaped: &amp;amp;lt;tag&amp;amp;gt;&lt;/p&gt;"
                + "&lt;a href=&quot;  &#10;java\tscript:alert(1)&quot;&gt;bad&lt;/a&gt;"
                + "&lt;img src=&quot;data:image/svg+xml,&lt;svg/&gt;&quot;/&gt;"
                + "&lt;img src=&quot;data:image/png;base64,AAAA&quot;/&gt;"
                + "&lt;img src=&quot;/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=5&quot;/&gt;"
                + "&lt;img src=&quot;../imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=7&quot;/&gt;"
                + "&lt;img src=&quot;/otherapp/imageRenderingServlet?digitalSignatureId=6&quot;/&gt;"
                + "&lt;img src=&quot;/otherapp/imageRenderingServlet?source=clinic_logo&quot;/&gt;"
                + "&lt;img src=&quot;/other/app/imageRenderingServlet?digitalSignatureId=8&quot;/&gt;"
                + "&lt;base href=&quot;https://evil.example/&quot;&gt;"
                + "&lt;meta http-equiv=&quot;refresh&quot; content=&quot;0;url=https://evil.example&quot;&gt;"
                + "&lt;iframe srcdoc=&quot;&lt;script&gt;x&lt;/script&gt;&quot;&gt;&lt;/iframe&gt;"
                + "&lt;svg&gt;&lt;animate attributeName=&quot;x&quot;/&gt;&lt;/svg&gt;"
                + "&lt;script&gt;window.keepSigInit=true;&lt;/script&gt;";

        String doc = EFormRichTextLetterSanitizer.buildLetterDocument(encodedLetter, "/carlos", "1.5cm  2cm");

        assertThat(doc)
                .contains("<body style=\"width:640px;\" data-carlos-page-margin=\"1.5cm 2cm\">")
                .contains("@page { margin: 1.5cm 2cm; }")
                .contains("Escaped: &amp;lt;tag&amp;gt;")
                .contains("data:image/png;base64,AAAA")
                .contains("/carlos/EFormSignatureViewForPdfGenerationServlet?source=signature_stored&amp;digitalSignatureId=5")
                .contains("/carlos/EFormSignatureViewForPdfGenerationServlet?source=signature_stored&amp;digitalSignatureId=7")
                // An imported letter keeps the application path it was signed under.
                .contains("<img src=\"/carlos/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=6\">")
                .contains("/otherapp/imageRenderingServlet?source=clinic_logo")
                .contains("/other/app/imageRenderingServlet?digitalSignatureId=8")
                .doesNotContain("window.keepSigInit=true;", "<script")
                .doesNotContain("onclick")
                .doesNotContain("javascript:")
                // A picture in an img element runs no script, so the letter keeps an SVG one too.
                .contains("<img src=\"data:image/svg+xml,")
                // The embedded page is the only removed content that the letter showed.
                .contains("id=\"carlos-letter-content-removed\" style=\"display:none\" data-count=\"1\"")
                .doesNotContain("<base")
                .doesNotContain("http-equiv")
                .doesNotContain("<iframe")
                .doesNotContain("<animate");

        // Property lookup uses eform_rtl_letter_page_margin
        String prevMargin = CarlosProperties.getInstance().getProperty("eform_rtl_letter_page_margin");
        CarlosProperties.getInstance().setProperty("eform_rtl_letter_page_margin", "1.25cm");
        try {
            assertThat(EFormRichTextLetterSanitizer.buildLetterDocument("&lt;p&gt;Hi&lt;/p&gt;", ""))
                    .contains("<body style=\"width:640px;\" data-carlos-page-margin=\"1.25cm\">")
                    .contains("@page { margin: 1.25cm; }");
        } finally {
            restoreProperty("eform_rtl_letter_page_margin", prevMargin);
        }

        // Invalid CSS margin falls back to safe default 2cm
        assertThat(EFormRichTextLetterSanitizer.validatePageMargin("2cm; background:url(x)"))
                .isEqualTo("2cm");
        // Empty letter wraps cleanly without throwing
        assertThat(EFormRichTextLetterSanitizer.buildLetterDocument(null, ""))
                .contains("<body style=\"width:640px;\" data-carlos-page-margin=\"2cm\">");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "<input type=\"image\" src=\"data:image/svg+xml;base64,AAAA\">",
            "<iframe src=\"data:image/svg+xml;base64,AAAA\"></iframe>",
            "<embed src=\"data:image/svg+xml;base64,AAAA\">",
            "<object data=\"data:image/svg+xml;base64,AAAA\"></object>",
            "<video poster=\"data:image/svg+xml;base64,AAAA\"></video>"})
    void shouldRemoveSvgData_outsideImageElements(String markup) {
        assertThat(EFormRichTextLetterSanitizer.buildLetterDocument(markup, "/carlos", null))
                .doesNotContain("svg+xml")
                .contains("data-count=\"1\"");
    }

    @Test
    void shouldKeepFallbackContent_whenObjectIsRemoved() {
        String doc = EFormRichTextLetterSanitizer.buildLetterDocument(
                "<p>Before</p><object data=\"drawing.pdf\"><param name=\"zoom\" value=\"1\">"
                        + "<b onclick=\"evil()\">FAKE fallback text</b>"
                        + "<object data=\"drawing.png\"><img src=\"data:image/png;base64,AAAA\"></object></object><p>After</p>",
                "/carlos", null);

        assertThat(doc)
                .contains("<b>FAKE fallback text</b><img src=\"data:image/png;base64,AAAA\">")
                .doesNotContain("<object")
                .doesNotContain("onclick")
                .doesNotContain("carlos-letter-content-removed");
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '~', value = {
            "<object data=\"scan.pdf\"> </object><embed src=\"scan.pdf\">                       | 2",
            "<iframe src=\"//foreign.example/page\"></iframe>                                   | 1",
            "<img src=\"data:image/avif;base64,AAAA\"><img src=\"//foreign.example/a.png\">     | 2",
            "<svg><image xlink:href=\"data:image/svg+xml;base64,AAAA\"/></svg>                  | 1",
            "<p onclick=\"evil()\">Text</p><a href=\"javascript:evil()\">Link</a>               | 0",
            "<base href=\"/x/\"><svg><animate attributeName=\"x\"/><set attributeName=\"y\"/></svg> | 0",
            "<img src=\"\"><img alt=\"none\"><object></object>                                  | 0",
            "<img src=\"https://foreign.example/badge.png\">                                    | 0"})
    void shouldCountRemovedContent_forTheCompletenessCheck(String markup, int removed) {
        String doc = EFormRichTextLetterSanitizer.buildLetterDocument(markup, "/carlos", null);

        if (removed == 0) {
            assertThat(doc).doesNotContain("carlos-letter-content-removed");
        } else {
            assertThat(doc).contains("<div id=\"carlos-letter-content-removed\" style=\"display:none\" data-count=\""
                    + removed + "\"></div>");
        }
    }

    @Test
    void shouldFindPastedSignatureAndStamp_underTheAddressOfThisInstallation() {
        String prevBaseUrl = CarlosProperties.getInstance().getProperty("carlosBaseUrl");
        CarlosProperties.getInstance().setProperty("carlosBaseUrl", "https://clinic.example");
        try {
            String doc = EFormRichTextLetterSanitizer.buildLetterDocument(
                    "<img src=\"https://Clinic.example/carlos/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=5\">"
                            + "<img src=\"https://clinic.example:443/carlos/eform/displayImage?imagefile=stamp.png\">",
                    "/carlos", null);

            assertThat(doc)
                    .contains("<img src=\"/carlos/EFormSignatureViewForPdfGenerationServlet?source=signature_stored&amp;digitalSignatureId=5\">")
                    .contains("<img src=\"/carlos/eform/displayImage?imagefile=stamp.png\">")
                    .doesNotContain("carlos-letter-content-removed");
        } finally {
            restoreProperty("carlosBaseUrl", prevBaseUrl);
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "https://other.example/carlos/eform/displayImage?imagefile=stamp.png",
            "https://clinic.example:8443/carlos/eform/displayImage?imagefile=stamp.png",
            "https://clinic.example/training/eform/displayImage.do?imagefile=stamp.png",
            "https://clinic.example@other.example/carlos/eform/displayImage?imagefile=stamp.png",
            "http://127.0.0.1:8080/carlos/eform/displayImage?imagefile=stamp.png"})
    void shouldCountStampAsMissing_whenItsServerIsNotThisInstallation(String address) {
        String prevBaseUrl = CarlosProperties.getInstance().getProperty("carlosBaseUrl");
        CarlosProperties.getInstance().setProperty("carlosBaseUrl", "https://clinic.example");
        try {
            assertThat(EFormRichTextLetterSanitizer.buildLetterDocument(
                    "<img src=\"" + address + "\">", "/carlos", null))
                    .contains("<img src=\"" + address + "\">")
                    .contains("data-count=\"1\"");
        } finally {
            restoreProperty("carlosBaseUrl", prevBaseUrl);
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "https://other.example/carlos/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=5",
            "https://clinic.example/training/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=5"})
    void shouldNotTakeSignatureOfAnotherServer_forOneOfThisInstallation(String address) {
        String prevBaseUrl = CarlosProperties.getInstance().getProperty("carlosBaseUrl");
        CarlosProperties.getInstance().setProperty("carlosBaseUrl", "https://clinic.example");
        try {
            // The page check finds the id in the address of a picture that did not load and asks for approval.
            assertThat(EFormRichTextLetterSanitizer.buildLetterDocument(
                    "<img src=\"" + address + "\">", "/carlos", null))
                    .contains("<img src=\"" + address + "\">");
        } finally {
            restoreProperty("carlosBaseUrl", prevBaseUrl);
        }
    }

    @Test
    void shouldSpliceSignatureWithPxUnitsAndEmitUnrenderedMarkerWhenPlaceholderMissing_inStage4() {
        EFormValue sigVal = value("signatureValue", "/imageRenderingServlet?source=signature_stored&digitalSignatureId=77");
        String withPlaceholder = "<html><body>"
                + "<div id=\"signatureDisplay\"></div>"
                + "<script>signatureControl.initialize({left: 20, top: 30, width: 200, height: 50, eform: true});</script>"
                + "</body></html>";

        String spliced = EFormPdfSignatureSplicer.spliceSignatures(withPlaceholder, List.of(sigVal), "/carlos");
        assertThat(spliced).contains(
                "<div id=\"signatureDisplay\" style=\"position:absolute;left:20px;top:30px;\">"
                        + "<img src=\"/carlos/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=77\" "
                        + "style=\"width:200px;height:50px;\"></div>");

        String withoutPlaceholder = "<html><body>"
                + "<script>signatureControl.initialize({eform:true,height:40,width:180,top:10,left:15});</script>"
                + "</body></html>";
        String unrendered = EFormPdfSignatureSplicer.spliceSignatures(withoutPlaceholder, List.of(sigVal), "");
        assertThat(unrendered).contains("id=\"carlos-signature-unrendered\"");

        String missingGeometry = "<html><body><div id=\"signatureDisplay\"></div></body></html>";
        assertThat(EFormPdfSignatureSplicer.spliceSignatures(missingGeometry, List.of(sigVal), ""))
                .contains("id=\"carlos-signature-unrendered\"")
                .doesNotContain("digitalSignatureId=77");
        String calledWithoutOptions = "<html><body><div id=\"signatureDisplay\"></div>"
                + "<script>signatureControl.initialize();</script></body></html>";
        assertThat(EFormPdfSignatureSplicer.spliceSignatures(calledWithoutOptions, List.of(sigVal), ""))
                .contains("digitalSignatureId=77")
                .doesNotContain("carlos-signature-unrendered");
        assertThatThrownBy(() -> EFormPdfSignatureSplicer.spliceSignatures(calledWithoutOptions,
                List.of(value("signatureValue", "https://example.invalid/imageRenderingServlet?digitalSignatureId=77")), ""))
                .isInstanceOf(IllegalStateException.class);
    }

    static Stream<Arguments> placedSignatures() throws IOException {
        return signaturePositionCases("placed");
    }

    static Stream<Arguments> unreadableSignaturePositions() throws IOException {
        return Stream.concat(signaturePositionCases("unreadable"), signaturePositionCases("browserOnly"));
    }

    // The same file drives scripts/eform-saved-signature-image.test.js and
    // scripts/tablet-signature-browser-check.js against signatureControl.jsp.
    @ParameterizedTest(name = "{0}")
    @MethodSource("placedSignatures")
    void shouldPlaceSignatureAsThePageScriptDoes_forSharedCases(String name, JsonNode testCase) {
        String html = "<html><body><div id=\"signatureDisplay\"></div><script>signatureControl.initialize({eform: true, "
                + testCase.get("options").asText() + "});</script></body></html>";

        Document page = Jsoup.parse(EFormPdfSignatureSplicer.spliceSignatures(html, List.of(storedSignature()), "/carlos"));

        assertThat(page.selectFirst("#carlos-signature-unrendered")).isNull();
        Element image = page.selectFirst("#signatureDisplay > img");
        assertThat(image).isNotNull();
        assertThat(declarations(image.attr("style"))).isEqualTo(declarations(testCase.get("size")));
        Map<String, String> position = declarations(testCase.get("position"));
        if (!position.isEmpty()) {
            position.put("position", "absolute");
        }
        assertThat(declarations(page.selectFirst("#signatureDisplay").attr("style"))).isEqualTo(position);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unreadableSignaturePositions")
    void shouldAskForApproval_whenSignaturePositionCannotBeRead(String name, JsonNode testCase) {
        String html = "<html><body><div id=\"signatureDisplay\"></div><script>signatureControl.initialize({eform: true, "
                + testCase.get("options").asText() + "});</script></body></html>";

        Document page = Jsoup.parse(EFormPdfSignatureSplicer.spliceSignatures(html, List.of(storedSignature()), "/carlos"));

        assertThat(page.selectFirst("#carlos-signature-unrendered")).isNotNull();
        assertThat(page.select("img")).isEmpty();
    }

    @Test
    void shouldIgnoreCommentedSignatureInitializeCalls_andNotFallBackAfterRejectedExplicitEformBlock() {
        String commentedOnly = "<html><body><div id=\"signatureDisplay\"></div>"
                + "<!-- <script>signatureControl.initialize({eform: true, left: 10, top: 10});</script> -->"
                + "<script>// signatureControl.initialize();\n"
                + "/* signatureControl.initialize({eform: true, left: 20}); */</script></body></html>";
        Document commentedPage = Jsoup.parse(
                EFormPdfSignatureSplicer.spliceSignatures(commentedOnly, List.of(storedSignature()), "/carlos"));
        assertThat(commentedPage.selectFirst("#carlos-signature-unrendered")).isNotNull();
        assertThat(commentedPage.select("img")).isEmpty();

        String commentedBeforeReal = "<html><body><div id=\"signatureDisplay\"></div>"
                + "<script>/* signatureControl.initialize({eform: true, left: 99}); */\n"
                + "// signatureControl.initialize({eform: true, left: 88});\n"
                + "signatureControl.initialize({eform: true, left: 25, top: 35});</script></body></html>";
        Element area = Jsoup.parse(
                EFormPdfSignatureSplicer.spliceSignatures(commentedBeforeReal, List.of(storedSignature()), "/carlos"))
                .selectFirst("#signatureDisplay");
        assertThat(declarations(area.attr("style"))).isEqualTo(Map.of("position", "absolute", "left", "25px", "top", "35px"));

        String rejectedExplicitWithEmptyFallback = "<html><body><div id=\"signatureDisplay\"></div>"
                + "<script>signatureControl.initialize();"
                + "signatureControl.initialize({left: dynamicOffset, eform: true});</script></body></html>";
        Document rejectedPage = Jsoup.parse(
                EFormPdfSignatureSplicer.spliceSignatures(rejectedExplicitWithEmptyFallback, List.of(storedSignature()), "/carlos"));
        assertThat(rejectedPage.selectFirst("#carlos-signature-unrendered")).isNotNull();
        assertThat(rejectedPage.select("img")).isEmpty();
    }

    @Test
    void shouldKeepOwnPlaceOfTheSignatureArea_whenOptionsGiveNone() {
        String html = "<html><body><div class=\"sig\" id=\"signatureDisplay\" style=\"position:absolute; top:12px; left:7px\"></div>"
                + "<script>signatureControl.initialize({eform: true, left: 30});</script></body></html>";

        Element area = Jsoup.parse(EFormPdfSignatureSplicer.spliceSignatures(html, List.of(storedSignature()), ""))
                .selectFirst("#signatureDisplay");

        assertThat(area.className()).isEqualTo("sig");
        assertThat(declarations(area.attr("style"))).isEqualTo(Map.of("position", "absolute", "top", "12px", "left", "30px"));
    }

    @ParameterizedTest
    @CsvSource({
            "0, 0, ''",
            "0, 210, width:210px;",
            "64, 0, height:64px;",
            "64, 210, width:210px;height:64px;"})
    void shouldLeaveSizeToTheSignatureImage_whenSignatureBoxHasNoHeightOrWidth(
            String height, String width, String expectedSize) {
        String html = "<html><body><div id=\"signatureDisplay\"></div>"
                + "<script>signatureControl.initialize({eform:true, height:" + height + ", width:" + width
                + ", top:0, left:0});</script></body></html>";

        String spliced = EFormPdfSignatureSplicer.spliceSignatures(html, List.of(storedSignature()), "/carlos");

        Element image = Jsoup.parse(spliced).selectFirst("#signatureDisplay img");
        assertThat(image).isNotNull();
        assertThat(sizeDeclarations(image.attr("style"))).isEqualTo(expectedSize);
        assertThat(spliced).doesNotContain("carlos-signature-unrendered");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/oscar/imageRenderingServlet?source=signature_stored&digitalSignatureId=77&r=1546300800000",
            "/oscar_19/imageRenderingServlet?source=signature_stored&digitalSignatureId=77",
            "/oscar/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=77&amp;r=15",
            " /clinic+east/imageRenderingServlet?source=signature_stored&digitalSignatureId=77 "})
    void shouldSpliceStoredSignature_whenSignedUnderAnotherApplicationPath(String saved) {
        EFormValue sigVal = value("signatureValue", saved);
        String html = "<html><body><div id=\"signatureDisplay\"></div>"
                + "<script>signatureControl.initialize({left:20,top:30,width:200,height:50,eform:true});</script>"
                + "</body></html>";

        for (String contextPath : List.of("/carlos", "")) {
            assertThat(EFormPdfSignatureSplicer.spliceSignatures(html, List.of(sigVal), contextPath))
                    .contains("<img src=\"" + contextPath
                            + "/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=77\" ")
                    .doesNotContain("carlos-signature-unrendered");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://example.invalid/oscar/imageRenderingServlet?digitalSignatureId=77",
            "//example.invalid/imageRenderingServlet?digitalSignatureId=77",
            "///oscar/imageRenderingServlet?digitalSignatureId=77",
            "/a/b/imageRenderingServlet?digitalSignatureId=77",
            "/oscar/otherServlet?digitalSignatureId=77",
            "/oscar/imageRenderingServlet/x?digitalSignatureId=77",
            "/oscar/imageRenderingServlet?source=clinic_logo",
            "/oscar/imageRenderingServlet?digitalSignatureId=77#top",
            "/oscar/imageRenderingServlet?digitalSignatureId=seven"})
    void shouldRefuseSignatureReference_whenNotAStoredSignatureOfThisServer(String saved) {
        assertThat(EFormPdfSignatureSplicer.normalizePdfSignatureUrl(saved, "/carlos")).isNull();
    }

    @Test
    void shouldAllowPicture_whenScriptWritesItsAddressInEscapedQuotes() {
        // The backslash belongs to the script's string literal, not to the file name.
        EFormRenderTokenService tokenService = EFormRenderTokenService.getInstance();
        EFormRenderTokenService.RenderToken token = tokenService.issue(78, "999998");
        try {
            EFormPdfRenderGrantScanner.populateRenderGrants("<html><body><script>document.write(\"<img src=\\\""
                    + "/carlos/EFormImageViewForPdfGenerationServlet?imagefile=my%20scan%5B1%5D.png\\\">\");"
                    + "</script></body></html>", mock(EForm.class), List.of(), token);

            assertThat(tokenService.peek(token).allowsAsset("my scan[1].png")).isTrue();
        } finally {
            tokenService.invalidate(token);
        }
    }

    @Test
    void shouldPreserveQuirksModeRewriteDomScopedOnlyAndGrantAssetsWithPlusRoundTrip_inFullPipeline(
            @TempDir Path tempDir) throws Exception {
        Files.writeString(tempDir.resolve("clinic_helper.js"),
                "cache.lookup('clinic_key_1', 'extra'); var cfg = { VALUES: ['clinic_key_2', \"clinic_key_3\"] };",
                StandardCharsets.UTF_8);
        Files.write(tempDir.resolve("consult_sig_999998.png"), new byte[] {1, 2, 3, 4});
        // The names really hold a plus; without such files a + in an address is a space, as on screen.
        Files.write(tempDir.resolve("scan+1 (copy).png"), new byte[] {1});
        Files.write(tempDir.resolve("hdr+logo.png"), new byte[] {1});

        String quirksHtml = "<html><head><title>Quirks Form</title>"
                + "<script src=\"${oscar_image_path}/editControl2.js\"></script>"
                + "<script src=\"$%7Boscar_image_path%7D/APCache.js\"></script>"
                + "<script src=\"../eform/displayImage.do?imagefile=clinic_helper.js\"></script>"
                + "<script src=\"${oscar_image_path}stamps.js\"></script>"
                + "</head><body>"
                + "<form>"
                + "<img src=\"${oscar_image_path}scan+1 (copy).png\"/>"
                + "<div style=\"background-image:url('$%7Boscar_image_path%7Dhdr+logo.png')\"></div>"
                + "<div class=\"DoNotPrint\">Toolbar</div>"
                + "<div id=\"edit-controllers\">Buttons</div>"
                + "<div id=\"carlos-lab-ds-stubbed\" style=\"display:none\"></div>"
                + "<textarea name=\"clinicalNote\">${oscar_image_path}secret.png</textarea>"
                + "<input name=\"patientText\" value=\"${oscar_image_path}secret2.png\"/>"
                + "<p>${oscar_image_path}secret3.png ${oscar_signature_code}</p>"
                + "<script>"
                + "if (ready) insertEditControl(); else init();"
                + "var keepEncoded = '$%7Boscar_image_path%7D';"
                + "var stampPath = '${oscar_image_path}consult_sig_' + provider;"
                + "</script>"
                + "</form></body></html>";

        EForm eForm = new EForm();
        blankTemplate(null);
        eForm.setFormHtml(quirksHtml);
        eForm.setDemographicNo("1001");
        eForm.setFid("12");
        eForm.setProviderNo("999998");

        String previousDir = CarlosProperties.getInstance().getProperty(EFORM_IMAGES_DIR_PROP);
        CarlosProperties.getInstance().setProperty(EFORM_IMAGES_DIR_PROP, tempDir.toString());
        EFormRenderTokenService tokenService = EFormRenderTokenService.getInstance();
        try (EFormRenderTokenService.RenderLease lease = tokenService.lease(888, "999998")) {
            String composed = EFormPdfHtmlPipeline.compose(888, eForm, List.of(), "/carlos", lease.token());

            // Preserves Quirks Mode (no synthetic DOCTYPE)
            assertThat(composed.trim().toLowerCase(java.util.Locale.ROOT)).doesNotStartWith("<!doctype");
            // Rewrites resource attributes & encodes the '+' of a file name to %2B
            assertThat(composed)
                    .contains("/carlos/EFormImageViewForPdfGenerationServlet?imagefile=scan%2B1%20%28copy%29.png")
                    .contains("/carlos/EFormImageViewForPdfGenerationServlet?imagefile=hdr%2Blogo.png")
                    .contains("/carlos/EFormImageViewForPdfGenerationServlet?imagefile=APCache.js")
                    .contains("/carlos/eform/eform-runtime-compat.js")
                    .contains("window.__carlosEformPdfRender=true;")
                    .contains("id=\"carlos-lab-ds-stubbed\"")
                    .contains("name=\"carlosEformRendererApCacheUrl\"")
                    .contains("id=\"otherFaxInput\"")
                    .contains("var keepEncoded = '$%7Boscar_image_path%7D';")
                    .contains("if (ready) ; else init();")
                    .doesNotContain("editControl2.js")
                    .doesNotContain("stamps.js")
                    .doesNotContain("edit-controllers")
                    .doesNotContain("${oscar_signature_code}")
                    .doesNotContain("bootstrap.min.css");

            // Clinical text & input values untouched and never granted
            assertThat(composed).contains("${oscar_image_path}secret.png");

            EFormRenderTokenService.RenderGrant grant = tokenService.peek(lease.token());
            assertThat(grant.allowsAsset("scan+1 (copy).png")).isTrue();
            assertThat(grant.allowsAsset("hdr+logo.png")).isTrue();
            assertThat(grant.allowsAsset("APCache.js")).isTrue();
            assertThat(grant.allowsAsset("clinic_helper.js")).isTrue();
            assertThat(grant.allowsAsset("consult_sig_999998.png")).isTrue();
            assertThat(grant.allowsAsset("secret.png")).isFalse();
            assertThat(grant.allowsAsset("secret2.png")).isFalse();
            assertThat(grant.allowsAsset("secret3.png")).isFalse();

            // A missing template must not turn the submitted HTML into an AP grant.
            assertThat(grant.allowsApKey("clinic_key_1")).isFalse();
            blankTemplate(quirksHtml);
            var authored = compose(quirksHtml, tempDir).grant();
            assertThat(authored.allowsApKey("clinic_key_1")).isTrue();
            assertThat(authored.allowsApKey("clinic_key_2")).isTrue();
            assertThat(authored.allowsApKey("clinic_key_3")).isTrue();
        } finally {
            restoreProperty(EFORM_IMAGES_DIR_PROP, previousDir);
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "<img src=\"${oscar_image_path}Lab+Req.png\">",
            "<img src=\"../eform/displayImage.do?imagefile=Lab+Req.png\">",
            "<div style=\"background:url('${oscar_image_path}Lab+Req.png')\"></div>",
            "<style>body{background:url(${oscar_image_path}Lab+Req.png)}</style>",
            "<script>document.getElementById('bg').src = '${oscar_image_path}Lab+Req.png';</script>"})
    void shouldReadPlusAsSpace_inPictureAddress(String markup, @TempDir Path images) throws IOException {
        Files.write(images.resolve("Lab Req.png"), new byte[] {1});

        Composed form = compose("<!DOCTYPE html><html><body>" + markup + "</body></html>", images);

        assertThat(form.requestedFiles()).containsExactly("Lab Req.png");
        assertThat(form.grant().allowsAsset("Lab Req.png")).isTrue();
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "Lab+Req.png, Lab+Req.png",
            "'Lab+Req.png,Lab Req.png', Lab Req.png"})
    void shouldKeepPlusOfFileName_whenNoFileHasSpaceInstead(
            String filesInFolder, String requested, @TempDir Path images) throws IOException {
        for (String file : filesInFolder.split(",")) {
            Files.write(images.resolve(file), new byte[] {1});
        }

        Composed form = compose("<!DOCTYPE html><html><body><img src=\"${oscar_image_path}Lab+Req.png\"></body></html>",
                images);

        assertThat(form.requestedFiles()).containsExactly(requested);
        assertThat(form.grant().allowsAsset(requested)).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "\"<img src=\\\"@bg.png\\\" alt=\\\"\\\">\"",
            "\"<img src='@\" + n + \"' alt='x'>\"",
            "'<img src=\"@' + names[0] + '\" alt=\"x\">'",
            "'<img src=\"@'+n+'\" alt=\"x\">'",
            "'<img src=\"@'+n+'.png\" alt=\"x\">'",
            "`<img src=\"@${n}\" alt=\"x\">`",
            "`<img src=\"@${names[0]}\" alt=\"x\">`",
            "'<img src=\\\\\\\"@bg.png\\\\\\\" alt=\\\\\\\"\\\\\\\">'",
            "'<img src=@' + n + ' alt=x>'",
            "'@' + n",
            "'@{0}'.replace('{0}', n)"})
    void shouldLeaveProgramText_whenScriptWritesPicture(String picture, @TempDir Path images) throws IOException {
        Files.write(images.resolve("bg.png"), new byte[] {1});

        for (String address : List.of("${oscar_image_path}", "../eform/displayImage.do?imagefile=")) {
            for (String place : List.of("<script>show(%s);</script>", "<style></style><script>x = 1;\nx = %s</script>")) {
                Composed form = compose("<!DOCTYPE html><html><body>"
                        + place.formatted(picture.replace("@", address)) + "</body></html>", images);

                assertThat(form.html()).contains(place.formatted(picture.replace("@", RENDER_ADDRESS)));
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "\"<img src='@\" + n + \"' alt='x'>\"",
            "'<img src=\"@'+names[1]+'\" alt=\"x\">'",
            "`<img src=\"@${n}\" alt=\"x\">`",
            "'<img src=\\\"@' + n + '\\\">'",
            "'@' + n"})
    void shouldAllowPicture_whenScriptAddsItsNameAtRunTime(String picture, @TempDir Path images) throws IOException {
        for (String file : List.of("bg.png", "scan (1).png", "Lab Req.png", "other.png", "consult_sig_123.png")) {
            Files.write(images.resolve(file), new byte[] {1});
        }
        String names = "var n = 'bg.png', names = [\"scan (1).png\", `Lab+Req.png`, 'absent.png', "
                + "'consult_sig_123.png', 'about other.png here'];";

        Composed form = compose("<!DOCTYPE html><html><body><script>" + names + "</script>"
                + "<script>show(" + picture.replace("@", "${oscar_image_path}") + ");</script></body></html>", images);

        assertThat(form.allowedOf("bg.png", "scan (1).png", "Lab Req.png", "other.png", "absent.png",
                "consult_sig_123.png")).containsExactly("bg.png", "scan (1).png", "Lab Req.png");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "<script>var n = 'bg.png'; img.src = '${oscar_image_path}other.png';</script>",
            "<script type=\"application/json\">{\"n\": \"bg.png\"}</script><script>img.src = '${oscar_image_path}' + n;</script>",
            "<input name=\"n\" value=\"bg.png\"><script>img.src = '${oscar_image_path}' + n;</script>",
            "<textarea name=\"n\">'bg.png'</textarea><script>img.src = '${oscar_image_path}' + n;</script>"})
    void shouldNotAllowPicture_whenNoScriptAddsThatName(String markup, @TempDir Path images) throws IOException {
        Files.write(images.resolve("bg.png"), new byte[] {1});

        Composed form = compose("<!DOCTYPE html><html><body>" + markup + "</body></html>", images);

        assertThat(form.grant().allowsAsset("bg.png")).isFalse();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "\"@\"", "'@'", "`@`",
            "\"<img src='@' alt='x'>\"",
            "\"<img src=\\\"@\\\" alt=\\\"\\\">\"",
            "`<img src=\"@\" alt=\"${title}\">`"})
    void shouldEncodeFileName_whenScriptSpellsItOut(String literal, @TempDir Path images) throws IOException {
        Files.write(images.resolve("scan (1).png"), new byte[] {1});
        String authored = literal.replace("@", "../eform/displayImage.do?imagefile=scan (1).png");
        String expected = literal.replace("@", RENDER_ADDRESS + "scan%20%281%29.png");

        Composed script = compose("<!DOCTYPE html><html><body><script>show(" + authored + ");</script></body></html>",
                images);
        Composed handler = compose("<!DOCTYPE html><html><body><a id=\"a\" onclick=\""
                + authored.replace("\"", "&quot;") + "\">FAKE</a></body></html>", images);

        assertThat(script.html()).contains("show(" + expected + ");");
        assertThat(script.grant().allowsAsset("scan (1).png")).isTrue();
        assertThat(Jsoup.parse(handler.html()).getElementById("a").attr("onclick")).isEqualTo(expected);
        assertThat(handler.grant().allowsAsset("scan (1).png")).isTrue();
        assertThat(handler.grant().allowsAsset("scan")).isFalse();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "\"@\"", "`@`",
            "\"<img src=\\\"@\\\" alt=''>\"",
            "`<img src=\"@\" alt='${title}'>`"})
    void shouldAllowPicture_whenItsNameHoldsAnApostrophe(String literal, @TempDir Path images) throws IOException {
        List<String> names = List.of("Dr O'Neil.png", "Doctors' Signatures.png", "FAKE '26 (1).png");
        for (String name : names) {
            Files.write(images.resolve(name), new byte[] {1});
        }

        for (String name : names) {
            // A save in CARLOS writes the space as %20 and leaves the apostrophe.
            for (String address : List.of("${oscar_image_path}" + name,
                    "/carlos/eform/displayImage?imagefile=" + name.replace(" ", "%20"))) {
                String authored = literal.replace("@", address);

                Composed script = compose(
                        "<!DOCTYPE html><html><body><script>show(" + authored + ");</script></body></html>", images);
                Composed handler = compose("<!DOCTYPE html><html><body onload=\"show("
                        + authored.replace("\"", "&quot;") + ")\"></body></html>", images);

                for (Composed form : List.of(script, handler)) {
                    assertThat(form.requestedFiles()).as(address).containsExactly(name);
                    assertThat(form.grant().allowsAsset(name)).as(address).isTrue();
                }
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "\"<img src='\" + \"@bg.png' alt='FAKE'>\"",
            "\"<img src='\" + \"@bg.png'alt='x.png\"",
            "`<img src='${a}@bg.png' alt='x.png' title=\"`"})
    void shouldEndFileNameAtApostrophe_whenNoFileHasTheLongerName(String picture, @TempDir Path images)
            throws IOException {
        Files.write(images.resolve("bg.png"), new byte[] {1});
        String script = "<script>show(" + picture + ");</script>";

        Composed form = compose("<!DOCTYPE html><html><body>" + script.replace("@", "${oscar_image_path}")
                + "</body></html>", images);

        assertThat(form.html()).contains(script.replace("@", RENDER_ADDRESS));
        assertThat(form.grant().allowsAsset("bg.png")).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "<img src=\"@?imagefile=bg.png\">",
            "<img src=\" @?imagefile=bg.png\">",
            "<body background=\"@?imagefile=bg.png\">",
            "<div style=\"background: url(@?imagefile=bg.png)\"></div>",
            "<div style=\"background: url( '@?imagefile=bg.png' )\"></div>",
            "<style>body { background: url(@?imagefile=bg.png); }</style>",
            "<style>body { background: URL(@?imagefile=bg.png); }</style>",
            "<script>img.src = '@?imagefile=bg.png';</script>",
            "<script>img.src = `@?imagefile=bg.png`;</script>",
            "<script>show(\"<img src=\\\"@?imagefile=bg.png\\\">\");</script>",
            "<script>box.style.background = 'url(@?imagefile=bg.png)';</script>",
            "<script>var n = 'bg.png'; img.src = '@?imagefile=' + n;</script>",
            "<img src=\"\" onclick=\"this.src='@?imagefile=bg.png'\">"})
    void shouldLoadPicture_byShortAddress(String markup, @TempDir Path images) throws IOException {
        Files.write(images.resolve("bg.png"), new byte[] {1});

        for (String address : List.of("displayImage", "displayImage.do", "./displayImage", "./displayImage.do")) {
            Composed form = compose("<!DOCTYPE html><html>" + markup.replace("@", address) + "</html>", images);

            assertThat(form.html()).contains(RENDER_ADDRESS).doesNotContain("displayImage");
            assertThat(form.grant().allowsAsset("bg.png")).isTrue();
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "<script>x = displayImage ? imagefile : other;</script>",
            "<script>x=(displayImage?imagefile=1:2);</script>",
            "<script>x = 'mydisplayImage?imagefile=bg.png' + '/other/displayImage?imagefile=bg.png';</script>",
            "<script>x = 'displayImage' + 'displayImage.do?other=1' + 'displayImages?imagefile=bg.png';</script>",
            "<img src=\"other/displayImage?imagefile=bg.png\">",
            "<img src=\"https://example.org/displayImage?imagefile=bg.png\">",
            "<p>displayImage?imagefile=bg.png</p>",
            "<textarea>displayImage?imagefile=bg.png</textarea>",
            "<input value=\"displayImage?imagefile=bg.png\">"})
    void shouldLeaveText_whenShortAddressDoesNotStartThere(String markup, @TempDir Path images) throws IOException {
        Files.write(images.resolve("bg.png"), new byte[] {1});

        Composed form = compose("<!DOCTYPE html><html><body>" + markup + "</body></html>", images);

        assertThat(form.html()).contains(markup).doesNotContain(RENDER_ADDRESS);
        assertThat(form.grant().allowsAsset("bg.png")).isFalse();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"${oscar_image_path}", "$%7Boscar_image_path%7D", "../eform/displayImage.do?imagefile=",
            "/carlos/eform/displayImage?imagefile="})
    void shouldLoadPictureOfRichTextLetter_forEveryAddressTheEditorStores(String address, @TempDir Path images)
            throws IOException {
        Files.write(images.resolve("logo (1).png"), new byte[] {1});

        blankTemplate("<form name='RichTextLetter'><textarea name='Letter'></textarea></form>");
        // The editor escapes its HTML before it is stored.
        Composed letter = compose("<!DOCTYPE html><html><body></body></html>", images, value("Letter",
                "&lt;p&gt;FAKE letter&lt;/p&gt;&lt;img src=&quot;" + address + "logo (1).png&quot;&gt;"));

        assertThat(letter.requestedFiles()).containsExactly("logo (1).png");
        assertThat(letter.html()).contains("FAKE letter").doesNotContain("oscar_image_path");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "<select><option value=\"@\">FAKE Dr A</option></select>",
            "<img src=\"\" data-img=\"@\">",
            "<svg><image xlink:href=\"@\"></image></svg>"})
    void shouldLoadPicture_whoseAddressAScriptOrDrawingUses(String markup, @TempDir Path images) throws IOException {
        Files.write(images.resolve("Dr A (1).png"), new byte[] {1});

        for (String address : List.of(
                "${oscar_image_path}Dr A (1).png",
                "$%7Boscar_image_path%7DDr A (1).png",
                "../eform/displayImage.do?imagefile=Dr A (1).png",
                "/carlos/eform/displayImage?imagefile=Dr%20A%20%281%29.png",
                "displayImage?imagefile=Dr+A+(1).png")) {
            Composed form = compose("<!DOCTYPE html><html><body>" + markup.replace("@", address) + "</body></html>", images);

            assertThat(form.requestedFiles()).as(address).containsExactly("Dr A (1).png");
            assertThat(form.grant().allowsAsset("Dr A (1).png")).as(address).isTrue();
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "<option value=\"${oscar_image_path}bg.png|FAKE Dr A|123\">FAKE Dr A</option>",
            "<option value=\"see ${oscar_image_path}bg.png\">FAKE</option>",
            "<option value=\"/carlos/eform/displayImage?imagefile=\">FAKE</option>",
            "<option>../eform/displayImage.do?imagefile=bg.png</option>",
            "<p data-note=\"${oscar_image_path}bg.png and more\">FAKE</p>",
            "<p title=\"${oscar_image_path}bg.png\">FAKE</p>",
            "<button value=\"${oscar_image_path}bg.png\">FAKE</button>"})
    void shouldLeaveValue_whenItIsNotOnlyAPictureAddress(String markup, @TempDir Path images) throws IOException {
        Files.write(images.resolve("bg.png"), new byte[] {1});

        Composed form = compose("<!DOCTYPE html><html><body>" + markup + "</body></html>", images);

        assertThat(form.html()).contains(markup);
        assertThat(form.grant().allowsAsset("bg.png")).isFalse();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "<input type=\"hidden\" name=\"sig\" value=\"${oscar_image_path}DrA (1).png\">",
            "<input type=\"radio\" name=\"sig\" value=\"../eform/displayImage.do?imagefile=DrA (1).png\">",
            "<input name=\"sig\"><select><option value=\"${oscar_image_path}DrA (1).png\">FAKE Dr A</option></select>",
            "<input name=\"sig\"><script>sig.value = '${oscar_image_path}DrA (1).png';</script>"})
    void shouldLoadPictureOfInputValue_whenBlankTemplateNamesIt(String template, @TempDir Path images) throws IOException {
        Files.write(images.resolve("DrA (1).png"), new byte[] {1});
        blankTemplate("<html><body>" + template + "</body></html>");

        // A save expands the marker, so the stored value is spelled differently from the template.
        Composed form = compose("<!DOCTYPE html><html><body><input name=\"sig\" "
                + "value=\"/carlos/eform/displayImage?imagefile=DrA%20%281%29.png\"></body></html>", images);

        assertThat(form.requestedFiles()).containsExactly("DrA (1).png");
        assertThat(form.grant().allowsAsset("DrA (1).png")).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "${oscar_image_path}secret.png",
            "/carlos/eform/displayImage?imagefile=secret.png",
            "/carlos/EFormImageViewForPdfGenerationServlet?imagefile=secret.png"})
    void shouldNotAllowPictureOfInputValue_whenBlankTemplateLacksIt(String typed, @TempDir Path images)
            throws IOException {
        Files.write(images.resolve("secret.png"), new byte[] {1});
        String input = "<input name=\"note\" value=\"" + typed + "\">";

        for (String template : Arrays.asList(null, "",
                "<input name=\"note\"><p>secret.png " + typed + "</p>",
                "<input name=\"note\" value=\"${oscar_image_path}other.png\">")) {
            blankTemplate(template);

            Composed form = compose("<!DOCTYPE html><html><body>" + input + "</body></html>", images);

            assertThat(form.html()).contains(input);
            assertThat(form.grant().allowsAsset("secret.png")).isFalse();
        }
    }

    @Test
    void shouldOnlyAllowSignersStamp_whenAListHoldsStampAddresses(@TempDir Path images) throws IOException {
        // 999998 is the provider of the composed form.
        for (String stamp : List.of("consult_sig_999998.png", "consult_sig_111.png")) {
            Files.write(images.resolve(stamp), new byte[] {1});
        }

        Composed form = compose("<!DOCTYPE html><html><body><select>"
                + "<option value=\"${oscar_image_path}consult_sig_111.png\">FAKE Dr A</option></select>"
                + "<script>sig.src = '${oscar_image_path}consult_sig_' + id + '.png';</script></body></html>", images);

        assertThat(form.allowedOf("consult_sig_999998.png", "consult_sig_111.png"))
                .containsExactly("consult_sig_999998.png");
        assertThat(form.html()).doesNotContain("carlos-provider-stamp-missing");
    }

    @Test
    void shouldReportMissingStamp_whenAListContainsOnlyOtherProviders(@TempDir Path images) throws IOException {
        Files.write(images.resolve("consult_sig_111.png"), new byte[] {1});

        Composed form = compose("<!DOCTYPE html><html><body><select>"
                + "<option value=\"${oscar_image_path}consult_sig_111.png\">FAKE Dr A</option></select>"
                + "</body></html>", images);

        assertThat(form.grant().allowsAsset("consult_sig_111.png")).isFalse();
        assertThat(form.html()).contains("carlos-provider-stamp-missing");
    }

    @Test
    void shouldRenderLegacyLayoutFromTemplate_withoutPersistingIt(@TempDir Path images) {
        String template = "<html><head><style>input{width:80;line-height:1.2}</style>"
                + "<link rel='stylesheet' href='${oscar_image_path}form.css'></head>"
                + "<body><input value='FAKE left:300' name='note' style='left:300;top:0'></body></html>";
        blankTemplate(template);
        EForm form = new EForm();
        form.setFid("12");
        form.setDemographicNo("101");
        form.setFormHtml(template);
        form.setValues(new ArrayList<>(List.of("note")), new ArrayList<>(List.of("FAKE left:300")));
        String saved = EFormUtil.toEFormData(form).getFormData();
        assertThat(saved).startsWithIgnoringCase("<!doctype html>").contains("left:300;", "width:80;")
                .doesNotContain("carlos-quirks", "300px", "80px");
        form.setImagePath("/carlos");
        String beforeDisplay = form.getFormHtml();
        String screen = form.renderForDisplay();
        assertThat(form.getFormHtml()).isEqualTo(beforeDisplay);
        assertThat(screen).contains("displayImage?imagefile=form.css&amp;carlosQuirks=1");
        for (String output : List.of(screen, compose(saved, images).html(), compose(template, images).html())) {
            assertThat(output).startsWithIgnoringCase("<!doctype html>")
                    .containsOnlyOnce("@layer carlos-quirks")
                    .contains("left:300px;top:0", "input{width:80px;line-height:1.2}", "FAKE left:300",
                            "form.css&amp;carlosQuirks=1");
        }
    }

    @Test
    void shouldLeaveDeclaredTemplateAlone_andReadItOnce(@TempDir Path images) {
        String html = "<!DOCTYPE html><input style='left:31' name='note' value='FAKE note'>";
        blankTemplate(html);
        assertThat(compose(html, images).html()).contains("left:31").doesNotContain("31px", "carlos-quirks");
        verify(eFormDao).findById(12);
    }

    @Test
    void shouldKeepOntarioLabDoctype_andSupplyHtml5OnlyWhenMissing() {
        assertThat(ConvertToEdoc.parseDocument("<html></html>").outerHtml()).startsWithIgnoringCase("<!doctype html>");
        assertThat(ConvertToEdoc.parseDocument(" \n<!DOCTYPE><html></html>").documentType().name()).isEmpty();
        assertThat(EFormLegacyLayout.needsLayer(" \n<!DOCTYPE><html></html>")).isFalse();
        assertThat(EFormLegacyLayout.needsLayer("<!-- note --><!DOCTYPE html>")).isTrue();
    }

    @Test
    void shouldLoadBothScripts_whenSpaceAndLiteralPlusFilesExist(@TempDir Path images) throws IOException {
        Files.write(images.resolve("a b.js"), new byte[] {1});
        Files.write(images.resolve("a+b.js"), new byte[] {1});
        String stored = """
                <html><head>
                <script src="/carlos/eform/displayImage?imagefile=a+b.js"></script>
                <script src="/carlos/eform/displayImage?imagefile=a%2Bb.js"></script>
                <script src="/carlos/eform/displayImage?imagefile=a%20b.js"></script>
                </head><body></body></html>
                """;

        Composed form = compose(stored, images);

        assertThat(form.requestedFiles()).containsExactly("a b.js", "a+b.js");
    }

    @Test
    @DisplayName("should grant and load the first copy of a script saved twice on the viewer route")
    void shouldLoadScriptOnce_whenSavedRoutesRepeat(@TempDir Path images) throws IOException {
        Files.write(images.resolve("dates.js"), new byte[] {1});
        String stored = """
                <html><head>
                <script id="first" src="/carlos/eform/displayImage?imagefile=dates.js"></script>
                <script id="second" src="/carlos/eform/displayImage?imagefile=dates.js"></script>
                </head><body></body></html>
                """;

        Composed form = compose(stored, images);

        assertThat(form.requestedFiles()).containsExactly("dates.js");
        assertThat(form.html()).contains("id=\"first\"").doesNotContain("id=\"second\"");
        assertThat(form.grant().allowsAsset("dates.js")).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "<script src=\"$%7Boscar_image_path%7Ddates.js\"></script><script src=\"dates.js\"></script>",
            "<script src=\"dates.js\"></script><script src=\"$%7Boscar_image_path%7Ddates.js\"></script>",
            "<script src=\"$%7Boscar_image_path%7D/dates.js#v2\"></script><script src=\"dates.js\"></script>",
            // A copy saved in CARLOS: the save has already replaced the bare name.
            "<script src=\"$%7Boscar_image_path%7Ddates.js\"></script>"
                    + "<script src=\"/carlos/eform/displayImage?imagefile=dates.js\"></script>",
            "<script src=\"$%7Boscar_image_path%7Ddates.js\"></script>"
                    + "<script src=\"${oscar_image_path}dates.js\"></script><script src=\"dates.js\"></script>",
            "<script src=\"$%7Boscar_image_path%7Ddates.js\"></script>"
                    + "<script src=\"displayImage?imagefile=dates.js\"></script>",
            "<script src=\"./displayImage.do?imagefile=dates.js\"></script>"
                    + "<script src=\"$%7Boscar_image_path%7Ddates.js\"></script>"})
    void shouldRunScriptOnce_whenEncodedMarkerNamesItToo(String scripts, @TempDir Path images) throws IOException {
        Files.write(images.resolve("dates.js"), new byte[] {1});

        Composed form = compose("<!DOCTYPE html><html><head>" + scripts + "</head><body></body></html>", images);

        assertThat(form.requestedFiles()).containsExactly("dates.js");
        assertThat(form.html()).doesNotContain("$%7Boscar_image_path%7D");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "<script src=\"$%7Boscar_image_path%7Ddates.js\"></script>",
            "<script src=\"$%7Boscar_image_path%7Ddates.js\"></script><script src=\"other.js\"></script>",
            "<script src=\"$%7Boscar_image_path%7Ddates.js\"></script>"
                    + "<script type=\"text/template\" src=\"${oscar_image_path}dates.js\"></script>"})
    void shouldLoadScriptByEncodedMarker_whenNothingElseLoadsIt(String scripts, @TempDir Path images)
            throws IOException {
        Files.write(images.resolve("dates.js"), new byte[] {1});

        Composed form = compose("<!DOCTYPE html><html><head>" + scripts + "</head><body></body></html>", images);

        assertThat(form.html()).contains("<script src=\"" + RENDER_ADDRESS + "dates.js\"></script>");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "faxControlTotals.js", "printController.js", "editControls.js", "editControl3.js",
            "imageControlHelper.js", "signatureControlled.js", "eform_floating_toolbar_extra.js"})
    void shouldKeepClinicScript_whenItsNameBeginsLikeLibraryScript(String script, @TempDir Path images)
            throws IOException {
        Files.write(images.resolve(script), new byte[] {1});

        Composed form = compose("<!DOCTYPE html><html><head><script src=\"${oscar_image_path}" + script
                + "\"></script></head><body></body></html>", images);

        assertThat(form.html()).contains("?imagefile=" + script + "\"></script>");
        assertThat(form.grant().allowsAsset(script)).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "${oscar_javascript_path}eforms/faxControl.js",
            "${oscar_image_path}faxControl.js",
            "../library/eforms/printControl.js?v=3",
            "../share/javascript/eforms/imageControl.js",
            "${oscar_javascript_path}eforms/signatureControl.jsp",
            "../library/eforms/signatureControl",
            "../library/eforms/editControl.js",
            "${oscar_javascript_path}eforms/editControl2.js",
            "../eform/eformFloatingToolbar/eform_floating_toolbar.js"})
    void shouldRemoveLibraryScript_whateverAddressItHas(String address, @TempDir Path images) {
        Composed form = compose("<!DOCTYPE html><html><head><script src=\"" + address
                + "\"></script></head><body></body></html>", images);

        assertThat(form.html())
                .doesNotContainPattern("<script[^>]*(?i:control|eform_floating_toolbar)[^>]*></script>");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "${oscar_image_path}drstamps.js",
            "${oscar_image_path}totals.js&v=stamps.js",
            "../eform/displayImage.do?imagefile=my-stamps.js",
            "../share/javascript/totals.js?v=stamps.js"})
    void shouldKeepScript_whenOnlyItsAddressMentionsStampsFile(String address, @TempDir Path images)
            throws IOException {
        for (String script : List.of("drstamps.js", "totals.js", "my-stamps.js")) {
            Files.write(images.resolve(script), new byte[] {1});
        }

        Composed form = compose("<!DOCTYPE html><html><head><script id=\"own\" src=\"" + address
                + "\"></script></head><body></body></html>", images);

        assertThat(form.html()).contains("<script id=\"own\"");
    }

    @ParameterizedTest(name = "{0}, file present: {1}")
    @CsvSource({
            "${oscar_image_path}stamps.js, false",
            "../eform/displayImage.do?imagefile=stamps.js, false",
            "stamps.js, false",
            "${oscar_image_path}stamps.js, true",
            "stamps.js, true"})
    void shouldKeepStampsScript_onlyWhenItsFileIsThere(String address, boolean present, @TempDir Path images)
            throws IOException {
        if (present) {
            Files.write(images.resolve("stamps.js"), new byte[] {1});
        }

        Composed form = compose("<!DOCTYPE html><html><head><script id=\"stamps\" src=\"" + address
                + "\"></script></head><body></body></html>", images);

        assertThat(form.html().contains("<script id=\"stamps\"")).isEqualTo(present);
    }

    @ParameterizedTest(name = "{index}")
    @ValueSource(strings = {
            "<!-- FAKE author note -->\n<!DOCTYPE html>",
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<!DOCTYPE html>",
            "\uFEFF<!DOCTYPE html>",
            "\uFEFF<?xml version=\"1.0\"?>\n<!-- one --> <!-- two -->\n<!doctype html>"})
    void shouldKeepStandardsMode_whenOnlyCommentsPrecedeDoctype(String start, @TempDir Path images) {
        Composed form = compose(start + "<html><body>FAKE form</body></html>", images);

        assertThat(form.html()).startsWithIgnoringCase("<!doctype html>");
    }

    @ParameterizedTest(name = "{index}")
    @ValueSource(strings = {
            "<html><body>FAKE form</body></html>",
            "<!-- <!DOCTYPE html> --><html><body>FAKE form</body></html>",
            "<!-- FAKE author note --><html><body>FAKE form</body></html>",
            "<html><!DOCTYPE html><body>FAKE form</body></html>",
            "FAKE heading <!DOCTYPE html><html><body>FAKE form</body></html>"})
    void shouldKeepQuirksMode_whenBrowserFindsNoDoctype(String storedHtml, @TempDir Path images) {
        Composed form = compose(storedHtml, images);

        assertThat(form.html().replaceAll("<!--.*?-->", "")).doesNotContainIgnoringCase("<!doctype");
    }

    @Test
    void shouldRemoveStampSignatureAndEmitMissingMarker_whenProviderStampAbsent(@TempDir Path tempDir) {
        String html = "<!DOCTYPE html><html><body>"
                + "<img id=\"StampSignature\" src=\"\"/>"
                + "<script>var s = '${oscar_image_path}consult_sig_' + id;</script>"
                + "</body></html>";
        EForm eForm = new EForm();
        eForm.setFormHtml(html);
        eForm.setProviderNo("555555");

        String previousDir = CarlosProperties.getInstance().getProperty(EFORM_IMAGES_DIR_PROP);
        CarlosProperties.getInstance().setProperty(EFORM_IMAGES_DIR_PROP, tempDir.toString());
        try {
            String composed = EFormPdfHtmlPipeline.compose(889, eForm, List.of(), "", null);
            assertThat(composed.toLowerCase(java.util.Locale.ROOT)).startsWith("<!doctype html>");
            assertThat(composed)
                    .doesNotContain("id=\"StampSignature\"")
                    .contains("id=\"carlos-provider-stamp-missing\"");
        } finally {
            restoreProperty(EFORM_IMAGES_DIR_PROP, previousDir);
        }
    }

    @Test
    void shouldRespectDisabledSavedViewProfileProperty_whenConfiguredFalse() {
        String prev = CarlosProperties.getInstance().getProperty(SAVED_VIEW_PROFILE_PROP);
        CarlosProperties.getInstance().setProperty(SAVED_VIEW_PROFILE_PROP, "false");
        try {
            EForm eForm = new EForm();
            eForm.setFormHtml("<html><body><p>Minimal</p></body></html>");
            String composed = EFormPdfHtmlPipeline.compose(890, eForm, List.of(), "", null);
            assertThat(composed)
                    .doesNotContain("jquery-3.7.1.min.js")
                    .doesNotContain("carlosEformRendererApCacheUrl")
                    .contains("window.__carlosEformPdfRender=true;")
                    .contains("/eform/eform-runtime-compat.js");
        } finally {
            restoreProperty(SAVED_VIEW_PROFILE_PROP, prev);
        }
    }

    @Test
    void shouldExtractApCacheKeysInLinearTime_forLookupCallsAndValuesArrays() {
        String source = "cache.lookup('patient_name'); "
                + "cache.lookup(\"hin_number\", callback); "
                + "var opts = { values: ['clinic_name', \"doctor_ohip\"] }; "
                + "cache.lookup('mismatched\"); "
                + "values: [" + "'a'".repeat(1000);

        Set<String> keys = EFormRenderPdfHtmlComposer.referencedApCacheKeys(source);
        assertThat(keys).contains("patient_name", "hin_number", "clinic_name", "doctor_ohip");
        assertThat(keys).doesNotContain("mismatched");
    }

    /** A composed page and the files that the render browser may load for it. */
    private record Composed(String html, EFormRenderTokenService.RenderGrant grant) {

        private static final Pattern PICTURE_ADDRESS =
                Pattern.compile("/carlos/EFormImageViewForPdfGenerationServlet\\?imagefile=([^\"'`\\\\)<>&#\\s]*)");

        /** Those of the given files that the render browser may load. */
        List<String> allowedOf(String... files) {
            return Arrays.stream(files).filter(grant::allowsAsset).toList();
        }

        /** The file names the image servlet reads from the picture addresses of the page, in page order. */
        List<String> requestedFiles() {
            return PICTURE_ADDRESS.matcher(html).results()
                    .map(address -> URLDecoder.decode(address.group(1), StandardCharsets.UTF_8))
                    .toList();
        }
    }

    /** Sets the clinic's blank template of the form that {@link #compose} uses; null for a template that is gone. */
    private void blankTemplate(String html) {
        io.github.carlos_emr.carlos.commn.model.EForm template = null;
        if (html != null) {
            template = new io.github.carlos_emr.carlos.commn.model.EForm();
            template.setFormHtml(html);
        }
        when(eFormDao.findById(12)).thenReturn(template);
    }

    @Test
    void shouldUseFiledScriptsOnly_whenCatalogTemplateChanges() {
        String saved = "<form><textarea>ap.lookup('text_key')</textarea>"
                + "<input value=\"ap.lookup('value_key')\"><script>ap.lookup('filed_key')</script></form>";
        String declarations = EFormPdfHtmlPipeline.filedScriptDeclarations(saved);
        assertThat(EFormPdfRenderGrantScanner.referencedApCacheKeys(declarations)).containsExactly("filed_key");
        assertThat(EFormPdfHtmlPipeline.isLetterTemplate(saved)).isFalse();
    }

    @Test
    void shouldRenderFiledLetterWithOnlyServerScripts_whenTemplateIsRetired() {
        blankTemplate(null);
        EForm form = new EForm() {
            @Override public String getFdid() { return "891"; }
        };
        form.setFid("12");
        form.setProviderNo("999998");
        form.setFormHtml("<form name='RichTextLetter'><textarea name='Letter'></textarea></form>");
        var service = EFormRenderTokenService.getInstance();
        try (var lease = service.lease(891, "999998")) {
            var letter = value("Letter", "<p>Filed letter</p><script>shouldNeverRun()</script>");
            String html = EFormPdfHtmlPipeline.compose(891, form, List.of(letter), "/carlos", lease.token());
            String nonce = service.peek(lease.token()).letterNonce();
            assertThat(nonce).isNotBlank();
            assertThat(html).contains("Filed letter", "nonce=\"" + nonce + "\"")
                    .doesNotContain("shouldNeverRun", "RichTextLetter");
        }
    }

    /** Composes a stored form as the PDF renderer does, with {@code images} as the eForm image folder. */
    private static Composed compose(String storedHtml, Path images, EFormValue... values) {
        EForm eForm = new EForm();
        eForm.setFormHtml(storedHtml);
        eForm.setFid("12");
        eForm.setProviderNo("999998");
        String previousDir = CarlosProperties.getInstance().getProperty(EFORM_IMAGES_DIR_PROP);
        CarlosProperties.getInstance().setProperty(EFORM_IMAGES_DIR_PROP, images.toString());
        EFormRenderTokenService tokenService = EFormRenderTokenService.getInstance();
        try (EFormRenderTokenService.RenderLease lease = tokenService.lease(891, "999998")) {
            String html = EFormPdfHtmlPipeline.compose(891, eForm, List.of(values), "/carlos", lease.token());
            return new Composed(html, tokenService.peek(lease.token()));
        } finally {
            restoreProperty(EFORM_IMAGES_DIR_PROP, previousDir);
        }
    }

    private static EFormValue storedSignature() {
        return value("signatureValue", "/imageRenderingServlet?source=signature_stored&digitalSignatureId=77");
    }

    /** The width and height of a style, without its position. */
    private static String sizeDeclarations(String style) {
        return Arrays.stream(style.split(";"))
                .filter(declaration -> declaration.startsWith("width:") || declaration.startsWith("height:"))
                .map(declaration -> declaration + ";")
                .collect(Collectors.joining());
    }

    private static Stream<Arguments> signaturePositionCases(String kind) throws IOException {
        JsonNode cases = new ObjectMapper().readTree(Files.readString(
                Path.of("scripts", "fixtures", "eform", "signature-position-cases.json"),
                StandardCharsets.UTF_8)).get(kind);
        assertThat(cases).isNotEmpty();
        return StreamSupport.stream(cases.spliterator(), false)
                .map(testCase -> Arguments.of(testCase.get("name").asText(), testCase));
    }

    private static Map<String, String> declarations(String style) {
        Map<String, String> declarations = new LinkedHashMap<>();
        for (String declaration : style.split(";")) {
            if (!declaration.isBlank()) {
                declarations.put(declaration.substring(0, declaration.indexOf(':')).trim(),
                        declaration.substring(declaration.indexOf(':') + 1).trim());
            }
        }
        return declarations;
    }

    private static Map<String, String> declarations(JsonNode expected) {
        Map<String, String> declarations = new LinkedHashMap<>();
        expected.properties().forEach(entry -> declarations.put(entry.getKey(), entry.getValue().asText()));
        return declarations;
    }

    private static EFormValue value(String name, String val) {
        EFormValue v = new EFormValue();
        v.setVarName(name);
        v.setVarValue(val);
        return v;
    }

    private static void restoreProperty(String key, String previousValue) {
        if (previousValue == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previousValue);
        }
    }
}
