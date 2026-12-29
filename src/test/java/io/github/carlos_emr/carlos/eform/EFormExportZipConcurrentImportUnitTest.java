/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform;

import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.eform.upload.ImageUploadController;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("eform")
class EFormExportZipConcurrentImportUnitTest {
    @TempDir
    Path images;

    private record Result(List<String> errors, List<String> savedHtml) { }

    private static byte[] zip(Map<String, String> entries) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream output = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                output.putNextEntry(new ZipEntry(entry.getKey()));
                output.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                output.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private static byte[] form(String name, String html) throws IOException {
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("fixture/eform.properties", "form.name=" + name + "\nform.htmlFilename=form.html\n");
        entries.put("fixture/form.html", html);
        return zip(entries);
    }

    /** Pause after actual extraction, before the real importer reads/publishes its files. */
    private static class PausedZip extends ByteArrayInputStream {
        private final CountDownLatch extracted;
        private final CountDownLatch proceed;

        PausedZip(byte[] bytes, CountDownLatch extracted, CountDownLatch proceed) {
            super(bytes);
            this.extracted = extracted;
            this.proceed = proceed;
        }

        @Override
        public void close() throws IOException {
            extracted.countDown();
            try {
                if (!proceed.await(15, TimeUnit.SECONDS)) {
                    throw new IOException("Timed out waiting for the test's import handoff");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Import handoff interrupted", e);
            }
            super.close();
        }
    }

    private Result runImport(byte[] bytes, CountDownLatch extracted, CountDownLatch proceed) throws Exception {
        List<String> saved = new ArrayList<>();
        // All mocks are installed in the import's own thread. Pin the historical
        // millisecond directory name so the old collision is deterministic even
        // on a slow test host; atomic directory allocation is clock-independent.
        try (MockedStatic<ImageUploadController> imageFolder = mockStatic(ImageUploadController.class);
             MockedStatic<EFormUtil> forms = mockStatic(EFormUtil.class);
             MockedConstruction<SimpleDateFormat> clock = mockConstruction(SimpleDateFormat.class,
                     (formatter, context) -> when(formatter.format(any(Date.class))).thenReturn("same-millisecond"))) {
            imageFolder.when(ImageUploadController::getImageFolder).thenReturn(images.toFile());
            forms.when(() -> EFormUtil.saveEForm(any(EForm.class))).thenAnswer(invocation -> {
                saved.add(invocation.<EForm>getArgument(0).getFormHtml());
                return "owned-fixture";
            });
            List<String> errors = new EFormExportZip(Runnable::run).importForm(new PausedZip(bytes, extracted, proceed));
            return new Result(errors, saved);
        }
    }

    @Test
    void shouldRemoveOnlyOwnedPublishedAssets_whenLaterPublicationFails() throws Exception {
        Path blocked = Files.createDirectory(images.resolve("blocked"));
        byte[] archive = zip(Map.of("first.bin", "FAKE first", "second.bin", "FAKE second"));
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var refused = new java.util.concurrent.atomic.AtomicInteger();
        var denied = new java.nio.file.AccessDeniedException(blocked.toString());
        // Root CI bypasses directory permissions. Inject only the later failed link;
        // the earlier hard link, inode identity checks and rollback remain real.
        try (MockedStatic<ImageUploadController> folder = mockStatic(ImageUploadController.class);
             var _ = mockStatic(Files.class, call -> {
                 if (call.getMethod().getName().equals("createLink")
                         && calls.incrementAndGet() == 2) {
                     refused.incrementAndGet();
                     throw denied;
                 }
                 return call.callRealMethod();
             })) {
            folder.when(ImageUploadController::getImageFolder).thenReturn(images.toFile());
            assertThatThrownBy(() -> new EFormExportZip(Runnable::run).importForm(new ByteArrayInputStream(archive)))
                    .isSameAs(denied);
            assertThat(refused.get()).isEqualTo(1);
            try (var files = Files.list(images)) {
                assertThat(files.filter(file -> file.getFileName().toString().endsWith(".bin")).toList()).isEmpty();
            }
            assertThat(stagingDirectories()).isEmpty();
        }
    }

