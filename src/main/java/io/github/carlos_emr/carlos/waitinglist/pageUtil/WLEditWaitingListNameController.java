/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.waitinglist.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.waitinglist.bean.WLWaitingListNameBeanHandler;
import io.github.carlos_emr.carlos.waitinglist.util.WLWaitingListNameUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.Date;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public final class WLEditWaitingListNameController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    @FormField
    private String message = "";

    private final SecurityInfoManager securityInfoManager;

    public WLEditWaitingListNameController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/waitinglist/WLEditWaitingListNameAction", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "continue", view = "/WEB-INF/jsp/waitinglist/EditWaitingListName.jsp")
    @Outcome(name = "failure", view = "/WEB-INF/jsp/waitinglist/EditWaitingListName.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute()
            throws Exception {
        MiscUtils.getLogger().debug("WLEditWaitingListNameController/execute(): just entering.");
        HttpSession session = request.getSession();
        //LazyValidatorForm wlnForm = (LazyValidatorForm) form;

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)) {
            throw new SecurityException("missing required sec object (_demographic r)");
        }

        String actionChosen = request.getParameter("actionChosen");
        String providerNo = (String) session.getAttribute("user");
        String groupNo = "";
        /*String wlNewName = (String) wlnForm.get("wlNewName");
        String wlChangedName = (String) wlnForm.get("wlChangedName");
        String selectedWL = (String) wlnForm.get("selectedWL");
        String selectedWL2 = (String) wlnForm.get("selectedWL2");*/
        int successCode = 0;
        request.setAttribute("message", "");
        setMessage("");

        MiscUtils.getLogger().debug("WLEditWaitingListNameController/execute(): actionChosen = " + actionChosen);
        MiscUtils.getLogger().debug("WLEditWaitingListNameController/execute(): selectedWL = " + selectedWL);
        MiscUtils.getLogger().debug("WLEditWaitingListNameController/execute(): selectedWL2 = " + selectedWL2);

        if (actionChosen != null && !actionChosen.isEmpty()) {

            // Name create/change/delete is a mutation — require POST + write.
            if (!"POST".equalsIgnoreCase(request.getMethod())) {
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                return NONE;
            }
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", null)) {
                throw new SecurityException("missing required sec object (_demographic w)");
            }

            if (wlNewName == null || wlNewName.length() <= 0) {
                wlNewName = wlChangedName;
            }

            ProviderPreference providerPreference = (ProviderPreference) session.getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE);
            if (providerPreference.getMyGroupNo() != null) {
                groupNo = providerPreference.getMyGroupNo();
            }


            try {
                if (providerNo != null && providerNo.length() > 0) {

                    if (actionChosen.equalsIgnoreCase("create")) {
                        if (wlNewName != null && wlNewName.length() > 0) {
                            try {
                                WLWaitingListNameUtil.createWaitingListName(wlNewName, groupNo, providerNo);
                                successCode = 1;
                            } catch (Exception ex1) {
                                if (ex1.getMessage().equals("wlNameExists")) {
                                    setMessage("oscar.waitinglistname.wlNameExists");
                                    //msgs.add(ActionMessages.GLOBAL_MESSAGE,
                                    //		 new ActionMessage("oscar.waitinglistname.wlNameExists"));
                                } else {
                                    setMessage("oscar.waitinglistname.error");
                                    //msgs.add(ActionMessages.GLOBAL_MESSAGE,
                                    //		 new ActionMessage("oscar.waitinglistname.error"));
                                }
                            }
                        }
                    } else if (actionChosen.equalsIgnoreCase("change")) {
                        if (selectedWL != null && selectedWL.length() > 0 &&
                                wlNewName != null && wlNewName.length() > 0) {
                            try {
                                WLWaitingListNameUtil.updateWaitingListName(selectedWL, wlNewName, groupNo, providerNo);
                                successCode = 2;
                            } catch (Exception ex2) {
                                if (ex2.getMessage().equals("wlNameExists")) {
                                    setMessage("oscar.waitinglistname.wlNameExists");
                                    //msgs.add(ActionMessages.GLOBAL_MESSAGE,
                                    //		 new ActionMessage("oscar.waitinglistname.noSuchWL"));
                                } else {
                                    setMessage("oscar.waitinglistname.error");
                                    //msgs.add(ActionMessages.GLOBAL_MESSAGE,
                                    //		 new ActionMessage("oscar.waitinglistname.error"));
                                }
                            }
                        }
                    } else if (actionChosen.equalsIgnoreCase("remove")) {
                        if (selectedWL2 != null && selectedWL2.length() > 0) {
                            MiscUtils.getLogger().debug("WLEditWaitingListNameController/execute(): selectedWL2 = " + selectedWL2);
                            try {
                                WLWaitingListNameUtil.removeFromWaitingListName(selectedWL2, groupNo);
                                successCode = 3;
                            } catch (Exception ex3) {
                                if (ex3.getMessage().equals("wlNameUsed")) {
                                    setMessage("oscar.waitinglistname.wlNameUsed");
                                    //msgs.add(ActionMessages.GLOBAL_MESSAGE,
                                    //		 new ActionMessage("oscar.waitinglistname.wlNameUsed"));
                                } else {
                                    setMessage("oscar.waitinglistname.error");
                                    //msgs.add(ActionMessages.GLOBAL_MESSAGE,
                                    //		 new ActionMessage("oscar.waitinglistname.error"));
                                }
                            }
                        }
                    } else {
                        successCode = 0;
                    }
                }

            } catch (Exception ex) {
                MiscUtils.getLogger().debug("WLEditWaitingListNameController/execute(): Exception: " + ex);
                setMessage("oscar.waitinglistname.error");
                //msgs.add(ActionMessages.GLOBAL_MESSAGE, new ActionMessage("oscar.waitinglistname.error"));
                return "failure";
            }

        }

        if (successCode == 1) {
            setMessage("oscar.waitinglistname.createSuccess");
            //msgs.add(ActionMessages.GLOBAL_MESSAGE, new ActionMessage("oscar.waitinglistname.createSuccess"));
        } else if (successCode == 2) {
            setMessage("oscar.waitinglistname.editSuccess");
            //msgs.add(ActionMessages.GLOBAL_MESSAGE, new ActionMessage("oscar.waitinglistname.editSuccess"));
        } else if (successCode == 3) {
            setMessage("oscar.waitinglistname.removeSuccess");
            //msgs.add(ActionMessages.GLOBAL_MESSAGE, new ActionMessage("oscar.waitinglistname.removeSuccess"));
        } else {
            // no idea if this is good or bad, original author didn't document
        }

        MiscUtils.getLogger().debug("WLEditWaitingListNameController/execute(): groupNo = " + groupNo);
        MiscUtils.getLogger().debug("WLEditWaitingListNameController/execute(): providerNo = " + providerNo);
        MiscUtils.getLogger().debug("WLEditWaitingListNameController/execute(): wlNewName = " + wlNewName);


        WLWaitingListNameBeanHandler wlNameHd = new WLWaitingListNameBeanHandler(groupNo, providerNo);

        String today = UtilDateUtilities.DateToString(new Date(), "yyyy-MM-dd");

        session.setAttribute("waitingListNames", wlNameHd.getWaitingListNameList()); // nosemgrep: tainted-session-from-http-request -- DAO-sourced list from WLWaitingListNameBeanHandler

        session.setAttribute("today", today); // nosemgrep: tainted-session-from-http-request -- server-generated date string from new Date()

        MiscUtils.getLogger().debug("WLEditWaitingListNameController/execute(): getMessage() = " + getMessage());
        request.setAttribute("message", getMessage());
        //saveMessages(request, msgs); //<-- since only one message is needed each time, this function is not needed

        return "continue";
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    @FormField
    private String wlNewName;
    @FormField
    private String wlChangedName;
    @FormField
    private String selectedWL;
    @FormField
    private String selectedWL2;

    public String getWlNewName() {
        return wlNewName;
    }

    public void setWlNewName(String wlNewName) {
        this.wlNewName = wlNewName;
    }

    public String getWlChangedName() {
        return wlChangedName;
    }

    public void setWlChangedName(String wlChangedName) {
        this.wlChangedName = wlChangedName;
    }

    public String getSelectedWL() {
        return selectedWL;
    }

    public void setSelectedWL(String selectedWL) {
        this.selectedWL = selectedWL;
    }

    public String getSelectedWL2() {
        return selectedWL2;
    }

    public void setSelectedWL2(String selectedWL2) {
        this.selectedWL2 = selectedWL2;
    }
}
