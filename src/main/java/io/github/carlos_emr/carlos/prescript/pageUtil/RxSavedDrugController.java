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


package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.service.RxSavedDrugService;
import io.github.carlos_emr.carlos.utility.DatabaseWriteConflict;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Map;

/**
 * Changes of a drug that is saved in the chart, from the list of the medications.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
public class RxSavedDrugController {

    private final SecurityInfoManager securityInfoManager;
    private final RxSavedDrugService drugs;

    RxSavedDrugController(SecurityInfoManager securityInfoManager, RxSavedDrugService drugs) {
        this.securityInfoManager = securityInfoManager;
        this.drugs = drugs;
    }

    /**
     * Marks a drug as long-term medication or not.
     *
     * <p>Answers JSON: {@code success}, and {@code error} when the page has a text for the reason. The drug must
     * belong to the patient whose page the request names, never to the one that was opened last (#3875).</p>
     */
    @PostMapping({"/rx/updateLongTermStatus", "/carlosrx/updateLongTermStatus"})
    public void updateLongTermStatus(@RequestParam(required = false) String ltDrugId,
            @RequestParam(required = false) String isLongTerm, @RequestParam(required = false) String originalVersion,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        // A malformed id is answered like a missing one.
        if (ltDrugId == null || !ltDrugId.matches(RxStagedCards.UP_TO_NINE_DIGITS)) {
            JsonResponseWriter.write(response, Map.of("success", false));
            return;
        }
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return;
        }
        Long shownVersion;
        try {
            shownVersion = RxSourceVersionValidator.originalVersion(originalVersion);
        } catch (IllegalArgumentException _) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        try {
            switch (drugs.changeLongTerm(user, bean.getDemographicNo(), Integer.parseInt(ltDrugId), shownVersion,
                    Boolean.parseBoolean(isLongTerm))) {
                case DONE -> JsonResponseWriter.write(response, Map.of("success", true));
                case ARCHIVED -> JsonResponseWriter.write(response, Map.of("success", false));
                case TREATMENT_TYPE_REQUIRES_REVIEW -> JsonResponseWriter.write(response,
                        Map.of("success", false, "error", "TREATMENT_TYPE_REQUIRES_REVIEW"));
                case NOT_FOUND -> response.sendError(HttpServletResponse.SC_NOT_FOUND);
                case OTHER_PATIENT -> response.sendError(HttpServletResponse.SC_FORBIDDEN);
                case CHANGED_SINCE_SHOWN -> response.sendError(HttpServletResponse.SC_CONFLICT);
                default -> throw new IllegalStateException("No answer for this outcome");
            }
        } catch (RxSavedDrugService.NotSavedException _) {
            JsonResponseWriter.write(response, Map.of("success", false));
        } catch (RuntimeException failure) {
            if (!(failure instanceof RxSourceVersionValidator.Conflict) && !DatabaseWriteConflict.isConflict(failure)) {
                throw failure;
            }
            JsonResponseWriter.write(response, HttpServletResponse.SC_CONFLICT,
                    Map.of("success", false, "error", "RX_SOURCE_CHANGED"));
        }
    }
}
