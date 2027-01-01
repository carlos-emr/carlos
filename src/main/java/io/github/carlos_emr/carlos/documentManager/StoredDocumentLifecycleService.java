/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.documentManager;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.Document;

/**
 * Marks stored documents deleted or restores them from their control link inside a transaction.
 *
 * @since 2027-01-01
 */
@Service
public class StoredDocumentLifecycleService {

    private final DocumentDao documentDao;
    private final CtlDocumentDao ctlDocumentDao;

    public StoredDocumentLifecycleService(DocumentDao documentDao, CtlDocumentDao ctlDocumentDao) {
        this.documentDao = documentDao;
        this.ctlDocumentDao = ctlDocumentDao;
    }

    /** Marks a stored document as deleted if it exists. */
    @Transactional
    public void deleteDocument(int documentNo) {
        Document document = documentDao.find(documentNo);
        if (document != null) {
            document.setStatus('D');
            document.setUpdatedatetime(MyDateFormat.getSysDate(EDocUtil.getDmsDateTime()));
            documentDao.merge(document);
        }
    }

    /** Restores a stored document's status from its control row if both exist and status is non-empty. */
    @Transactional
    public void undeleteDocument(int documentNo) {
        CtlDocument control = ctlDocumentDao.getCtrlDocument(documentNo);
        String status = control != null ? control.getStatus() : "";
        Document document = documentDao.find(documentNo);
        // A missing or blank control-row status cannot be indexed; leave the document as is.
        if (document != null && status != null && !status.isEmpty()) {
            document.setStatus(status.charAt(0));
            document.setUpdatedatetime(MyDateFormat.getSysDate(EDocUtil.getDmsDateTime()));
            documentDao.merge(document);
        }
    }
}
