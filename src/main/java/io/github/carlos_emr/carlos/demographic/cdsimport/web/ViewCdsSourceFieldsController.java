/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.web;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.demographic.cdsimport.assembler.CdsSourceFieldsViewModelAssembler;
import java.util.Set;

import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Clinical category source values require patient read authorization independently of import operator access. */
@PageController
public class ViewCdsSourceFieldsController extends PageSupport {
    private final transient CdsSourceFieldsViewModelAssembler assembler;
    private final transient CdsWebService web;

    public ViewCdsSourceFieldsController(
            CdsWebService web,
            CdsSourceFieldsViewModelAssembler assembler) {
        this.web = web;
        this.assembler = assembler;
    }

    @GetMapping("/demographic/cdsSourceFields")
    @RequiresPrivilege("_demographic")
    @Outcome(name = "input", status = 400)
    @Outcome(view = "/WEB-INF/jsp/demographic/cdsSourceFields.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute ViewCdsSourceFieldsForm form, BindingResult problems, PageMessages messages) throws Exception {
        if (problems.hasErrors()) {
            messages.addErrors(problems);
            return INPUT;
        }
        try {
            var actor = web.authenticated(request);
            web.readOnlyParameters(
                    request, Set.of("demographicNo", "category", "after", "reviewAfter"));
            request.setAttribute(
                    "model",
                    assembler.assemble(actor, form.getDemographicNo(), form.getCategory(), form.getAfter(), form.getReviewAfter()));
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("X-Content-Type-Options", "nosniff");
            return SUCCESS;
        } catch (SecurityException failure) {
            throw failure;
        } catch (Exception failure) {
            web.failure(response, failure);
            return NONE;
        }
    }
}
