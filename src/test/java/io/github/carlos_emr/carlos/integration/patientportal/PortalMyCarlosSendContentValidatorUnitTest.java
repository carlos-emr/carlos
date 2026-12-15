/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionJavaScript;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Types by content and active content, for files patients send through myCarlos (issue #282). */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosSendContentValidatorUnitTest {
    private static final Set<String> PHOTO_CLINIC = Set.of("application/pdf", "image/jpeg", "image/png", "image/heic");
    private static final Set<String> VIDEO_CLINIC = Set.of("application/pdf", "image/jpeg", "image/png", "image/heic",
            "video/mp4", "video/quicktime", "video/webm");

    @TempDir
    Path dir;

    /** A PDF from numbered object bodies (object n is entry n-1), with a correct cross-reference table. */
    private static byte[] pdf(String trailerExtra, String... objects) {
        StringBuilder out = new StringBuilder("%PDF-1.7\n%âãÏÓ\n");
        List<Integer> offsets = new ArrayList<>();
        for (int i = 0; i < objects.length; i++) {
            offsets.add(out.toString().getBytes(StandardCharsets.ISO_8859_1).length);
            out.append(i + 1).append(" 0 obj\n").append(objects[i]).append("\nendobj\n");
        }
        int xref = out.toString().getBytes(StandardCharsets.ISO_8859_1).length;
        out.append("xref\n0 ").append(objects.length + 1).append("\n0000000000 65535 f \n");
        for (int offset : offsets) {
            out.append(String.format("%010d 00000 n \n", offset));
        }
        out.append("trailer\n<< /Size ").append(objects.length + 1).append(" /Root 1 0 R ").append(trailerExtra)
                .append(" >>\nstartxref\n").append(xref).append("\n%%EOF\n");
        return out.toString().getBytes(StandardCharsets.ISO_8859_1);
    }

    private static final String PAGES = "<< /Type /Pages /Kids [3 0 R] /Count 1 >>";
    private static final String PAGE = "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] >>";

    private static byte[] plainPdf() {
        return pdf("", "<< /Type /Catalog /Pages 2 0 R >>", PAGES, PAGE);
    }

    private Optional<String> check(byte[] bytes, String declared, Set<String> allowed) throws IOException {
        Path file = Files.write(dir.resolve("q-" + System.nanoTime()), bytes);
        return PortalMyCarlosSendContentValidator.check(file.toFile(), declared, allowed);
    }

    @Test
    @DisplayName("should pass a plain one-page PDF declared as a PDF")
    void shouldPass_forAPlainPdf() throws IOException {
        assertThat(check(plainPdf(), "application/pdf", PHOTO_CLINIC)).isEmpty();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource(delimiter = '|', value = {
        // An action in the catalogue, run when the document opens.
        "open-javascript|<< /Type /Catalog /Pages 2 0 R /OpenAction << /S /JavaScript /JS (app.alert\\(1\\)) >> >>|" + PAGE,
        "open-launch|<< /Type /Catalog /Pages 2 0 R /OpenAction << /S /Launch /F (calc.exe) >> >>|" + PAGE,
        "open-submit|<< /Type /Catalog /Pages 2 0 R /OpenAction << /S /SubmitForm /F (https://example.invalid/) >> >>|" + PAGE,
        "open-import|<< /Type /Catalog /Pages 2 0 R /OpenAction << /S /ImportData /F (x.fdf) >> >>|" + PAGE,
        // A page's additional action, nested two dictionaries down.
        "page-aa|<< /Type /Catalog /Pages 2 0 R >>|<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /AA << /O << /S /Launch /F (x) >> >> >>",
        // Inside an array (an annotation list).
        "annot-array|<< /Type /Catalog /Pages 2 0 R >>|<< /Type /Page /Parent 2 0 R /Annots [ << /Subtype /Link /A << /S /JavaScript /JS (x) >> >> ] >>",
        // Names tree with document JavaScript, and embedded files.
        "names-js|<< /Type /Catalog /Pages 2 0 R /Names << /JavaScript << /Names [] >> >> >>|" + PAGE,
        "names-embedded|<< /Type /Catalog /Pages 2 0 R /Names << /EmbeddedFiles << /Names [] >> >> >>|" + PAGE,
        "acroform-xfa|<< /Type /Catalog /Pages 2 0 R /AcroForm << /Fields [] /XFA (x) >> >>|" + PAGE,
        "file-attachment|<< /Type /Catalog /Pages 2 0 R >>|<< /Type /Page /Parent 2 0 R /Annots [ << /Subtype /FileAttachment >> ] >>",
    })
    @DisplayName("should refuse a PDF with script, launch, submission, import or embedded content")
    void shouldRefuseActiveContent_forEachKind(String name, String catalog, String page) throws IOException {
        byte[] bytes = pdf("", catalog, PAGES, page);

        assertThat(check(bytes, "application/pdf", PHOTO_CLINIC)).contains(PortalMyCarlosSendContentValidator.ACTIVE_CONTENT);
    }

    @Test
    @DisplayName("should refuse script in an object no page refers to")
    void shouldRefuseActiveContent_inAnUnreferencedObject() throws IOException {
        byte[] bytes = pdf("", "<< /Type /Catalog /Pages 2 0 R >>", PAGES, PAGE, "<< /S /JavaScript /JS (x) >>");

        assertThat(check(bytes, "application/pdf", PHOTO_CLINIC)).contains(PortalMyCarlosSendContentValidator.ACTIVE_CONTENT);
    }

    @Test
    @DisplayName("should pass a link that only goes to another page or a web address")
    void shouldPass_forPlainLinks() throws IOException {
        byte[] bytes = pdf("", "<< /Type /Catalog /Pages 2 0 R /OpenAction [3 0 R /Fit] >>", PAGES,
                "<< /Type /Page /Parent 2 0 R /Annots [ << /Subtype /Link /A << /S /URI /URI (https://example.invalid/) >> >> ] >>");

        assertThat(check(bytes, "application/pdf", PHOTO_CLINIC)).isEmpty();
    }

    private static byte[] encryptedPdf(String userPassword, boolean withScript) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage());
            if (withScript) {
                document.getDocumentCatalog().setOpenAction(new PDActionJavaScript("app.alert(1)"));
            }
            AccessPermission noPrinting = new AccessPermission();
            noPrinting.setCanPrint(false);
            StandardProtectionPolicy policy = new StandardProtectionPolicy("FAKE-owner", userPassword, noPrinting);
            policy.setEncryptionKeyLength(128);
            document.protect(policy);
            document.save(out);
        }
        return out.toByteArray();
    }

    @Test
    @DisplayName("should refuse a PDF it cannot open without a password")
    void shouldRefuse_forAPasswordProtectedPdf() throws IOException {
        assertThat(check(encryptedPdf("FAKE-user", false), "application/pdf", PHOTO_CLINIC))
                .contains(PortalMyCarlosSendContentValidator.TYPE_NOT_ALLOWED);
    }

    @Test
    @DisplayName("should check a PDF with only an owner password like any other")
    void shouldCheckAsUsual_forAnOwnerPasswordOnlyPdf() throws IOException {
        assertThat(check(encryptedPdf("", false), "application/pdf", PHOTO_CLINIC)).isEmpty();
        assertThat(check(encryptedPdf("", true), "application/pdf", PHOTO_CLINIC))
                .contains(PortalMyCarlosSendContentValidator.ACTIVE_CONTENT);
    }

    @Test
    @DisplayName("should refuse a file that starts like a PDF but is not one")
    void shouldRefuse_forABrokenPdf() throws IOException {
        assertThat(check("%PDF-1.7\nnot really\n".getBytes(StandardCharsets.US_ASCII), "application/pdf", PHOTO_CLINIC))
                .contains(PortalMyCarlosSendContentValidator.TYPE_NOT_ALLOWED);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource(delimiter = '|', value = {
        "jpeg|ffd8ffe000104a464946|image/jpeg",
        "png|89504e470d0a1a0a0000000d49484452|image/png",
        "heic|0000001866747970686569630000000068656963|image/heic",
        "heif-mif1|00000018667479706d6966310000000068656963|image/heic",
        "mp4|00000018667479706d703432000000006d703432|video/mp4",
        "quicktime|0000001466747970717420200000000071742020|video/quicktime",
        "webm|1a45dfa39f4286810142f7810142f2810442f381084282847765626d|video/webm",
    })
    @DisplayName("should know each allowed type by its first bytes")
    void shouldSniffEachType_byItsFirstBytes(String name, String hex, String type) {
        assertThat(PortalMyCarlosSendContentValidator.sniff(java.util.HexFormat.of().parseHex(hex))).contains(type);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource(delimiter = '|', value = {
        "exe|4d5a90000300000004000000",
        "elf|7f454c46020101",
        "zip-or-docx|504b030414000600",
        "gif|47494638396101000100",
        "avif|00000020667479706176696600000000",
        "matroska|1a45dfa3a34286810142f7810142f2810442f3810842828a6d6174726f736b61",
        "html|3c21444f43545950452068746d6c3e",
        "pdf-late|0a2550444600",
        "empty|''",
    })
    @DisplayName("should know no type for executables, archives and anything else")
    void shouldSniffNothing_forOtherFiles(String name, String hex) {
        byte[] bytes = hex.isEmpty() || "''".equals(hex) ? new byte[0] : java.util.HexFormat.of().parseHex(hex);

        assertThat(PortalMyCarlosSendContentValidator.sniff(bytes)).isEmpty();
    }

    @Test
    @DisplayName("should refuse a file whose bytes are not the type the sender declared")
    void shouldRefuse_whenTheContentIsNotTheDeclaredType() throws IOException {
        byte[] png = java.util.HexFormat.of().parseHex("89504e470d0a1a0a0000000d49484452");

        assertThat(check(png, "image/jpeg", PHOTO_CLINIC)).contains(PortalMyCarlosSendContentValidator.TYPE_NOT_ALLOWED);
        assertThat(check(plainPdf(), "image/png", PHOTO_CLINIC)).contains(PortalMyCarlosSendContentValidator.TYPE_NOT_ALLOWED);
        assertThat(check(png, "image/png", PHOTO_CLINIC)).isEmpty();
    }

    @Test
    @DisplayName("should refuse a video at a clinic that does not take video")
    void shouldRefuse_whenTheClinicDoesNotAllowTheType() throws IOException {
        byte[] mp4 = java.util.HexFormat.of().parseHex("00000018667479706d703432000000006d703432");

        assertThat(check(mp4, "video/mp4", PHOTO_CLINIC)).contains(PortalMyCarlosSendContentValidator.TYPE_NOT_ALLOWED);
        assertThat(check(mp4, "video/mp4", VIDEO_CLINIC)).isEmpty();
    }

    @Test
    @DisplayName("should refuse a Windows program however it is declared")
    void shouldRefuse_forAnExecutable() throws IOException {
        byte[] exe = java.util.HexFormat.of().parseHex("4d5a90000300000004000000");

        for (String declared : VIDEO_CLINIC) {
            assertThat(check(exe, declared, VIDEO_CLINIC)).as(declared)
                    .contains(PortalMyCarlosSendContentValidator.TYPE_NOT_ALLOWED);
        }
    }
}
