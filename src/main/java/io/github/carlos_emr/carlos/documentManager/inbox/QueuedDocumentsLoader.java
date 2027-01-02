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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProviderInboxItem;
import io.github.carlos_emr.carlos.commn.model.Queue;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Reads the documents that lie in the queues of the inbox.
 *
 * @since 2026-12-31
 */
@Component
public class QueuedDocumentsLoader {
    private static final int NO_PATIENT = -1;

    private final QueueDao queues;
    private final QueueDocumentLinkDao links;
    private final DocumentDao documents;
    private final ProviderInboxRoutingDao inboxes;
    private final SecurityInfoManager rights;

    public QueuedDocumentsLoader(QueueDao queues, QueueDocumentLinkDao links,
            @Qualifier("documentDao") DocumentDao documents, ProviderInboxRoutingDao inboxes,
            SecurityInfoManager rights) {
        this.queues = queues;
        this.links = links;
        this.documents = documents;
        this.inboxes = inboxes;
        this.rights = rights;
    }

    public QueuedDocumentsViewModel load(LoggedInInfo user) {
        Map<Integer, List<Integer>> ofQueues = new HashMap<>();
        Map<Integer, List<Integer>> ofPatients = new LinkedHashMap<>();
        Map<Integer, String> statuses = new HashMap<>();
        List<Integer> listed = new ArrayList<>();
        StringBuilder patientNames = new StringBuilder();
        for (QueueDocumentLink link : links.getActiveQueueDocLink()) {
            int documentNo = link.getDocId();
            if (!mayList(user, link)) {
                continue;
            }
            Demographic patient = documents.getDemoFromDocNo(String.valueOf(documentNo));
            int patientNo = patient == null ? NO_PATIENT : patient.getDemographicNo();
            if (patientNo > 0 && !rights.isAllowedAccessToPatientRecord(user, patientNo)) {
                continue;
            }
            if (!ofPatients.containsKey(patientNo)) {
                patientNames.append(';').append(patientNo).append('=').append(patientNo == NO_PATIENT
                        ? "Not, Assigned" : patient.getLastName() + ", " + patient.getFirstName());
            }
            listed.add(documentNo);
            ofPatients.computeIfAbsent(patientNo, first -> new ArrayList<>()).add(documentNo);
            ofQueues.computeIfAbsent(link.getQueueId(), first -> new ArrayList<>()).add(documentNo);
            List<ProviderInboxItem> sentTo = inboxes.getProvidersWithRoutingForDocument("DOC", documentNo);
            if (!sentTo.isEmpty()) {
                statuses.put(documentNo, sentTo.getFirst().getStatus());
            }
        }
        return new QueuedDocumentsViewModel(queues.getHashMapOfQueues(), ofQueues, ofPatients, patientNames.toString(),
                statuses, listed);
    }

    private boolean mayList(LoggedInInfo user, QueueDocumentLink link) {
        int queue = link.getQueueId();
        if (queue != Queue.DEFAULT_QUEUE_ID && !rights.hasPrivilege(user, "_queue." + queue, "r", (String) null)) {
            return false;
        }
        try {
            IncomingDocumentCapacityResponse.requireStoredDocumentListReadAccess(rights, user, link.getDocId());
            return true;
        } catch (SecurityException denied) {
            return false;
        }
    }
}
