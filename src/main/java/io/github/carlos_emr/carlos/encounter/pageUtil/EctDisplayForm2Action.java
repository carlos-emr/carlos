/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.form.gate.FormViewRoutes;
import io.github.carlos_emr.carlos.lab.LabRequestReportLink;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;

import jakarta.servlet.http.HttpServletRequest;
import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class EctDisplayForm2Action extends EctDisplayAction {

    private static Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper FORM_ACTION_JSON = new ObjectMapper();

    private String cmd = "forms";
    private String menuId = "1";

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, NavBarDisplayDAO Dao) {
        LoggedInInfo loggedInInfo = getLoggedInInfo(request);

        String appointmentNo = bean.appointmentNo;
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_form", "r", null)) {
            return true; // The link of form won't show up on new CME screen.
        } else {
            try {

                String winName = "Forms" + bean.demographicNo;

                // set text for lefthand module title
                Dao.setLeftHeading(getText("encounter.Index.msgForms"));
                // set link for lefthand module title
                Dao.setLeftPopup(600, 700, winName, request.getContextPath() + "/encounter/ViewFormlist?demographic_no=" + bean.demographicNo);

                // we're going to display a pop up menu of forms so we set the menu title and id num of menu
                Dao.setRightHeadingID(menuId);
                Dao.setMenuHeader(getText("encounter.LeftNavBar.AddFrm"));
                // Refresh the Forms module after a new form opened from this menu closes.
                Dao.setTrackHeadingPopups(true);
                StringBuilder url;
                String serviceDateStr;
                StringBuilder strTitle;
                String fullTitle;
                Date date = null;
                String key;
                long hash;
                // grab all of the forms
                EncounterFormDao encounterFormDao = (EncounterFormDao) SpringUtils.getBean(EncounterFormDao.class);
                List<EncounterForm> encounterForms = encounterFormDao.findAll();
                Collections.sort(encounterForms, EncounterForm.BC_FIRST_COMPARATOR);

                String BGCOLOUR = request.getParameter("hC");
                for (EncounterForm encounterForm : encounterForms) {
                    if (EctFormData.isRemovedCaisiForm(encounterForm.getFormName())) {
                        continue;
                    }

                    winName = encounterForm.getFormName() + bean.demographicNo;

                    String table = encounterForm.getFormTable();
                    if (!table.equalsIgnoreCase("")) {

                        // The item links to formId=latest, so it must be dated and titled from the
                        // row that shortcut opens (last edited, then highest ID), not from the most
                        // recently created row: for a form updated in place those differ (#4678).
                        EctFormData.PatientForm pfrm = EctFormData.getShortcutLatestPatientForm(bean.demographicNo, table);
                        // if a form has been started for the patient, create a module item for it
                        if (pfrm != null) {

                            NavBarDisplayDAO.Item item = NavBarDisplayDAO.Item();

                            // convert date to that specified in base class
                            DateFormat formatter = new SimpleDateFormat(EctFormData.DATETIME_FORMAT);
                            // A row without an edit time is only chosen when every row lacks one;
                            // label it blank rather than failing the whole module.
                            serviceDateStr = pfrm.edited != null ? pfrm.getEdited() : "";

                            // Reset per item so an unparseable date never inherits the previous form's.
                            date = null;
                            try {
                                if (!serviceDateStr.isEmpty()) {
                                    date = formatter.parse(serviceDateStr);
                                }
                            } catch (ParseException ex) {
                                logger.debug("EctDisplayForm2Action: Error creating date " + ex.getMessage());
                            }

                            item.setDate(date);

                            fullTitle = encounterForm.getFormName();
                            strTitle = new StringBuilder(StringUtils.maxLenString(fullTitle, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES));

                            if (table.equals("formLabReq07")) {
                                Long reportId = null;

                                HashMap<String, Object> res = LabRequestReportLink.getLinkByRequestId("formLabReq07", Long.valueOf(pfrm.getFormId()));
                                reportId = (Long) res.get("report_id");

                                if (reportId == null) {
                                    strTitle.insert(0, "*");
                                    strTitle.append("*");
                                }
                            }
                            winName = winName + serviceDateStr;
                            hash = NavBarDisplayDAO.popupWindowHash(winName);
                            url = new StringBuilder(
                                    "popupPage(700,960,'" + hash + "started', '" +
                                            request.getContextPath() +
                                            "/form/forwardshortcutname?formname="
                                            + encounterForm.getFormName() +
                                            "&demographic_no=" + bean.demographicNo +
                                            (appointmentNo != null ? "&appointmentNo=" + appointmentNo : "")
                                            + "&formId=latest" + "');");

                            key = StringUtils.maxLenString(fullTitle, MAX_LEN_KEY, CROP_LEN_KEY, ELLIPSES) + "(" + serviceDateStr + ")";

                            // auto completion arrays and colour code are set
                            Dao.addAutoCompleteItem(key, url.toString(), BGCOLOUR);

                            // set item href text
                            item.setTitle(SafeEncode.forHtmlContent(strTitle.toString()));
                            // set item link
                            url.append("return false;");
                            item.setURL(url.toString());
                            // set item link title text
                            item.setLinkTitle(fullTitle + " " + serviceDateStr);


                            // formONAR and formONAREnhancedRecord tables removed (deprecated 2026-03-25)
                            Dao.addItem(item);
                        }
                    }

                    // we add all unhidden forms to the pop up menu
                    if (!encounterForm.isHidden()) {
                        hash = NavBarDisplayDAO.popupWindowHash(winName);
                        // Legacy form_value stores paths like "../form/formX.jsp?demographic_no=".
                        // Form JSPs now live under /WEB-INF/jsp/form/ and are served by the
                        // form/* Struts wildcard action, so translate the legacy path to the
                        // new action route to avoid 404s. Fall back to the legacy value if
                        // the form is not in the allow-list (e.g. custom/extension forms).
                        String legacyFormValue = encounterForm.getFormValue();
                        String resolvedActionPath = FormViewRoutes.resolveActionPath(legacyFormValue);
                        String formUrlBase = (resolvedActionPath != null)
                                ? request.getContextPath() + resolvedActionPath
                                : legacyFormValue;
                        String newFormPath = formUrlBase + bean.demographicNo + "&formId=0&provNo=" + bean.providerNo + "&parentAjaxId=" + cmd + ((appointmentNo != null) ? "&appointmentNo=" + appointmentNo : "");
                        Dao.addPopUpMenu(700, 960, String.valueOf(hash) + "new", newFormPath);
                        key = StringUtils.maxLenString(encounterForm.getFormName(), MAX_LEN_KEY, CROP_LEN_KEY, ELLIPSES) + " (new)";
                        Dao.addPopUpText(encounterForm.getFormName());

                        // auto completion arrays and colour code are set
                        // JSON arguments let the legacy dispatcher invoke the same guard without eval.
                        // LeftNavBarDisplay encodes the complete expression for its JavaScript block.
                        Dao.addAutoCompleteItem(key, "openEncounterForm.apply(null,"
                                + FORM_ACTION_JSON.writeValueAsString(new String[] {
                                        newFormPath, hash + "new", encounterForm.getFormName()}) + ");", BGCOLOUR);
                    }
                }
                Dao.setRightURL("return !showMenu('" + menuId + "', event);");

                // sort module items, i.e. forms, from most recently edited to more distant
                Dao.sortItems(NavBarDisplayDAO.DATESORT_ASC);
            } catch (Exception e) {
                logger.error("EctDisplayForm2Action SQL ERROR:", e);
                return false;
            }

            return true;
        }
    }

    @Override
    public String getCmd() {
        return cmd;
    }
}
