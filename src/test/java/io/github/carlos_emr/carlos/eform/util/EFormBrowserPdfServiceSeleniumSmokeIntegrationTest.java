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

package io.github.carlos_emr.carlos.eform.util;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.test.browser.SmokeDriverService;
import io.github.carlos_emr.carlos.utility.EformTextOverflowException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * End-to-end fidelity smoke: serves the repo's realistic eForm test-pattern fixture over a
 * loopback HTTP server (same origin semantics as production) and drives the full JDK-driven native
 * print path — print-media emulation, stabilization, page-geometry measurement, {@code @page}
 * sizing, and {@code Page.printToPDF} — then asserts the result is a multi-page PDF whose page
 * count matches the authored {@code pageN} divs and that carries a real text layer (the raster
 * path this replaced produced image-only pages with zero extractable text).
 *
 * <p>Opt-in integration suite. Point it at a chromedriver with either CARLOS_SMOKE_DRIVER_URL (a
 * running local service) or CARLOS_SMOKE_CHROMEDRIVER (a chromedriver binary the suite starts on a
 * free loopback port and stops afterwards; see {@link SmokeDriverService}), and set
 * CARLOS_SMOKE_CHROMIUM to the matching browser. Without a driver the tests skip; the release plan
 * routes those skips from {@code java-all} to its {@code java-browser-pdf} lane, which matches them
 * by this class's display name. The legacy class name is retained for existing operator commands;
 * the transport is the JDK.</p>
 */
@DisplayName("EFormBrowserPdfService browser smoke test")
@Tag("integration")
@Tag("eform")
class EFormBrowserPdfServiceSeleniumSmokeIntegrationTest {

    private static final SmokeDriverService DRIVER_SERVICE = new SmokeDriverService();

    @AfterAll
    static void stopDriverService() {
        DRIVER_SERVICE.close();
    }

