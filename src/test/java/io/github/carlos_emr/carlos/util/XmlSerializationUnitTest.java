/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.util;

import java.util.Set;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapEnvelopeCodec;
import io.github.carlos_emr.carlos.messenger.docxfer.send.MsgSendDocument;
import io.github.carlos_emr.carlos.messenger.docxfer.util.MsgCommxml;
import io.github.carlos_emr.carlos.messenger.util.Msgxml;
import io.github.carlos_emr.carlos.prescript.util.xml;
import javax.xml.transform.TransformerException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/** Exact persisted and transmitted XML from the release/2026.08 helpers (#7429). */
@Tag("unit")
class XmlSerializationUnitTest {
    private static final String XML = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>";
    private static final String VALUE = "\"&<>'\r\n\té😀";
    private static final String TEXT = "\"&amp;&lt;&gt;'&#xD;\n\té😀";
    private static final String ATTRIBUTE = "&#34;&amp;&lt;&gt;'&#xD;&#xA;&#x9;é😀";

    @Test
    void shouldPreserveLabUploadResponses_forBothJurisdictions() {
        // ON writes outcome alone. ALL appends audit to the same document.
        for (String outcome : new String[]{"uploaded", "accessDenied", "", VALUE, "a\0b\013c\fd"}) {
            Document doc = UtilXML.newDocument();
            Element root = UtilXML.addNode(doc, "labUploadResult");
            UtilXML.addNode(root, "outcome", outcome);
            String text = switch (outcome) {
                case VALUE -> TEXT;
                case "a\0b\013c\fd" -> "ab&#xb;c&#xc;d";
                default -> outcome;
            };
            String start = XML + "<labUploadResult><outcome>" + text + "</outcome>";
            assertThat(UtilXML.toXML(doc)).isEqualTo(start + "</labUploadResult>");
            UtilXML.addNode(root, "audit", "success");
            assertThat(UtilXML.toXML(doc)).isEqualTo(start + "<audit>success</audit></labUploadResult>");
        }
    }

    @Test
    void shouldPreserveImmunizationSchedule_withEmbeddedElement() {
        Document doc = UtilXML.newDocument();
        Element row = UtilXML.addNode(doc, "row", "prefix");
        Element comments = UtilXML.addNode(row, "comments", VALUE);
        comments.appendChild(doc.createCDATASection("<&>"));
        UtilXML.addNode(row, "empty", "");
        UtilXML.addNode(row, "missing");
        String child = "<comments>" + TEXT + "&lt;&amp;&gt;</comments>";
        assertThat(UtilXML.toXML(doc)).isEqualTo(XML + "<row>prefix" + child + "<empty></empty><missing/></row>");
        assertThat(UtilXML.getText(row)).isEqualTo("prefix" + XML + child + XML + "<empty></empty>" + XML + "<missing/>");
    }

    @Test
    void shouldDistinguishEmptyComments_fromUnsupportedEmbeddedMarkup() {
        Document doc = UtilXML.parseXML("<row><comments>before<html><b>value</b></html>after</comments>"
                + "<comments/><comments>ordinary</comments><comments><![CDATA[legacy]]></comments></row>");
        var fields = doc.getElementsByTagName("comments");
        assertThat(UtilXML.getEditableText(fields.item(0))).isEmpty();
        assertThat(UtilXML.getText(fields.item(0))).isEqualTo("beforevalueafter");
        assertThat(UtilXML.getEditableText(fields.item(1))).contains("");
        assertThat(UtilXML.getEditableText(fields.item(2))).contains("ordinary");
        assertThat(UtilXML.getEditableText(fields.item(3))).isEmpty();
    }

    @Test
    void shouldKeepNamespacedHtmlEditable_whenReadingScheduleComments() {
        for (String ns : new String[]{"urn:medical", "http://www.w3.org/1999/xhtml"}) {
            String child = "<html xmlns=\"" + ns + "\">value &amp; text</html>";
            String schedule = "<row><comments>before" + child + "after</comments></row>";
            Document doc = UtilXML.parseXML(schedule);
            assertThat(UtilXML.getEditableText(doc.getElementsByTagName("comments").item(0)))
                    .contains("before" + XML + child + "after");
            assertThat(UtilXML.toXML(doc)).isEqualTo(XML + schedule);
        }
    }

