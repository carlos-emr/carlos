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


/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.decisionSupport.model.DSConsequence;
import io.github.carlos_emr.carlos.decisionSupport.model.DSGuideline;
import io.github.carlos_emr.carlos.decisionSupport.service.DSService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * @author apavel
 */

@PageController
public class EctDisplayDecisionSupportAlertsController extends EctDisplayController {
    private static final String CMD = "Guidelines";
    private static final Logger logger = MiscUtils.getLogger();
    private final DSService dsService;

    public EctDisplayDecisionSupportAlertsController(SecurityInfoManager securityInfoManager,
            OscarAppointmentDao oscarAppointmentDao,
            DSService dsService) {
        super(securityInfoManager, oscarAppointmentDao);
        this.dsService = dsService;
    }

    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, PageMessages messages,
            NavBarDisplayDAO Dao) {

        LoggedInInfo loggedInInfo = getLoggedInInfo(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_newCasemgmt.decisionSupportAlerts",
                io.github.carlos_emr.carlos.managers.SecurityInfoManager.READ, bean.demographicNo)) {
            return true; //decisionSupportAlerts link won't show up on new CME screen.
        } else {

            //set lefthand module heading and link
            String winName = "dsalert" + bean.demographicNo;
            String dsPath = request.getContextPath() + "/encounter/decisionSupport/guidelineAction?method=list&provider_no=" + bean.providerNo + "&demographic_no=" + bean.demographicNo + "&parentAjaxId=" + CMD;
            Dao.setLeftHeading(messages.text("global.decisionSupportAlerts"));
            Dao.setLeftPopup(500, 950, winName, dsPath);

            //set the right hand heading link
            Dao.setRightPopup(500, 950, winName, dsPath);

            Dao.setRightHeadingID(CMD);  //no menu so set div id to unique id for this action

            String url;

            List<DSGuideline> dsGuidelines = dsService.getDsGuidelinesByProvider(bean.providerNo);

            String key;

            String BGCOLOUR = request.getParameter("hC");


            for (DSGuideline dsGuideline : dsGuidelines) {
                if (CarlosProperties.getInstance().getProperty("dsa.skip." + dsGuideline.getTitle().replaceAll(" ", "_"), "false").equals("true")) {
                    continue;
                }
                try {
                    List<DSConsequence> dsConsequences = dsGuideline.evaluate(loggedInInfo, bean.demographicNo);
                    if (dsConsequences == null) continue;
                    for (DSConsequence dsConsequence : dsConsequences) {
                        if (dsConsequence.getConsequenceType() != DSConsequence.ConsequenceType.warning)
                            continue;

                        NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
                        winName = dsConsequence.getConsequenceType().toString() + bean.demographicNo;

                        url = "popupPage(500,950,'" + winName + "','" + request.getContextPath() + "/encounter/decisionSupport/guidelineAction?method=detail&guidelineId=" + dsGuideline.getId() + "&provider_no=" + bean.providerNo + "&demographic_no=" + bean.demographicNo + "&parentAjaxId=" + CMD + "'); return false;";
                        //Date date = (Date)curform.get("formDateAsDate");
                        //String formattedDate = DateUtils.getDate(date,dateFormat,request.getLocale());
                        key = StringUtils.maxLenString(dsConsequence.getText(), MAX_LEN_KEY, CROP_LEN_KEY, ELLIPSES);
                        item.setLinkTitle(dsGuideline.getTitle());
                        Dao.addAutoCompleteItem(key, url, BGCOLOUR);
                        item.setURL(url);
                        String strTitle = StringUtils.maxLenString(dsGuideline.getTitle(), MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);
                        item.setTitle(SafeEncode.forHtmlContent(strTitle));
                        if (dsConsequence.getConsequenceStrength() == DSConsequence.ConsequenceStrength.warning) {
                            item.setColour("#ff5409;");
                        }
                        //item.setDate(new Date());
                        Dao.addItem(item);
                    }
                } catch (Exception e) {
                    logger.error("Unable to evaluate patient against a DS guideline '" + dsGuideline.getTitle() + "' of UUID '" + dsGuideline.getUuid() + "'", e);
                }
            }

            return true;
        }
    }

    public String getCmd() {
        return CMD;
    }

    @GetOrPostMapping("/encounter/displayDecisionSupportAlerts")
    @RequiresSignIn("checks _eChart for the patient; a box that needs a right the user lacks stays empty")
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp", onFailure = true)
    public String displayDecisionSupportAlerts(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws IOException, ServletException {
        return execute(request, response, messages);
    }
}
