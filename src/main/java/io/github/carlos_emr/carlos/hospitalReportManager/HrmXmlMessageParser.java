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
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.transform.sax.SAXSource;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.OmdCds;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Unmarshaller;
import org.apache.logging.log4j.Logger;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;

/**
 * Schema-validated, XXE-hardened OntarioMD HRM 1.1.2 XML unmarshaller and
 * {@code DOCUMENT_DIR}-contained file loader.
 *
 * <p>Unconditionally forbids {@code DOCTYPE} declarations and external entity resolution while
 * relaxing JDK 25 JAXP predefined-entity and structural caps ({@code #6494}) so large
 * schema-valid clinical narratives containing over 100,000 predefined XML entity references
 * unmarshal cleanly.</p>
 *
 * @since 2026-12-18
 */
public final class HrmXmlMessageParser {

    private static final Logger logger = MiscUtils.getLogger();

    private static final String SCHEMA_DIR = "/xsd/hrm/1.1.2";
    private static final String MAIN_SCHEMA_RESOURCE = SCHEMA_DIR + "/ontariomd_hrm.xsd";
    private static final String DATATYPE_SCHEMA_IMPORT = "ontariomd_hrm_dt.xsd";

    private static final String PROP_ENTITY_EXPANSION_LIMIT =
            "http://www.oracle.com/xml/jaxp/properties/entityExpansionLimit";
    private static final String PROP_TOTAL_ENTITY_SIZE_LIMIT =
            "http://www.oracle.com/xml/jaxp/properties/totalEntitySizeLimit";
    private static final String PROP_MAX_GENERAL_ENTITY_SIZE_LIMIT =
            "http://www.oracle.com/xml/jaxp/properties/maxGeneralEntitySizeLimit";
    private static final String PROP_ELEMENT_ATTRIBUTE_LIMIT =
            "http://www.oracle.com/xml/jaxp/properties/elementAttributeLimit";
    private static final String PROP_MAX_ELEMENT_DEPTH =
            "http://www.oracle.com/xml/jaxp/properties/maxElementDepth";

    private static final Object MODEL_LOCK = new Object();
    private static volatile JAXBContext cachedContext;
    private static volatile Schema cachedSchema;

    private HrmXmlMessageParser() {
    }

    /**
     * Ensures the OntarioMD HRM 1.1.2 JAXB context and compiled XSD schema are initialized.
     *
     * @throws IOException if either model component cannot be loaded
     */
    public static void requireMessageModel() throws IOException {
        try {
            jaxbContext();
            schema();
        } catch (JAXBException | SAXException e) {
            throw new IOException("HRM message model unavailable", e);
        }
    }

    /**
     * Validates and unmarshals an OntarioMD HRM 1.1.2 XML stream without closing the caller's stream.
     *
     * @param input XML byte stream (not closed by this method)
     * @return unmarshalled {@link OmdCds} root element
     * @throws IOException if schema resources or input cannot be read
     * @throws SAXException if XML parsing or XSD validation fails
     * @throws ParserConfigurationException if the hardened SAX parser cannot be configured
     * @throws JAXBException if JAXB unmarshalling fails
     */
    public static OmdCds unmarshal(InputStream input)
            throws IOException, SAXException, ParserConfigurationException, JAXBException {
        if (input == null) {
            throw new IOException("HRM XML input stream is null");
        }
        XMLReader reader = createHardenedXmlReader();
        InputStream nonClosing = new NonClosingInputStream(input);
        SAXSource source = new SAXSource(reader, new InputSource(nonClosing));

        Unmarshaller unmarshaller = jaxbContext().createUnmarshaller();
        unmarshaller.setSchema(schema());
        return unmarshaller.unmarshal(source, OmdCds.class).getValue();
    }

    /**
     * Loads and parses an HRM XML file strictly within configured {@code DOCUMENT_DIR},
     * supporting both absolute in-directory paths and OSCAR 19 basename-only locations.
     *
     * @param hrmReportFileLocation stored file location or basename
     * @param errors optional collector for parse, I/O, or security failures
     * @return parsed {@link HRMReport}, or {@code null} on failure
     */
    public static HRMReport parseReportFromLocation(String hrmReportFileLocation, List<Throwable> errors) {
        if (hrmReportFileLocation == null) {
            return null;
        }
        try {
            File targetFile = resolveValidatedReportFile(hrmReportFileLocation);
            Path targetPath = targetFile.toPath();
            if (!Files.exists(targetPath)) {
                throw new FileNotFoundException("HRM report file not found");
            }
            String fileData = Files.readString(targetPath, StandardCharsets.UTF_8);
            OmdCds root = unmarshal(new ByteArrayInputStream(fileData.getBytes(StandardCharsets.UTF_8)));
            return new HRMReport(root, hrmReportFileLocation, fileData);
        } catch (FileNotFoundException | SAXException | ParserConfigurationException
                | JAXBException | SecurityException e) {
            recordFailure(errors, e);
            return null;
        } catch (IOException e) {
            recordFailure(errors, e);
            return null;
        }
    }

