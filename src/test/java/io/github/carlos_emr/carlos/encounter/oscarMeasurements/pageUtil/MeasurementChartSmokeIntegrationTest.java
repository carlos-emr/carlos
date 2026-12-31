/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.eform.util.BrowserChartRenderer;
import io.github.carlos_emr.carlos.test.browser.SmokeDriverService;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.FileSystemResourceLoader;
import org.springframework.mock.web.MockServletContext;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.*;

/**
 * Opt-in chart smoke in the release plan's {@code java-browser-pdf} lane: needs CARLOS_SMOKE_CHROMIUM
 * plus either CARLOS_SMOKE_DRIVER_URL or CARLOS_SMOKE_CHROMEDRIVER (see {@link SmokeDriverService}).
 * Without them it skips, and {@code java-all} routes that skip to the lane by class and method name
 * (this class has no display name, so its routed container is empty).
 */
@Tag("integration")
@Tag("measurement")
class MeasurementChartSmokeIntegrationTest {
    private static final SmokeDriverService DRIVER_SERVICE = new SmokeDriverService();

    @AfterAll
    static void stopDriverService() {
        DRIVER_SERVICE.close();
    }

    @Test
    void shouldRenderSeriesRangesAndMedicationIntervals_asPngAndJpeg() throws Exception {
        String binary = System.getenv("CARLOS_SMOKE_CHROMIUM");
        assumeTrue(binary != null, "set CARLOS_SMOKE_CHROMIUM to the browser binary");
        // Checked after the browser so a host without one never starts a driver; a configured
        // driver that fails to start throws here rather than skipping.
        String endpoint = DRIVER_SERVICE.endpointOrNull();
        assumeTrue(endpoint != null, "set " + SmokeDriverService.DRIVER_URL_ENV + " to a running local "
                + "chromedriver or " + SmokeDriverService.DRIVER_BINARY_ENV + " to a chromedriver binary");
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("eform_pdf_browser_service_url", "http://127.0.0.1:9515")).thenReturn(endpoint);
        when(properties.getProperty("eform_pdf_browser_chromium_path")).thenReturn(binary);
        var series = new MeasurementChart.Series("Synthetic measurement");
        series.addOrUpdate(new MeasurementChart.Day(Instant.ofEpochMilli(1_700_000_000_000L)), 61);
        series.addOrUpdate(new MeasurementChart.Day(Instant.ofEpochMilli(1_700_086_400_000L)), 63);
        var collection = new MeasurementChart.SeriesCollection();
        collection.addSeries(series);
        var secondary = new MeasurementChart.Series("Synthetic temperature");
        secondary.addOrUpdate(new MeasurementChart.Day(Instant.ofEpochMilli(1_700_000_000_000L)), 36.5);
        secondary.addOrUpdate(new MeasurementChart.Day(Instant.ofEpochMilli(1_700_086_400_000L)), 37.2);
        var secondaryCollection = new MeasurementChart.SeriesCollection();
        secondaryCollection.addSeries(secondary);
        MeasurementChart chart = MeasurementChart.lines("Synthetic chart", "Days", "kg", collection)
                .withSecondAxis("C", secondaryCollection)
                .withReferenceRanges("Normal Reference Range", List.of(new MeasurementChart.ReferenceRange(Instant.ofEpochMilli(1_700_000_000_000L), 55, 70)))
                .withMedications(List.of(Map.of("name", "Synthetic medication", "start", 1_699_900_000_000L, "end", 1_700_100_000_000L)));
        Path project = projectRoot();
        var context = new MockServletContext(project.resolve("src/main/webapp").toUri().toString(), new FileSystemResourceLoader());
        try (var settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            for (String format : List.of("png", "jpeg")) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                BrowserChartRenderer.write(context, output, chart, 1000, 600, format);
                // Written before the assertions, so a failing render leaves its image behind for inspection.
                Files.write(project.resolve("target/measurement-chart-smoke." + format), output.toByteArray());
                var image = ImageIO.read(new ByteArrayInputStream(output.toByteArray()));
                assertThat(image).isNotNull();
                assertThat(image.getWidth()).isEqualTo(1000);
                assertThat(image.getHeight()).isEqualTo(600);
                // Count pixels by relative colour strength so JPEG compression does not hide the
                // thin red measurement line or the thin blue reference range against the gray plot.
                int seriesPixels = 0, referencePixels = 0, medicationPixels = 0;
                for (int x = 40; x < 980; x++) for (int y = 80; y < 580; y++) {
                    int rgb = image.getRGB(x, y);
                    int red = (rgb >>> 16) & 255, green = (rgb >>> 8) & 255, blue = rgb & 255;
                    if (y < 380 && red > green + 25 && red > blue + 25) seriesPixels++;
                    if (y < 380 && blue > red + 25 && blue > green + 25) referencePixels++;
                    if (y > 450 && green > red + 30 && green > blue + 30) medicationPixels++;
                }
                assertThat(seriesPixels).as("measurement series in %s", format).isGreaterThan(100);
                assertThat(referencePixels).as("reference range in %s", format).isGreaterThan(100);
                assertThat(medicationPixels).as("medication interval in %s", format).isGreaterThan(1000);
            }
        }
    }

    private static Path projectRoot() {
        Path current = Path.of(System.getProperty("basedir", System.getProperty("user.dir"))).toAbsolutePath();
        for (int depth = 0; current != null && depth < 8; depth++, current = current.getParent()) {
            if (Files.isRegularFile(current.resolve("src/main/webapp/library/chartjs/chart.umd.min.js"))) {
                return current;
            }
        }
        throw new IllegalStateException("Cannot locate the project chart resources");
    }
}
