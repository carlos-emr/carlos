/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from html5AddDocuments.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager;

import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.documentManager.Html5AddDocumentsViewModel.ProviderOption;
import io.github.carlos_emr.carlos.documentManager.Html5AddDocumentsViewModel.QueueOption;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.providers.data.ProviderData;

/**
 * Assembles the immutable {@link Html5AddDocumentsViewModel} for {@code documentManager/html5AddDocuments.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class Html5AddDocumentsViewModelAssembler {

    private static final int DEFAULT_QUEUE_ID = 1;

    private final QueueDao queueDao;

    /**
     * Constructs the assembler with its queue DAO dependency.
     *
     * @param queueDao QueueDao providing available intake queues
     */
    public Html5AddDocumentsViewModelAssembler(QueueDao queueDao) {
        this.queueDao = queueDao;
    }

    /**
     * Builds the view model for the legacy multi-file uploader window.
     *
     * @param preferredQueue optional session {@code preferredQueue} value
     * @return Html5AddDocumentsViewModel immutable model for the JSP
     */
    public Html5AddDocumentsViewModel assemble(String preferredQueue) {
        int queueId = parseQueueId(preferredQueue);
        List<QueueOption> queues = loadQueues();
        List<ProviderOption> providers = loadProviders();
        return new Html5AddDocumentsViewModel(queueId, CommonLabResultData.NOT_ASSIGNED_PROVIDER_NO, queues, providers);
    }

    private List<QueueOption> loadQueues() {
        List<Hashtable> rawQueues = queueDao == null ? null : queueDao.getQueues();
        if (rawQueues == null) {
            return List.of();
        }
        List<QueueOption> options = new ArrayList<>(rawQueues.size());
        for (Hashtable<?, ?> entry : rawQueues) {
            Object id = entry.get("id");
            if (id instanceof Integer queueId) {
                Object name = entry.get("queue");
                options.add(new QueueOption(queueId, name == null ? "" : String.valueOf(name)));
            }
        }
        return options;
    }

    private static List<ProviderOption> loadProviders() {
        List<Map<String, String>> rawProviders = ProviderData.getProviderList();
        if (rawProviders == null) {
            return List.of();
        }
        List<ProviderOption> options = new ArrayList<>(rawProviders.size());
        for (Map<String, String> entry : rawProviders) {
            options.add(new ProviderOption(entry.get("providerNo"), entry.get("lastName"), entry.get("firstName")));
        }
        return options;
    }

    private static int parseQueueId(String preferredQueue) {
        if (preferredQueue == null || preferredQueue.isBlank()) {
            return DEFAULT_QUEUE_ID;
        }
        try {
            return Integer.parseInt(preferredQueue.trim());
        } catch (NumberFormatException invalid) {
            return DEFAULT_QUEUE_ID;
        }
    }
}
