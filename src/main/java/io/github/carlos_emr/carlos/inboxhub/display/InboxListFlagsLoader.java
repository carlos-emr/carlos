/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.inboxhub.display;

import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData.IncompleteCmlVersionChainException;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData.ListingVersions;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Batch-loads patient-match flags, acknowledgement counts, and unread markers for Inbox Hub rows.
 *
 * <p>Rows remain marked unread ({@code "*"}) until a successful audit lookup confirms the
 * signed-in provider has already read the item.</p>
 *
 * @since 2026-12-19
 */
@Service
public class InboxListFlagsLoader {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String UNAVAILABLE_UNREAD_MARKER = "*";

    private final OscarLogDao oscarLogDao;
    private final PatientLabRoutingDao patientLabRoutingDao;
    private final HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private final ProviderLabRoutingDao providerLabRoutingDao;

    /**
     * No-arg constructor for focused unit tests that do not need DAO collaborators.
     */
    public InboxListFlagsLoader() {
        this(null, null, null, null);
    }

    /**
     * Constructor accepting only an optional read-status DAO for unit testing.
     *
     * @param oscarLogDao OscarLogDao optional read-status DAO
     */
    public InboxListFlagsLoader(OscarLogDao oscarLogDao) {
        this(oscarLogDao, null, null, null);
    }

    /**
     * Primary Spring constructor accepting all list-flag loader collaborators.
     *
     * @param oscarLogDao              OscarLogDao read-status DAO
     * @param patientLabRoutingDao     PatientLabRoutingDao HL7 patient match DAO
     * @param hrmDocumentToProviderDao HRMDocumentToProviderDao HRM acknowledgement count DAO
     * @param providerLabRoutingDao    ProviderLabRoutingDao lab acknowledgement count DAO
     */
    @Autowired
    public InboxListFlagsLoader(
            OscarLogDao oscarLogDao,
            PatientLabRoutingDao patientLabRoutingDao,
            HRMDocumentToProviderDao hrmDocumentToProviderDao,
            ProviderLabRoutingDao providerLabRoutingDao) {
        this.oscarLogDao = oscarLogDao;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.hrmDocumentToProviderDao = hrmDocumentToProviderDao;
        this.providerLabRoutingDao = providerLabRoutingDao;
    }

    /**
     * Preloads patient matches and acknowledgement counts for the rows displayed in the Inbox Hub list.
     * Keeps the caller's filtering, order, and revision selection intact.
     *
     * @param rows List of visible {@link LabResultData} rows, which can include documents and other lab sources
     */
    public void preloadListFlags(List<LabResultData> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        preloadHl7PatientMatches(rows);
        preloadAckCounts(rows);
    }

