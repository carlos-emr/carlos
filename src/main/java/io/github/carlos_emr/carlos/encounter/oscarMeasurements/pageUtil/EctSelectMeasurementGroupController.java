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


package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.io.IOException;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroup;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroupStyle;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctStyleSheetBeanHandler;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class EctSelectMeasurementGroupController extends PageSupport {
    /** The forward value (and Struts result) that deletes the selected group. */
    private static final String DELETE = "delete";

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private final SecurityInfoManager securityInfoManager;
    private final MeasurementGroupStyleDao styleDao;
    private final MeasurementGroupDao groupDao;
    private final MeasurementManager measurementManager;

    public EctSelectMeasurementGroupController(SecurityInfoManager securityInfoManager,
            MeasurementGroupStyleDao styleDao, MeasurementGroupDao groupDao, MeasurementManager measurementManager) {
        this.securityInfoManager = securityInfoManager;
        this.styleDao = styleDao;
        this.groupDao = groupDao;
        this.measurementManager = measurementManager;
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/SelectMeasurementGroup",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "type", view = "/WEB-INF/jsp/encounter/oscarMeasurements/ProcessEditMeasurementGroupAction.jsp")
    @Outcome(name = "style", view = "/WEB-INF/jsp/encounter/oscarMeasurements/EditMeasurementGroupStyle.jsp")
    @Outcome(name = "delete", forward = "/encounter/oscarMeasurements/SetupGroupList")
    @Outcome(name = "addDSHTML", view = "/WEB-INF/jsp/encounter/oscarMeasurements/MeasurementGroupDSadd.jsp")
    @Outcome(name = "removeDSHTML", view = "/WEB-INF/jsp/encounter/oscarMeasurements/MeasurementGroupDSremove.jsp")
    public String execute() throws ServletException, IOException {
        // forward=type|style|dsHTML only open an editor; forward=delete removes the whole group,
        // so that one must come from the form's POST, never a link or image tag (issue #3335).
        if (DELETE.equals(forward) && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (actor == null || (!securityInfoManager.hasPrivilege(actor, "_admin", "w", null)
                && !securityInfoManager.hasPrivilege(actor, "_admin.measurements", "w", null))) {
            throw new SecurityException("missing required sec object (_admin.measurements)");
        }
        String groupName = this.getSelectedGroupName();

        // CWE-501: validate groupName at trust boundary — reject control chars and excessive length
        if (groupName == null || groupName.isBlank() || groupName.length() > 100
                || !groupName.matches("[^<>\\p{Cntrl}]+")) {
            throw new SecurityException("Invalid measurement group name");
        }

        MiscUtils.getLogger().debug("The forward message is: " + forward);

        HttpSession session = request.getSession();
        if (DELETE.equals(forward)) {
            session.setAttribute("groupName", groupName);
            deleteGroup(groupName);
            return DELETE;
        }

        // For non-delete paths, store validated groupName for navigation
        // nosemgrep: tainted-session-from-http-request -- groupName validated via regex [^\\p{Cntrl}]+, length-capped to 100
        session.setAttribute("groupName", groupName);

        if ("style".equals(forward)) {
            //get the current style
            EctValidation ectValidation = new EctValidation();
            EctStyleSheetBeanHandler sshd = new EctStyleSheetBeanHandler();
            Collection allStyleSheets = sshd.getStyleSheetNameVector();
            String css = ectValidation.getCssName(groupName);
            request.setAttribute("css", css);
            request.setAttribute("allStyleSheets", allStyleSheets);
            request.setAttribute("groupName", groupName);
            return "style";
        }
        if ("dsHTML".equals(forward)) {

            String state = "addDSHTML";
            String groupId = null;
            boolean propExists = false;
            String propKey = null;

            groupId = measurementManager.findGroupId(groupName);
            propKey = "mgroup.ds.html." + groupId;
            propExists = measurementManager.isProperty(propKey);

            if (propExists) {
                state = "removeDSHTML";
            }
            //set here if if should be addDSHTML or removeDSHTML or completeDSHTML
            return state;
        } else {
            return "type";
        }

    }

    /*****************************************************************************************
     * delete the selected group
     *
     * @return
     ******************************************************************************************/
    private void deleteGroup(String inputGroupName) {

        //MeasurementGroupStyle
        for (MeasurementGroupStyle ms : styleDao.findByGroupName(inputGroupName)) {
            styleDao.remove(ms.getId());
        }

        //MeasurementGroup
        for (MeasurementGroup m : groupDao.findByName(inputGroupName)) {
            groupDao.remove(m.getId());
        }

    }


    private final Map values = new HashMap();

    public void setValue(String key, Object value) {
        values.put(key, value);
    }

    public Object getValue(String key) {
        return values.get(key);
    }

    @FormField
    private String forward;

    public String getForward() {
        return forward;
    }

    public void setForward(String forward) {
        this.forward = forward;
    }

    @FormField
    private String selectedGroupName;

    public String getSelectedGroupName() {
        return selectedGroupName;
    }

    public void setSelectedGroupName(String selectedGroupName) {
        this.selectedGroupName = selectedGroupName;
    }
}
