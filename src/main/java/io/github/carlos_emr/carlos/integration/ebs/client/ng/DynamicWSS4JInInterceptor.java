/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.apache.cxf.attachment.AttachmentDeserializer;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.io.CacheSizeExceededException;
import org.apache.cxf.io.CachedOutputStream;
import org.apache.cxf.message.Message;
import org.apache.cxf.phase.AbstractPhaseInterceptor;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.staxutils.StaxUtils;
import org.apache.cxf.ws.security.wss4j.WSS4JInInterceptor;
import org.apache.logging.log4j.Logger;
import org.apache.wss4j.common.ConfigurationConstants;
import org.apache.wss4j.common.WSS4JConstants;
import org.apache.wss4j.common.ext.AttachmentRequestCallback;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.wss4j.dom.handler.RequestData;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import java.io.ByteArrayInputStream;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * CXF interceptor that configures the inbound WSS4J action list from the content of the
 * MCEDT response being received.
 *
 * <p>WSS4J's inbound handler rejects a message whose processed security results do not match
 * the configured {@code ACTION} list one-for-one. An MCEDT download response carries one
 * {@code xenc:EncryptedKey} in the {@code wsse:Security} header for the SOAP body plus one per
 * encrypted attachment, so a download of N files needs N + 1 {@code Encrypt} actions. The
 * previous implementation only ever configured one or two, which broke multi-file EDT, RA and
 * report downloads (issue #3868).</p>
 *
 * <p>The count is a prediction of the {@code Encrypt} results WSS4J will produce, not a raw
 * element count: WSS4J's engine dispatches only the <em>direct</em> children of
 * {@code wsse:Security}, and {@code WSHandler.checkReceiverResultsAnyOrder} skips an
 * {@code Encrypt} result that decrypted nothing. {@link #scanEnvelope} documents the exact
 * rule; for the MCEDT shape (one {@code EncryptedKey} per resource, each with a
 * {@code ReferenceList}, and the attachments' {@code EncryptedData} in the header referenced by
 * those keys) it reduces to one action per {@code EncryptedKey}.</p>
 *
 * <p>The resulting action list is:</p>
 * <ul>
 *   <li>0 {@code EncryptedKey} and no {@code EncryptedData}: {@code Timestamp Signature}</li>
 *   <li>0 {@code EncryptedKey} but {@code EncryptedData} present: one {@code Encrypt}
 *       (legacy fallback, logged as a warning)</li>
 *   <li>N predicted {@code Encrypt} results (1 &lt;= N &lt;= {@link #MAX_ENCRYPTED_KEYS}):
 *       N {@code Encrypt} actions</li>
 *   <li>more than {@link #MAX_ENCRYPTED_KEYS}, or a malformed envelope or root part: the
 *       message is rejected with a {@link Fault} before WSS4J is configured (attachment parts
 *       after the root are left to CXF and WSS4J to validate)</li>
 * </ul>
 *
 * <h2>Why a raw-bytes StAX scan in the RECEIVE phase</h2>
 *
 * <p>The WSS4J interceptor has to be configured before it runs in {@code PRE_PROTOCOL}, so this
 * interceptor runs in {@link Phase#RECEIVE}. At that point no SAAJ/DOM view of the envelope
 * exists yet; the only content is the raw HTTP entity stream. For MTOM responses (all MCEDT
 * downloads) that stream is a {@code multipart/related} MIME package, not an XML document; this
 * is the likely reason upstream Open-O's attempt to DOM/XPath-parse the whole buffered stream
 * (fdfdd04dc2) was reverted to substring counting (eddce81dd7): a DOM parse fails on the MIME
 * framing and binary attachment parts that precede and follow the envelope. CARLOS instead
 * locates the SOAP envelope itself (the whole entity for plain SOAP, or the first body part of a
 * multipart package, which is the part CXF treats as the root, delimited by complete RFC 2046
 * delimiter lines) and runs a streaming, namespace-aware StAX scan over just
 * those bytes, via CXF's hardened {@link StaxUtils} reader (external entities off, CXF depth and
 * size limits), rejecting any DOCTYPE outright. Binary attachment parts are never parsed, the
 * scan aborts as soon as the {@code EncryptedKey} bound is exceeded, and anything other than the
 * XML epilog after the envelope is rejected. Unlike substring matching it is
 * not fooled by comments, CDATA, closing tags, or a different namespace prefix.</p>
 *
 * <h2>Bounded scan, disk-backed replay</h2>
 *
 * <p>Because this runs before CXF's attachment handling, the stream it sees is the whole HTTP
 * entity, attachments included, and a multi-file download can be large. The entity is therefore
 * copied into a CXF {@link CachedOutputStream}, which keeps small messages in memory and spills
 * larger ones to a temporary file, and downstream interceptors receive a replay stream over that
 * cache. The cache honours the same spill settings CXF's attachment handling uses for this
 * message: {@code attachment-directory} and {@code attachment-memory-threshold}, looked up as
 * contextual properties (message, exchange, endpoint, then bus); when they are not set, CXF's
 * {@code CachedOutputStream} threshold and temp-directory defaults apply. The per-attachment
 * {@code attachment-max-size} limit is deliberately not applied: this cache holds the whole
 * entity (every attachment together), so applying it here would cap the total size of a
 * multi-file download. CXF's {@code AttachmentDeserializer} still enforces it per attachment
 * downstream. The cache as a whole is instead bounded by an aggregate cap on the entity,
 * {@value #RESPONSE_MAX_SIZE} (default {@link #DEFAULT_MAX_RESPONSE_BYTES}, 1 GiB), read the same
 * way, so a runaway or hostile response cannot fill the spill directory (or the heap, with a high
 * threshold) before CXF and WSS4J get to reject it; the copy stops at the first chunk that would
 * cross the cap, and the partial cache is deleted. Individual socket reads use the
 * HTTP conduit receive timeout {@link EdtClientBuilder} configures for this client. This is a
 * socket idle-read timeout, not a deadline for a continuously progressing response. Only a bounded
 * prefix of at
 * most {@link #DEFAULT_MAX_SCAN_BYTES} bytes is read into memory for the scan: it must contain
 * the whole plain SOAP envelope, or the MIME preamble, the root part and the delimiter that ends
 * it. Otherwise the message is rejected. Attachment bytes beyond the prefix are never held in
 * the heap by this class. The replay is handed to the message only after the WSS4J interceptor
 * has been configured and added to the chain; if anything before that fails (the copy, the scan,
 * loading the WSS4J configuration, or adding the interceptor), the replay is closed at once, so
 * any spilled temporary file is deleted rather than left for CXF's
 * {@code CachedOutputStreamCleaner}. After hand-off, {@link AttachmentCleanupInterceptor}
 * closes the replay on success; {@link #handleFault(Message)} closes it on downstream failure.</p>
 *
 * <p>Message content is never logged or placed in fault messages: MCEDT payloads can contain
 * claims and patient data.</p>
 *
 * @since 2025-08-13
 */
public class DynamicWSS4JInInterceptor extends AbstractPhaseInterceptor<Message> {
    private static final String REPLAY_STREAM = DynamicWSS4JInInterceptor.class.getName() + ".replay";
    private static final String ATTACHMENT_STREAMS = DynamicWSS4JInInterceptor.class.getName() + ".attachmentStreams";

    /**
     * Upper bound, applied separately, on the direct {@code EncryptedKey}, {@code EncryptedData}
     * and {@code ReferenceList} children of the Security header, and on the predicted
     * {@code Encrypt} results (see {@link #scanEnvelope}) in one response.
     *
     * <p>Each direct key costs WSS4J one RSA key-unwrap whether or not it decrypts anything
     * (so a key-transport-only key that predicts no result still counts against the bound),
     * while the other bounds limit token metadata and receiver actions. MCEDT limits a download
     * request to a handful of resources (one key
     * for the body plus one per attachment), so 20 leaves ample headroom while preventing a
     * hostile or corrupted response from forcing unbounded action-list construction and
     * decryption work. Exceeding it rejects the message rather than silently capping, because a
     * capped action list would fail WSS4J's action/result matching anyway.</p>
     */
    static final int MAX_ENCRYPTED_KEYS = 20;

    /**
     * Default upper bound, in bytes, on the prefix of the entity that is read into memory and
     * scanned: the whole plain SOAP envelope, or the MIME preamble plus the complete root part
     * and its closing delimiter. MCEDT envelopes are a few kilobytes (the payload travels in
     * attachments), so 16 MiB is generous while keeping the per-message heap cost bounded.
     */
    static final int DEFAULT_MAX_SCAN_BYTES = 16 * 1024 * 1024;

    /**
     * Contextual property (message, exchange, endpoint, then bus, like CXF's
     * {@code attachment-*} settings) that overrides {@link #DEFAULT_MAX_RESPONSE_BYTES}: the
     * maximum size, in bytes, of the whole response entity accepted into the replay cache. The
     * value is a {@link Number} or a numeric {@link String} and must be positive.
     */
    static final String RESPONSE_MAX_SIZE = "carlos.mcedt.response-max-size";

    /**
     * Default aggregate cap, in bytes, on the whole response entity (envelope plus every
     * attachment) copied into the replay cache: 1 GiB.
     *
     * <p>This is defence in depth, not a functional limit. CXF's per-attachment
     * {@code attachment-max-size} cannot be applied to this cache without capping the total size
     * of a legitimate multi-file download, so without an aggregate cap nothing would stop a
     * runaway gateway response from filling the spill directory before CXF or WSS4J could reject
     * it. MCEDT downloads are claims error files, remittance advice and reports, with a small
     * number of resources per request (see {@link #MAX_ENCRYPTED_KEYS}); even a large RA batch is
     * orders of magnitude below 1 GiB, so the default does not constrain real downloads while
     * still bounding the disk used by one in-flight response. Sites that need a different bound
     * set {@link #RESPONSE_MAX_SIZE}.</p>
     */
    static final long DEFAULT_MAX_RESPONSE_BYTES = 1024L * 1024L * 1024L;

    /** Fault text for an envelope that does not fit the scan limit; carries no message content. */
    private static final String SCAN_LIMIT_MESSAGE =
            "MCEDT response SOAP envelope is not complete within the scan size limit";

    private static final String WSSE_NS = WSS4JConstants.WSSE_NS;
    private static final String XENC_NS = WSS4JConstants.ENC_NS;
    private static final String WSU_NS = WSS4JConstants.WSU_NS;
    private static final String SOAP11_NS = "http://schemas.xmlsoap.org/soap/envelope/";
    private static final String SOAP12_NS = "http://www.w3.org/2003/05/soap-envelope";

    private static final byte[] LF = {'\n'};
    /**
     * A MIME boundary is at most 70 characters (RFC 2046 section 5.1.1); allow for the "--"
     * prefix, transport padding and CRLF before declaring the delimiter line malformed.
     */
    private static final int MAX_BOUNDARY_LINE_LENGTH = 100;
    /** RFC 2046 section 5.1.1: a boundary is 1 to 70 characters. */
    private static final int MAX_BOUNDARY_LENGTH = 70;

    private final EdtClientBuilder clientBuilder;
    private final int maxScanBytes;
    /**
     * Test override for the replay cache's in-memory threshold; {@code <= 0} means the message's
     * {@code attachment-memory-threshold}, or CXF's configured default when that is not set.
     */
    private final long cacheThreshold;
    private static final Logger logger = MiscUtils.getLogger();

    /**
     * @param clientBuilder supplies the base inbound WSS4J property map for each message
     */
    public DynamicWSS4JInInterceptor(EdtClientBuilder clientBuilder) {
        this(clientBuilder, DEFAULT_MAX_SCAN_BYTES, 0);
    }

    /**
     * Test seam for the scan limit and the replay cache's in-memory threshold, so the bounds
     * can be exercised without multi-megabyte fixtures.
     *
     * @param clientBuilder supplies the base inbound WSS4J property map for each message
     * @param maxScanBytes maximum prefix, in bytes, read into memory and scanned; must be positive
     * @param cacheThreshold bytes kept in memory before the replay cache spills to a temporary
     *                       file, overriding {@code attachment-memory-threshold}; {@code <= 0}
     *                       uses that property, or CXF's configured default when it is not set
     */
    DynamicWSS4JInInterceptor(EdtClientBuilder clientBuilder, int maxScanBytes, long cacheThreshold) {
        super(Phase.RECEIVE);
        if (maxScanBytes <= 0) {
            throw new IllegalArgumentException("maxScanBytes must be positive");
        }
        this.clientBuilder = clientBuilder;
        this.maxScanBytes = maxScanBytes;
        this.cacheThreshold = cacheThreshold;
    }

    /**
     * Inspects the incoming message, builds the WSS4J action list and adds a configured
     * {@link WSS4JInInterceptor} to the chain.
     *
     * @param message the incoming CXF message
     * @throws Fault if the content cannot be read, is malformed, exceeds
     *               {@link #MAX_ENCRYPTED_KEYS}, or its envelope does not fit the scan limit
     *               ({@link #DEFAULT_MAX_SCAN_BYTES}), or the whole entity exceeds the response
     *               size cap ({@link #RESPONSE_MAX_SIZE}); failing here is deliberate so a
     *               misdetected message never reaches WSS4J with a wrong action list
     */
    @Override
    public void handleMessage(Message message) {
        Detection detection = null;
        try {
            // Fail fast: a guessed action list would only surface later as an opaque
            // WSS4J "actions mismatch" or decryption error.
            detection = detectEncryption(message);

            Map<String, Object> wssProps = clientBuilder.newWSSInInterceptorConfiguration();
            wssProps.put(ConfigurationConstants.ACTION, buildAction(detection.result()));

            message.getInterceptorChain().add(new AttachmentTrackingInterceptor(wssProps));
            // Retain ownership separately: MIME/WSS4J may replace the message stream
            // without closing the original replay on either success or a security fault.
            if (detection.replay() != null) {
                message.put(REPLAY_STREAM, detection.replay());
                message.setContent(InputStream.class, detection.replay());
            }
        } catch (IOException | XMLStreamException | RuntimeException e) {
            // The exchange faults, so nothing downstream will read the replay. Close it now
            // (for a spilled cache this deletes the temp file) instead of leaving it to the
            // delayed cleaner; this covers keystore/configuration and chain failures too.
            if (detection != null) {
                closeQuietly(detection.replay(), e);
            }
            throw e instanceof Fault fault ? fault : new Fault(e);
        }
    }

    /** Releases the cached entity when a later interceptor rejects the response. */
    @Override
    public void handleFault(Message message) {
        AttachmentCleanupInterceptor.cleanup(message);
    }

    /** Releases the original replay even when downstream processing replaced the content stream. */
    static void closeReplay(Message message) {
        Object replay = message.remove(REPLAY_STREAM);
        if (replay instanceof InputStream stream) {
            closeSource(stream);
        }
    }

    /** Releases WSS4J's readers over the response's CXF attachment caches. */
    static void closeAttachmentStreams(Message message) {
        if (message.getExchange() != null
                && message.getExchange().remove(ATTACHMENT_STREAMS) instanceof AttachmentStreams streams) {
            streams.inputs.reversed().forEach(DynamicWSS4JInInterceptor::closeSource);
        }
    }

    private static final class AttachmentStreams {
        private final List<InputStream> inputs = new ArrayList<>();

        private void add(InputStream input) {
            if (input != null && inputs.stream().noneMatch(existing -> existing == input)) {
                inputs.add(input);
            }
        }
    }

    private static final class AttachmentTrackingInterceptor extends WSS4JInInterceptor {
        private AttachmentTrackingInterceptor(Map<String, Object> properties) {
            super(properties);
            // Keep CXF's interceptor ID for phase ordering.
            setId(WSS4JInInterceptor.class.getName());
        }

        @Override
        protected void computeAction(SoapMessage message, RequestData data) throws WSSecurityException {
            super.computeAction(message, data);
            var delegate = data.getAttachmentCallbackHandler();
            data.setAttachmentCallbackHandler(callbacks -> {
                try {
                    delegate.handle(callbacks);
                } finally {
                    // CXF can remove a part once it hands its reader to WSS4J.
                    for (var callback : callbacks) {
                        if (callback instanceof AttachmentRequestCallback request && request.getAttachments() != null) {
                            AttachmentStreams streams = (AttachmentStreams) message.getExchange().computeIfAbsent(
                                    ATTACHMENT_STREAMS, key -> new AttachmentStreams());
                            request.getAttachments().forEach(attachment -> streams.add(attachment.getSourceStream()));
                        }
                    }
                }
            });
        }
    }

    /**
     * Scan result plus the replay of the entity that is still owned by this interceptor.
     *
     * @param result the encryption detection result
     * @param replay stream over the cached entity, or {@code null} when the message had no stream
     */
    private record Detection(EncryptionDetectionResult result, InputStream replay) {
    }

    private static String buildAction(EncryptionDetectionResult detection) {
        StringBuilder action = new StringBuilder()
                .append(ConfigurationConstants.TIMESTAMP).append(' ')
                .append(ConfigurationConstants.SIGNATURE);

        int encryptionCount = detection.encryptCount;
        if (encryptionCount == 0 && detection.hasEncryptedData) {
            // Preserves the pre-#3868 behaviour of one Encrypt action whenever EncryptedData was
            // present. Not expected from MCEDT, so surface it for diagnosis.
            logger.warn("MCEDT response contains EncryptedData but no EncryptedKey in the "
                    + "Security header; defaulting to a single Encrypt action.");
            encryptionCount = 1;
        }
        for (int i = 0; i < encryptionCount; i++) {
            action.append(' ').append(ConfigurationConstants.ENCRYPTION);
        }
        return action.toString();
    }

    /** Result of scanning the SOAP envelope. */
    static final class EncryptionDetectionResult {
        /** Whether any {@code xenc:EncryptedData} element appears in the envelope. */
        boolean hasEncryptedData;
        /**
         * Predicted number of WSS4J {@code Encrypt} results from the {@code wsse:Security}
         * headers; see {@link #scanEnvelope} for the rule.
         */
        int encryptCount;
    }

    /**
     * Caches the message stream and scans a bounded prefix for the SOAP envelope. On success the
     * replay of the whole entity is returned to the caller, which owns it until it is handed to
     * the message; on any failure here the replay (and any spilled temp file) is released before
     * the exception propagates.
     *
     * <p>A missing or empty stream is treated as "no encryption" (unchanged legacy behaviour);
     * CXF reports the empty response itself.</p>
     */
    private Detection detectEncryption(Message message)
            throws IOException, XMLStreamException {
        InputStream is = message.getContent(InputStream.class);
        if (is == null) {
            logger.warn("No InputStream found in message when detecting encryption.");
            return new Detection(new EncryptionDetectionResult(), null);
        }

        CachedOutputStream cache = new CachedOutputStream();
        byte[] prefix;
        boolean truncated;
        InputStream replay = null;
        try {
            long maxResponseBytes = applyCacheSettings(message, cache);
            try {
                // CachedOutputStream checks the cap before writing each chunk, so no byte beyond
                // it is buffered or spilled.
                is.transferTo(cache);
            } catch (CacheSizeExceededException e) {
                // The catch below closes the source, so the rest of the oversized entity is not read.
                throw new IOException("MCEDT response exceeds the " + RESPONSE_MAX_SIZE
                        + " limit of " + maxResponseBytes + " bytes", e);
            }
            // The source is fully consumed and only the replay goes downstream (handleMessage
            // replaces the message's InputStream content with it), so release the HTTP entity now.
            closeSource(is);
            cache.flush();
            long size = cache.size();
            truncated = size > maxScanBytes;
            // A second, independent reader over the cache: the replay handed downstream must
            // start at byte 0 regardless of how far the scan reads.
            try (InputStream scanCopy = cache.getInputStream()) {
                prefix = scanCopy.readNBytes((int) Math.min(size, maxScanBytes));
            }
            replay = cache.getInputStream();
            // Closing the cache ends writing; a spilled temp file survives until the replay
            // stream (still registered with the cache) is closed, and is then deleted.
            cache.close();
        } catch (IOException | RuntimeException e) {
            // Nothing has been handed downstream yet, so release the source, the replay and the
            // cache (deleting any temp file) here rather than leaving them to CXF's cleaners.
            // Closing an already-closed source is a no-op for InputStream implementations.
            closeQuietly(is, e);
            closeQuietly(replay, e);
            closeQuietly(cache, e);
            throw e;
        }
        EncryptionDetectionResult result;
        try {
            result = detectInPrefix(prefix, truncated, (String) message.get(Message.CONTENT_TYPE));
        } catch (IOException | XMLStreamException | RuntimeException e) {
            // A detection failure faults the exchange, so nothing downstream will read the
            // replay. Close it now: for a spilled cache this is what deletes the temp file.
            closeQuietly(replay, e);
            throw e;
        }
        return new Detection(result, replay);
    }

    /**
     * Applies CXF's attachment spill settings for this message to the replay cache, so a large
     * MCEDT download spills to the configured directory at the configured threshold exactly as
     * CXF's own attachment caching would. Mirrors the directory and threshold handling of CXF's
     * {@code AttachmentUtil.setStreamedAttachmentProperties}; {@code attachment-max-size} is
     * intentionally skipped (see the class Javadoc); the aggregate {@link #RESPONSE_MAX_SIZE}
     * cap is applied instead. The package-private test threshold, when set, takes precedence.
     *
     * @return the aggregate response cap applied to the cache, in bytes
     * @throws IOException if a configured value has the wrong type, is not a number, is a
     *                     non-positive response cap, or names a directory that is not absolute,
     *                     existing and writable; the text is fixed and carries no message content
     */
    private long applyCacheSettings(Message message, CachedOutputStream cache) throws IOException {
        Object directory = message.getContextualProperty(AttachmentDeserializer.ATTACHMENT_DIRECTORY);
        if (directory != null) {
            cache.setOutputDir(spillDirectory(directory));
        }

        Object threshold = message.getContextualProperty(AttachmentDeserializer.ATTACHMENT_MEMORY_THRESHOLD);
        if (threshold instanceof Number number) {
            cache.setThreshold(number.longValue());
        } else if (threshold instanceof String text) {
            try {
                cache.setThreshold(Long.parseLong(text.trim()));
            } catch (NumberFormatException e) {
                throw new IOException("attachment-memory-threshold is not a number", e);
            }
        } else if (threshold != null) {
            throw new IOException("attachment-memory-threshold must be a Number or a String");
        }

        if (cacheThreshold > 0) {
            cache.setThreshold(cacheThreshold);
        }

        long maxResponseBytes = responseMaxSize(message.getContextualProperty(RESPONSE_MAX_SIZE));
        // Replaces any JVM-wide CachedOutputStream default: this cap is sized for MCEDT batches.
        cache.setMaxSize(maxResponseBytes);
        return maxResponseBytes;
    }

    /** Parses {@link #RESPONSE_MAX_SIZE}; unset means {@link #DEFAULT_MAX_RESPONSE_BYTES}. */
    private static long responseMaxSize(Object configured) throws IOException {
        long value;
        if (configured == null) {
            return DEFAULT_MAX_RESPONSE_BYTES;
        } else if (configured instanceof Number number) {
            value = number.longValue();
        } else if (configured instanceof String text) {
            try {
                value = Long.parseLong(text.trim());
            } catch (NumberFormatException e) {
                throw new IOException(RESPONSE_MAX_SIZE + " is not a number", e);
            }
        } else {
            throw new IOException(RESPONSE_MAX_SIZE + " must be a Number or a String");
        }
        if (value <= 0) {
            throw new IOException(RESPONSE_MAX_SIZE + " must be positive");
        }
        return value;
    }

    /**
     * Validates the configured {@code attachment-directory}. The value is operator configuration
     * (CXF bus, endpoint or message properties set in code or Spring config), never derived from
     * the response, but it decides where cached MCEDT responses (claims and report payloads) are
     * written, so it must be an absolute, existing, writable directory. A misconfigured value rejects the message
     * rather than silently spilling to a different location than the operator intended.
     */
    // Operator-configured CXF property, never request-derived; the path is normalised and must be
    // an absolute, existing, writable directory before it is used.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN",
            justification = "attachment-directory is an operator-configured CXF property, never request-derived; "
                    + "it is normalised and must be an absolute, existing, writable directory")
    private static File spillDirectory(Object configured) throws IOException {
        Path dir;
        try {
            if (configured instanceof File file) {
                dir = file.toPath();
            } else if (configured instanceof String text) {
                dir = Path.of(text.trim());
            } else {
                throw new IOException("attachment-directory must be a File or a String");
            }
        } catch (InvalidPathException e) {
            throw new IOException("attachment-directory is not a valid path", e);
        }
        dir = dir.normalize();
        if (!dir.isAbsolute() || !Files.isDirectory(dir) || !Files.isWritable(dir)) {
            throw new IOException("attachment-directory must be an absolute, existing, writable directory");
        }
        return dir.toFile();
    }

    /**
     * Scans the cached prefix: an empty (whitespace-only) entity means "no encryption",
     * otherwise the envelope is located and its Security header counted.
     */
    private static EncryptionDetectionResult detectInPrefix(byte[] prefix, boolean truncated,
                                                            String contentType)
            throws IOException, XMLStreamException {
        int start = skipWhitespace(prefix, 0);
        if (start == prefix.length) {
            if (truncated) {
                throw new IOException(SCAN_LIMIT_MESSAGE);
            }
            return new EncryptionDetectionResult();
        }

        EncryptionDetectionResult result = scanEnvelope(
                locateEnvelope(prefix, start, contentType, truncated));
        logger.debug("Encryption detection result: hasEncryptedData={}, encryptCount={}",
                result.hasEncryptedData, result.encryptCount);
        return result;
    }

    /**
     * Closes the fully read HTTP entity stream after a successful copy. A close failure here
     * cannot affect the replay, which already holds every byte, so it is logged (without content)
     * rather than faulting a valid download.
     */
    private static void closeSource(InputStream source) {
        try {
            source.close();
        } catch (IOException | RuntimeException e) {
            logger.debug("Ignoring failure to close an MCEDT response stream: {}",
                    e.getClass().getName());
        }
    }

    private static void closeQuietly(Closeable closeable, Exception primary) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (IOException | RuntimeException suppressed) {
            primary.addSuppressed(suppressed);
        }
    }

    /**
     * Returns the bytes of the XML envelope: the whole entity for plain SOAP, or the SOAP root
     * part of an MTOM/SwA {@code multipart/related} package.
     *
     * <p>Plain-vs-MIME is decided from the Content-Type when one is present, not by sniffing the
     * first byte, so a MIME preamble beginning with {@code <} or {@code -} cannot flip the
     * decision. For multipart content the boundary comes from the Content-Type. The root is
     * always the first body part, because that is the part CXF's {@code AttachmentDeserializer}
     * processes as the envelope; CXF 4.1.x ignores the {@code start} parameter, so it is ignored
     * here too rather than validated against the first part's {@code Content-ID} (a gateway that
     * labels its root part differently must not fail here when CXF would accept it). Only when no
     * Content-Type is available is the boundary sniffed from a leading delimiter line.</p>
     *
     * <p>Only the preamble, the root part's headers and the delimiter that ends the root part
     * are validated. Later (attachment) parts are not walked: their framing is validated by CXF
     * and their content by WSS4J, so a truncated attachment fails there, not here.</p>
     *
     * <p>If a multipart Content-Type is declared but the entity contains no delimiter line for
     * its boundary and is itself an XML document, it is treated as an already-extracted root
     * part. CXF's {@code AttachmentInInterceptor} (binding interceptor, ordered after this
     * endpoint interceptor in RECEIVE) does that replacement; the fallback keeps detection
     * correct if the ordering ever changes, and cannot be triggered by a genuine MIME package
     * because such a package always has a delimiter line.</p>
     *
     * <p>When {@code truncated} is set, {@code content} is only a prefix of the entity. The
     * envelope must then be complete within it (the root part followed by its delimiter line);
     * a plain envelope, or a root part whose end is not found, is rejected as exceeding the scan
     * limit rather than being scanned partially.</p>
     *
     * @param content the scanned prefix of the entity (the whole entity unless {@code truncated})
     * @param start index of the first non-whitespace byte
     * @param contentType the message Content-Type, may be {@code null}
     * @param truncated whether the entity continues beyond {@code content}
     * @throws IOException if the content is neither XML nor a MIME package whose first part is a
     *                     delimited root part, or the envelope does not fit within a truncated
     *                     prefix
     */
    static ByteArrayInputStream locateEnvelope(byte[] content, int start, String contentType,
                                               boolean truncated) throws IOException {
        boolean xmlStart = content[start] == '<' || startsWithUtf8Bom(content, start);
        boolean hasContentType = contentType != null && !contentType.isBlank();
        boolean multipart = hasContentType ? isMultipart(contentType) : !xmlStart;

        if (!multipart) {
            if (!xmlStart) {
                throw new IOException("MCEDT response is not an XML SOAP envelope");
            }
            if (truncated) {
                throw new IOException(SCAN_LIMIT_MESSAGE);
            }
            return new ByteArrayInputStream(content, start, content.length - start);
        }

        byte[] dashBoundary;
        if (hasContentType) {
            Map<String, String> params = parseContentTypeParameters(contentType);
            String boundary = params.get("boundary");
            if (boundary == null || boundary.isEmpty() || boundary.length() > MAX_BOUNDARY_LENGTH) {
                throw new IOException("MCEDT response multipart Content-Type has no valid boundary");
            }
            dashBoundary = ("--" + boundary).getBytes(StandardCharsets.ISO_8859_1);
        } else {
            dashBoundary = sniffDashBoundary(content, start);
        }

        Delimiter delimiter = findDelimiter(content, dashBoundary, 0);
        if (delimiter == null) {
            if (truncated) {
                // The first delimiter (or, for the already-extracted-root fallback, the end of
                // the XML document) may lie beyond the prefix.
                throw new IOException(SCAN_LIMIT_MESSAGE);
            }
            if (hasContentType && xmlStart) {
                return new ByteArrayInputStream(content, start, content.length - start);
            }
            throw new IOException("MCEDT response has no MIME delimiter for its boundary");
        }
        if (delimiter.close) {
            throw new IOException("MCEDT response MIME package has no body parts");
        }

        // The root is always the FIRST body part: CXF's AttachmentDeserializer (4.1.x) ignores
        // the start parameter and hands the first part to the SOAP/WSS4J chain, so counting keys
        // in any other part would build an action list for an envelope WSS4J never sees. The
        // start parameter is not validated either: CXF does not, and this interceptor must not
        // reject what CXF accepts.
        int bodyStart = readPartHeaders(content, delimiter.next, truncated);
        Delimiter end = findDelimiter(content, dashBoundary, bodyStart);
        if (end == null) {
            throw new IOException(truncated ? SCAN_LIMIT_MESSAGE
                    : "MCEDT response MIME part is not terminated by a delimiter");
        }
        // Parts after the root are deliberately not walked: this interceptor only needs the
        // envelope. Attachment framing (truncation, missing close delimiter) is enforced by CXF's
        // AttachmentDeserializer and the attachment bytes by WSS4J decryption/signature checks.
        // The line break before a delimiter belongs to the delimiter (RFC 2046 5.1.1).
        int bodyEnd = end.lineStart - 1;
        if (bodyEnd > bodyStart && content[bodyEnd - 1] == '\r') {
            bodyEnd--;
        }
        bodyEnd = Math.max(bodyEnd, bodyStart);
        return new ByteArrayInputStream(content, bodyStart, bodyEnd - bodyStart);
    }

    /** A matched delimiter line: where it starts, where the next line starts, and whether it closes. */
    private record Delimiter(int lineStart, int next, boolean close) { }

    /**
     * Finds the first complete RFC 2046 delimiter line at or after {@code from}: at the start of
     * a line, {@code --boundary}, an optional {@code --} (close delimiter), optional transport
     * padding (SP/HT), then CRLF or LF, or end of stream for a close delimiter. A line that
     * merely begins with {@code --boundary} (for example {@code --boundary-not-a-delimiter}) is
     * not a delimiter.
     */
    private static Delimiter findDelimiter(byte[] content, byte[] dashBoundary, int from) {
        int i = from;
        while ((i = indexOf(content, dashBoundary, i, content.length)) >= 0) {
            if (i == 0 || content[i - 1] == '\n') {
                Delimiter d = matchDelimiterLine(content, i, dashBoundary.length);
                if (d != null) {
                    return d;
                }
            }
            i++;
        }
        return null;
    }

    private static Delimiter matchDelimiterLine(byte[] content, int lineStart, int dashBoundaryLength) {
        int j = lineStart + dashBoundaryLength;
        boolean close = false;
        if (j + 1 < content.length && content[j] == '-' && content[j + 1] == '-') {
            close = true;
            j += 2;
        }
        while (j < content.length && (content[j] == ' ' || content[j] == '\t')) {
            j++;
        }
        if (j == content.length) {
            return close ? new Delimiter(lineStart, j, true) : null;
        }
        if (content[j] == '\n') {
            return new Delimiter(lineStart, j + 1, close);
        }
        if (content[j] == '\r' && j + 1 < content.length && content[j + 1] == '\n') {
            return new Delimiter(lineStart, j + 2, close);
        }
        return null;
    }

    /**
     * Skips a body part's header block (up to and including the first empty line) and returns
     * the index at which the part body begins. Header values are not interpreted: nothing this
     * class decides depends on them.
     */
    private static int readPartHeaders(byte[] content, int from, boolean truncated)
            throws IOException {
        int lineStart = from;
        while (true) {
            int lf = indexOf(content, LF, lineStart, content.length);
            if (lf < 0) {
                throw new IOException(truncated ? SCAN_LIMIT_MESSAGE
                        : "MCEDT response MIME part has no header terminator");
            }
            int lineEnd = lf > lineStart && content[lf - 1] == '\r' ? lf - 1 : lf;
            if (lineEnd == lineStart) {
                return lf + 1;
            }
            lineStart = lf + 1;
        }
    }

    /** Derives {@code --boundary} from a leading delimiter line when no Content-Type is known. */
    private static byte[] sniffDashBoundary(byte[] content, int start) throws IOException {
        if (start + 1 >= content.length || content[start] != '-' || content[start + 1] != '-') {
            throw new IOException("MCEDT response is neither XML nor a MIME multipart package");
        }
        int lineEnd = indexOf(content, LF, start, start + MAX_BOUNDARY_LINE_LENGTH);
        if (lineEnd < 0) {
            throw new IOException("MCEDT response has a malformed MIME boundary line");
        }
        // Strip CR and any transport padding (spaces/tabs) permitted after the delimiter.
        int boundaryEnd = lineEnd;
        while (boundaryEnd > start + 2 && (content[boundaryEnd - 1] == '\r'
                || content[boundaryEnd - 1] == ' ' || content[boundaryEnd - 1] == '\t')) {
            boundaryEnd--;
        }
        if (boundaryEnd == start + 2 || boundaryEnd - start - 2 > MAX_BOUNDARY_LENGTH) {
            throw new IOException("MCEDT response has an invalid MIME boundary");
        }
        return Arrays.copyOfRange(content, start, boundaryEnd);
    }

    private static boolean isMultipart(String contentType) {
        int semi = contentType.indexOf(';');
        String mediaType = (semi < 0 ? contentType : contentType.substring(0, semi)).trim();
        return asciiLowerCase(mediaType).startsWith("multipart/");
    }

    /**
     * Parses Content-Type parameters (RFC 2045 5.1): {@code ;}-separated {@code name=value}
     * pairs where the value is a token or a quoted-string with backslash escapes. Names are
     * folded to ASCII lower case. Quoted {@code ;} and {@code =} do not split parameters; a
     * parameter without {@code =} is skipped, and the first occurrence of a name wins.
     *
     * @throws IOException if a quoted-string has no closing quote (for example
     *                     {@code boundary="b1}), rather than accepting a truncated value
     */
    static Map<String, String> parseContentTypeParameters(String contentType) throws IOException {
        Map<String, String> params = new HashMap<>();
        int n = contentType.length();
        int i = contentType.indexOf(';');
        if (i < 0) {
            return params;
        }
        while (i < n) {
            while (i < n && (contentType.charAt(i) == ';' || Character.isWhitespace(contentType.charAt(i)))) {
                i++;
            }
            int nameStart = i;
            while (i < n && contentType.charAt(i) != '=' && contentType.charAt(i) != ';') {
                i++;
            }
            String name = asciiLowerCase(contentType.substring(nameStart, i).trim());
            if (i >= n || contentType.charAt(i) != '=') {
                // A parameter without '=' (e.g. "; foo;") is skipped. This still makes
                // progress: i is at the ';' (or n), which the separator loop above consumes.
                continue;
            }
            i++;
            while (i < n && Character.isWhitespace(contentType.charAt(i))) {
                i++;
            }
            StringBuilder value = new StringBuilder();
            if (i < n && contentType.charAt(i) == '"') {
                i++;
                while (i < n && contentType.charAt(i) != '"') {
                    char c = contentType.charAt(i);
                    if (c == '\\' && i + 1 < n) {
                        c = contentType.charAt(++i);
                    }
                    value.append(c);
                    i++;
                }
                if (i >= n) {
                    // Unterminated quoted-string: the header is malformed, so fail fast instead
                    // of using a partial boundary or start value.
                    throw new IOException("MCEDT response Content-Type has an unterminated quoted parameter");
                }
                i++;
                while (i < n && contentType.charAt(i) != ';') {
                    i++;
                }
            } else {
                while (i < n && contentType.charAt(i) != ';') {
                    value.append(contentType.charAt(i));
                    i++;
                }
            }
            if (!name.isEmpty()) {
                params.putIfAbsent(name, value.toString().trim());
            }
        }
        return params;
    }

    /** ASCII-only lower-casing for protocol tokens (locale-independent, no Unicode folding). */
    private static String asciiLowerCase(String s) {
        char[] chars = s.toCharArray();
        for (int i = 0; i < chars.length; i++) {
            if (chars[i] >= 'A' && chars[i] <= 'Z') {
                chars[i] = (char) (chars[i] + ('a' - 'A'));
            }
        }
        return new String(chars);
    }

    /**
     * Streams the envelope and predicts the nonempty {@code Encrypt} results produced by
     * WSS4J's direct Security children. Their document order matters: keys and reference lists
     * can remove a later EncryptedData, while a directly processed EncryptedData records its Id
     * so later reference lists skip it. Empty results do not require an Encrypt action.
     *
     * <p>Only direct DataReference children of the relevant ReferenceList participate, just as
     * in WSS4J. The envelope is scanned without decrypting or changing the replayed response;
     * WSS4J still validates every token and reference.</p>
     *
     * @throws XMLStreamException if the XML is not well-formed or contains a DTD
     * @throws IOException if the document is not a SOAP envelope, has trailing content, or
     *                     exceeds an encryption-token or prediction bound
     */
    static EncryptionDetectionResult scanEnvelope(InputStream xml)
            throws XMLStreamException, IOException {
        EncryptionDetectionResult result = new EncryptionDetectionResult();
        XMLStreamReader reader = StaxUtils.createXMLStreamReader(xml);
        try {
            int depth = 0;
            int securityDepth = -1;
            boolean inHeader = false;
            EncryptionHeader header = new EncryptionHeader();
            EncryptionToken current = null;
            int referenceListDepth = -1;
            boolean keyReferenceListSeen = false;
            while (reader.hasNext()) {
                int event = reader.next();
                if (event == XMLStreamConstants.DTD) {
                    throw new XMLStreamException("DOCTYPE is not allowed in a SOAP message");
                }
                if (event == XMLStreamConstants.START_ELEMENT) {
                    depth++;
                    String ns = reader.getNamespaceURI();
                    String local = reader.getLocalName();
                    if (depth == 1) {
                        if (!"Envelope".equals(local) || !isSoapNamespace(ns)) {
                            throw new IOException("MCEDT response root element is not a SOAP Envelope");
                        }
                    } else if (depth == 2) {
                        inHeader = "Header".equals(local) && isSoapNamespace(ns);
                    } else if (depth == 3 && inHeader && "Security".equals(local) && WSSE_NS.equals(ns)) {
                        securityDepth = depth;
                    }
                    if (!XENC_NS.equals(ns)) {
                        continue;
                    }
                    if ("EncryptedData".equals(local)) {
                        result.hasEncryptedData = true;
                    }
                    boolean direct = securityDepth > 0 && depth == securityDepth + 1;
                    if (direct) {
                        current = header.add(local, elementId(reader));
                        keyReferenceListSeen = false;
                        referenceListDepth = "ReferenceList".equals(local) ? depth : -1;
                    } else if (current != null) {
                        if ("EncryptedKey".equals(current.kind()) && !keyReferenceListSeen
                                && depth == securityDepth + 2 && "ReferenceList".equals(local)) {
                            // EncryptedKeyProcessor selects the first direct ReferenceList only.
                            keyReferenceListSeen = true;
                            referenceListDepth = depth;
                        } else if (referenceListDepth > 0 && depth == referenceListDepth + 1
                                && "DataReference".equals(local)) {
                            String uri = reader.getAttributeValue(null, "URI");
                            current.references().add(uri != null && uri.startsWith("#") ? uri.substring(1) : uri);
                        }
                    }
                } else if (event == XMLStreamConstants.END_ELEMENT) {
                    if (depth == referenceListDepth) {
                        referenceListDepth = -1;
                    }
                    if (securityDepth > 0 && depth == securityDepth + 1) {
                        current = null;
                    } else if (depth == securityDepth) {
                        result.encryptCount += header.encryptionCount();
                        requireWithinBound(result.encryptCount);
                        header = new EncryptionHeader();
                        securityDepth = -1;
                    }
                    depth--;
                    if (depth == 0) {
                        requireOnlyMiscAfterRoot(reader);
                        return result;
                    }
                }
            }
            throw new XMLStreamException("MCEDT response SOAP Envelope is not closed");
        } finally {
            StaxUtils.close(reader);
        }
    }

    /** One direct encryption token, in WSSecurityEngine's dispatch order. */
    private record EncryptionToken(String kind, String id, List<String> references) { }

    /** Bounded token metadata for one Security header; no ciphertext or decrypted data is kept. */
    private static final class EncryptionHeader {
        private final List<EncryptionToken> tokens = new ArrayList<>();
        private final Map<String, Integer> counts = new HashMap<>();

        private EncryptionToken add(String kind, String id) throws IOException {
            if (!"EncryptedKey".equals(kind) && !"EncryptedData".equals(kind) && !"ReferenceList".equals(kind)) {
                return null;
            }
            // Keep the work bound even when a key or list will produce an empty result.
            requireWithinBound(counts.merge(kind, 1, Integer::sum));
            EncryptionToken token = new EncryptionToken(kind, id, new ArrayList<>());
            tokens.add(token);
            return token;
        }

        private int encryptionCount() {
            Set<String> removedDataIds = new HashSet<>();
            Set<String> resultIds = new HashSet<>();
            int count = 0;
            for (EncryptionToken token : tokens) {
                if ("EncryptedData".equals(token.kind())) {
                    if (token.id() != null && removedDataIds.contains(token.id())) {
                        continue;
                    }
                    count++;
                } else {
                    boolean decrypted = false;
                    for (String reference : token.references()) {
                        // ReferenceListProcessor skips a target with an existing ENCR result.
                        // EncryptedKeyProcessor does not perform that result-Id check.
                        if ("EncryptedKey".equals(token.kind()) || !resultIds.contains(reference)) {
                            decrypted = true;
                            removedDataIds.add(reference);
                        }
                    }
                    if (decrypted) {
                        count++;
                    }
                }
                // WSS4J records a token's own Id, not each target Id, even for an empty result.
                if (token.id() != null && !token.id().isEmpty()) {
                    resultIds.add(token.id());
                }
            }
            return count;
        }
    }

    /** The {@code Id} (or {@code wsu:Id}) of the element the reader is on, or {@code null}. */
    private static String elementId(XMLStreamReader reader) {
        String id = reader.getAttributeValue(null, "Id");
        return id != null ? id : reader.getAttributeValue(WSU_NS, "Id");
    }

    /**
     * Aborts the scan as soon as a bounded quantity (each direct encryption-token type,
     * or the prediction) exceeds {@link #MAX_ENCRYPTED_KEYS}.
     */
    private static void requireWithinBound(int predicted) throws IOException {
        if (predicted > MAX_ENCRYPTED_KEYS) {
            throw new IOException("MCEDT response exceeds the maximum of " + MAX_ENCRYPTED_KEYS
                    + " encryption results (EncryptedKey, ReferenceList and EncryptedData elements)"
                    + " in the Security header");
        }
    }

    /**
     * After the Envelope closes, allows only what XML permits after a root element (whitespace,
     * comments, processing instructions). The input here is already just the envelope bytes
     * (whole entity, or the root MIME part sliced at its delimiter), so anything else is trailing
     * garbage that CXF/WSS4J would choke on later; reject it now with a clear error.
     */
    private static void requireOnlyMiscAfterRoot(XMLStreamReader reader)
            throws XMLStreamException, IOException {
        while (reader.hasNext()) {
            int event = reader.next();
            switch (event) {
                case XMLStreamConstants.SPACE, XMLStreamConstants.CHARACTERS -> {
                    if (!reader.isWhiteSpace()) {
                        throw new IOException("MCEDT response has content after the SOAP Envelope");
                    }
                }
                case XMLStreamConstants.COMMENT, XMLStreamConstants.PROCESSING_INSTRUCTION,
                        XMLStreamConstants.END_DOCUMENT -> {
                    // permitted epilog
                }
                default -> throw new IOException("MCEDT response has content after the SOAP Envelope");
            }
        }
    }

    private static boolean isSoapNamespace(String ns) {
        return SOAP11_NS.equals(ns) || SOAP12_NS.equals(ns);
    }

    private static boolean startsWithUtf8Bom(byte[] content, int start) {
        return start + 2 < content.length && (content[start] & 0xFF) == 0xEF
                && (content[start + 1] & 0xFF) == 0xBB && (content[start + 2] & 0xFF) == 0xBF;
    }

    private static int skipWhitespace(byte[] content, int from) {
        int i = from;
        while (i < content.length && (content[i] == ' ' || content[i] == '\t'
                || content[i] == '\r' || content[i] == '\n')) {
            i++;
        }
        return i;
    }

    /** Naive byte search; needles are at most ~72 bytes. */
    private static int indexOf(byte[] haystack, byte[] needle, int from, int to) {
        int limit = Math.min(to, haystack.length) - needle.length;
        for (int i = from; i <= limit; i++) {
            if (Arrays.equals(haystack, i, i + needle.length, needle, 0, needle.length)) {
                return i;
            }
        }
        return -1;
    }
}
