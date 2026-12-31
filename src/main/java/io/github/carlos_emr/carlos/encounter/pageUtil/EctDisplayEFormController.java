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

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.eform.EFormRoleAccess;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.util.StringUtils;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.*;

@PageController
public class EctDisplayEFormController extends EctDisplayController {
    private static final Logger logger = MiscUtils.getLogger();
    //private final static String BGCOLOUR = "11CC00";
    private static final String cmd = "eforms";

    public EctDisplayEFormController(SecurityInfoManager securityInfoManager, OscarAppointmentDao oscarAppointmentDao) {
        super(securityInfoManager, oscarAppointmentDao);
    }

    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, PageMessages messages,
            NavBarDisplayDAO Dao) {
        try {
            io.github.carlos_emr.carlos.utility.LoggedInInfo loggedInInfo = getLoggedInInfo(request);
            String providerNo = loggedInInfo != null ? loggedInInfo.getLoggedInProviderNo() : null;
            boolean hasProvider = org.apache.commons.lang3.StringUtils.isNotBlank(providerNo);

            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", "r", null)) {
                return true; //eforms link won't show up on new CME screen.
            } else {

                String omitTypeStr = request.getParameter("omit");
                String[] omitTypes = new String[0];
                if (omitTypeStr != null) {
                    omitTypes = omitTypeStr.split(",");
                }

                //set lefthand module heading and link
                String winName = "eForm" + bean.demographicNo;
                Dao.setLeftHeading(messages.text("global.eForms"));
                Dao.setLeftPopup(500, 950, winName, request.getContextPath() + "/eform/efmpatientformlist?demographic_no=" + bean.demographicNo + "&apptProvider=" + bean.getCurProviderNo() + "&appointment=" + bean.appointmentNo + "&parentAjaxId=" + cmd);

                //set the right hand heading link
                winName = "AddeForm" + bean.demographicNo;
                Dao.setRightPopup(500, 950, winName, request.getContextPath() + "/eform/efmformslistadd?demographic_no=" + bean.demographicNo + "&appointment=" + bean.appointmentNo + "&parentAjaxId=" + cmd);
                Dao.setRightHeadingID(cmd);  //no menu so set div id to unique id for this action

                String url;
                String key;
                long hash;
                String BGCOLOUR = request.getParameter("hC");
                String roleName = hasProvider ? null : getRoleNames(request);
                Object sessionProvider = request.getSession().getAttribute("user");
                if (!hasProvider && (!(sessionProvider instanceof String id) || securityInfoManager.isRoleGroup(id))) {
                    // The fallback CSV includes the session provider. Keep only actual role names.
                    roleName = (String) request.getSession().getAttribute("userrole");
                    sessionProvider = null;
                }
                var eForms = hasProvider
                        ? EFormUtil.listEFormsForLogin(loggedInInfo, EFormUtil.DATE, EFormUtil.CURRENT, null)
                        : EFormUtil.listEForms(EFormUtil.DATE, EFormUtil.CURRENT, roleName);
                for (int i = 0; i < eForms.size(); ++i) {
                    HashMap<String, ? extends Object> curform = eForms.get(i);
                    winName = (String) curform.get("formName") + bean.demographicNo;
                    hash = NavBarDisplayDAO.popupWindowHash(winName);
                    url = "popupPage(700, 800,'" + hash + "','" + request.getContextPath() + "/eform/efmformadd_data?fid=" + curform.get("fid") + "&demographic_no=" + bean.demographicNo + "&appointment=" + bean.appointmentNo + "&parentAjaxId=" + cmd + "','" + curform.get("fid") + "_" + bean.demographicNo + "');";
                    logger.debug("SETTING EFORM URL " + url);
                    key = StringUtils.maxLenString((String) curform.get("formName"), MAX_LEN_KEY, CROP_LEN_KEY, ELLIPSES) + " (new)";
                    Dao.addAutoCompleteItem(key, url, BGCOLOUR);
                }

                eForms.clear();

                //I've put in an arbitrary limit here of 100. Some people use a single eform/patient for
                //logging calls, etc. This makes this result set huge. People can click on the eform tab and view the full
                //history if they need to.
                List<EFormData> eFormDatas = EFormUtil.listPatientEformsCurrent(Integer.valueOf(bean.demographicNo), true, 0, 100);
                // filterRoles returns a new list; the panel lists only the copies the login's role may see.
                if (hasProvider) {
                    eFormDatas = EFormRoleAccess.filterRoles(eFormDatas,
                            OscarRoleObjectPrivilege.providerGroup(securityInfoManager, providerNo),
                            OscarRoleObjectPrivilege.resolveActiveRoleNames(securityInfoManager, loggedInInfo));
                } else {
                    eFormDatas = EFormRoleAccess.filterRolesWithoutLogin(eFormDatas, roleName, sessionProvider);
                }
                //Collections.sort(eFormDatas, EFormData.FORM_DATE_COMPARATOR);
                //Collections.reverse(eFormDatas);

                java.util.Set<Integer> latestShowLatestOnlyIds = null;
                boolean hasShowLatestOnly = false;
                for (EFormData eFormData : eFormDatas) {
                    if (eFormData.isShowLatestFormOnly()) {
                        hasShowLatestOnly = true;
                        break;
                    }
                }
                if (hasShowLatestOnly) {
                    latestShowLatestOnlyIds = EFormUtil.findLatestShowLatestFormOnlyIds(Integer.valueOf(bean.demographicNo));
                }

                for (EFormData eFormData : eFormDatas) {
                    if (eFormData.isShowLatestFormOnly()) {
                        boolean isLatest = latestShowLatestOnlyIds != null
                                ? latestShowLatestOnlyIds.contains(eFormData.getId())
                                : EFormUtil.isLatestShowLatestFormOnlyPatientForm(eFormData.getId());
                        if (!isLatest) {
                            continue;
                        }
                    }

                    boolean skip = false;
                    for (int x = 0; x < omitTypes.length; x++) {
                        if (omitTypes[x].equals(eFormData.getFormName())) {
                            skip = true;
                            break;
                        }
                    }
                    if (skip)
                        continue;

                    NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();
                    winName = eFormData.getFormName() + bean.demographicNo;
                    hash = NavBarDisplayDAO.popupWindowHash(winName);
                    url = "popupPage( 800, 960, '" + hash + "', '" + request.getContextPath() + "/eform/efmshowform_data?fdid=" + eFormData.getId() + "&appointment=" + bean.appointmentNo + "&parentAjaxId=" + cmd + "');";
                    String formattedDate = DateUtils.formatDate(eFormData.getFormDate(), request.getLocale());
                    key = StringUtils.maxLenString(eFormData.getFormName(), MAX_LEN_KEY, CROP_LEN_KEY, ELLIPSES) + "(" + formattedDate + ")";
                    item.setLinkTitle(eFormData.getSubject());
                    Dao.addAutoCompleteItem(key, url, BGCOLOUR);
                    url += "return false;";
                    item.setURL(url);
                    String strTitle = StringUtils.maxLenString(eFormData.getFormName() + ": " + eFormData.getSubject(), MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES);

                    item.setTitle(SafeEncode.forHtmlContent(strTitle));
                    item.setDate(eFormData.getFormDate());
                    Dao.addItem(item);
                }

                return true;
            }
        } catch (Exception e) {
            logger.error("Unexpected error", e);
            throw (new RuntimeException(e));
        }
    }

    public String getCmd() {
        return cmd;
    }

    @GetOrPostMapping("/encounter/displayEForms")
    @RequiresSignIn("checks _eChart for the patient; a box that needs a right the user lacks stays empty")
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp", onFailure = true)
    public String displayEForms(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws IOException, ServletException {
        return execute(request, response, messages);
    }
}