    private static File resolveValidatedReportFile(String hrmReportFileLocation) {
        String place = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        File documentDir = PathValidationUtils.resolveConfiguredDirectory(place, "DOCUMENT_DIR");

        File rawFile = new File(hrmReportFileLocation);
        File resolved = PathValidationUtils.resolveTrustedPath(rawFile, "HRM report");
        if (rawFile.isAbsolute()) {
            return PathValidationUtils.validateExistingPath(resolved, documentDir);
        }
        if (resolved.exists()) {
            try {
                return PathValidationUtils.validateExistingPath(resolved, documentDir);
            } catch (SecurityException ignored) {
                // Fall through to DOCUMENT_DIR-relative resolution so OSCAR 19 basenames resolve safely
            }
        }
        File candidate = new File(documentDir, hrmReportFileLocation);
        return PathValidationUtils.validateExistingPath(candidate, documentDir);
    }

    private static XMLReader createHardenedXmlReader() throws ParserConfigurationException, SAXException {
        SAXParserFactory spf = SAXParserFactory.newDefaultInstance();
        spf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        spf.setFeature("http://xml.org/sax/features/external-general-entities", false);
        spf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        spf.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        spf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        spf.setXIncludeAware(false);
        spf.setNamespaceAware(true);

        XMLReader reader = spf.newSAXParser().getXMLReader();
        // DOCTYPE is unconditionally disallowed above (eliminating DTD entity expansion bombs);
        // lift JDK 25 predefined-entity and structural caps (#6494) for large clinical narratives.
        configureJdk25ProcessingLimits(reader);
        return reader;
    }

    private static void configureJdk25ProcessingLimits(XMLReader reader) {
        setOptionalProperty(reader, PROP_ENTITY_EXPANSION_LIMIT, 0);
        setOptionalProperty(reader, PROP_TOTAL_ENTITY_SIZE_LIMIT, 0);
        setOptionalProperty(reader, PROP_MAX_GENERAL_ENTITY_SIZE_LIMIT, 0);
        setOptionalProperty(reader, PROP_ELEMENT_ATTRIBUTE_LIMIT, 0);
        setOptionalProperty(reader, PROP_MAX_ELEMENT_DEPTH, 0);
    }

    private static void setOptionalProperty(XMLReader reader, String name, Object value) {
        try {
            reader.setProperty(name, value);
        } catch (SAXException e) {
            logger.debug("Optional JAXP property not supported by XMLReader: {}", LogSafe.sanitize(name));
        }
    }

    private static JAXBContext jaxbContext() throws JAXBException {
        JAXBContext local = cachedContext;
        if (local != null) {
            return local;
        }
        synchronized (MODEL_LOCK) {
            local = cachedContext;
            if (local == null) {
                local = JAXBContext.newInstance(OmdCds.class);
                cachedContext = local;
            }
            return local;
        }
    }

    private static Schema schema() throws IOException, SAXException {
        Schema local = cachedSchema;
        if (local != null) {
            return local;
        }
        synchronized (MODEL_LOCK) {
            local = cachedSchema;
            if (local == null) {
                SchemaFactory factory = XmlUtils.createSecureSchemaFactory(XMLConstants.W3C_XML_SCHEMA_NS_URI);
                factory.setResourceResolver(XmlUtils.createClasspathSchemaResolver(
                        HrmXmlMessageParser.class, SCHEMA_DIR, Set.of(DATATYPE_SCHEMA_IMPORT)));
                try (InputStream schemaStream = HrmXmlMessageParser.class.getResourceAsStream(MAIN_SCHEMA_RESOURCE)) {
                    if (schemaStream == null) {
                        throw new IOException("Bundled OntarioMD HRM schema resource missing: " + MAIN_SCHEMA_RESOURCE);
                    }
                    local = factory.newSchema(new StreamSource(schemaStream, MAIN_SCHEMA_RESOURCE));
                }
                cachedSchema = local;
            }
            return local;
        }
    }

    private static void recordFailure(List<Throwable> errors, Throwable failure) {
        if (errors != null) {
            errors.add(failure);
        }
        logger.error("Failed to parse HRM report: {}", LogSafe.exceptionTrace(failure));
    }

    private static final class NonClosingInputStream extends FilterInputStream {
        private NonClosingInputStream(InputStream delegate) {
            super(delegate);
        }

        @Override
        public void close() {
            // Caller retains ownership of the stream lifecycle.
        }
    }
}
