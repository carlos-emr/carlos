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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.OmdCds;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Unmarshaller;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.transform.sax.SAXSource;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import org.apache.logging.log4j.Logger;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXNotRecognizedException;
import org.xml.sax.SAXNotSupportedException;
import org.xml.sax.XMLReader;

/**
 * Schema-validated, XXE-hardened OntarioMD HRM 1.1.2 XML reader with JDK 25 processing
 * limits (#6494), bounded file reading, {@code DOCUMENT_DIR} containment (including
 * relocated-storage basename recovery), and strict UTF-8 to {@code ISO-8859-1} fallback.
 *
 * @since 2026-12-19
 */
final class HrmXmlReader {

    private static final Logger logger = MiscUtils.getLogger();

    private static final String XSD_DIR = "/xsd/hrm/1.1.2/";
    private static final String ROOT_XSD = XSD_DIR + "ontariomd_hrm.xsd";
    private static final Set<String> ALLOWED_IMPORTS = Set.of("ontariomd_hrm_dt.xsd");
    private static final int MAX_REPORT_XML_BYTES = 25 * 1024 * 1024;

    private static final String[] JDK_XML_LIMIT_PROPERTIES = {
            "http://www.oracle.com/xml/jaxp/properties/entityExpansionLimit",
            "http://www.oracle.com/xml/jaxp/properties/totalEntitySizeLimit",
            "http://www.oracle.com/xml/jaxp/properties/maxGeneralEntitySizeLimit",
            "http://www.oracle.com/xml/jaxp/properties/elementAttributeLimit",
            "http://www.oracle.com/xml/jaxp/properties/maxElementDepth"
    };

    private static volatile JAXBContext cachedContext;
    private static volatile Schema cachedSchema;

    private HrmXmlReader() {
    }

    /**
     * Initializes and caches the JAXB context and OntarioMD 1.1.2 XSD schema without
     * caching initialization failures.
     *
     * @throws IOException if the JAXB context or XSD schema cannot be loaded
     */
    static void requireMessageModel() throws IOException {
        try {
            getOrInitContext();
            getOrInitSchema();
        } catch (JAXBException | SAXException e) {
            throw new IOException("Unable to initialize OntarioMD HRM 1.1.2 XML message model", e);
        }
    }

    /**
     * Unmarshals and XSD-validates an OntarioMD HRM 1.1.2 XML stream without closing
     * the caller's {@link InputStream}.
     *
     * @param input InputStream XML payload stream (left open)
     * @return OmdCds unmarshalled root element
     * @throws IOException                  if reading or schema loading fails
     * @throws SAXException                 if XML parsing, XXE blocking, or schema validation fails
     * @throws ParserConfigurationException if the hardened SAX parser cannot be created
     * @throws JAXBException                if JAXB unmarshalling fails
     */
    static OmdCds unmarshal(InputStream input)
            throws IOException, SAXException, ParserConfigurationException, JAXBException {
        if (input == null) {
            throw new IOException("HRM XML input stream must not be null");
        }
        JAXBContext context = getOrInitContext();
        Schema schema = getOrInitSchema();

        SAXSource source = createHardenedSaxSource(new NonClosingInputStream(input));
        Unmarshaller unmarshaller = context.createUnmarshaller();
        unmarshaller.setSchema(schema);
        Object result = unmarshaller.unmarshal(source);
        if (!(result instanceof OmdCds omdCds)) {
            throw new JAXBException("Unexpected HRM root element type");
        }
        return omdCds;
    }

