/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.CarlosProperties;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

@Tag("unit")
class BillingOutputLockUnitTest {
    @TempDir Path directory;
    private Object oldHome;
    @BeforeEach void configure() { oldHome = CarlosProperties.getInstance().put("HOME_DIR", directory.toString()); }
    @AfterEach void restore() {
        if (oldHome == null) CarlosProperties.getInstance().remove("HOME_DIR");
        else CarlosProperties.getInstance().put("HOME_DIR", oldHome);
    }

    @Test
    void shouldReleaseLease_whenOperationFails() {
        var expected = new IllegalStateException("render failure");
        assertThatThrownBy(() -> BillingOutputLock.run(() -> { throw expected; })).isSameAs(expected);
        var ran = new AtomicBoolean();
        BillingOutputLock.run(() -> ran.set(true));
        assertThat(ran).isTrue();
    }

    @Test
    void shouldRejectMissingConfiguration_beforeOperation() {
        CarlosProperties.getInstance().remove("HOME_DIR");
        var ran = new AtomicBoolean();
        assertThatThrownBy(() -> BillingOutputLock.run(() -> ran.set(true)))
                .isInstanceOfSatisfying(BillingFileWriteException.class, failure ->
                        assertThat(failure.reason()).isEqualTo(BillingFileWriteException.Reason.OUTPUT_FOLDER_UNAVAILABLE));
        assertThat(ran).isFalse();
    }

    @Test
    void shouldReportUnavailableOutputFolder_whenConfiguredFolderWasNeverCreated() {
        // A deployment that sets HOME_DIR but never creates it: Startup only creates the
        // folders it derives itself, so this used to surface as a generic lock failure.
        CarlosProperties.getInstance().setProperty("HOME_DIR", directory.resolve("oscar/billing/download").toString());
        var ran = new AtomicBoolean();
        assertThatThrownBy(() -> BillingOutputLock.run(() -> ran.set(true)))
                .isInstanceOfSatisfying(BillingFileWriteException.class, failure -> {
                    assertThat(failure.reason()).isEqualTo(BillingFileWriteException.Reason.OUTPUT_FOLDER_UNAVAILABLE);
                    assertThat(failure.getMessage()).contains("HOME_DIR").doesNotContain(directory.toString());
                });
        assertThat(ran).isFalse();
    }

