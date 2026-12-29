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

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/** Displays configured DrugRef information without redirecting medication names to another site. */
@PageController
public final class RxDrugInfoController extends PageSupport {
    /** Where a saved description's strength starts: the first word that begins with a digit. */
    private static final Pattern STRENGTH = Pattern.compile("\\s\\d");

    private final SecurityInfoManager securityInfoManager;

    public RxDrugInfoController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/carlosrx/drugInfo", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/DrugInfo.jsp")
    public String drugInfo() {
        return execute();
    }

    @RequestMapping(path = "/rx/drugInfo", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/DrugInfo.jsp")
    public String rxDrugInfo() {
        return execute();
    }

    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_rx", "r", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }

        String genericName = selector(request.getParameter("GN"));
        String din = selector(request.getParameter("DIN"));
        // Existing chooser links supply a DrugRef primary key under the legacy BN parameter.
        String productId = selector(request.getParameter("BN"));
        List<RxDrugData.MinDrug> matches = new ArrayList<>();
        request.setAttribute("drugInfoMatches", matches);
        request.setAttribute("drugInfoUnavailable", false);
        request.removeAttribute("drugInfoMonograph");
        request.setAttribute("drugInfoSearchTerm", genericName);
        request.setAttribute("drugInfoRequested", genericName != null || productId != null || din != null);
        if (genericName == null && productId == null && din == null) {
            return SUCCESS;
        }

        try {
            RxDrugData data = new RxDrugData();
            // Prefer the exact product identifier. Saved GN descriptions can include strength
            // and form, so treating them as catalogue search terms can miss the prescribed drug.
            if (din != null || productId != null) {
                RxDrugData.DrugMonograph monograph = din != null
                        ? data.getDrugByDIN(din) : data.getDrug2(productId);
                if (monograph != null && (StringUtils.isNotBlank(monograph.getName())
                        || StringUtils.isNotBlank(monograph.getProduct()))) {
                    request.setAttribute("drugInfoMonograph", monograph);
                    if (genericName == null) {
                        request.setAttribute("drugInfoSearchTerm",
                                StringUtils.defaultIfBlank(monograph.getName(), monograph.getProduct()));
                    }
                }
            }
            // An old/imported DIN may no longer exist in this DrugRef extract. Keep the
            // exact lookup first, then offer explicit search results rather than a blank page
            // or silently substituting another product's monograph (#4554).
            if (request.getAttribute("drugInfoMonograph") == null && genericName != null) {
                searchByName(request, data, genericName, matches);
            }
        } catch (Exception exception) {
            MiscUtils.getLogger().warn("DrugRef information lookup failed; failureType={}",
                    exception.getClass().getSimpleName());
            request.setAttribute("drugInfoUnavailable", true);
        }
        return SUCCESS;
    }

    /**
     * Lists the catalogue products for a drug description. A saved generic name carries its strength
     * and form ("ATORVASTATIN (ATORVASTATIN CALCIUM) 20.0mg tablet"), which the catalogue search does
     * not match, so when the whole description finds nothing its name part, the words before the
     * strength, is searched before the page reports no matches (#4554). The search box then shows the
     * term that found them. A search that cannot answer marks the page unavailable, never empty.
     */
    private static void searchByName(HttpServletRequest request, RxDrugData data, String description,
                                     List<RxDrugData.MinDrug> matches) {
        String namePart = namePart(description);
        List<String> terms = namePart == null ? List.of(description) : List.of(description, namePart);
        for (String term : terms) {
            RxDrugData.DrugSearch search = data.listDrug2(term);
            if (search == null || search.failed) {
                request.setAttribute("drugInfoUnavailable", true);
                return;
            }
            addMatches(matches, search.getGen());
            addMatches(matches, search.getBrand());
            if (!matches.isEmpty()) {
                request.setAttribute("drugInfoSearchTerm", term);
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
