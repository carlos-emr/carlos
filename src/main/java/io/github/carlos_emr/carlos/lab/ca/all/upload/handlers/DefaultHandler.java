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


/*
 * DefaultHandler.java
 *
 * Created on May 23, 2007, 4:30 PM
 *
 * To change this template, choose Tools | Template Manager
 * and open the template in the editor.
 */
package io.github.carlos_emr.carlos.lab.ca.all.upload.handlers;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

import io.github.carlos_emr.CarlosProperties;

import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import io.github.carlos_emr.carlos.integration.hl7.handlers.PhsStarHandlerFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RepeatedLabReport;
import io.github.carlos_emr.carlos.lab.ca.all.util.LabFileText;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class DefaultHandler implements MessageHandler {
    Logger logger = MiscUtils.getLogger();
    String hl7Type = null;

    /** XML turns a line break into a line feed, but keeps an escaped carriage return, HL7's own line end. */
    private static final Pattern PATIENT_SEGMENT = Pattern.compile("[\\r\\n]PID\\|");

    public DefaultHandler() {
        logger.warn("DefaultHandler: Created DefaultHandler instance with null hl7Type");
    }

    String getHl7Type() {
        logger.debug("DefaultHandler.getHl7Type: Returning hl7Type = {}", LogSafe.sanitize(hl7Type));
        return hl7Type;
    }

    @Override
    public String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr) {
        throw new IllegalStateException("MessageUploader must be supplied");
    }

    @Override
    public String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr,
                        MessageUploader messageUploader, RepeatedLabReport repeatedLabReport,
                        PhsStarHandlerFactory phsStarHandlerFactory) {
        logger.info("DefaultHandler.parse: fileId=");
        Document xmlDoc = getXML(fileName);

        /*
         *  If the message is in xml format parse through all the nodes looking for
         *  data that contains a pid segment
         */
        if (xmlDoc != null) {
            String hl7Body = null;
            int msgCount = 0;
            try {
                NodeList allNodes = xmlDoc.getElementsByTagNameNS("*", "*");
                for (int i = 0; i < allNodes.getLength(); i++) {
                    // Only leaf elements: a wrapper element repeats or encloses child elements,
                    // while pretty-printed CDATA and comment-prefixed leaves split text across sibling nodes.
                    Node element = allNodes.item(i);
                    boolean hasChildElement = false;
                    StringBuilder textBuilder = new StringBuilder();
                    for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
                        short nodeType = child.getNodeType();
                        if (nodeType == Node.ELEMENT_NODE) {
                            hasChildElement = true;
                            break;
                        }
                        if (nodeType == Node.TEXT_NODE || nodeType == Node.CDATA_SECTION_NODE) {
                            String value = child.getNodeValue();
                            if (value != null) {
                                textBuilder.append(value);
                            }
                        }
                    }
                    if (hasChildElement) {
                        continue;
                    }
                    hl7Body = textBuilder.toString().trim();

                    if (PATIENT_SEGMENT.matcher(hl7Body).find()) {
                        msgCount++;
                        String typeToUse = typeToFile(serviceName);
                        logger.debug("using xml HL7 Type {}", LogSafe.sanitize(typeToUse));
                        messageUploader.routeReport(loggedInInfo, serviceName, typeToUse, hl7Body, fileId);
                    }
                }
            } catch (Exception e) {
                messageUploader.clean(fileId);
                logger.error("ERROR: {}", LogSafe.exceptionTrace(e));
                return null;
            }
            if (msgCount == 0) {
                // Accepting it would record the file as uploaded although no lab was stored.
                logger.error("The uploaded XML file holds no lab message");
                return null;
            }
        } else {
            int i = 0;
            try {
                ArrayList<String> messages = Utilities.separateMessages(fileName);
                for (i = 0; i < messages.size(); i++) {
                    String msg = messages.get(i);
                    String typeToUse = typeToFile(serviceName);
                    logger.info("using HL7 Type {} (serviceName: {})",
                            LogSafe.sanitize(typeToUse),
                            LogSafe.sanitize(serviceName)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
                    messageUploader.routeReport(loggedInInfo, serviceName, typeToUse, msg, fileId);
                }
            } catch (Exception e) {
                messageUploader.clean(fileId);
                logger.error("ERROR: {}", LogSafe.exceptionTrace(e));
                return null;
            }
        }
        return ("success");
    }

    /** The type a report is stored under, which must not be empty: this reader's own, or the name of the sender. */
    private String typeToFile(String serviceName) {
        String ownType = getHl7Type();
        return ownType != null ? ownType : serviceName;
    }

    /*
     *  Return the message as an xml document if it is in the xml format
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    private Document getXML(String fileName) {
        try {
            File file = PathValidationUtils.validateExistingDocumentPath(fileName);

            // Validate the file is within the expected document directory
            CarlosProperties props = CarlosProperties.getInstance();
            String documentDir = props.getProperty("DOCUMENT_DIR");
            if (documentDir == null || documentDir.trim().isEmpty()) {
                logger.error("DOCUMENT_DIR is not configured while parsing XML file");
                return null;
            }
            File docDir = PathValidationUtils.validateConfiguredDirectory(documentDir, "DOCUMENT_DIR");
            file = PathValidationUtils.validateExistingPath(file, docDir);

            // Ensure the file exists and is a regular file
            if (!file.exists() || !file.isFile()) {
                logger.error("File does not exist or is not a regular file");
                return null;
            }

            DocumentBuilderFactory factory = XmlUtils.createSecureDocumentBuilderFactory();
            Document doc = factory.newDocumentBuilder().parse(file);
            return (doc);

        } catch (SecurityException e) {
            logger.error("Path traversal attempt detected while parsing XML file: {}", LogSafe.exceptionTrace(e));
            return null;
        } catch (Exception e) {
            logger.error("Error parsing XML file: {}", LogSafe.exceptionTrace(e));
            return (null);
        }
    }


    //TODO: Dont think this needs to be in this class.  Better as a util method
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public String readTextFile(String fullPathFilename) throws IOException {
        File file;
        try {
            file = PathValidationUtils.validateExistingDocumentPath(fullPathFilename);
        } catch (SecurityException e) {
            throw new IOException("Path traversal attempt detected", e);
        }

        if (!file.exists() || !file.isFile()) {
            throw new IOException("File does not exist or is not a regular file");
        }

        // No second containment check here: validateExistingDocumentPath() above already requires a
        // configured DOCUMENT_DIR and proves containment against it. Re-checking added no coverage
        // and could throw an unchecked SecurityException out of a method that declares only
        // IOException, leaving callers with two different failure types for the same rejection.

        return LabFileText.read(file);
    }

}
