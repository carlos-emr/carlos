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

import io.github.carlos_emr.carlos.integration.hl7.handlers.PhsStarHandlerFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RepeatedLabReport;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * @author wrighd
 */
public interface MessageHandler {


    /**
     * The flat file specified by 'fileName' will be parsed and each hl7 message
     * contained within the file will be uploaded to the database seperately.
     * - The messages are usually separated by either MSH segments or PID
     * segments. If they are seperated by PID segments the MSH segment from
     * the beginning of the file must be included at the beginning of each
     * hl7_message.
     * <p>
     * If the hl7 message is a lab and 'io.github.carlos_emr.carlos.lab.ca.all.parsers.XXXXHandler'
     * has been created 'io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader  routeReport("XXXX", hl7_message)'
     * should be used to upload the message to the database.
     * <p>
     * If any exceptions are encountered the method should return 'null'
     * otherwise it should return the String "success"
     */
    public String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr);

    /**
     * Parses an uploaded file using the Spring-managed upload collaborators.
     * Handlers that do not need those collaborators inherit delegation to {@link #parse(LoggedInInfo, String, String, int, String)}.
     *
     * @param loggedInInfo LoggedInInfo uploading caller
     * @param serviceName String upload entry-point name
     * @param fileName String validated path to the uploaded file
     * @param fileId int upload checksum row id
     * @param ipAddr String caller IP address
     * @param messageUploader MessageUploader injected report uploader and cleaner
     * @param repeatedLabReport RepeatedLabReport injected duplicate detector
     * @param phsStarHandlerFactory PhsStarHandlerFactory injected factory for PHS/STAR handlers
     * @return String audit summary or {@code "success"}, or {@code null} when rejected
     */
    default String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr,
                         MessageUploader messageUploader, RepeatedLabReport repeatedLabReport,
                         PhsStarHandlerFactory phsStarHandlerFactory) {
        return parse(loggedInInfo, serviceName, fileName, fileId, ipAddr);
    }

    /** Fixed operator-facing rejection detail, without message content or patient identifiers. */
    default String getRejectionReason() {
        return null;
    }

    /**
     * Whether {@link #parse} returned {@code null} for a file that is in order, because the patient it
     * updates is not on file. Nothing of it was kept, so the same file can be sent again later.
     */
    default boolean isNotApplied() {
        return false;
    }

    default Integer getLastLabNo() {
        return null; // or override in implementing classes as needed
    }

}
