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
package io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class EctImmCreateImmunizationSetInitController extends PageSupport {
    @RequestMapping(path = "/encounter/immunization/config/CreateInitImmunization",
            method = {RequestMethod.GET, RequestMethod.POST})
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/encounter/immunization/config/CreateImmunizationSetConfig.jsp")
    @Outcome(name = Outcome.INPUT, view = "/WEB-INF/jsp/encounter/immunization/config/CreateImmunizationSetInit.jsp")
    public String execute(HttpServletRequest request, @ModelAttribute EctImmCreateImmunizationSetInitForm form, BindingResult problems,
            PageMessages messages) {
        if (problems.hasErrors()) {
            messages.addErrors(problems);
            return INPUT;
        }
        validate(form, messages);
        if (messages.hasErrors()) {
            return INPUT;
        }

        if (form.getNumCols() != null) form.setNumCols(form.getNumCols().trim());
        if (form.getNumRows() != null) form.setNumRows(form.getNumRows().trim());

        messages.addNoteText("cols: " + form.getNumCols());
        messages.addNoteText("rows: " + form.getNumRows());
        messages.addNoteText("name: " + form.getSetName());

        request.setAttribute("cols", form.getNumCols());
        request.setAttribute("rows", form.getNumRows());
        request.setAttribute("name", form.getSetName());

        return SUCCESS;
    }

    private void validate(EctImmCreateImmunizationSetInitForm form, PageMessages messages) {
        if (form.getSetName() == null || form.getSetName().trim().isEmpty()) {
            messages.addError("Error.setName.missing");
        }
        if (form.getNumRows() == null || form.getNumRows().trim().isEmpty()) {
            messages.addError("Error.numRows.missing");
        } else {
            try {
                int rows = Integer.parseInt(form.getNumRows());
                if (rows <= 0) {
                    messages.addError("Error.numRows.below.zero");
                }
            } catch (NumberFormatException e) {
                messages.addError("Error.numRows.non.numeric");
            }
        }
        if (form.getNumCols() == null || form.getNumCols().trim().isEmpty()) {
            messages.addError("Error.numCols.missing");
        } else {
            try {
                int cols = Integer.parseInt(form.getNumCols());
                if (cols <= 0) {
                    messages.addError("Error.numCols.below.zero");
                }
            } catch (NumberFormatException e) {
                messages.addError("Error.numCols.non.numeric");
            }
        }
    }
}
