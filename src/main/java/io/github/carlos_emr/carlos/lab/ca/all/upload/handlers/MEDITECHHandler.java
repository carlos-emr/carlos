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

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.xml.parsers.ParserConfigurationException;

import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.xml.sax.SAXException;


import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.util.LabFileText;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class MEDITECHHandler implements MessageHandler {

    private static final Logger logger = MiscUtils.getLogger();
    private static final int MAX_BATCH_BYTES = 20 * 1024 * 1024;
    private static final int MAX_REPORTS = 1_000;
    private static final int MAX_ENVELOPE_DEPTH = 64;

    @Override
    public String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr) {

        List<String> hl7BodyList = null;
        String success = "success";

        try {
            // Validate the file path to prevent path traversal attacks
            File file = validateAndGetFile(fileName);
            
            try (FileInputStream is = new FileInputStream(file)) {
                hl7BodyList = parse(is);
            }
            int index = 0;
            while ("success".equals(success) && index < hl7BodyList.size()) {
                success = MessageUploader.routeReport(loggedInInfo, serviceName, "MEDITECH", hl7BodyList.get(index), fileId);
                index++;
            }

            if (success != null && success.isEmpty()) {
                success = null;
            }

        } catch (Exception e) {
            success = null;
            logger.error("Could not upload MEDITECH message: {}", LogSafe.exceptionTrace(e));
        } finally {
            if (success == null) {
                logger.error("Cleaning up MessageUploader file.");
                MessageUploader.clean(fileId);
            }
        }

        return success;

    }

    public List<String> parse(InputStream is) throws ParserConfigurationException, SAXException, IOException {
        return textOrXml(is);
    }

    private List<String> textOrXml(InputStream is) throws ParserConfigurationException, SAXException, IOException {


        String hl7Body = getString(is).trim();
        List<String> hl7BodyList = null;

        if (hl7Body != null && hl7Body.length() > 0) {

            // Inspect the opening character and leave XML syntax to the secure parser.
            if (hl7Body.stripLeading().startsWith("<")) {
                hl7BodyList = parseXml(hl7Body);
            } else {
                hl7BodyList = parseText(hl7Body);
            }

        }

        return hl7BodyList;
    }

    private List<String> parseXml(String hl7Body) throws ParserConfigurationException, SAXException, IOException {

        ReportCollector collector = new ReportCollector();
        XmlUtils.createSecureSAXParserFactory().newSAXParser().parse(
                new org.xml.sax.InputSource(new java.io.StringReader(hl7Body)), collector);
        if (collector.reports.isEmpty()) throw new SAXException("Missing MEDITECH report");
        return collector.reports;
    }

    /** Collect message elements or, for legacy envelopes, their unnamed top-level payloads.
     * The caller routes only after the entire bounded batch has been accepted. */
    private static final class ReportCollector extends org.xml.sax.helpers.DefaultHandler {
        private final List<String> reports = new ArrayList<>();
        private final StringBuilder text = new StringBuilder();
        private int depth;
        private int payloadDepth;
        private boolean named;

        @Override
        public void startElement(String uri, String local, String name, org.xml.sax.Attributes attributes)
                throws SAXException {
            if (++depth > MAX_ENVELOPE_DEPTH) throw new SAXException("MEDITECH envelope too deep");
            if ("message".equals(name) || "message".equals(local)) {
                if (named && payloadDepth != 0) throw new SAXException("Nested MEDITECH message");
                if (!named) {
                    reports.clear();
                    named = true;
                }
            } else if (named || depth != 2) {
                return;
            }
            if (reports.size() >= MAX_REPORTS) throw new SAXException("Too many MEDITECH reports");
            payloadDepth = depth;
            text.setLength(0);
        }

        @Override
        public void characters(char[] characters, int start, int length) throws SAXException {
            if (payloadDepth == 0) return;
            if (length > MAX_BATCH_BYTES - text.length()) throw new SAXException("MEDITECH report too large");
            text.append(characters, start, length);
        }

        @Override
        public void endElement(String uri, String local, String name) throws SAXException {
            if (depth-- != payloadDepth) return;
            String report = text.toString().strip();
            if (report.isEmpty()) throw new SAXException("Empty MEDITECH report");
            reports.add(report);
            payloadDepth = 0;
        }
    }

    private List<String> parseText(String hl7Body) {

        // anymore division and pre-parsing should be done here.
        // so far, only one body per string is expected.
        String[] hl7BodyList = new String[]{hl7Body};
        return Arrays.asList(hl7BodyList);
    }

    private String getString(InputStream is) throws IOException {
        try (is) {
            byte[] bytes = is.readNBytes(MAX_BATCH_BYTES + 1);
            if (bytes.length > MAX_BATCH_BYTES) throw new IOException("MEDITECH batch too large");
            return LabFileText.decode(bytes);
        }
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

}