    @Test
    void shouldPreserveMessengerXml_forAddressBookAttachmentAndQuery() {
        Document doc = UtilXML.newDocument();
        Element book = doc.createElement("addressBook");
        Element address = MsgCommxml.addNode(MsgCommxml.addNode(book, "group"), "address");
        address.setAttribute("id", "7");
        address.setAttribute("desc", VALUE);
        assertThat(MsgCommxml.toXML(book)).isEqualTo(XML + "<addressBook><group><address desc=\""
                + ATTRIBUTE + "\" id=\"7\"/></group></addressBook>");

        Document attachment = new MsgSendDocument().keep(
                "<root><table><item itemId='1'/><item itemId='2'>é &amp; 😀</item></table></root>", Set.of("2"));
        assertThat(MsgCommxml.toXML(attachment)).isEqualTo(
                XML + "<root><table><item itemId=\"2\">é &amp; 😀</item></table></root>");

        Element query = MsgCommxml.addNode(doc, "root");
        MsgCommxml.addNode(query, "item").setAttribute("value", VALUE);
        assertThat(MsgCommxml.toXML(query)).isEqualTo(XML + "<root><item value=\"" + ATTRIBUTE + "\"/></root>");
    }

    @Test
    void shouldKeepTheMessengerAndPrescriptionFormats_whenUsingLegacyEntryPoints() {
        Document message = Msgxml.newDocument();
        Msgxml.addNode(message, "message", VALUE);
        assertThat(Msgxml.toXML(message)).isEqualTo(XML + "<message>" + TEXT + "</message>");

        Document prescription = xml.newDocument();
        xml.addNode(prescription, "drug").setAttribute("name", VALUE);
        assertThat(xml.toXML(prescription)).isEqualTo(XML + "<drug name=\"" + ATTRIBUTE + "\"/>");
    }

    @Test
    void shouldPreserveOlisNamespaces_forUtf8Payload() {
        Document doc = UtilXML.newDocument();
        Element envelope = doc.createElementNS("urn:soap", "s:Envelope");
        doc.appendChild(envelope);
        Element payload = doc.createElementNS("urn:hial", "h:Payload");
        envelope.appendChild(payload);
        payload.setTextContent(VALUE);
        assertThat(OlisSoapEnvelopeCodec.serializeDocument(doc)).isEqualTo((XML
                + "<s:Envelope xmlns:s=\"urn:soap\"><h:Payload xmlns:h=\"urn:hial\">" + TEXT
                + "</h:Payload></s:Envelope>").getBytes(UTF_8));
    }

    @Test
    void shouldReportAnOlisSerializationError_whenPayloadCannotBeEncoded() {
        Document doc = UtilXML.newDocument();
        UtilXML.addNode(doc, "Payload", "fake-value\ud800");
        assertThatThrownBy(() -> OlisSoapEnvelopeCodec.serializeDocument(doc))
                .isInstanceOfSatisfying(OlisTransportException.class, error -> {
                    assertThat(error.getErrorCategory()).isEqualTo("SOAP_XML_SERIALIZE_ERROR");
                    assertThat(error.getDiagnosticCode()).isEqualTo("XML_SERIALIZE_ERROR");
                    assertThat(error).hasCauseInstanceOf(TransformerException.class)
                            .hasMessageNotContaining("fake-value");
                });
    }

    @Test
    void shouldPreserveLoneSurrogates_whenSerializingWriterTextAndAttributes() {
        Document doc = UtilXML.newDocument();
        Element root = UtilXML.addNode(doc, "r", "a\ud800b");
        root.setAttribute("v", "a\ud800b");
        assertThat(UtilXML.toXML(doc)).isEqualTo(XML + "<r v=\"a\u2462\">a\ud800b</r>");

        Document invalidAttr = UtilXML.newDocument();
        Element bad = UtilXML.addNode(invalidAttr, "r");
        bad.setAttribute("v", "\udbff\uffff");
        assertThat(UtilXML.toXML(invalidAttr)).isEmpty();
    }
}
