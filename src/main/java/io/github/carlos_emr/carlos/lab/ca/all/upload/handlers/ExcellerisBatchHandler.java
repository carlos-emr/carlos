/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2001-2002 McMaster University and 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.ca.all.upload.handlers;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;

import org.apache.logging.log4j.Logger;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.integration.hl7.handlers.PhsStarHandlerFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RepeatedLabReport;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RouteReportResults;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;

/** The HL7Messages/Message envelope used by the BC and Ontario Excelleris feeds. */
abstract class ExcellerisBatchHandler implements MessageHandler {
    private static final Logger logger = MiscUtils.getLogger();

    private final String feed;
    private Integer labNo;
    private String rejectionReason;

    ExcellerisBatchHandler(String feed) {
        this.feed = feed;
    }

    abstract String documentDirectory(CarlosProperties properties);

    @Override
    public Integer getLastLabNo() {
        return labNo;
    }

    @Override
    public String getRejectionReason() {
        return rejectionReason;
    }

    @Override
    public String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr) {
        throw new IllegalStateException("MessageUploader must be supplied");
    }

    @Override
    // FindSecBugs PATH_TRAVERSAL_IN: the supplied file must exist inside the configured document directory.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "The file is validated by PathValidationUtils before parsing")
    public String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr,
                        MessageUploader messageUploader, RepeatedLabReport repeatedLabReport,
                        PhsStarHandlerFactory phsStarHandlerFactory) {
        labNo = null;
        rejectionReason = "Invalid " + feed + " message envelope.";
        int count = 0;
        try {
            String directory = documentDirectory(CarlosProperties.getInstance());
            if (fileName == null || fileName.isBlank() || directory == null || directory.isBlank()) return null;
            File file = PathValidationUtils.validateExistingPath(fileName, new File(directory));
            if (!file.isFile() || !file.canRead()) return null;
            Element envelope;
            try (InputStream input = Files.newInputStream(file.toPath())) {
                envelope = XmlUtils.toDocument(input).getDocumentElement();
            }
            if (envelope == null || !"HL7Messages".equals(envelope.getTagName())) return null;

            Integer last = null;
            for (Node node = envelope.getFirstChild(); node != null; node = node.getNextSibling()) {
                if (node.getNodeType() == Node.COMMENT_NODE || node.getNodeType() == Node.PROCESSING_INSTRUCTION_NODE
                        || (node.getNodeType() == Node.TEXT_NODE && node.getNodeValue().isBlank())) continue;
                count++;
                rejectionReason = feed + " message " + count + " could not be imported.";
                if (!(node instanceof Element message) || !"Message".equals(message.getTagName())
                        || message.getElementsByTagName("*").getLength() != 0) return null;
                String body = message.getTextContent().stripLeading();
                if (body.isEmpty()) return null;
                RouteReportResults result = new RouteReportResults();
                messageUploader.routeReport(loggedInInfo, serviceName, feed, body, fileId, result);
                if (result.segmentId <= 0) return null;
                last = result.segmentId;
            }
            // A rejection rolls back the reports and the checksum in the enclosing upload transaction.
            if (last == null) return null;
            labNo = last;
            rejectionReason = null;
            return "success";
        } catch (Exception e) {
            logger.error("Could not import {} batch at message {}: {}", feed, count, LogSafe.exceptionTrace(e));
            return null;
        }
    }
}
