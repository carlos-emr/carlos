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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.sql.SQLException;

import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import io.github.carlos_emr.carlos.commn.dao.DocumentTransferDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.messenger.docxfer.send.MsgGenerate;
import io.github.carlos_emr.carlos.messenger.docxfer.util.MsgCommxml;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * Authorizes and assembles the document-transfer tree for {@code messenger/Transfer/SelectItems.jsp}.
 *
 * @since 2026-12-31
 */
@Service
public class DocumentTransferViewModelAssembler {

    private static final String[] EXPORT_OBJECTS = {"_demographic", "_rx", "_allergy", "_eChart"};

    private final SecurityInfoManager securityInfoManager;
    private final DocumentTransferDao documentTransferDao;

    /**
     * Creates a new document transfer view model assembler.
     *
     * @param securityInfoManager SecurityInfoManager used to authorize each exported clinical module
     * @param documentTransferDao DocumentTransferDao used to read configured transfer tables
     */
    public DocumentTransferViewModelAssembler(
            SecurityInfoManager securityInfoManager,
            DocumentTransferDao documentTransferDao) {
        this.securityInfoManager = securityInfoManager;
        this.documentTransferDao = documentTransferDao;
    }

    /**
     * Verifies patient-specific read access for all modules included in document transfer and
     * builds the selectable tree view model.
     *
     * @param user          LoggedInInfo authenticated caller
     * @param demographicNo int positive patient identifier
     * @param contextPath   String servlet context path
     * @return DocumentTransferSelectViewModel prepared tree and Base64 payload, or {@code null} when generation returned no document
     * @throws SQLException if generating the transfer XML fails
     */
    public DocumentTransferSelectViewModel assemble(LoggedInInfo user, int demographicNo, String contextPath)
            throws SQLException {
        String demoNo = Integer.toString(demographicNo);
        for (String object : EXPORT_OBJECTS) {
            PatientRecordAccess.require(securityInfoManager, user, demoNo, object, SecurityInfoManager.READ);
        }
        Document xmlDoc = new MsgGenerate(documentTransferDao).getDocument(demographicNo);
        if (xmlDoc == null) {
            return null;
        }
        Element root = xmlDoc.getDocumentElement();
        String ctx = contextPath == null ? "" : contextPath;
        MessageAttachmentViewModel.Settings settings = new MessageAttachmentViewModel.Settings(
                ctx + "/messenger/img/plus.gif",
                ctx + "/messenger/img/minus.gif",
                "");
        return new DocumentTransferSelectViewModel(
                MsgCommxml.encode64(MsgCommxml.toXML(root)),
                MessageAttachmentTreeReader.read(root),
                settings);
    }
}
