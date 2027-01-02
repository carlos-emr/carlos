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
 * Modifications by CARLOS Contributors, 2026.
 */


/*
 * HL7Handler
 * Upload handler
 *
 */
package io.github.carlos_emr.carlos.lab.ca.all.upload.handlers;

import java.util.ArrayList;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.integration.hl7.handlers.PhsStarHandlerFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RepeatedLabReport;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;

/**
 *
 */
public class HL7Handler implements MessageHandler {

    Logger logger = MiscUtils.getLogger();

    public HL7Handler() {
        logger.info("NEW HL7Handler UPLOAD HANDLER instance just instantiated. ");
    }

    /**
     * Routes every message and rechecks only identities returned by this upload; any failure cleans the upload.
     * @param loggedInInfo authenticated upload context
     * @param serviceName legacy service label
     * @param fileName uploaded message-file path
     * @param fileId upload/checksum identity used for cleanup
     * @param ipAddr legacy caller address
     * @return success after all messages and rechecks succeed, or null after cleanup on failure
     */
    @Override
    public String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr) {
        throw new IllegalStateException("MessageUploader must be supplied");
    }

    @Override
    public String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr,
                        MessageUploader messageUploader, RepeatedLabReport repeatedLabReport,
                        PhsStarHandlerFactory phsStarHandlerFactory) {
        logger.info("ABOUT TO PARSE!");

        int i = 0;
        try {
            ArrayList<String> messages = Utilities.separateMessages(fileName);
            java.util.Set<Integer> createdIds = new java.util.LinkedHashSet<>();
            for (i = 0; i < messages.size(); i++) {

                String msg = messages.get(i);
                var result = new io.github.carlos_emr.carlos.lab.ca.all.upload.RouteReportResults();
                messageUploader.routeReport(loggedInInfo, "", "HL7", msg, fileId, result);
                if (result.segmentId <= 0) throw new IllegalStateException("Upload did not return a stored report identity");
                createdIds.add(result.segmentId);

            }

            // Since the gdml labs show more than one lab on the same page when
            // grouped
            // by accession number their abnormal status must be updated to
            // reflect the
            // other labs that they are grouped with aswell
            updateLabStatus(createdIds);
            logger.info("Parsed OK");
        } catch (Exception e) {
            messageUploader.clean(fileId);
            logger.error("Could not upload message: {}", LogSafe.exceptionTrace(e));
            return null;
        }
        return ("success");

    }

    /** Rechecks upload-owned identities only; missing data and database retrieval failures propagate to cleanup. */
    static void updateLabStatus(java.util.Set<Integer> ids) {
        updateLabStatus(ids, false);
    }

    static void updateLabStatus(java.util.Set<Integer> ids, boolean reconcileStoredHistory) {
        if (ids.isEmpty()) return;
        Hl7TextInfoDao dao = SpringUtils.getBean(Hl7TextInfoDao.class);
        var messages = SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class);
        for (Integer id : ids) {
            updateLabStatus(id, dao, messages, reconcileStoredHistory);
        }
    }

    /** Loads one uniquely identified report and updates its flag without masking retrieval or parsing failures. */
    private static void updateLabStatus(Integer id, Hl7TextInfoDao dao,
            io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao messages, boolean reconcileStoredHistory) {
        if (id == null || id <= 0) throw new IllegalArgumentException("Invalid uploaded report identity");
        var rows = dao.findByLabId(id);
        if (rows.size() != 1) throw new IllegalStateException("Uploaded lab metadata is missing or ambiguous");
        var lab = rows.getFirst();
        boolean wasAbnormal = lab.getResultStatus() != null && "A".equals(lab.getResultStatus().trim());
        if (wasAbnormal && !reconcileStoredHistory) return;
        // Database failures must propagate; the ID-based factory catches retrieval errors.
        var stored = messages.find(id.intValue());
        if (stored == null) throw new IllegalStateException("Uploaded lab content is missing");
        io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler handler = Factory.getHandler(stored);
        if (handler == null) throw new IllegalStateException("Uploaded lab content cannot be parsed for abnormal recheck");
        boolean abnormal = io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler.hasCurrentAbnormalResult(handler);
        if (abnormal != wasAbnormal) {
            dao.updateResultStatusLowPriority(id, abnormal ? "A" : null);
        }
    }
}