    @Test
    @DisplayName("detect clipped Other Tests after print styles and allow fitting text despite hidden controls")
    void shouldCheckVisibleTextareas_inPrintLayout() throws Exception {
        String chromiumBinary = findChromiumBinary();
        assumeTrue(chromiumBinary != null, "no headless Chromium binary available on this host");
        RenderBrowser driver = startDriverOrSkip(EFormBrowserPdfService.buildBrowserOptions(
                chromiumBinary, true, "http://127.0.0.1"));
        try {
            driver.setTimeouts(Duration.ofSeconds(30), Duration.ofSeconds(30));
            // A wider print font deterministically reproduces #7316 without relying on host fonts.
            driver.executeScript("document.documentElement.innerHTML = arguments[0];", """
                    <head><style>
                      textarea { width: 10px; height: 10px; overflow: hidden; }
                      #OtherTests { width: 210px; height: 168px; border: 0; font: 8px/14px monospace; }
                      @media print { #OtherTests { font-size: 12px; } .screen { display: none; } }
                    </style></head>
                    <body>
                    <textarea id="OtherTests">Tissue transglutaminase IgA antibody
                    Glucose-6-phosphate dehydrogenase
                    Thyroid stimulating immunoglobulin
                    Serum free light chain measurement
                    Methylmalonic acid (serum sample)
                    Anti-smooth muscle antibody screen
                    Serum immunofixation electrophoresis
                    Copper
                    C-reactive protein</textarea>
                    <textarea hidden>Stored internal data</textarea>
                    <textarea style="opacity:0">Invisible value</textarea>
                    <textarea style="visibility:hidden">Another hidden value</textarea>
                    <div style="height:0; overflow:hidden"><textarea>Clipped copy</textarea></div>
                    <textarea placeholder="Long placeholder text"></textarea>
                    <textarea class="DoNotPrint">Toolbar content</textarea>
                    </body>""");
            driver.executeScript(EFormBrowserPdfService.PREPARE_PRINT_JS);
            EFormBrowserPdfService.requirePrintableText(driver);
            driver.executeCdpCommand("Emulation.setEmulatedMedia", Map.of("media", "print"));
            assertThatThrownBy(() -> EFormBrowserPdfService.requirePrintableText(driver))
                    .isExactlyInstanceOf(EformTextOverflowException.class);

            String fitting = "Glucose\nMagnesium\nFolate\nHbA1c\nLipids\nFerritin\nANA\nB12\nGGT\nHIV\nCopper\nC-reactive protein";
            driver.executeScript("document.getElementById('OtherTests').value = arguments[0];", fitting);
            EFormBrowserPdfService.requirePrintableText(driver);
            Map<String, Object> result = driver.executeCdpCommand("Page.printToPDF", Map.of(
                    "preferCSSPageSize", true, "printBackground", true, "scale", 1.0));
            byte[] pdf = Base64.getDecoder().decode((String) result.get("data"));
            try (var doc = org.apache.pdfbox.Loader.loadPDF(pdf)) {
                assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(doc))
                        .contains("Copper", "C-reactive protein");
            }
        } finally {
            driver.quit();
        }
    }

    @Test
    @DisplayName("should render the eForm test-pattern fixture to a PDF with headless Chromium")
    void shouldRenderTestPatternFixture_toPdfWithHeadlessChromium() throws Exception {
        Path fixture = Paths.get("scripts", "fixtures", "eform", "test-pattern.html");
        assumeTrue(Files.isReadable(fixture), "eForm test-pattern fixture not present in checkout");
        String chromiumBinary = findChromiumBinary();
        assumeTrue(chromiumBinary != null, "no headless Chromium binary available on this host");

        byte[] fixtureHtml = Files.readAllBytes(fixture);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, fixtureHtml.length);
            try (OutputStream body = exchange.getResponseBody()) {
                body.write(fixtureHtml);
            }
        });
        server.start();

        RenderBrowser driver = null;
        Path tempDir = Files.createTempDirectory("eform-selenium-smoke-");
        try {
            String allowedOrigin = "http://127.0.0.1:" + server.getAddress().getPort();
            BrowserOptions options = EFormBrowserPdfService.buildBrowserOptions(chromiumBinary, true, allowedOrigin);
            driver = startDriverOrSkip(options);
            driver.setTimeouts(Duration.ofSeconds(30), Duration.ofSeconds(30));

            // Emulate PRINT media before settling so the page is measured and printed in the same
            // layout Page.printToPDF will emit (mirrors EFormBrowserPdfService.renderWithSlot).
            RenderBrowser cdp = driver;
            cdp.executeCdpCommand("Emulation.setEmulatedMedia", Map.of("media", "print"));

            driver.get("http://127.0.0.1:" + server.getAddress().getPort() + "/test-pattern.html");
            Thread.sleep(1500);
            Object settleError = driver.executeAsyncScript(EFormBrowserPdfService.STABILIZE_ASYNC_JS);
            assertThat(settleError).as("stabilization script error").isNull();
            driver.executeScript(EFormBrowserPdfService.PREPARE_PRINT_JS);

            List<EFormBrowserPdfService.PageSize> pageSizes =
                    EFormBrowserPdfService.readPageGeometry(driver.executeScript(EFormBrowserPdfService.COMPUTE_PAGE_GEOMETRY_JS)).pages();
            // The fixture authors exactly two pageN divs; native print must preserve that pagination.
            assertThat(pageSizes).as("measured authored page sizes").hasSize(2);
            driver.executeScript(EFormBrowserPdfService.INJECT_PAGE_SIZE_CSS_JS,
                    EFormBrowserPdfService.buildPageSizeCss(pageSizes));

            Map<String, Object> printResult = cdp.executeCdpCommand("Page.printToPDF", Map.of(
                    "preferCSSPageSize", Boolean.TRUE,
                    "printBackground", Boolean.TRUE,
                    "scale", 1.0d,
                    "marginTop", 0.0d,
                    "marginBottom", 0.0d,
                    "marginLeft", 0.0d,
                    "marginRight", 0.0d,
                    "transferMode", "ReturnAsBase64"));
            byte[] pdfBytes = Base64.getDecoder().decode(String.valueOf(printResult.get("data")));
            Path pdfPath = tempDir.resolve("test-pattern.pdf");
            Files.write(pdfPath, pdfBytes);

            assertThat(new String(pdfBytes, 0, 4, java.nio.charset.StandardCharsets.US_ASCII))
                    .as("PDF magic bytes").isEqualTo("%PDF");
            assertThat(Files.size(pdfPath)).isGreaterThan(1000);
            // Structural + fidelity assertions beyond the magic bytes.
            try (org.apache.pdfbox.pdmodel.PDDocument renderedPdf =
                    org.apache.pdfbox.Loader.loadPDF(pdfPath.toFile())) {
                // One PDF page per authored pageN div — the legacy per-page pagination is preserved.
                assertThat(renderedPdf.getNumberOfPages()).isEqualTo(pageSizes.size());
                assertThat(renderedPdf.getPage(0).getMediaBox().getWidth()).isGreaterThan(0);
                assertThat(renderedPdf.getPage(0).getMediaBox().getHeight()).isGreaterThan(0);
                // The core win over the former raster pipeline: a real, selectable text layer. The
                // raster (screenshot) path produced image-only pages whose extracted text was empty
                // (length 0); native print must yield the form's actual text.
                String extractedText = new org.apache.pdfbox.text.PDFTextStripper().getText(renderedPdf);
                assertThat(extractedText).as("native print text layer")
                        .contains("CARLOS Test Pattern eForm");
            }
        } finally {
            // Nest so a throw from any one cleanup step still runs the rest (a failed driver.quit()
            // must not leak the loopback server or orphan the temp dir).
            try {
                if (driver != null) {
                    driver.quit();
                }
            } finally {
                try {
                    server.stop(0);
                } finally {
                    deleteRecursively(tempDir);
                }
            }
        }
    }

    @Test
    @DisplayName("should render a free-flow eForm with no page divs to a text-layer PDF (Rich Text Letter path)")
    void shouldRenderFreeFlowForm_toTextLayerPdfWithNoPageDivs() throws Exception {
        String chromiumBinary = findChromiumBinary();
        assumeTrue(chromiumBinary != null, "no headless Chromium binary available on this host");

        // The Rich Text Letter shape: a free-flow prose body with its own @page margin and NO pageN
        // divs, so the geometry step returns empty and the renderer injects no @page size — Chromium's
        // own pagination applies. This is the path exercised for every free-flow eForm (the letter).
        String html = "<!doctype html><html><head><style>@page { margin: 2cm; }</style></head>"
                + "<body contenteditable=\"true\"><h1>Consultation Letter</h1>"
                + "<p>Dear colleague, this free-flow letter body verifies the native print path for "
                + "forms that author no page divisions, and must still carry a selectable text layer.</p>"
                + "</body></html>";
        byte[] pageBytes = html.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, pageBytes.length);
            try (OutputStream body = exchange.getResponseBody()) {
                body.write(pageBytes);
            }
        });
        server.start();

        RenderBrowser driver = null;
        Path tempDir = Files.createTempDirectory("eform-selenium-freeflow-");
        try {
            String allowedOrigin = "http://127.0.0.1:" + server.getAddress().getPort();
            driver = startDriverOrSkip(EFormBrowserPdfService.buildBrowserOptions(chromiumBinary, true, allowedOrigin));
            driver.setTimeouts(Duration.ofSeconds(30), Duration.ofSeconds(30));
            RenderBrowser cdp = driver;
            cdp.executeCdpCommand("Emulation.setEmulatedMedia", Map.of("media", "print"));

            driver.get(allowedOrigin + "/letter.html");
            Thread.sleep(1000);
            Object settleError = driver.executeAsyncScript(EFormBrowserPdfService.STABILIZE_ASYNC_JS);
            assertThat(settleError).as("stabilization script error").isNull();
            driver.executeScript(EFormBrowserPdfService.PREPARE_PRINT_JS);

            List<EFormBrowserPdfService.PageSize> pageSizes =
                    EFormBrowserPdfService.readPageGeometry(driver.executeScript(EFormBrowserPdfService.COMPUTE_PAGE_GEOMETRY_JS)).pages();
            // A free-flow form authors no pageN divs, so no authored @page sizes are measured or
            // injected — Chromium paginates on its own (or on the form's own @page rule).
            assertThat(pageSizes).as("free-flow form authors no page sizes").isEmpty();

            Map<String, Object> printResult = cdp.executeCdpCommand("Page.printToPDF", Map.of(
                    "preferCSSPageSize", Boolean.TRUE,
                    "printBackground", Boolean.TRUE,
                    "scale", 1.0d,
                    "marginTop", 0.0d,
                    "marginBottom", 0.0d,
                    "marginLeft", 0.0d,
                    "marginRight", 0.0d,
                    "transferMode", "ReturnAsBase64"));
            byte[] pdfBytes = Base64.getDecoder().decode(String.valueOf(printResult.get("data")));
            assertThat(new String(pdfBytes, 0, 4, java.nio.charset.StandardCharsets.US_ASCII))
                    .as("PDF magic bytes").isEqualTo("%PDF");
            try (org.apache.pdfbox.pdmodel.PDDocument renderedPdf =
                    org.apache.pdfbox.Loader.loadPDF(pdfBytes)) {
                assertThat(renderedPdf.getNumberOfPages()).isGreaterThanOrEqualTo(1);
                // The free-flow path must carry a real text layer just like the page-div path.
                String extractedText = new org.apache.pdfbox.text.PDFTextStripper().getText(renderedPdf);
                assertThat(extractedText)
                        .contains("Consultation Letter")
                        .contains("free-flow letter body");
            }
        } finally {
            try {
                if (driver != null) {
                    driver.quit();
                }
            } finally {
                try {
                    server.stop(0);
                } finally {
                    deleteRecursively(tempDir);
                }
            }
        }
    }

    @Test
    @DisplayName("should not load a local file subresource referenced by a malicious eForm")
    void shouldNotLoadLocalFileSubresource_referencedByMaliciousEform() throws Exception {
        String chromiumBinary = findChromiumBinary();
        assumeTrue(chromiumBinary != null, "no headless Chromium binary available on this host");
        Path secret = Files.createTempFile("eform-file-access-probe-", ".txt");
        Files.writeString(secret, "TOP-SECRET-LOCAL-FILE-CONTENT");

        // A page served over http that tries to pull a local file into an <img>. Chromium's
        // default cross-scheme policy must keep the image broken (naturalWidth 0), proving the
        // renderer's launch flags never opened file access.
        String html = "<!doctype html><html><body>"
                + "<img id='probe' src='file://" + secret.toAbsolutePath() + "'>"
                + "</body></html>";
        byte[] pageBytes = html.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, pageBytes.length);
            try (OutputStream body = exchange.getResponseBody()) {
                body.write(pageBytes);
            }
        });
        server.start();

        RenderBrowser driver = null;
        try {
            String allowedOrigin = "http://127.0.0.1:" + server.getAddress().getPort();
            driver = startDriverOrSkip(EFormBrowserPdfService.buildBrowserOptions(chromiumBinary, true, allowedOrigin));
            driver.setTimeouts(Duration.ofSeconds(30), Duration.ofSeconds(30));
            driver.get(allowedOrigin + "/probe.html");
            Thread.sleep(1000);

            Object naturalWidth = driver.executeScript(
                    "var img = document.getElementById('probe'); return img ? img.naturalWidth : -1;");
            assertThat(((Number) naturalWidth).intValue())
                    .as("local file:// image must not load into the render surface")
                    .isZero();
        } finally {
            // Nest so a throw from any one cleanup step still runs the rest.
            try {
                if (driver != null) {
                    driver.quit();
                }
            } finally {
                try {
                    server.stop(0);
                } finally {
                    Files.deleteIfExists(secret);
                }
            }
        }
    }

    @Test
    @DisplayName("should count each picture the finished page still shows broken, also when its file loaded earlier")
    void shouldCountBrokenPictures_whenSameFileLoadedEarlier() throws Exception {
        String chromiumBinary = findChromiumBinary();
        assumeTrue(chromiumBinary != null, "no headless Chromium binary available on this host");
        byte[] picture = pngBytes();
        String embedded = Base64.getEncoder().encodeToString(picture);
        // Every picture below loads scan.png once. What differs is what the page shows in the end.
        String good = "/displayImage?imagefile=scan.png";
        Map<String, Integer> pages = new java.util.LinkedHashMap<>();
        // Shown broken: replaced by a second address of the same file that does not work, with and without
        // alternative text; no longer readable as a picture.
        pages.put("<img id='p' src='" + good + "'><script>onload = () => { p.src = 'images/scan.png'; };</script>", 1);
        pages.put("<img id='p' alt='' src='" + good + "'><script>onload = () => { p.src = 'images/scan.png'; };</script>", 1);
        pages.put("<img src='" + good + "'><img src='data:image/png;base64,AAAA'>", 1);
        pages.put("<img src='" + good + "'><img src='/damaged.png'>", 1);
        // Counted once, although the network shows the failure as well. One picture only: Chromium may ask once or
        // twice for two pictures with one address, and the network count is one per request.
        pages.put("<img src='" + good + "'><img src='/missing/other.png#top'>", 1);
        // Not shown broken: hidden, too small or too far off to print, replaced by a good address, no address,
        // the page itself as a placeholder, an address outside CARLOS, and pictures without a size of their own.
        pages.put("<img src='" + good + "'><img style='display:none' src='a/scan.png'>"
                + "<div style='display:none'><img src='b/scan.png'></div><div style='opacity:0'><img src='c/scan.png'></div>"
                + "<img style='visibility:hidden' src='d/scan.png'><img width='0' height='0' src='e/scan.png'>"
                + "<img width='1' height='1' src='f/scan.png'><img style='position:absolute;left:-9999px' src='g/scan.png'>"
                + "<img class='DoNotPrint' src='h/scan.png'>", 0);
        pages.put("<img src='i/scan.png' onerror=\"this.onerror = null; this.src = '" + good + "';\">", 0);
        pages.put("<img src='" + good + "'><img><img src=''><img src='#'><img src='https://licence.example.invalid/scan.png'>", 0);
        pages.put("<img src='" + good + "'><img src='data:image/png;base64," + embedded + "'><img src='/sizeless.svg'>"
                + "<img src='/viewbox.svg'><img src='/zero.svg'>", 0);
        String svg = "<svg xmlns='http://www.w3.org/2000/svg' %s><rect width='5' height='5'/></svg>";
        Map<String, byte[]> files = Map.of(
                "/displayImage", picture,
                "/damaged.png", "FAKE: not a picture".getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "/sizeless.svg", svg.formatted("").getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "/viewbox.svg", svg.formatted("viewBox='0 0 9 9'").getBytes(java.nio.charset.StandardCharsets.UTF_8),
                "/zero.svg", svg.formatted("width='0' height='0'").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        List<String> markup = List.copyOf(pages.keySet());

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            byte[] body = path.matches("/page[0-9]+")
                    ? ("<!doctype html><html><body>" + markup.get(Integer.parseInt(path.substring(5))) + "</body></html>")
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8)
                    : files.get(path);
            exchange.getResponseHeaders().add("Content-Type", path.endsWith(".svg") ? "image/svg+xml"
                    : files.containsKey(path) ? "image/png" : "text/html; charset=utf-8");
            exchange.sendResponseHeaders(body == null ? 404 : 200, body == null ? -1 : body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                if (body != null) {
                    out.write(body);
                }
            }
        });
        server.start();

        RenderBrowser driver = null;
        try {
            String origin = "http://127.0.0.1:" + server.getAddress().getPort();
            driver = startDriverOrSkip(EFormBrowserPdfService.buildBrowserOptions(chromiumBinary, true, origin));
            driver.setTimeouts(Duration.ofSeconds(30), Duration.ofSeconds(30));
            driver.executeCdpCommand("Emulation.setEmulatedMedia", Map.of("media", "print"));
            EFormBrowserPdfService service = new EFormBrowserPdfService();
            for (int page = 0; page < markup.size(); page++) {
                driver.get(origin + "/page" + page);
                Object settleError = driver.executeAsyncScript(EFormBrowserPdfService.STABILIZE_ASYNC_JS);
                assertThat(settleError).as("stabilization script error").isNull();
                driver.executeScript(EFormBrowserPdfService.PREPARE_PRINT_JS);
                driver.executeScript(EFormBrowserPdfService.COMPUTE_PAGE_GEOMETRY_JS);
                List<RenderBrowser.LogEntry> network = new java.util.ArrayList<>();
                service.drainPerformanceLog(driver, network);

                EFormRenderCompletenessReport report = service.enforceRenderGates(
                        driver, network, 200, origin, 42, new java.util.ArrayList<>());

                assertThat(report.failedContentResources()).as(markup.get(page))
                        .isEqualTo(pages.get(markup.get(page)));
            }
        } finally {
            try {
                if (driver != null) {
                    driver.quit();
                }
            } finally {
                server.stop(0);
            }
        }
    }

    /** A small synthetic picture. */
    private static byte[] pngBytes() throws IOException {
        java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(
                new java.awt.image.BufferedImage(40, 20, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", png);
        return png.toByteArray();
    }

    private static RenderBrowser startDriverOrSkip(BrowserOptions options) {
        // A configured driver that fails to start throws here: only an unconfigured one skips.
        String service = DRIVER_SERVICE.endpointOrNull();
        assumeTrue(service != null, "set " + SmokeDriverService.DRIVER_URL_ENV + " to a running local "
                + "chromedriver or " + SmokeDriverService.DRIVER_BINARY_ENV + " to a chromedriver binary");
        return new RenderBrowser(URI.create(service), options.asMap());
    }

    private static String findChromiumBinary() throws IOException {
        String configured = System.getenv("CARLOS_SMOKE_CHROMIUM");
        if (configured != null && Files.isExecutable(Paths.get(configured))) {
            return configured;
        }
        Path playwrightWrapper = Paths.get("/opt/pw-browsers/chromium");
        if (Files.isRegularFile(playwrightWrapper) && Files.isExecutable(playwrightWrapper)) {
            return playwrightWrapper.toString();
        }
        for (Path browsersRoot : List.of(
                Paths.get("/opt/pw-browsers"),
                Paths.get(System.getProperty("user.home", "/root"), ".cache", "ms-playwright"))) {
            if (!Files.isDirectory(browsersRoot)) {
                continue;
            }
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(browsersRoot, "chromium-*")) {
                for (Path candidate : stream) {
                    for (String layout : new String[] {"chrome-linux64", "chrome-linux"}) {
                        Path chrome = candidate.resolve(layout).resolve("chrome");
                        if (Files.isExecutable(chrome)) {
                            return chrome.toString();
                        }
                    }
                }
            }
        }
        return null;
    }

    private static void deleteRecursively(Path directory) throws IOException {
        if (directory == null || !Files.exists(directory)) {
            return;
        }
        try (var stream = Files.walk(directory)) {
            stream.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // best-effort cleanup of the smoke workspace
                }
            });
        }
    }

}
