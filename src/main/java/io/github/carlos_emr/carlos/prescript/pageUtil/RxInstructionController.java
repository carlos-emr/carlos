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

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Instructions that were used before, for the box of the directions and the box of the special instructions of a card.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege("_rx")
public class RxInstructionController {

    private static final Logger logger = MiscUtils.getLogger();
    private static final int MAX_TERM = 100;

    private final SecurityInfoManager securityInfoManager;
    private final RxManager rxManager;

    RxInstructionController(SecurityInfoManager securityInfoManager, RxManager rxManager) {
        this.securityInfoManager = securityInfoManager;
        this.rxManager = rxManager;
    }

    /**
     * Looks up the earlier instructions for the drug of a card and keeps them with the page of the patient. The page
     * shows them in a window of its own (ViewDisplayMedHistory).
     */
    @PostMapping("/rx/writeScriptListPreviousInstructions")
    public String listPreviousInstructions(@RequestParam(required = false) String randomId, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) {
        RxSessionBean bean = RxRequestedPatientAccess.resolveForRead(securityInfoManager, request, "_rx", "r");
        if (bean == null) {
            return "redirect:/rx/error.html";
        }
        Integer key = cardKey(randomId);
        Prescription rx;
        int demographicNo;
        synchronized (bean) {
            rx = key == null ? null : bean.getStashItem2(key);
            demographicNo = bean.getDemographicNo();
        }
        if (rx == null) {
            logger.warn(key == null ? "listPreviousInstructions: invalid randomId" : "listPreviousInstructions: no stash item found");
        }
        List<HashMap<String, String>> history = rx == null ? new ArrayList<>()
                : RxUtil.getPreviousInstructions(rx, demographicNo, user.getLoggedInProviderNo());
        synchronized (bean) {
            bean.setListMedHistory(history);
        }
        return null;
    }

    /**
     * Suggestions while the prescriber types directions: earlier instructions for the drug of the card that contain
     * the term, or all of them without a term. An unknown card or a term beyond 100 characters has none.
     */
    @GetOrPostMapping({"/rx/writeScriptSuggestInstructions", "/carlosrx/writeScriptSuggestInstructions"})
    public void suggestInstructions(@RequestParam(required = false) String randomId,
            @RequestParam(required = false) String term, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        List<String> suggestions = List.of();
        if (term == null || term.length() <= MAX_TERM) {
            RxSessionBean bean = RxRequestedPatientAccess.resolveForRead(securityInfoManager, request, "_rx", "r");
            Integer key = cardKey(randomId);
            Prescription rx = bean == null || key == null ? null : bean.getStashItem2(key);
            if (rx != null) {
                suggestions = matching(RxUtil.getPreviousInstructions(rx, bean.getDemographicNo(),
                        user.getLoggedInProviderNo()), term == null ? "" : term);
            }
        }
        JsonResponseWriter.write(response, Map.of("results", suggestions));
    }

    /** Suggestions for the special instructions, from the ones that are stored in the clinic. */
    @GetOrPostMapping({"/rx/searchSpecialInstructions", "/carlosrx/searchSpecialInstructions"})
    public void searchSpecialInstructions(@RequestParam(required = false) String query, HttpServletResponse response)
            throws IOException {
        JsonResponseWriter.write(response, Map.of("results", rxManager.getStoredInstructionsMatching(query)));
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of internal domain values")
    private static List<String> matching(List<HashMap<String, String>> history, String term) {
        return history == null ? List.of() : history.stream()
                .map(entry -> StringUtils.trimToEmpty(entry.get("instruction")))
                .filter(text -> !text.isEmpty() && !Strings.CI.equals(text, "null") && Strings.CI.contains(text, term))
                .distinct().toList();
    }

    /** The key of a card, or {@code null} if it is missing or not a number that fits. */
    private static Integer cardKey(String randomId) {
        String key = StringUtils.trimToEmpty(randomId);
        return key.matches(RxStagedCards.UP_TO_NINE_DIGITS) ? Integer.valueOf(key) : null;
    }
}
