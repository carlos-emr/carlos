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

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

import jakarta.servlet.http.HttpSession;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.upload.DocumentUploaderViewModel.ProviderOption;
import io.github.carlos_emr.carlos.documentManager.upload.DocumentUploaderViewModel.QueueOption;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Collects what the document uploader offers: the active providers, the queues that accept an upload of this user,
 * and the last choice of the user.
 *
 * @since 2026-12-19
 */
@Component
public class DocumentUploaderViewModelAssembler {
    private static final int DEFAULT_QUEUE = 1;

    private final SecurityInfoManager rights;
    private final ProviderDao providers;
    private final QueueDao queues;
    private final DocumentUploadPreferencesService preferences;

    public DocumentUploaderViewModelAssembler(SecurityInfoManager rights, ProviderDao providers, QueueDao queues,
            DocumentUploadPreferencesService preferences) {
        this.rights = rights;
        this.providers = providers;
        this.queues = queues;
        this.preferences = preferences;
    }

    /** @param session remembers the queue of the last upload; can be {@code null} */
    public DocumentUploaderViewModel assemble(LoggedInInfo user, HttpSession session) {
        List<QueueOption> offered = queuesFor(user);
        int last = session == null ? DEFAULT_QUEUE : NumberUtils.toInt(
                StringUtils.trim(String.valueOf(session.getAttribute(DocumentUploadService.PREFERRED_QUEUE))), DEFAULT_QUEUE);
        boolean stillOffered = offered.stream().anyMatch(queue -> queue.queueId() == last);
        String providerNo = user.getLoggedInProviderNo();
        return new DocumentUploaderViewModel(
                activeProviders(),
                CommonLabResultData.NOT_ASSIGNED_PROVIDER_NO,
                offered,
                stillOffered ? last : DEFAULT_QUEUE,
                preferences.destinationOf(providerNo),
                preferences.incomingFolderOf(providerNo));
    }

    private List<ProviderOption> activeProviders() {
        return providers.getActiveProviders().stream()
                .map(provider -> new ProviderOption(provider.getProviderNo(), nameOf(provider))).toList();
    }

    private static String nameOf(Provider provider) {
        String name = provider.getFormattedName();
        if (StringUtils.isNotBlank(name)) {
            return name;
        }
        String last = StringUtils.trimToEmpty(provider.getLastName());
        String first = StringUtils.trimToEmpty(provider.getFirstName());
        return last + (last.isEmpty() || first.isEmpty() ? "" : ", ") + first;
    }

    /** The upload service refuses files for the other queues. */
    private List<QueueOption> queuesFor(LoggedInInfo user) {
        HashMap<Integer, String> all = queues.getHashMapOfQueues();
        return all.entrySet().stream()
                .filter(queue -> IncomingDocumentCapacityResponse.mayUseQueue(rights, user, String.valueOf(queue.getKey())))
                .map(queue -> new QueueOption(queue.getKey(), queue.getValue()))
                .sorted(Comparator.comparingInt(QueueOption::queueId))
                .toList();
    }
}