    @Test
    void shouldLeaveMissingAndReplacedAssetsAlone_duringRollback() throws Exception {
        Path source = Files.writeString(images.resolve("source.bin"), "FAKE owned inode");
        Path owned = Files.createLink(images.resolve("owned.bin"), source);
        Path replaced = Files.writeString(images.resolve("replaced.bin"), "FAKE other inode");
        Path absent = images.resolve("absent.bin");
        var failure = new IOException("FAKE publication failure");
        EFormExportZip.rollbackPublishedAssets(Map.of(owned, source, replaced, source, absent, source), failure);
        assertThat(owned).doesNotExist();
        assertThat(Files.readString(replaced)).isEqualTo("FAKE other inode");
        assertThat(absent).doesNotExist();
        assertThat(source).exists();
        assertThat(failure.getSuppressed()).isEmpty();
    }

    @Test
    void shouldRetainCleanupDiagnostics_whenTheFilesystemRefusesRollback() throws Exception {
        Path source = Files.writeString(images.resolve("source.bin"), "FAKE owned inode");
        Path blocked = Files.createDirectory(images.resolve("blocked"));
        Path owned = Files.createLink(blocked.resolve("owned.bin"), source);
        var denied = new java.nio.file.AccessDeniedException(owned.toString());
        // Keep a real published inode and refuse only its unlink, independently of UID.
        try (var _ = mockStatic(Files.class, call -> {
            if (call.getMethod().getName().equals("deleteIfExists") && owned.equals(call.getArgument(0))) throw denied;
            return call.callRealMethod();
        })) {
            var failure = new IOException("FAKE publication failure");
            EFormExportZip.rollbackPublishedAssets(Map.of(owned, source), failure);
            assertThat(failure.getSuppressed()).containsExactly(denied);
            assertThat(owned).exists();
        }
    }

    private List<Path> stagingDirectories() throws IOException {
        try (Stream<Path> paths = Files.list(images.resolve("extractFolder"))) {
            // The persistent empty lease inode is coordination metadata, not extracted data.
            return paths.filter(path -> !path.getFileName().toString()
                    .equals(EFormImagePublicationLock.LOCK_FILE_NAME)).toList();
        }
    }