    @Test
    void shouldReportUnavailableOutputFolder_whenFolderIsReadOnly() throws Exception {
        // The lock file may predate the permission change, so opening it can still succeed;
        // without the up-front check the run allocated disks and only then failed to write.
        Files.createFile(directory.resolve(".carlos-ohip-disk.lock"));
        Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("r-x------"));
        try {
            assumeFalse(Files.isWritable(directory), "the test user bypasses directory permissions");
            var ran = new AtomicBoolean();
            assertThatThrownBy(() -> BillingOutputLock.run(() -> ran.set(true)))
                    .isInstanceOfSatisfying(BillingFileWriteException.class, failure ->
                            assertThat(failure.reason()).isEqualTo(BillingFileWriteException.Reason.OUTPUT_FOLDER_UNAVAILABLE));
            assertThat(ran).isFalse();
        } finally {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    void shouldRejectSymlinkLock_withoutChangingItsTarget() throws Exception {
        Path target = directory.resolve("unrelated.txt");
        Files.writeString(target, "unchanged");
        Files.createSymbolicLink(directory.resolve(".carlos-ohip-disk.lock"), target);
        var ran = new AtomicBoolean();
        assertThatThrownBy(() -> BillingOutputLock.run(() -> ran.set(true)))
                .isInstanceOfSatisfying(BillingFileWriteException.class, failure ->
                        assertThat(failure.reason()).isEqualTo(BillingFileWriteException.Reason.LOCK_FAILED));
        assertThat(ran).isFalse();
        assertThat(target).hasContent("unchanged");
    }

    @Test
    void shouldReleaseLocalGuard_whenAnotherChannelAlreadyOwnsLock() throws Exception {
        try (var channel = FileChannel.open(directory.resolve(".carlos-ohip-disk.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var lock = channel.lock()) {
            assertThatThrownBy(() -> BillingOutputLock.run(() -> { }))
                    .isInstanceOf(BillingFileWriteException.class).hasMessageContaining("already in progress");
            assertThat(lock.isValid()).isTrue();
        }
        BillingOutputLock.run(() -> { });
    }

    @Test
    void shouldRejectNonDirectoryConfiguration_beforeOperation() throws Exception {
        Path file = directory.resolve("regular.txt");
        Files.writeString(file, "unchanged");
        CarlosProperties.getInstance().setProperty("HOME_DIR", file.toString());
        var ran = new AtomicBoolean();
        assertThatThrownBy(() -> BillingOutputLock.run(() -> ran.set(true)))
                .isInstanceOfSatisfying(BillingFileWriteException.class, failure ->
                        assertThat(failure.reason()).isEqualTo(BillingFileWriteException.Reason.OUTPUT_FOLDER_UNAVAILABLE));
        assertThat(ran).isFalse();
        assertThat(file).hasContent("unchanged");
    }

    @Test
    void shouldRejectAnotherProcess_thenAcquireAfterItExits() throws Exception {
        Path ready = directory.resolve("child-ready");
        var child = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"), ExternalLock.class.getName(),
                directory.toString()).redirectErrorStream(true).redirectOutput(directory.resolve("child.log").toFile()).start();
        try {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!Files.exists(ready) && child.isAlive() && System.nanoTime() < deadline) Thread.sleep(10);
            assertThat(ready).exists();
            var ran = new AtomicBoolean();
            assertThatThrownBy(() -> BillingOutputLock.run(() -> ran.set(true)))
                    .isInstanceOf(BillingFileWriteException.class).hasMessageContaining("already in progress");
            assertThatThrownBy(() -> BillingOutputLock.openDownload(() -> {
                ran.set(true);
                return () -> { };
            })).isInstanceOfSatisfying(BillingFileWriteException.class, failure ->
                    assertThat(failure.reason()).isEqualTo(BillingFileWriteException.Reason.BUSY));
            assertThat(ran).isFalse();
        } finally {
            child.getOutputStream().close();
            if (!child.waitFor(10, TimeUnit.SECONDS)) child.destroyForcibly().waitFor();
        }
        assertThat(child.exitValue()).isZero();
        BillingOutputLock.run(() -> { });
        assertThat(directory.resolve(".carlos-ohip-disk.lock")).isRegularFile();
    }

    @Test
    void shouldReadHistoricalFilesWithoutCreatingALock_whenTheStoreIsReadOnly() throws Exception {
        Path lock = directory.resolve(".carlos-ohip-disk.lock");
        Path archive = Files.writeString(directory.resolve("archived"), "original");
        Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("r-x------"));
        try (var handle = BillingOutputLock.openDownload(() -> openArchive(archive))) {
            assertThat(handle.readAllBytes()).isEqualTo("original".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            assertThat(lock).doesNotExist();
        } finally {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"));
        }
        Files.createFile(lock, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("r--------")));
        try (var handle = BillingOutputLock.openDownload(() -> openArchive(archive))) {
            assertThat(handle.readAllBytes()).isEqualTo("original".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    @Test
    void shouldCloseTheOpenedHandle_whenTheFirstExternalWriterAppears() {
        var closed = new AtomicBoolean();
        assertThatThrownBy(() -> BillingOutputLock.openDownload(() -> {
            try { Files.createFile(directory.resolve(".carlos-ohip-disk.lock")); }
            catch (java.io.IOException failure) { throw new java.io.UncheckedIOException(failure); }
            return () -> closed.set(true);
        })).isInstanceOfSatisfying(BillingFileWriteException.class, failure ->
                assertThat(failure.reason()).isEqualTo(BillingFileWriteException.Reason.BUSY));
        assertThat(closed).isTrue();
        BillingOutputLock.run(() -> { });
    }

    @Test
    void shouldReleaseTheSharedLease_whenTheDownloadOpenerFailsBeforeReturningAHandle() {
        BillingOutputLock.run(() -> { });
        var expected = new IllegalStateException("fixture open failed");
        assertThatThrownBy(() -> BillingOutputLock.openDownload(() -> { throw expected; })).isSameAs(expected);
        BillingOutputLock.run(() -> { });
    }

    @Test
    void shouldKeepTheBusyResult_whenAnExternalWriterAppearsAfterAnEmptyOpen() {
        assertThatThrownBy(() -> BillingOutputLock.openDownload(() -> {
            try { Files.createFile(directory.resolve(".carlos-ohip-disk.lock")); }
            catch (java.io.IOException failure) { throw new java.io.UncheckedIOException(failure); }
            return null;
        })).isInstanceOfSatisfying(BillingFileWriteException.class, failure -> {
            assertThat(failure.reason()).isEqualTo(BillingFileWriteException.Reason.BUSY);
            assertThat(failure.getSuppressed()).isEmpty();
        });
        BillingOutputLock.run(() -> { });
    }

    @Test
    void shouldPreserveAHandleCleanupFailure_whenTheFirstExternalWriterAppears() {
        assertThatThrownBy(() -> BillingOutputLock.openDownload(() -> {
            try { Files.createFile(directory.resolve(".carlos-ohip-disk.lock")); }
            catch (java.io.IOException failure) { throw new java.io.UncheckedIOException(failure); }
            return () -> { throw new java.io.IOException("fixture close failure"); };
        })).isInstanceOfSatisfying(BillingFileWriteException.class, failure -> {
            assertThat(failure.reason()).isEqualTo(BillingFileWriteException.Reason.BUSY);
            assertThat(failure.getSuppressed()).singleElement().isInstanceOf(java.io.IOException.class);
        });
    }

    @Test
    void shouldRefuseTheReadBeforeOpening_whenThisProcessIsGenerating() {
        var ran = new AtomicBoolean();
        BillingOutputLock.run(() -> assertThatThrownBy(() -> BillingOutputLock.openDownload(() -> {
            ran.set(true);
            return () -> { };
        })).isInstanceOfSatisfying(BillingFileWriteException.class, failure ->
                assertThat(failure.reason()).isEqualTo(BillingFileWriteException.Reason.BUSY)));
        assertThat(ran).isFalse();
    }

    @Test
    void shouldClassifyDeniedWriterAndOverlappingReaderLocks_whenChannelOperationsFail() throws Exception {
        var path = Files.createFile(directory.resolve(".carlos-ohip-disk.lock"));
        try (var channels = org.mockito.Mockito.mockStatic(FileChannel.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
            channels.when(() -> FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                    java.nio.file.LinkOption.NOFOLLOW_LINKS)).thenThrow(new java.nio.file.AccessDeniedException("private"));
            assertThatThrownBy(() -> BillingOutputLock.run(() -> { })).isInstanceOfSatisfying(
                    BillingFileWriteException.class, failure -> assertThat(failure.reason())
                            .isEqualTo(BillingFileWriteException.Reason.OUTPUT_FOLDER_UNAVAILABLE));
            var channel = org.mockito.Mockito.mock(FileChannel.class);
            channels.when(() -> FileChannel.open(path, StandardOpenOption.READ, java.nio.file.LinkOption.NOFOLLOW_LINKS)).thenReturn(channel);
            org.mockito.Mockito.when(channel.tryLock(0L, Long.MAX_VALUE, true)).thenThrow(new java.nio.channels.OverlappingFileLockException());
            org.mockito.Mockito.doThrow(new java.io.IOException("private cleanup")).when(channel).close();
            assertThatThrownBy(() -> BillingOutputLock.openDownload(() -> () -> { })).isInstanceOfSatisfying(
                    BillingFileWriteException.class, failure -> {
                        assertThat(failure.reason()).isEqualTo(BillingFileWriteException.Reason.BUSY);
                        assertThat(failure.getCause().getSuppressed()).singleElement().isInstanceOf(java.io.IOException.class);
                    });
        }
        BillingOutputLock.run(() -> { });
    }

    @Test
    void shouldShareTheOpenLeaseAndAllowGenerationWhileStreaming_whenMultipleDownloadsRun() throws Exception {
        BillingOutputLock.run(() -> { });
        var archive = Files.writeString(directory.resolve("archived"), "historical bytes");
        var started = new java.util.concurrent.CountDownLatch(1);
        var proceed = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var first = executor.submit(() -> BillingOutputLock.openDownload(() -> {
                started.countDown();
                try {
                    if (!proceed.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("fixture timed out");
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(interrupted);
                }
                return openArchive(archive);
            }));
            try {
                assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
                try (var second = BillingOutputLock.openDownload(() -> openArchive(archive))) {
                    assertThat(second.read()).isEqualTo((int) 'h');
                }
                assertThatThrownBy(() -> BillingOutputLock.run(() -> { })).isInstanceOfSatisfying(
                        BillingFileWriteException.class, failure -> assertThat(failure.reason()).isEqualTo(BillingFileWriteException.Reason.BUSY));
            } finally { proceed.countDown(); }
            try (var handle = first.get(5, TimeUnit.SECONDS)) {
                BillingOutputLock.run(() -> { });
                assertThat(handle.readAllBytes()).isEqualTo("historical bytes".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        }
    }

    @Test
    void shouldCloseTheOpenedHandle_whenTheSharedFilesystemLockCannotBeReleased() throws Exception {
        var path = Files.createFile(directory.resolve(".carlos-ohip-disk.lock"));
        var closed = new AtomicBoolean();
        try (var channels = org.mockito.Mockito.mockStatic(FileChannel.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
            var channel = org.mockito.Mockito.mock(FileChannel.class);
            var lock = org.mockito.Mockito.mock(java.nio.channels.FileLock.class);
            channels.when(() -> FileChannel.open(path, StandardOpenOption.READ, java.nio.file.LinkOption.NOFOLLOW_LINKS)).thenReturn(channel);
            org.mockito.Mockito.when(channel.tryLock(0, Long.MAX_VALUE, true)).thenReturn(lock);
            org.mockito.Mockito.doThrow(new java.io.IOException("private fixture")).when(lock).release();
            assertThatThrownBy(() -> BillingOutputLock.openDownload(() -> () -> closed.set(true)))
                    .isInstanceOfSatisfying(BillingFileWriteException.class, failure -> {
                        assertThat(failure.reason()).isEqualTo(BillingFileWriteException.Reason.LOCK_FAILED);
                        assertThat(failure.getMessage()).doesNotContain("private fixture");
                    });
            org.mockito.Mockito.verify(channel).close();
        }
        assertThat(closed).isTrue();
        BillingOutputLock.run(() -> { });
    }

    private static java.io.InputStream openArchive(Path archive) {
        try { return Files.newInputStream(archive); }
        catch (java.io.IOException failure) { throw new java.io.UncheckedIOException(failure); }
    }

    /** Separate JVM proving that exclusion is enforced by the shared filesystem lock. */
    public static final class ExternalLock {
        /** Acquires the lock until the parent closes standard input. */
        public static void main(String[] args) throws Exception {
            Path directory = Path.of(args[0]);
            try (var channel = FileChannel.open(directory.resolve(".carlos-ohip-disk.lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                 var lock = channel.lock()) {
                if (!lock.isValid()) throw new IllegalStateException("Child lock unavailable");
                Files.createFile(directory.resolve("child-ready"));
                System.in.read();
            }
        }
    }
}
