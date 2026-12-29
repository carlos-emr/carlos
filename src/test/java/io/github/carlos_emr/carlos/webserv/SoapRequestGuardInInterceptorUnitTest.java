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
package io.github.carlos_emr.carlos.webserv;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

@Tag("unit")
@Tag("security")
class SoapRequestGuardInInterceptorUnitTest {
    private final SoapRequestGuardInInterceptor guard = new SoapRequestGuardInInterceptor(4);
    private final MockHttpServletRequest request = spy(new MockHttpServletRequest());
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    private InputStream open() throws IOException {
        return guard.open(new SoapRequestContext(request, response));
    }

    private void rejectBeforeRead(int status) throws Exception {
        assertThatThrownBy(this::open).isInstanceOfSatisfying(SoapRequestRejection.class, rejection -> {
            assertThat(rejection.getStatusCode()).isEqualTo(status);
            assertThat(rejection.getFaultCode()).isEqualTo("Client");
        });
        verify(request, never()).getInputStream();
        assertThat(response.getHeader("Connection")).isEqualTo("close");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "multipart/related; type=\"application/xop+xml\"; boundary=\"b\"",
            "MULTIPART/FORM-DATA; boundary=abc",
            "  multipart/mixed; boundary=xyz",
            "text/xml; x=\"multipart/related\"; boundary=b",
            "application/soap+xml; charset=UTF-8; type=\"Multipart/Related\""
    })
    @DisplayName("should reject inbound multipart SOAP requests with HTTP 415 without reading stream")
    void shouldRejectMultipartSoap_withHttp415(String contentType) throws Exception {
        request.setContentType(contentType);
        rejectBeforeRead(415);
    }

    @Test
    void shouldRejectMultipartFromHeaders_withHttp415() throws Exception {
        request.setContentType("text/xml");
        request.addHeader("Content-Type", "multipart/related");
        rejectBeforeRead(415);
    }

    @ParameterizedTest
    @ValueSource(strings = {"gzip", "x-gzip", "deflate", "identity, gzip", "br"})
    void shouldRejectCompressedSoap_withHttp415(String encoding) throws Exception {
        request.addHeader("Content-Encoding", "identity");
        request.addHeader("content-encoding", encoding);
        rejectBeforeRead(415);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"identity", "  IDENTITY ", "identity, identity"})
    void shouldAllowPlainSoap_withAbsentOrIdentityEncoding(String encoding) throws Exception {
        if (encoding != null) request.addHeader("Content-Encoding", encoding);
        request.setContentType("text/xml; action=MultipartUpload");
        request.setContent("test".getBytes(StandardCharsets.UTF_8));
        assertThat(open().readAllBytes()).isEqualTo("test".getBytes(StandardCharsets.UTF_8));
        assertThat(response.containsHeader("Connection")).isFalse();
    }

    @Test
    void shouldRejectOversizedContentLength_withHttp413() throws Exception {
        request.setContent(new byte[2]);
        request.addHeader("Content-Length", "5");
        rejectBeforeRead(413);
    }

    @Test
    void shouldRefuseOversizedDeclaredBodyWithoutOpeningTheInputStream() throws Exception {
        request.setContent(new byte[5]);
        rejectBeforeRead(413);
    }

    private InputStream chunked(int size) throws IOException {
        var chunked = new MockHttpServletRequest() {
            @Override public long getContentLengthLong() { return -1; }
        };
        chunked.setContent(new byte[size]);
        return guard.open(new SoapRequestContext(chunked, response));
    }

    @Test
    void shouldAbortOversizedStreamedBody_withHttp413() throws Exception {
        assertThatThrownBy(() -> chunked(6).readAllBytes()).isInstanceOfSatisfying(SoapRequestRejection.class,
                rejection -> assertThat(rejection.getStatusCode()).isEqualTo(413));
        assertThat(response.getHeader("Connection")).isEqualTo("close");
        assertThat(chunked(4).readAllBytes()).hasSize(4);
    }

    @Test
    void shouldEnforceByteCap_onSingleByteReadSkipAndTransferTo() throws Exception {
        var input = chunked(5);
        assertThat(input.markSupported()).isFalse();
        assertThatThrownBy(input::reset).isInstanceOf(IOException.class);
        assertThat(input.skip(4)).isEqualTo(4);
        assertThatThrownBy(input::read).isInstanceOf(SoapRequestRejection.class);
        assertThatThrownBy(() -> chunked(5).skip(5)).isInstanceOf(SoapRequestRejection.class);
        assertThatThrownBy(() -> chunked(5).transferTo(java.io.OutputStream.nullOutputStream()))
                .isInstanceOf(SoapRequestRejection.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/ws/LabUploadService", "/ws/LabUploadService/"})
    void shouldKeepFiveMinuteReceiveBudgetForBatchLabUploads(String path) throws Exception {
        var clock = new AtomicLong();
        var timed = new SoapRequestGuardInInterceptor(16, clock::get);
        request.setServletPath(path);
        request.setContent(new byte[10]);
        var stream = timed.open(new SoapRequestContext(request, response));
        clock.set(java.time.Duration.ofMinutes(5).toNanos() - 1);
        assertThat(stream.read()).isZero();
        clock.incrementAndGet();
        assertThatThrownBy(stream::read).isInstanceOfSatisfying(SoapRequestRejection.class,
                rejection -> assertThat(rejection.getStatusCode()).isEqualTo(408));
    }

    @Test
    void shouldEnforcePerEndpointBodyCapsAndDefaultReceiveTimeout_forSoapServices() throws Exception {
        assertThat(SoapRequestGuardInInterceptor.bodyLimitForService("LoginService"))
                .isEqualTo(SoapRequestGuardInInterceptor.LOGIN_MAX_INBOUND_BODY_BYTES);
        assertThat(SoapRequestGuardInInterceptor.bodyLimitForService("LabUploadService"))
                .isEqualTo(SoapRequestGuardInInterceptor.MAX_INBOUND_BODY_BYTES);
        assertThat(SoapRequestGuardInInterceptor.bodyLimitForService("DocumentService"))
                .isEqualTo(SoapRequestGuardInInterceptor.DEFAULT_MAX_INBOUND_BODY_BYTES);
        assertThat(SoapRequestGuardInInterceptor.bodyLimitForService(null))
                .isEqualTo(SoapRequestGuardInInterceptor.DEFAULT_MAX_INBOUND_BODY_BYTES);

        var defaultGuard = new SoapRequestGuardInInterceptor();
        var loginReq = new MockHttpServletRequest("POST", "/carlos/ws/LoginService");
        loginReq.setServletPath("/ws/LoginService");
        loginReq.addHeader("Content-Length", String.valueOf(SoapRequestGuardInInterceptor.LOGIN_MAX_INBOUND_BODY_BYTES + 1));
        assertThatThrownBy(() -> defaultGuard.open(new SoapRequestContext(loginReq, new MockHttpServletResponse())))
                .isInstanceOfSatisfying(SoapRequestRejection.class, r -> assertThat(r.getStatusCode()).isEqualTo(413));

        var docReq = new MockHttpServletRequest("POST", "/carlos/ws/DocumentService");
        docReq.setServletPath("/ws/DocumentService");
        docReq.addHeader("Content-Length", String.valueOf(SoapRequestGuardInInterceptor.DEFAULT_MAX_INBOUND_BODY_BYTES + 1));
        assertThatThrownBy(() -> defaultGuard.open(new SoapRequestContext(docReq, new MockHttpServletResponse())))
                .isInstanceOfSatisfying(SoapRequestRejection.class, r -> assertThat(r.getStatusCode()).isEqualTo(413));

        var clock = new AtomicLong();
        var timed = new SoapRequestGuardInInterceptor(SoapRequestGuardInInterceptor.MAX_INBOUND_BODY_BYTES, clock::get);
        var scheduleReq = new MockHttpServletRequest("POST", "/carlos/ws/ScheduleService");
        scheduleReq.setServletPath("/ws/ScheduleService");
        scheduleReq.setContent(new byte[10]);
        var stream = timed.open(new SoapRequestContext(scheduleReq, new MockHttpServletResponse()));
        clock.set(SoapRequestGuardInInterceptor.DEFAULT_RECEIVE_TIMEOUT.toNanos() - 1);
        assertThat(stream.read()).isZero();
        clock.incrementAndGet();
        assertThatThrownBy(stream::read).isInstanceOfSatisfying(SoapRequestRejection.class,
                rejection -> assertThat(rejection.getStatusCode()).isEqualTo(408));
    }

    @Test
    void shouldPreserveEndOfStreamAtLimit_afterEmptyReadsAndSkips() throws Exception {
        var input = chunked(4);
        var bytes = new byte[4];
        assertThat(input.read(bytes)).isEqualTo(4);
        assertThat(input.read(bytes, 0, 0)).isZero();
        assertThat(input.skip(0)).isZero();
        assertThat(input.skip(1)).isZero();
        assertThat(input.read()).isEqualTo(-1);
        assertThat(input.read(bytes)).isEqualTo(-1);
    }

    @Test
    void shouldCheckLabDeadlineWhenReadingEndOfStreamAtByteLimit() throws Exception {
        var clock = new AtomicLong();
        var timed = new SoapRequestGuardInInterceptor(4, clock::get);
        var chunked = new MockHttpServletRequest() {
            @Override public long getContentLengthLong() { return -1; }
        };
        chunked.setServletPath("/ws/LabUploadService");
        chunked.setContent(new byte[4]);
        var stream = timed.open(new SoapRequestContext(chunked, response));
        var buffer = new byte[8];
        assertThat(stream.read(buffer)).isEqualTo(4);
        clock.set(SoapRequestGuardInInterceptor.LAB_RECEIVE_TIMEOUT.toNanos());
        assertThatThrownBy(() -> stream.read(buffer)).isInstanceOfSatisfying(SoapRequestRejection.class,
                rejection -> assertThat(rejection.getStatusCode()).isEqualTo(408));
    }

    @ParameterizedTest
    @ValueSource(ints = {20, SoapRequestBody.MEMORY_LIMIT, SoapRequestBody.MEMORY_LIMIT + 1,
            SoapRequestBody.MEMORY_LIMIT + 32770})
    void shouldReplayTheOriginalBytesAndReleaseTheSpillOnClose(int size, @TempDir Path directory) throws Exception {
        byte[] data = new byte[size];
        data[0] = 3;
        data[size - 1] = 7;
        try (var body = SoapRequestBody.capture(new ByteArrayInputStream(data), directory)) {
            try (var first = body.open()) { assertThat(first.readAllBytes()).isEqualTo(data); }
            try (var second = body.open()) { assertThat(second.readAllBytes()).isEqualTo(data); }
        }
        assertThat(directory).isEmptyDirectory();
    }

    @Test
    void shouldRemoveIncompleteSpillWhenTheStreamFails(@TempDir Path directory) {
        var broken = new InputStream() {
            int remaining = SoapRequestBody.MEMORY_LIMIT + 10;
            @Override public int read() throws IOException {
                if (--remaining < 0) throw new IOException("fixture ended");
                return 1;
            }
        };
        assertThatThrownBy(() -> SoapRequestBody.capture(broken, directory)).isInstanceOf(IOException.class);
        assertThat(directory).isEmptyDirectory();
    }

    @Test
    @DisplayName("should initialize dedicated SOAP spill directory, tighten permissions, verify owner, and refuse symlinks")
    void shouldInitializeSpillDirectoryAndRefuseSymlink_whenResolved(@TempDir Path tempDir) throws Exception {
        File defaultDir = SoapAttachmentSpillDirectory.resolveOrCreate();
        assertThat(defaultDir).isDirectory();
        assertThat(defaultDir.getName()).isEqualTo(SoapAttachmentSpillDirectory.SUBDIRECTORY_NAME);

        File dir = SoapAttachmentSpillDirectory.resolveOrCreate(tempDir);
        assertThat(dir).isDirectory();
        assertThat(dir.getName()).isEqualTo(SoapAttachmentSpillDirectory.SUBDIRECTORY_NAME);
        assertThat(Files.getPosixFilePermissions(dir.toPath()))
                .isEqualTo(SoapAttachmentSpillDirectory.OWNER_ONLY_DIR_PERMS);

        // Pre-existing directory with looser 0755 permissions must be tightened to 0700.
        Files.setPosixFilePermissions(dir.toPath(), PosixFilePermissions.fromString("rwxr-xr-x"));
        assertThat(SoapAttachmentSpillDirectory.resolveOrCreate(tempDir)).isEqualTo(dir);
        assertThat(Files.getPosixFilePermissions(dir.toPath()))
                .isEqualTo(SoapAttachmentSpillDirectory.OWNER_ONLY_DIR_PERMS);

        // An owner that cannot be confirmed fails closed: a private fallback could not be confirmed either.
        assertThatThrownBy(() -> SoapAttachmentSpillDirectory.resolveOrCreate(tempDir, "nonexistent-other-owner"))
                .isInstanceOf(java.io.UncheckedIOException.class);
        assertThatThrownBy(() -> SoapAttachmentSpillDirectory.resolveOrCreate(tempDir, "  "))
                .isInstanceOf(java.io.UncheckedIOException.class);
        assertThatThrownBy(() -> SoapAttachmentSpillDirectory.resolveOrCreate(tempDir, null))
                .isInstanceOf(java.io.UncheckedIOException.class);
    }

    @Test
    @DisplayName("should fail closed when the spill directory and its fallback belong to another real account")
    void shouldFailClosed_whenOwnedByAnotherExistingAccount(@TempDir Path tempDir) throws Exception {
        // Both names exist on Linux; the directories below are owned by whichever one runs the test.
        String otherAccount = "root".equals(System.getProperty("user.name")) ? "nobody" : "root";
        org.junit.jupiter.api.Assumptions.assumeTrue(lookupSucceeds(tempDir, otherAccount),
                "needs a second POSIX account to own nothing here");

        assertThatThrownBy(() -> SoapAttachmentSpillDirectory.resolveOrCreate(tempDir, otherAccount))
                .isInstanceOf(java.io.UncheckedIOException.class)
                .hasRootCauseMessage("SOAP request spill directory is not owned by the current service account");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    @DisplayName("should refuse a missing or blank java.io.tmpdir instead of spilling into the working directory")
    void shouldRefuseSpillDirectory_whenTmpDirIsMissingOrBlank(String tmpDir) {
        assertThatThrownBy(() -> SoapAttachmentSpillDirectory.resolveOrCreateIn(tmpDir))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("System property java.io.tmpdir is not configured");
    }

    private static boolean lookupSucceeds(Path anyPath, String account) {
        try {
            anyPath.getFileSystem().getUserPrincipalLookupService().lookupPrincipalByName(account);
            return true;
        } catch (IOException | UnsupportedOperationException e) {
            return false;
        }
    }

    @Test
    @DisplayName("should never use a squatted spill name and fall back to a fresh private directory instead")
    void shouldUseFreshPrivateDirectory_whenSpillNameIsSquatted(@TempDir Path tempDir) throws Exception {
        // A regular file at the fixed name is left alone; startup gets a new owner-only directory.
        Path fileBase = Files.createDirectories(tempDir.resolve("regular-file-test"));
        Path squattedFile = fileBase.resolve(SoapAttachmentSpillDirectory.SUBDIRECTORY_NAME);
        Files.writeString(squattedFile, "not-a-dir");
        File fromFile = SoapAttachmentSpillDirectory.resolveOrCreate(fileBase);
        assertPrivateFallback(fromFile, fileBase);
        assertThat(Files.readString(squattedFile)).isEqualTo("not-a-dir");

        // A symbolic link at the fixed name is never followed, and its target keeps its permissions.
        Path symlinkBase = Files.createDirectories(tempDir.resolve("symlink-test"));
        Path realTarget = Files.createDirectories(tempDir.resolve("outside"));
        Files.setPosixFilePermissions(realTarget, PosixFilePermissions.fromString("rwxr-xr-x"));
        Path squattedLink = symlinkBase.resolve(SoapAttachmentSpillDirectory.SUBDIRECTORY_NAME);
        Files.createSymbolicLink(squattedLink, realTarget);
        File fromLink = SoapAttachmentSpillDirectory.resolveOrCreate(symlinkBase);
        assertPrivateFallback(fromLink, symlinkBase);
        assertThat(Files.isSymbolicLink(squattedLink)).isTrue();
        assertThat(Files.readSymbolicLink(squattedLink)).isEqualTo(realTarget);
        assertThat(Files.getPosixFilePermissions(realTarget)).isEqualTo(PosixFilePermissions.fromString("rwxr-xr-x"));

        // Each start gets its own unpredictable name, so a squatter cannot pre-create the fallback.
        assertThat(SoapAttachmentSpillDirectory.resolveOrCreate(fileBase)).isNotEqualTo(fromFile);
    }

    private static void assertPrivateFallback(File dir, Path base) throws IOException {
        assertThat(dir).isDirectory();
        assertThat(Files.isSymbolicLink(dir.toPath())).isFalse();
        assertThat(dir.toPath().getParent()).isEqualTo(base.toAbsolutePath().normalize());
        assertThat(dir.getName()).startsWith(SoapAttachmentSpillDirectory.SUBDIRECTORY_NAME + "-");
        assertThat(Files.getPosixFilePermissions(dir.toPath()))
                .isEqualTo(SoapAttachmentSpillDirectory.OWNER_ONLY_DIR_PERMS);
    }
}
