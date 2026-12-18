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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.transform.sax.SAXSource;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Unmarshaller;
import org.apache.logging.log4j.Logger;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXNotRecognizedException;
import org.xml.sax.SAXNotSupportedException;
import org.xml.sax.XMLReader;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.OmdCds;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;

/**
 * Secure OntarioMD HRM v1.1.2 XML unmarshaller and {@code DOCUMENT_DIR}-contained file loader.
 *
 * <p>Enforces strict {@code DOCTYPE} / XXE prohibition, configures JDK 25 JAXP structural/entity
 * limits for large predefined XML entity counts ({@code #6494}), supports relocated OSCAR 19
 * filenames and {@code ISO-8859-1} fallback without compromising path traversal or symlink
 * confinement, and enforces bounded XML reads.</p>
 *
 * @since 2026-12-18
 */
final class HrmXmlMessageParser {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final String XSD_BASE_DIR = "/xsd/hrm/1.1.2/";
    private static final String MAIN_XSD_PATH = XSD_BASE_DIR + "ontariomd_hrm.xsd";
    private static final Set<String> ALLOWED_XSD_IMPORTS = Set.of("ontariomd_hrm_dt.xsd");
    private static final long MAX_XML_BYTES = 50L * 1024L * 1024L;

    private static final String[] JDK_XML_LIMIT_PROPERTIES = {
            "http://www.oracle.com/xml/jaxp/properties/entityExpansionLimit",
            "http://www.oracle.com/xml/jaxp/properties/totalEntitySizeLimit",
            "http://www.oracle.com/xml/jaxp/properties/maxGeneralEntitySizeLimit",
            "http://www.oracle.com/xml/jaxp/properties/elementAttributeLimit",
            "http://www.oracle.com/xml/jaxp/properties/maxElementDepth"
    };

    private static volatile JAXBContext cachedContext;
    private static volatile Schema cachedSchema;

    private HrmXmlMessageParser() {
    }

    static void requireMessageModel() throws IOException {
        try {
            getOrCreateContext();
            getOrCreateSchema();
        } catch (JAXBException | SAXException ex) {
            throw new IOException("HRM message model unavailable", ex);
        }
    }

    static OmdCds unmarshal(InputStream input)
            throws IOException, SAXException, ParserConfigurationException, JAXBException {
        if (input == null) {
            throw new IOException("HRM XML input stream is null");
        }
        JAXBContext context = getOrCreateContext();
        Schema schema = getOrCreateSchema();

        SAXParserFactory factory = SAXParserFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setXIncludeAware(false);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);

