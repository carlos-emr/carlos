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
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryPlanner.Group;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryPlanner.Row;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryPlanner.Value;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Base64;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

/**
 * Writes one part of a saved form from the same rows as its data summary. Table and field names
 * are data. The writer neither interprets answers nor needs the package that collected them.
 */
final class CdsExportSavedFormXml {
    private CdsExportSavedFormXml() {}

    /**
     * @param group captured rows in summary order, including the root of a continued part
     * @return UTF-8 XML with the capture's revision and part numbers, including their zero values
     * @throws IOException if the document could not be written
     */
    static byte[] write(Group group) throws IOException {
        var output = new ByteArrayOutputStream();
        try {
            var xml = XMLOutputFactory.newDefaultFactory().createXMLStreamWriter(output, "UTF-8");
            xml.writeStartDocument("UTF-8", "1.0");
            xml.writeStartElement("savedForm");
            xml.writeDefaultNamespace("urn:carlos-emr:saved-form:1");
            xml.writeAttribute("revision", Integer.toString(group.revision()));
            xml.writeAttribute("revisions", Integer.toString(group.revisions()));
            xml.writeAttribute("part", Integer.toString(group.part()));
            xml.writeAttribute("parts", Integer.toString(group.parts()));
            text(xml, "table", group.table());
            text(xml, "id", group.id());
            for (var row : group.rows()) writeRow(xml, row);
            xml.writeEndElement();
            xml.writeEndDocument();
            xml.close();
            return output.toByteArray();
        } catch (XMLStreamException failure) {
            throw new IOException("CDS_EXPORT_SAVED_FORM_XML_WRITE_FAILED");
        }
    }

    private static void writeRow(XMLStreamWriter xml, Row row) throws XMLStreamException {
        xml.writeStartElement("row");
        text(xml, "table", row.table());
        for (var entry : row.values().entrySet()) {
            String name = entry.getKey();
            Value value = entry.getValue();
            xml.writeStartElement("field");
            text(xml, "name", name);
            if (CdsExportDataSummaryRegistry.withheld(row.table(), name)
                    && (value.bytes() > 0 || value.text() != null && !value.text().isEmpty())) {
                xml.writeEmptyElement("withheld");
            } else {
                switch (value.storage()) {
                    case SQL_NULL -> xml.writeEmptyElement("null");
                    case TEXT -> text(xml, "text", value.text());
                    case BINARY -> binary(xml, row.table(), name, value);
                    default -> throw new XMLStreamException("Unsupported saved form field storage");
                }
            }
            xml.writeEndElement();
        }
        xml.writeEndElement();
    }

    private static void binary(XMLStreamWriter xml, String table, String name, Value value)
            throws XMLStreamException {
        xml.writeStartElement("binary");
        xml.writeAttribute("bytes", Long.toString(value.bytes()));
        xml.writeAttribute("sha256", value.sha256());
        if (CdsExportDataSummaryRegistry.tables().contains(table)) {
            var presentation = CdsExportDataSummaryRegistry.rule(table).binaries().get(name);
            String decoded = CdsExportDataSummaryHtmlComposer.shownText(value.content(), presentation);
            if (decoded != null) text(xml, "decodedText", decoded);
        }
        xml.writeEndElement();
    }

    private static void text(XMLStreamWriter xml, String element, String value)
            throws XMLStreamException {
        xml.writeStartElement(element);
        if (value.indexOf('\r') < 0 && CdsExportXmlText.carried(value)) {
            xml.writeCharacters(value);
        } else {
            // XML parsers normalize CR. Charset encoders replace unpaired surrogates. Copy the
            // original UTF-16 code units in big-endian order, without a byte order mark. Each
            // full block has a multiple of three bytes, so only the last can have Base64 padding.
            xml.writeAttribute("encoding", "base64-utf16be");
            for (int start = 0; start < value.length(); ) {
                int end = start + Math.min(3072, value.length() - start);
                byte[] units = new byte[(end - start) * Character.BYTES];
                ByteBuffer.wrap(units).asCharBuffer().put(value, start, end);
                xml.writeCharacters(Base64.getEncoder().encodeToString(units));
                start = end;
            }
        }
        xml.writeEndElement();
    }
}
