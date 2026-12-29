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
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modified by the CARLOS EMR Project in 2026: moved onto the shared embedded lab
 * document contract (patient-scoped access, PDF signature check, bounded
 * parameters, read audit).
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import java.io.IOException;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Serves the PDF embedded in an HL7 {@code ED} OBX as an {@code attachment}
 * ({@code lab/DownloadEmbeddedDocumentFromLab}), the "Download PDF" link on the lab display.
 *
 * <p>No size limit applies: the whole HL7 message is already in memory, and the download is the
 * way to read a PDF too large to preview inline. Everything else, including patient-scoped
 * access, the {@code %PDF-} check and the read audit, is the contract of
 * {@link AbstractEmbeddedLabDocumentController}.</p>
 */
@PageController
public class DownloadEmbeddedDocumentFromLabController extends AbstractEmbeddedLabDocumentController {

    public DownloadEmbeddedDocumentFromLabController(SecurityInfoManager securityInfoManager,
            Hl7TextMessageDao hl7TextMessageDao, PatientLabRoutingDao patientLabRoutingDao) {
        super(securityInfoManager, hl7TextMessageDao, patientLabRoutingDao);
    }

    @Override
    protected String disposition() {
        return "attachment";
    }

    @Override
    protected long maxBytes() {
        return 0;
    }

    @RequestMapping(path = "/lab/DownloadEmbeddedDocumentFromLab", method = {RequestMethod.GET, RequestMethod.POST})
    public String downloadEmbeddedDocumentFromLab(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        return execute(request, response);
    }
}
