/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportAudit;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

/**
 * Finds the hospital report whose attached file a user asks for. {@link HRMReportAccess} decides before the report is read.
 *
 * @since 2026-12-31
 */
@Service
@Lazy
public class HrmAttachmentService {

    private final HRMDocumentDao documents;
    private final HRMDocumentToDemographicDao patients;
    private final SecurityInfoManager rights;

    public HrmAttachmentService(HRMDocumentDao documents, HRMDocumentToDemographicDao patients, SecurityInfoManager rights) {
        this.documents = documents;
        this.patients = patients;
        this.rights = rights;
    }

    /**
     * @param hash of the file of the report, or {@code null}; a report with another one is not found
     * @throws SecurityException if the user may not read the report
     */
    public Optional<HRMDocument> find(LoggedInInfo user, int id, String hash) {
        HRMReportAccess.requireReport(rights, patients, user, id);
        return Optional.ofNullable(documents.find(id)).filter(document -> hash == null || isEqual(hash, document.getReportHash()));
    }

    /**
     * A report may have been imported more than once. Of those with the hash it is the oldest that the user may read.
     *
     * @throws SecurityException if the user may read none of them
     */
    public Optional<HRMDocument> find(LoggedInInfo user, String hash) {
        List<Integer> ids = Objects.requireNonNullElse(documents.findByHash(hash), List.<Integer>of()).stream()
                .filter(id -> id != null && id > 0).distinct().sorted().toList();
        if (ids.isEmpty()) {
            return Optional.empty();
        }
        Integer readable = ids.stream().filter(id -> HRMReportAccess.mayReadReport(rights, patients, user, id)).findFirst()
                .orElse(null);
        if (readable == null) {
            // Refuses in the words of the check and does not say how many there are.
            HRMReportAccess.requireReport(rights, patients, user, ids.getFirst());
            return Optional.empty();
        }
        return Optional.ofNullable(documents.find(readable.intValue()));
    }

    /** Before the first byte is sent: a file that reached the user in part must be on record as well. */
    public void recordDownload(LoggedInInfo user, HRMDocument document, String disposition) {
        HrmReportAudit.record(user, LogConst.READ, document.getId(), patients.findByHrmDocumentId(document.getId()),
                "download:" + disposition);
    }

    private static boolean isEqual(String hash, String stored) {
        return stored != null
                && MessageDigest.isEqual(hash.getBytes(StandardCharsets.UTF_8), stored.getBytes(StandardCharsets.UTF_8));
    }
}
