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

package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.EncounterTemplateDao;
import io.github.carlos_emr.carlos.commn.model.EncounterTemplate;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.IOException;
import java.util.Objects;

/** Hands the text of an encounter template to the note that is being written. */
@Controller
public class EctInsertTemplateController {
    private final EncounterTemplateDao encounterTemplateDao;

    public EctInsertTemplateController(EncounterTemplateDao encounterTemplateDao) {
        this.encounterTemplateDao = encounterTemplateDao;
    }

    /**
     * @param version {@code 2} for the bare text, which the chart asks for; otherwise a page whose script puts the text
     *                into the window that opened it
     */
    // The script of the Ocean Toolbar, which CARLOS cannot change, uses the .do address of OSCAR 19.
    @GetOrPostMapping({"/encounter/InsertTemplate", "/oscarEncounter/InsertTemplate.do"})
    @RequiresPrivilege("_newCasemgmt.templates")
    public String show(@RequestParam(required = false) String templateName,
            @RequestParam(required = false) String version, Model model,
            HttpServletResponse response) throws IOException {
        if (templateName == null || templateName.isBlank()) {
            return "encounter/InsertTemplate";
        }
        EncounterTemplate template = encounterTemplateDao.find(templateName);
        String value = template != null ? Objects.toString(template.getEncounterTemplateValue(), "") : "";
        if ("2".equals(version)) {
            response.setContentType("text/plain; charset=UTF-8");
            response.getWriter().write(value);
            return null;
        }
        if (template != null) {
            model.addAttribute("templateValue", value);
        }
        return "encounter/InsertTemplate";
    }
}
