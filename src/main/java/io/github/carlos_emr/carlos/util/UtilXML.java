/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.util;

import java.io.FileNotFoundException;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.io.StringReader;
import java.util.Optional;
import java.util.Properties;
import javax.xml.transform.TransformerException;

import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.utility.xml.DomXml;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.w3c.dom.Text;
import org.xml.sax.InputSource;

public class UtilXML {

    public static Document newDocument() {
        try {
            Document document = XmlUtils.createSecureDocumentBuilderFactory().newDocumentBuilder().newDocument();
            return document;
        } catch (Exception e) {
            Document document1 = null;
            return document1;
        }
    }

    public static Element addNode(Node parentNode, String name) {
        return addNode(parentNode, name, null);
    }

    public static Element addNode(Node parentNode, String name, String value) {
        Element node = null;
        if (parentNode.getNodeType() == 9)
            node = ((Document) parentNode).createElement(name);
        else
            node = parentNode.getOwnerDocument().createElement(name);
        if (value != null)
            node.appendChild(node.getOwnerDocument().createTextNode(value));
        return (Element) parentNode.appendChild(node);
    }

    public static String toXML(Document xmlDoc) {
        return toXML((Node) xmlDoc);
    }

    public static String toXML(Node xmlDoc) {
        try {
            return DomXml.serialize(xmlDoc, false);
        } catch (TransformerException e) {
            MiscUtils.getLogger().error("Unable to serialize XML", e);
            return "";
        }
    }

    public static Document parseXML(String xmlInput) {
        Document document;
        try {
            InputSource is = new InputSource(new StringReader(xmlInput));
            Document doc = XmlUtils.createSecureDocumentBuilderFactory().newDocumentBuilder().parse(is);
            Document document1 = doc;
            return document1;
        } catch (Exception e) {
            document = null;
        }
        return document;
    }

    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    public static Document parseXMLFile(String fileName)
            throws IOException, FileNotFoundException, Exception {
        try (FileReader reader = new FileReader(PathValidationUtils.resolveTrustedPath(new File(fileName)))) {
            InputSource is = new InputSource(reader);
            return XmlUtils.createSecureDocumentBuilderFactory().newDocumentBuilder().parse(is);
        }
    }


    public static String getText(Node node) {
        return getEditableText(node).orElseGet(node::getTextContent);
    }

