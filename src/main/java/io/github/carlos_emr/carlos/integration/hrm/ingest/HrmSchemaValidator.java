/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.ingest;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.OmdCds;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmPayloadDecryptor;
import io.github.carlos_emr.carlos.integration.hrm.ingest.HrmSchemaValidationException.Reason;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import jakarta.xml.bind.JAXBException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.transform.sax.SAXSource;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.Validator;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXNotRecognizedException;
import org.xml.sax.SAXNotSupportedException;
import org.xml.sax.SAXParseException;
import org.xml.sax.XMLReader;

/**
 * XXE-hardened OntarioMD HRM 1.1.2 XML Schema validator and unmarshalling facade.
 *
 * <p>Validates decrypted XML payloads strictly against the bundled OntarioMD HRM 1.1.2
 * schemas ({@code /xsd/hrm/1.1.2/ontariomd_hrm.xsd} and {@code ontariomd_hrm_dt.xsd})
 * with DOCTYPE declarations, external entities, external DTDs, external schemas, and
 * XInclude unconditionally disabled, while configuring JDK 25 XML processing limits safely
 * for multi-megabyte Base64 binary clinical attachments.</p>
 *
 * @since 2026-12-20
 */
public class HrmSchemaValidator {

    private static final String XSD_DIR = "/xsd/hrm/1.1.2/";
    private static final String ROOT_XSD = XSD_DIR + "ontariomd_hrm.xsd";
    private static final Set<String> ALLOWED_SCHEMA_IMPORTS = Set.of("ontariomd_hrm_dt.xsd");

    private static final String[] JDK_XML_LIMIT_PROPERTIES = {
            "http://www.oracle.com/xml/jaxp/properties/entityExpansionLimit",
            "http://www.oracle.com/xml/jaxp/properties/totalEntitySizeLimit",
            "http://www.oracle.com/xml/jaxp/properties/maxGeneralEntitySizeLimit",
            "http://www.oracle.com/xml/jaxp/properties/elementAttributeLimit",
            "http://www.oracle.com/xml/jaxp/properties/maxElementDepth"
    };

    private static final String[] JDK_XML_LIMIT_VALUES = {
            "1000",
            "50000000",
            "50000000",
            "1000",
            "100"
    };

    private static final java.util.concurrent.atomic.AtomicReference<Schema> CACHED_SCHEMA =
            new java.util.concurrent.atomic.AtomicReference<>();

    /**
     * Validates {@code xmlBytes} against the OntarioMD HRM 1.1.2 XSD using the default
     * 25 MiB payload cap.
     *
     * @param xmlBytes byte[] UTF-8 XML payload bytes
     * @throws HrmSchemaValidationException if validation or XXE hardening rejects the document
     */
    public void validate(byte[] xmlBytes) throws HrmSchemaValidationException {
        validate(xmlBytes, HrmPayloadDecryptor.DEFAULT_MAX_PAYLOAD_BYTES);
    }

    /**
     * Validates {@code xmlBytes} against the OntarioMD HRM 1.1.2 XSD with an explicit byte cap.
     *
     * @param xmlBytes        byte[] UTF-8 XML payload bytes
     * @param maxPayloadBytes int maximum permitted byte length
     * @throws HrmSchemaValidationException if the document is empty, oversized, contains DOCTYPE/XXE,
     *                                      is malformed XML, or violates OntarioMD HRM 1.1.2 XSD
     */
    public void validate(byte[] xmlBytes, int maxPayloadBytes) throws HrmSchemaValidationException {
        int effectiveLimit = maxPayloadBytes > 0 ? maxPayloadBytes : HrmPayloadDecryptor.DEFAULT_MAX_PAYLOAD_BYTES;
        if (xmlBytes == null || xmlBytes.length == 0) {
            throw new HrmSchemaValidationException(Reason.EMPTY_XML, "HRM XML payload is empty");
        }
        if (xmlBytes.length > effectiveLimit) {
            throw new HrmSchemaValidationException(
                    Reason.PAYLOAD_TOO_LARGE,
                    "HRM XML payload exceeds maximum permitted byte size");
        }
        try {
            Schema schema = getOrLoadSchema();
            Validator validator = schema.newValidator();
            validator.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            validator.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");

            SAXSource source = createHardenedSaxSource(new ByteArrayInputStream(xmlBytes));
            validator.validate(source);
        } catch (SAXException e) {
            throw classifySaxFailure(e);
        } catch (ParserConfigurationException | IOException e) {
            throw new HrmSchemaValidationException(
                    Reason.MALFORMED_XML,
                    "HRM XML validation infrastructure failure",
                    e);
        }
    }

