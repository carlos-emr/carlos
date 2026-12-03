/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;


import io.github.carlos_emr.CarlosProperties;

import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.InboundXmlLimits;
import io.github.carlos_emr.carlos.utility.LogSafe;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class DefaultHandler implements MessageHandler {
    Logger logger = MiscUtils.getLogger();
    String hl7Type = null;

    public DefaultHandler() {
        logger.warn("DefaultHandler: Created DefaultHandler instance with null hl7Type");
    }

    String getHl7Type() {
        logger.debug("DefaultHandler.getHl7Type: Returning hl7Type = {}", LogSafe.sanitize(hl7Type));
        return hl7Type;
    }

    public String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr) {
        logger.info("DefaultHandler.parse: fileId=");
        Document xmlDoc;
        try {
            xmlDoc = getXML(fileName);
        } catch (RefusedXmlFile refused) {
            // An XML file past a parser limit is refused whole. Reading it again below as
            // pipe-delimited text would route whatever MSH segments fell out of the markup.
            MessageUploader.clean(fileId);
            return null;
        }

        /*
         *  If the message is in xml format parse through all the nodes looking for
         *  data that contains a pid segment
         */
        if (xmlDoc != null) {
            String hl7Body = null;
            int msgCount = 0;
            try {
                NodeList allNodes = xmlDoc.getElementsByTagNameNS("*", "*");
                for (int i = 1; i < allNodes.getLength(); i++) {
                    hl7Body = allNodes.item(i).getFirstChild().getTextContent();

                    if (hl7Body != null && hl7Body.indexOf("\nPID|") > 0) {
                        msgCount++;
                        String currentHl7Type = getHl7Type();
                        logger.debug("using xml HL7 Type {}", LogSafe.sanitize(currentHl7Type));
                        MessageUploader.routeReport(loggedInInfo, serviceName, currentHl7Type, hl7Body, fileId);
                    }
                }
            } catch (Exception e) {
                MessageUploader.clean(fileId);
                logger.error("ERROR: {}", LogSafe.exceptionTrace(e));
                return null;
            }
        } else {
            int i = 0;
            try {
                ArrayList<String> messages = Utilities.separateMessages(fileName);
                for (i = 0; i < messages.size(); i++) {
                    String msg = messages.get(i);
                    String currentHl7Type = getHl7Type();
                    String typeToUse = currentHl7Type != null ? currentHl7Type : serviceName;
                    logger.info("using HL7 Type {} (original: {}, serviceName: {})",
                            LogSafe.sanitize(typeToUse),
                            LogSafe.sanitize(currentHl7Type),
                            LogSafe.sanitize(serviceName)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
                    MessageUploader.routeReport(loggedInInfo, serviceName, typeToUse, msg, fileId);
                }
            } catch (Exception e) {
                MessageUploader.clean(fileId);
                logger.error("ERROR: {}", LogSafe.exceptionTrace(e));
                return null;
            }
        }
        return ("success");
    }


    /*
     *  Return the message as an xml document if it is in the xml format
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    private Document getXML(String fileName) throws RefusedXmlFile {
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

            // Explicit limits (#6494): no cap on escaped characters such as &amp; in messages sent without CDATA.
            Document doc = InboundXmlLimits.newDocumentBuilder(false).parse(file);
            return (doc);

        } catch (SecurityException e) {
            logger.error("Path traversal attempt detected while parsing XML file: {}", LogSafe.exceptionTrace(e));
            return null;
        } catch (Exception e) {
            java.util.Optional<String> limit = InboundXmlLimits.exceededLimit(e);
            if (limit.isPresent()) {
                logger.error("Lab file refused: it exceeds {}: {}", InboundXmlLimits.describe(limit.get()),
                        LogSafe.exceptionTrace(e));
                throw new RefusedXmlFile();
            }
            // Not XML (a pipe-delimited file, say): the caller reads it as text.
            logger.error("Error parsing XML file: {}", LogSafe.exceptionTrace(e));
            return (null);
        }
    }

    /** The file is XML but past an {@link InboundXmlLimits} limit; already logged. */
    private static final class RefusedXmlFile extends Exception {
        private static final long serialVersionUID = 1L;

        RefusedXmlFile() {
            super(null, null, false, false);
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

        StringBuilder sb = new StringBuilder(1024);
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            char[] chars = new char[1024];
            int numRead = 0;
            while ((numRead = reader.read(chars)) > -1) {
                sb.append(chars, 0, numRead);
            }
        }

        return sb.toString();
    }

}
