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

package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.DxDao;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/** The window that searches diagnosis codes for the five fields of the disease registry and of its quick lists. */
@Controller
public class DxCodeSearchController {

    private static final Set<String> CODE_SYSTEMS = Set.of("icd9", "icd10", "ichppccode", "SnomedCore", "msp");
    /** A code, the start of one, or words of a description. */
    private static final Pattern WORDS = Pattern.compile("[A-Za-z0-9.\\- ]{0,100}");

    private final DxDao codes;

    public DxCodeSearchController(@Qualifier("dxDaoImpl") DxDao codes) {
        this.codes = codes;
    }

    /** @param exact whether the code itself was typed; the window ticks it */
    public record Match(String code, String description, boolean exact) { }

    @GetMapping("/oscarResearch/oscarDxResearch/dxResearchCodeSearch")
    @RequiresPrivilege("_dxresearch")
    public String search(@ModelAttribute DxCodeSearchForm form, Model model) {
        String codeType = form.codeType();
        if (codeType == null || !CODE_SYSTEMS.contains(codeType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid codeType parameter");
        }
        List<String> typed = form.typed().stream().map(DxCodeSearchController::searchable).toList();
        model.addAttribute("codeType", codeType);
        model.addAttribute("allMatchedCodes",
                codes.findCodingSystemDescription(codeType, typed.toArray(String[]::new)).stream()
                        .map(found -> match(found, typed)).toList());
        return "oscarResearch/oscarDxResearch/dxResearchCodeSearch";
    }

    private static Match match(Object[] found, List<String> typed) {
        String code = String.valueOf(found[0]);
        return new Match(code, String.valueOf(found[1]), typed.contains(code));
    }

    /** Words with other characters are left out of the search. */
    private static String searchable(String words) {
        if (WORDS.matcher(words).matches()) {
            return words;
        }
        MiscUtils.getLogger().warn("Search for a diagnosis code: left out a word with characters that no code has");
        return "";
    }
}
