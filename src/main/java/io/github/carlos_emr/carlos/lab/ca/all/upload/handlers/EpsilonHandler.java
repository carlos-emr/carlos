/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.lab.ca.all.upload.handlers;

import java.util.ArrayList;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.integration.hl7.handlers.PhsStarHandlerFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RepeatedLabReport;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;

public class EpsilonHandler implements MessageHandler {

    private static Logger logger = MiscUtils.getLogger();

    /*
    @SuppressWarnings("unchecked")
    public String parse(String fileName, int fileId) {

        Utilities u = new Utilities();
        MessageUploader uploader = new MessageUploader();
        int i = 0;
        try {
            ArrayList messages = u.separateMessages(fileName);
            for (i = 0; i < messages.size(); i++) {

                String msg = (String) messages.get(i);
                uploader.routeReport("Epsilon", msg, fileId);

            }
        } catch (Exception e) {
            uploader.clean(fileId);
            logger.error("Could not upload message: {}", LogSafe.exceptionTrace(e));
            return null;
        }
        return ("success");

    }
    */
    @Override
    public String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr) {
        throw new IllegalStateException("MessageUploader must be supplied");
    }

    @Override
    public String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr,
                        MessageUploader messageUploader, RepeatedLabReport repeatedLabReport,
                        PhsStarHandlerFactory phsStarHandlerFactory) {
        int i = 0;
        try {

            StringBuilder audit = new StringBuilder();
            ArrayList<String> messages = Utilities.separateMessages(fileName);
            for (i = 0; i < messages.size(); i++) {

                String msg = messages.get(i);
                String auditLine = messageUploader.routeReport(loggedInInfo, serviceName, "EPSILON", msg, fileId) + "\n";
                audit.append(auditLine);

            }
            logger.debug("Parsed OK");

            return (audit.toString());

        } catch (Exception e) {
            messageUploader.clean(fileId);
            logger.error("Could not parse message: {}", LogSafe.exceptionTrace(e));
            return null;
        }
    }
}