    /**
     * Resolves {@code hrmReportFileLocation} safely within {@code DOCUMENT_DIR}, reads up
     * to {@value #MAX_REPORT_XML_BYTES} bytes, applies strict UTF-8 to {@code ISO-8859-1}
     * fallback when necessary, and returns a parsed {@link HRMReport} (or {@code null} on
     * any containment, I/O, or XML failure).
     *
     * @param hrmReportFileLocation String stored report filename or relocated path
     * @return HRMReport parsed report, or {@code null} when missing, rejected, or invalid
     */
    static HRMReport readAndParseFile(String hrmReportFileLocation) {
        if (hrmReportFileLocation == null || hrmReportFileLocation.isBlank()) {
            return null;
        }
        try {
            File validatedFile = resolveContainedReportFile(hrmReportFileLocation.trim());
            if (validatedFile == null) {
                return null;
            }
            byte[] rawBytes = readBoundedBytes(validatedFile.toPath(), MAX_REPORT_XML_BYTES);
            if (rawBytes == null || rawBytes.length == 0) {
                return null;
            }
            String xmlText = decodeToXmlString(rawBytes);
            OmdCds root = unmarshalXmlString(xmlText);
            return new HRMReport(root, validatedFile.getAbsolutePath());
        } catch (IOException | SAXException | ParserConfigurationException | JAXBException | SecurityException e) {
            logger.warn("Unable to read or parse HRM report file: {}", LogSafe.exceptionTrace(e));
            return null;
        }
    }

    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
            value = "PATH_TRAVERSAL_IN",
            justification = "rawLocation is rejected on traversal segments and strictly contained inside DOCUMENT_DIR via PathValidationUtils.validateExistingPath / validatePathComponent")
    static File resolveContainedReportFile(String rawLocation) {
        if (containsTraversalSegment(rawLocation)) {
            throw new SecurityException("HRM report path contains traversal segment");
        }
        String configuredDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        if (configuredDocDir == null || configuredDocDir.isBlank()) {
            configuredDocDir = CarlosProperties.getInstance().getDocumentDirectory();
        }
        File docDir = PathValidationUtils.resolveConfiguredDirectory(configuredDocDir, "DOCUMENT_DIR");

        File directCandidate = new File(rawLocation);
        if (directCandidate.isAbsolute() || rawLocation.startsWith("/") || rawLocation.startsWith("\\")) {
            // Try direct containment first (existing file inside DOCUMENT_DIR).
            try {
                File validatedDirect = PathValidationUtils.validateExistingPath(directCandidate, docDir);
                if (Files.isRegularFile(validatedDirect.toPath())) {
                    return validatedDirect;
                }
            } catch (SecurityException directOutside) {
                // If the path actually exists as a symlink or file outside DOCUMENT_DIR, fail closed
                // UNLESS it is a nonexistent relocated server path whose basename exists inside DOCUMENT_DIR.
                if (Files.exists(directCandidate.toPath()) || Files.isSymbolicLink(directCandidate.toPath())) {
                    throw directOutside;
                }
            }

            // Relocated storage recovery: validate ONLY the final filename component inside DOCUMENT_DIR.
            String baseName = directCandidate.getName();
            String safeComponent = PathValidationUtils.validatePathComponent(baseName, "HRM report filename");
            File recovered = PathValidationUtils.validateExistingPath(new File(docDir, safeComponent), docDir);
            return Files.isRegularFile(recovered.toPath()) ? recovered : null;
        }

        File relativeCandidate = new File(docDir, rawLocation);
        File validatedRelative = PathValidationUtils.validateExistingPath(relativeCandidate, docDir);
        return Files.isRegularFile(validatedRelative.toPath()) ? validatedRelative : null;
    }

    private static boolean containsTraversalSegment(String location) {
        String normalized = location.replace('\\', '/');
        for (String segment : normalized.split("/")) {
            if ("..".equals(segment)) {
                return true;
            }
        }
        return false;
    }

    private static byte[] readBoundedBytes(Path path, int maxBytes) throws IOException {
        try (InputStream in = Files.newInputStream(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int total = 0;
            int n;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > maxBytes) {
                    throw new IOException("HRM report file exceeds maximum permitted byte size");
                }
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    static String decodeToXmlString(byte[] rawBytes) {
        CharsetDecoder utf8Decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            return utf8Decoder.decode(ByteBuffer.wrap(rawBytes)).toString();
        } catch (CharacterCodingException notUtf8) {
            return StandardCharsets.ISO_8859_1.decode(ByteBuffer.wrap(rawBytes)).toString();
        }
    }

    static byte[] normalizeToUtf8(byte[] rawBytes) {
        return decodeToXmlString(rawBytes).getBytes(StandardCharsets.UTF_8);
    }

    private static OmdCds unmarshalXmlString(String xmlText)
            throws IOException, SAXException, ParserConfigurationException, JAXBException {
        JAXBContext context = getOrInitContext();
        Schema schema = getOrInitSchema();
        SAXSource source = createHardenedSaxSource(new InputSource(new StringReader(xmlText)));
        Unmarshaller unmarshaller = context.createUnmarshaller();
        unmarshaller.setSchema(schema);
        Object result = unmarshaller.unmarshal(source);
        if (!(result instanceof OmdCds omdCds)) {
            throw new JAXBException("Unexpected HRM root element type");
        }
        return omdCds;
    }

    private static JAXBContext getOrInitContext() throws JAXBException {
        JAXBContext current = cachedContext;
        if (current != null) {
            return current;
        }
        synchronized (HrmXmlReader.class) {
            if (cachedContext == null) {
                cachedContext = JAXBContext.newInstance(OmdCds.class);
            }
            return cachedContext;
        }
    }

    private static Schema getOrInitSchema() throws IOException, SAXException {
        Schema current = cachedSchema;
        if (current != null) {
            return current;
        }
        synchronized (HrmXmlReader.class) {
            if (cachedSchema == null) {
                SchemaFactory schemaFactory =
                        XmlUtils.createSecureSchemaFactory(XMLConstants.W3C_XML_SCHEMA_NS_URI);
                schemaFactory.setResourceResolver(
                        XmlUtils.createClasspathSchemaResolver(HrmXmlReader.class, XSD_DIR, ALLOWED_IMPORTS));
                try (InputStream xsdStream = HrmXmlReader.class.getResourceAsStream(ROOT_XSD)) {
                    if (xsdStream == null) {
                        throw new IOException("Bundled OntarioMD HRM 1.1.2 schema not found on classpath");
                    }
                    cachedSchema = schemaFactory.newSchema(new StreamSource(xsdStream));
                }
            }
            return cachedSchema;
        }
    }

    private static SAXSource createHardenedSaxSource(InputStream stream)
            throws ParserConfigurationException, SAXException {
        return createHardenedSaxSource(new InputSource(stream));
    }

    private static SAXSource createHardenedSaxSource(InputSource inputSource)
            throws ParserConfigurationException, SAXException {
        SAXParserFactory spf = SAXParserFactory.newDefaultInstance();
        spf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        spf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        spf.setFeature("http://xml.org/sax/features/external-general-entities", false);
        spf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        spf.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        spf.setXIncludeAware(false);
        spf.setNamespaceAware(true);

        XMLReader reader = spf.newSAXParser().getXMLReader();
        // With DOCTYPE unconditionally forbidden above, relax JDK 25 predefined-entity and
        // structural limits (#6494) so large clinical reports (>100k &amp;, >200 attrs, >100 depth)
        // unmarshal cleanly.
        for (String property : JDK_XML_LIMIT_PROPERTIES) {
            try {
                reader.setProperty(property, "0");
            } catch (SAXNotRecognizedException | SAXNotSupportedException ignored) {
                // Property not supported by this XMLReader implementation; continue safely.
            }
        }
        return new SAXSource(reader, inputSource);
    }

    private static final class NonClosingInputStream extends FilterInputStream {
        private NonClosingInputStream(InputStream in) {
            super(in);
        }

        @Override
        public void close() {
            // Deliberately keep caller's InputStream open.
        }
    }
}
