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


package io.github.carlos_emr.carlos.prescript.web;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.prescript.util.DrugPriceEstimate;
import io.github.carlos_emr.carlos.prescript.util.DrugPriceLookup;
import io.github.carlos_emr.carlos.prescript.util.LimitedUseLookup;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * What is known about a drug: its description from DrugRef, its price, the codes for limited use, the dose for the
 * kidneys of a patient. Nothing leaves the server: no page asks another site for a drug by its name. CARLOS Rx has its
 * own page for each.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege("_rx")
public class DrugInformationController {
    /** Where a saved description's strength starts: the first word that begins with a digit. */
    private static final Pattern STRENGTH = Pattern.compile("\\s\\d");

    private final SecurityInfoManager securityInfoManager;
    private final RenalDosingViewModelAssembler renalDosingAssembler;

    DrugInformationController(SecurityInfoManager securityInfoManager,
            RenalDosingViewModelAssembler renalDosingAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.renalDosingAssembler = renalDosingAssembler;
    }

    /** The search of the page sends {@code GN}; links send any of the three, {@code BN} is the key of a product in DrugRef. */
    @GetMapping("/rx/drugInfo")
    public String showDescription(@RequestParam(name = "GN", required = false) String genericName,
            @RequestParam(name = "DIN", required = false) String din,
            @RequestParam(name = "BN", required = false) String productId, Model model) {
        addDescription(selector(genericName), selector(din), selector(productId), model);
        return "rx/DrugInfo";
    }

    @GetMapping("/carlosrx/drugInfo")
    public String showDescriptionInCarlosRx(@RequestParam(name = "GN", required = false) String genericName,
            @RequestParam(name = "DIN", required = false) String din,
            @RequestParam(name = "BN", required = false) String productId, Model model) {
        addDescription(selector(genericName), selector(din), selector(productId), model);
        return "carlosrx/DrugInfo";
    }

    @GetMapping("/rx/ViewDrugPrice")
    public String showPrice(@RequestParam(name = "din", required = false) String din,
            @RequestParam(name = "qty", required = false) String qty, Model model) {
        addPrice(din, qty, model);
        return "rx/DrugPrice";
    }

    @GetMapping("/carlosrx/ViewDrugPrice")
    public String showPriceInCarlosRx(@RequestParam(name = "din", required = false) String din,
            @RequestParam(name = "qty", required = false) String qty, Model model) {
        addPrice(din, qty, model);
        return "carlosrx/DrugPrice";
    }

    @GetMapping("/rx/ViewLimitedUseCode")
    public String showLimitedUseCodes(@RequestParam(name = "din", required = false) String din,
            @RequestParam(name = "randomId", required = false) String randomId, Model model) {
        addLimitedUseCodes(din, randomId, model);
        return "rx/LimitedUseCode";
    }

    @GetMapping("/carlosrx/ViewLimitedUseCode")
    public String showLimitedUseCodesInCarlosRx(@RequestParam(name = "din", required = false) String din,
            @RequestParam(name = "randomId", required = false) String randomId, Model model) {
        addLimitedUseCodes(din, randomId, model);
        return "carlosrx/LimitedUseCode";
    }

    /** Shows weight, creatinine and laboratory values of the patient whom the request names. */
    @GetMapping("/rx/ViewRenalDosing")
    public String showRenalDosing(@RequestParam(name = "atcCode", required = false) String atcCode,
            @RequestParam(name = "demographicNo", required = false) String demographicNo,
            @RequestParam(name = "divId", required = false) String divId,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model)
            throws IOException {
        requireRightToPatient(user, request);
        return renderRenalDosing(user, atcCode, demographicNo, divId, request, response, model, "rx/RenalDosing");
    }

    @GetMapping("/carlosrx/ViewRenalDosing")
    public String showRenalDosingInCarlosRx(@RequestParam(name = "atcCode", required = false) String atcCode,
            @RequestParam(name = "demographicNo", required = false) String demographicNo,
            @RequestParam(name = "divId", required = false) String divId,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model)
            throws IOException {
        requireRightToPatient(user, request);
        return renderRenalDosing(user, atcCode, demographicNo, divId, request, response, model,
                "carlosrx/RenalDosing");
    }

    /** No page of CARLOS opens it; the address stays for pages that clinics have written (#5340). */
    @GetOrPostMapping("/rx/ViewInteractionDisplay")
    public String showInteractions(LoggedInInfo user, HttpServletRequest request, Model model) {
        requireRightToPatient(user, request);
        RxSessionBean bean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r");
        model.addAttribute("page", bean == null
                ? InteractionDisplayViewModel.empty()
                : InteractionDisplayViewModel.fromCheck(bean.checkInteractions()));
        return "rx/InteractionDisplay";
    }

    @GetOrPostMapping("/carlosrx/ViewInteractionDisplay")
    public String showInteractionsInCarlosRx(LoggedInInfo user, HttpServletRequest request, Model model) {
        requireRightToPatient(user, request);
        RxSessionBean bean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r");
        model.addAttribute("page", bean == null
                ? InteractionDisplayViewModel.empty()
                : InteractionDisplayViewModel.fromArray(bean.getInteractions(), bean.getStashSize()));
        return "carlosrx/InteractionDisplay";
    }

    private void requireRightToPatient(LoggedInInfo user, HttpServletRequest request) {
        RxRequestedPatientAccess.require(securityInfoManager, user, request, "_rx", "r");
    }

