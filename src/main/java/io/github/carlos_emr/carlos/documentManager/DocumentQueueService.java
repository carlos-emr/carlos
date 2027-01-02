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
package io.github.carlos_emr.carlos.documentManager;

import java.util.List;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.daos.security.SecObjectNameDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secobjectname;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Changes the queues of the inbox and the documents that lie in them.
 *
 * @since 2026-12-31
 */
@Service
public class DocumentQueueService {
    private static final String REMOVED = "I";

    private final QueueDao queues;
    private final QueueDocumentLinkDao links;
    private final SecObjectNameDao rightNames;
    private final DocumentDao documents;
    private final SecurityInfoManager rights;
    private final ConfirmedTransaction transaction;
    private final TransactionTemplate queueTransaction;

    public DocumentQueueService(QueueDao queues, QueueDocumentLinkDao links, SecObjectNameDao rightNames,
            @Qualifier("documentDao") DocumentDao documents, SecurityInfoManager rights,
            ConfirmedTransaction transaction, PlatformTransactionManager transactionManager) {
        this.queues = queues;
        this.links = links;
        this.rightNames = rightNames;
        this.documents = documents;
        this.rights = rights;
        this.transaction = transaction;
        this.queueTransaction = new TransactionTemplate(transactionManager);
    }

    /** Adds a queue together with the right {@code _queue.<number>}, without which nobody could be let into it. */
    public void addQueue(String name) {
        queueTransaction.executeWithoutResult(status -> {
            Integer number = queues.addNewQueueAndGetId(name);
            if (number == null) {
                throw new IllegalStateException("The new queue has no number");
            }
            Secobjectname right = new Secobjectname();
            right.setObjectname("_queue." + number);
            right.setDescription(name);
            right.setOrgapplicable(0);
            rightNames.saveOrUpdate(right);
        });
    }

    /**
     * Takes a document out of every queue it lies in.
     *
     * @throws SecurityException if the user may not change the document or may not see one of its queues
     * @throws ConfirmedTransaction.UnconfirmedException if the document may be out of its queues all the same
     */
    public void removeFromQueues(LoggedInInfo user, int documentNo) {
        requireWriteAccess(user, documentNo);
        transaction.execute(() -> {
            if (documents.findForPageMutation(documentNo) == null) {
                throw new SecurityException("Document is not available");
            }
            // Others may have changed the document while this change waited for its row.
            requireWriteAccess(user, documentNo);
            List<QueueDocumentLink> occupied = links.getQueueFromDocument(documentNo).stream()
                    .filter(link -> link.getStatus() != null && !REMOVED.equals(link.getStatus())).toList();
            // The document leaves every queue, so one the user may not see refuses the whole change.
            for (QueueDocumentLink link : occupied) {
                IncomingDocumentCapacityResponse.requireQueueAccess(rights, user, String.valueOf(link.getQueueId()));
            }
            for (QueueDocumentLink link : occupied) {
                link.setStatus(REMOVED);
                links.merge(link);
            }
            return occupied.size();
        });
    }

    private void requireWriteAccess(LoggedInInfo user, int documentNo) {
        IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(rights, user, String.valueOf(documentNo));
    }
}
