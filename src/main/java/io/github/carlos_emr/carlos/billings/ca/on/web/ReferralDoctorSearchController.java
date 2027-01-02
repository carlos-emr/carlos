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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.io.IOException;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.SearchRefDocViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.ReferralDoctorSuggestionLoader;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;

/**
 * The search for a referral doctor: the window that bills, patient records and consultations open, and the suggestions
 * under the field of the bill.
 *
 * @since 2026-04-13
 */
@Controller
public class ReferralDoctorSearchController {

    private final SearchRefDocViewModelAssembler doctors;
    private final ReferralDoctorSuggestionLoader suggestions;

    public ReferralDoctorSearchController(SearchRefDocViewModelAssembler doctors, ReferralDoctorSuggestionLoader suggestions) {
        this.doctors = doctors;
        this.suggestions = suggestions;
    }

    @GetMapping("/billing/CA/ON/ViewSearchRefDoc")
    @RequiresPrivilege("_billing")
    public String show(@ModelAttribute ReferralDoctorSearchForm form, Model model) {
        model.addAttribute("refDocModel", doctors.assemble(form));
        return "billing/CA/ON/searchRefDoc";
    }

    @GetMapping("/billing/CA/ON/ViewSearchRefDocAjax")
    @RequiresPrivilege("_billing")
    public void suggest(@RequestParam(defaultValue = "") String term, HttpServletResponse response) throws IOException {
        JsonResponseWriter.write(response, suggestions.find(term.trim()));
    }
}
