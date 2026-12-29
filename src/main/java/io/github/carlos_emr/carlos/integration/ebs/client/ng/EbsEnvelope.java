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

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.apache.wss4j.common.WSS4JConstants;
import org.apache.wss4j.dom.WSConstants;
import org.apache.wss4j.dom.engine.WSSecurityEngineResult;
import org.apache.wss4j.dom.handler.WSHandler;

/**
 * Inspect the bounded XML root before parsing MIME attachments. Each encrypted resource can
 * carry its own key, so the expected WSS4J actions depend on the received envelope (#3868).
 */
final class EbsEnvelope extends WSHandler {
    static final int MAX_ENCRYPTED_KEYS = 20;
    static final int DEFAULT_MAX_SCAN_BYTES = 16 * 1024 * 1024;
    static final String RESPONSE_MAX_SIZE = "carlos.mcedt.response-max-size";
    static final long DEFAULT_MAX_RESPONSE_BYTES = 1024L * 1024 * 1024;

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

    record Inspection(int encryptions, InputStream replay) { }
    private record XmlPart(int start, int length) { }

    /** Scan the original bytes before preparing the replay for the SOAP decoder. */
    static Inspection inspect(BufferedInputStream replay, String contentType, int limit)
            throws IOException, XMLStreamException {
        replay.mark(limit + 1);
        byte[] prefix = replay.readNBytes(limit);
        boolean truncated = replay.read() != -1;
        replay.reset();
        int start = skipWhitespace(prefix, 0);
        if (start == prefix.length) throw new IOException(truncated ? SCAN_LIMIT_MESSAGE : "Empty EBS response");
        var xml = locateEnvelope(prefix, start, contentType, truncated);
        var result = scanEnvelope(new ByteArrayInputStream(prefix, xml.start(), xml.length()));
        int encryptions = result.hasEncryptedData ? Math.max(1, result.encryptCount) : result.encryptCount;
        if (!startsWithUtf8Bom(prefix, xml.start())) return new Inspection(encryptions, replay);

        // SAAJ rejects a BOM before the XML declaration. Keep the entire MIME prefix and
        // skip just those three bytes at the start of the XML part.
        replay.skipNBytes(xml.start() + 3L);
        return new Inspection(encryptions, new SequenceInputStream(
                new ByteArrayInputStream(prefix, 0, xml.start()), replay));
    }

    boolean matches(List<WSSecurityEngineResult> results, int encryptions) {
        var actions = new ArrayList<>(List.of(WSConstants.TS, WSConstants.SIGN));
        actions.addAll(java.util.Collections.nCopies(encryptions, WSConstants.ENCR));
        return checkReceiverResultsAnyOrder(results, actions);
    }

    @Override public Object getOption(String key) { return null; }
    @Override public Object getProperty(Object context, String key) { return null; }
    @Override public void setProperty(Object context, String key, Object value) { }
    @Override public String getPassword(Object context) { return null; }
    @Override public void setPassword(Object context, String value) { }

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

    /** The first MIME body part is the Ontario SOAP root. Only inspect the envelope here. */
    private static XmlPart locateEnvelope(byte[] content, int start, String contentType,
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
            return new XmlPart(start, content.length - start);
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
                return new XmlPart(start, content.length - start);
            }
            throw new IOException("MCEDT response has no MIME delimiter for its boundary");
        }
        if (delimiter.close) {
            throw new IOException("MCEDT response MIME package has no body parts");
        }

        int bodyStart = readPartHeaders(content, delimiter.next, truncated);
        Delimiter end = findDelimiter(content, dashBoundary, bodyStart);
        if (end == null) {
            throw new IOException(truncated ? SCAN_LIMIT_MESSAGE
                    : "MCEDT response MIME part is not terminated by a delimiter");
        }
        // The line break before a delimiter belongs to the delimiter (RFC 2046 5.1.1).
        int bodyEnd = end.lineStart - 1;
        if (bodyEnd > bodyStart && content[bodyEnd - 1] == '\r') {
            bodyEnd--;
        }
        bodyEnd = Math.max(bodyEnd, bodyStart);
        return new XmlPart(bodyStart, bodyEnd - bodyStart);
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
        return parseContentType(contentType).parameters();
    }

    record ContentType(Map<String, String> parameters, String withoutStart) { }

    /** Preserve every other parameter verbatim for Jakarta's MIME validation. */
    static ContentType parseContentType(String contentType) throws IOException {
        Map<String, String> params = new HashMap<>();
        StringBuilder withoutStart = new StringBuilder();
        int keepFrom = 0;
        int n = contentType.length();
        int i = contentType.indexOf(';');
        if (i < 0) {
            return new ContentType(params, contentType);
        }
        while (i < n) {
            int separator = i;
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
            if ("start".equals(name)) {
                withoutStart.append(contentType, keepFrom, separator);
                keepFrom = i;
            }
        }
        return new ContentType(params, withoutStart.append(contentType, keepFrom, n).toString());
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
        var factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty("jdk.xml.maxElementDepth", "100");
        factory.setProperty("jdk.xml.elementAttributeLimit", "500");
        XMLStreamReader reader = factory.createXMLStreamReader(xml);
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
            reader.close();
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
     * garbage that the SOAP decoder/WSS4J would choke on later; reject it now with a clear error.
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
