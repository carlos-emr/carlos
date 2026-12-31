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

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;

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

    DrugInformationController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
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
    public String showPrice() {
        return "rx/DrugPrice";
    }

    @GetMapping("/carlosrx/ViewDrugPrice")
    public String showPriceInCarlosRx() {
        return "carlosrx/DrugPrice";
    }

    @GetMapping("/rx/ViewLimitedUseCode")
    public String showLimitedUseCodes() {
        return "rx/LimitedUseCode";
    }

    @GetMapping("/carlosrx/ViewLimitedUseCode")
    public String showLimitedUseCodesInCarlosRx() {
        return "carlosrx/LimitedUseCode";
    }

    /** Shows weight, creatinine and laboratory values of the patient whom the request names. */
    @GetMapping("/rx/ViewRenalDosing")
    public String showRenalDosing(LoggedInInfo user, HttpServletRequest request) {
        requireRightToPatient(user, request);
        return "rx/RenalDosing";
    }

    @GetMapping("/carlosrx/ViewRenalDosing")
    public String showRenalDosingInCarlosRx(LoggedInInfo user, HttpServletRequest request) {
        requireRightToPatient(user, request);
        return "carlosrx/RenalDosing";
    }

    /** No page of CARLOS opens it; the address stays for pages that clinics have written (#5340). */
    @GetOrPostMapping("/rx/ViewInteractionDisplay")
    public String showInteractions(LoggedInInfo user, HttpServletRequest request) {
        requireRightToPatient(user, request);
        return "rx/InteractionDisplay";
    }

    @GetOrPostMapping("/carlosrx/ViewInteractionDisplay")
    public String showInteractionsInCarlosRx(LoggedInInfo user, HttpServletRequest request) {
        requireRightToPatient(user, request);
        return "carlosrx/InteractionDisplay";
    }

    private void requireRightToPatient(LoggedInInfo user, HttpServletRequest request) {
        RxRequestedPatientAccess.require(securityInfoManager, user, request, "_rx", "r");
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
