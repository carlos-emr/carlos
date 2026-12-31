/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.documentManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/** Which pages are drawn, how large, and what is kept of them. */
@DisplayName("Pictures of document pages")
@Tag("unit")
@Tag("documentManager")
class DocumentPagePictureServiceUnitTest {

    private final DocumentPagePictureService pictures = new DocumentPagePictureService();

    @TempDir
    private Path directory;
    private String directoryBefore;

    @BeforeEach
    void setDirectory() {
        directoryBefore = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", directory.toString());
    }

    @AfterEach
    void restoreDirectory() {
        if (directoryBefore == null) {
            CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", directoryBefore);
        }
    }

    @Test
    void shouldKeepAPictureForTheNextRequest_whenThePageExists() throws Exception {
        Document document = store("two-pages.pdf", new PDRectangle(200, 200), 2);
        try (MockedStatic<PathValidationUtils> _ = keptPictures()) {
            byte[] picture = pictures.ofStoredDocument(document, 2, 96).orElseThrow();

            assertThat(picture).startsWith((byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G');
            assertThat(directory.resolve("two-pages.pdf_2.png")).hasBinaryContent(picture);
            Files.write(directory.resolve("two-pages.pdf_2.png"), new byte[] {2});
            assertThat(pictures.ofStoredDocument(document, 2, 96)).contains(new byte[] {2});
            assertThat(widthOf(pictures.ofStoredDocument(document, 2, 192).orElseThrow())).isEqualTo(533);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 3})
    void shouldKeepNothing_whenTheDocumentHasNoSuchPage(int page) throws Exception {
        Document document = store("two-pages.pdf", new PDRectangle(200, 200), 2);
        try (MockedStatic<PathValidationUtils> _ = keptPictures()) {
            assertThat(pictures.ofStoredDocument(document, page, 96)).isEmpty();
        }
        assertThat(names(directory)).containsExactly("two-pages.pdf");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 95, 300})
    void shouldRefuse_forAnotherResolution(int dpi) {
        assertThatThrownBy(() -> pictures.ofStoredDocument(new Document(), 1, dpi))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldFail_whenTheStoredFileIsNoPdf() throws Exception {
        Document document = store("two-pages.pdf", new PDRectangle(200, 200), 2);
        Files.writeString(directory.resolve("two-pages.pdf"), "not a PDF");
        try (MockedStatic<PathValidationUtils> _ = keptPictures()) {
            assertThatThrownBy(() -> pictures.ofStoredDocument(document, 1, 96)).isInstanceOf(IOException.class);
        }
        assertThat(names(directory)).containsExactly("two-pages.pdf");
    }

    /** The paths of an incoming document are checked by the class that lists it. */
    @Test
    void shouldDrawAnIncomingPageAgain_whenThereIsAnOlderPicture() throws Exception {
        store("scan.pdf", new PDRectangle(120, 160), 1);
        Path kept = keepOlder("scan_1.png");

        byte[] picture = pictures.ofIncomingDocument(directory.resolve("scan.pdf").toFile(), 1).orElseThrow();

        assertThat(widthOf(picture)).isEqualTo(160);
        assertThat(kept).hasBinaryContent(picture);
        assertThat(pictures.ofIncomingDocument(directory.resolve("scan.pdf").toFile(), 2)).isEmpty();
    }

    /** Pixels are not asked for before the size of the page is known. */
    @ParameterizedTest
    @CsvSource({"14400,14400", "36000000,0.001"})
    void shouldNotDrawAPage_whenItIsTooLarge(float width, float height) throws Exception {
        store("scan.pdf", new PDRectangle(width, height), 1);
        File pdf = directory.resolve("scan.pdf").toFile();

        assertThatThrownBy(() -> pictures.ofIncomingDocument(pdf, 1)).isInstanceOf(IOException.class);

        assertThat(names(keptDirectory())).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"612,792,96,true", "612,792,192,true", "14400,14400,96,false", "36000000,0.001,96,false",
            "0.001,36000000,96,false", "0,792,96,false", "NaN,792,96,false", "Infinity,792,96,false",
            "612,792,0,false", "0.001,0.001,96,true"})
    void shouldCountThePixels_whenAPageHasAStrangeSize(float width, float height, int dpi, boolean drawn) {
        PDRectangle page = mock(PDRectangle.class);
        when(page.getWidth()).thenReturn(width);
        when(page.getHeight()).thenReturn(height);

        assertThat(DocumentPagePictureService.isSmallEnough(page, dpi)).isEqualTo(drawn);
    }

    @Test
    void shouldShowNoHalfPicture_whenTwoUsersOpenThePageTogether() throws Exception {
        store("scan.pdf", new PDRectangle(120, 160), 1);
        File pdf = directory.resolve("scan.pdf").toFile();
        pictures.ofIncomingDocument(pdf, 1).orElseThrow();
        Path kept = keptDirectory().resolve("scan_1.png");
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService users = Executors.newFixedThreadPool(3);
        try {
            List<Future<?>> requests = new ArrayList<>();
            for (int user = 0; user < 2; user++) {
                requests.add(users.submit(() -> {
                    start.await();
                    for (int i = 0; i < 8; i++) {
                        pictures.ofIncomingDocument(pdf, 1).orElseThrow();
                    }
                    return null;
                }));
            }
            requests.add(users.submit(() -> {
                start.await();
                for (int i = 0; i < 80; i++) {
                    assertThat(widthOf(Files.readAllBytes(kept))).isEqualTo(160);
                }
                return null;
            }));
            start.countDown();
            for (Future<?> request : requests) {
                request.get(30, TimeUnit.SECONDS);
            }
        } finally {
            start.countDown();
            users.shutdownNow();
            assertThat(users.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        }
        assertThat(names(keptDirectory())).containsExactly("scan_1.png");
    }

    private Path keptDirectory() {
        return DocumentPageCache.getDocumentCacheDir(directory.toString()).toPath();
    }

    private Path keepOlder(String name) throws IOException {
        return Files.write(keptDirectory().resolve(name), new byte[] {1});
    }

    /** {@link DocumentPageCache} has read its directory at the start, so only this is replaced. */
    private MockedStatic<PathValidationUtils> keptPictures() {
        MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS);
        paths.when(() -> PathValidationUtils.resolveConfiguredDirectory(nullable(String.class), eq("DOCUMENT_CACHE_DIR")))
                .thenReturn(directory.toFile());
        paths.when(() -> PathValidationUtils.resolveConfiguredDirectory(nullable(String.class), eq("DOCUMENT_DIR")))
                .thenReturn(directory.toFile());
        return paths;
    }

    private Document store(String name, PDRectangle size, int pages) throws IOException {
        try (PDDocument pdf = new PDDocument()) {
            for (int page = 0; page < pages; page++) {
                pdf.addPage(new PDPage(size));
            }
            pdf.save(directory.resolve(name).toFile());
        }
        Document document = new Document();
        document.setDocfilename(name);
        return document;
    }

    private static int widthOf(byte[] picture) throws IOException {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(picture));
        assertThat(image).as("a complete PNG picture").isNotNull();
        return image.getWidth();
    }

    private static List<String> names(Path directory) throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.map(file -> file.getFileName().toString()).toList();
        }
    }
}
