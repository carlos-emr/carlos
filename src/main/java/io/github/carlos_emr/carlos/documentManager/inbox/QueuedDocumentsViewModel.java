/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Derived from DmsInboxManage2Action.java.
 */
package io.github.carlos_emr.carlos.documentManager.inbox;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The documents of the queues a user may see.
 *
 * @param queueNames name of each queue by its number
 * @param documentsOfQueues numbers of the documents by the number of the queue
 * @param documentsOfPatients numbers of the documents by the number of the patient, -1 for documents without one
 * @param patientNames {@code ;<number>=<name>} for each patient
 * @param statuses status of each document in the inbox of the first provider it was sent to
 * @param documents numbers of all documents
 * @since 2026-12-31
 */
public record QueuedDocumentsViewModel(Map<Integer, String> queueNames, Map<Integer, List<Integer>> documentsOfQueues,
        Map<Integer, List<Integer>> documentsOfPatients, String patientNames, Map<Integer, String> statuses,
        List<Integer> documents) {

    /**
     * One queue row shown in the left pane of {@code documentsInQueues.jsp}.
     *
     * @param queueId String queue identifier
     * @param name String queue display name
     * @param count int number of queued documents visible to the user
     */
    public record QueueSummary(String queueId, String name, int count) {
    }

    /**
     * JSON-serializable client state consumed by {@code js/mds/documentsInQueues.js}.
     *
     * @param typeDocLab Map from item type to list of stringified IDs
     * @param docType Map from stringified ID to item type
     * @param patientDocs Map from stringified patient ID to list of stringified document IDs
     * @param patientIdNames Map from stringified patient ID to display name
     * @param docStatus Map from stringified ID to routing status
     * @param normals List of stringified normal document IDs
     * @param abnormals List of stringified abnormal document IDs
     * @param patientIds List of stringified patient IDs
     * @param queueDocNos Map from stringified queue ID to list of stringified document IDs
     * @param providerNo String viewing provider number
     * @param searchProviderNo String inbox filter provider number
     * @param documentLabel String localized documents label
     * @param hl7Label String localized HL7 label
     */
    public record QueueClientData(
            Map<String, List<String>> typeDocLab,
            Map<String, String> docType,
            Map<String, List<String>> patientDocs,
            Map<String, String> patientIdNames,
            Map<String, String> docStatus,
            List<String> normals,
            List<String> abnormals,
            List<String> patientIds,
            Map<String, List<String>> queueDocNos,
            String providerNo,
            String searchProviderNo,
            String documentLabel,
            String hl7Label) {
    }

    public String patientIdString() {
        return documentsOfPatients.keySet().stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    public Map<Integer, String> docTypes() {
        Map<Integer, String> types = new LinkedHashMap<>();
        for (Integer docId : documents) {
            types.put(docId, "DOC");
        }
        return types;
    }

    public Map<String, List<Integer>> typeDocLab() {
        return Map.of("DOC", documents);
    }

    /**
     * Returns ordered queue summary entries for rendering the left pane of {@code documentsInQueues.jsp}.
     *
     * @return List&lt;QueueSummary&gt; queue summaries
     */
    public List<QueueSummary> queueEntries() {
        List<QueueSummary> entries = new ArrayList<>(documentsOfQueues.size());
        for (Map.Entry<Integer, List<Integer>> entry : documentsOfQueues.entrySet()) {
            Integer queueId = entry.getKey();
            List<Integer> docs = entry.getValue() == null ? List.of() : entry.getValue();
            String name = queueNames.getOrDefault(queueId, "");
            entries.add(new QueueSummary(String.valueOf(queueId), name == null ? "" : name, docs.size()));
        }
        return entries;
    }

    /**
     * Builds the structured client state for {@code js/mds/documentsInQueues.js}.
     *
     * @param providerNo String viewing provider number
     * @param searchProviderNo String inbox filter provider number
     * @param documentLabel String localized documents label
     * @param hl7Label String localized HL7 label
     * @return QueueClientData structured JSON-serializable state
     */
    public QueueClientData clientData(String providerNo, String searchProviderNo,
            String documentLabel, String hl7Label) {
        List<String> docIdStrings = toStringList(documents);
        Map<String, String> docTypeMap = new LinkedHashMap<>();
        for (String id : docIdStrings) {
            docTypeMap.put(id, "DOC");
        }
        Map<String, List<String>> patientDocMap = new LinkedHashMap<>();
        for (Map.Entry<Integer, List<Integer>> entry : documentsOfPatients.entrySet()) {
            patientDocMap.put(String.valueOf(entry.getKey()), toStringList(entry.getValue()));
        }
        Map<String, List<String>> queueDocMap = new LinkedHashMap<>();
        for (Map.Entry<Integer, List<Integer>> entry : documentsOfQueues.entrySet()) {
            queueDocMap.put(String.valueOf(entry.getKey()), toStringList(entry.getValue()));
        }
        Map<String, String> statusMap = new LinkedHashMap<>();
        for (Map.Entry<Integer, String> entry : statuses.entrySet()) {
            statusMap.put(String.valueOf(entry.getKey()), entry.getValue() == null ? "" : entry.getValue());
        }
        return new QueueClientData(
                Map.of("DOC", docIdStrings),
                docTypeMap,
                patientDocMap,
                parsePatientNames(patientNames),
                statusMap,
                docIdStrings,
                List.of(),
                new ArrayList<>(patientDocMap.keySet()),
                queueDocMap,
                providerNo == null ? "" : providerNo,
                searchProviderNo == null ? "" : searchProviderNo,
                documentLabel == null ? "" : documentLabel,
                hl7Label == null ? "" : hl7Label);
    }

    private static List<String> toStringList(List<Integer> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        return values.stream().map(String::valueOf).toList();
    }

    private static Map<String, String> parsePatientNames(String packed) {
        Map<String, String> result = new LinkedHashMap<>();
        if (packed == null || packed.isEmpty()) {
            return result;
        }
        for (String segment : packed.split(";")) {
            if (segment.isEmpty()) {
                continue;
            }
            int eq = segment.indexOf('=');
            if (eq > 0) {
                result.put(segment.substring(0, eq), segment.substring(eq + 1));
            }
        }
        return result;
    }
}
