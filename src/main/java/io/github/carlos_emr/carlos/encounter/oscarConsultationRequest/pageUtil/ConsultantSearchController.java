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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Suggests consultants while a name is typed into the filter of the list of consultations.
 *
 * <p>Only specialists that at least one request was sent to are suggested, and only when their name contains every
 * part of the keyword. The keyword is never logged.</p>
 *
 * @since 2026-09-30
 */
@Controller
public class ConsultantSearchController {

    static final int MAX_RESULTS = 20;
    static final int MIN_KEYWORD_LENGTH = 2;
    static final int MAX_KEYWORD_LENGTH = 100;

    private final ConsultationRequestDao consultationRequestDao;

    public ConsultantSearchController(ConsultationRequestDao consultationRequestDao) {
        this.consultationRequestDao = consultationRequestDao;
    }

    @GetOrPostMapping("/encounter/consultation/searchConsultants")
    @RequiresPrivilege("_con")
    public void search(@RequestParam(defaultValue = "") String keyword, HttpServletResponse response) throws IOException {
        JsonResponseWriter.write(response, consultants(keyword.trim()));
    }

    private List<Suggestion> consultants(String keyword) {
        if (keyword.length() < MIN_KEYWORD_LENGTH || keyword.length() > MAX_KEYWORD_LENGTH) {
            return List.of();
        }
        return consultationRequestDao.searchDistinctConsultants(keyword, MAX_RESULTS).stream().limit(MAX_RESULTS)
                .map(consultant -> new Suggestion(consultant.label(), consultant.id())).toList();
    }

    /** The names are those that the script of the list reads. */
    private record Suggestion(String label, Integer value) {
    }
}
