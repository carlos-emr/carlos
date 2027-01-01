/**
 * Copyright (c) 2012- Centre de Medecine Integree
 * <p>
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
 * This software was written for
 * Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
 * as part of the OSCAR McMaster EMR System
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.documentManager;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.Document;

/**
 * What the page for incoming documents shows: the documents of one folder of a queue, one of them opened, and what
 * its filing form offers.
 *
 * @param number the place of the open document in the list, from 1; 0 if the folder is empty
 * @param name the file name of the open document, empty if there is none
 * @param revision the content that is shown, so that a change of another user is noticed
 * @param error why the last change of the document was not made, or empty
 * @param classes the classes of the filing form; those of consultant reports count as one
 * @param recentPatients the patients to whom the user has filed last; only for the fast entry mode
 * @param recentProviders the providers to whom the user has sent last; only for the fast entry mode
 */
public record IncomingDocumentsViewModel(String providerNo, String queueId, List<Queue> queues, String folder,
        List<QueuedFile> files, int number, String name, int page, int pages, String revision, String viewAs,
        String entryMode, String error, List<String> documentTypes, List<String> classes, List<String> subClasses,
        List<RecentPatient> recentPatients, List<RecentProvider> recentProviders, String templateType, String today) {

    public record Queue(int id, String name) {
    }

    public record QueuedFile(String name, String modified) {
    }

    /** @param label name and date of birth */
    public record RecentPatient(int number, String label, String providerNo, String providerName) {
    }

    public record RecentProvider(String number, String firstName, String lastName, String initials) {
    }

    /**
     * Returns the maximum allowed length (in Unicode code points) for document descriptions.
     *
     * @return int maximum document description length
     */
    public int descriptionMaxLength() {
        return Document.DESCRIPTION_MAX_LENGTH;
    }
}
