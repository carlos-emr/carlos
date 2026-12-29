/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.upload;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.SpireHandler;
import io.github.carlos_emr.carlos.lab.ca.all.util.Hl7Utils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.OscarAuditLogger;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

/**
 * Recognizes a report that a laboratory sends again in a new message.
 *
 * <p>Only the message time and the message number may differ. The accession number alone does not
 * decide: a correction, or a further panel of the same sample, comes under the same number, and some
 * feeds call every report final.</p>
 *
 * @since 2026-12-24
 */
public final class RepeatedLabReport {

    private RepeatedLabReport() {
    }

    /**
     * Whether the clinic already holds this report from the same feed. If so, the skipped message is
     * recorded in the audit log.
     *
     * @param loggedInInfo the uploader
     * @param type the feed, as {@code hl7TextMessage.type} stores it
     * @param hl7Body the message to file
     * @return {@code true} when a stored report of any version has the same contents
     * @throws Exception when the time of the report cannot be read, which refuses the message as filing it would
     */
    public static boolean isStored(LoggedInInfo loggedInInfo, String type, String hl7Body) throws Exception {
        MessageHandler report = Factory.getHandler(type, hl7Body);
        if (report == null) return false; // MessageUploader refuses it.
        String content = Hl7Utils.reportContentIdentity(hl7Body);
        Hl7TextMessageDao messages = SpringUtils.getBean(Hl7TextMessageDao.class);
        for (Hl7TextInfo earlier : possibleRepeats(report)) {
            Hl7TextMessage message = messages.find(earlier.getLabNumber());
            if (message == null || !type.equals(message.getType())) continue;
            String encoded = message.getBase64EncodedeMessage();
            if (encoded == null || encoded.isBlank()) continue;
            String stored;
            try {
                stored = new String(Base64.getMimeDecoder().decode(encoded), StandardCharsets.UTF_8);
            } catch (IllegalArgumentException invalidBase64) {
                continue;
            }
            if (content.equals(Hl7Utils.reportContentIdentity(stored))) {
                OscarAuditLogger.getInstance().log(loggedInInfo, "Lab", "Skip",
                        "Duplicate lab skipped - already stored as lab " + message.getId());
                return true;
            }
        }
        return false;
    }

    private static List<Hl7TextInfo> possibleRepeats(MessageHandler report) throws Exception {
        Hl7TextInfoDao reports = SpringUtils.getBean(Hl7TextInfoDao.class);
        if (report instanceof SpireHandler) {
            // A Spire report is stored under its message number, which is new in every message.
            return reports.findByObrDateAndLastName(MessageUploader.observationDateForStorage(report), report.getLastName());
        }
        String accession = report.getAccessionNum();
        return accession == null || accession.isBlank() ? List.of() : reports.searchByAccessionNumber(accession);
    }
}
