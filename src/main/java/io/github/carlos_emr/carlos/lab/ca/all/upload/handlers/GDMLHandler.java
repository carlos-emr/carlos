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
 * GDMLHandler.java
 *
 * Created on May 23, 2007, 4:32 PM
 *
 * To change this template, choose Tools | Template Manager
 * and open the template in the editor.
 */
package io.github.carlos_emr.carlos.lab.ca.all.upload.handlers;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.integration.hl7.handlers.PhsStarHandlerFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RepeatedLabReport;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RouteReportResults;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;

public class GDMLHandler implements MessageHandler {

    Logger logger = MiscUtils.getLogger();

    private Integer labNo = null;

	@Override
    public Integer getLastLabNo() {
        return labNo;
    }

    @Override
    public String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr) {
        throw new IllegalStateException("MessageUploader must be supplied");
    }

    @Override
    public String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr,
                        MessageUploader messageUploader, RepeatedLabReport repeatedLabReport,
                        PhsStarHandlerFactory phsStarHandlerFactory) {

        int i = 0;
        // The labs this file stored.
        Set<Integer> routed = new LinkedHashSet<>();
        RouteReportResults routeResults;
        try {
            ArrayList<String> messages = Utilities.separateMessages(fileName);
            for (i = 0; i < messages.size(); i++) {

                String msg = messages.get(i);
				/*if(isDuplicate(loggedInInfo, msg)) {
					continue;
				}*/

                routeResults = new RouteReportResults();
                messageUploader.routeReport(loggedInInfo, serviceName, "GDML", msg, fileId, routeResults);

                io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler msgHandler = Factory.getHandler(String.valueOf(routeResults.segmentId));

                if (msgHandler == null) {
                    messageUploader.clean(fileId);
                    logger.error("Saved lab but could not parse base64 value");
                    return null;
                }

                labNo = routeResults.segmentId;
                routed.add(routeResults.segmentId);

            }

            // Since the gdml labs show more than one lab on the same page when grouped
            // by accession number their abnormal status must be updated to reflect the
            // other labs that they are grouped with aswell
            //
            // Exactly the labs this file stored, by their numbers, as for BioTest. This used to
            // read the whole lab index and recheck its first rows, which are the clinic's oldest
            // labs and never the ones just stored; one of those that no longer parsed failed the
            // whole upload.
            HL7Handler.updateLabStatus(routed, true);

            logger.debug("Parsed OK");
        } catch (Exception e) {
            messageUploader.clean(fileId);
            logger.error("Could not upload message: {}", LogSafe.exceptionTrace(e));
            return null;
        }
        return ("success");

    }

}