    @Test
    void simultaneousImportsKeepTheirOwnHtmlAndCleanupCannotDeleteAnotherImportsFiles() throws Exception {
        CountDownLatch extracted = new CountDownLatch(2);
        CountDownLatch firstProceed = new CountDownLatch(1);
        CountDownLatch secondProceed = new CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            Future<Result> first = workers.submit(() -> runImport(form("First", "FIRST-OWNED-HTML"), extracted, firstProceed));
            Future<Result> second = workers.submit(() -> runImport(form("Second", "SECOND-OWNED-HTML"), extracted, secondProceed));
            assertThat(extracted.await(15, TimeUnit.SECONDS)).isTrue();
            List<Path> staged = stagingDirectories();
            assertThat(staged).hasSize(2);
            List<String> contents = new ArrayList<>();
            for (Path directory : staged) {
                contents.add(Files.readString(directory.resolve("form.html")));
            }
            assertThat(contents).containsExactlyInAnyOrder("FIRST-OWNED-HTML", "SECOND-OWNED-HTML");

            firstProceed.countDown();
            Result completed = first.get(15, TimeUnit.SECONDS);
            assertThat(completed.errors()).isEmpty();
            assertThat(completed.savedHtml()).containsExactly("FIRST-OWNED-HTML");
            List<Path> stillOwned = stagingDirectories();
            assertThat(stillOwned).hasSize(1);
            assertThat(Files.readString(stillOwned.getFirst().resolve("form.html"))).isEqualTo("SECOND-OWNED-HTML");

            secondProceed.countDown();
            Result other = second.get(15, TimeUnit.SECONDS);
            assertThat(other.errors()).isEmpty();
            assertThat(other.savedHtml()).containsExactly("SECOND-OWNED-HTML");
            assertThat(stagingDirectories()).isEmpty();
        } finally {
            firstProceed.countDown();
            secondProceed.countDown();
            workers.shutdownNow();
            assertThat(workers.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void failedImportCleansOnlyItsOwnStagingAndLeavesAnotherImportUsable() throws Exception {
        CountDownLatch extracted = new CountDownLatch(2);
        CountDownLatch invalidProceed = new CountDownLatch(1);
        CountDownLatch validProceed = new CountDownLatch(1);
        Map<String, String> malicious = new LinkedHashMap<>();
        malicious.put("fixture/staged.png", "FAILED-IMPORT-ONLY");
        malicious.put("../escape.png", "MUST-NOT-ESCAPE");
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            Future<Result> invalid = workers.submit(() -> runImport(zip(malicious), extracted, invalidProceed));
            Future<Result> valid = workers.submit(() -> runImport(form("Valid", "PRESERVED-HTML"), extracted, validProceed));
            assertThat(extracted.await(15, TimeUnit.SECONDS)).isTrue();
            assertThat(stagingDirectories()).hasSize(2);
            invalidProceed.countDown();
            assertThatThrownBy(() -> invalid.get(15, TimeUnit.SECONDS)).hasCauseInstanceOf(SecurityException.class);
            List<Path> remaining = stagingDirectories();
            assertThat(remaining).hasSize(1);
            assertThat(Files.readString(remaining.getFirst().resolve("form.html"))).isEqualTo("PRESERVED-HTML");
            assertThat(images.resolve("escape.png")).doesNotExist();
            assertThat(images.resolve("staged.png")).doesNotExist();
            validProceed.countDown();
            assertThat(valid.get(15, TimeUnit.SECONDS).savedHtml()).containsExactly("PRESERVED-HTML");
            assertThat(stagingDirectories()).isEmpty();
        } finally {
            invalidProceed.countDown();
            validProceed.countDown();
            workers.shutdownNow();
            assertThat(workers.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void simultaneousImportsOfOneImageKeepOneCompleteWinnerAndReportTheOtherCollision() throws Exception {
        CountDownLatch extracted = new CountDownLatch(2);
        CountDownLatch proceed = new CountDownLatch(1);
        String firstBytes = "FIRST".repeat(1000);
        String secondBytes = "SECOND".repeat(1000);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            Future<Result> first = workers.submit(() -> runImport(zip(Map.of("shared.png", firstBytes)), extracted, proceed));
            Future<Result> second = workers.submit(() -> runImport(zip(Map.of("shared.png", secondBytes)), extracted, proceed));
            assertThat(extracted.await(15, TimeUnit.SECONDS)).isTrue();
            proceed.countDown();
            List<String> errors = new ArrayList<>(first.get(15, TimeUnit.SECONDS).errors());
            errors.addAll(second.get(15, TimeUnit.SECONDS).errors());
            assertThat(errors).singleElement().asString().contains("shared.png", "already exists");
            assertThat(Files.readString(images.resolve("shared.png"))).isIn(firstBytes, secondBytes);
            assertThat(stagingDirectories()).isEmpty();
        } finally {
            proceed.countDown();
            workers.shutdownNow();
            assertThat(workers.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void staleAbsenceObservationCannotOverwriteAnotherWritersNewImage() throws Exception {
        Path destination = images.resolve("shared.png");
        Files.writeString(destination, "OTHER-WRITERS-COMPLETE-IMAGE");
        File stale = mock(File.class);
        when(stale.exists()).thenReturn(false); // The old check-then-open could observe this race.
        when(stale.toPath()).thenReturn(destination);
        when(stale.getPath()).thenReturn(destination.toString());
        try (MockedStatic<ImageUploadController> imageFolder = mockStatic(ImageUploadController.class);
             MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS)) {
            imageFolder.when(ImageUploadController::getImageFolder).thenReturn(images.toFile());
            paths.when(() -> PathValidationUtils.validateGeneratedChildPath("shared.png", images.toFile())).thenReturn(stale);
            List<String> errors = new EFormExportZip(Runnable::run).importForm(new ByteArrayInputStream(zip(Map.of("shared.png", "REPLACEMENT"))));
            assertThat(errors).singleElement().asString().contains("shared.png", "already exists");
        }
        assertThat(Files.readString(destination)).isEqualTo("OTHER-WRITERS-COMPLETE-IMAGE");
        assertThat(stagingDirectories()).isEmpty();
    }

    @Test
    void unusableSharedStagingParentFailsBeforeAnyImagePublication() throws Exception {
        Path occupied = images.resolve("extractFolder");
        Files.writeString(occupied, "EXISTING-FILE");
        ByteArrayInputStream archive = new ByteArrayInputStream(zip(Map.of("new.png", "UNPUBLISHED")));
        try (MockedStatic<ImageUploadController> imageFolder = mockStatic(ImageUploadController.class)) {
            imageFolder.when(ImageUploadController::getImageFolder).thenReturn(images.toFile());
            EFormExportZip importer = new EFormExportZip();
            assertThatThrownBy(() -> importer.importForm(archive))
                    .isInstanceOf(IOException.class);
        }
        assertThat(Files.readString(occupied)).isEqualTo("EXISTING-FILE");
        assertThat(images.resolve("new.png")).doesNotExist();
    }

    @Test
    void publicImageAppearsCompleteAtPublicationAndSurvivesPrivateStagingCleanup() throws Exception {
        Path destination = images.resolve("complete.png");
        String completeBytes = "COMPLETE-ASSET-".repeat(10000);
        java.util.concurrent.atomic.AtomicReference<Path> staged = new java.util.concurrent.atomic.AtomicReference<>();
        try (MockedStatic<ImageUploadController> imageFolder = mockStatic(ImageUploadController.class);
             MockedStatic<Files> files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
            imageFolder.when(ImageUploadController::getImageFolder).thenReturn(images.toFile());
            files.when(() -> Files.createLink(eq(destination), any(Path.class))).thenAnswer(invocation -> {
                Path source = invocation.getArgument(1);
                staged.set(source);
                assertThat(destination).doesNotExist();
                assertThat(Files.readString(source)).isEqualTo(completeBytes);
                Path published = (Path) invocation.callRealMethod();
                // Inspect while the real importer still owns its staging directory, before its
                // method returns: no reader can observe an empty or partly copied public asset.
                assertThat(Files.readString(destination)).isEqualTo(completeBytes);
                assertThat(Files.isSameFile(destination, source)).isTrue();
                return published;
            });
            assertThat(new EFormExportZip(Runnable::run).importForm(new ByteArrayInputStream(
                    zip(Map.of("complete.png", completeBytes))))).isEmpty();
        }
        assertThat(staged.get()).isNotNull().doesNotExist();
        assertThat(Files.readString(destination)).isEqualTo(completeBytes);
        assertThat(stagingDirectories()).isEmpty();
    }

    @Test
    void failedAtomicPublicationLeavesNoPartialAssetAndDoesNotSaveAForm() throws Exception {
        assertPublicationFailure(new IOException("storage refused publication"));
    }

    @Test
    void unsupportedAtomicPublicationFailsClosedWithoutDeletingAnotherImage() throws Exception {
        assertPublicationFailure(new UnsupportedOperationException("hard links unavailable"));
    }

    private void assertPublicationFailure(Exception failure) throws Exception {
        Path destination = images.resolve("unpublished.png");
        Path unrelated = Files.writeString(images.resolve("other.png"), "OTHER-IMPORT-COMPLETE");
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("fixture/eform.properties", "form.name=Owned\nform.htmlFilename=form.html\n");
        entries.put("fixture/form.html", "<img src='unpublished.png'>");
        entries.put("fixture/unpublished.png", "FULL-PRIVATE-ASSET");
        ByteArrayInputStream archive = new ByteArrayInputStream(zip(entries));
        try (MockedStatic<ImageUploadController> imageFolder = mockStatic(ImageUploadController.class);
             MockedStatic<EFormUtil> forms = mockStatic(EFormUtil.class);
             MockedStatic<Files> files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
            imageFolder.when(ImageUploadController::getImageFolder).thenReturn(images.toFile());
            files.when(() -> Files.createLink(eq(destination), any(Path.class))).thenThrow(failure);
            EFormExportZip importer = new EFormExportZip();
            assertThatThrownBy(() -> importer.importForm(archive))
                    .isInstanceOf(IOException.class);
            forms.verify(() -> EFormUtil.saveEForm(any(EForm.class)), never());
        }
        assertThat(destination).doesNotExist();
        assertThat(Files.readString(unrelated)).isEqualTo("OTHER-IMPORT-COMPLETE");
        assertThat(stagingDirectories()).isEmpty();
    }

    @Test
    void formSaveFailureRemovesOnlyAssetPublishedByThisImport() throws Exception {
        Path unrelated = Files.writeString(images.resolve("other.png"), "OTHER-IMPORT-COMPLETE");
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("fixture/eform.properties", "form.name=Owned\nform.htmlFilename=form.html\n");
        entries.put("fixture/form.html", "<img src='published.png'>");
        entries.put("fixture/published.png", "COMPLETE-PUBLISHED-ASSET");
        try (MockedStatic<ImageUploadController> imageFolder = mockStatic(ImageUploadController.class);
             MockedStatic<EFormUtil> forms = mockStatic(EFormUtil.class)) {
            imageFolder.when(ImageUploadController::getImageFolder).thenReturn(images.toFile());
            forms.when(() -> EFormUtil.saveEForm(any(EForm.class))).thenThrow(new IllegalStateException("database unavailable"));
            assertThatThrownBy(() -> new EFormExportZip(Runnable::run).importForm(new ByteArrayInputStream(zip(entries))))
                    .isInstanceOf(IllegalStateException.class).hasMessage("database unavailable");
        }
        assertThat(images.resolve("published.png")).doesNotExist();
        assertThat(Files.readString(unrelated)).isEqualTo("OTHER-IMPORT-COMPLETE");
        assertThat(stagingDirectories()).isEmpty();
    }

    @Test
    void shouldKeepReplacementAndReportCleanupFailure_whenRegistrationRollsBack() throws Exception {
        Path replaced = images.resolve("replacement.png");
        Path blocked = images.resolve("blocked.png");
        Path removed = images.resolve("removed.png");
        IOException cleanupFailure = new IOException("Synthetic cleanup failure");
        Map<String, String> entries = Map.of(
                "eform.properties", "form.name=FAKE rollback\nform.htmlFilename=form.html\n",
                "form.html", "<p>FAKE rollback fixture</p>",
                "replacement.png", "ORIGINAL", "blocked.png", "BLOCKED", "removed.png", "REMOVED");
        try (var folders = mockStatic(ImageUploadController.class);
             var forms = mockStatic(EFormUtil.class);
             MockedStatic<Files> files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
            folders.when(ImageUploadController::getImageFolder).thenReturn(images.toFile());
            files.when(() -> Files.deleteIfExists(blocked)).thenThrow(cleanupFailure);
            forms.when(() -> EFormUtil.saveEForm(any(EForm.class))).thenAnswer(invocation -> {
                Files.delete(replaced);
                Files.writeString(replaced, "REPLACEMENT");
                Files.delete(removed);
                throw new IllegalStateException("Synthetic registration failure");
            });

            assertThatThrownBy(() -> new EFormExportZip(Runnable::run)
                    .importForm(new ByteArrayInputStream(zip(entries))))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Synthetic registration failure")
                    .satisfies(failure -> assertThat(failure.getSuppressed()).containsExactly(cleanupFailure));
        }
        assertThat(Files.readString(replaced)).isEqualTo("REPLACEMENT");
        assertThat(Files.readString(blocked)).isEqualTo("BLOCKED");
        assertThat(removed).doesNotExist();
        assertThat(stagingDirectories()).isEmpty();
    }

    @Test
    void mixedArchiveKeepsTransitiveDependenciesAndSkipsAssetsOwnedOnlyByTheRefusedForm() throws Exception {
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("refused/eform.properties", "form.name=Duplicate\nform.htmlFilename=refused.html\n");
        entries.put("refused/refused.html", "<img src='orphan.png'><img src='shared.png'>");
        entries.put("refused/icons/orphan.png", "REFUSED");
        entries.put("refused/shared.png", "SHARED");
        entries.put("refused/theme.css", "@import 'shared-theme.css';");
        entries.put("refused/styles/shared-theme.css", "@import 'theme.css';"
                + "body { background: url('../icons/background.png'); }");
        entries.put("refused/icons/background.png", "STYLE-DEPENDENCY");
        entries.put("refused/styles/loader.js", "new Image().src='/eform/displayImage?imagefile=script%20icon.png';");
        entries.put("refused/icons/script icon.png", "SCRIPT-DEPENDENCY");
        entries.put("refused/styles/module.mjs", "import('./loader.js');");
        entries.put("retained/eform.properties", "form.name=New\nform.htmlFilename=retained.html\n");
        entries.put("retained/retained.html", "<img src='${oscar_image_path}shared.png'>"
                + "<link rel='stylesheet' href='theme.css'><script type='module' src='module.mjs'></script>"
                + "<img src='https://external.test/orphan.png'><img src='//external.test/orphan.png'>"
                + "<img src='/eform/displayImage?imagefile=orphan%ZZ.png'>");
        entries.put("retained/icons/indirect.png", "RETAINED");
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        try (var folders = mockStatic(ImageUploadController.class);
             var forms = mockStatic(EFormUtil.class);
             var beans = mockStatic(SpringUtils.class)) {
            folders.when(ImageUploadController::getImageFolder).thenReturn(images.toFile());
            forms.when(() -> EFormUtil.formExistsInDB("Duplicate")).thenReturn(true);
            beans.when(() -> SpringUtils.getBean(PlatformTransactionManager.class)).thenReturn(transactions);

            List<String> errors = new EFormExportZip()
                    .importForm(new ByteArrayInputStream(zip(entries)));

            assertThat(errors).containsExactly("Skipped form 'Duplicate', form already exists");
            forms.verify(() -> EFormUtil.saveEForm(any(EForm.class)));
            verify(transactions).commit(any());
        }
        assertThat(images.resolve("orphan.png")).doesNotExist();
        assertThat(Files.readString(images.resolve("shared.png"))).isEqualTo("SHARED");
        assertThat(Files.readString(images.resolve("indirect.png"))).isEqualTo("RETAINED");
        assertThat(images.resolve("theme.css")).exists();
        assertThat(images.resolve("shared-theme.css")).exists();
        assertThat(images.resolve("loader.js")).exists();
        assertThat(images.resolve("module.mjs")).exists();
        assertThat(Files.readString(images.resolve("background.png"))).isEqualTo("STYLE-DEPENDENCY");
        assertThat(Files.readString(images.resolve("script icon.png"))).isEqualTo("SCRIPT-DEPENDENCY");
        assertThat(stagingDirectories()).isEmpty();
    }

    @Test
    void shouldKeepIndirectScriptAndStyleAssets_whenFormsShareTheArchiveRoot() throws Exception {
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("refused/eform.properties", "form.name=Duplicate\nform.htmlFilename=refused.html\n");
        entries.put("retained/eform.properties", "form.name=New\nform.htmlFilename=retained.html\n");
        entries.put("refused.html", "<p>Refused form</p>");
        entries.put("retained.html", "<script src='loader.js'></script><link rel='stylesheet' href='theme.css'>");
        entries.put("loader.js", "new Image().src='/eform/displayImage?imagefile=background.png';");
        entries.put("theme.css", "body { background-image: url('/eform/displayImage?imagefile=texture.png'); }");
        entries.put("background.png", "SCRIPT-DEPENDENCY");
        entries.put("texture.png", "STYLE-DEPENDENCY");
        try (var folders = mockStatic(ImageUploadController.class); var forms = mockStatic(EFormUtil.class)) {
            folders.when(ImageUploadController::getImageFolder).thenReturn(images.toFile());
            forms.when(() -> EFormUtil.formExistsInDB("Duplicate")).thenReturn(true);

            List<String> errors = new EFormExportZip(Runnable::run)
                    .importForm(new ByteArrayInputStream(zip(entries)));

            assertThat(errors).containsExactly("Skipped form 'Duplicate', form already exists");
            forms.verify(() -> EFormUtil.saveEForm(any(EForm.class)));
        }
        assertThat(images.resolve("refused.html")).doesNotExist();
        assertThat(images.resolve("loader.js")).exists();
        assertThat(images.resolve("theme.css")).exists();
        assertThat(Files.readString(images.resolve("background.png"))).isEqualTo("SCRIPT-DEPENDENCY");
        assertThat(Files.readString(images.resolve("texture.png"))).isEqualTo("STYLE-DEPENDENCY");
        assertThat(stagingDirectories()).isEmpty();
    }
}
