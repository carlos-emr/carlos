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
 */


package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.CarlosProperties;

import jakarta.servlet.http.HttpServletRequest;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

public class EctDisplayEconsult2Action extends EctDisplayAction {

    private final String cmd = "eConsult";
    private final String backendEconsultUrl = CarlosProperties.getInstance().getProperty("backendEconsultUrl");
    private final transient ConsultationManager consultationManager;

    /**
     * Constructs an {@code EctDisplayEconsult2Action} resolving collaborators via {@link SpringUtils}.
     */
    public EctDisplayEconsult2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(ConsultationManager.class));
    }

    /**
     * Constructs an {@code EctDisplayEconsult2Action} with explicit collaborator dependencies.
     *
     * @param securityInfoManager SecurityInfoManager for patient and privilege checks
     * @param consultationManager ConsultationManager for eConsult lookups
     */
    public EctDisplayEconsult2Action(SecurityInfoManager securityInfoManager,
            ConsultationManager consultationManager) {
        super(securityInfoManager);
        this.consultationManager = consultationManager;
    }

    /**
     * Generates the eConsult module in the eChart, making it so that when the user clicks on the title it takes them to the demographic's eConsults, when they click the
     * + in the header then it opens a new eConsult, and listing out the eConsults in the eChart
     *
     * @param bean     Current session information
     * @param request  Current request
     * @param Dao      View DAO responsible for rendering encounter
     * @return false for a denied patient or missing read access
     */
    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, NavBarDisplayDAO Dao) {

        // hide the econsult option if it is not available.
        if (backendEconsultUrl == null || backendEconsultUrl.equals("")) {
            return true;
        } else {

            String demographicNo = bean.getDemographicNo();
            SimpleDateFormat dateFormatter = new SimpleDateFormat("dd-MMM-yyyy");
            LoggedInInfo loggedInInfo = getLoggedInInfo(request);

            //set left hand module heading and link 
            if (loggedInInfo == null || demographicNo == null || !demographicNo.matches("[1-9][0-9]{0,9}")
                    || !securityInfoManager.hasPrivilege(loggedInInfo, "_con", "r", demographicNo)
                    || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, Integer.parseInt(demographicNo))) {
                return false;
            }
            Dao.setLeftHeading(cmd);
            StringBuilder eConsultDisplayUrl = new StringBuilder(String.format("..%1$s%2$s", File.separator, "econsult"));
            eConsultDisplayUrl.append(String.format("?%1$s=%2$s", "demographicNo", demographicNo));
            eConsultDisplayUrl.append(String.format("&%1$s=%2$s", "method", "frontend"));
            StringBuilder createNewEconsultUrl = new StringBuilder(eConsultDisplayUrl.toString());
            eConsultDisplayUrl.append(String.format("&%1$s=%2$s", "task", "patientSummary"));
            Dao.setLeftPopup(700, 960, cmd, eConsultDisplayUrl.toString());

            //set the right hand heading link
            createNewEconsultUrl.append(String.format("&%1$s=%2$s", "task", "draft"));
            Dao.setRightPopup(700, 960, "new " + cmd + demographicNo, createNewEconsultUrl.toString());
            Dao.setRightHeadingID(cmd);

            // build a list of completed eConsult PDF's to be displayed under the heading.
            List<Document> econsults = consultationManager.getEconsultDocuments(loggedInInfo, Integer.parseInt(demographicNo));
            String documentDateString;
            String title = "";
            String url;
            int hash = 0;
            StringBuilder eConsultDocumentUrl = null;
            int documentId = 0;
            String user = loggedInInfo.getLoggedInProviderNo();
            Date documentDate = null;

            for (Document econsult : econsults) {
                hash = Math.abs(cmd.hashCode());
                documentId = econsult.getId();
                documentDate = econsult.getContentdatetime();
                documentDateString = documentDate == null ? "" : dateFormatter.format(documentDate);

                NavBarDisplayDAO.Item item = new NavBarDisplayDAO.Item();

                // set the right side date column 
                item.setDate(documentDate);

                // set the href path to the actual document.
                eConsultDocumentUrl = new StringBuilder(request.getContextPath());
                eConsultDocumentUrl.append(String.format("%1$s%2$s%3$s%4$s", File.separator, "documentManager", File.separator, "ManageDocument"));
                eConsultDocumentUrl.append(String.format("%1$s%2$s=%3$s", "?", "method", "display"));
                eConsultDocumentUrl.append(String.format("%1$s%2$s=%3$s", "&", "doc_no", documentId));
                eConsultDocumentUrl.append("&providerNo=").append(SafeEncode.forUriComponent(user));
                url = String.format("popupPage(700,800,'%1$s','%2$s');return false;", hash, eConsultDocumentUrl);
                item.setURL(url);

                // set visible title for a link to the actual document
                title = java.util.Objects.toString(econsult.getDocdesc(), "");
                item.setTitle(SafeEncode.forHtmlContent(title));

                // Set the link title attribute. This is displayed when the mouse hovers over the link 
                title += " " + documentDateString;
                item.setLinkTitle(title);

                Dao.addItem(item);
            }

            return true;
        }
    }

    public String getCmd() {
        return cmd;
    }

}
