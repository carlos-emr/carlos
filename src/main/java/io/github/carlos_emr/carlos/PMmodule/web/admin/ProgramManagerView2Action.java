/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.PMmodule.web.admin;

import java.io.IOException;
import java.util.Date;
import java.util.List;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.PMmodule.model.*;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ClientReferralDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.VacancyDao;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ClientManager;
import io.github.carlos_emr.carlos.PMmodule.service.ClientRestrictionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramQueueManager;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.FacilityDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.beans.factory.annotation.Autowired;

import io.github.carlos_emr.carlos.log.LogAction;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class ProgramManagerView2Action extends ActionSupport {
    /**
     * The {@code method} values that write: a queue rejection. It is refused unless the request
     * is a POST. The other values only show the program or select a client and stay open to GET.
     */
    static final Set<String> POST_ONLY_METHODS = Set.of("reject_from_queue");

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    private static Logger logger = MiscUtils.getLogger();
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    private ClientRestrictionManager clientRestrictionManager = SpringUtils.getBean(ClientRestrictionManager.class);
    private FacilityDao facilityDao = SpringUtils.getBean(FacilityDao.class);
    private VacancyDao vacancyDao = SpringUtils.getBean(VacancyDao.class);
    private CaseManagementManager caseManagementManager = SpringUtils.getBean(CaseManagementManager.class);
    private AdmissionManager admissionManager = SpringUtils.getBean(AdmissionManager.class);
    private ClientManager clientManager = SpringUtils.getBean(ClientManager.class);
    private ProgramManager programManager = SpringUtils.getBean(ProgramManager.class);
    private ProgramQueueManager programQueueManager = SpringUtils.getBean(ProgramQueueManager.class);
    private DemographicDao demographicDao = SpringUtils.getBean(DemographicDao.class);
    private TicklerManager ticklerManager = SpringUtils.getBean(TicklerManager.class);

    public void setFacilityDao(FacilityDao facilityDao) {
        this.facilityDao = facilityDao;
    }

    public void setVacancyDao(VacancyDao vacancyDao) {
        this.vacancyDao = vacancyDao;
    }

    public String execute() {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_pmm_management", "r", null)) {
            logger.warn("Unauthorized access attempt to ProgramManagerView2Action");
            addActionError("You are not authorized to perform this action.");
            return ERROR;
        }

        String method = request.getParameter("method");
        // A write must arrive as a POST: CSRFGuard checks no token on GET or HEAD, so a GET that
        // reached one of these methods could be sent from a link. HttpMethodGuardFilter lists the
        // same values for this route as a backstop; the action refuses on its own regardless, and
        // before the Programs switch, so the refusal does not depend on that setting.
        if (method != null && POST_ONLY_METHODS.contains(method) && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            try {
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            } catch (IOException e) {
                logger.warn("Could not send 405 for a program view write sent as {}", LogSafe.sanitize(request.getMethod()));
            }
            return NONE;
        }
        if (!io.github.carlos_emr.CarlosProperties.getInstance().isProgramsEnabled()) {
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return NONE;
        }
        if ("reject_from_queue".equals(method)) {
            return reject_from_queue();
        } else if ("select_client_for_reject".equals(method)) {
            return select_client_for_reject();
        }
        return view();
    }

    @SuppressWarnings("unchecked")
    public String view() {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

                // find the program id — check parameter first, then request attribute
        // (override_restriction() and other internal forwards set id as a request attribute)
        String programId = request.getParameter("id");
        if (programId == null) {
            programId = (String) request.getAttribute("id");
        }
        // Validate programId is present and numeric before storing in session (CWE-501: Trust Boundary Violation)
        if (programId == null || programId.isBlank() || !programId.matches("\\d+")) {
            logger.error("Invalid or missing programId: {}", LogSafe.sanitize(String.valueOf(programId))); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            addActionError("Invalid or missing required parameter");
            return ERROR;
        }
        Integer programIdInt;
        try {
            programIdInt = Integer.valueOf(programId);
            programId = String.valueOf(programIdInt);
        } catch (NumberFormatException _) {
            logger.error("Invalid programId format: {}", LogSafe.sanitize(String.valueOf(programId)));
            addActionError("Invalid or missing required parameter");
            return ERROR;
        }
        request.getSession().setAttribute("case_program_id", programId); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- validated via Integer.parseInt and canonicalized to numeric string

        if (request.getParameter("newVacancy") != null && "true".equals(request.getParameter("newVacancy")))
            request.setAttribute("vacancyOrTemplateId", "");
        else
            request.setAttribute("vacancyOrTemplateId", this.getVacancyOrTemplateId());

        String demographicNo = request.getParameter("clientId");

        if (demographicNo != null) {
            request.setAttribute("clientId", demographicNo);
        }

        request.setAttribute("temporaryAdmission", programManager.getEnabled());

        // check role permission
        HttpSession se = request.getSession();
        String providerNo = (String) se.getAttribute("user");
        se.setAttribute("performAdmissions", Boolean.valueOf(caseManagementManager.hasAccessRight("perform admissions", "access", providerNo, "", programId)));

        // check if the user is from program's staff
        request.setAttribute("userIsProgramProvider", Boolean.valueOf(programManager.getProgramProvider(providerNo, programId) != null));

        // need the queue to determine which tab to go to first
        List<ProgramQueue> queue = programQueueManager.getActiveProgramQueuesByProgramId(Long.valueOf(programId));
        request.setAttribute("queue", queue);

        if (this.getTab() == null || this.getTab().equals("")) {
            if (queue != null && queue.size() > 0) {
                this.setTab("Queue");
            } else {
                this.setTab("General");
            }
        }
        request.setAttribute("tab", this.getTab());

        Program program = programManager.getProgram(programId);
        request.setAttribute("program", program);
        Facility facility = facilityDao.find(program.getFacilityId());
        if (facility != null) request.setAttribute("facilityName", facility.getName());

        if (this.getTab().equals("Service Restrictions")) {
            request.setAttribute("service_restrictions", clientRestrictionManager.getActiveRestrictionsForProgram(programIdInt, new Date()));
        }
        if (this.getTab().equals("Staff")) {
            request.setAttribute("providers", programManager.getProgramProviders(programId));
        }

        if (this.getTab().equals("Function User")) {
            request.setAttribute("functional_users", programManager.getFunctionalUsers(programId));
        }

        if (this.getTab().equals("Teams")) {
            List<ProgramTeam> teams = programManager.getProgramTeams(programId);

            for (ProgramTeam team : teams) {
                team.setProviders(programManager.getAllProvidersInTeam(programIdInt, team.getId()));
                team.setAdmissions(programManager.getAllClientsInTeam(programIdInt, team.getId()));
            }

            request.setAttribute("teams", teams);
        }

        if (this.getTab().equals("Vacancies")) {
            request.setAttribute("vacancies", vacancyDao.getVacanciesByWlProgramId(programIdInt));
        }

        if (this.getTab().equals("Access")) {
            request.setAttribute("accesses", programManager.getProgramAccesses(programId));
        }


        if (this.getTab().equals("Client Status")) {
            request.setAttribute("client_statuses", programManager.getProgramClientStatuses(programIdInt));
        }

        LogAction.log("view", "program", programId, request);

        request.setAttribute("id", programId);

        return "view";
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private void createWaitlistRejectionNotificationTickler(LoggedInInfo loggedInInfo, Facility facility, String clientId, Integer vacancyId, String creatorProviderNo) {
        if (vacancyId == null)
            return;
        VacancyDao vacancyDao = SpringUtils.getBean(VacancyDao.class);
        Vacancy vacancy = vacancyDao.find(vacancyId);
        if (vacancy == null)
            return;

        Demographic d = demographicDao.getDemographic(clientId);
        // No client record, no tickler about it, as with no vacancy. Throwing here would stop the
        // rejection half-way: the caller rejects the client's dependents after this.
        if (d == null)
            return;
        Tickler t = new Tickler();
        t.setCreator(creatorProviderNo);
        t.setDemographicNo(Integer.parseInt(clientId));
        t.setMessage(String.format("Client=[%s] rejected from vacancy=[%s]", d.getFormattedName(), vacancy.getName()));
        t.setProgramId(vacancy.getWlProgramId());
        t.setServiceDate(new Date());
        t.setTaskAssignedTo(facility.getAssignRejectedVacancyApplicant());
        t.setUpdateDate(new Date());

        ticklerManager.addTickler(loggedInInfo, t);
    }

    public String reject_from_queue() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_pmm_management", "w", null)) {
            throw new SecurityException("missing required sec object (_pmm_management)");
        }

        String notes = request.getParameter("admission.admissionNotes");

        // Validate programId is numeric (CWE-501: Trust Boundary Violation)
        String programId = request.getParameter("id");
        if (programId != null) {
            try {
                programId = String.valueOf(Integer.parseInt(programId));
            } catch (NumberFormatException _) {
                logger.warn("Invalid non-numeric program ID received: {}", LogSafe.sanitize(programId));
                programId = null;
            }
        }

        // Validate clientId is numeric (CWE-501: Trust Boundary Violation)
        String clientIdStr = request.getParameter("clientId");
        Integer clientIdInt;
        try {
            clientIdInt = Integer.parseInt(clientIdStr);
        } catch (NumberFormatException _) {
            logger.warn("Invalid non-numeric clientId received: {}", LogSafe.sanitize(clientIdStr));
            return view();
        }
        String clientId = String.valueOf(clientIdInt);

        String rejectionReason = request.getParameter("radioRejectionReason");

        List<Integer> dependents = clientManager.getDependentsList(clientIdInt);

        logger.debug("rejecting from queue: program_id={},clientId={}", LogSafe.sanitize(programId), LogSafe.sanitize(clientId));

        ProgramQueue queue = this.programQueueManager.getActiveProgramQueue(programId, clientId);

        programQueueManager.rejectQueue(programId, clientId, notes, rejectionReason);

        //TODO: WL notification
        ClientReferralDAO clientReferralDao = SpringUtils.getBean(ClientReferralDAO.class);
        Facility facility = loggedInInfo.getCurrentFacility();
        if (facility.getAssignRejectedVacancyApplicant() != null && facility.getAssignRejectedVacancyApplicant().length() > 0) {
            Integer vacancyId = null;
            if (queue != null) {
                ClientReferral referral = clientReferralDao.getClientReferral(queue.getReferralId());
                if (referral != null) {
                    vacancyId = referral.getVacancyId();
                }
            }
            createWaitlistRejectionNotificationTickler(loggedInInfo, facility, clientId, vacancyId, loggedInInfo.getLoggedInProviderNo());
        }
        if (dependents != null) {
            for (Integer l : dependents) {
                // programId is LogSafe-sanitized and the client ID is an Integer.
                // nosemgrep: carlos.crlf-injection-logs
                logger.debug("rejecting from queue: program_id={},clientId={}", LogSafe.sanitize(programId), l);
                programQueueManager.rejectQueue(programId, l.toString(), notes, rejectionReason);
            }
        }

        return view();
    }

    public String select_client_for_reject() {
        request.setAttribute("do_reject", Boolean.TRUE);

        return view();
    }


    @Autowired
    public void setClientRestrictionManager(ClientRestrictionManager clientRestrictionManager) {
        this.clientRestrictionManager = clientRestrictionManager;
    }

    public void setCaseManagementManager(CaseManagementManager caseManagementManager) {
        this.caseManagementManager = caseManagementManager;
    }

    public void setAdmissionManager(AdmissionManager mgr) {
        this.admissionManager = mgr;
    }


    public void setClientManager(ClientManager mgr) {
        this.clientManager = mgr;
    }

    public void setProgramManager(ProgramManager mgr) {
        this.programManager = mgr;
    }

    public void setProgramQueueManager(ProgramQueueManager mgr) {
        this.programQueueManager = mgr;
    }


    private String tab;
    private String subtab;
    private String clientId;
    private String queueId;
    private String vacancyOrTemplateId;

    private String radioRejectionReason;
    private ProgramClientRestriction serviceRestriction;

    public String getRadioRejectionReason() {
        return radioRejectionReason;
    }

    @StrutsParameter
    public void setRadioRejectionReason(String radioRejectionReason) {
        this.radioRejectionReason = radioRejectionReason;
    }

    /**
     * @return Returns the tab.
     */
    public String getTab() {
        return tab;
    }

    /**
     * @param tab The tab to set.
     */
    @StrutsParameter
    public void setTab(String tab) {
        this.tab = tab;
    }

    /**
     * @return the subtab
     */
    public String getSubtab() {
        return subtab;
    }

    /**
     * @param subtab the subtab to set
     */
    @StrutsParameter
    public void setSubtab(String subtab) {
        this.subtab = subtab;
    }

    /**
     * @return Returns the clientId.
     */
    public String getClientId() {
        return clientId;
    }

    /**
     * @param clientId The clientId to set.
     */
    @StrutsParameter
    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    public String getQueueId() {
        return queueId;
    }

    @StrutsParameter
    public void setQueueId(String queueId) {
        this.queueId = queueId;
    }


    @StrutsParameter(depth = 1)
    public ProgramClientRestriction getServiceRestriction() {
        return serviceRestriction;
    }

    @StrutsParameter
    public void setServiceRestriction(ProgramClientRestriction serviceRestriction) {
        this.serviceRestriction = serviceRestriction;
    }


    public String getVacancyOrTemplateId() {
        return vacancyOrTemplateId;
    }

    @StrutsParameter
    public void setVacancyOrTemplateId(String vacancyOrTemplateId) {
        this.vacancyOrTemplateId = vacancyOrTemplateId;
    }

    private static final int MAX_NOTES_LENGTH = 2000;

    private static String truncateNotes(String notes) {
        if (notes == null) {
            return null;
        }
        return notes.length() > MAX_NOTES_LENGTH ? notes.substring(0, MAX_NOTES_LENGTH) : notes;
    }

}
