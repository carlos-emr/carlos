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
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.eform.web;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.math.NumberUtils;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.eform.service.EFormLibraryService;

/**
 * The toolbar of an open eForm reports here that a script of the form has failed.
 *
 * @since 2026-01-24
 */
@Controller
public class EFormErrorController {

    private final EFormLibraryService library;

    public EFormErrorController(EFormLibraryService library) {
        this.library = library;
    }

    /**
     * Marks the form as unstable. The answer is always empty and never a failure, which the failing form could not use. The
     * report also has the text of the failure, {@code error}. It can name a patient, so it is not kept.
     */
    @PostMapping("/eform/logEformError")
    @RequiresPrivilege("_eform")
    public void report(@RequestParam(required = false) String formId, HttpServletResponse response) {
        int id = NumberUtils.toInt(formId, 0);
        if (id > 0) {
            library.markUnstable(id);
        }
        response.setStatus(HttpServletResponse.SC_OK);
    }
}
