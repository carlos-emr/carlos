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

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyWrite;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.medication.AllergyAlerts;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.commons.lang3.StringUtils;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.owasp.encoder.Encode;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Struts 2 action for displaying and managing patient allergies.
 * <p>
 * This action handles:
 * <ul>
 * <li>Displaying patient allergy information</li>
 * <li>Reordering allergies in the display list</li>
 * <li>Managing RxSessionBean for prescription context</li>
 * <li>Routing to ShowAllergies2.jsp</li>
 * </ul>
 *
 * @since 2006-04-20
 */
@PageController
public final class RxShowAllergyController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    private final AllergyDao allergyDao;
    private final SystemPreferencesDao systemPreferencesDao;

    public RxShowAllergyController(SecurityInfoManager securityInfoManager,
            @Qualifier("allergyDao") AllergyDao allergyDao, SystemPreferencesDao systemPreferencesDao) {
        this.securityInfoManager = securityInfoManager;
        this.allergyDao = allergyDao;
        this.systemPreferencesDao = systemPreferencesDao;
    }

    /**
     * Handles allergy reordering and redirects to the allergies display page.
     * <p>
     * Reorders the allergy based on request parameters and redirects back to
     * the allergies list page for the specified demographic.
     *
     * Expected request parameters:
     * <ul>
     * <li>demographicNo - String demographic number of the patient</li>
     * <li>allergyId - Integer ID of the allergy to reorder</li>
     * <li>direction - String direction to move ("up" or "down")</li>
     * </ul>
     *
     * @return String NONE (redirect handled manually, or 405 for a non-POST request)
     * @throws RuntimeException if redirect fails
     */
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String reorder(HttpServletRequest request, HttpServletResponse response) {
        // Reordering rewrites the patient's allergy positions, so it is POST-only: CSRFGuard does not
        // check GET, and a link or image tag must not be able to reorder a chart (#3908). The
        // display and allergyData paths of this action stay GET-compatible.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            try {
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_allergy", "r", null)) {
            throw new SecurityException("missing required sec object (_allergy)");
        }

        String demoNoParam = request.getParameter("demographicNo");
        if (demoNoParam == null || !demoNoParam.matches("\\d{1,9}")) {
            return "failure";
        }
        reorder(request);
        try {
            String chartContext = io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request);
            response.sendRedirect(request.getContextPath() + CarlosRxFilter.route(request, "/rx/showAllergy", "/carlosrx/allergies") + "?demographicNo=" + Encode.forUriComponent(demoNoParam)
                    + (chartContext == null ? "" : "&chartContext=" + Encode.forUriComponent(chartContext)));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return NONE;
    }

    @RequestMapping(path = "/carlosrx/allergies", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/ShowAllergies2.jsp")
    @Outcome(name = "failure", view = "/WEB-INF/jsp/error/errorpage.jsp")
    public String allergies(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    @RequestMapping(path = "/rx/showAllergy", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/ShowAllergies2.jsp")
    @Outcome(name = "failure", view = "/WEB-INF/jsp/error/errorpage.jsp")
    public String showAllergy(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    /**
     * Main execution method for displaying patient allergies.
     * <p>
     * This method:
     * <ul>
     * <li>Checks security privileges for allergy access</li>
     * <li>Sets up or retrieves RxSessionBean for the session</li>
     * <li>Loads patient data including allergies</li>
     * <li>Redirects to appropriate allergies display JSP</li>
     * </ul>
     * <p>
     * Routes to reorder() method if method parameter equals "reorder".
     *
     * Expected request parameters:
     * <ul>
     * <li>demographicNo - String demographic number of the patient (required)</li>
     * <li>view - String view mode (optional)</li>
     * <li>method - String method name for routing (optional, "reorder" supported)</li>
     * </ul>
     *
     * @return String "success" to forward to ShowAllergies2.jsp, "failure" if
     *         demographicNo is missing or patient cannot be loaded, or null
     *         for method-dispatch paths that write the response directly
     * @throws IOException if servlet I/O fails
     * @throws ServletException if servlet processing fails
     */
    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_allergy", "r", null)) {
            throw new SecurityException("missing required sec object (_allergy)");
        }

        String method = request.getParameter("method");

        String dispatchResult = switch (method != null ? method : "") {
            case "reorder" -> reorder(request, response);
            case "allergyData" -> {
                getAllergyData(request, response, loggedInInfo);
                yield null;
            }
            default -> null;
        };

        if (dispatchResult != null || (method != null && !method.isEmpty())) {
            return dispatchResult;
        }

        String user_no = (String) request.getSession().getAttribute("user");
        String view = request.getParameter("view");

        // The patient must be named: a missing one keeps the old "failure" page, and a malformed,
        // non-positive or conflicting one (demographicNo=1&demographic_no=2) is a bad request. "0"
        // used to pass the digits check and fail inside activate() with a 500 (#3908).
        int demographicNo = RxSessionBeanResolver.requestedDemographicNo(request);
        if (demographicNo == RxSessionBeanResolver.NOT_REQUESTED) {
            return "failure";
        }
        if (demographicNo <= 0) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        // Opening allergies activates the patient's Rx session, which later patient-less Rx pages
        // fall back to: authorise this patient (patient-level _allergy read and record access)
        // before anything is activated, not only the global check above (#3908).
        RxRequestedPatientAccess.requirePatient(securityInfoManager, loggedInInfo, demographicNo, "_allergy", "r");
        // Setup bean
        // Per-patient state (#3875). The old code compared providerNo Strings with != and so
        // replaced the bean (and wiped the staged drafts) every time allergies were opened.
        RxSessionBean bean = RxSessionBeanResolver.activate(request, demographicNo, user_no);
        if (view != null) {
            bean.setView(view);
        }

        RxPatientData.Patient patient = RxPatientData.getPatient(loggedInInfo, bean.getDemographicNo());

        if (patient == null) {
            return "failure";
        }
        // Not stored in the session any more: ShowAllergies2.jsp loads the patient for this
        // request's bean through RxSessionBeanResolver.resolvePatient (#3875).
        return "success";
    }

    /**
     * Retrieves and processes allergy data for a patient and calculates allergy warnings
     * based on severity. Outputs the resulting data in JSON format.
     *
     * This method checks system preferences and handles the allergy list. It determines
     * the highest severity allergy when the system preference for displaying the highest
     * allergy warnings is enabled.
     *
     * @param loggedInInfo LoggedInInfo object containing user session details and security information.
     */
    private void getAllergyData(HttpServletRequest request, HttpServletResponse response,
            LoggedInInfo loggedInInfo) throws IOException {
        // The check reads the named patient's allergies: authorise that patient before anything is
        // read, outside the catch-all below so a refusal is a 403 and not a "check failed" (#3908).
        String requestedPatient = request.getParameter("demographicNo");
        if (requestedPatient != null && requestedPatient.matches("[1-9]\\d{0,8}")) {
            RxRequestedPatientAccess.requirePatient(securityInfoManager, loggedInInfo,
                    Integer.parseInt(requestedPatient), "_allergy", "r");
        }
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode result = mapper.createObjectNode();
        result.put("id", request.getParameter("id"));
        ArrayNode warnings = result.putArray("results");
        ArrayNode unchecked = result.putArray("unchecked");
        result.put("checkComplete", false);
        Allergy[] allergies = new Allergy[0];
        try {
            if ("true".equals(CarlosProperties.getInstance().getProperty("rx.disable_allergy_warnings", "false"))) {
                result.put("disabled", true);
            } else {
                String demographicNo = request.getParameter("demographicNo");
                if (demographicNo == null || !demographicNo.matches("[1-9]\\d{0,8}")) {
                    throw new IllegalArgumentException("A valid patient is required for the allergy check");
                }
                // Another prescribing tab can replace the shared RxSessionBean. The
                // request must identify the patient whose page initiated this check.
                int owner = Integer.parseInt(demographicNo);
                // Keep the known reactions for the incomplete check if linked-chart review fails.
                allergies = RxPatientData.getPatient(loggedInInfo, owner).getActiveAllergies();
                var review = CarlosRxAllergyWrite.forSidebar(loggedInInfo, owner, allergies);
                allergies = review.entries();
                if (!review.complete()) {
                    throw new IllegalStateException("Incomplete linked allergy review");
                }
                List<Allergy> missing = new ArrayList<>();
                Allergy[] matches = new RxDrugData().getAllergyWarnings(request.getParameter("atcCode"), allergies, missing,
                        request.getParameter("din"));
                boolean highestOnly = systemPreferencesDao.isReadBooleanPreference(
                        SystemPreferences.RX_PREFERENCE_KEYS.rx_show_highest_allergy_warning);
                if (highestOnly && matches.length > 0) {
                    Allergy highest = Collections.min(Arrays.asList(matches), AllergyAlerts.DISPLAY_ORDER);
                    warnings.add(allergyJson(mapper, highest));
                    result.put("additionalMatches", matches.length - 1);
                } else {
                    for (Allergy allergy : matches) warnings.add(allergyJson(mapper, allergy));
                }
                // An unresolved allergen is not a negative allergy check. Keep every unresolved
                // entry even when the preference limits confirmed matches to highest severity.
                for (Allergy allergy : missing) unchecked.add(allergyJson(mapper, allergy));
                result.put("checkComplete", missing.isEmpty());
            }
        } catch (Exception error) {
            MiscUtils.getLogger().error("Unable to complete prescription allergy check", error);
            result.put("checkFailed", true);
            result.put("checkComplete", false);
            unchecked.removeAll();
            for (Allergy allergy : allergies) {
                if (AllergyAlerts.needsDrugReview(allergy)) unchecked.add(allergyJson(mapper, allergy));
            }
        }
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.getOutputStream().write(mapper.writeValueAsBytes(result));
    }

    private static ObjectNode allergyJson(ObjectMapper mapper, Allergy allergy) {
        ObjectNode item = mapper.createObjectNode();
        item.put("DESCRIPTION", StringUtils.trimToEmpty(allergy.getDescription()));
        item.put("reaction", StringUtils.trimToEmpty(allergy.getReaction()));
        item.put("severity", StringUtils.trimToEmpty(allergy.getSeverityOfReactionDesc()));
        return item;
    }

    /**
     * Reorders allergies in the patient's allergy list by swapping positions.
     * <p>
     * Moves the specified allergy up or down in the display order by swapping
     * position values with the adjacent allergy. Changes are persisted to the database.
     * <p>
     * Direction "up" moves the allergy earlier in the list (lower index).
     * Direction "down" moves the allergy later in the list (higher index).
     * Boundary conditions are handled (cannot move first item up or last item down).
     *
     * Expected request parameters:
     * <ul>
     * <li>allergyId - Integer ID of the allergy to reorder</li>
     * <li>demographicNo - String demographic number of the patient</li>
     * <li>direction - String direction to move ("up" or "down")</li>
     * </ul>
     *
     * @param request HttpServletRequest containing reordering parameters
     */
    private void reorder(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_allergy", "u", null)) {
            throw new SecurityException("missing required sec object (_allergy)");
        }

        String direction = request.getParameter("direction");
        if (direction == null || (!"up".equals(direction) && !"down".equals(direction))) {
            MiscUtils.getLogger().warn("Invalid direction parameter for allergy reorder");
            return;
        }
        String demographicNo = request.getParameter("demographicNo");
        if (demographicNo == null || !demographicNo.matches("\\d{1,9}")) {
            MiscUtils.getLogger().warn("Invalid demographicNo for allergy reorder");
            return;
        }
        // Reordering changes this patient's allergy list: patient-level _allergy update and record
        // access, not only the global check above (#3908).
        RxRequestedPatientAccess.requirePatient(securityInfoManager, loggedInInfo,
                Integer.parseInt(demographicNo), "_allergy", "u");
        String allergyIdParam = request.getParameter("allergyId");
        if (allergyIdParam == null || !allergyIdParam.matches("\\d{1,9}")) {
            MiscUtils.getLogger().warn("Invalid allergyId for allergy reorder");
            return;
        }
        int allergyId;
        try {
            long parsedAllergyId = Long.parseLong(allergyIdParam);
            if (parsedAllergyId > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("Invalid allergyId");
            }
            allergyId = (int) parsedAllergyId;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid allergyId", e);
        }
        try {
            Allergy[] allergies = RxPatientData.getPatient(loggedInInfo, demographicNo).getActiveAllergies();
            for (int x = 0; x < allergies.length; x++) {
                if (allergies[x].getAllergyId() == allergyId) {
                    if (direction.equals("up")) {
                        if (x == 0) {
                            continue;
                        }
                        //move ahead
                        int myPosition = allergies[x].getPosition();
                        int swapPosition = allergies[x - 1].getPosition();
                        allergies[x].setPosition(swapPosition);
                        allergies[x - 1].setPosition(myPosition);
                        allergyDao.merge(allergies[x]);
                        allergyDao.merge(allergies[x - 1]);
                    }
                    if (direction.equals("down")) {
                        if (x == (allergies.length - 1)) {
                            continue;
                        }
                        int myPosition = allergies[x].getPosition();
                        int swapPosition = allergies[x + 1].getPosition();
                        allergies[x].setPosition(swapPosition);
                        allergies[x + 1].setPosition(myPosition);
                        allergyDao.merge(allergies[x]);
                        allergyDao.merge(allergies[x + 1]);
                    }
                }
            }

        } catch (Exception e) {
            MiscUtils.getLogger().error("error", e);
        }

    }
}
