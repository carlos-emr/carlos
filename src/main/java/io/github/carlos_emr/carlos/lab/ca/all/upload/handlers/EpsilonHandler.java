/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.temporal.EpsilonEnvelope;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;

public class EpsilonHandler implements MessageHandler {

    private static Logger logger = MiscUtils.getLogger();

    /** A fallback parser or a missing group must fail before the first clinical write. */
    public static io.github.carlos_emr.carlos.lab.ca.all.parsers.EpsilonHandler checkedParser(
            EpsilonEnvelope.Fragment group) {
        var parser = Factory.getHandler("EPSILON", group.body());
        if (!(parser instanceof io.github.carlos_emr.carlos.lab.ca.all.parsers.EpsilonHandler epsilon)
                || !"EPSILON".equals(epsilon.getMsgType())) {
            throw new IllegalStateException("Unexpected EPSILON parser");
        }
        int index = 0;
        for (int order = 0; order < epsilon.getOBRCount(); order++) {
            int count = epsilon.getOBXCount(order);
            if (count <= 0) throw new IllegalStateException("Empty EPSILON order");
            for (int obx = 0; obx < count; obx++) {
                if (index >= group.results().size()) throw new IllegalStateException("Extra EPSILON result");
                var result = group.results().get(index++);
                if (result.clock().order() != order + 1 || result.clock().observation() != obx + 1
                        || !result.identifier().equals(epsilon.getOBXIdentifier(order, obx))) {
                    throw new IllegalStateException("Inconsistent EPSILON result coordinates");
                }
            }
        }
        if (index == 0 || index != group.results().size()) throw new IllegalStateException("Lost EPSILON result");
        return epsilon;
    }

    @Override
    public String parse(LoggedInInfo loggedInInfo, String serviceName, String fileName, int fileId, String ipAddr) {
        if (io.github.carlos_emr.carlos.temporal.TemporalRehearsal.enabled()) {
            try {
                var file = io.github.carlos_emr.carlos.utility.PathValidationUtils
                        .validateExistingDocumentPath(fileName).toPath();
                try (var input = java.nio.file.Files.newInputStream(file)) {
                    var envelope = EpsilonEnvelope.read(
                            input, java.nio.file.Files.size(file));
                    return MessageUploader.routeEpsilon(loggedInInfo, serviceName, envelope, fileId).audit();
                }
            } catch (Exception failure) {
                // Unwind the enclosing checksum transaction. Never return a partial audit.
                throw new IllegalStateException("EPSILON rehearsal upload rejected");
            }
        }
        int i = 0;
        try {

            StringBuilder audit = new StringBuilder();
            ArrayList<String> messages = Utilities.separateMessages(fileName);
            for (i = 0; i < messages.size(); i++) {

                String msg = messages.get(i);
                String auditLine = MessageUploader.routeReport(loggedInInfo, serviceName, "EPSILON", msg, fileId) + "\n";
                audit.append(auditLine);

            }
            logger.debug("Parsed OK");

            return (audit.toString());

        } catch (Exception e) {
            MessageUploader.clean(fileId);
            logger.error("Could not parse message", e);
            return null;
        }
    }
}