    /**
     * Returns text and serialized child elements for an editable field. An unsupported
     * child must not turn the entire field into a request to clear the stored value.
     *
     * @param node Node containing the field
     * @return Optional containing the field value, including an intentional empty string,
     *         or empty if the field cannot be represented for editing
     * @since 2026-12-27
     */
    public static Optional<String> getEditableText(Node node) {
        StringBuilder result = new StringBuilder();
        for (Node child = node.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child.getNodeType() == Node.TEXT_NODE) {
                result.append(child.getNodeValue());
            } else if (child.getNodeType() == Node.ELEMENT_NODE) {
                try {
                    result.append(DomXml.serialize(child, false));
                } catch (TransformerException unsupported) {
                    return Optional.empty();
                }
            } else {
                return Optional.empty();
            }
        }
        return Optional.of(result.toString());
    }

    public static void setText(Node node, String text) {
        Text txt = node.getOwnerDocument().createTextNode(text);
        node.appendChild(txt);
        node.normalize();
    }


    static Properties prop = null;

    // name - tagName, value - text
    public static Properties getPropText(Node node) {
        prop = new Properties();
        setPropText(node);
        return prop;
    }

    public static void setPropText(Node node) {
        NodeList list = node.getChildNodes();

        if (list != null) {
            for (int i = 0; i < list.getLength(); i++) {
                setPropText(list.item(i));
            }
        }

        if (node.getNodeType() == Node.TEXT_NODE) {
            prop.setProperty(node.getParentNode().getNodeName(), node.getNodeValue());
        }
    }

    // name - attrName1, value - attrName2
    public static Properties getPropText(Node node, String tagName, String attrName1, String attrName2) {
        prop = new Properties();
        setPropText(node, tagName, attrName1, attrName2);
        return prop;
    }

    public static void setPropText(Node node, String tag, String attr1, String attr2) {
        StringBuilder sb1 = new StringBuilder();
        StringBuilder sb2 = new StringBuilder();

        NodeList list = node.getChildNodes();

        if (list != null) {
            for (int i = 0; i < list.getLength(); i++) {
                setPropText(list.item(i), tag, attr1, attr2);
            }
        }

        if (node.getNodeType() == Node.ELEMENT_NODE) {
            if (node.getNodeName().equals(tag)) {
                NamedNodeMap attrib = node.getAttributes();
                for (int i = 0; i < attrib.getLength(); i++) {
                    Node curAttr = attrib.item(i);
                    if (curAttr.getNodeName().equals(attr1)) sb1 = new StringBuilder(curAttr.getNodeValue());
                    if (curAttr.getNodeName().equals(attr2)) sb2 = new StringBuilder(curAttr.getNodeValue());
                }
                prop.setProperty(sb1.toString(), sb2.toString());
            }
        }
    }

    // name - attrName1, value - text
    public static Properties getPropText(Node node, String tagName, String attrName1) {
        prop = new Properties();
        setPropText(node, tagName, attrName1);
        return prop;
    }

    public static void setPropText(Node node, String tag, String attr1) {
        String attrName = "";
        NodeList list = node.getChildNodes();

        if (list != null) {
            for (int i = 0; i < list.getLength(); i++) {
                setPropText(list.item(i), tag, attr1);
            }
        }

        if (node.getNodeType() == Node.ELEMENT_NODE) {
            if (node.getNodeName().equals(tag)) {
                NamedNodeMap attrib = node.getAttributes();
                for (int i = 0; i < attrib.getLength(); i++) {
                    Node curAttr = attrib.item(i);
                    if (curAttr.getNodeName().equals(attr1)) {
                        attrName = curAttr.getNodeValue();
                        NodeList oldlist = node.getChildNodes();
                        for (int j = 0; j < oldlist.getLength(); j++) {

                            if (oldlist.item(j).getNodeType() == Node.TEXT_NODE) {
                                prop.setProperty(attrName, oldlist.item(j).getNodeValue());
                            }

                        }

                    }
                }
            }
        }
    }

    //get subtag '<tag attr="attr1"> </tag>' xml string
    public static String getNodeXML(Node node, String tag, String attrName, String attr1) {
        String ret = null;
        NodeList list = node.getChildNodes();

        if (list != null) {
            for (int i = 0; i < list.getLength(); i++) {
                ret = getNodeXML(list.item(i), tag, attrName, attr1);
                if (ret != null) return ret;
            }
        }

        if (node.getNodeType() == Node.ELEMENT_NODE) {
            if (node.getNodeName().equals(tag)) {
                NamedNodeMap attrib = node.getAttributes();
                for (int i = 0; i < attrib.getLength(); i++) {
                    Node curAttr = attrib.item(i);
                    if (curAttr.getNodeName().equals(attrName) && curAttr.getNodeValue().equals(attr1)) {
                        ret = toXML(node);
                        break;
                    }
                }
            }
        }
        return ret;
    }
   
   /*Escapes prepared xml, in other words it would escape something like this:
    <query>select * from books where dateEntered >=${BottomDate} and dateEntered<=${TopDate}<query>'
    *escapes '&' and '<'
    *-Paul
   */

    public static String escapeXML(String xml) {
        return escapeUnmatchedTags(xml.replaceAll("&", "&amp;"));
    }

    /** Escapes every {@code <} that begins no tag with a closing tag in the text; {@code &} is left alone. */
    public static String escapeUnmatchedTags(String xml) {
        int pointer1 = 0;
        int pointer2 = 0;
        while ((pointer1 = xml.indexOf("<", pointer1)) != -1) {
            if (xml.charAt(pointer1 + 1) == '/' || xml.charAt(pointer1 + 1) == '?') {
                pointer1++;
                continue;
            }
            pointer2 = xml.indexOf(">", pointer1);
            int nextSpace = xml.indexOf(" ", pointer1);
            if (nextSpace != -1 && nextSpace < pointer2) {
                pointer2 = nextSpace;
            }
            String tag = xml.substring(pointer1, pointer2);
            String closetag = tag.substring(0, 1) + "/" + tag.substring(1);
            closetag += ">";

            if (xml.indexOf(closetag) == -1) {
                xml = xml.substring(0, pointer1) + "&lt;" + xml.substring(pointer1 + 1);

            }
            pointer1++;
        }
        return xml;
    }

    public static String escapeAllXML(String xml) {
        xml = xml.replaceAll("&", "&amp;");
        xml = xml.replaceAll("<", "&lt;");
        return xml;
    }

    //escapes all xml inside and including a certain tag (Good to use before parsing with an XML parser)
    //'tag' parameter must be in the form <mytag>; no attributes;
    //must be a complete tag
    //Example:  <param><attr>hello</attr></param>  -->   &lt;param>&lt;attr>hello&lt;/attr>&lt;/param>
    //-Paul A
    public static String escapeAllXML(String xml, String tag) {
        String closetag = tag.substring(0, 1) + "/" + tag.substring(1);
        String opentag = tag.substring(0, tag.indexOf(">"));
        int pointer1 = 0;
        int pointer2 = 0;
        while ((pointer1 = xml.indexOf(opentag, pointer1)) != -1) {
            char terminationChar = xml.charAt(pointer1 + tag.length() - 1);
            if ((terminationChar != '>') && (terminationChar != ' ')) {
                pointer1++;
                continue;
            }
            //pointer1 = xml.indexOf(">", pointer1);
            pointer2 = xml.indexOf(closetag, pointer1) + closetag.length();
            String innerText = xml.substring(pointer1, pointer2);
            innerText = escapeAllXML(innerText);
            xml = xml.substring(0, pointer1) + innerText + xml.substring(pointer2);
            pointer1++;
        }
        return xml;
    }

    //reverses escapeAllXML()
    //"&amp;" comes last: the text "&lt;" is escaped as "&amp;lt;" and must not come back as "<"
    //Paul A
    public static String unescapeXML(String xml) {
        xml = xml.replaceAll("&lt;", "<");
        xml = xml.replaceAll("&gt;", ">");
        xml = xml.replaceAll("&amp;", "&");
        return xml;
    }

}