    /**
     * Returns unread markers in the same order as the Inbox Hub rows for the signed-in provider.
     * Items stay marked unread ({@code "*"}) when read status cannot be determined.
     *
     * @param items      List of {@link LabResultData} items to check
     * @param providerNo String signed-in provider number
     * @return List of {@link String} markers ({@code ""} when read, {@code "*"} when unread or unavailable)
     */
    public List<String> unreadMarkers(List<LabResultData> items, String providerNo) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        Map<String, Set<String>> readByType = preloadReadContentIds(items, providerNo, oscarLogDao);
        List<String> markers = new ArrayList<>(items.size());
        for (LabResultData item : items) {
            String id = item == null ? "" : coalesce(item.getSegmentID());
            if (id.isEmpty()) {
                markers.add(UNAVAILABLE_UNREAD_MARKER);
                continue;
            }
            Set<String> read = readByType.get(contentTypeOf(item));
            // Retry only the failed type, preserving per-row error isolation.
            markers.add(read == null
                    ? resolveUnreadMarker(item, providerNo, id, oscarLogDao)
                    : read.contains(id) ? "" : "*");
        }
        return markers;
    }

    private void preloadHl7PatientMatches(List<LabResultData> rows) {
        Map<Integer, List<LabResultData>> pending = new LinkedHashMap<>();
        for (LabResultData row : rows) {
            if (row == null || row.isMatchedToPatient != null || !LabResultData.HL7TEXT.equals(row.getLabType())) {
                continue;
            }
            Integer id = parseIntOrNull(row.getSegmentID());
            if (id != null) {
                pending.computeIfAbsent(id, ignored -> new ArrayList<>()).add(row);
            }
        }
        if (pending.isEmpty() || patientLabRoutingDao == null) {
            return;
        }
        Map<Integer, Integer> matches;
        try {
            matches = patientLabRoutingDao
                    .findFirstDemographicNosByLabTypeAndLabNos(LabResultData.HL7TEXT, pending.keySet());
        } catch (RuntimeException failure) {
            logger.warn("Unable to preload HL7 patient matches, retrying per report: {}",
                    LogSafe.exceptionTrace(failure));
            return;
        }
        if (matches == null) {
            return;
        }
        pending.forEach((id, reports) -> {
            Integer patient = matches.get(id);
            boolean matched = patient != null && patient != 0;
            reports.forEach(report -> report.isMatchedToPatient = matched);
        });
    }

    private static Map<String, Set<String>> preloadReadContentIds(
            List<LabResultData> labdocs, String providerNo, OscarLogDao logDao) {
        if (labdocs == null || labdocs.isEmpty() || logDao == null || providerNo == null || providerNo.isBlank()) {
            return Map.of();
        }
        Map<String, Set<String>> idsByType = new LinkedHashMap<>();
        for (LabResultData data : labdocs) {
            if (data == null) {
                continue;
            }
            String segmentId = coalesce(data.getSegmentID());
            if (segmentId.isEmpty()) {
                continue;
            }
            String type = contentTypeOf(data);
            idsByType.computeIfAbsent(type, ignored -> new LinkedHashSet<>()).add(segmentId);
        }
        if (idsByType.isEmpty()) {
            return Map.of();
        }
        Map<String, Set<String>> readByType = new HashMap<>();
        for (Map.Entry<String, Set<String>> entry : idsByType.entrySet()) {
            try {
                Set<String> readIds = logDao.findReadContentIds(providerNo, entry.getKey(), entry.getValue());
                if (readIds != null) {
                    readByType.put(entry.getKey(), readIds);
                }
            } catch (RuntimeException failure) {
                logger.warn("Unable to preload inbox read status, retrying per item: {}",
                        LogSafe.exceptionTrace(failure));
            }
        }
        return readByType;
    }

    private void preloadAckCounts(List<LabResultData> labdocs) {
        Map<String, List<LabResultData>> pending = new LinkedHashMap<>();
        for (LabResultData row : labdocs) {
            if (row != null && row.getLabType() != null
                    && (!row.hasPreloadedAckCount() || !row.hasPreloadedMultipleAckCount())) {
                pending.computeIfAbsent(row.getLabType(), key -> new ArrayList<>()).add(row);
            }
        }
        pending.forEach(this::preloadAckCountsForType);
    }

    private void preloadAckCountsForType(String type, List<LabResultData> rows) {
        Set<Integer> ids = new LinkedHashSet<>();
        ListingVersions hl7Versions = preloadHl7Versions(type, rows);
        Map<LabResultData, List<Integer>> versions = new IdentityHashMap<>();
        CommonLabResultData labs = null;
        for (LabResultData row : rows) {
            Integer id = parseIntOrNull(row.getSegmentID());
            if (id == null) {
                continue;
            }
            if (!row.hasPreloadedAckCount()) {
                ids.add(id);
            }
            if (!row.hasPreloadedMultipleAckCount()) {
                if (row.isHRM() || row.isDocument()) {
                    row.setMultipleAckCount(-1);
                } else {
                    List<Integer> chain = hl7Versions.ordinaryIds(id);
                    if (chain == null) {
                        if (labs == null) {
                            labs = new CommonLabResultData();
                        }
                        chain = versionIds(row, labs, hl7Versions, id);
                    }
                    if (chain.size() == 1) {
                        row.setMultipleAckCount(-1);
                    } else if (!chain.isEmpty()) {
                        versions.put(row, chain);
                        ids.addAll(chain);
                    }
                }
            }
        }
        Map<Integer, Integer> counts = loadAckCounts(type, ids);
        if (counts == null) {
            return; // Preserve the lazy, per-row fallback on lookup failure.
        }
        for (LabResultData row : rows) {
            Integer id = parseIntOrNull(row.getSegmentID());
            if (id != null && !row.hasPreloadedAckCount()) {
                row.setAckCount(counts.getOrDefault(id, 0));
            }
        }
        versions.forEach((row, chain) -> row.setMultipleAckCount(
                chain.stream().mapToInt(id -> counts.getOrDefault(id, 0)).sum()));
    }

    private static ListingVersions preloadHl7Versions(String type, List<LabResultData> rows) {
        if (!LabResultData.HL7TEXT.equals(type)) {
            return ListingVersions.EMPTY;
        }
        Set<Integer> ids = new LinkedHashSet<>();
        for (LabResultData row : rows) {
            if (row.hasPreloadedMultipleAckCount()) {
                continue;
            }
            Integer id = parseIntOrNull(row.getSegmentID());
            if (id != null) {
                ids.add(id);
            }
        }
        return Hl7textResultsData.preloadInboxVersions(ids);
    }

    private static List<Integer> versionIds(LabResultData row, CommonLabResultData labs,
                                            ListingVersions hl7Versions, int reportId) {
        try {
            String matching = hl7Versions.specializedHistory(reportId);
            if (matching == null) {
                matching = labs.getMatchingLabs(row.getSegmentID(), row.getLabType());
            }
            if (matching == null) {
                return List.of();
            }
            String[] parts = matching.split(",");
            if (parts.length == 1) {
                row.setMultipleAckCount(-1);
                return List.of();
            }
            List<Integer> ids = new ArrayList<>(parts.length);
            for (String part : parts) {
                Integer id = parseIntOrNull(part);
                if (id == null) {
                    return List.of();
                }
                ids.add(id);
            }
            return ids;
        } catch (IncompleteCmlVersionChainException unavailable) {
            logger.warn("CML acknowledgement history is incomplete, aggregate count withheld");
            row.markMultipleAckCountUnavailable();
        } catch (RuntimeException failure) {
            logger.warn("Unable to preload inbox versions, retrying per item: {}", LogSafe.exceptionTrace(failure));
        }
        return List.of();
    }

    private Map<Integer, Integer> loadAckCounts(String type, Set<Integer> ids) {
        if (ids.isEmpty()) {
            return null;
        }
        try {
            if (LabResultData.HRM.equals(type)) {
                return hrmDocumentToProviderDao == null ? null : hrmDocumentToProviderDao.countSignedByHrmDocumentIds(ids);
            }
            return providerLabRoutingDao == null ? null : providerLabRoutingDao.countByLabNosAndTypeAndStatus(ids, type, "A");
        } catch (RuntimeException failure) {
            logger.warn("Unable to preload inbox acknowledgement counts, retrying per item: {}",
                    LogSafe.exceptionTrace(failure));
            return null;
        }
    }

    private static String contentTypeOf(LabResultData data) {
        if (data.isHRM()) {
            return "hrm";
        }
        return data.isDocument() ? "document" : "lab";
    }

    private static String resolveUnreadMarker(
            LabResultData data, String providerNo, String segmentId, OscarLogDao logDao) {
        if (logDao == null || providerNo == null || providerNo.isBlank() || segmentId.isEmpty()) {
            return UNAVAILABLE_UNREAD_MARKER;
        }
        try {
            return logDao.hasRead(providerNo, contentTypeOf(data), segmentId) ? "" : "*";
        } catch (RuntimeException failure) {
            logger.warn("Unable to read inbox item status ({})", failure.getClass().getSimpleName());
            return UNAVAILABLE_UNREAD_MARKER;
        }
    }

    private static Integer parseIntOrNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(trimmed);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static String coalesce(String value) {
        return value == null ? "" : value;
    }
}
