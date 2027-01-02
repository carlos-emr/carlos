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

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.demographic.cdsimport.assembler.CdsSourceFieldsViewModelAssembler;
import java.util.Set;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Clinical category source values require patient read authorization independently of import operator access. */
@Controller
public class ViewCdsSourceFieldsController {
    private final CdsSourceFieldsViewModelAssembler assembler;
    private final CdsWebService web;

    public ViewCdsSourceFieldsController(CdsWebService web, CdsSourceFieldsViewModelAssembler assembler) {
        this.web = web;
        this.assembler = assembler;
    }

    /** The links of the chart lead here. The right for the patient and the category is checked by the assembler. */
    @GetMapping("/demographic/cdsSourceFields")
    @RequiresPrivilege("_demographic")
    public String show(@ModelAttribute ViewCdsSourceFieldsForm form, HttpServletRequest request, HttpServletResponse response,
            Model model) throws Exception {
        try {
            var actor = web.authenticated(request);
            web.readOnlyParameters(request, Set.of("demographicNo", "category", "after", "reviewAfter"));
            model.addAttribute("model",
                    assembler.assemble(actor, form.demographicNo(), form.category(), form.after(), form.reviewAfter()));
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("X-Content-Type-Options", "nosniff");
            return "demographic/cdsSourceFields";
        } catch (SecurityException failure) {
            throw failure;
        } catch (Exception failure) {
            web.failure(response, failure);
            return null;
        }
    }
}
