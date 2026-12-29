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

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;


@PageController
public class FrmSelectController extends PageSupport {
    private static Logger logger = MiscUtils.getLogger();
    private final EncounterFormDao encounterFormDao;

    public FrmSelectController(EncounterFormDao encounterFormDao) {
        this.encounterFormDao = encounterFormDao;
    }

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
    @PostMapping("/form/select")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    @Outcome(forward = "/form/setupSelect")
    public String execute(@ModelAttribute FrmSelectForm form)
            throws ServletException, IOException {
        String fwd = form.getForward();
        if (fwd != null) {
            // Hide, Up and Down change the forms at one place; shared places would move or hide every form there.
            ShownEncounterForms.renumber(encounterFormDao);
            if (fwd.compareTo("add") == 0) {
                logger.debug("the add button is pressed");

                String[] selectedAddTypes = form.getSelectedAddTypes();
                if (selectedAddTypes != null) {
                    for (int i = 0; i < selectedAddTypes.length; i++) {
                        addForm(selectedAddTypes[i]);
                    }
                }
            } else if (fwd.compareTo("delete") == 0) {
                logger.debug("the delete button is pressed");
                String[] selectedDeleteTypes = form.getSelectedDeleteTypes();
                if (selectedDeleteTypes != null) {
                    for (int i = 0; i < selectedDeleteTypes.length; i++) {
                        deleteForm(selectedDeleteTypes[i]);
                    }
                }
            } else if (fwd.compareTo("up") == 0) {
                logger.debug("The Move UP button is pressed!");
                String[] selectedMoveUpTypes = form.getSelectedDeleteTypes();
                if (selectedMoveUpTypes != null) {
                    for (int i = 0; i < selectedMoveUpTypes.length; i++) {
                        moveUpOne(selectedMoveUpTypes[i]);
                    }
                }
            } else if (fwd.compareTo("down") == 0) {
                logger.debug("The Move DOWN button is pressed!");
                String[] selectedMoveDownTypes = form.getSelectedDeleteTypes();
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
}
