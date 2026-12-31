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
 * Modifications by CARLOS Contributors, 2026: rewritten from CodeSearchService2Action.java.
 */
package io.github.carlos_emr.carlos.commn.web;

import java.io.IOException;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.AbstractCodeSystemDao;
import io.github.carlos_emr.carlos.commn.dao.CodeSystemDaoResolver;
import io.github.carlos_emr.carlos.util.LabelValueBean;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import jakarta.servlet.http.HttpServletResponse;

/** Suggests diagnosis codes while the user types in the form of an episode. */
@Controller
public class CodeSearchController {

    private final CodeSystemDaoResolver codeSystems;

    public CodeSearchController(CodeSystemDaoResolver codeSystems) {
        this.codeSystems = codeSystems;
    }

    /** The right is the one that opens the form. The code tables hold no patient data. */
    @GetMapping("/CodeSearch")
    @RequiresPrivilege("_demographic")
    public void suggest(@RequestParam String codingSystem, @RequestParam(defaultValue = "") String term,
                        HttpServletResponse response) throws IOException {
        AbstractCodeSystemDao<?> codes = codesOf(codingSystem);
        List<LabelValueBean> suggestions = term.isEmpty() ? List.of() : codes.searchCode(term).stream()
                .map(code -> new LabelValueBean(code.getDescription(), code.getCode())).toList();
        JsonResponseWriter.write(response, suggestions);
    }

    private AbstractCodeSystemDao<?> codesOf(String codingSystem) {
        try {
            // The configured list of systems (dxResearch_coding_sys) may hold a space after a comma.
            return codeSystems.resolve(codingSystem.trim());
        } catch (IllegalArgumentException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }
}