        SAXParser saxParser = factory.newSAXParser();
        XMLReader reader = saxParser.getXMLReader();
        reader.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        reader.setFeature("http://xml.org/sax/features/external-general-entities", false);
        reader.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        reader.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);

        // Because DOCTYPE is unconditionally disallowed, DTD entity-expansion bombs are impossible.
        // Relax JDK 25 structural/predefined-entity caps (#6494) so large valid clinical reports
        // carrying >100k predefined &amp;/&lt;/&gt; entities or wide/deep structures unmarshal cleanly.
        for (String prop : JDK_XML_LIMIT_PROPERTIES) {
            try {
                reader.setProperty(prop, "0");
            } catch (SAXNotRecognizedException | SAXNotSupportedException ignored) {
                LOGGER.debug("XMLReader did not accept JAXP property {}", prop);
            }
        }

        // Preserve caller stream lifecycle: never close the supplied InputStream.
        InputStream nonClosing = new FilterInputStream(input) {
            @Override
            public void close() {
                // Intentionally no-op: caller owns the stream.
            }
        };

        Unmarshaller unmarshaller = context.createUnmarshaller();
        unmarshaller.setSchema(schema);
        Object unmarshalled = unmarshaller.unmarshal(new SAXSource(reader, new InputSource(nonClosing)));
        if (unmarshalled instanceof OmdCds omdCds) {
            return omdCds;
        }
        throw new JAXBException("Unexpected root element when unmarshalling HRM XML");
    }

    static HRMReport parseFromFile(String rawLocation, List<Throwable> errors) {
        if (rawLocation == null || rawLocation.isBlank()) {
            return null;
        }
        try {
            File documentDir = PathValidationUtils.resolveConfiguredDirectory(
                    CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"), "DOCUMENT_DIR");
            File resolvedFile = resolveContainedReportFile(rawLocation, documentDir);
            byte[] rawBytes = readBoundedFile(resolvedFile);
            String xmlText = decodeXmlTextWithLatin1Fallback(rawBytes);
            byte[] utf8Bytes = xmlText.getBytes(StandardCharsets.UTF_8);
            OmdCds root = unmarshal(new ByteArrayInputStream(utf8Bytes));
            return new HRMReport(root, resolvedFile.getAbsolutePath(), xmlText);
        } catch (SAXException | ParserConfigurationException
                | JAXBException | IOException | SecurityException ex) {
            if (errors != null) {
                errors.add(ex);
            }
            LOGGER.error("Failed to load or parse HRM report ({}): {}",
                    ex.getClass().getName(), LogSafe.exceptionTrace(ex));
            return null;
        }
    }

    private static File resolveContainedReportFile(String rawLocation, File documentDir)
            throws FileNotFoundException {
        String trimmed = rawLocation.trim();
        if (containsTraversalSegment(trimmed)) {
            throw new SecurityException("Path traversal rejected in HRM report location");
        }

        File rawFile = new File(trimmed);
        boolean absoluteOrLeadingSlash = rawFile.isAbsolute()
                || trimmed.startsWith("/")
                || trimmed.startsWith("\\");

        if (!absoluteOrLeadingSlash) {
            File candidate = new File(documentDir, trimmed);
            File validated = PathValidationUtils.validateExistingPath(candidate, documentDir);
            if (!validated.isFile()) {
                throw new FileNotFoundException("HRM report file does not exist");
            }
            return validated;
        }

        // First try direct containment inside DOCUMENT_DIR.
        try {
            File validatedDirect = PathValidationUtils.validateExistingPath(rawFile, documentDir);
            if (validatedDirect.isFile()) {
                return validatedDirect;
            }
        } catch (SecurityException directEscape) {
            // Relocated legacy OSCAR 19 path fallback: ONLY allowed when rawFile does not exist at all
            // (so escaping existing paths/symlinks outside DOCUMENT_DIR are strictly denied).
            if (rawFile.exists()) {
                throw directEscape;
            }
        }

        // Relocated OSCAR 19 absolute or leading-slash path fallback: validate basename inside DOCUMENT_DIR.
        String baseName = rawFile.getName();
        String safeComponent = PathValidationUtils.validatePathComponent(baseName, "HRM report filename");
        File fallbackCandidate = new File(documentDir, safeComponent);
        File validatedFallback = PathValidationUtils.validateExistingPath(fallbackCandidate, documentDir);
        if (!validatedFallback.isFile()) {
            throw new FileNotFoundException("HRM report file does not exist");
        }
        return validatedFallback;
    }

    private static boolean containsTraversalSegment(String rawPath) {
        String normalized = rawPath.replace('\\', '/');
        for (String segment : normalized.split("/")) {
            if ("..".equals(segment)) {
                return true;
            }
        }
        return false;
    }

    private static byte[] readBoundedFile(File file) throws IOException {
        long length = file.length();
        if (length > MAX_XML_BYTES) {
            throw new IOException("HRM XML file exceeds maximum allowed size");
        }
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        long total = 0L;
        try (InputStream in = new FileInputStream(file)) {
            int read;
            while ((read = in.read(chunk)) >= 0) {
                total += read;
                if (total > MAX_XML_BYTES) {
                    throw new IOException("HRM XML file exceeds maximum allowed size");
                }
                buffer.write(chunk, 0, read);
            }
        }
        return buffer.toByteArray();
    }

    private static String decodeXmlTextWithLatin1Fallback(byte[] rawBytes) {
        CharsetDecoder utf8Decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            CharBuffer decoded = utf8Decoder.decode(ByteBuffer.wrap(rawBytes));
            return decoded.toString();
        } catch (CharacterCodingException ex) {
            LOGGER.warn("Falling back to ISO-8859-1 decoding for legacy HRM report XML");
            String latin1 = new String(rawBytes, StandardCharsets.ISO_8859_1);
            // Normalize encoding declaration so UTF-8 re-encoding parses consistently.
            return latin1.replaceFirst(
                    "(?i)(<\\?xml[^>]*encoding=['\"])ISO-8859-1(['\"])",
                    "$1UTF-8$2");
        }
    }

    private static JAXBContext getOrCreateContext() throws JAXBException {
        JAXBContext ctx = cachedContext;
        if (ctx != null) {
            return ctx;
        }
        synchronized (HrmXmlMessageParser.class) {
            ctx = cachedContext;
            if (ctx == null) {
                ctx = JAXBContext.newInstance(OmdCds.class);
                cachedContext = ctx;
            }
            return ctx;
        }
    }

    private static Schema getOrCreateSchema() throws SAXException, IOException {
        Schema schema = cachedSchema;
        if (schema != null) {
            return schema;
        }
        synchronized (HrmXmlMessageParser.class) {
            schema = cachedSchema;
            if (schema == null) {
                URL schemaUrl = HrmXmlMessageParser.class.getResource(MAIN_XSD_PATH);
                if (schemaUrl == null) {
                    throw new IOException("Bundled OntarioMD HRM XSD not found at " + MAIN_XSD_PATH);
                }
                SchemaFactory schemaFactory = XmlUtils.createSecureSchemaFactory(XMLConstants.W3C_XML_SCHEMA_NS_URI);
                schemaFactory.setResourceResolver(XmlUtils.createClasspathSchemaResolver(
                        HrmXmlMessageParser.class, XSD_BASE_DIR, ALLOWED_XSD_IMPORTS));
                try (InputStream xsdStream = schemaUrl.openStream()) {
                    StreamSource source = new StreamSource(xsdStream, schemaUrl.toExternalForm());
                    schema = schemaFactory.newSchema(source);
                }
                cachedSchema = schema;
            }
            return schema;
        }
    }
}
