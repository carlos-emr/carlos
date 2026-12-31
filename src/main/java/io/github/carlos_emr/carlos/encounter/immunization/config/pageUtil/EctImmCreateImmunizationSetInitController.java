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
import jakarta.validation.Valid;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

@PageController
public class EctImmCreateImmunizationSetInitController extends PageSupport {
    @PostMapping("/encounter/immunization/config/CreateInitImmunization")
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/encounter/immunization/config/CreateImmunizationSetConfig.jsp")
    @Outcome(name = Outcome.INPUT, view = "/WEB-INF/jsp/encounter/immunization/config/CreateImmunizationSetInit.jsp")
    public String execute(HttpServletRequest request, @Valid @ModelAttribute EctImmCreateImmunizationSetInitForm form,
            BindingResult problems, PageMessages messages) {
        if (problems.hasErrors()) {
            messages.addErrors(problems);
            return INPUT;
        }

        messages.addNoteText("cols: " + form.numCols());
        messages.addNoteText("rows: " + form.numRows());
        messages.addNoteText("name: " + form.setName());

        request.setAttribute("cols", form.numCols());
        request.setAttribute("rows", form.numRows());
        request.setAttribute("name", form.setName());

        return SUCCESS;
    }
}
