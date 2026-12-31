/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.contactRegistry;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.consultation.ReferralSpecialistService;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestParam;

/** Consultation details and the separately authorized administrative directory. */
@Controller
public class ReferralSpecialistController {
    private final ReferralSpecialistService specialists;

    public ReferralSpecialistController(ReferralSpecialistService specialists) {
        this.specialists = specialists;
    }

    /** Never serialize the directory record on the consultation form. */
    private record Details(String firstName, String lastName, String streetAddress, String annotation, Integer eformId) {}

    /** Without an id, and for an unknown specialist, the answer is empty. */
    @GetOrPostMapping("/getProfessionalSpecialist")
    @RequiresPrivilege("_con")
    public void get(@RequestParam(name = "id", required = false) String value, LoggedInInfo user,
                    HttpServletResponse response) throws IOException {
        if (value == null || value.isEmpty()) return;

        int id;
        try {
            id = Integer.parseInt(value);
        } catch (NumberFormatException invalid) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        var row = specialists.find(user, id);
        if (row != null) {
            JsonResponseWriter.write(response, new Details(row.getFirstName(), row.getLastName(),
                    row.getStreetAddress(), row.getAnnotation(), row.getEformId()));
        }
    }

    /** Whole records of the directory. The service asks for the right to consultations as well. */
    @GetOrPostMapping("/searchProfessionalSpecialist")
    @RequiresPrivilege("_admin")
    public void search(@RequestParam(name = "keyword", required = false) String keyword, LoggedInInfo user,
                       HttpServletResponse response) throws IOException {
        if (keyword != null && !keyword.isEmpty()) {
            JsonResponseWriter.write(response, specialists.search(user, keyword));
        }
    }
}