    /**
     * Validates {@code xmlBytes} against OntarioMD HRM 1.1.2 XSD and unmarshals into an
     * {@link HRMReport} via Track 1's {@link HRMReportParser#unmarshal(InputStream)}.
     *
     * @param xmlBytes        byte[] UTF-8 XML payload bytes
     * @param maxPayloadBytes int maximum permitted byte length
     * @param fileLocation    String optional stored path (may be {@code null} prior to persistence)
     * @return HRMReport validated domain report view
     * @throws HrmSchemaValidationException if validation or JAXB unmarshalling fails
     */
    public HRMReport validateAndUnmarshal(byte[] xmlBytes, int maxPayloadBytes, String fileLocation)
            throws HrmSchemaValidationException {
        validate(xmlBytes, maxPayloadBytes);
        try {
            OmdCds root = HRMReportParser.unmarshal(new ByteArrayInputStream(xmlBytes));
            return new HRMReport(root, fileLocation);
        } catch (SAXException e) {
            throw classifySaxFailure(e);
        } catch (JAXBException | ParserConfigurationException | IOException e) {
            throw new HrmSchemaValidationException(
                    Reason.UNMARSHAL_FAILED,
                    "HRM XML failed JAXB unmarshalling",
                    e);
        }
    }

    @SuppressFBWarnings(
            value = "XXE_SCHEMA_FACTORY",
            justification = "XmlUtils.createSecureSchemaFactory disables external DTDs and XmlUtils.createClasspathSchemaResolver pins imports strictly to bundled classpath XSDs")
    private static Schema getOrLoadSchema() throws IOException, SAXException {
        Schema current = CACHED_SCHEMA.get();
        if (current != null) {
            return current;
        }
        synchronized (HrmSchemaValidator.class) {
            current = CACHED_SCHEMA.get();
            if (current == null) {
                SchemaFactory factory = XmlUtils.createSecureSchemaFactory(XMLConstants.W3C_XML_SCHEMA_NS_URI);
                factory.setResourceResolver(XmlUtils.createClasspathSchemaResolver(
                        HrmSchemaValidator.class, XSD_DIR, ALLOWED_SCHEMA_IMPORTS));
                try (InputStream xsdStream = HrmSchemaValidator.class.getResourceAsStream(ROOT_XSD)) {
                    if (xsdStream == null) {
                        throw new IOException("Bundled OntarioMD HRM 1.1.2 schema not found on classpath");
                    }
                    current = factory.newSchema(new StreamSource(xsdStream));
                    CACHED_SCHEMA.set(current);
                }
            }
            return current;
        }
    }

    private static SAXSource createHardenedSaxSource(InputStream stream)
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
        reader.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        reader.setFeature("http://xml.org/sax/features/external-general-entities", false);
        reader.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        // DOCTYPE is unconditionally disallowed above (blocking custom entity definitions /
        // billion-laughs), while finite JAXP bounds prevent depth/attribute abuse yet permit
        // legitimate multi-megabyte Base64 binary clinical attachments.
        for (int i = 0; i < JDK_XML_LIMIT_PROPERTIES.length; i++) {
            try {
                reader.setProperty(JDK_XML_LIMIT_PROPERTIES[i], JDK_XML_LIMIT_VALUES[i]);
            } catch (SAXNotRecognizedException | SAXNotSupportedException ignored) {
                // Ignore properties unsupported by an alternate SAX implementation.
            }
        }
        return new SAXSource(reader, new InputSource(stream));
    }

    private static HrmSchemaValidationException classifySaxFailure(SAXException e) {
        String msg = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
        if (msg.contains("doctype") || msg.contains("disallow-doctype-decl")) {
            return new HrmSchemaValidationException(
                    Reason.XXE_OR_DOCTYPE_REJECTED,
                    "HRM XML rejected because DOCTYPE declarations are disallowed",
                    e);
        }
        if (msg.contains("cvc-") || e instanceof SAXParseException && msg.contains("invalid")) {
            return new HrmSchemaValidationException(
                    Reason.SCHEMA_VIOLATION,
                    "HRM XML failed OntarioMD HRM 1.1.2 schema validation",
                    e);
        }
        if (msg.contains("content is not allowed in prolog")
                || msg.contains("premature end of file")
                || msg.contains("must be terminated by the matching end-tag")) {
            return new HrmSchemaValidationException(
                    Reason.MALFORMED_XML,
                    "HRM payload is not well-formed XML",
                    e);
        }
        return new HrmSchemaValidationException(
                Reason.SCHEMA_VIOLATION,
                "HRM XML failed OntarioMD HRM 1.1.2 schema validation",
                e);
    }
}
