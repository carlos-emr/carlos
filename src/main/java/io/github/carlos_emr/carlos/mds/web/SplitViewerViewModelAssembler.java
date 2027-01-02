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
package io.github.carlos_emr.carlos.mds.web;

import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.io.IOException;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * Reads the pages of a stored document and the revision of its file, for the window that splits it.
 *
 * @since 2026-04-13
 */
@Service
public class SplitViewerViewModelAssembler {

    private static final Logger LOG = MiscUtils.getLogger();
    private static final char DELETED = 'D';

    private final DocumentDao documents;

    public SplitViewerViewModelAssembler(@Qualifier("documentDao") DocumentDao documents) {
        this.documents = documents;
    }

    /**
     * The caller has made sure that the user may read the document. Without a revision the page offers no splitting: it
     * could not say afterwards whether the file is still the one that was shown.
     *
     * @param queueId     the queue from which the window was opened, or {@code null}
     * @param patientName what the opening page calls the patient, or {@code null}
     */
    public SplitViewerViewModel assemble(int documentNo, String queueId, String patientName) {
        Document document = documents.find(documentNo);
        if (document == null || document.getStatus() == DELETED) {
            return new SplitViewerViewModel(String.valueOf(documentNo), 0, null, queueId, patientName);
        }
        Integer pages = document.getNumberofpages();
        return new SplitViewerViewModel(String.valueOf(documentNo), pages == null ? 0 : pages,
                revision(document.getDocfilename()), queueId, patientName);
    }

    private static String revision(String filename) {
        if (StringUtils.isBlank(filename)) {
            return null;
        }
        try {
            return StoredDocumentRevision.forDocumentFile(filename);
        } catch (IOException | SecurityException failure) {
            LOG.warn("Unable to compute stored document source revision for split viewer: {}",
                    LogSafe.exceptionTrace(failure));
            return null;
        }
    }
}
