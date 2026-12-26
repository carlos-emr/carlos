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

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.activation.DataHandler;
import org.apache.cxf.attachment.AttachmentDataSource;
import org.apache.cxf.attachment.AttachmentDeserializer;
import org.apache.cxf.attachment.AttachmentImpl;
import org.apache.cxf.attachment.LazyAttachmentCollection;
import org.apache.cxf.interceptor.AttachmentInInterceptor;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.interceptor.StaxInInterceptor;
import org.apache.cxf.io.DelegatingInputStream;
import org.apache.cxf.message.Attachment;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.transport.common.gzip.GZIPInInterceptor;
import org.apache.cxf.transport.http.AbstractHTTPDestination;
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
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link SoapRequestGuardInInterceptor} and {@link SoapAttachmentSpillDirectory}
 * (issues #6592, #6676, #6854).
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("security")
@DisplayName("SoapRequestGuardInInterceptor and SoapAttachmentSpillDirectory")
class SoapRequestGuardInInterceptorUnitTest extends CarlosUnitTestBase {

    @Test
    @DisplayName("should register in RECEIVE phase before GZIP, attachment, and StAX interceptors")
    void shouldOrderInReceivePhase_beforeGzipAttachmentAndStax() {
        SoapRequestGuardInInterceptor interceptor = new SoapRequestGuardInInterceptor();

        assertThat(interceptor.getPhase()).isEqualTo(Phase.RECEIVE);
        assertThat(interceptor.getBefore()).contains(
                GZIPInInterceptor.class.getName(),
                AttachmentInInterceptor.class.getName(),
                StaxInInterceptor.class.getName());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "multipart/related; type=\"application/xop+xml\"; boundary=\"b\"",
            "MULTIPART/FORM-DATA; boundary=abc",
            "  multipart/mixed; boundary=xyz",
            // CXF's AttachmentInInterceptor parses MIME whenever "multipart/related" appears anywhere
            // in the value (AttachmentUtil.isTypeSupported), not only as the media type.
            "text/xml; x=\"multipart/related\"; boundary=b",
            "application/soap+xml; charset=UTF-8; type=\"Multipart/Related\""
    })
    @DisplayName("should reject inbound multipart SOAP requests with HTTP 415 without reading stream")
    void shouldRejectMultipartSoap_withHttp415(String contentType) {
        SoapRequestGuardInInterceptor interceptor = new SoapRequestGuardInInterceptor();
        AtomicBoolean read = new AtomicBoolean();
        MockHttpServletResponse response = new MockHttpServletResponse();
        Message message = inboundMessage("text/xml", null, trackingStream(read), response);
        message.put(Message.CONTENT_TYPE, contentType);

        Fault fault = catchThrowableOfType(() -> interceptor.handleMessage(message), Fault.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(415);
        assertThat(read.get()).isFalse();
        assertThat(message.getContent(DelegatingInputStream.class)).isNull();
        assertThat(response.getHeader("Connection")).isEqualTo("close");
    }

    @Test
    @DisplayName("should reject inbound multipart detected via servlet request or protocol headers with HTTP 415")
    void shouldRejectMultipartFromHeaders_withHttp415() {
        SoapRequestGuardInInterceptor interceptor = new SoapRequestGuardInInterceptor();

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/ws/ScheduleService");
        req.setContentType("multipart/related; boundary=abc");
        Message viaServlet = new MessageImpl();
        viaServlet.put(AbstractHTTPDestination.HTTP_REQUEST, req);
        assertThat(catchThrowableOfType(() -> interceptor.handleMessage(viaServlet), Fault.class).getStatusCode())
                .isEqualTo(415);

        Message viaHeader = new MessageImpl();
        viaHeader.put(Message.PROTOCOL_HEADERS, Map.of("Content-Type", List.of("multipart/related; boundary=abc")));
        assertThat(catchThrowableOfType(() -> interceptor.handleMessage(viaHeader), Fault.class).getStatusCode())
                .isEqualTo(415);
    }

    @ParameterizedTest
    @ValueSource(strings = {"gzip", "x-gzip", "deflate", "identity, gzip", "br"})
    @DisplayName("should reject compressed inbound SOAP requests with HTTP 415")
    void shouldRejectCompressedSoap_withHttp415(String encoding) {
        SoapRequestGuardInInterceptor interceptor = new SoapRequestGuardInInterceptor();
        AtomicBoolean read = new AtomicBoolean();
        MockHttpServletResponse response = new MockHttpServletResponse();
        Message message = inboundMessage("text/xml; charset=UTF-8", encoding, trackingStream(read), response);

        Fault fault = catchThrowableOfType(() -> interceptor.handleMessage(message), Fault.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(415);
        assertThat(read.get()).isFalse();
        assertThat(message.getContent(DelegatingInputStream.class)).isNull();
        assertThat(response.getHeader("Connection")).isEqualTo("close");
    }

    @Test
    @DisplayName("should allow uncompressed text/xml SOAP requests with identity or absent Content-Encoding")
    void shouldAllowPlainSoap_withAbsentOrIdentityEncoding() throws Exception {
        SoapRequestGuardInInterceptor interceptor = new SoapRequestGuardInInterceptor(1024);
        byte[] xml = "<soap:Envelope/>".getBytes(StandardCharsets.UTF_8);

        Message noEncoding = inboundMessage("text/xml; charset=UTF-8", null, new ByteArrayInputStream(xml), null);
        interceptor.handleMessage(noEncoding);
        InputStream stream = noEncoding.getContent(InputStream.class);
        assertThat(stream.markSupported()).isFalse();
        assertThatThrownBy(stream::reset).isInstanceOf(IOException.class);
        assertThat(stream.readAllBytes()).isEqualTo(xml);

        Message identity = inboundMessage("application/soap+xml", "identity", new ByteArrayInputStream(xml), null);
        interceptor.handleMessage(identity);
        assertThat(identity.getContent(InputStream.class).readAllBytes()).isEqualTo(xml);
    }

    @Test
    @DisplayName("should allow a SOAP 1.2 action that merely mentions multipart, which CXF does not parse as MIME")
    void shouldAllowSoapAction_withMultipartWordButNoMimeType() throws Exception {
        SoapRequestGuardInInterceptor interceptor = new SoapRequestGuardInInterceptor(1024);
        byte[] xml = "<soap:Envelope/>".getBytes(StandardCharsets.UTF_8);
        Message message = inboundMessage("application/soap+xml; action=\"urn:multipartSync\"", null,
                new ByteArrayInputStream(xml), null);

        interceptor.handleMessage(message);

        assertThat(message.getContent(InputStream.class).readAllBytes()).isEqualTo(xml);
    }

    @Test
    @DisplayName("should reject a multipart/related parameter in protocol headers with HTTP 415")
    void shouldRejectMultipartParameter_inProtocolHeaders() {
        SoapRequestGuardInInterceptor interceptor = new SoapRequestGuardInInterceptor();
        Message viaHeader = new MessageImpl();
        viaHeader.put(Message.PROTOCOL_HEADERS,
                Map.of("Content-Type", List.of("text/xml; x=\"multipart/related\"; boundary=b")));

        assertThat(catchThrowableOfType(() -> interceptor.handleMessage(viaHeader), Fault.class).getStatusCode())
                .isEqualTo(415);
    }

    @Test
    @DisplayName("should reject declared oversized Content-Length with HTTP 413 without reading body")
    void shouldRejectOversizedContentLength_withHttp413() {
        SoapRequestGuardInInterceptor interceptor = new SoapRequestGuardInInterceptor(128);
        AtomicBoolean read = new AtomicBoolean();
        MockHttpServletResponse response = new MockHttpServletResponse();
        Message message = inboundMessage("text/xml", null, trackingStream(read), response);
        message.put(Message.PROTOCOL_HEADERS, Map.of("Content-Length", List.of("129")));

        Fault fault = catchThrowableOfType(() -> interceptor.handleMessage(message), Fault.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(413);
        assertThat(read.get()).isFalse();
        assertThat(message.getContent(DelegatingInputStream.class)).isNull();
        assertThat(response.getHeader("Connection")).isEqualTo("close");
    }

    @Test
    @DisplayName("should abort streamed body exceeding ceiling with HTTP 413 and clear DelegatingInputStream")
    void shouldAbortOversizedStreamedBody_withHttp413() {
        SoapRequestGuardInInterceptor interceptor = new SoapRequestGuardInInterceptor(64);
        byte[] oversized = new byte[128];
        MockHttpServletResponse response = new MockHttpServletResponse();
        Message message = inboundMessage("text/xml", null, new ByteArrayInputStream(oversized), response);

        interceptor.handleMessage(message);
        InputStream bounded = message.getContent(InputStream.class);

        Fault fault = catchThrowableOfType(bounded::readAllBytes, Fault.class);
        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(413);
        assertThat(fault.getFaultCode()).isEqualTo(Fault.FAULT_CODE_CLIENT);
        assertThat(message.getContent(DelegatingInputStream.class)).isNull();
        assertThat(response.getHeader("Connection")).isEqualTo("close");

        // CXF's WireTapIn wraps faults thrown while reading the stream.
        message.setContent(Exception.class, new Fault(fault));
        interceptor.handleFault(message);
        assertThat(message.getContent(Exception.class)).isSameAs(fault);
    }

    @Test
    @DisplayName("should leave other wrapped faults unchanged when the stream stays within the limit")
    void shouldPreserveUnrelatedFault_whenStreamIsAtLimit() throws IOException {
        SoapRequestGuardInInterceptor interceptor = new SoapRequestGuardInInterceptor(64);
        Message message = inboundMessage("text/xml", null, new ByteArrayInputStream(new byte[64]), null);
        interceptor.handleMessage(message);
        assertThat(message.getContent(InputStream.class).readAllBytes()).hasSize(64);
        Fault wrapped = new Fault(new Fault(new IllegalArgumentException("unrelated")));
        message.setContent(Exception.class, wrapped);

        interceptor.handleFault(message);

        assertThat(message.getContent(Exception.class)).isSameAs(wrapped);
    }

    @Test
    @DisplayName("should wrap DelegatingInputStream target without recursion when both message keys point to it")
    void shouldWrapDelegatingInputStream_whenSharedAcrossContentKeys() throws Exception {
        SoapRequestGuardInInterceptor interceptor = new SoapRequestGuardInInterceptor(32);
        byte[] payload = "<soap:Envelope/>".getBytes(StandardCharsets.UTF_8);
        DelegatingInputStream delegating = new DelegatingInputStream(new ByteArrayInputStream(payload));
        Message message = new MessageImpl();
        message.put(Message.CONTENT_TYPE, "text/xml");
        message.setContent(InputStream.class, delegating);
        message.setContent(DelegatingInputStream.class, delegating);

        interceptor.handleMessage(message);

        assertThat(message.getContent(InputStream.class)).isSameAs(delegating);
        assertThat(delegating.getInputStream().markSupported()).isFalse();
        assertThat(delegating.readAllBytes()).isEqualTo(payload);
    }

    @Test
    @DisplayName("should ignore outbound requestor messages so outbound MCEDT clients are unaffected")
    void shouldIgnoreOutboundMessages_forRequestorClientCalls() {
        SoapRequestGuardInInterceptor interceptor = new SoapRequestGuardInInterceptor();
        Message outbound = new MessageImpl();
        outbound.put(Message.REQUESTOR_ROLE, Boolean.TRUE);
        outbound.put(Message.CONTENT_TYPE, "multipart/related; boundary=mcedt");

        interceptor.handleMessage(outbound);
    }

    @Test
    @DisplayName("should release and close cached AttachmentDataSource streams and delete real spill files on fault")
    void shouldCloseCachedAttachmentStreams_onHandleFault(@TempDir Path tempDir) throws Exception {
        SoapRequestGuardInInterceptor interceptor = new SoapRequestGuardInInterceptor();
        InputStream stream = mock(InputStream.class);
        AttachmentDataSource dataSource = mock(AttachmentDataSource.class);
        when(dataSource.isCached()).thenReturn(true);
        when(dataSource.getInputStream()).thenReturn(stream);
        AttachmentImpl attachment = new AttachmentImpl("cid:part1", new DataHandler(dataSource));

        LazyAttachmentCollection lazy = mock(LazyAttachmentCollection.class);
        when(lazy.getLoadedAttachments()).thenReturn(List.of(attachment));

        Message message = new MessageImpl();
        message.setAttachments(lazy);

        interceptor.handleFault(message);

        verify(dataSource).release();
        verify(stream).close();

        // Exercise a real spilled AttachmentDataSource held via hold(message) and verify immediate deletion.
        File spillDir = SoapAttachmentSpillDirectory.resolveOrCreate(tempDir);
        Message realMsg = new MessageImpl();
        realMsg.put(AttachmentDeserializer.ATTACHMENT_DIRECTORY, spillDir);
        realMsg.put(AttachmentDeserializer.ATTACHMENT_MEMORY_THRESHOLD, "1");
        AttachmentDataSource realSpill = new AttachmentDataSource(
                "application/octet-stream",
                new ByteArrayInputStream("spilled-payload-bytes".getBytes(StandardCharsets.UTF_8)));
        realSpill.hold(realMsg);
        try (var before = Files.list(spillDir.toPath())) {
            assertThat(before.toList()).hasSize(1);
        }
        realMsg.setAttachments(List.<Attachment>of(new AttachmentImpl("cid:real", new DataHandler(realSpill))));

        interceptor.handleFault(realMsg);

        try (var after = Files.list(spillDir.toPath())) {
            assertThat(after.toList())
                    .as("held attachment spill temp file must be deleted immediately on fault")
                    .isEmpty();
        }
    }

    @Test
    @DisplayName("should initialize dedicated CXF spill directory, tighten permissions, verify owner, and refuse symlinks")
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
                .hasRootCauseMessage("CXF attachment spill directory is not owned by the current service account");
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

    @Test
    @DisplayName("should enforce byte cap on single-byte read, skip, and non-delegating input streams")
    void shouldEnforceByteCap_onSingleByteReadSkipAndPlainStream() throws Exception {
        SoapRequestGuardInInterceptor interceptor = new SoapRequestGuardInInterceptor(4);
        Message plain = new MessageImpl();
        plain.put(Message.CONTENT_TYPE, "text/xml");
        plain.setContent(InputStream.class, new ByteArrayInputStream("abcde".getBytes(StandardCharsets.UTF_8)));

        interceptor.handleMessage(plain);
        InputStream bounded = plain.getContent(InputStream.class);
        assertThat(bounded.read()).isEqualTo('a');
        assertThat(bounded.skip(2)).isEqualTo(2L);
        assertThat(bounded.read()).isEqualTo('d');
        Fault fault = catchThrowableOfType(bounded::read, Fault.class);
        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(413);

        // Null message and message without attachments must be safe no-ops in handleFault.
        interceptor.handleFault(null);
        interceptor.handleFault(new MessageImpl());
    }

    private static Message inboundMessage(
            String contentType,
            String contentEncoding,
            InputStream body,
            MockHttpServletResponse response) {
        Message message = new MessageImpl();
        message.put(Message.CONTENT_TYPE, contentType);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ws/LoginService");
        request.setContentType(contentType);
        if (contentEncoding != null) {
            request.addHeader("Content-Encoding", contentEncoding);
            message.put(Message.PROTOCOL_HEADERS, Map.of("Content-Encoding", List.of(contentEncoding)));
        }
        message.put(AbstractHTTPDestination.HTTP_REQUEST, request);
        if (response != null) {
            message.put(AbstractHTTPDestination.HTTP_RESPONSE, response);
        }
        if (body != null) {
            DelegatingInputStream delegating = new DelegatingInputStream(body);
            message.setContent(InputStream.class, delegating);
            message.setContent(DelegatingInputStream.class, delegating);
        }
        return message;
    }

    private static InputStream trackingStream(AtomicBoolean readFlag) {
        return new InputStream() {
            @Override
            public int read() {
                readFlag.set(true);
                return -1;
            }
        };
    }
}
