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


package io.github.carlos_emr.carlos.form.pageUtil;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;


@PageController
public class FrmSelectController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private static Logger logger = MiscUtils.getLogger();
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    /**
     * Applies the requested Select Forms mutation and returns the setup route so Struts
     * re-renders the panel markup for the administration AJAX shell.
     *
     * <p>This route is POST-only because every supported {@code forward} value mutates
     * encounter form display order. The separate {@code form/setupSelect} action owns the
     * read-only GET rendering path, so non-POST requests are rejected with HTTP 405 and
     * {@code Allow: POST} before the privilege check to prevent CSRF-bypassing mutations.
     *
     * @return {@link #SUCCESS} after applying the requested mutation, or {@link #NONE}
     *         after sending HTTP 405 for a non-POST request
     * @throws ServletException if the servlet container rejects the error response
     * @throws IOException if writing the HTTP 405 response fails
     */
    @RequestMapping(path = "/form/select", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(forward = "/form/setupSelect")
    public String execute() throws ServletException, IOException {
        // Every branch below mutates encounter form display order, and CSRFGuard only
        // validates non-GET methods — so a crafted GET such as
        // /form/select?forward=delete&selectedDeleteTypes=... would hide forms for any
        // signed-in administrator without a token. Reject before the privilege check so
        // no mutation can fire. Rendering the panel is the separate form/setupSelect route;
        // the only caller here is the POST form in formselect.jsp.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_form", "w", null)) {
            throw new SecurityException("missing required sec object (_form)");
        }

        String fwd = this.getForward();
        if (fwd != null) {
            // Hide, Up and Down change the forms at one place; shared places would move or hide every form there.
            ShownEncounterForms.renumber((EncounterFormDao) SpringUtils.getBean(EncounterFormDao.class));
            if (fwd.compareTo("add") == 0) {
                logger.debug("the add button is pressed");

                String[] selectedAddTypes = this.getSelectedAddTypes();
                if (selectedAddTypes != null) {
                    for (int i = 0; i < selectedAddTypes.length; i++) {
                        addForm(selectedAddTypes[i]);
                    }
                }
            } else if (fwd.compareTo("delete") == 0) {
                logger.debug("the delete button is pressed");
                String[] selectedDeleteTypes = this.getSelectedDeleteTypes();
                if (selectedDeleteTypes != null) {
                    for (int i = 0; i < selectedDeleteTypes.length; i++) {
                        deleteForm(selectedDeleteTypes[i]);
                    }
                }
            } else if (fwd.compareTo("up") == 0) {
                logger.debug("The Move UP button is pressed!");
                String[] selectedMoveUpTypes = this.getSelectedDeleteTypes();
                if (selectedMoveUpTypes != null) {
                    for (int i = 0; i < selectedMoveUpTypes.length; i++) {
                        moveUpOne(selectedMoveUpTypes[i]);
                    }
                }
            } else if (fwd.compareTo("down") == 0) {
                logger.debug("The Move DOWN button is pressed!");
                String[] selectedMoveDownTypes = this.getSelectedDeleteTypes();
                if (selectedMoveDownTypes != null) {
                    for (int i = selectedMoveDownTypes.length - 1; i >= 0; i--) {
                        moveDown(selectedMoveDownTypes[i]);
                    }
                }
            }
        }

        return SUCCESS;
    }

    private void addForm(String formName) {
        EncounterFormDao encounterFormDao = (EncounterFormDao) SpringUtils.getBean(EncounterFormDao.class);
        List<EncounterForm> encounterForms = encounterFormDao.findAll();

        int maxCurrentDisplayCount = 0;
        // find the largest current display number
        for (EncounterForm encounterForm : encounterForms) {
            maxCurrentDisplayCount = Math.max(maxCurrentDisplayCount, encounterForm.getDisplayOrder());
        }
        // ++ to get the next number
        maxCurrentDisplayCount++;

        for (EncounterForm encounterForm : encounterForms) {
            if (encounterForm.getFormName().equals(formName)) {
                encounterForm.setDisplayOrder(maxCurrentDisplayCount);
                encounterFormDao.merge(encounterForm);
                return;
            }
        }
    }

    private void deleteForm(String formName) {
        EncounterFormDao encounterFormDao = (EncounterFormDao) SpringUtils.getBean(EncounterFormDao.class);
        List<EncounterForm> encounterForms = encounterFormDao.findAll();

        // go through the forms list and set this form display to 0
        // and any other form with a greater number should be decremented by 1
        List<EncounterForm> tempForms = encounterFormDao.findByFormName(formName);
        for (EncounterForm tempForm : tempForms) {
            int oldDisplayOrder = tempForm.getDisplayOrder();
            for (EncounterForm encounterForm : encounterForms) {
                if (encounterForm.getDisplayOrder() > oldDisplayOrder) {
                    encounterForm.setDisplayOrder(encounterForm.getDisplayOrder() - 1);
                    encounterFormDao.merge(encounterForm);
                } else if (encounterForm.getDisplayOrder() == oldDisplayOrder) {
                    encounterForm.setDisplayOrder(0);
                    encounterFormDao.merge(encounterForm);
                }
            }
        }
    }

    private void moveUpOne(String formName) {
        EncounterFormDao encounterFormDao = (EncounterFormDao) SpringUtils.getBean(EncounterFormDao.class);
        List<EncounterForm> encounterForms = encounterFormDao.findAll();

        int oldPosition = -1;
        for (EncounterForm encounterForm : encounterForms) {
            if (encounterForm.getFormName().equals(formName)) {
                oldPosition = encounterForm.getDisplayOrder();
            }
        }

        // ignore if can't find (-1), ignore if hidden (0), and ignore if already at top (1)
        if (oldPosition > 1) {
            for (EncounterForm encounterForm : encounterForms) {
                if (encounterForm.getDisplayOrder() == oldPosition - 1) {
                    encounterForm.setDisplayOrder(oldPosition);
                    encounterFormDao.merge(encounterForm);
                } else if (encounterForm.getDisplayOrder() == oldPosition) {
                    encounterForm.setDisplayOrder(oldPosition - 1);
                    encounterFormDao.merge(encounterForm);
                }
            }
        }
    }

    private void moveDown(String formName) {
        EncounterFormDao encounterFormDao = (EncounterFormDao) SpringUtils.getBean(EncounterFormDao.class);
        List<EncounterForm> encounterForms = encounterFormDao.findAll();

        int oldPosition = -1;
        for (EncounterForm encounterForm : encounterForms) {
            if (encounterForm.getFormName().equals(formName)) {
                oldPosition = encounterForm.getDisplayOrder();
            }
        }

        // ignore if can't find (-1), ignore if hidden (0)
        if (oldPosition > 0) {
            boolean isLast = true;
            for (EncounterForm encounterForm : encounterForms) {
                if (encounterForm.getDisplayOrder() > oldPosition) {
                    isLast = false;
                }
            }

            // if already last item ignore
            if (!isLast) {
                for (EncounterForm encounterForm : encounterForms) {
                    if (encounterForm.getDisplayOrder() == oldPosition + 1) {
                        encounterForm.setDisplayOrder(oldPosition);
                        encounterFormDao.merge(encounterForm);
                    } else if (encounterForm.getDisplayOrder() == oldPosition) {
                        encounterForm.setDisplayOrder(oldPosition + 1);
                        encounterFormDao.merge(encounterForm);
                    }
                }
            }
        }
    }

    @FormField
    private String[] selectedAddTypes;

    public String[] getSelectedAddTypes() {
        return selectedAddTypes;
    }

    public void setSelectedAddTypes(String[] selectedAddTypes) {
        this.selectedAddTypes = selectedAddTypes;
    }

    @FormField
    private String[] selectedDeleteTypes;

    public String[] getSelectedDeleteTypes() {
        return selectedDeleteTypes;
    }

    public void setSelectedDeleteTypes(String[] selectedDeleteTypes) {
        this.selectedDeleteTypes = selectedDeleteTypes;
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
    private String groupName;

    public String getGroupName() {
        return groupName;
    }

    public void setGroupName(String groupName) {
        this.groupName = groupName;
    }
}
