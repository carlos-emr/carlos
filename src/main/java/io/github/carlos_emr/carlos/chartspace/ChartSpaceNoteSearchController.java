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
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.web.CaseManagementViewController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;

/**
 * {@code POST encounter/chartspace/noteSearch}: the patient's encounter notes that contain the
 * chart search's words (#4349), as JSON {@code {total, hits: [{anchor, date, provider, snippet}]}}.
 *
 * <p>A read sent as a POST so the words, which can be clinical text, stay out of the URL and the
 * access logs; CSRFGuard checks its token. It makes the legacy note list's checks: ChartSpace's
 * patient checks ({@link ChartSpaceRequestValidator}: {@code _eChart}, {@code _demographic}, record
 * access, and the program domain whatever {@code program_domain.show_echart} says) and
 * {@code _casemgmt.notes r}, as {@code CaseManagementViewController.viewNotesOpt} does, and filters the notes by the same live active roles and provider number. The
 * words are never logged or echoed. {@code fresh=1} (sent by the page when a
 * new search starts) reloads the notes rather than using the ones kept from the last search.</p>
 *
 * @since 2026-12-04
 */
@Controller
public class ChartSpaceNoteSearchController {

    private final ChartSpaceRequestValidator validator;
    private final SecurityInfoManager securityInfoManager;
    private final ChartSpaceNoteSearchLoader loader;

    public ChartSpaceNoteSearchController(ChartSpaceRequestValidator validator, SecurityInfoManager securityInfoManager,
            ChartSpaceNoteSearchLoader loader) {
        this.validator = validator;
        this.securityInfoManager = securityInfoManager;
        this.loader = loader;
    }

    /** The chart's program; a method of its own because it reads the database, which a unit test replaces. */
    String chartProgram(HttpServletRequest request, LoggedInInfo login) {
        return ChartProgramContext.resolveForPrint(request, login);
    }

    @PostMapping("/encounter/chartspace/noteSearch")
    @RequiresSignIn("checks _eChart, _demographic and _casemgmt.notes for the patient")
    public void search(@RequestParam(required = false) String demographicNo, @RequestParam(required = false) String q,
            @RequestParam(required = false) String fresh, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        ChartSpaceRequestValidator.Validated validated = validator.validate(user, demographicNo);
        // The notes are refused outside the program domain even where program_domain.show_echart
        // lets the chart open, as the legacy note list refuses them.
        validator.requireNotesInProgramDomain(validated);
        int patient = validated.demographicNo();
        PatientRecordAccess.require(securityInfoManager, user, String.valueOf(patient), "_casemgmt.notes", "r");

        // As the legacy note list: a session without sign-in roles has expired, and the notes are
        // filtered by the login's live active roles and provider number, not the names the session
        // stored at sign-in (#6958).
        HttpSession session = request.getSession(false);
        String provider = user.getLoggedInProviderNo();
        if (session == null || session.getAttribute("userrole") == null || StringUtils.isBlank(provider)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        String role = CaseManagementViewController.resolveLiveRoleCsv(securityInfoManager, user);
        String words = ChartSpaceNoteSearchLoader.normalize(q)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST));

        // The chart's program, read as the block endpoint reads it; never issued or widened here.
        String program = chartProgram(request, user);
        if ("1".equals(fresh)) {
            loader.forget(patient);
        }
        JsonResponseWriter.write(response, loader.search(user, patient, role, provider, program, words));
    }
}
