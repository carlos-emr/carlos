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
 * PATHL7Handler.java
 *
 * Created on May 23, 2007, 4:33 PM
 *
 * To change this template, choose Tools | Template Manager
 * and open the template in the editor.
 */
package io.github.carlos_emr.carlos.lab.ca.all.upload.handlers;


import javax.xml.parsers.ParserConfigurationException;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.InboundXmlLimits;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RouteReportResults;
import io.github.carlos_emr.carlos.utility.LogSafe;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * @author wrighd
 */
public class PATHL7Handler implements MessageHandler {

    Logger logger = MiscUtils.getLogger();

	private Integer labNo = null;

	@Override
	public Integer getLastLabNo() {
		return labNo;
	}

    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr) {
    Document doc = null;
        try {
            if (fileName == null || fileName.isBlank()) {
                throw new IllegalArgumentException("Filename cannot be null or empty");
            }

            // Base directory - validate using PathValidationUtils
            String baseDir = CarlosProperties.getInstance().getDocumentDirectory();
            java.io.File baseDirFile = new java.io.File(baseDir);
            java.io.File targetFile = PathValidationUtils.validateExistingPath(fileName, baseDirFile);

            if (!targetFile.exists() || !targetFile.isFile()) {
                logger.error("File does not exist or is not a regular file");
                return null;
            }

            // Explicit limits (#6494): no cap on escaped characters such as &amp;, which a batch of
            // messages sent as escaped text rather than CDATA can carry by the hundred thousand.
            doc = InboundXmlLimits.newDocumentBuilder(false).parse(targetFile);

        } catch (IllegalArgumentException e) {
            logger.error("Invalid file name: {}", LogSafe.exceptionTrace(e));
            return null;
        } catch (ParserConfigurationException e) {
            logger.error("Failed to configure XML parser: {}", LogSafe.exceptionTrace(e));
            return null;
        } catch (Exception e) {
            InboundXmlLimits.exceededLimit(e).ifPresent(limit ->
                    logger.error("PATHL7 lab file refused: it exceeds {}", InboundXmlLimits.describe(limit)));
            logger.error("Could not parse PATHL7 message: {}", LogSafe.exceptionTrace(e));
        }

        if (doc != null) {
            int i = 0;
            try {
                Node messageSpec = doc.getFirstChild();
                NodeList messages = messageSpec.getChildNodes();
                for (i = 0; i < messages.getLength(); i++) {
                    RouteReportResults routeResults = new RouteReportResults();
                    String hl7Body = messages.item(i).getFirstChild().getTextContent();
                    MessageUploader.routeReport(loggedInInfo, serviceName, "PATHL7", hl7Body, fileId, routeResults);
                    labNo = routeResults.segmentId;
                }
            } catch (Exception e) {
                logger.error("Could not upload PATHL7 message: {}", LogSafe.exceptionTrace(e));
                MiscUtils.getLogger().error("Error in Lab #{} in batch file {}", i + 1, LogSafe.sanitize(fileName), e); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
                MessageUploader.clean(fileId);
                return null;
            }
            return "success";
        } else {
            return null;
        }
    }

}
