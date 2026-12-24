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

import java.util.List;

/**
 * Immutable MVC ViewModel backing {@code documentUploader.jsp}.
 *
 * @param providers active provider choices for routing uploaded pending documents
 * @param selectedProviderNo default provider number (usually {@code "0"} for unassigned)
 * @param queues available document intake queues
 * @param selectedQueueId default queue identifier derived from session preference
 * @param uploadDestination saved upload destination ({@code "pendingDocs"} or {@code "incomingDocs"})
 * @param incomingFolder saved incoming folder ({@code "Fax"}, {@code "Mail"}, {@code "File"}, or {@code "Refile"})
 * @since 2026-12-19
 */
public record DocumentUploaderViewModel(
        List<ProviderOption> providers,
        String selectedProviderNo,
        List<QueueOption> queues,
        int selectedQueueId,
        String uploadDestination,
        String incomingFolder) {

    /**
     * Compact constructor enforcing immutable defensive copies and non-null defaults.
     */
    public DocumentUploaderViewModel {
        providers = providers == null ? List.of() : List.copyOf(providers);
        selectedProviderNo = selectedProviderNo == null ? "0" : selectedProviderNo;
        queues = queues == null ? List.of() : List.copyOf(queues);
        uploadDestination = uploadDestination == null ? "pendingDocs" : uploadDestination;
        incomingFolder = incomingFolder == null ? "Mail" : incomingFolder;
    }

    /**
     * Selectable provider entry rendered in the document uploader dropdown.
     *
     * @param providerNo provider identifier
     * @param displayName formatted provider display label
     */
    public record ProviderOption(String providerNo, String displayName) {
        public ProviderOption {
            providerNo = providerNo == null ? "" : providerNo;
            displayName = displayName == null ? "" : displayName;
        }
    }

    /**
     * Selectable intake queue entry rendered in the document uploader dropdown.
     *
     * @param queueId positive numeric queue identifier
     * @param queueName display name of the queue
     */
    public record QueueOption(int queueId, String queueName) {
        public QueueOption {
            queueName = queueName == null ? "" : queueName;
        }
    }
}