    private static void addPrice(String din, String qty, Model model) {
        DrugPriceEstimate estimate = DrugPriceEstimate.from(DrugPriceLookup.getPriceInfoForDin(din), qty);
        model.addAttribute("page", DrugPriceViewModel.from(estimate));
    }

    private static void addLimitedUseCodes(String din, String randomId, Model model) {
        model.addAttribute("page", LimitedUseCodeViewModel.from(randomId,
                LimitedUseLookup.getLUInfoForDin(io.github.carlos_emr.carlos.util.StringUtils.noNull(din))));
    }

    private String renderRenalDosing(LoggedInInfo user, String atcCode, String demographicNo, String divId,
            HttpServletRequest request, HttpServletResponse response, Model model, String viewName)
            throws IOException {
        int requestedDemo = RxSessionBeanResolver.requestedDemographicNo(request);
        String resolvedDemoNo = requestedDemo > 0 ? String.valueOf(requestedDemo) : demographicNo;
        RenalDosingViewModelAssembler.AssemblyResult result = renalDosingAssembler.assemble(
                user, atcCode, resolvedDemoNo, divId);
        if (result.state() == RenalDosingViewModelAssembler.ResultState.SERVICE_UNAVAILABLE) {
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return null;
        }
        if (result.state() == RenalDosingViewModelAssembler.ResultState.NO_GUIDANCE) {
            response.setContentType("application/json");
            response.getWriter().write("{\"renalState\":\"no-guidance\"}");
            return null;
        }
        if (result.unusableObservations()) {
            // Keep the N/A panel and Refresh link in the refusal response so a correction
            // can be reread without retaining a previously highlighted recommendation.
            response.setHeader("X-Carlos-Renal-State", "unusable-observations");
        }
        model.addAttribute("page", result.viewModel());
        return viewName;
    }

    private static void addDescription(String genericName, String din, String productId, Model model) {
        List<RxDrugData.MinDrug> matches = new ArrayList<>();
        model.addAttribute("drugInfoMatches", matches);
        model.addAttribute("drugInfoUnavailable", false);
        model.addAttribute("drugInfoSearchTerm", genericName);
        model.addAttribute("drugInfoRequested", genericName != null || productId != null || din != null);
        if (genericName == null && productId == null && din == null) {
            return;
        }
        try {
            RxDrugData data = new RxDrugData();
            // The exact product first: a saved name can hold strength and form, which the search does not match.
            boolean described = (din != null || productId != null)
                    && addMonograph(model, din != null ? data.getDrugByDIN(din) : data.getDrug2(productId), genericName);
            // DrugRef may not know an old or imported DIN any more. Then the page offers the products it finds by the
            // name; it neither stays empty nor describes another product (#4554).
            if (!described && genericName != null) {
                searchByName(model, data, genericName, matches);
            }
        } catch (Exception failure) {
            MiscUtils.getLogger().warn("DrugRef could not describe a drug: {}", LogSafe.exceptionTrace(failure));
            model.addAttribute("drugInfoUnavailable", true);
        }
    }

    /** @return whether there is something to show */
    private static boolean addMonograph(Model model, RxDrugData.DrugMonograph monograph, String genericName) {
        if (monograph == null
                || StringUtils.isBlank(monograph.getName()) && StringUtils.isBlank(monograph.getProduct())) {
            return false;
        }
        model.addAttribute("drugInfoMonograph", monograph);
        if (genericName == null) {
            model.addAttribute("drugInfoSearchTerm",
                    StringUtils.defaultIfBlank(monograph.getName(), monograph.getProduct()));
        }
        return true;
    }

    /**
     * Lists the catalogue products for a drug description. A saved generic name carries its strength
     * and form ("ATORVASTATIN (ATORVASTATIN CALCIUM) 20.0mg tablet"), which the catalogue search does
     * not match, so when the whole description finds nothing its name part, the words before the
     * strength, is searched before the page reports no matches (#4554). The search box then shows the
     * term that found them. A search that cannot answer marks the page unavailable, never empty.
     */
    private static void searchByName(Model model, RxDrugData data, String description,
            List<RxDrugData.MinDrug> matches) {
        String namePart = namePart(description);
        List<String> terms = namePart == null ? List.of(description) : List.of(description, namePart);
        for (String term : terms) {
            RxDrugData.DrugSearch search = data.listDrug2(term);
            if (search == null || search.failed) {
                model.addAttribute("drugInfoUnavailable", true);
                return;
            }
            addMatches(matches, search.getGen());
            addMatches(matches, search.getBrand());
            if (!matches.isEmpty()) {
                model.addAttribute("drugInfoSearchTerm", term);
                return;
            }
        }
    }

    /** The words before the first one that starts with a digit, or null when no strength follows a name. */
    private static String namePart(String description) {
        Matcher strength = STRENGTH.matcher(description);
        if (!strength.find()) {
            return null;
        }
        return StringUtils.trimToNull(description.substring(0, strength.start()));
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive match of the literal "null" a legacy selector may post; not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive match of the literal \"null\" a legacy selector may post; not a security or authorization decision")
    private static String selector(String value) {
        String normalized = StringUtils.trimToNull(value);
        return "null".equalsIgnoreCase(normalized) ? null : normalized;
    }

    private static void addMatches(List<RxDrugData.MinDrug> matches, Iterable<?> entries) {
        if (entries == null) {
            return;
        }
        for (Object entry : entries) {
            if (entry instanceof RxDrugData.MinDrug drug
                    && StringUtils.isNotBlank(drug.getpKey()) && StringUtils.isNotBlank(drug.getName())) {
                matches.add(drug);
            }
        }
    }
}
