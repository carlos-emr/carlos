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
package io.github.carlos_emr.carlos.report.letter;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.carlos_emr.carlos.documentManager.htmlpdf.TestImages;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.TestPdfs;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfTestServices;
import io.github.carlos_emr.carlos.report.letter.PatientLetterRenderException.Reason;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * End-to-end rendering tests through the real {@link HtmlPdfTestServices#newService()} pipeline
 * covering bundled fonts, literal patient values, Unicode text, embedded images, file disclosure,
 * SSRF isolation, page limits, and template previews.
 *
 * @since 2026-12-04
 */
@DisplayName("PatientLetterPdfService real renderer")
@Tag("unit")
@Tag("htmlpdf")
@Tag("report")
class PatientLetterPdfServiceRenderUnitTest {

    private static final Set<String> KNOWN_TOKENS = Set.of(
            "clinic_name",
            "clinic_addressLineFull",
            "clinic_phone",
            "today",
            "first_last_name",
            "addressline",
            "patient_nameF",
            "next_appt_date",
            "doctor"
    );

    private static final Set<String> BUNDLED_FACES = Set.of(
            "DejaVuSans", "DejaVuSans-Bold", "WenQuanYiMicroHei", "Symbola");

    private final PatientLetterTemplateParser parser = new PatientLetterTemplateParser(KNOWN_TOKENS);
    private final PatientLetterHtmlComposer composer = new PatientLetterHtmlComposer();
    private final PatientLetterPdfService service = new PatientLetterPdfService(HtmlPdfTestServices.newService());

    private PatientLetterTemplateDto parseResource(String resourcePath) throws Exception {
        try (var stream = getClass().getResourceAsStream(resourcePath)) {
            assertThat(stream).as("resource %s", resourcePath).isNotNull();
            return parser.parse(stream.readAllBytes());
        }
    }

    @Test
    void shouldPrintStarterLetter_withBundledFonts() throws Exception {
        PatientLetterTemplateDto dto = parseResource("/patient-letter-templates/starter-letter.html");
        String html = composer.compose(dto, Map.of(
                "clinic_name", "FAKE-Clinic",
                "clinic_addressLineFull", "100 FAKE Ave",
                "clinic_phone", "555-0100",
                "today", "2026-12-04",
                "first_last_name", "FAKE-Jane Doe",
                "addressline", "1 FAKE St\nFAKE City",
                "patient_nameF", "FAKE-Jane",
                "next_appt_date", "2027-01-15",
                "doctor", "Dr. FAKE-Physician"
        ));

        byte[] pdf = service.render(html);

        List<String> pages = TestPdfs.pageTexts(pdf);
        assertThat(pages).hasSize(1);
        assertThat(pages.get(0)).contains("Dear FAKE-Jane,");
        List<float[]> sizes = TestPdfs.pageSizes(pdf);
        assertThat(sizes).hasSize(1);
        assertThat(sizes.get(0)[0]).isEqualTo(612f);
        assertThat(sizes.get(0)[1]).isEqualTo(792f);
        Set<String> fonts = TestPdfs.fonts(pdf);
        assertThat(fonts).isNotEmpty();
        assertThat(BUNDLED_FACES).containsAll(fonts);
        assertThat(fonts).allMatch(name -> !name.contains("not embedded"));
    }

    @Test
    void shouldPrintValueLiterally_throughTheRealRenderer() throws Exception {
        PatientLetterTemplateDto dto = parseResource("/patient-letter-templates/starter-letter.html");
        String hostile = "<img src=x onerror=1></td></tr>${today} &amp; data-carlos-if";
        String html = composer.compose(dto, Map.of("patient_nameF", hostile, "today", "2026-12-04"));

        byte[] pdf = service.render(html);

        assertThat(TestPdfs.imageDraws(pdf)).isZero();
        String normalized = String.join(" ", TestPdfs.pageTexts(pdf)).replaceAll("\\s+", " ");
        assertThat(normalized).contains("Dear " + hostile + ",");
    }

    @Test
    void shouldEmbedBundledFonts_forNonAsciiText() throws Exception {
        byte[] raw = ("<!DOCTYPE html><html><body><p>Ch\u00e8re ${patient_nameF}</p></body></html>")
                .getBytes(StandardCharsets.UTF_8);
        PatientLetterTemplateDto dto = parser.parse(raw);
        String html = composer.compose(dto, Map.of("patient_nameF", "Nguy\u1ec5n"));

        byte[] pdf = service.render(html);

        String normalized = String.join(" ", TestPdfs.pageTexts(pdf)).replaceAll("\\s+", " ");
        assertThat(normalized).contains("Ch\u00e8re Nguy\u1ec5n");
        Set<String> fonts = TestPdfs.fonts(pdf);
        assertThat(BUNDLED_FACES).containsAll(fonts);
    }

    @Test
    void shouldPrintEmbeddedLogo_forStyledLetter() throws Exception {
        PatientLetterTemplateDto dto = parseResource("/patient-letter-templates/accepted/styled-letter.html");
        String html = composer.compose(dto, Map.of());

        byte[] pdf = service.render(html);

        assertThat(TestPdfs.imageDraws(pdf)).isEqualTo(1);
    }

    @Test
    void shouldReadNoLocalFile_whenHtmlNamesOne(@TempDir Path dir) throws Exception {
        byte[] png = TestImages.png(8, 8);
        Path marker = dir.resolve("marker.png");
        Path secretCss = dir.resolve("secret.css");
        Files.write(marker, png);
        Files.writeString(secretCss, "p { color: red; }", StandardCharsets.UTF_8);

        String rawHostile = "<!DOCTYPE html><html><head>"
                + "<link rel=\"stylesheet\" href=\"" + secretCss.toUri() + "\">"
                + "</head><body><p>FAKE-Letter</p>"
                + "<img src=\"" + marker.toUri() + "\" width=\"8\" height=\"8\">"
                + "</body></html>";

        assertThatThrownBy(() -> service.render(rawHostile))
                .isInstanceOfSatisfying(PatientLetterRenderException.class,
                        ex -> assertThat(ex.reason()).isEqualTo(Reason.NOT_PRINTABLE));

        String dataUri = "data:image/png;base64," + Base64.getEncoder().encodeToString(png);
        String control = "<!DOCTYPE html><html><body><p>FAKE-Letter</p>"
                + "<img src=\"" + dataUri + "\" width=\"8\" height=\"8\"></body></html>";
        byte[] controlPdf = service.render(control);
        assertThat(TestPdfs.imageDraws(controlPdf)).isEqualTo(1);
    }

    @Test
    void shouldMakeNoNetworkRequest_whenHtmlNamesAUrl() throws Exception {
        AtomicInteger connections = new AtomicInteger();
        try (ServerSocket server = new ServerSocket(0, 10, InetAddress.getLoopbackAddress())) {
            Thread acceptor = Thread.ofVirtual().start(() -> {
                while (!server.isClosed()) {
                    try (Socket _ = server.accept()) {
                        connections.incrementAndGet();
                    } catch (IOException _) {
                        break;
                    }
                }
            });
            String remote = "http://127.0.0.1:" + server.getLocalPort();
            String rawHostile = "<!DOCTYPE html><html><head>"
                    + "<link rel=\"stylesheet\" href=\"" + remote + "/style.css\">"
                    + "<style>p{background:url(" + remote + "/bg.png)}</style>"
                    + "</head><body><p>FAKE-Letter</p>"
                    + "<img src=\"" + remote + "/logo.png\" width=\"10\" height=\"10\">"
                    + "</body></html>";

            assertThatThrownBy(() -> service.render(rawHostile))
                    .isInstanceOfSatisfying(PatientLetterRenderException.class,
                            ex -> assertThat(ex.reason()).isEqualTo(Reason.NOT_PRINTABLE));
            assertThat(connections.get()).isZero();
            server.close();
            acceptor.join(2000);
        }
    }

    @Test
    void shouldRefuseLetter_whenItExceedsThePageLimit() throws Exception {
        StringBuilder body = new StringBuilder();
        for (int i = 1; i <= PatientLetterPdfService.MAX_PAGES_PER_LETTER + 1; i++) {
            body.append("<div style=\"page-break-after:always\">Page ").append(i).append("</div>");
        }
        byte[] templateBytes = ("<!DOCTYPE html><html><body>" + body + "</body></html>")
                .getBytes(StandardCharsets.UTF_8);
        PatientLetterTemplateDto dto = parser.parse(templateBytes);
        String html = composer.compose(dto, Map.of());

        assertThatThrownBy(() -> service.render(html))
                .isInstanceOfSatisfying(PatientLetterRenderException.class,
                        ex -> assertThat(ex.reason()).isEqualTo(Reason.TOO_MANY_PAGES));
    }

    @Test
    void shouldPrintPreview_withTokenNames() throws Exception {
        PatientLetterTemplateDto dto = parseResource("/patient-letter-templates/starter-letter.html");

        byte[] pdf = service.preview(dto);

        String normalized = String.join(" ", TestPdfs.pageTexts(pdf)).replaceAll("\\s+", " ");
        assertThat(normalized)
                .contains("Dear [patient_nameF],")
                .contains("Your next appointment is on [next_appt_date].")
                .contains("You have no appointment booked.");
    }
}
