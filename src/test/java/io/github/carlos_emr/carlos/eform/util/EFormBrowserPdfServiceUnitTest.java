/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 */
package io.github.carlos_emr.carlos.eform.util;

import io.github.carlos_emr.carlos.eform.util.RenderBrowser.LogEntry;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.io.TempDir;
import java.util.logging.Level;

import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.EformTextOverflowException;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("EFormBrowserPdfService unit tests")
@Tag("unit")
@Tag("fast")
@Tag("eform")
class EFormBrowserPdfServiceUnitTest {

    @Test
    void shouldAbortBeforeStartingBrowser_whenRenderThreadIsInterrupted() {
        int permits = EFormBrowserPdfService.RENDER_SLOTS.availablePermits();
        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(() -> new EFormBrowserPdfService().renderSavedEformPdfAuthorized(4242, "999998", null))
                    .isInstanceOf(PDFGenerationException.class).hasMessageContaining("aborted before it started");
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
            assertThat(EFormBrowserPdfService.RENDER_SLOTS.availablePermits()).isEqualTo(permits);
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void shouldWaitForASlotAsLongAsTheCallerAsks_andLeaveTheQueueWhenItStops() throws Exception {
        // The CDS export's slot wait: past the ordinary 30-second deadline it would keep waiting;
        // its own check ends the wait, with no render started and nothing left queued.
        int permits = EFormBrowserPdfService.RENDER_SLOTS.drainPermits();
        var checks = new java.util.concurrent.atomic.AtomicInteger();
        var stop = new java.util.concurrent.CancellationException("CDS_EXPORT_CANCELLED");
        try {
            assertThatThrownBy(() -> new EFormBrowserPdfService().renderSavedEformPdfAuthorized(
                            4242, "999998", null, false, () -> {
                                if (checks.incrementAndGet() == 2) throw stop;
                            }))
                    .isSameAs(stop);
        } finally {
            EFormBrowserPdfService.RENDER_SLOTS.release(permits);
        }
        assertThat(checks).hasValue(2);
        try (var next = EFormBrowserPdfService.ADMISSION.acquire(RenderAdmission.Kind.PDF, Duration.ZERO)) {
            assertThat(next).isNotNull();
        }
        assertThat(EFormBrowserPdfService.RENDER_SLOTS.availablePermits()).isEqualTo(permits);
    }

    @Test
    void shouldRefuseBeforeStartingBrowser_whenThePdfWaitingQueueIsFull() throws Exception {
        int permits = EFormBrowserPdfService.RENDER_SLOTS.drainPermits();
        var workers = new java.util.ArrayList<Thread>();
        var tasks = new java.util.ArrayList<java.util.concurrent.FutureTask<Boolean>>();
        boolean released = false;
        try {
            for (int i = 0; i < 4; i++) {
                var task = new java.util.concurrent.FutureTask<>(() -> {
                    try (var lease = EFormBrowserPdfService.ADMISSION.acquire(RenderAdmission.Kind.PDF, Duration.ofSeconds(10))) {
                        return lease != null;
                    }
                });
                Thread worker = new Thread(task);
                tasks.add(task); workers.add(worker); worker.start();
                long deadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
                while (worker.getState() != Thread.State.TIMED_WAITING && System.nanoTime() < deadline) Thread.yield();
                assertThat(worker.getState()).isEqualTo(Thread.State.TIMED_WAITING);
            }
            assertThatThrownBy(() -> new EFormBrowserPdfService().renderSavedEformPdfAuthorized(4242, "999998", null))
                    .isInstanceOf(PDFGenerationException.class).hasMessageContaining("at capacity; please retry");
            EFormBrowserPdfService.RENDER_SLOTS.release(permits);
            released = true;
            for (var task : tasks) assertThat(task.get(2, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        } finally {
            if (!released) EFormBrowserPdfService.RENDER_SLOTS.release(permits);
            for (Thread worker : workers) worker.interrupt();
            for (Thread worker : workers) { worker.join(2000); assertThat(worker.isAlive()).isFalse(); }
        }
        assertThat(EFormBrowserPdfService.RENDER_SLOTS.availablePermits()).isEqualTo(permits);
    }

    @Test
    @DisplayName("should build the dedicated browser-render servlet path carrying the render token")
    void shouldBuildAppPath_whenRenderingSavedEformPdf() {
        String appPath = EFormBrowserPdfService.buildAppPath(187,
                new EFormRenderTokenService.RenderToken("tok-abc_123"));

        assertThat(appPath)
                .startsWith("/EFormViewForPdfGenerationServlet?")
                .contains("fdid=187")
                .contains("browserRender=true")
                .contains("renderToken=tok-abc_123")
                .doesNotContain("providerId");
    }

    @Test
    @DisplayName("should keep the zero-margin, exact-color and chrome-hiding rules in the print preparation script")
    void shouldKeepPrintRules_inPrintPreparationScript() {
        assertThat(EFormBrowserPdfService.PREPARE_PRINT_JS)
                .contains("@page")
                .contains("margin: 0")
                .contains("print-color-adjust: exact !important")
                .contains(".DoNotPrint")
                .contains("#BottomButtons")
                .contains("#BaseSelect")
                .contains("#SupplementalInfo")
                .contains("#labDetail")
                // Stray in-flow non-page content (marked by the geometry script) must be hidden so it
                // cannot paginate into extra pages the raster path never produced.
                .contains(".carlos-render-nonpage")
                .contains("resize: none !important")
                // The raster-era screenshot hacks must NOT come back: they broke native pagination.
                .doesNotContain("max-content")
                .doesNotContain("overflow");
    }

    @Test
    @DisplayName("should let a document opt out of the zero page margin with a body attribute")
    void shouldHonourDeclaredPageMargin_whenPreparingPrint() {
        // The Rich Text Letter's .rtl templates declare "@page { margin: 2cm; }", but the editor
        // stores body.innerHTML alone so that rule is gone by render time; the composer re-declares
        // it and marks the body. The override style must be appended AFTER the baseline above, or
        // the baseline's "margin: 0" wins the cascade and the letter prints edge to edge again.
        assertThat(EFormBrowserPdfService.PREPARE_PRINT_JS)
                .contains("data-carlos-page-margin")
                .contains("eform-browser-pdf-page-margin")
                .contains("'@page { margin: ' + declaredPageMargin + '; }'");
        assertThat(EFormBrowserPdfService.PREPARE_PRINT_JS.indexOf("eform-browser-pdf-page-margin"))
                .as("the override must be appended after the zero-margin baseline")
                .isGreaterThan(EFormBrowserPdfService.PREPARE_PRINT_JS
                        .indexOf("document.head.appendChild(cleanupStyle)"));
        // The value reaches a stylesheet, so it is re-validated on this side too rather than
        // trusted because the composer wrote it.
        assertThat(EFormBrowserPdfService.PREPARE_PRINT_JS)
                .contains("pageMarginIsSafe");
    }

    @Test
    @DisplayName("should never paint a root background over the negative z-index layer when preparing print")
    void shouldNotPaintRootBackground_whenPreparingPrint() {
        // Empirical rule, not a derived one: with a background declared on <html>, a form whose
        // scanned background is an <img> at `position:absolute; z-index:-1` printed blank; removing
        // that statement restored it. The loss is undetectable by any gate because the image still
        // loads with HTTP 200. This is a tripwire on three exact spellings — the real guard is the
        // Playwright render check, which prints a fixture using that idiom and inspects the output.
        assertThat(EFormBrowserPdfService.PREPARE_PRINT_JS)
                .doesNotContain("html.style.background")
                .doesNotContain("background = 'white'")
                .doesNotContain("background: white");
    }

    @Test
    @DisplayName("should measure the larger of div box and content box in the page geometry script")
    void shouldMeasureMaxOfDivAndContentBox_inPageGeometryScript() {
        assertThat(EFormBrowserPdfService.COMPUTE_PAGE_GEOMETRY_JS)
                .contains("contentBox")
                .contains("getBoundingClientRect")
                .contains("/^page_?\\d+$/i")
                .contains("id: pageNode.id")
                // Width is the content extent FROM THE PAGE-DIV ORIGIN (box.right - own.left), not the
                // content span: sizing to the span discarded the content's left offset and cropped
                // offset content when a full-width background 404'd. Height takes the LARGER of the
                // div's flow extent and the content extent from the div top.
                .contains("width: (box.has && (box.right - own.left) > 0) ? (box.right - own.left) : own.width")
                .contains("Math.max(own.height, box.has ? (box.bottom - own.top) : 0)")
                // In-flow body children that neither are nor contain a page div are marked for
                // hiding (interstitial/trailing corpus content the raster path never captured);
                // absolutely-positioned overlays are deliberately left visible.
                .contains("carlos-render-nonpage")
                .contains("position !== 'absolute' && position !== 'fixed'")
                // Substantive excluded content (real text/visual elements, vs invisible spacer junk)
                // is counted and measured so the JVM can WARN that authored content was excluded.
                .contains("const substantive")
                .contains("excludedCount")
                .contains("excludedHeight")
                // Signed-form safety: a spliced-but-failed-to-load signature image is detected and
                // reported so the JVM can offer the clinician the render-anyway choice. The
                // #carlos-signature-unrendered marker covers the no-op-splice case where the composer
                // could not place the signature at all (no img exists to test naturalWidth on).
                .contains("signatureBroken")
                .contains("#signatureDisplay img")
                .contains("naturalWidth === 0")
                .contains("image.complete && image.naturalWidth > 0")
                .contains("box.right > 0 && box.bottom > 0")
                .contains("isClippedHidden")
                .contains("svg image[href*=\"digitalSignatureId=\"]")
                .contains("#carlos-signature-unrendered");
        // Ordering is load-bearing: the element must be MEASURED (getBoundingClientRect / substantive)
        // BEFORE it is hidden — the baseline print stylesheet display:none-s .carlos-render-nonpage, so
        // adding the class first would collapse every candidate to 0x0 and the WARN could never fire.
        String geometry = EFormBrowserPdfService.COMPUTE_PAGE_GEOMETRY_JS;
        assertThat(geometry.indexOf("const substantive"))
                .as("substantive must be computed before the element is hidden")
                .isLessThan(geometry.indexOf("child.classList.add('carlos-render-nonpage')"));
    }

    @Test
    @DisplayName("should require an explicit marker before treating off-page content as decoration")
    void shouldRequireDecorationMarker_beforeTreatingOffPageContentAsDecoration() {
        String geometry = EFormBrowserPdfService.COMPUTE_PAGE_GEOMETRY_JS;

        // Decoration is OPT-IN. The predicate used to infer it from position plus the mere absence
        // of a control and a media element, with no length or content test, so a plain <div> of
        // clinical prose authored before page1 or after the last page div was hidden from the PDF
        // and reported only through the ADVISORY bucket that withholdsDocument never acts on.
        assertThat(geometry)
                .contains("carlosDecorationMarker")
                .contains(".carlos-print-decoration, [data-carlos-print-decoration]")
                .contains("if (!el.matches(carlosDecorationMarker)) { return false; }");

        // Ordering is load-bearing. The control and media checks are a floor UNDER the marker --
        // they stop a marked container carrying a field or a signature out of the document. If they
        // ran first they would once again be the whole test, and unmarked text would fall through
        // to `return true` as decoration.
        assertThat(geometry.indexOf("carlosDecorationMarker"))
                .as("the decoration marker gate must precede the control and media checks")
                .isLessThan(geometry.indexOf("const carlosControls"));
        assertThat(geometry.indexOf("carlosDecorationMarker"))
                .as("the decoration marker gate must precede the control and media checks")
                .isLessThan(geometry.indexOf("const carlosMedia"));

        // Off-page position alone must never reach the decoration verdict on its own.
        assertThat(geometry.indexOf("if (!beforeFirst && !afterLast) { return false; }"))
                .as("the off-page position test must still gate the predicate")
                .isLessThan(geometry.indexOf("carlosDecorationMarker"));
    }

    @Test
    @DisplayName("should read complete geometry diagnostics and reject malformed omission fields")
    void shouldReadCompleteGeometryDiagnostics_fromGeometryResult() throws PDFGenerationException {
        EFormBrowserPdfService.PageGeometry geometry = EFormBrowserPdfService.readPageGeometry(Map.of(
                "pages", List.of(Map.of("id", "page1", "width", 750L, "height", 971L)),
                "excludedCount", 2L,
                "excludedHeight", 210.5d,
                "decorativeExcludedCount", 3L,
                "signatureBroken", false,
                "timerCompatibilityFailure", true,
                "labDecisionSupportStubbed", true,
                "providerStampMissing", true));

        assertThat(geometry.pages()).hasSize(1);
        assertThat(geometry.excludedCount()).isEqualTo(2);
        assertThat(geometry.excludedHeight()).isEqualTo(210.5d);
        // Decoration is parsed and carried separately from the blocking excludedCount.
        assertThat(geometry.decorativeExcludedCount()).isEqualTo(3);
        assertThat(geometry.signatureBroken()).isFalse();
        // Distinct from signatureBroken: a stamp the provider never uploaded is routine, while a
        // signed document that lost its signature is an integrity failure. They must not collapse.
        assertThat(geometry.providerStampMissing()).isTrue();
        assertThat(geometry.timerCompatibilityFailure()).isTrue();
        assertThat(geometry.labDecisionSupportStubbed()).isTrue();

        assertThatThrownBy(() -> EFormBrowserPdfService.readPageGeometry(Map.of(
                "pages", List.of(),
                "excludedCount", -3L,
                "excludedHeight", Double.NaN,
                "signatureBroken", false,
                "timerCompatibilityFailure", false,
                "labDecisionSupportStubbed", false)))
                .isInstanceOf(PDFGenerationException.class);
        assertThatThrownBy(() -> EFormBrowserPdfService.readPageGeometry(Map.of(
                "pages", List.of(),
                "excludedCount", 4L,
                "excludedHeight", 0L,
                "signatureBroken", false)))
                .isInstanceOf(PDFGenerationException.class);

        assertThatThrownBy(() -> EFormBrowserPdfService.readPageGeometry("not-a-map"))
                .isInstanceOf(PDFGenerationException.class);
    }

    @Test
    @DisplayName("should inject the page-size CSS into a dedicated style element from argument zero")
    void shouldInjectPageSizeCss_intoDedicatedStyleElement() {
        assertThat(EFormBrowserPdfService.INJECT_PAGE_SIZE_CSS_JS)
                .contains("arguments[0]")
                .contains("eform-browser-pdf-page-size")
                .contains("style.textContent = css");
    }

    @Test
    @DisplayName("should keep the font, image, and DOM-quiescence settle waits in the stabilization script")
    void shouldKeepSettleWaits_inStabilizationScript() {
        assertThat(EFormBrowserPdfService.STABILIZE_ASYNC_JS)
                .contains("document.fonts.ready instanceof Promise")
                .contains("!image.complete")
                // Script-built forms (the Rich Text Letter editor) assemble their content after
                // onload; without a DOM-quiet window the capture raced the editor and sometimes
                // printed half-built chrome. Bounded so a perpetual animation cannot stall renders.
                .contains("MutationObserver")
                .contains("PerformanceObserver")
                .contains("resourceObserver.observe({ type: 'resource', buffered: true })")
                // The pending-request count is published once per navigation by
                // INSTALL_NETWORK_ACTIVITY_TRACKING_JS, before this script or stored form code ever
                // runs; this settle script only polls it, so an already-in-flight request started
                // before this script began executing is still seen on the first check.
                .contains("window.__carlosRendererPendingNetworkRequests")
                .contains("pendingNetworkRequestCount()")
                .contains("networkPollInterval")
                .contains("if (pendingNetworkRequestCount() > 0) { return; }")
                .contains("clearInterval(networkPollInterval);")
                .contains("quietWindowMillis = 500")
                .contains("maxWaitMillis = 5000")
                // Cap-exit is signalled distinctly from a quiet settle ('CAPPED' vs null) so the JVM
                // can WARN that a still-mutating page was captured as-is rather than logging it clean.
                .contains("'CAPPED'")
                .contains("requestAnimationFrame");
    }

    @Test
    @DisplayName("should wrap fetch and XHR before any stored form code runs, publishing a pending-request count")
    void shouldInstallNetworkActivityTracking_beforeStoredFormCode() {
        assertThat(EFormBrowserPdfService.INSTALL_NETWORK_ACTIVITY_TRACKING_JS)
                .contains("__carlosRendererPendingNetworkRequests")
                .contains("window.fetch = function()")
                .contains("XMLHttpRequest.prototype.send = function()")
                .contains("this.addEventListener('loadend', finished, { once: true })");
    }

    @Test
    @DisplayName("should resolve the renderer temp root under catalina base so fax path validation accepts the output")
    void shouldResolveRendererTempRoot_underCatalinaBaseWhenConfigured() {
        Path root = EFormBrowserPdfService.resolveRendererTempRoot(
                "/var/lib/tomcat10",
                "/tmp");

        assertThat(root)
                .isEqualTo(Paths.get("/var/lib/tomcat10", "work", "carlos", "eform-browser-pdf-temp"));
    }

    @Test
    @DisplayName("should resolve the renderer temp root under a namespaced system temp fallback")
    void shouldResolveRendererTempRoot_underNamespacedSystemTempFallback() {
        Path root = EFormBrowserPdfService.resolveRendererTempRoot(
                null,
                "/tmp");

        assertThat(root)
                .isEqualTo(Paths.get("/tmp", "carlos-eform-browser-pdf-temp"));
    }

    @Test
    @DisplayName("should accept only loopback hosts for the renderer host check")
    void shouldAcceptOnlyLoopbackHosts_forRendererHostCheck() {
        assertThat(EFormBrowserPdfService.isLocalRendererHost("localhost")).isTrue();
        assertThat(EFormBrowserPdfService.isLocalRendererHost("127.0.0.1")).isTrue();
        assertThat(EFormBrowserPdfService.isLocalRendererHost("::1")).isTrue();
        assertThat(EFormBrowserPdfService.isLocalRendererHost("10.0.0.5")).isFalse();
        assertThat(EFormBrowserPdfService.isLocalRendererHost("192.168.1.20")).isFalse();
        assertThat(EFormBrowserPdfService.isLocalRendererHost("host.docker.internal")).isFalse();
        assertThat(EFormBrowserPdfService.isLocalRendererHost("carlos")).isFalse();
    }

    @Test
    @DisplayName("should create a secure temporary renderer pdf file inside the managed temp root")
    void shouldCreateSecureTempFile_insideManagedTempRoot() throws IOException {
        Path root = Files.createTempDirectory("eform-browser-render-root-");
        Path file = EFormBrowserPdfService.createSecureTempFile(root, "eform-browser-render-test-", ".pdf");
        try {
            assertThat(Files.isRegularFile(file)).isTrue();
            assertThat(file).hasParentRaw(root);
            if (Files.getFileStore(file).supportsFileAttributeView("posix")) {
                Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(file);
                assertThat(permissions)
                        .containsExactlyInAnyOrder(
                                PosixFilePermission.OWNER_READ,
                                PosixFilePermission.OWNER_WRITE);
            }
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(root);
        }
    }

    @Test
    @DisplayName("should emit a single anonymous @page rule plus per-div pagination when every page shares a size")
    void shouldEmitSingleAnonymousPageRule_whenPagesUniform() {
        String css = EFormBrowserPdfService.buildPageSizeCss(List.of(
                new EFormBrowserPdfService.PageSize("page1", 816d, 1056d),
                new EFormBrowserPdfService.PageSize("page2", 816d, 1056d)));

        assertThat(css)
                .contains("@page { size: 816px 1056px; margin: 0; }")
                // A uniform corpus must not fall into the named-page branch.
                .doesNotContain("carlosPage")
                // Every div gets the explicit pagination contract: pinned height (its flow extent can
                // never spill a blank page), region-capture clipping parity, no inter-page gaps, and a
                // forced break after every page BUT the last (a trailing forced break would emit a
                // blank final page on forms that author inline page-break-after on the last div).
                .contains("#page1 { height: 1056px !important; margin: 0 !important; overflow: visible !important;"
                        + " clip-path: polygon(0 0, 816px 0, 816px 1056px, 0 1056px) !important;"
                        + " break-inside: avoid !important; break-after: page !important; }")
                .contains("#page2 { height: 1056px !important; margin: 0 !important; overflow: visible !important;"
                        + " clip-path: polygon(0 0, 816px 0, 816px 1056px, 0 1056px) !important;"
                        + " break-inside: avoid !important; break-after: auto !important; }")
                .doesNotContain("width:");
    }

    @Test
    @DisplayName("should emit named @page rules bound by id when page sizes differ")
    void shouldEmitNamedPageRules_whenPageSizesDiffer() {
        String css = EFormBrowserPdfService.buildPageSizeCss(List.of(
                new EFormBrowserPdfService.PageSize("page1", 816d, 1056d),
                new EFormBrowserPdfService.PageSize("page2", 1056d, 816d)));

        assertThat(css)
                .contains("@page carlosPage1 { size: 816px 1056px; margin: 0; }")
                .contains("@page carlosPage2 { size: 1056px 816px; margin: 0; }")
                .contains("#page1 { page: carlosPage1; height: 1056px !important;")
                .contains("#page2 { page: carlosPage2; height: 816px !important;")
                .contains("clip-path: polygon(0 0, 816px 0, 816px 1056px, 0 1056px) !important;")
                .contains("clip-path: polygon(0 0, 1056px 0, 1056px 816px, 0 816px) !important;")
                .contains("break-after: page !important; }")
                .contains("break-after: auto !important; }");
    }

    @Test
    @DisplayName("should round fractional page dimensions up to whole css pixels")
    void shouldRoundFractionalDimensionsUp_toWholeCssPixels() {
        String css = EFormBrowserPdfService.buildPageSizeCss(List.of(
                new EFormBrowserPdfService.PageSize("page1", 815.2d, 1055.1d)));

        // Ceil, so a fractional content box is never a hair too small to hold its content.
        assertThat(css)
                .contains("@page { size: 816px 1056px; margin: 0; }")
                .contains("clip-path: polygon(0 0, 816px 0, 816px 1056px, 0 1056px) !important;")
                .contains("#page1 { height: 1056px !important;");
    }

    @Test
    @DisplayName("should return empty page-size CSS for a free-flow form with no page divs")
    void shouldReturnEmptyPageSizeCss_forFreeFlowForm() {
        assertThat(EFormBrowserPdfService.buildPageSizeCss(List.of())).isEmpty();
    }

    @Test
    @DisplayName("should build a local base URL from project home")
    void shouldBuildLocalBaseUrl_whenNoOverrideIsProvided() {
        assertThat(EFormBrowserPdfService.buildDefaultBaseUrl("carlos"))
                .isEqualTo("http://127.0.0.1:8080/carlos");
    }

    @Test
    @DisplayName("should build a local base URL from the active servlet context")
    void shouldBuildLocalBaseUrl_whenUsingTheActiveRequestContext() {
        assertThat(EFormBrowserPdfService.buildLocalBaseUrl("http", 8080, "/carlos"))
                .isEqualTo("http://127.0.0.1:8080/carlos");
    }

    @Test
    @DisplayName("should use http for the loopback hop when TLS terminated upstream")
    void shouldDeriveHttpLoopbackScheme_whenProxyTerminatesTls() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setScheme("https");
        request.setServerPort(443);
        request.setLocalPort(8080);
        assertThat(EFormBrowserPdfService.deriveLoopbackScheme(request)).isEqualTo("http");
    }

    @Test
    @DisplayName("should keep https for the loopback hop when Tomcat terminates TLS")
    void shouldKeepHttpsLoopbackScheme_whenTomcatTerminatesTls() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setScheme("https");
        request.setServerPort(8443);
        request.setLocalPort(8443);
        assertThat(EFormBrowserPdfService.deriveLoopbackScheme(request)).isEqualTo("https");
    }

    @Test
    @DisplayName("should reject non-local base URLs for the browser renderer")
    void shouldRejectNonLocalBaseUrl_whenValidatingRendererTarget() {
        assertThatThrownBy(() -> EFormBrowserPdfService.validateRendererBaseUrl("https://evil.example/steal"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("loopback");
    }

    @Test
    @DisplayName("should reject non-root-relative app paths for the browser renderer")
    void shouldRejectNonRootRelativeAppPath_whenValidatingRendererTarget() {
        assertThatThrownBy(() -> EFormBrowserPdfService.validateRendererAppPath("https://evil.example/steal"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Application path");
    }

    @Test
    @DisplayName("should pin egress lockdown and capture settings in the browser launch options")
    void shouldPinSecurityAndCaptureSettings_inBrowserOptions() {
        BrowserOptions options = EFormBrowserPdfService.buildBrowserOptions(
                "/opt/chromium/chrome", true, "http://127.0.0.1:8080");

        Map<String, Object> capabilities = options.asMap();
        assertThat(capabilities.get("acceptInsecureCerts")).isEqualTo(Boolean.TRUE);

        @SuppressWarnings("unchecked")
        Map<String, Object> chromeOptions = (Map<String, Object>) capabilities.get("goog:chromeOptions");
        assertThat(chromeOptions.get("binary")).isEqualTo("/opt/chromium/chrome");

        @SuppressWarnings("unchecked")
        List<String> args = (List<String>) chromeOptions.get("args");
        assertThat(args)
                .contains("--headless=new")
                .contains("--proxy-server=" + EFormBrowserPdfService.DEAD_PROXY)
                .contains("--proxy-bypass-list=<-loopback>;127.0.0.1:8080")
                .contains("--remote-debugging-pipe")
                .contains("--disable-file-system")
                // WebRTC (UDP) would bypass the HTTP proxy and the CDP gate — force all WebRTC UDP
                // through the dead proxy so non-proxied ICE/STUN/TURN cannot leave the host.
                .contains("--force-webrtc-ip-handling-policy=disable_non_proxied_udp")
                // The no-op --disable-features=WebRtc flag must not be relied upon.
                .doesNotContain("--disable-features=WebRtc")
                // Memory governors: bound each renderer's V8 heap and the process fan-out so a
                // runaway form script fails ITS render instead of squeezing the whole box. The
                // dangerous shortcuts must stay absent — they would break or weaken the sandbox.
                .contains("--js-flags=--max-old-space-size=" + EFormBrowserPdfService.RENDERER_V8_HEAP_MB)
                .contains("--renderer-process-limit=" + EFormBrowserPdfService.RENDERER_PROCESS_LIMIT)
                .contains("--disable-gpu")
                .doesNotContain("--single-process")
                .doesNotContain("--no-zygote")
                .doesNotContain("--disable-features=site-per-process")
                .contains("--window-size=1800,3200")
                .contains("--force-device-scale-factor=1")
                .contains("--no-sandbox")
                // INVARIANT: these flags would enable local file reads and must never be present.
                .doesNotContain("--allow-file-access-from-files")
                .doesNotContain("--disable-web-security");

        // Exactly ONE --js-flags argument: Chromium keeps only the LAST occurrence, so a
        // second one added later would silently discard the V8 heap cap.
        assertThat(args.stream().filter(arg -> arg.startsWith("--js-flags=")).count()).isEqualTo(1);

        // The capability the ENTIRE gate evidence chain rides on: without BROWSER at SEVERE
        // the console gate silently sees zero script errors on every render, and without
        // PERFORMANCE at ALL the network-event replay has nothing to replay. (The performance
        // leg fails loudly when the log type is missing; the console leg would not.)
        assertThat(capabilities)
                .containsEntry("goog:loggingPrefs", Map.of("browser", "SEVERE", "performance", "ALL"));
    }

    @Test
    @DisplayName("should omit --no-sandbox when the OS sandbox is enabled (opt-in)")
    void shouldOmitNoSandbox_whenSandboxEnabled() {
        // Opt-in hardened posture (EFORM_RENDER_SANDBOX=true -> unsandboxed=false): keep Chromium's OS
        // sandbox, so --no-sandbox must be absent. Assert the args are actually populated first so
        // doesNotContain cannot pass vacuously (SonarCloud S5841).
        BrowserOptions options = EFormBrowserPdfService.buildBrowserOptions(null, false, "http://127.0.0.1:8080");

        @SuppressWarnings("unchecked")
        Map<String, Object> chromeOptions = (Map<String, Object>) options.asMap().get("goog:chromeOptions");
        @SuppressWarnings("unchecked")
        List<String> args = (List<String>) chromeOptions.get("args");
        assertThat(args).isNotEmpty();
        assertThat(args).doesNotContain("--no-sandbox");
    }

    @Test
    @DisplayName("should default to unsandboxed when EFORM_RENDER_SANDBOX is unset")
    void shouldDefaultToUnsandboxed_whenSandboxEnvVarUnset() {
        // The renderer is unsandboxed by default so it starts out of the box where Chromium's sandbox
        // cannot initialize (root / no user namespaces). The OS sandbox is opt-in via EFORM_RENDER_SANDBOX.
        // The test JVM has no such env var, so sandboxEnabled() must report false.
        assertThat(EFormBrowserPdfService.sandboxEnabled()).isFalse();
    }

    @Test
    @DisplayName("should bound session creation well below the per-command render budget so a doomed launch fails fast")
    void shouldBoundDriverStart_belowRenderBudget() {
        // A doomed browser launch is bounded by DRIVER_START_TIMEOUT (a dedicated watchdog on session
        // creation), which must be shorter than the per-command read budget so it fails fast instead of
        // waiting chromedriver's internal ~60s browser-start timeout and stacking across the fax flow.
        assertThat(EFormBrowserPdfService.DRIVER_START_TIMEOUT)
                .isPositive()
                .isLessThan(EFormBrowserPdfService.WEBDRIVER_COMMAND_READ_TIMEOUT);
    }

    @Test
    @DisplayName("should reject a base URL carrying user-info, query, or fragment components")
    void shouldRejectBaseUrl_withUserInfoQueryOrFragment() {
        // Servlet paths are appended verbatim to the base; a query/fragment would swallow them
        // and fail every render far from the misconfiguration.
        assertThatThrownBy(() -> EFormBrowserPdfService.validateRendererBaseUrl("http://127.0.0.1:8080/carlos?x=1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("user-info, query, or fragment");
        assertThatThrownBy(() -> EFormBrowserPdfService.validateRendererBaseUrl("http://127.0.0.1/carlos#frag"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("user-info, query, or fragment");
        assertThatThrownBy(() -> EFormBrowserPdfService.validateRendererBaseUrl("http://user:pass@127.0.0.1/carlos"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("user-info, query, or fragment");
        // The path component (the context path) must stay allowed.
        assertThat(EFormBrowserPdfService.validateRendererBaseUrl("http://127.0.0.1:8080/carlos"))
                .isEqualTo("http://127.0.0.1:8080/carlos");
    }

    @Test
    @DisplayName("should detect PDF magic bytes for the rendered output gate")
    void shouldDetectPdfMagicBytes_forRenderedOutputGate(@TempDir Path dir) throws IOException {
        Path pdf = dir.resolve("ok.pdf");
        Files.write(pdf, "%PDF-1.7 rest".getBytes(StandardCharsets.US_ASCII));
        Path notPdf = dir.resolve("bad.pdf");
        Files.write(notPdf, new byte[] {1, 2, 3, 4, 5});
        Path tooShort = dir.resolve("short.pdf");
        Files.write(tooShort, "%PD".getBytes(StandardCharsets.US_ASCII));

        // The success gate must reject a nonempty-but-garbage output (a crashed assembly, a
        // stray file) instead of handing it to the fax/eDoc pipeline; an unreadable path is
        // equally a failed render, never an exception.
        assertThat(EFormBrowserPdfService.hasPdfMagicBytes(pdf)).isTrue();
        assertThat(EFormBrowserPdfService.hasPdfMagicBytes(notPdf)).isFalse();
        assertThat(EFormBrowserPdfService.hasPdfMagicBytes(tooShort)).isFalse();
        assertThat(EFormBrowserPdfService.hasPdfMagicBytes(dir.resolve("absent.pdf"))).isFalse();
    }

    @Test
    @DisplayName("should never chain a raw WebDriver cause into the Chromium startup failure")
    void shouldNotChainRawWebDriverCause_intoChromiumStartupFailure() {
        // The raw WebDriver throwable can embed local filesystem paths; a downstream handler
        // that logs the chain would re-emit them unredacted. createDriver's catch throws this
        // factory's exception, so pinning cause-lessness here pins the PHI-safe logging contract
        // against a well-meaning future "preserve the cause for debugging" edit.
        assertThat(EFormBrowserPdfService.chromiumStartupFailure(false))
                .hasNoCause()
                .hasMessageContaining("sandboxed");
        assertThat(EFormBrowserPdfService.chromiumStartupFailure(true))
                .hasNoCause()
                .hasMessageContaining("Chromium renderer");
    }

    @Test
    @DisplayName("should bypass the dead proxy only for the exact render origin, disabling the implicit loopback exemption")
    void shouldScopeProxyBypass_toExactRenderOrigin() {
        // "<-loopback>" is load-bearing: without it Chromium's implicit bypass rules exempt EVERY
        // loopback host and port from the dead proxy, so the explicit entries were advisory only.
        // Its position is load-bearing too: the sentinel must precede the explicit entry, or the
        // subtraction removes that entry as well and dead-proxies the render origin itself
        // (verified empirically against Chromium 148).
        assertThat(EFormBrowserPdfService.proxyBypassListFor("http://127.0.0.1:8080"))
                .isEqualTo("<-loopback>;127.0.0.1:8080");
        // Default ports are made explicit so other loopback ports never match the bypass.
        assertThat(EFormBrowserPdfService.proxyBypassListFor("http://localhost"))
                .isEqualTo("<-loopback>;localhost:80");
        assertThat(EFormBrowserPdfService.proxyBypassListFor("https://[::1]:8443"))
                .isEqualTo("<-loopback>;[::1]:8443");
        assertThat(EFormBrowserPdfService.proxyBypassListFor("https://127.0.0.1"))
                .isEqualTo("<-loopback>;127.0.0.1:443");
    }

    @Test
    @DisplayName("should classify request URLs against the allowed loopback origin")
    void shouldClassifyRequestUrls_againstAllowedOrigin() {
        String allowedOrigin = EFormBrowserPdfService.originOf("http://127.0.0.1:8080/carlos");

        assertThat(EFormBrowserPdfService.isDisallowedRendererRequestUrl(
                "http://127.0.0.1:8080/carlos/EFormImageViewForPdfGenerationServlet?imagefile=a.png", allowedOrigin)).isFalse();
        assertThat(EFormBrowserPdfService.isDisallowedRendererRequestUrl(
                "data:image/png;base64,AAAA", allowedOrigin)).isFalse();
        assertThat(EFormBrowserPdfService.isDisallowedRendererRequestUrl(
                "about:blank", allowedOrigin)).isFalse();
        assertThat(EFormBrowserPdfService.isDisallowedRendererRequestUrl(
                "https://evil.example/exfil?x=1", allowedOrigin)).isTrue();
        assertThat(EFormBrowserPdfService.isDisallowedRendererRequestUrl(
                "http://127.0.0.1:9999/other-port", allowedOrigin)).isTrue();
        assertThat(EFormBrowserPdfService.isDisallowedRendererRequestUrl(
                "http://10.0.0.5/internal", allowedOrigin)).isTrue();
    }

    @Test
    @DisplayName("should fail closed on local-file and other non-web schemes")
    void shouldFailClosed_onLocalFileAndOtherNonWebSchemes() {
        String allowedOrigin = EFormBrowserPdfService.originOf("http://127.0.0.1:8080/carlos");

        assertThat(EFormBrowserPdfService.isDisallowedRendererRequestUrl(
                "file:///etc/passwd", allowedOrigin)).isTrue();
        assertThat(EFormBrowserPdfService.isDisallowedRendererRequestUrl(
                "file:///var/lib/CarlosDocument/secret.pdf", allowedOrigin)).isTrue();
        assertThat(EFormBrowserPdfService.isDisallowedRendererRequestUrl(
                "filesystem:http://127.0.0.1:8080/temporary/x", allowedOrigin)).isTrue();
        assertThat(EFormBrowserPdfService.isDisallowedRendererRequestUrl(
                "chrome://settings", allowedOrigin)).isTrue();
        assertThat(EFormBrowserPdfService.isDisallowedRendererRequestUrl(
                "view-source:http://127.0.0.1:8080/carlos", allowedOrigin)).isTrue();
        assertThat(EFormBrowserPdfService.isDisallowedRendererRequestUrl(
                "ftp://127.0.0.1/x", allowedOrigin)).isTrue();
    }

    @Test
    @DisplayName("should normalize default ports when computing request origins")
    void shouldNormalizeDefaultPorts_whenComputingOrigins() {
        assertThat(EFormBrowserPdfService.originOf("http://127.0.0.1/x"))
                .isEqualTo(EFormBrowserPdfService.originOf("http://127.0.0.1:80/y"));
        assertThat(EFormBrowserPdfService.originOf("https://127.0.0.1/x"))
                .isEqualTo(EFormBrowserPdfService.originOf("https://127.0.0.1:443/y"));
        assertThat(EFormBrowserPdfService.originOf("not a url")).isNull();
    }

    @Test
    @DisplayName("should sweep stale dirs and long-orphaned output PDFs, keeping fresh and recently-returned artifacts")
    void shouldSweepStaleRendererArtifacts_keepingFreshOnes() throws IOException {
        Path root = Files.createTempDirectory("eform-browser-render-sweep-root-");
        Path staleDir = Files.createDirectory(root.resolve("eform-browser-render-stale123"));
        Path orphanedOutputPdf = Files.createFile(root.resolve("eform-browser-render-orphan.pdf"));
        Path recentOutputPdf = Files.createFile(root.resolve("eform-browser-render-recent.pdf"));
        Path freshDir = Files.createDirectory(root.resolve("eform-browser-render-fresh123"));
        Path unrelated = Files.createFile(root.resolve("keepme.txt"));
        try {
            // Older than the 1h dir window but within the 24h output window.
            FileTime twoHoursOld = FileTime.fromMillis(System.currentTimeMillis() - Duration.ofHours(2).toMillis());
            // Older than the 24h output window — clearly orphaned by a caller that never cleaned up.
            FileTime twoDaysOld = FileTime.fromMillis(System.currentTimeMillis() - Duration.ofHours(48).toMillis());
            Files.setLastModifiedTime(staleDir, twoHoursOld);
            Files.setLastModifiedTime(recentOutputPdf, twoHoursOld);
            Files.setLastModifiedTime(orphanedOutputPdf, twoDaysOld);

            EFormBrowserPdfService.sweepStaleRendererRoots(root);

            assertThat(Files.exists(staleDir)).as("stale render capture dir removed").isFalse();
            // A caller-owned output is reclaimed only long past any request lifetime, never while
            // a workflow could still hold it.
            assertThat(Files.exists(orphanedOutputPdf)).as("output orphaned past 24h swept").isFalse();
            assertThat(Files.exists(recentOutputPdf)).as("recently-returned output pdf kept").isTrue();
            assertThat(Files.exists(freshDir)).as("fresh render dir kept").isTrue();
            assertThat(Files.exists(unrelated)).as("unrelated file kept").isTrue();
        } finally {
            Files.deleteIfExists(staleDir);
            Files.deleteIfExists(orphanedOutputPdf);
            Files.deleteIfExists(recentOutputPdf);
            Files.deleteIfExists(freshDir);
            Files.deleteIfExists(unrelated);
            Files.deleteIfExists(root);
        }
    }

    @Test
    @DisplayName("should convert script page-geometry maps into typed page sizes")
    void shouldConvertScriptGeometryMaps_toPageSizes() throws PDFGenerationException {
        List<EFormBrowserPdfService.PageSize> sizes = EFormBrowserPdfService.readPageSizes(List.of(
                Map.of("id", "page1", "width", 1650L, "height", 2200.5d),
                // A zero-area measured box is skipped (that page falls back to Chromium default paper).
                Map.of("id", "page2", "width", 1650L, "height", 0L)));

        assertThat(sizes).hasSize(1);
        assertThat(sizes.get(0).id()).isEqualTo("page1");
        assertThat(sizes.get(0).width()).isEqualTo(1650d);
        assertThat(sizes.get(0).height()).isEqualTo(2200.5d);
    }

    @Test
    @DisplayName("should accept an empty geometry list for a free-flow form")
    void shouldAcceptEmptyGeometry_forFreeFlowForm() throws PDFGenerationException {
        assertThat(EFormBrowserPdfService.readPageSizes(List.of())).isEmpty();
    }

    @Test
    @DisplayName("should reject unexpected page-geometry payload shapes from the page script")
    void shouldRejectUnexpectedGeometryPayload_fromPageScript() {
        assertThatThrownBy(() -> EFormBrowserPdfService.readPageSizes("not-a-list"))
                .isInstanceOf(PDFGenerationException.class);
        assertThatThrownBy(() -> EFormBrowserPdfService.readPageSizes(List.of(Map.of("id", "page1", "width", "NaN"))))
                .isInstanceOf(PDFGenerationException.class);
    }

    @Test
    @DisplayName("should reject a page with non-finite geometry")
    void shouldRejectPage_whenGeometryNonFinite() {
        assertThatThrownBy(() -> EFormBrowserPdfService.readPageSizes(List.of(
                Map.of("id", "page1", "width", Double.NaN, "height", 100d))))
                .isInstanceOf(PDFGenerationException.class);
        assertThatThrownBy(() -> EFormBrowserPdfService.readPageSizes(List.of(
                Map.of("id", "page1", "width", 100d, "height", Double.POSITIVE_INFINITY))))
                .isInstanceOf(PDFGenerationException.class);
    }

    @Test
    @DisplayName("should reject a page that exceeds the maximum page dimension")
    void shouldRejectPage_whenDimensionExceedsCap() {
        assertThatThrownBy(() -> EFormBrowserPdfService.readPageSizes(List.of(
                Map.of("id", "page1", "width", 999_999L, "height", 100L))))
                .isInstanceOf(PDFGenerationException.class);
    }

    @Test
    @DisplayName("should reject a form with more pages than the safe page cap")
    void shouldRejectForm_whenPageCountExceedsCap() {
        List<Map<String, Object>> tooMany = java.util.Collections.nCopies(201,
                Map.of("id", "page1", "width", 816L, "height", 1056L));
        assertThatThrownBy(() -> EFormBrowserPdfService.readPageSizes(tooMany))
                .isInstanceOf(PDFGenerationException.class);
    }

    @Test
    @DisplayName("should count disallowed origins and take the first document status from network events")
    void shouldScanNetworkEvents_forGateDecisions() {
        String allowedOrigin = EFormBrowserPdfService.originOf("http://127.0.0.1:8080/carlos");
        List<String> rawEntries = List.of(
                cdpMessage("Network.requestWillBeSent", "\"request\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormViewForPdfGenerationServlet?fdid=1\"}"),
                cdpMessage("Network.responseReceived", "\"type\":\"Document\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormViewForPdfGenerationServlet?fdid=1\",\"status\":200}"),
                // Later Document events belong to iframes and must not overwrite the main status.
                cdpMessage("Network.responseReceived", "\"type\":\"Document\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/signature\",\"status\":404}"),
                cdpMessage("Network.requestWillBeSent", "\"request\":{\"url\":\"https://evil.example/exfil\"}"),
                cdpMessage("Network.requestWillBeSent", "\"request\":{\"url\":\"data:image/png;base64,AAAA\"}"),
                "not-json");

        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(rawEntries, allowedOrigin);

        assertThat(scan.disallowedRequests()).isEqualTo(1);
        assertThat(scan.mainDocumentStatus()).isEqualTo(200);
        // The later 404'd iframe Document is not the main document; it is a same-origin (CARLOS)
        // visual/structural asset — the signature frame — so it counts as a CRITICAL failure (our
        // EMR failed to serve the form's own content), not an advisory one.
        assertThat(scan.failedCriticalSubresources()).isEqualTo(1);
        assertThat(scan.failedSubresources()).isZero();
        // The "not-json" entry is evidence the replay could not account for; it must be counted,
        // not silently skipped, so the gate can fail closed on truncated evidence.
        assertThat(scan.parseFailures()).isEqualTo(1);
    }

    @Test
    @DisplayName("should count renderer write attempts while allowing only GET and HEAD")
    void shouldCountNonReadRequests_whenScanningRendererNetworkEvents() {
        String allowedOrigin = EFormBrowserPdfService.originOf("http://127.0.0.1:8080/carlos");
        List<String> rawEntries = List.of(
                cdpMessage("Network.requestWillBeSent",
                        "\"request\":{\"url\":\"http://127.0.0.1:8080/carlos/render\",\"method\":\"GET\"}"),
                cdpMessage("Network.requestWillBeSent",
                        "\"request\":{\"url\":\"http://127.0.0.1:8080/carlos/form.css\",\"method\":\"HEAD\"}"),
                cdpMessage("Network.requestWillBeSent",
                        "\"request\":{\"url\":\"http://127.0.0.1:8080/carlos/eform/save\",\"method\":\"POST\"}"),
                cdpMessage("Network.requestWillBeSent",
                        "\"request\":{\"url\":\"https://evil.example/exfil\",\"method\":\"PUT\"}"));

        EFormBrowserPdfService.NetworkGateScan scan =
                EFormBrowserPdfService.scanNetworkEvents(rawEntries, allowedOrigin);

        assertThat(scan.nonReadRequests()).isEqualTo(2);
    }

    @Test
    @DisplayName("should require the exact renderer URL and validate interaction evidence")
    void shouldRequireExactRendererUrl_andValidInteractionCount() throws Exception {
        String expected = "http://127.0.0.1:8080/carlos/EFormViewForPdfGenerationServlet"
                + "?fdid=1&browserRender=true&renderToken=secret";

        assertThat(EFormBrowserPdfService.isExpectedRendererUrl(expected, expected)).isTrue();
        assertThat(EFormBrowserPdfService.isExpectedRendererUrl(
                "http://127.0.0.1:8080/carlos/other?fdid=1", expected)).isFalse();
        assertThat(EFormBrowserPdfService.isExpectedRendererUrl(
                expected + "&unexpected=true", expected)).isFalse();
        assertThat(EFormBrowserPdfService.readContainedInteractionCount(4L)).isEqualTo(4);
        assertThatThrownBy(() -> EFormBrowserPdfService.readContainedInteractionCount(-1L))
                .isInstanceOf(PDFGenerationException.class);
        assertThatThrownBy(() -> EFormBrowserPdfService.readContainedInteractionCount("4"))
                .isInstanceOf(PDFGenerationException.class);
    }

    @Test
    @DisplayName("should classify a failed self-URL image fetch as advisory for the empty-src idiom")
    void shouldClassifySelfUrlImageFailure_asAdvisory() {
        // Legacy corpus forms carry <img src=""> placeholders (JS-populated signature stamps); an
        // empty src resolves to the page's own URL, and the single-use render token has already been
        // consumed by the navigation, so this self-fetch always fails — but it is not real form
        // content failing, so it must be advisory, never a missing-content signal.
        String allowedOrigin = EFormBrowserPdfService.originOf("http://127.0.0.1:8080/carlos");
        String mainDocUrl = "http://127.0.0.1:8080/carlos/EFormViewForPdfGenerationServlet?fdid=1";
        List<String> rawEntries = List.of(
                cdpMessage("Network.responseReceived", "\"type\":\"Document\",\"response\":{\"url\":\"" + mainDocUrl + "\",\"status\":200}"),
                cdpMessage("Network.responseReceived", "\"type\":\"Image\",\"response\":{\"url\":\"" + mainDocUrl + "\",\"status\":403}"));

        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(rawEntries, allowedOrigin);

        assertThat(scan.mainDocumentStatus()).isEqualTo(200);
        assertThat(scan.failedCriticalSubresources()).isZero();
        assertThat(scan.failedSubresources()).isEqualTo(1);
        assertThat(scan.duplicateScriptFailureUrls()).isEmpty();
    }

    @Test
    @DisplayName("should count failed render-critical subresources from both CDP failure legs")
    void shouldCountFailedSubresources_forHttpErrorAndConnectionFailures() {
        String allowedOrigin = EFormBrowserPdfService.originOf("http://127.0.0.1:8080/carlos");
        List<String> rawEntries = List.of(
                cdpMessage("Network.responseReceived", "\"type\":\"Document\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormViewForPdfGenerationServlet?fdid=1\",\"status\":200}"),
                // A 404'd same-origin form background arrives as an HTTP error response, not
                // loadingFailed. It is a CARLOS-served Image → counts as a CRITICAL subresource.
                cdpMessage("Network.responseReceived", "\"type\":\"Image\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormImageViewForPdfGenerationServlet?imagefile=bg.png\",\"status\":404}"),
                // Connection-level failures carry no URL, so a render-critical failure must be
                // reported as potentially incomplete.
                cdpMessage("Network.loadingFailed", "\"type\":\"Image\",\"errorText\":\"net::ERR_CONNECTION_REFUSED\",\"canceled\":false"),
                // Benign: canceled loads are navigation aborts, not broken content.
                cdpMessage("Network.loadingFailed", "\"type\":\"Image\",\"errorText\":\"net::ERR_ABORTED\",\"canceled\":true"),
                // Benign: Chrome's own speculative requests (favicon etc.) are typed Other.
                cdpMessage("Network.responseReceived", "\"type\":\"Other\",\"response\":{\"url\":\"http://127.0.0.1:8080/favicon.ico\",\"status\":404}"),
                cdpMessage("Network.loadingFailed", "\"type\":\"Other\",\"errorText\":\"net::ERR_FAILED\",\"canceled\":false"),
                // Healthy subresource: not counted.
                cdpMessage("Network.responseReceived", "\"type\":\"Script\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormImageViewForPdfGenerationServlet?imagefile=form.js\",\"mimeType\":\"application/javascript\",\"status\":200}"));

        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(rawEntries, allowedOrigin);

        assertThat(scan.mainDocumentStatus()).isEqualTo(200);
        assertThat(scan.disallowedRequests()).isZero();
        // Both failures can remove visible clinical content, even when a connection-level event
        // does not carry a URL that can be attributed to an origin.
        assertThat(scan.failedCriticalSubresources()).isEqualTo(2);
        assertThat(scan.failedSubresources()).isZero();
    }

    @Test
    @DisplayName("should treat failed stylesheets and fonts as advisory rather than missing content")
    void shouldTreatPresentationResources_asAdvisoryFailures() {
        String allowedOrigin = EFormBrowserPdfService.originOf("http://127.0.0.1:8080/carlos");
        List<String> rawEntries = List.of(
                cdpMessage("Network.responseReceived", "\"type\":\"Document\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormViewForPdfGenerationServlet?fdid=1\",\"status\":200}"),
                // An icon-font stylesheet the corpus references relative to the viewer base. Losing it
                // restyles the letter; it does not remove any clinical statement from it, so it must
                // NOT withhold the document from the clinician.
                cdpMessage("Network.responseReceived", "\"type\":\"Stylesheet\",\"response\":{\"url\":\"http://127.0.0.1:8080/css/fontawesome-all.min.css\",\"status\":404}"),
                cdpMessage("Network.loadingFailed", "\"type\":\"Font\",\"errorText\":\"net::ERR_CONNECTION_REFUSED\",\"canceled\":false"),
                // Content-bearing failures in the same scan must still block.
                cdpMessage("Network.responseReceived", "\"type\":\"Image\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormImageViewForPdfGenerationServlet?imagefile=bg.png\",\"status\":404}"));

        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(rawEntries, allowedOrigin);

        // Only the missing background image is content; the stylesheet and font are advisory.
        assertThat(scan.failedCriticalSubresources()).isEqualTo(1);
        assertThat(scan.failedSubresources()).isEqualTo(2);
    }

    @Test
    @DisplayName("should treat a containment-blocked off-origin asset as advisory, not missing content")
    void shouldTreatContainmentBlockedAsset_asAdvisoryFailure() {
        // A real corpus form (Saphnelo PSP) embeds a Creative Commons licence badge from
        // i.creativecommons.org. The renderer blocks off-origin fetches by design, so that image can
        // NEVER load here — the failure is proof containment worked, not evidence that clinical
        // content went missing. Blocking the PDF for a decorative third-party badge withholds an
        // otherwise complete clinical record from the clinician.
        String allowedOrigin = EFormBrowserPdfService.originOf("http://127.0.0.1:8080/carlos");
        List<String> rawEntries = List.of(
                cdpMessage("Network.responseReceived", "\"type\":\"Document\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormViewForPdfGenerationServlet?fdid=1\",\"status\":200}"),
                cdpMessage("Network.requestWillBeSent", "\"requestId\":\"CC-1\",\"request\":{\"url\":\"http://i.creativecommons.org/l/by-sa/3.0/80x15.png\",\"method\":\"GET\"}"),
                cdpMessage("Network.loadingFailed", "\"requestId\":\"CC-1\",\"type\":\"Image\",\"errorText\":\"net::ERR_BLOCKED_BY_CLIENT\",\"canceled\":false"));

        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(rawEntries, allowedOrigin);

        assertThat(scan.failedCriticalSubresources()).as("must not block the document").isZero();
        assertThat(scan.failedSubresources()).as("still reported as advisory").isEqualTo(1);
        // The off-origin attempt remains separately visible to the operator.
        assertThat(scan.disallowedRequests()).isEqualTo(1);
    }

    @Test
    @DisplayName("should still block when a same-origin image fails, however the off-origin rule reads")
    void shouldStillBlock_whenSameOriginImageFails() {
        // The narrowness is the point. A same-origin image genuinely should have loaded, and a
        // missing scanned background is exactly the catastrophic case this gate exists for.
        String allowedOrigin = EFormBrowserPdfService.originOf("http://127.0.0.1:8080/carlos");
        List<String> rawEntries = List.of(
                cdpMessage("Network.responseReceived", "\"type\":\"Document\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormViewForPdfGenerationServlet?fdid=1\",\"status\":200}"),
                cdpMessage("Network.requestWillBeSent", "\"requestId\":\"BG-1\",\"request\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormImageViewForPdfGenerationServlet?imagefile=bg.png\",\"method\":\"GET\"}"),
                cdpMessage("Network.loadingFailed", "\"requestId\":\"BG-1\",\"type\":\"Image\",\"errorText\":\"net::ERR_FAILED\",\"canceled\":false"));

        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(rawEntries, allowedOrigin);

        assertThat(scan.failedCriticalSubresources()).as("a missing same-origin background still blocks").isEqualTo(1);
        assertThat(scan.failedSubresources()).isZero();
    }

    @Test
    @DisplayName("should treat a failed duplicate reference as advisory when the same file also loaded")
    void shouldTreatDuplicateReference_asAdvisoryWhenSameFileLoaded() {
        // Much of the shared-eForm corpus references each asset twice on purpose: once bare, so the
        // form opens off a local disk, and once through ${oscar_image_path} so it resolves when
        // served. Over HTTP the bare reference 404s by design. Measured on the Greig Ultrasound
        // Requisition: /carlos/onBodyLoad_Oct2018.js 404 alongside
        // EFormImageViewForPdfGenerationServlet?imagefile=onBodyLoad_Oct2018.js 200 — the script was
        // present and executing, yet the render was blocked for "missing content".
        String allowedOrigin = EFormBrowserPdfService.originOf("http://127.0.0.1:8080/carlos");
        List<String> rawEntries = List.of(
                cdpMessage("Network.responseReceived", "\"type\":\"Document\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormViewForPdfGenerationServlet?fdid=1\",\"status\":200}"),
                cdpMessage("Network.responseReceived", "\"type\":\"Script\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormImageViewForPdfGenerationServlet?imagefile=onBodyLoad_Oct2018.js\",\"mimeType\":\"application/javascript\",\"status\":200}"),
                cdpMessage("Network.responseReceived", "\"type\":\"Script\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/onBodyLoad_Oct2018.js\",\"status\":404}"));

        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(rawEntries, allowedOrigin);

        assertThat(scan.failedCriticalSubresources()).as("the file demonstrably loaded").isZero();
        assertThat(scan.failedSubresources()).as("still reported as advisory").isEqualTo(1);
        assertThat(scan.duplicateScriptFailureUrls()).containsExactly("http://127.0.0.1:8080/carlos/onBodyLoad_Oct2018.js");
        String mimeRefusal = "http://127.0.0.1:8080/carlos/EFormViewForPdfGenerationServlet 0:0 "
                + "Refused to execute script from 'http://127.0.0.1:8080/carlos/onBodyLoad_Oct2018.js' "
                + "because its MIME type ('text/html') is not executable, and strict MIME type checking is enabled.";
        assertThat(EFormBrowserPdfService.isResourceLoadConsoleEntry(
                mimeRefusal, scan.duplicateScriptFailureUrls())).isTrue();
        assertThat(EFormBrowserPdfService.isResourceLoadConsoleEntry(mimeRefusal, java.util.Set.of()))
                .as("a MIME refusal without a failed duplicate could hide a wrong 200 response")
                .isFalse();
        assertThat(EFormBrowserPdfService.isResourceLoadConsoleEntry(
                "Refused to execute script from 'data:' because its MIME type ('text/html') "
                        + "is not executable, and strict MIME type checking is enabled.",
                scan.duplicateScriptFailureUrls())).isFalse();
        EFormBrowserPdfService.NetworkGateScan imageOnly = EFormBrowserPdfService.scanNetworkEvents(
                List.of(
                        responseReceivedJson("Document", MAIN_DOC_URL, 200),
                        responseReceivedJson("Image",
                                "http://127.0.0.1:8080/carlos/EFormImageViewForPdfGenerationServlet"
                                        + "?imagefile=onBodyLoad_Oct2018.js", 200),
                        responseReceivedJson("Script",
                                "http://127.0.0.1:8080/carlos/onBodyLoad_Oct2018.js", 404)),
                allowedOrigin);
        assertThat(imageOnly.failedCriticalSubresources()).as("an image cannot prove a script loaded").isEqualTo(1);
        assertThat(imageOnly.duplicateScriptFailureUrls())
                .as("an image with the same name does not prove the script executed")
                .isEmpty();
    }

    @Test
    @DisplayName("should treat a duplicate reference as advisory even when the failure is scanned first")
    void shouldTreatDuplicateReference_asAdvisoryWhenFailureScannedFirst() {
        // The events are replayed from a buffered performance log in arrival order, so the 404 can
        // precede the 200 for the same file. Classifying inline would make the verdict depend on
        // event ordering; this is the pin for the deferred second pass.
        String allowedOrigin = EFormBrowserPdfService.originOf("http://127.0.0.1:8080/carlos");
        List<String> rawEntries = List.of(
                cdpMessage("Network.responseReceived", "\"type\":\"Document\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormViewForPdfGenerationServlet?fdid=1\",\"status\":200}"),
                cdpMessage("Network.responseReceived", "\"type\":\"Image\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/bg.png\",\"status\":404}"),
                cdpMessage("Network.responseReceived", "\"type\":\"Image\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormImageViewForPdfGenerationServlet?imagefile=bg.png\",\"status\":200}"));

        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(rawEntries, allowedOrigin);

        assertThat(scan.failedCriticalSubresources()).isZero();
        assertThat(scan.failedSubresources()).isEqualTo(1);
        assertThat(scan.duplicateScriptFailureUrls()).isEmpty();
    }

    @Test
    @DisplayName("should still block a failed resource when no other request loaded that file")
    void shouldStillBlock_whenNoOtherRequestLoadedThatFile() {
        // The downgrade is narrow by construction: it needs an observed 2xx for the SAME filename.
        // A genuinely absent asset has no such response, so it keeps blocking — otherwise this
        // change would have quietly disabled the missing-background gate entirely.
        String allowedOrigin = EFormBrowserPdfService.originOf("http://127.0.0.1:8080/carlos");
        List<String> rawEntries = List.of(
                cdpMessage("Network.responseReceived", "\"type\":\"Document\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormViewForPdfGenerationServlet?fdid=1\",\"status\":200}"),
                cdpMessage("Network.responseReceived", "\"type\":\"Image\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormImageViewForPdfGenerationServlet?imagefile=other.png\",\"status\":200}"),
                cdpMessage("Network.responseReceived", "\"type\":\"Image\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormImageViewForPdfGenerationServlet?imagefile=bg.png\",\"status\":404}"));

        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(rawEntries, allowedOrigin);

        assertThat(scan.failedCriticalSubresources()).as("a different file loading proves nothing").isEqualTo(1);
    }

    @Test
    @DisplayName("should still block a failed stored signature when another signature loaded")
    void shouldStillBlock_whenAnotherStoredSignatureLoaded() {
        // Every stored signature has the same address but for its number, and a signature that failed is
        // missing from the document whatever else loaded.
        String signature = "http://127.0.0.1:8080/carlos/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=";
        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(List.of(
                responseReceivedJson("Document", MAIN_DOC_URL, 200),
                responseReceivedJson("Image", signature + "77", 200),
                responseReceivedJson("Image", signature + "78", 404)),
                EFormBrowserPdfService.originOf(GATE_BASE_URL));

        assertThat(scan.failedCriticalSubresources()).isEqualTo(1);
        assertThat(scan.failedSubresources()).isZero();
    }

    @Test
    @DisplayName("should not let a redirect license the downgrade of a failed reference")
    void shouldNotDowngrade_whenSameNameOnlyRedirected() {
        // A 302 is not a load, so it cannot license downgrading a failure for the same filename.
        // Both references here genuinely failed to deliver the asset — the redirect is now counted
        // as a failure in its own right — so the expected total is 2, and crucially neither is
        // softened to advisory.
        String allowedOrigin = EFormBrowserPdfService.originOf("http://127.0.0.1:8080/carlos");
        List<String> rawEntries = List.of(
                cdpMessage("Network.responseReceived", "\"type\":\"Document\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormViewForPdfGenerationServlet?fdid=1\",\"status\":200}"),
                cdpMessage("Network.responseReceived", "\"type\":\"Image\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/bg.png\",\"status\":302}"),
                cdpMessage("Network.responseReceived", "\"type\":\"Image\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormImageViewForPdfGenerationServlet?imagefile=bg.png\",\"status\":404}"));

        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(rawEntries, allowedOrigin);

        assertThat(scan.failedCriticalSubresources()).isEqualTo(2);
        assertThat(scan.failedSubresources()).as("neither reference is downgraded").isZero();
    }

    @Test
    @DisplayName("should correlate encoded duplicate images and scripts while preserving real failures")
    void shouldCorrelateEncodedDuplicates_whenQueryEncodesSpaceAsPlus() {
        String origin = "http://127.0.0.1:8080";
        List<String> entries = List.of(
                cdpMessage("Network.responseReceived", "\"type\":\"Document\",\"response\":{\"url\":\"" + origin + "/carlos/render\",\"status\":200}"),
                // Failure first: correlation must work independently of event ordering.
                cdpMessage("Network.responseReceived", "\"type\":\"Image\",\"response\":{\"url\":\"" + origin + "/carlos/scan%20(1).png\",\"status\":404}"),
                cdpMessage("Network.responseReceived", "\"type\":\"Image\",\"response\":{\"url\":\"" + origin + "/carlos/eform/displayImage?imagefile=scan+(1).png\",\"status\":200}"),
                cdpMessage("Network.requestWillBeSent", "\"requestId\":\"script\",\"request\":{\"url\":\"" + origin + "/carlos/clinic%20%5B1%5D.js\",\"method\":\"GET\"}"),
                cdpMessage("Network.loadingFailed", "\"requestId\":\"script\",\"type\":\"Script\",\"canceled\":false"),
                cdpMessage("Network.responseReceived", "\"type\":\"Script\",\"response\":{\"url\":\"" + origin + "/carlos/eform/displayImage?imagefile=clinic%20%5B1%5D.js\",\"mimeType\":\"application/javascript\",\"status\":200}"));
        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(entries, origin);
        assertThat(scan.failedCriticalSubresources()).isZero();
        assertThat(scan.failedSubresources()).isEqualTo(2);
        assertThat(scan.duplicateScriptFailureUrls()).containsExactly(origin + "/carlos/clinic%20%5B1%5D.js");
        String refusal = "Refused to execute script from '" + origin + "/carlos/clinic%20%5B1%5D.js' "
                + "because its MIME type ('text/html') is not executable, and strict MIME type checking is enabled.";
        assertThat(EFormBrowserPdfService.isResourceLoadConsoleEntry(refusal, scan.duplicateScriptFailureUrls())).isTrue();
        assertThat(EFormBrowserPdfService.isResourceLoadConsoleEntry(refusal, java.util.Set.of())).isFalse();

        List<String> missing = new java.util.ArrayList<>(entries);
        missing.add(cdpMessage("Network.responseReceived", "\"type\":\"Image\",\"response\":{\"url\":\"" + origin + "/carlos/scan%20(2).png\",\"status\":404}"));
        // A literal path '+' is not the space in the loaded query filename.
        missing.add(cdpMessage("Network.responseReceived", "\"type\":\"Image\",\"response\":{\"url\":\"" + origin + "/carlos/scan+(1).png\",\"status\":404}"));
        missing.add(cdpMessage("Network.responseReceived", "\"type\":\"Image\",\"response\":{\"url\":\"" + origin + "/carlos/scan%ZZ.png\",\"status\":404}"));
        EFormBrowserPdfService.NetworkGateScan blocked = EFormBrowserPdfService.scanNetworkEvents(missing, origin);
        assertThat(blocked.failedCriticalSubresources()).isEqualTo(3);
        assertThat(blocked.failedSubresources()).isEqualTo(2);
    }

    @Test
    @DisplayName("should decode path filenames once, preserve pluses and reject malformed escapes")
    void shouldDecodePathBasename_withSingleDecodeAndLiteralPluses() {
        String base = "http://127.0.0.1:8080/carlos/";
        assertThat(EFormBrowserPdfService.resourceBasename(base + "scan%20%5B1%5D.png?ignored=1#fragment"))
                .isEqualTo("scan [1].png");
        assertThat(EFormBrowserPdfService.resourceBasename(base + "scan+1.png")).isEqualTo("scan+1.png");
        assertThat(EFormBrowserPdfService.resourceBasename(base + "scan%2B1.png")).isEqualTo("scan+1.png");
        assertThat(EFormBrowserPdfService.resourceBasename(base + "scan%2520.png")).isEqualTo("scan%20.png");
        assertThat(EFormBrowserPdfService.resourceBasename(base + "displayImage?imagefile=scan%2520.png"))
                .isEqualTo("scan%20.png");
        assertThat(EFormBrowserPdfService.resourceBasename(base + "displayImage?image%66ile=scan%2B1.png"))
                .isEqualTo("scan+1.png");
        assertThat(EFormBrowserPdfService.resourceBasename(base + "scan%ZZ.png")).isNull();
        assertThat(EFormBrowserPdfService.resourceBasename(base + "displayImage?imagefile=scan%ZZ.png")).isNull();
        assertThat(EFormBrowserPdfService.resourceBasename(base + "path%2Fscan.png")).isNull();
        assertThat(EFormBrowserPdfService.resourceBasename(base + "path%5Cscan.png")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing%2Flogo.png", "missing%5Clogo.png", "missing/logo.png", ""})
    @DisplayName("should keep invalid query filenames critical even when the basename loaded")
    void shouldRejectInvalidQueryFilename_whenBasenameLoaded(String queryName) {
        String failedUrl = GATE_BASE_URL + "/logo.png?imagefile=" + queryName;
        assertThat(EFormBrowserPdfService.resourceBasename(failedUrl)).isNull();
        List<String> entries = List.of(
                responseReceivedJson("Document", MAIN_DOC_URL, 200),
                responseReceivedJson("Image", failedUrl, 404),
                responseReceivedJson("Image", GATE_BASE_URL + "/displayImage?imagefile=logo.png", 200));
        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(
                entries, EFormBrowserPdfService.originOf(GATE_BASE_URL));
        assertThat(scan.failedCriticalSubresources()).isEqualTo(1);
        assertThat(scan.failedSubresources()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"imagefile", "other=1&imagefile", "image%66ile", "image%66ile=",
            "imagefile=logo.png&imagefile=logo.png", "imagefile=logo.png&image%66ile=other.png",
            "imagefile=logo.png&imagefile", "image%ZZfile=logo.png"})
    @DisplayName("should reject malformed or ambiguous asset parameters before path fallback")
    void shouldRejectInvalidAssetParameters_beforePathFallback(String query) {
        String failedUrl = GATE_BASE_URL + "/logo.png?" + query;
        assertThat(EFormBrowserPdfService.resourceBasename(failedUrl)).isNull();
        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(List.of(
                responseReceivedJson("Document", MAIN_DOC_URL, 200),
                responseReceivedJson("Image", failedUrl, 404),
                responseReceivedJson("Image", GATE_BASE_URL + "/logo.png", 200)),
                EFormBrowserPdfService.originOf(GATE_BASE_URL));
        assertThat(scan.failedCriticalSubresources()).isEqualTo(1);
        assertThat(scan.failedSubresources()).isZero();
    }

    @ParameterizedTest
    @CsvSource({"Image,Script", "Image,Document", "Document,Image", "Media,Image", "Script,Image"})
    @DisplayName("should retain failed content when only a different resource type loaded")
    void shouldRetainMissingContent_whenAnotherResourceTypeLoaded(String failedType, String loadedType) {
        String failedUrl = GATE_BASE_URL + "/shared.js";
        List<String> entries = List.of(
                responseReceivedJson("Document", MAIN_DOC_URL, 200),
                responseReceivedJson(failedType, failedUrl, 404),
                cdpMessage("Network.requestWillBeSent", "\"requestId\":\"typed\",\"request\":{\"url\":\"" + failedUrl + "\",\"method\":\"GET\"}"),
                cdpMessage("Network.loadingFailed", "\"requestId\":\"typed\",\"type\":\"" + failedType + "\",\"canceled\":false"),
                responseReceivedJson(loadedType, GATE_BASE_URL + "/displayImage?imagefile=shared.js", 200, "text/javascript"));
        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(
                entries, EFormBrowserPdfService.originOf(GATE_BASE_URL));
        assertThat(scan.failedCriticalSubresources()).isEqualTo(2);
        assertThat(scan.failedSubresources()).isZero();
        assertThat(scan.duplicateScriptFailureUrls()).isEmpty();
    }

    @Test
    @DisplayName("should retain a failed clinical fetch even when another query on that route loaded")
    void shouldRetainClinicalFetchFailure_whenAnotherQuerySucceeds() {
        List<String> entries = List.of(
                responseReceivedJson("Document", MAIN_DOC_URL, 200),
                responseReceivedJson("XHR", GATE_BASE_URL + "/APCache?field=weight", 200),
                cdpMessage("Network.requestWillBeSent", "\"requestId\":\"clinical\",\"request\":{\"url\":\"" + GATE_BASE_URL + "/APCache?field=bp\",\"method\":\"GET\"}"),
                cdpMessage("Network.loadingFailed", "\"requestId\":\"clinical\",\"type\":\"XHR\",\"canceled\":false"));
        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(
                entries, EFormBrowserPdfService.originOf(GATE_BASE_URL));
        assertThat(scan.failedCriticalSubresources()).isEqualTo(1);
        assertThat(scan.failedSubresources()).isZero();
    }

    @Test
    @DisplayName("should match the imagefile parameter and the path segment as the same asset")
    void shouldResolveResourceBasename_fromQueryAndPath() {
        assertThat(EFormBrowserPdfService.resourceBasename(
                "http://127.0.0.1:8080/carlos/EFormImageViewForPdfGenerationServlet?imagefile=bg.png"))
                .isEqualTo("bg.png");
        assertThat(EFormBrowserPdfService.resourceBasename("http://127.0.0.1:8080/carlos/bg.png"))
                .isEqualTo("bg.png");
        // Percent-encoded names must compare equal to their on-disk form, or bracketed filenames
        // would never match their own successful load.
        assertThat(EFormBrowserPdfService.resourceBasename(
                "http://127.0.0.1:8080/carlos/eform/displayImage?imagefile=scan-1%5B1%5D.png"))
                .isEqualTo("scan-1[1].png");
        assertThat(EFormBrowserPdfService.resourceBasename(null)).isNull();
        assertThat(EFormBrowserPdfService.resourceBasename("")).isNull();
    }

    @Test
    @DisplayName("should fail closed on WebSocket and WebTransport egress attempts")
    void shouldFailClosed_onWebSocketAndWebTransportEgress() {
        String allowedOrigin = EFormBrowserPdfService.originOf("http://127.0.0.1:8080/carlos");
        List<String> rawEntries = List.of(
                cdpMessage("Network.webSocketCreated", "\"url\":\"wss://evil.example/exfil\""),
                cdpMessage("Network.webTransportCreated", "\"url\":\"https://evil.example/wt\""),
                // Even a WebSocket back to the app's own loopback port is fail-closed: the render
                // surface never opens one, so its presence is treated as an egress attempt.
                cdpMessage("Network.webSocketCreated", "\"url\":\"ws://127.0.0.1:8080/carlos/live\""),
                // A same-origin WebTransport uses an https: URL that WOULD pass the origin allowlist,
                // yet is still a live bidirectional egress channel — it must fail closed too.
                cdpMessage("Network.webTransportCreated", "\"url\":\"https://127.0.0.1:8080/carlos/wt\""));

        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(rawEntries, allowedOrigin);

        // WebSocket/WebTransport creations are tallied as live-channel attempts (an always-on hard
        // fail-closed signal), separate from off-origin HTTP, which is only advisory.
        assertThat(scan.liveChannelAttempts()).isEqualTo(4);
        assertThat(scan.disallowedRequests()).isZero();
    }

    @Test
    @DisplayName("should match the main document status when the base URL uses a default port")
    void shouldMatchMainDocumentStatus_withDefaultPortBaseUrl() {
        String allowedOrigin = EFormBrowserPdfService.originOf("http://127.0.0.1/carlos");
        List<String> rawEntries = List.of(
                cdpMessage("Network.responseReceived", "\"type\":\"Document\",\"response\":{\"url\":\"http://127.0.0.1/carlos/EFormViewForPdfGenerationServlet?fdid=1\",\"status\":200}"));

        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(rawEntries, allowedOrigin);

        assertThat(scan.mainDocumentStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("should report no main document status when only foreign documents responded")
    void shouldReportNoMainDocumentStatus_whenOnlyForeignDocumentsResponded() {
        String allowedOrigin = EFormBrowserPdfService.originOf("http://127.0.0.1:8080/carlos");
        List<String> rawEntries = List.of(
                cdpMessage("Network.responseReceived", "\"type\":\"Document\",\"response\":{\"url\":\"http://127.0.0.1:9999/other\",\"status\":200}"));

        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(rawEntries, allowedOrigin);

        assertThat(scan.mainDocumentStatus()).isNull();
        assertThat(scan.disallowedRequests()).isZero();
    }

    private static String cdpMessage(String method, String paramsJson) {
        return "{\"message\":{\"method\":\"" + method + "\",\"params\":{" + paramsJson + "}}}";
    }

    @Test
    @DisplayName("should pin the browser command and connection timeout defaults")
    void shouldPinTimeoutDefaults_forBrowserCommands() {
        assertThat(EFormBrowserPdfService.WEBDRIVER_COMMAND_READ_TIMEOUT.toSeconds()).isEqualTo(90);
        assertThat(EFormBrowserPdfService.WEBDRIVER_CONNECTION_TIMEOUT.toSeconds()).isEqualTo(10);
    }

    @Test
    @DisplayName("should keep the client read timeout above the in-band page-load and script timeouts")
    void shouldKeepReadTimeoutAboveInBandTimeouts_forDriverCommands() {
        // Invariant: a legitimate slow page must always hit the in-band timeout (which chromedriver
        // answers with a clean error) before the HTTP client gives up on the connection — otherwise
        // slow-but-successful renders would start failing with transport errors.
        assertThat(EFormBrowserPdfService.WEBDRIVER_COMMAND_READ_TIMEOUT)
                .isGreaterThan(EFormBrowserPdfService.PAGE_LOAD_TIMEOUT)
                .isGreaterThan(EFormBrowserPdfService.SCRIPT_TIMEOUT);
    }

    @Test
    @DisplayName("should classify only resource-load console entries as network-gated")
    void shouldClassifyResourceLoadConsoleEntries_forConsoleGateExclusion() {
        // Resource failures are handled type-aware by the network scan; the console gate must not
        // double-count them — headless Chrome's speculative /favicon.ico fetch 404s at the origin
        // root on every render, and counting that severe entry failed every real render.
        assertThat(EFormBrowserPdfService.isResourceLoadConsoleEntry(
                "http://127.0.0.1:8080/favicon.ico - Failed to load resource: the server responded with a status of 404 ()")).isTrue();
        assertThat(EFormBrowserPdfService.isResourceLoadConsoleEntry(
                "http://127.0.0.1:8080/carlos/x.png - Failed to load resource: net::ERR_CONNECTION_REFUSED")).isTrue();
        // JavaScript errors remain the console gate's job and must still fail the render.
        assertThat(EFormBrowserPdfService.isResourceLoadConsoleEntry(
                "http://127.0.0.1:8080/carlos/EFormViewForPdfGenerationServlet 12:3 Uncaught ReferenceError: loadSig is not defined")).isFalse();
        assertThat(EFormBrowserPdfService.isResourceLoadConsoleEntry(null)).isFalse();
    }

    @Test
    @DisplayName("should classify CSP containment notices as policy-blocked, not render failures")
    void shouldClassifyCspContainmentEntries_forConsoleGateExclusion() {
        // A CSP block is the render surface's own containment working (the content was refused,
        // fail-safe by construction); the normal viewer emits the identical notices while
        // displaying the form fine, so the render must not fail on them.
        assertThat(EFormBrowserPdfService.isPolicyContainmentConsoleEntry(
                "Loading plugin data from 'data:text/plain,x' violates the following Content Security Policy directive: \"object-src 'none'\". The action has been blocked.")).isTrue();
        assertThat(EFormBrowserPdfService.isPolicyContainmentConsoleEntry(
                "Uncaught TypeError: cannot read properties of undefined")).isFalse();
        assertThat(EFormBrowserPdfService.isPolicyContainmentConsoleEntry(null)).isFalse();
    }

    @Test
    @DisplayName("should fail the render when the performance log cannot be drained")
    void shouldFailRender_whenPerformanceLogUnavailable() {
        // The performance log is the ONLY detector for failed render-critical subresources (the
        // console gate delegates resource failures to it), so a drain fault must fail closed —
        // returning 0 would let a broken render pass every gate on truncated evidence.
        RenderBrowser driver = mock(RenderBrowser.class, RETURNS_DEEP_STUBS);
        when(driver.logs("performance"))
                .thenThrow(new IllegalStateException("perf log broke"));

        EFormBrowserPdfService service = new EFormBrowserPdfService();

        assertThatThrownBy(() -> service.drainPerformanceLog(driver, new java.util.ArrayList<>()))
                .isInstanceOf(PDFGenerationException.class)
                .hasMessageContaining("network activity");
    }

    @Test
    @DisplayName("should fail the render when the browser console log cannot be retrieved")
    void shouldFailRender_whenConsoleLogUnavailable() {
        // The console gate is the only defense against capturing a form whose background image
        // never painted; an unreadable console must fail closed, not pass with a zero count.
        RenderBrowser driver = mock(RenderBrowser.class, RETURNS_DEEP_STUBS);
        when(driver.logs("browser"))
                .thenThrow(new IllegalStateException("log retrieval broke"));

        EFormBrowserPdfService service = new EFormBrowserPdfService();

        assertThatThrownBy(() -> service.enforceRenderGates(
                driver, List.of(), 200, "http://127.0.0.1:8080/carlos", 42, new java.util.ArrayList<>()))
                .isInstanceOf(PDFGenerationException.class)
                .hasMessageContaining("console error state");
    }

    // ---------------------------------------------------------------------------------------------
    // enforceRenderGates rejection coverage: each fail-closed reason exercised in isolation. The
    // CDP performance entries are raw JSON strings shaped exactly as scanNetworkEvents/
    // parsePerformanceMessage parse them ({"message":{"method":...,"params":{...}}}), wrapped in
    // LogEntry the way renderWithSlot collects them, and the browser console is a real List<LogEntry>
    // stubbed onto the deep-stub driver so the console gate reads a deterministic set.
    // ---------------------------------------------------------------------------------------------

    private static final String GATE_BASE_URL = "http://127.0.0.1:8080/carlos";
    private static final String MAIN_DOC_URL =
            "http://127.0.0.1:8080/carlos/EFormViewForPdfGenerationServlet?fdid=1";

    @Test
    @DisplayName("should fail the render when no main-document status was ever observed")
    void shouldFailRender_whenMainDocumentStatusMissing() {
        // latched=null and no Document responseReceived → the main-document status is unknown, which
        // must fail closed rather than pass a render whose top-level response is unaccounted for.
        RenderBrowser driver = driverWithConsole(browserConsole());
        EFormBrowserPdfService service = new EFormBrowserPdfService();

        assertThatThrownBy(() -> service.enforceRenderGates(
                driver, List.of(), null, GATE_BASE_URL, 42, new java.util.ArrayList<>()))
                .isInstanceOf(PDFGenerationException.class)
                .hasMessageContaining("successful eForm page response");
    }

    @Test
    @DisplayName("should fail the render when the main document responded with a non-200 status")
    void shouldFailRender_whenMainDocumentStatusNon200() {
        RenderBrowser driver = driverWithConsole(browserConsole());
        EFormBrowserPdfService service = new EFormBrowserPdfService();

        assertThatThrownBy(() -> service.enforceRenderGates(
                driver, List.of(), 500, GATE_BASE_URL, 42, new java.util.ArrayList<>()))
                .isInstanceOf(PDFGenerationException.class)
                .hasMessageContaining("status=500");
    }

    @Test
    @DisplayName("should report a failed same-origin image as incomplete content")
    void shouldReportMissingContent_whenSameOriginImageFails() throws PDFGenerationException {
        RenderBrowser driver = driverWithConsole(browserConsole());
        EFormBrowserPdfService service = new EFormBrowserPdfService();
        List<LogEntry> entries = List.of(
                perfEntry(responseReceivedJson("Document", MAIN_DOC_URL, 200)),
                perfEntry(responseReceivedJson("Image",
                        "http://127.0.0.1:8080/carlos/EFormImageViewForPdfGenerationServlet?imagefile=bg.png", 404)));

        EFormRenderCompletenessReport report = service.enforceRenderGates(
                driver, entries, 200, GATE_BASE_URL, 42, new java.util.ArrayList<>());

        assertThat(report.failedContentResources()).isEqualTo(1);
        assertThat(report.isComplete()).isFalse();
    }

    @Test
    @DisplayName("should count a picture shown broken once, unless it comes from outside CARLOS")
    void shouldCountBrokenPictureOnce_whenNetworkScanCountedItToo() throws PDFGenerationException {
        String served = GATE_BASE_URL + "/EFormImageViewForPdfGenerationServlet?imagefile=scan.png";
        RenderBrowser driver = driverWithConsole(browserConsole());
        when(driver.executeAsyncScript(EFormBrowserPdfService.FIND_BROKEN_PICTURES_ASYNC_JS)).thenReturn(List.of(
                GATE_BASE_URL + "/images/scan.png",
                GATE_BASE_URL + "/images/never-uploaded.png",
                "data:image/png;base64,AAAA",
                "https://licence.example.invalid/badge.png"));
        List<LogEntry> entries = List.of(
                perfEntry(responseReceivedJson("Document", MAIN_DOC_URL, 200)),
                perfEntry(responseReceivedJson("Image", served, 200)),
                perfEntry(responseReceivedJson("Image", GATE_BASE_URL + "/images/scan.png", 404)),
                perfEntry(responseReceivedJson("Image", GATE_BASE_URL + "/images/never-uploaded.png", 404)));

        EFormRenderCompletenessReport report = new EFormBrowserPdfService().enforceRenderGates(
                driver, entries, 200, GATE_BASE_URL, 42, new java.util.ArrayList<>());

        assertThat(report.failedContentResources())
                .as("the replaced picture, the missing file and the damaged embedded picture").isEqualTo(3);
        assertThat(report.isComplete()).isFalse();
    }

    @Test
    @DisplayName("should fail the render when the page does not answer which pictures are broken")
    void shouldFailRender_whenBrokenPicturesCannotBeListed() {
        RenderBrowser driver = driverWithConsole(browserConsole());
        when(driver.executeAsyncScript(EFormBrowserPdfService.FIND_BROKEN_PICTURES_ASYNC_JS))
                .thenReturn("TypeError: FAKE");
        List<LogEntry> entries = List.of(perfEntry(responseReceivedJson("Document", MAIN_DOC_URL, 200)));

        assertThatThrownBy(() -> new EFormBrowserPdfService().enforceRenderGates(
                driver, entries, 200, GATE_BASE_URL, 42, new java.util.ArrayList<>()))
                .isInstanceOf(PDFGenerationException.class)
                .hasMessageContaining("pictures");
    }

    @Test
    @DisplayName("should fail closed on live egress independently of content approval")
    void shouldFailOnLiveEgress_independentlyOfContentApproval() {
        // Exact incomplete-content approval never overrides a live egress security failure.
        RenderBrowser driver = driverWithConsole(browserConsole());
        EFormBrowserPdfService service = new EFormBrowserPdfService();
        List<LogEntry> entries = List.of(
                perfEntry(responseReceivedJson("Document", MAIN_DOC_URL, 200)),
                perfEntry(cdpMessage("Network.webSocketCreated", "\"url\":\"wss://evil.example/exfil\"")));

        assertThatThrownBy(() -> service.enforceRenderGates(
                driver, entries, 200, GATE_BASE_URL, 42, new java.util.ArrayList<>()))
                .isInstanceOf(PDFGenerationException.class)
                .hasMessageContaining("liveChannelAttempts=1");
    }

    @Test
    @DisplayName("should report failed images and scripts as potentially incomplete")
    void shouldReportIncompleteRender_whenImageOrScriptFailed() throws PDFGenerationException {
        RenderBrowser driver = driverWithConsole(browserConsole());
        EFormBrowserPdfService service = new EFormBrowserPdfService();
        List<LogEntry> entries = List.of(
                perfEntry(responseReceivedJson("Document", MAIN_DOC_URL, 200)),
                perfEntry(responseReceivedJson("Image", "https://cdn.example.com/logo.png", 404)),
                perfEntry(responseReceivedJson("Script",
                        "http://127.0.0.1:8080/carlos/share/javascript/faxControl.js", 404)));

        EFormRenderCompletenessReport report = service.enforceRenderGates(
                driver, entries, 200, GATE_BASE_URL, 42, new java.util.ArrayList<>());

        assertThat(report.failedContentResources()).isEqualTo(2);
        assertThat(report.isComplete()).isFalse();
    }

    @Test
    @DisplayName("should fail the render when a performance entry cannot be parsed")
    void shouldFailRender_whenPerformanceEntryUnparseable() {
        // Same philosophy as the drain-fault gate: an unparseable network event is egress
        // evidence the replay could not account for — passing on truncated evidence would let a
        // broken render through every gate.
        RenderBrowser driver = driverWithConsole(browserConsole());
        EFormBrowserPdfService service = new EFormBrowserPdfService();
        List<LogEntry> entries = List.of(
                perfEntry(responseReceivedJson("Document", MAIN_DOC_URL, 200)),
                perfEntry("not-json"));

        assertThatThrownBy(() -> service.enforceRenderGates(
                driver, entries, 200, GATE_BASE_URL, 42, new java.util.ArrayList<>()))
                .isInstanceOf(PDFGenerationException.class)
                .hasMessageContaining("network activity");
    }

    @Test
    @DisplayName("should tolerate the render when an off-origin HTTP egress request was observed")
    void shouldTolerateRender_whenDisallowedHttpEgressObserved() {
        // An off-origin HTTP request (e.g. a form referencing an external font/CDN/image) is already
        // physically blocked by the dead proxy, so by default observing the attempt is advisory and
        // must NOT deny the fax. It stays fail-closed only under the strict network gate.
        RenderBrowser driver = driverWithConsole(browserConsole());
        EFormBrowserPdfService service = new EFormBrowserPdfService();
        List<LogEntry> entries = List.of(
                perfEntry(responseReceivedJson("Document", MAIN_DOC_URL, 200)),
                perfEntry(requestWillBeSentJson("https://evil.example/exfil")));

        assertThatCode(() -> service.enforceRenderGates(
                driver, entries, 200, GATE_BASE_URL, 42, new java.util.ArrayList<>()))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("should fail the render when a live WebSocket/WebTransport egress channel was observed")
    void shouldFailRender_whenLiveChannelEgressObserved() {
        // A live bidirectional channel bypasses the dead HTTP proxy and is never opened by a render
        // surface, so it stays an always-on hard fail-closed signal even under the default lenient
        // gate — unlike off-origin HTTP, which the proxy already blocks.
        RenderBrowser driver = driverWithConsole(browserConsole());
        EFormBrowserPdfService service = new EFormBrowserPdfService();
        List<LogEntry> entries = List.of(
                perfEntry(responseReceivedJson("Document", MAIN_DOC_URL, 200)),
                perfEntry(cdpMessage("Network.webSocketCreated", "\"url\":\"wss://evil.example/exfil\"")));

        assertThatThrownBy(() -> service.enforceRenderGates(
                driver, entries, 200, GATE_BASE_URL, 42, new java.util.ArrayList<>()))
                .isInstanceOf(PDFGenerationException.class)
                .hasMessageContaining("liveChannelAttempts=1");
    }

    @Test
    @DisplayName("should report a severe console error without failing the initial network gate")
    void shouldReportSevereConsoleError_withoutFailingInitialNetworkGate() throws Exception {
        // Default mode carries the error into the completeness report instead of throwing here.
        // The final document gate then treats it as blocking because it may signal omitted clinical
        // content. Strict mode fails earlier, directly in enforceRenderGates.
        RenderBrowser driver = driverWithConsole(browserConsole(
                consoleEntry("http://127.0.0.1:8080/carlos/x 12:3 Uncaught TypeError: x is not a function")));
        EFormBrowserPdfService service = new EFormBrowserPdfService();
        List<LogEntry> entries = List.of(perfEntry(responseReceivedJson("Document", MAIN_DOC_URL, 200)));
        List<String> severeConsoleDetails = new java.util.ArrayList<>();

        EFormRenderCompletenessReport report =
                service.enforceRenderGates(driver, entries, 200, GATE_BASE_URL, 42, severeConsoleDetails);

        assertThat(report.severeConsoleErrors()).isEqualTo(1);
        assertThat(report.hasBlockingOmissions()).isTrue();
        // The informed-override screen shows this: a PHI-safe type + source location, and
        // never the message body or the source URL (which carries the fdid and render token).
        assertThat(severeConsoleDetails).containsExactly("TypeError (line 12:3)");
    }

    @Test
    @DisplayName("should pass the render gates when only excluded console entries are present")
    void shouldPassGates_whenOnlyExcludedConsoleEntriesPresent() {
        // Both entries are SEVERE, but a favicon resource-load 404 (handled type-aware by the network
        // scan) and a CSP-containment notice (the surface's own defense working) are excluded, so a
        // healthy render with a 200 main document and no other errors must NOT fail.
        RenderBrowser driver = driverWithConsole(browserConsole(
                consoleEntry("http://127.0.0.1:8080/favicon.ico - Failed to load resource: the server responded with a status of 404 ()"),
                consoleEntry("Loading plugin data from 'data:text/plain,x' violates the following Content Security Policy directive: \"object-src 'none'\". The action has been blocked.")));
        EFormBrowserPdfService service = new EFormBrowserPdfService();
        List<LogEntry> entries = List.of(perfEntry(responseReceivedJson("Document", MAIN_DOC_URL, 200)));

        assertThatCode(() -> service.enforceRenderGates(
                driver, entries, 200, GATE_BASE_URL, 42, new java.util.ArrayList<>()))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("should exclude a duplicate-script MIME refusal only after network proof")
    void shouldCorrelateMimeRefusal_withFailedDuplicateScript() throws Exception {
        String bareScript = "http://127.0.0.1:8080/carlos/onBodyLoad_Oct2018.js";
        String servedScript = "http://127.0.0.1:8080/carlos/EFormImageViewForPdfGenerationServlet"
                + "?imagefile=onBodyLoad_Oct2018.js";
        String refusal = "Refused to execute script from '" + bareScript + "' because its MIME type "
                + "('text/html') is not executable, and strict MIME type checking is enabled.";
        EFormBrowserPdfService service = new EFormBrowserPdfService();
        List<LogEntry> duplicate = List.of(
                perfEntry(responseReceivedJson("Document", MAIN_DOC_URL, 200)),
                perfEntry(responseReceivedJson("Script", servedScript, 200, "application/javascript")),
                perfEntry(responseReceivedJson("Script", bareScript, 404)));
        EFormRenderCompletenessReport complete = service.enforceRenderGates(
                driverWithConsole(browserConsole(consoleEntry(refusal))),
                duplicate, 200, GATE_BASE_URL, 42, new java.util.ArrayList<>());
        assertThat(complete.severeConsoleErrors()).isZero();
        assertThat(complete.failedContentResources()).isZero();
        String unrelatedRefusal = refusal.replace("/carlos/onBodyLoad_Oct2018.js", "/other/onBodyLoad_Oct2018.js");
        EFormRenderCompletenessReport unrelated = service.enforceRenderGates(
                driverWithConsole(browserConsole(consoleEntry(unrelatedRefusal))),
                duplicate, 200, GATE_BASE_URL, 42, new java.util.ArrayList<>());
        assertThat(unrelated.severeConsoleErrors()).as("a shared basename is not the observed failed URL").isEqualTo(1);

        List<LogEntry> wrongMime200 = List.of(
                perfEntry(responseReceivedJson("Document", MAIN_DOC_URL, 200)),
                perfEntry(responseReceivedJson("Script", bareScript, 200, "text/html")));
        EFormRenderCompletenessReport incomplete = service.enforceRenderGates(
                driverWithConsole(browserConsole(consoleEntry(refusal))),
                wrongMime200, 200, GATE_BASE_URL, 42, new java.util.ArrayList<>());
        assertThat(incomplete.severeConsoleErrors()).isEqualTo(1);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"text/html", "text/plain", "application/json", "application/octet-stream",
            "application/javascript+json", "text/javascr\u0131pt", "text/java\u017Fcript"})
    @DisplayName("should retain duplicate-script failures when the successful response has no executable MIME")
    void shouldRetainDuplicateScriptFailures_withWrongOrMissingMime(String mimeType) throws Exception {
        String bare = GATE_BASE_URL + "/clinic.js";
        String served = GATE_BASE_URL + "/eform/displayImage?imagefile=clinic.js";
        List<LogEntry> entries = List.of(
                perfEntry(responseReceivedJson("Document", MAIN_DOC_URL, 200)),
                perfEntry(responseReceivedJson("Script", bare, 404, "text/html")),
                perfEntry(responseReceivedJson("Script", served, 200, mimeType)));
        String refusal = "Refused to execute script from '" + served
                + "' because its MIME type ('text/html') is not executable, and strict MIME type checking is enabled.";
        EFormRenderCompletenessReport report = new EFormBrowserPdfService().enforceRenderGates(
                driverWithConsole(browserConsole(consoleEntry(refusal))),
                entries, 200, GATE_BASE_URL, 42, new java.util.ArrayList<>());
        assertThat(report.severeConsoleErrors()).as("a 200 login/error response is not an executed script").isEqualTo(1);
        assertThat(report.failedContentResources()).as("no matching script successfully loaded").isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"text/javascript", "Application/JavaScript; charset=UTF-8", "application/x-javascript", "text/jscript"})
    @DisplayName("should recognize executable MIME evidence on cached script responses")
    void shouldDowngradeDuplicateScriptFailure_withExecutableCachedMime(String mimeType) {
        List<String> entries = List.of(
                responseReceivedJson("Document", MAIN_DOC_URL, 200),
                responseReceivedJson("Script", GATE_BASE_URL + "/clinic.js", 404, "text/html"),
                responseReceivedJson("Script", GATE_BASE_URL + "/eform/displayImage?imagefile=clinic.js", 304, mimeType));
        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(
                entries, EFormBrowserPdfService.originOf(GATE_BASE_URL));
        assertThat(scan.failedCriticalSubresources()).isZero();
        assertThat(scan.failedSubresources()).isEqualTo(1);
        assertThat(scan.duplicateScriptFailureUrls()).containsExactly(GATE_BASE_URL + "/clinic.js");
    }

    @Test
    @DisplayName("should prefer the latched main-document status over a later same-origin document")
    void shouldPreferLatchedStatus_overLaterIframeDocument() {
        // The scan observes a same-origin Document 200 (e.g. a signature iframe), but the status
        // latched immediately after navigation was 500. The latched value must win so a later
        // Document 200 cannot stand in for a failed main-document response.
        RenderBrowser driver = driverWithConsole(browserConsole());
        EFormBrowserPdfService service = new EFormBrowserPdfService();
        List<LogEntry> entries = List.of(perfEntry(responseReceivedJson("Document", MAIN_DOC_URL, 200)));

        assertThatThrownBy(() -> service.enforceRenderGates(
                driver, entries, 500, GATE_BASE_URL, 42, new java.util.ArrayList<>()))
                .isInstanceOf(PDFGenerationException.class)
                .hasMessageContaining("status=500");
    }

    @Test
    @DisplayName("should give the late-session reaper more time than the start budget")
    void shouldGiveReaper_moreTimeThanStartBudget() {
        // The reaper waits on the SAME future whose timeout abandoned it; a reap window shorter
        // than the start budget could never observe the late session it exists to tear down.
        assertThat(EFormBrowserPdfService.LATE_SESSION_REAP_TIMEOUT)
                .isGreaterThan(EFormBrowserPdfService.DRIVER_START_TIMEOUT);
    }

    @Test
    @DisplayName("should cap the informed-override details at ten while counting every occurrence")
    void shouldCapDetails_whileCountingEveryOccurrence() throws Exception {
        // Twelve DISTINCT severe errors: the details list is a display sample capped at
        // MAX_CONSOLE_DETAILS (10); the report's count stays the full, gate-driving twelve.
        LogEntry[] entries = new LogEntry[12];
        for (int i = 0; i < 12; i++) {
            entries[i] = consoleEntry("http://127.0.0.1:8080/carlos/x " + (i + 1) + ":1 Uncaught TypeError: boom");
        }
        RenderBrowser driver = driverWithConsole(browserConsole(entries));
        EFormBrowserPdfService service = new EFormBrowserPdfService();
        List<LogEntry> perf = List.of(perfEntry(responseReceivedJson("Document", MAIN_DOC_URL, 200)));
        List<String> details = new java.util.ArrayList<>();

        EFormRenderCompletenessReport report =
                service.enforceRenderGates(driver, perf, 200, GATE_BASE_URL, 42, details);

        assertThat(report.severeConsoleErrors()).isEqualTo(12);
        assertThat(details).hasSize(10);
    }

    @Test
    @DisplayName("should deduplicate repeated identical errors in the details while counting each")
    void shouldDeduplicateDetails_whileCountingEachOccurrence() throws Exception {
        // A form erroring in a loop repeats ONE line: the list shows it once (matching the
        // fax-packet aggregation), the count still reports every occurrence, and the display
        // surfaces suppress their \"N more\" overflow below the cap so repeats are not
        // presented as hidden distinct errors.
        LogEntry repeated = consoleEntry("http://127.0.0.1:8080/carlos/x 7:2 Uncaught RangeError: loop");
        RenderBrowser driver = driverWithConsole(browserConsole(repeated, repeated, repeated, repeated, repeated));
        EFormBrowserPdfService service = new EFormBrowserPdfService();
        List<LogEntry> perf = List.of(perfEntry(responseReceivedJson("Document", MAIN_DOC_URL, 200)));
        List<String> details = new java.util.ArrayList<>();

        EFormRenderCompletenessReport report =
                service.enforceRenderGates(driver, perf, 200, GATE_BASE_URL, 42, details);

        assertThat(report.severeConsoleErrors()).isEqualTo(5);
        assertThat(details).containsExactly("RangeError (line 7:2)");
    }

    private static LogEntry perfEntry(String cdpJson) {
        // Performance-log entries reach enforceRenderGates as LogEntry whose message is the raw CDP
        // JSON; the level/timestamp are irrelevant to the network scan.
        return new LogEntry(Level.INFO, 0L, cdpJson);
    }

    private static String responseReceivedJson(String type, String url, int status) {
        return responseReceivedJson(type, url, status, null);
    }

    private static String responseReceivedJson(String type, String url, int status, String mimeType) {
        String mime = mimeType == null ? "" : ",\"mimeType\":\"" + mimeType + "\"";
        return cdpMessage("Network.responseReceived",
                "\"type\":\"" + type + "\",\"response\":{\"url\":\"" + url + "\",\"status\":" + status + mime + "}");
    }

    private static String requestWillBeSentJson(String url) {
        return cdpMessage("Network.requestWillBeSent", "\"request\":{\"url\":\"" + url + "\"}");
    }

    private static LogEntry consoleEntry(String message) {
        // SEVERE so the entry clears the console gate's level threshold; whether it is then counted
        // depends solely on the resource-load / CSP-containment exclusions.
        return new LogEntry(Level.SEVERE, 0L, message);
    }

    private static List<LogEntry> browserConsole(LogEntry... entries) {
        return List.of(entries);
    }

    private static RenderBrowser driverWithConsole(List<LogEntry> console) {
        RenderBrowser driver = mock(RenderBrowser.class, RETURNS_DEEP_STUBS);
        when(driver.logs("browser")).thenReturn(console);
        when(driver.executeAsyncScript(EFormBrowserPdfService.FIND_BROKEN_PICTURES_ASYNC_JS)).thenReturn(List.of());
        return driver;
    }

    @Test
    @DisplayName("should wrap an invalid base-URL configuration as a PDFGenerationException")
    void shouldWrapInvalidBaseUrlConfig_asPdfGenerationException() {
        CarlosProperties properties = CarlosProperties.getInstance();
        String originalBaseUrl = properties.getProperty("eform_pdf_browser_base_url");
        properties.setProperty("eform_pdf_browser_base_url", "https://not-loopback.example");
        try {
            EFormBrowserPdfService service = new EFormBrowserPdfService();

            // A non-loopback base URL makes validateRendererBaseUrl throw IllegalArgumentException;
            // the render path must surface that as a checked PDFGenerationException naming the
            // configuration problem, not let the unchecked IAE escape the throws contract.
            assertThatThrownBy(() -> service.renderSavedEformPdfAuthorized(4242, "999998", null))
                    .isInstanceOf(PDFGenerationException.class)
                    .hasMessageContaining("configuration");
        } finally {
            if (originalBaseUrl == null) {
                properties.remove("eform_pdf_browser_base_url");
            } else {
                properties.setProperty("eform_pdf_browser_base_url", originalBaseUrl);
            }
        }
    }

    @Test
    @DisplayName("should throw a plain IllegalArgumentException, not a base-URL diagnosis, "
            + "when a printed PDF payload is corrupt base64")
    void shouldThrowIllegalArgumentException_whenPrintToPdfPayloadIsCorruptBase64(@TempDir Path tempDir)
            throws Exception {
        // Regression pin for the review finding on this task: a corrupt CDP Page.printToPDF payload
        // makes Base64.getDecoder().decode(encoded) inside printToPdf() throw a plain
        // IllegalArgumentException. If renderWithSlot's IllegalArgumentException catch wrapped the
        // ENTIRE render body, this downstream IAE would be misreported as
        // "Browser renderer base URL configuration is invalid: Illegal base64 character..." even
        // though the base URL was perfectly valid.
        //
        // renderWithSlot() itself cannot be driven end-to-end in a pure unit test past this point:
        // printToPdf() runs only after createDriver()/buildBrowserOptions() launch a real Chromium via
        // chromedriver, which a unit test does not have available (see
        // EFormBrowserPdfServiceSeleniumSmokeIntegrationTest for the real-browser, full-pipeline coverage
        // that assumeTrue()-skips when no Chromium/chromedriver is present). So this test pins the
        // downstream failure at its source instead: printToPdf() (invoked here directly via
        // reflection, since it is private) throws a raw IllegalArgumentException — never a
        // PDFGenerationException naming "configuration" — for corrupt print data.
        //
        // The structural half of the guarantee is verified by reading renderWithSlot(): the
        // catch (IllegalArgumentException e) block is now lexically scoped to ONLY the
        // validateRendererBaseUrl(resolveBaseUrl(...)) call in its own try/catch, which executes
        // and completes (successfully, on the normal path) before the main try block — and
        // therefore before printToPdf() — ever runs. There is no catch (IllegalArgumentException
        // e) around the main try any more, so an IAE raised here necessarily falls through to
        // catch (RuntimeException e) and gets the honest generic "Browser rendering failed..."
        // message instead of a false base-URL configuration diagnosis.
        RenderBrowser driver = mock(RenderBrowser.class, RETURNS_DEEP_STUBS);
        when(driver.executeCdpCommand(eq("Page.printToPDF"), anyMap()))
                .thenReturn(Map.of("data", "!!!not-valid-base64!!!"));
        Path outputPdfPath = tempDir.resolve("eform-browser-render-out.pdf");
        long deadlineNanos = System.nanoTime() + Duration.ofMinutes(1).toNanos();

        Method printToPdfMethod = EFormBrowserPdfService.class.getDeclaredMethod(
                "printToPdf", RenderBrowser.class, Path.class, long.class);
        printToPdfMethod.setAccessible(true);
        EFormBrowserPdfService service = new EFormBrowserPdfService();

        assertThatThrownBy(() -> {
            try {
                printToPdfMethod.invoke(service, driver, outputPdfPath, deadlineNanos);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }).isInstanceOf(IllegalArgumentException.class)
                .isNotInstanceOf(PDFGenerationException.class)
                .hasMessageContaining("Illegal base64 character");
    }

    @Test
    @DisplayName("should invalidate the render grant when the render fails before the browser starts")
    void shouldInvalidateRenderGrant_whenRenderFailsBeforeBrowserStart(@TempDir Path tempDir) {
        CarlosProperties properties = CarlosProperties.getInstance();
        String originalServiceUrl = properties.getProperty("eform_pdf_browser_service_url");
        String originalCatalinaBase = System.getProperty("catalina.base");
        // A port the OS just handed out and we immediately released: connecting to it is
        // deterministically refused. The old fixture set the long-dead
        // eform_pdf_browser_chromedriver_path property, which made this test pass for an
        // unrelated reason — and left it doing a REAL connect to the default :9515, where a
        // listening chromedriver on a dev box would launch a real browser from a unit test.
        int refusedPort;
        try (java.net.ServerSocket socket = new java.net.ServerSocket(0)) {
            refusedPort = socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException("could not allocate a local port", e);
        }
        properties.setProperty("eform_pdf_browser_service_url",
                "http://127.0.0.1:" + refusedPort);
        System.setProperty("catalina.base", tempDir.toString());

        EFormRenderTokenService tokenService = EFormRenderTokenService.getInstance();
        long grantsBefore = tokenService.size();
        try {
            EFormBrowserPdfService service = new EFormBrowserPdfService();

            assertThatThrownBy(() -> service.renderSavedEformPdfAuthorized(424242, "999998", null))
                    .isInstanceOf(PDFGenerationException.class);

            // The grant issued for this render must not linger for its TTL after the failure —
            // a live token is a loopback render capability (the exact bug this pins).
            assertThat(tokenService.size()).isEqualTo(grantsBefore);
        } finally {
            if (originalServiceUrl == null) {
                properties.remove("eform_pdf_browser_service_url");
            } else {
                properties.setProperty("eform_pdf_browser_service_url", originalServiceUrl);
            }
            if (originalCatalinaBase == null) {
                System.clearProperty("catalina.base");
            } else {
                System.setProperty("catalina.base", originalCatalinaBase);
            }
        }
    }


    @Test
    @DisplayName("should count a redirected subresource as missing content")
    void shouldCountRedirectedSubresource_asMissingContent() {
        // A redirect means the browser never received the asset. The gate scored a 3xx as neither
        // loaded nor failed, which is a silent hole in a completeness guarantee even though the
        // render surface does not currently produce one.
        String allowedOrigin = EFormBrowserPdfService.originOf("http://127.0.0.1:8080/carlos");
        List<String> rawEntries = List.of(
                cdpMessage("Network.responseReceived", "\"type\":\"Document\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormViewForPdfGenerationServlet?fdid=1\",\"status\":200}"),
                cdpMessage("Network.responseReceived", "\"type\":\"Image\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormImageViewForPdfGenerationServlet?imagefile=bg.png\",\"status\":302}"));

        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(rawEntries, allowedOrigin);

        assertThat(scan.failedCriticalSubresources()).isEqualTo(1);
    }

    @Test
    @DisplayName("should treat 304 Not Modified as a successful load, not a redirect")
    void shouldTreatNotModified_asSuccessfulLoad() {
        // The half that could actually bite. A 304 is a conditional cache hit — the browser has the
        // bytes. Lumping it in with redirects would mark every cached asset as missing content and
        // refuse essentially every document the moment a render-surface cache existed.
        String allowedOrigin = EFormBrowserPdfService.originOf("http://127.0.0.1:8080/carlos");
        List<String> rawEntries = List.of(
                cdpMessage("Network.responseReceived", "\"type\":\"Document\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormViewForPdfGenerationServlet?fdid=1\",\"status\":200}"),
                cdpMessage("Network.responseReceived", "\"type\":\"Script\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormImageViewForPdfGenerationServlet?imagefile=form.js\",\"mimeType\":\"application/javascript\",\"status\":304}"),
                // Same filename, bare duplicate reference, fails. The 304 above must license the
                // downgrade or a cached asset would stop counting as present.
                cdpMessage("Network.responseReceived", "\"type\":\"Script\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/form.js\",\"status\":404}"));

        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(rawEntries, allowedOrigin);

        assertThat(scan.failedCriticalSubresources()).as("304 proves the asset loaded").isZero();
        assertThat(scan.failedSubresources()).as("the duplicate 404 is advisory").isEqualTo(1);
    }

    @Test
    @DisplayName("should keep a redirected presentation asset advisory")
    void shouldKeepRedirectedPresentationAsset_advisory() {
        // The redirect branch reuses the existing exceptions rather than adding a new blocking path,
        // so losing a stylesheet still degrades presentation only.
        String allowedOrigin = EFormBrowserPdfService.originOf("http://127.0.0.1:8080/carlos");
        List<String> rawEntries = List.of(
                cdpMessage("Network.responseReceived", "\"type\":\"Document\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/EFormViewForPdfGenerationServlet?fdid=1\",\"status\":200}"),
                cdpMessage("Network.responseReceived", "\"type\":\"Stylesheet\",\"response\":{\"url\":\"http://127.0.0.1:8080/carlos/css/x.css\",\"status\":302}"));

        EFormBrowserPdfService.NetworkGateScan scan = EFormBrowserPdfService.scanNetworkEvents(rawEntries, allowedOrigin);

        assertThat(scan.failedCriticalSubresources()).isZero();
        assertThat(scan.failedSubresources()).isEqualTo(1);
    }

    @Test
    @DisplayName("should hide CARLOS warning chrome from the printed document")
    void shouldHideCarlosWarningChrome_fromPrintedDocument() {
        // The timer-compat shim inserts a fixed-position red notice at the top of the body to warn a
        // clinician on screen. On the render surface it was being printed INTO the PDF, and on a real
        // corpus form it covered the document's title. Found by rasterizing a random sample of
        // rendered PDFs and looking at them — no gate could see it, because nothing was missing.
        assertThat(EFormBrowserPdfService.PREPARE_PRINT_JS)
                .contains("#carlos-eform-timer-compat-error")
                .contains("#carlos-lab-ds-unavailable")
                .contains("#carlos-render-advisory");
    }

    @Test
    @DisplayName("should consume the timer-idle result and re-await assets the timers started")
    void shouldConsumeTimerIdleResult_andReawaitAssets() {
        // whenIdle's boolean used to be discarded — a bare `await`. It resolves false when the 4s cap
        // expired with the form's own timers still pending, which is the only signal that the page was
        // captured before its deferred work ran, and nothing consumed it: that render reported
        // complete. The script now returns TIMERS_PENDING for it.
        assertThat(EFormBrowserPdfService.STABILIZE_ASYNC_JS)
                .contains("timersDrained = await timerCompat.whenIdle(4000)")
                .contains("timersDrained ? null : 'TIMERS_PENDING'");

        // And the asset waits must run AGAIN after the timers, not only before. document.fonts.ready
        // and the pending-image wait both appear twice for that reason; the quiet window between them
        // observes DOM mutations, not resource completion, so a timer that sets img.src would
        // otherwise be captured mid-flight.
        // Count the await, not the identifier: each block names document.fonts.ready twice (the
        // instanceof guard and the await itself), so counting mentions would say four.
        assertThat(EFormBrowserPdfService.STABILIZE_ASYNC_JS.split("await document\\.fonts\\.ready", -1).length - 1)
                .describedAs("fonts awaited before and after the legacy timers")
                .isEqualTo(2);
        assertThat(EFormBrowserPdfService.STABILIZE_ASYNC_JS.split("!image\\.complete", -1).length - 1)
                .describedAs("pending images awaited before and after the legacy timers")
                .isEqualTo(2);
    }

    /**
     * The decision that gives every approval in this feature its meaning.
     *
     * <p>Until this predicate was extracted it lived inline below {@code createDriver}, which builds
     * a real browser with no injection point — so it could not be reached from a unit test at all,
     * and deleting the {@code approval == null} clause (which would release every document when no
     * approval was supplied) broke nothing in the suite.</p>
     */
    @org.junit.jupiter.api.Nested
    @DisplayName("withholdsDocument")
    class WithholdsDocument {

        private static final String PROVIDER = "doc1";
        private static final int FDID = 42;

        private EFormRenderCompletenessReport blocking() {
            // A failed content resource: blocking, not advisory.
            return new EFormRenderCompletenessReport(1, 0, 0, 0, false, false, false, false, false);
        }

        private EFormRenderApproval approvalFor(
                EFormRenderCompletenessReport report, int fdid, String providerNo) {
            // The constructor is package-private precisely so the util package can mint one.
            return new EFormRenderApproval(providerNo, "123",
                    EFormRenderApprovalService.Operation.DOWNLOAD,
                    java.util.Map.of(fdid, report.digest()),
                    java.time.Instant.now().plusSeconds(120));
        }

        @Test
        @DisplayName("should withhold a blocking render when no approval was supplied")
        void shouldWithhold_whenNoApprovalSupplied() {
            assertThat(EFormBrowserPdfService.withholdsDocument(blocking(), null, FDID, PROVIDER))
                    .isTrue();
        }

        @Test
        @DisplayName("should release a blocking render for an exactly matching approval")
        void shouldRelease_forExactlyMatchingApproval() {
            EFormRenderCompletenessReport report = blocking();

            assertThat(EFormBrowserPdfService.withholdsDocument(
                    report, approvalFor(report, FDID, PROVIDER), FDID, PROVIDER)).isFalse();
        }

        @Test
        @DisplayName("should withhold when the approval covers a different issue set")
        void shouldWithhold_whenApprovalCoversDifferentIssueSet() {
            // The clinician approved one failed resource; this render reported two. Consent was
            // given for a document that no longer exists, so the ticket must not carry over.
            EFormRenderApproval approved = approvalFor(blocking(), FDID, PROVIDER);
            EFormRenderCompletenessReport different =
                    new EFormRenderCompletenessReport(2, 0, 0, 0, false, false, false, false, false);

            assertThat(EFormBrowserPdfService.withholdsDocument(different, approved, FDID, PROVIDER))
                    .isTrue();
        }

        @Test
        @DisplayName("should withhold when the approval belongs to another provider or eForm")
        void shouldWithhold_whenApprovalBelongsElsewhere() {
            EFormRenderCompletenessReport report = blocking();

            assertThat(EFormBrowserPdfService.withholdsDocument(
                    report, approvalFor(report, FDID, "someoneElse"), FDID, PROVIDER)).isTrue();
            assertThat(EFormBrowserPdfService.withholdsDocument(
                    report, approvalFor(report, 999, PROVIDER), FDID, PROVIDER)).isTrue();
        }

        @Test
        @DisplayName("should withhold when the approval has expired")
        void shouldWithhold_whenApprovalExpired() {
            EFormRenderCompletenessReport report = blocking();
            EFormRenderApproval stale = new EFormRenderApproval(PROVIDER, "123",
                    EFormRenderApprovalService.Operation.DOWNLOAD,
                    java.util.Map.of(FDID, report.digest()),
                    java.time.Instant.now().minusSeconds(1));

            assertThat(EFormBrowserPdfService.withholdsDocument(report, stale, FDID, PROVIDER))
                    .isTrue();
        }

        @Test
        @DisplayName("should release a render whose only conditions are advisory")
        void shouldRelease_whenOnlyAdvisoryConditionsPresent() {
            // Suppressed dialogs and failed legacy timers are reported but never withhold, so an
            // approval is not required and none is supplied. Severe page-script errors are not part
            // of this fixture because they are blocking.
            EFormRenderCompletenessReport advisoryOnly =
                    new EFormRenderCompletenessReport(0, 0, 0, 1, false, true, false, false, false);

            assertThat(advisoryOnly.hasBlockingOmissions()).isFalse();
            assertThat(advisoryOnly.advisoryIssueCount()).isEqualTo(2);
            assertThat(EFormBrowserPdfService.withholdsDocument(advisoryOnly, null, FDID, PROVIDER))
                    .isFalse();
        }

        @Test
        @DisplayName("should withhold when a missing provider stamp is the only condition")
        void shouldWithhold_whenProviderStampMissingAlone() {
            // The 9th report component, and the one that reaches the gate without any failed
            // resource to accompany it. Nothing else constructs it true.
            EFormRenderCompletenessReport stampMissing =
                    new EFormRenderCompletenessReport(0, 0, 0, 0, false, false, false, false, true);

            assertThat(stampMissing.hasBlockingOmissions()).isTrue();
            assertThat(EFormBrowserPdfService.withholdsDocument(stampMissing, null, FDID, PROVIDER))
                    .isTrue();
            // An approval minted for a STAMPED render must not release an unstamped one.
            assertThat(EFormBrowserPdfService.withholdsDocument(
                    stampMissing, approvalFor(blocking(), FDID, PROVIDER), FDID, PROVIDER)).isTrue();
        }
    }

    /**
     * {@code describeConsoleError} feeds the informed-override screen: it turns a raw Chrome console
     * entry into a one-line description the clinician can weigh before approving a possibly-incomplete
     * render. A form is free to {@code console.error} anything, so the sharp requirement is that the
     * description carry ONLY developer-authored structure (error type + source line:col) and never
     * the message body or the source URL (which bears the fdid and the render capability token).
     */
    @org.junit.jupiter.api.Nested
    @DisplayName("describeConsoleError (informed-override, PHI-safe)")
    class DescribeConsoleError {

        // Chrome authors each entry as "<source> <line>:<col> [Uncaught ]<Type>: <body>"; the
        // fixtures below use that real shape so the parser reads the type/location from the header
        // and never from <body>.

        @Test
        @DisplayName("extracts the error type and source location from the structural header")
        void extractsTypeAndLocation() {
            String description = EFormBrowserPdfService.describeConsoleError(
                    "http://127.0.0.1:8080/eform/x 4212:17 Uncaught TypeError: foo is not a function");
            assertThat(description).isEqualTo("TypeError (line 4212:17)");
        }

        @Test
        @DisplayName("keeps the type when no source location is present")
        void typeOnlyWhenNoLocation() {
            assertThat(EFormBrowserPdfService.describeConsoleError("Uncaught ReferenceError: patientName is not defined"))
                    .isEqualTo("ReferenceError");
        }

        @Test
        @DisplayName("never leaks the message body — even one carrying clinical text")
        void neverLeaksMessageBody() {
            // A form is free to console.error PHI. The description exposes only the structural TYPE
            // and Chrome's source location (55:10), never the free-text payload after the type.
            String description = EFormBrowserPdfService.describeConsoleError(
                    "http://127.0.0.1:8080/eform/x 55:10 Uncaught TypeError: patient MRN 123456 Jane Doe DOB 1970-01-01");
            assertThat(description).isEqualTo("TypeError (line 55:10)");
            assertThat(description).doesNotContain("123456").doesNotContain("Jane").doesNotContain("1970");
        }

        @Test
        @DisplayName("does not lift a NN:NN sequence out of the message body as the location")
        void doesNotLiftLocationFromBody() {
            // Regression (review finding): the entry has NO structural source location, but its body
            // contains "12:34". The old unanchored location regex surfaced "(line 12:34)"; the
            // anchored parser must not — it reports the type alone.
            String description = EFormBrowserPdfService.describeConsoleError(
                    "http://127.0.0.1:8080/eform/x Uncaught RangeError: retry appointment at 12:34 today");
            assertThat(description).isEqualTo("RangeError");
            assertThat(description).doesNotContain("12:34");
        }

        @Test
        @DisplayName("does not lift a SomethingError token out of the message body as the type")
        void doesNotLiftTypeFromBody() {
            // Regression (review finding): the body contains an Error-like token ("PatientDataError")
            // but there is no structural type. The old unanchored type regex surfaced it; the anchored
            // parser must degrade to the safe label with only Chrome's real source location.
            String description = EFormBrowserPdfService.describeConsoleError(
                    "http://127.0.0.1:8080/eform/x 55:10 render failed near PatientDataError token");
            assertThat(description).isEqualTo("Script error (line 55:10)");
            assertThat(description).doesNotContain("PatientDataError");
        }

        @Test
        @DisplayName("a bare built-in Error (no compound type) degrades to the safe label, not the body")
        void bareErrorDegradesToSafeLabel() {
            // Only the standard SomethingError/SomethingException compound names are recognised; a bare
            // "Error" is ambiguous, so it degrades to the generic label. With no structural location,
            // the body's "88:4" is dropped too.
            String description = EFormBrowserPdfService.describeConsoleError(
                    "Uncaught Error: patient MRN 123456 failed at 88:4");
            assertThat(description).isEqualTo("Script error");
            assertThat(description).doesNotContain("123456").doesNotContain("88:4");
        }

        @Test
        @DisplayName("strips the source URL so the fdid and render token cannot leak")
        void stripsSourceUrl() {
            // The URL carries the fdid and the --url-base capability token; redactUrls runs first.
            // Concatenated so secret scanners do not flag a FIXTURE literal as a leaked credential.
        String secretToken = "9f3c1a2b" + "4d5e6f70";
            String description = EFormBrowserPdfService.describeConsoleError(
                    "http://127.0.0.1:9515/" + secretToken + "/render?fdid=4242 10:2 Uncaught SyntaxError: boom");
            assertThat(description).isEqualTo("SyntaxError (line 10:2)");
            assertThat(description).doesNotContain(secretToken).doesNotContain("4242");
        }

        @Test
        @DisplayName("falls back to a stable label for a null, blank or typeless entry")
        void fallsBackForUnstructuredEntry() {
            assertThat(EFormBrowserPdfService.describeConsoleError(null)).isEqualTo("Script error");
            assertThat(EFormBrowserPdfService.describeConsoleError("   ")).isEqualTo("Script error");
            assertThat(EFormBrowserPdfService.describeConsoleError("something broke somewhere"))
                    .isEqualTo("Script error");
        }
    }

    @Test
    @DisplayName("only an affirmative text fit check permits printing")
    void shouldRefuseOverflowOrMissingEvidence_whenCheckingPrintableText() throws Exception {
        RenderBrowser browser = mock(RenderBrowser.class);
        when(browser.executeAsyncScript(EFormBrowserPdfService.TEXT_FITS_ASYNC_JS))
                .thenReturn(false, null, "unexpected renderer response", true);

        assertThatThrownBy(() -> EFormBrowserPdfService.requirePrintableText(browser))
                .isExactlyInstanceOf(EformTextOverflowException.class);
        for (int attempt = 0; attempt < 2; attempt++) {
            assertThatThrownBy(() -> EFormBrowserPdfService.requirePrintableText(browser))
                    .isExactlyInstanceOf(PDFGenerationException.class)
                    .hasMessage("The browser could not check the eForm text layout.");
        }
        EFormBrowserPdfService.requirePrintableText(browser);
    }
}
