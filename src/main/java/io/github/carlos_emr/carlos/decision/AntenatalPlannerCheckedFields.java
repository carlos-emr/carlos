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
 */
package io.github.carlos_emr.carlos.decision;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import org.apache.logging.log4j.Logger;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Extracts validated checked field IDs from stored antenatal planner XML payloads
 * and serializes them safely as JSON for client-side checkbox restoration.
 *
 * <p>Replaces legacy inline XML-in-JavaScript string interpolation in
 * {@code antenatalplanner.jsp} and {@code antenatalplannerprint.jsp}, eliminating
 * stored XSS when risk or checklist XML elements contain quote or script-breakout
 * sequences.</p>
 *
 * @since 2026-12-04
 */
public final class AntenatalPlannerCheckedFields {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final Pattern SAFE_FIELD_ID = Pattern.compile("^[a-zA-Z0-9_-]+$");
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private AntenatalPlannerCheckedFields() {
        // Utility class
    }

    /**
     * Parses stored antenatal risk and checklist XML fragments using a hardened XML
     * parser and returns the validated element IDs whose element text is non-blank.
     *
     * @param riskContent String the stored XML fragment of risk fields (may be {@code null})
     * @param checklistContent String the stored XML fragment of checklist fields (may be {@code null})
     * @return List&lt;String&gt; validated field element IDs, or an empty list if none or malformed
     * @throws IllegalStateException if configuring the secure XML parser fails
     */
    public static List<String> extractCheckedFieldIds(String riskContent, String checklistContent) {
        try {
            return extractCheckedFieldIds(riskContent, checklistContent, XmlUtils.createSecureDocumentBuilderFactory());
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException("Failed to create secure XML parser for antenatal planner", e);
        }
    }

    // FindSecBugs XXE_DOCUMENT: production callers pass XmlUtils.createSecureDocumentBuilderFactory(), which disables DOCTYPE declarations and external entities.
    @SuppressFBWarnings(value = "XXE_DOCUMENT", justification = "DocumentBuilderFactory is created by XmlUtils.createSecureDocumentBuilderFactory(), which fails closed unless DOCTYPE declarations are disabled and disables external entities")
    static List<String> extractCheckedFieldIds(String riskContent, String checklistContent, DocumentBuilderFactory dbFactory) {
        String combinedXml = "<planner>"
                + (riskContent != null ? riskContent : "")
                + (checklistContent != null ? checklistContent : "")
                + "</planner>";
        try {
            DocumentBuilder db = dbFactory.newDocumentBuilder();
            Document xmlDoc = db.parse(new InputSource(new StringReader(combinedXml)));
            NodeList children = xmlDoc.getDocumentElement().getChildNodes();
            List<String> fieldIds = new ArrayList<>();
            for (int i = 0; i < children.getLength(); i++) {
                Node child = children.item(i);
                if (child.getNodeType() == Node.ELEMENT_NODE) {
                    String nodeName = child.getNodeName();
                    if (SAFE_FIELD_ID.matcher(nodeName).matches()
                            && child.getTextContent() != null
                            && !child.getTextContent().isBlank()) {
                        fieldIds.add(nodeName);
                    }
                }
            }
            return List.copyOf(fieldIds);
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException("Failed to create secure XML parser for antenatal planner", e);
        } catch (SAXException | IOException e) {
            LOGGER.warn("Failed to parse stored antenatal planner XML: {}", LogSafe.sanitize(e.getClass().getSimpleName()));
            return List.of();
        }
    }

    /**
     * Serializes the validated checked field IDs extracted from stored antenatal XML
     * fragments as a JSON array string.
     *
     * @param riskContent String the stored XML fragment of risk fields (may be {@code null})
     * @param checklistContent String the stored XML fragment of checklist fields (may be {@code null})
     * @return String JSON array of validated field IDs (for example {@code ["risk_55"]}), or {@code "[]"}
     * @throws IllegalStateException if configuring the secure XML parser fails
     */
    public static String toJsonArray(String riskContent, String checklistContent) {
        return serializeFieldIds(extractCheckedFieldIds(riskContent, checklistContent), OBJECT_MAPPER);
    }

    static String serializeFieldIds(List<String> fieldIds, ObjectMapper objectMapper) {
        try {
            return objectMapper.writeValueAsString(fieldIds);
        } catch (JsonProcessingException e) {
            LOGGER.warn("Failed to serialize antenatal planner checked field IDs: {}", LogSafe.sanitize(e.getClass().getSimpleName()));
            return "[]";
        }
    }
}
