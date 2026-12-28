/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.xml;

import jakarta.xml.soap.SOAPConstants;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/** SOAP 1.1 permits a single optional Header, then Body, then qualified extensions. */
public final class SoapEnvelopeOrder {
    private SoapEnvelopeOrder() { }

    /**
     * Checks for an optional SOAP 1.1 Header followed by exactly one Body, then only
     * namespace-qualified extensions outside the SOAP 1.1 namespace. Non-whitespace text
     * directly inside the envelope, Header or Body is invalid. The caller must check
     * the envelope element's own QName separately.
     *
     * @param envelope non-null DOM {@link Element} whose children to inspect
     * @return {@code boolean} indicating whether the children follow these rules
     * @throws NullPointerException if the envelope is null
     */
    public static boolean isValid(Element envelope) {
        boolean seenHeader = false;
        boolean seenBody = false;
        for (Node child = envelope.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (!(child instanceof Element element)) {
                if (hasText(child)) return false;
                continue;
            }
            String namespace = element.getNamespaceURI();
            boolean soap = SOAPConstants.URI_NS_SOAP_1_1_ENVELOPE.equals(namespace);
            if (seenBody) {
                if (soap || namespace == null) return false;
                continue;
            } else if (soap && "Body".equals(element.getLocalName())) {
                seenBody = true;
            } else if (!seenHeader && soap && "Header".equals(element.getLocalName())) {
                seenHeader = true;
            } else {
                return false;
            }
            // Character data belongs inside a header entry or payload, never beside it.
            for (Node entry = element.getFirstChild(); entry != null; entry = entry.getNextSibling()) {
                if (hasText(entry)) return false;
            }
        }
        return seenBody;
    }

    private static boolean hasText(Node node) {
        return (node.getNodeType() == Node.TEXT_NODE || node.getNodeType() == Node.CDATA_SECTION_NODE)
                && !node.getNodeValue().trim().isEmpty();
    }
}
