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
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.utility.xml.BoundedXmlInputFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import javax.xml.XMLConstants;
import javax.xml.datatype.DatatypeFactory;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.stream.XMLEventFactory;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.util.StreamReaderDelegate;
import javax.xml.transform.TransformerFactory;
import javax.xml.validation.SchemaFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.w3c.dom.bootstrap.DOMImplementationRegistry;
import org.w3c.dom.ls.DOMImplementationLS;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/** Verify JDK XML discovery and absence of standalone Xerces and Xalan serializer classes. */
@Tag("unit")
class JdkXmlProviderUnitTest {
    @Test
    void shouldUseJdkFactories_whenOrdinaryXmlConsumersDiscoverProviders() throws Exception {
        assertAll(
                () -> assertThat(DocumentBuilderFactory.newInstance().getClass())
                        .isEqualTo(DocumentBuilderFactory.newDefaultInstance().getClass()),
                () -> assertThat(SAXParserFactory.newInstance().getClass())
                        .isEqualTo(SAXParserFactory.newDefaultInstance().getClass()),
                () -> assertThat(SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI).getClass())
                        .isEqualTo(SchemaFactory.newDefaultInstance().getClass()),
                () -> assertThat(TransformerFactory.newInstance().getClass())
                        .isEqualTo(TransformerFactory.newDefaultInstance().getClass()),
                () -> assertThat(DatatypeFactory.newInstance().getClass())
                        .isEqualTo(DatatypeFactory.newDefaultInstance().getClass()));
    }

    @Test
    void shouldDiscoverAalto_whenSelectingStaxProviders() {
        assertThat(XMLEventFactory.newFactory()).isInstanceOf(com.fasterxml.aalto.stax.EventFactoryImpl.class);
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        assertThat(factory).isInstanceOf(com.fasterxml.aalto.stax.InputFactoryImpl.class);
        assertThat(factory.getProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES)).isEqualTo(false);
        assertThat(factory.getProperty(XMLInputFactory.SUPPORT_DTD)).isEqualTo(false);
        assertThat(XMLOutputFactory.newFactory()).isInstanceOf(com.fasterxml.aalto.stax.OutputFactoryImpl.class);
    }

    @Test
    void shouldUseJdkParser_whenReadingBoundedInputDespiteAaltoDiscovery() throws Exception {
        var input = new ByteArrayInputStream("<probe/>".getBytes(StandardCharsets.UTF_8));
        try (var reader = BoundedXmlInputFactory.createReader(input, null)) {
            reader.nextTag();
            assertThat(((StreamReaderDelegate) reader).getParent().getClass().getModule().getName())
                    .isEqualTo("java.xml");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"LS", "LS 3.0"})
    void shouldUseJdkDomAndSerializer_whenDiscoveringLoadSaveSupport(String feature) throws Exception {
        var implementation = assertInstanceOf(DOMImplementationLS.class,
                DOMImplementationRegistry.newInstance().getDOMImplementation(feature));
        assertThat(implementation.getClass().getModule().getName()).isEqualTo("java.xml");
        assertThat(implementation.createLSSerializer().getClass().getModule().getName()).isEqualTo("java.xml");
    }

    @Test
    void shouldUseJdkSerializer_whenHapiWritesHl7Xml() {
        DOMImplementationLS implementation = ca.uhn.hl7v2.util.XMLUtils.getDOMImpl();
        assertThat(implementation.createLSSerializer().getClass().getModule().getName()).isEqualTo("java.xml");
    }

    @Test
    void shouldExcludeStandaloneSerializer_fromTheApplicationClasspath() {
        assertThat(JdkXmlProviderUnitTest.class.getResource("/org/apache/xml/serializer/dom3/LSSerializerImpl.class"))
                .isNull();
    }

    @Test
    void shouldExcludeStandaloneXerces_fromTheApplicationClasspath() throws Exception {
        ClassLoader loader = JdkXmlProviderUnitTest.class.getClassLoader();
        for (String resource : new String[] {"org/apache/xerces/jaxp/SAXParserFactoryImpl.class",
                "org/apache/xerces/jaxp/validation/XMLSchemaFactory.class", "org/apache/xerces/xs/XSModel.class"}) {
            assertThat(Collections.list(loader.getResources(resource))).as(resource).isEmpty();
        }
        assertThat(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsSchemaValidator.newValidator()
                .getClass().getModule().getName()).isEqualTo("java.xml");
    }
}
