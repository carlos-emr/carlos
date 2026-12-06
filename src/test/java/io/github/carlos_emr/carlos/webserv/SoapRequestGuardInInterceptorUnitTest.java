/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.webserv;

import jakarta.activation.DataHandler;
import org.apache.cxf.attachment.AttachmentDataSource;
import org.apache.cxf.attachment.AttachmentImpl;
import org.apache.cxf.attachment.LazyAttachmentCollection;
import org.apache.cxf.interceptor.AttachmentInInterceptor;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.interceptor.StaxInInterceptor;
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
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
class SoapRequestGuardInInterceptorUnitTest {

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
            "  multipart/mixed; boundary=xyz"
    })
    @DisplayName("should reject inbound multipart SOAP requests with HTTP 415 without reading stream")
    void shouldRejectMultipartSoap_withHttp415(String contentType) {
        SoapRequestGuardInInterceptor interceptor = new SoapRequestGuardInInterceptor();
        AtomicBoolean read = new AtomicBoolean();
        Message message = inboundMessage("text/xml", null, trackingStream(read));
        message.put(Message.CONTENT_TYPE, contentType);

        Fault fault = catchThrowableOfType(() -> interceptor.handleMessage(message), Fault.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(415);
        assertThat(read.get()).isFalse();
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
        Message message = inboundMessage("text/xml; charset=UTF-8", encoding, trackingStream(read));

        Fault fault = catchThrowableOfType(() -> interceptor.handleMessage(message), Fault.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(415);
        assertThat(read.get()).isFalse();
    }

    @Test
    @DisplayName("should allow uncompressed text/xml SOAP requests with identity or absent Content-Encoding")
    void shouldAllowPlainSoap_withAbsentOrIdentityEncoding() throws Exception {
        SoapRequestGuardInInterceptor interceptor = new SoapRequestGuardInInterceptor(1024);
        byte[] xml = "<soap:Envelope/>".getBytes(StandardCharsets.UTF_8);

        Message noEncoding = inboundMessage("text/xml; charset=UTF-8", null, new ByteArrayInputStream(xml));
        interceptor.handleMessage(noEncoding);
        assertThat(noEncoding.getContent(InputStream.class).readAllBytes()).isEqualTo(xml);

        Message identity = inboundMessage("application/soap+xml", "identity", new ByteArrayInputStream(xml));
        interceptor.handleMessage(identity);
        assertThat(identity.getContent(InputStream.class).readAllBytes()).isEqualTo(xml);
    }

    @Test
    @DisplayName("should reject declared oversized Content-Length with HTTP 413 without reading body")
    void shouldRejectOversizedContentLength_withHttp413() {
        SoapRequestGuardInInterceptor interceptor = new SoapRequestGuardInInterceptor(128);
        AtomicBoolean read = new AtomicBoolean();
        Message message = inboundMessage("text/xml", null, trackingStream(read));
        message.put(Message.PROTOCOL_HEADERS, Map.of("Content-Length", List.of("129")));

        Fault fault = catchThrowableOfType(() -> interceptor.handleMessage(message), Fault.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(413);
        assertThat(read.get()).isFalse();
    }

    @Test
    @DisplayName("should abort streamed body exceeding ceiling with HTTP 413")
    void shouldAbortOversizedStreamedBody_withHttp413() {
        SoapRequestGuardInInterceptor interceptor = new SoapRequestGuardInInterceptor(64);
        byte[] oversized = new byte[128];
        Message message = inboundMessage("text/xml", null, new ByteArrayInputStream(oversized));

        interceptor.handleMessage(message);
        InputStream bounded = message.getContent(InputStream.class);

        Fault fault = catchThrowableOfType(bounded::readAllBytes, Fault.class);
        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(413);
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
    @DisplayName("should close cached AttachmentDataSource streams immediately on fault paths")
    void shouldCloseCachedAttachmentStreams_onHandleFault() throws Exception {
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

        verify(stream).close();

        // Also test plain collection of attachments.
        InputStream plainStream = mock(InputStream.class);
        AttachmentDataSource plainDs = mock(AttachmentDataSource.class);
        when(plainDs.isCached()).thenReturn(true);
        when(plainDs.getInputStream()).thenReturn(plainStream);
        Message plainMsg = new MessageImpl();
        plainMsg.setAttachments(List.<Attachment>of(new AttachmentImpl("cid:part2", new DataHandler(plainDs))));

        interceptor.handleFault(plainMsg);
        verify(plainStream).close();
    }

    @Test
    @DisplayName("should initialize dedicated CXF spill directory and refuse symbolic link")
    void shouldInitializeSpillDirectoryAndRefuseSymlink_whenResolved(@TempDir Path tempDir) throws Exception {
        File defaultDir = SoapAttachmentSpillDirectory.resolveOrCreate();
        assertThat(defaultDir).isDirectory();
        assertThat(defaultDir.getName()).isEqualTo(SoapAttachmentSpillDirectory.SUBDIRECTORY_NAME);

        File dir = SoapAttachmentSpillDirectory.resolveOrCreate(tempDir);
        assertThat(dir).isDirectory();
        assertThat(dir.getName()).isEqualTo(SoapAttachmentSpillDirectory.SUBDIRECTORY_NAME);

        // Idempotent second resolution.
        assertThat(SoapAttachmentSpillDirectory.resolveOrCreate(tempDir)).isEqualTo(dir);

        // Symbolic link target must be rejected.
        Path symlinkBase = Files.createDirectories(tempDir.resolve("symlink-test"));
        Path realTarget = Files.createDirectories(tempDir.resolve("outside"));
        Files.createSymbolicLink(symlinkBase.resolve(SoapAttachmentSpillDirectory.SUBDIRECTORY_NAME), realTarget);
        assertThatThrownBy(() -> SoapAttachmentSpillDirectory.resolveOrCreate(symlinkBase))
                .isInstanceOf(java.io.UncheckedIOException.class);
    }

    private static Message inboundMessage(String contentType, String contentEncoding, InputStream body) {
        Message message = new MessageImpl();
        message.put(Message.CONTENT_TYPE, contentType);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ws/LoginService");
        request.setContentType(contentType);
        if (contentEncoding != null) {
            request.addHeader("Content-Encoding", contentEncoding);
            message.put(Message.PROTOCOL_HEADERS, Map.of("Content-Encoding", List.of(contentEncoding)));
        }
        message.put(AbstractHTTPDestination.HTTP_REQUEST, request);
        if (body != null) {
            message.setContent(InputStream.class, body);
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
