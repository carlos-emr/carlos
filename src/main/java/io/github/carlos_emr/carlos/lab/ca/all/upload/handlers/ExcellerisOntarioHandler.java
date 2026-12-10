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

package io.github.carlos_emr.carlos.lab.ca.all.upload.handlers;

import io.github.carlos_emr.carlos.utility.LogSafe;

import java.io.File;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.Element;

import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RouteReportResults;
import io.github.carlos_emr.CarlosProperties;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;


public class ExcellerisOntarioHandler implements MessageHandler {

    private static final Logger logger = MiscUtils.getLogger();

    private Integer labNo;
    private String rejectionReason;

    @Override
    public String getRejectionReason() {
        return rejectionReason;
    }

	@Override
	public Integer getLastLabNo() {
		return labNo;
	}

    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr) {
        labNo = null;
        rejectionReason = "Invalid ExcellerisON message envelope.";
        Document doc;
        try {
            // Validate the file path to prevent path traversal attacks
            // First check if fileName is null or empty
            if (fileName == null || fileName.trim().isEmpty()) {
                logger.error("Invalid file name: null or empty");
                return null;
            }
            
            // Get expected document directory for validation
            CarlosProperties props = CarlosProperties.getInstance();
            String documentDir = props.getProperty("DOCUMENT_DIR");
            if (documentDir == null || documentDir.isEmpty()) {
                logger.error("DOCUMENT_DIR property not configured");
                return null;
            }
            
            // Use PathValidationUtils for validation
            File docDir = new File(documentDir).getCanonicalFile();
            if (!docDir.exists() || !docDir.isDirectory()) {
                logger.error("Document directory does not exist or is not a directory");
                return null;
            }

            File file;
            try {
                file = PathValidationUtils.validateExistingPath(fileName, docDir);
            } catch (SecurityException e) {
                logger.error("Attempted path traversal detected - file outside document directory");
                return null;
            }

            // Now safe to check if file exists and is a regular file
            if (!file.exists()) {
                logger.error("File does not exist");
                return null;
            }

            if (!file.isFile()) {
                logger.error("Path is not a regular file");
                return null;
            }

            // Ensure file is readable
            if (!file.canRead()) {
                logger.error("File is not readable");
                return null;
            }
            
            DocumentBuilderFactory docFactory = XmlUtils.createSecureDocumentBuilderFactory();
            DocumentBuilder docBuilder = docFactory.newDocumentBuilder();
            // Use the validated file object - safe after all validation checks
            doc = docBuilder.parse(file);
        } catch (ParserConfigurationException e) {
            logger.error("XML parser configuration error: {}", LogSafe.exceptionTrace(e));
            return null;
        } catch (Exception e) {
            logger.error("Could not parse Excelleris ON message: {}", LogSafe.exceptionTrace(e));
            return null;
        }

        Element envelope = doc.getDocumentElement();
        if (envelope == null || !"HL7Messages".equals(envelope.getTagName())) return null;

        int count = 0;
        Integer last = null;
        try {
            for (Node node = envelope.getFirstChild(); node != null; node = node.getNextSibling()) {
                if (node.getNodeType() == Node.COMMENT_NODE || node.getNodeType() == Node.PROCESSING_INSTRUCTION_NODE
                        || (node.getNodeType() == Node.TEXT_NODE && node.getNodeValue().isBlank())) continue;
                count++;
                rejectionReason = "ExcellerisON message " + count + " could not be imported.";
                if (!(node instanceof Element message) || !"Message".equals(message.getTagName())
                        || message.getElementsByTagName("*").getLength() != 0) return null;
                String body = message.getTextContent();
                if (body.isBlank()) return null;
                RouteReportResults result = new RouteReportResults();
                MessageUploader.routeReport(loggedInInfo, serviceName, "ExcellerisON", body, fileId, result);
                if (result.segmentId <= 0) return null;
                last = result.segmentId;
            }
        } catch (Exception e) {
            logger.error("Could not import ExcellerisON message {}: {}", count, LogSafe.exceptionTrace(e));
            return null;
        }
        // The enclosing upload transaction rolls back all reports and its checksum on rejection.
        if (last == null) return null;
        labNo = last;
        rejectionReason = null;
        return "success";
    }
}
