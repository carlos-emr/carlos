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
package io.github.carlos_emr.carlos.documentManager.upload;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;

/**
 * Writes the records of a document whose file is stored already. The document and its way to the inboxes are two
 * transactions: a document that reached nobody must still be there, so that somebody can send it on.
 *
 * @since 2026-12-31
 */
@Service
public class UploadedDocumentPersister {
    private static final String DOCUMENT = "DOC";

    private final ProviderInboxRoutingDao inboxes;
    private final QueueDocumentLinkDao queues;

    public UploadedDocumentPersister(ProviderInboxRoutingDao inboxes, QueueDocumentLinkDao queues) {
        this.inboxes = inboxes;
        this.queues = queues;
    }

    /** @return the number of the new document */
    @Transactional
    public int store(EDoc document) {
        return Integer.parseInt(EDocUtil.addDocumentSQL(document));
    }

    /**
     * Sends the document to the inbox and to the queue, or, after a failure, to neither.
     *
     * @param providerNo {@code null} for no inbox
     * @param queueId {@code null} for no queue
     */
    @Transactional
    public void route(int documentNo, String providerNo, Integer queueId) {
        if (providerNo != null) {
            inboxes.addToProviderInboxStrict(providerNo, documentNo, DOCUMENT);
        }
        if (queueId != null) {
            queues.addActiveQueueDocumentLink(queueId, documentNo);
        }
    }
}
