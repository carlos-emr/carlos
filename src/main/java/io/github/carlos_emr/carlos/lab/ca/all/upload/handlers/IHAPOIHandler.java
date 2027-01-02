/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.lab.ca.all.upload.handlers;


import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.StringJoiner;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;


import io.github.carlos_emr.carlos.integration.hl7.handlers.PhsStarHandlerFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RepeatedLabReport;
import io.github.carlos_emr.carlos.lab.ca.all.util.LabFileText;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class IHAPOIHandler implements MessageHandler {

    public final String HL7_FORMAT = "IHAPOI";

    Logger logger = MiscUtils.getLogger();
    private final String XML_PATTERN = "<";
    private final String MESSAGE_ID_NODE_NAME = "msgId";
    private final String SUCCESS = "success:";

    /** Names the part of the file that was refused; fixed text, never message content. */
    private String rejectionReason;

    @Override
    public String getRejectionReason() {
        return rejectionReason;
    }

    /**
     * Imports every message of an IHAPOI file, or none of them.
     *
     * <p>Every upload entry point runs this inside {@code FileUploadCheck.storeIfNew}'s transaction,
     * which commits the file's checksum with whatever the handler stored and rolls both back when the
     * handler returns {@code null}. A file whose second message failed used to come back as
     * {@code "success:a,fail:b"}: the caller committed it, so the first message was filed, the checksum
     * was recorded and a re-send of the corrected file was refused as already uploaded, while the
     * failed message was never stored (#7113). Any failed message now rejects the whole file, so a
     * corrected re-send imports it in full; {@link #getRejectionReason()} names the message by its
     * position in the file. So does a file in which a message repeats an earlier message's id (or two
     * messages carry none): only one body per id could be routed, so the other would be lost.</p>
     *
     * @return {@code "success:<msgId>"} for each message, comma separated, when every message was
     *         stored; {@code null} when the file could not be read or any message failed
     */
    @Override
    public String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr) {
        throw new IllegalStateException("MessageUploader must be supplied");
    }

    @Override
    public String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr,
                        MessageUploader messageUploader, RepeatedLabReport repeatedLabReport,
                        PhsStarHandlerFactory phsStarHandlerFactory) {
        rejectionReason = "Invalid IHAPOI file.";

        Map<String, String> hl7BodyMap;
        try {
            // Validate the file path to prevent path traversal attacks
            File file = validateAndGetFile(fileName);
            try (FileInputStream is = new FileInputStream(file)) {
                hl7BodyMap = parse(is);
            }
        } catch (DuplicateMessageIdException e) {
            rejectionReason = e.getMessage();
            logger.error("IHAPOI file rejected: {}", rejectionReason);
            return null;
        } catch (ExceptionInInitializerError | Exception e) {
            logger.error("Could not read IHAPOI file: {}", LogSafe.exceptionTrace(e));
            return null;
        }
        if (hl7BodyMap == null || hl7BodyMap.isEmpty()) {
            logger.error("IHAPOI file holds no messages");
            return null;
        }

        StringJoiner result = new StringJoiner(",");
        int count = 0;
        try {
            for (Map.Entry<String, String> message : hl7BodyMap.entrySet()) {
                count++;
                rejectionReason = "IHAPOI message " + count + " could not be imported.";
                String audit = messageUploader.routeReport(loggedInInfo, serviceName, HL7_FORMAT, message.getValue(), fileId);
                if (audit == null || audit.isEmpty()) {
                    logger.error("IHAPOI message {} was not stored; rejecting the file", count);
                    return null;
                }
                result.add(SUCCESS + message.getKey());
            }
        } catch (ExceptionInInitializerError | Exception e) {
            // The enclosing upload transaction rolls back the messages already stored and the checksum.
            logger.error("Could not import IHAPOI message {}: {}", count, LogSafe.exceptionTrace(e));
            return null;
        }

        rejectionReason = null;
        return result.toString();
    }

    public Map<String, String> parse(InputStream is) throws ParserConfigurationException, SAXException, IOException {
        return textOrXml(is);
    }

    private Map<String, String> textOrXml(InputStream is) throws ParserConfigurationException, SAXException, IOException {

        ByteArrayInputStream bais = null;
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        is.transferTo(baos);
        byte[] bytes = baos.toByteArray();
        // Good enough to tell XML from text. An XML file names its own character set.
        String hl7Body = new String(bytes, StandardCharsets.UTF_8).trim();
        Map<String, String> hl7BodyMap = null;

        if (hl7Body != null && hl7Body.length() > 0) {

            if (hl7Body.startsWith(XML_PATTERN)) {
                bais = new ByteArrayInputStream(bytes);
                bais.reset();
                hl7BodyMap = parseXml(bais);
            } else {
                hl7BodyMap = parseText(LabFileText.decode(bytes).trim());
            }

        }

        if (baos != null) {
            baos.close();
        }

        if (bais != null) {
            bais.close();
        }

        return hl7BodyMap;
    }

    protected Map<String, String> parseXml(InputStream is) throws ParserConfigurationException, SAXException, IOException {

        Element messageSpec = null;
        Element messagesElement = null;
        NodeList messagesNode = null;

        Map<String, String> hl7BodyMap = null;
        DocumentBuilderFactory docFactory = XmlUtils.createSecureDocumentBuilderFactory();
        docFactory.setNamespaceAware(true);
        DocumentBuilder docBuilder = docFactory.newDocumentBuilder();
        Document doc = docBuilder.parse(is);

        if (doc != null) {
            messageSpec = doc.getDocumentElement();
        }

        if (messageSpec != null && messageSpec.hasChildNodes()) {
            messageSpec.normalize();
            messagesNode = messageSpec.getChildNodes();
            for (int i = 0; i < messagesNode.getLength(); i++) {
                if (messagesNode.item(i) instanceof Element) {
                    messagesElement = (Element) messagesNode.item(i);
                    break;
                }
            }
        }

        if (messagesElement != null && messagesElement.hasChildNodes()) {
            messagesNode = messagesElement.getChildNodes();
        }

        if (messagesNode.getLength() > 0) {
            for (int i = 0; i < messagesNode.getLength(); i++) {

                if (hl7BodyMap == null) {
                    // Insertion order, so a rejection names the message by its place in the file.
                    hl7BodyMap = new LinkedHashMap<String, String>();
                }

                if (messagesNode.item(i) instanceof Element) {
                    Element messageNode = (Element) messagesNode.item(i);
                    // Keyed by id: a second body under one id would replace the first, which would
                    // then be neither stored nor reported, so the file is refused instead.
                    String messageId = getMessageId(messageNode);
                    if (hl7BodyMap.putIfAbsent(messageId, messageNode.getTextContent()) != null) {
                        throw new DuplicateMessageIdException(hl7BodyMap.size() + 1, messageId.isEmpty());
                    }
                }
            }
        }

        return hl7BodyMap;
    }

    private Map<String, String> parseText(String hl7Body) {

        // anymore division and pre-parsing should be done here.
        // so far, only one body per string is expected.
        HashMap<String, String> hl7BodyMap = new HashMap<String, String>();
        hl7BodyMap.put("0", hl7Body);
        return hl7BodyMap;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String getMessageId(Element element) {

        NamedNodeMap nodeAttributes = element.getAttributes();
        String messageId = "";

        if (nodeAttributes != null) {
            for (int i = 0; i < nodeAttributes.getLength(); i++) {
                Node attribute = nodeAttributes.item(i);
                String attributeName = attribute.getNodeName();
                if (MESSAGE_ID_NODE_NAME.equalsIgnoreCase(attributeName)) {
                    messageId = attribute.getNodeValue();
                }
            }
        }

        return messageId;
    }
    
    /**
     * Validates and returns a File object for the given fileName.
     * Prevents path traversal attacks by ensuring the file is within the allowed document directory.
     * 
     * @param fileName the file path to validate
     * @return a validated File object
     * @throws IOException if the file path is invalid or attempts path traversal
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    private File validateAndGetFile(String fileName) throws IOException {
        if (fileName == null || fileName.isEmpty()) {
            throw new IllegalArgumentException("File name cannot be null or empty");
        }
        
        File file;
        try {
            file = PathValidationUtils.validateExistingDocumentPath(fileName);
        } catch (SecurityException documentPathFailure) {
            try {
                file = PathValidationUtils.validateUpload(new File(fileName));
            } catch (SecurityException uploadPathFailure) {
                logger.error("Path traversal attempt detected");
                throw new IllegalArgumentException("Invalid file path - access denied", uploadPathFailure);
            }
        }
        
        // Ensure the file exists and is readable
        if (!file.exists()) {
            throw new IOException("File not found");
        }
        
        if (!file.canRead()) {
            throw new IOException("File cannot be read");
        }
        
        return file;
    }

    /** Report only the message position, never the message ID or contents. */
    static final class DuplicateMessageIdException extends IOException {
        private static final long serialVersionUID = 1L;

        DuplicateMessageIdException(int position, boolean missingId) {
            super("IHAPOI message " + position + (missingId
                    ? " has no msgId, and an earlier message in the file also has none."
                    : " repeats the message id of an earlier message in the file."));
        }
    }
}
