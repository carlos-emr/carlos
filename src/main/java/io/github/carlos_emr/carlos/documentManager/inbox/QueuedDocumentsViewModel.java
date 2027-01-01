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
}
