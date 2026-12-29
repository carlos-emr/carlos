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


package io.github.carlos_emr.carlos.encounter.immunization.pageUtil;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.model.Immunizations;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import io.github.carlos_emr.carlos.encounter.immunization.config.data.EctImmImmunizationSetData;
import io.github.carlos_emr.carlos.encounter.immunization.data.EctImmImmunizationData;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.util.UtilXML;


@PageController
public final class EctImmSaveConfigController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final SecurityInfoManager securityInfoManager;

    public EctImmSaveConfigController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/encounter/immunization/saveConfig", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/immunization/Schedule.jsp")
    public String execute()
            throws ServletException, IOException {

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        // The patient this form names (ScheduleConfig.jsp posts demographic_no), never the login-wide
        // EctSessionBean: that bean follows whichever chart was entered last in any window, so the
        // template used to be added to another patient's schedule (issue #4673).
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String demographicNo;
        try {
            demographicNo = EncounterPatientContext.requireDemographicNo(request);
        } catch (IllegalArgumentException invalidPatient) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, invalidPatient.getMessage());
            return NONE;
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", demographicNo)
                || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, Integer.valueOf(demographicNo))) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        try {
            //String sCfgDoc = UtilMisc.decode64(request.getParameter("xmlDoc"));
            //Document cfgDoc = UtilXML.parseXML(sCfgDoc);
            //NodeList cfgSets = cfgDoc.getElementsByTagName("immunizationSet");

            EctImmImmunizationData imm = new EctImmImmunizationData();
            Immunizations current = imm.getCurrentSchedule(demographicNo);
            int expectedVersion = current == null ? 0 : current.getId();
            Document doc;
            Element root;
            if (current != null) {
                doc = UtilXML.parseXML(current.getImmunizations());
                root = doc.getDocumentElement();
            } else {
                doc = UtilXML.newDocument();
                root = UtilXML.addNode(doc, "immunizations");
            }
            //add new src
            String[] setId = request.getParameterValues("chkSet");
            if (setId == null) return SUCCESS;

            for (int i = 0; i < setId.length; i++) {
                String sCfgDoc = (new EctImmImmunizationSetData()).getSetXMLDoc(setId[i]);
                Document cfgDoc = UtilXML.parseXML(sCfgDoc);
                NodeList cfgSets = cfgDoc.getElementsByTagName("immunizationSet");
                Element cfgSet = (Element) cfgSets.item(0);
                Node nod = doc.importNode(cfgSet, true);
                root.appendChild(nod);
            }
         
/*
            for(int i = 0; i < cfgSets.getLength(); i++) {
                if(request.getParameter("chkSet".concat(String.valueOf(String.valueOf(i)))) != null && request.getParameter("chkSet".concat(String.valueOf(String.valueOf(i)))).equalsIgnoreCase("on"))
                {
                    Element cfgSet = (Element)cfgSets.item(i);
                    Node nod = doc.importNode(cfgSet, true);
                    root.appendChild(nod);
                }
            }
 */
            if (doc != null) {
                String sXML = UtilXML.toXML(doc);
                if (!imm.saveImmunizations(demographicNo, providerNo, sXML, expectedVersion)) {
                    response.sendError(HttpServletResponse.SC_CONFLICT, "The immunization schedule changed. Reload it before saving, deleting, or restoring.");
                    return NONE;
                }
            }

        } catch (Exception ex) {
            MiscUtils.getLogger().error("Error", ex);
            throw new ServletException("Exception occurred in SaveConfigAction", ex);
        }
        return SUCCESS;
    }
}
