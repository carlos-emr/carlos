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
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.IOException;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.documentManager.DocumentListAccess;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Tells the inbox which patient a document or a laboratory report belongs to. Its scripts ask before they write a tickler
 * or run a macro, because the item may have been given to a patient after the page was opened.
 *
 * @since 2026-12-31
 */
@Controller
public class InboxPatientLinkController {
    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager rights;
    private final PatientLabRoutingDao labPatients;

    public InboxPatientLinkController(SecurityInfoManager rights, PatientLabRoutingDao labPatients) {
        this.rights = rights;
        this.labPatients = labPatients;
    }

    @GetOrPostMapping(value = "/documentManager/InboxManageDocumentPatient", params = "!method")
    @RequiresPrivilege("_edoc")
    public void showPatientOfDocument(@RequestParam(required = false) String docId, LoggedInInfo user,
            HttpServletResponse response) throws IOException {
        Integer documentNo = identityIn(docId);
        String patientNo = null;
        if (documentNo != null) {
            if (!DocumentListAccess.mayReadDocument(user, rights, documentNo)) {
                throw new SecurityException("access to patient record is restricted");
            }
            try {
                EDoc document = EDocUtil.getDoc(documentNo.toString());
                patientNo = document == null ? null : document.getModuleId();
            } catch (SecurityException se) {
                throw se;
            } catch (Exception e) {
                logger.error("Error: {}", LogSafe.exceptionTrace(e));
            }
        }
        answer(patientNo, user, response);
    }

    @GetOrPostMapping(value = "/documentManager/InboxManageLabPatient", params = "!method")
    @RequiresPrivilege("_lab")
    public void showPatientOfLab(@RequestParam(required = false) String labid, LoggedInInfo user,
            HttpServletResponse response) throws IOException {
        if (!rights.hasPrivilege(user, "_edoc", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        Integer labNo = identityIn(labid);
        String patientNo = null;
        if (labNo != null) {
            LabPatientAccess.requireLab(rights, labPatients, user, labNo, "HL7");
            try {
                patientNo = new CommonLabResultData().getDemographicNo(labNo.toString(), "HL7");
            } catch (SecurityException se) {
                throw se;
            } catch (Exception e) {
                logger.error("Error: {}", LogSafe.exceptionTrace(e));
            }
        }
        answer(patientNo, user, response);
    }

    private void answer(String patientNo, LoggedInInfo user, HttpServletResponse response) throws IOException {
        Integer patient = identityIn(patientNo);
        if (patient != null) {
            LabPatientAccess.requirePatient(rights, user, patient);
        }
        response.setHeader("X-Content-Type-Options", "nosniff");
        JsonResponseWriter.write(response, new PatientLink(patient != null, patientNo));
    }

    private static Integer identityIn(String text) {
        return text == null ? null : LabPatientAccess.positiveIdentity(text.trim());
    }

    /** @param demoId as it is stored: -1 while the item has no patient */
    private record PatientLink(boolean isLinkedToDemographic, String demoId) {
    }
}
