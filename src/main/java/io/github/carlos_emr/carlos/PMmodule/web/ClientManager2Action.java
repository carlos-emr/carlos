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

package io.github.carlos_emr.carlos.PMmodule.web;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;


import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.util.DateUtils;
import org.owasp.encoder.Encode;
import org.apache.commons.lang3.time.DateFormatUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.dao.VacancyDao;
import io.github.carlos_emr.carlos.PMmodule.dao.VacancyTemplateDao;
import io.github.carlos_emr.carlos.PMmodule.exception.AdmissionException;
import io.github.carlos_emr.carlos.PMmodule.exception.AlreadyAdmittedException;
import io.github.carlos_emr.carlos.PMmodule.exception.AlreadyQueuedException;
import io.github.carlos_emr.carlos.PMmodule.exception.ClientAlreadyRestrictedException;
import io.github.carlos_emr.carlos.PMmodule.exception.ProgramFullException;
import io.github.carlos_emr.carlos.PMmodule.exception.ServiceRestrictionException;
import io.github.carlos_emr.carlos.PMmodule.model.ClientReferral;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramClientRestriction;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.model.Vacancy;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ClientManager;
import io.github.carlos_emr.carlos.PMmodule.service.ClientRestrictionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramQueueManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.PMmodule.web.formbean.ClientManagerFormBean;
import io.github.carlos_emr.carlos.PMmodule.wlmatch.MatchBO;
import io.github.carlos_emr.carlos.PMmodule.wlmatch.MatchingManager;
import io.github.carlos_emr.carlos.PMmodule.wlmatch.VacancyDisplayBO;
import io.github.carlos_emr.carlos.PMmodule.wlservice.WaitListService;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.CdsClientFormDao;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.beans.factory.annotation.Autowired;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.demographic.data.DemographicRelationship;

import io.github.carlos_emr.carlos.services.LookupManager;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class ClientManager2Action extends ActionSupport {
    /**
     * The {@code method} values that write: admissions, discharges, referrals, service
     * restrictions and joint admissions. Each is refused unless the request is a POST. GET can
     * open {@code edit}, the program pickers and the admission and referral detail views. Callers
     * opening the client page with GET should use {@code edit}. Although {@code save} and
     * {@code update} delegate to {@code edit}, the HTTP method filter refuses GET for those names.
     */
    static final Set<String> POST_ONLY_METHODS = Set.of(
            "admit", "discharge", "discharge_community", "refer", "service_restrict",
            "terminate_early", "override_restriction", "save_joint_admission", "remove_joint_admission");

    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    private static final Logger logger = MiscUtils.getLogger();

    private ClientRestrictionManager clientRestrictionManager = SpringUtils.getBean(ClientRestrictionManager.class);
    private LookupManager lookupManager = SpringUtils.getBean(LookupManager.class);
    private CaseManagementManager caseManagementManager = SpringUtils.getBean(CaseManagementManager.class);
    private AdmissionManager admissionManager = SpringUtils.getBean(AdmissionManager.class);
    private ClientManager clientManager = SpringUtils.getBean(ClientManager.class);
    private ProgramManager programManager = SpringUtils.getBean(ProgramManager.class);
    private ProviderManager providerManager = SpringUtils.getBean(ProviderManager.class);
    private ProgramQueueManager programQueueManager = SpringUtils.getBean(ProgramQueueManager.class);
    private CdsClientFormDao cdsClientFormDao = SpringUtils.getBean(CdsClientFormDao.class);
    private static AdmissionDao admissionDao = SpringUtils.getBean(AdmissionDao.class);
    private static ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);
    private static ProgramDao programDao = SpringUtils.getBean(ProgramDao.class);
    private VacancyDao vacancyDao = SpringUtils.getBean(VacancyDao.class);
    private VacancyTemplateDao vacancyTemplateDao = SpringUtils.getBean(VacancyTemplateDao.class);
    private MatchingManager matchingManager = new MatchingManager();



    public void setCdsClientFormDao(CdsClientFormDao cdsClientFormDao) {
        this.cdsClientFormDao = cdsClientFormDao;
    }

    public String execute() {
        LoggedInInfo loggedInInfo = requireActiveSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_pmm_management", "w", null)) {
            throw new SecurityException("missing required sec object (_pmm_management)");
        }

        String method = request.getParameter("method");
        // A write must arrive as a POST: CSRFGuard checks no token on GET or HEAD, so a GET that
        // reached one of these methods could be sent from a link. HttpMethodGuardFilter lists the
        // same values for this route as a backstop; the action refuses on its own regardless.
        if (method != null && POST_ONLY_METHODS.contains(method) && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            try {
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            } catch (IOException e) {
                logger.warn("Could not send 405 for a client write sent as {}", LogSafe.sanitize(request.getMethod()));
            }
            return NONE;
        }

        if ("admit".equals(method)) {
            return admit();
        } else if ("admit_select_program".equals(method)) {
            return admit_select_program();
        } else if ("cancel".equals(method)) {
            return cancel();
        } else if ("discharge".equals(method)) {
            return discharge();
        } else if ("discharge_community".equals(method)) {
            return discharge_community();
        } else if ("discharge_community_select_program".equals(method)) {
            return discharge_community_select_program();
        } else if ("discharge_select_program".equals(method)) {
            return discharge_select_program();
        } else if ("getGeneralFormsReport".equals(method)) {
            return getGeneralFormsReport();
        } else if ("edit".equals(method)) {
            return edit();
        } else if ("getLinks".equals(method)) {
            return getLinks();
        } else if ("refer".equals(method)) {
            return refer();
        } else if ("refer_select_program".equals(method)) {
            return refer_select_program();
        } else if ("vacancy_refer_select_program".equals(method)) {
            return vacancy_refer_select_program();
        } else if ("service_restrict".equals(method)) {
            return service_restrict();
        } else if ("restrict_select_program".equals(method)) {
            return restrict_select_program();
        } else if ("terminate_early".equals(method)) {
            return terminate_early();
        } else if ("override_restriction".equals(method)) {
            return override_restriction();
        } else if ("save".equals(method)) {
            return save();
        } else if ("save_joint_admission".equals(method)) {
            return save_joint_admission();
        } else if ("remove_joint_admission".equals(method)) {
            return remove_joint_admission();
        } else if ("search_programs".equals(method)) {
            return search_programs();
        } else if ("update".equals(method)) {
            return update();
        }  else if ("view_referral".equals(method)) {
            return view_referral();
        } else if ("view_admission".equals(method)) {
            return view_admission();
        }
        this.setView(new ClientManagerFormBean());

        return edit();
    }

    public String admit() {
        LoggedInInfo loggedInInfo = requireActiveSession(request);

        Admission admission = this.getAdmission();
        Program program = this.getProgram();
        String demographicNo = request.getParameter("id");

        Program fullProgram = programManager.getProgram(String.valueOf(program.getId()));

        try {
            admissionManager.processAdmission(Integer.valueOf(demographicNo), loggedInInfo.getLoggedInProviderNo(), fullProgram, admission.getDischargeNotes(), admission.getAdmissionNotes(), admission.isTemporaryAdmission());
        } catch (ProgramFullException e) {
            addActionMessage(getText("admit.error", "Program is full."));
        } catch (AdmissionException e) {
            addActionMessage(getText("admit.error", e.getMessage()));
        } catch (ServiceRestrictionException e) {
            addActionMessage(getText("admit.service_restricted", new String[]{e.getRestriction().getComments(), e.getRestriction().getProvider().getFormattedName()}));
        }

        LogAction.log("write", "admit", demographicNo, request);

        setEditAttributes(request, demographicNo);
        return "edit";
    }

    public String admit_select_program() {

        Program program = this.getProgram();
        String demographicNo = request.getParameter("id");
        setEditAttributes(request, demographicNo);

        program = programManager.getProgram(program.getId());

        request.setAttribute("do_admit", Boolean.valueOf(true));

        return "edit";
    }

    public String cancel() {

        Admission admission = this.getAdmission();
        admission.setDischargeNotes("");
        admission.setRadioDischargeReason("");

        this.setView(new ClientManagerFormBean());
        return edit();
    }

    public String discharge() {
        Admission admission = this.getAdmission();
        Program p = this.getProgram();
        String id = request.getParameter("id");
        List<Integer> dependents = clientManager.getDependentsList(Integer.valueOf(id));
        String formattedDischargeDate = request.getParameter("dischargeDate");
        Date dischargeDate = DateUtils.toDate(formattedDischargeDate);
        boolean success = true;

        try {
            admissionManager.processDischarge(p.getId(), Integer.valueOf(id), admission.getDischargeNotes(), admission.getRadioDischargeReason(), dischargeDate, dependents, false, false);
        } catch (AdmissionException e) {
            addActionMessage(getText("discharge.failure", e.getMessage()));
            success = false;
        }

        if (success) {
            addActionMessage(getText("discharge.success"));
            LogAction.log("write", "discharge", id, request);
        }

        setEditAttributes(request, id);
        admission.setDischargeNotes("");
        admission.setRadioDischargeReason("");
        admission.setDischargeDate(new Date());
        return "edit";
    }

    public String discharge_community() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        Admission admission = this.getAdmission();
        Program program = this.getProgram();
        String clientId = request.getParameter("id");
        List<Integer> dependents = clientManager.getDependentsList(Integer.valueOf(clientId));

        try {
            admissionManager.processDischargeToCommunity(program.getId(), Integer.valueOf(clientId), loggedInInfo.getLoggedInProviderNo(), admission.getDischargeNotes(), admission.getRadioDischargeReason(), dependents, null);
            LogAction.log("write", "discharge", clientId, request);
            addActionMessage(getText("discharge.success"));
        } catch (AdmissionException e) {
            addActionMessage(getText("discharge.failure", e.getMessage()));
        }

        setEditAttributes(request, clientId);
        admission.setDischargeNotes("");
        admission.setRadioDischargeReason("");

        return "edit";
    }

    public String discharge_community_select_program() {
        String id = request.getParameter("id");

        setEditAttributes(request, id);

        Admission admission = null;
        if (admission != null) {
            request.setAttribute("admissionDate", admission.getAdmissionDate("yyyy-MM-dd"));
        }


        request.setAttribute("do_discharge", Boolean.valueOf(true));
        request.setAttribute("community_discharge", Boolean.valueOf(true));
        return "edit";
    }

    public String discharge_select_program() {
        String id = request.getParameter("id");
        String admissionId = request.getParameter("admission.id");
        
        Program program = this.getProgram();
        request.setAttribute("programId", String.valueOf(program.getId()));
        setEditAttributes(request, id);

        request.setAttribute("do_discharge", Boolean.valueOf(true));

        if (admissionId != null) {
            Admission admission = admissionDao.find(Integer.parseInt(admissionId));
            if (admission != null) {
                request.setAttribute("admissionDate", admission.getAdmissionDate("yyyy-MM-dd"));
            }
        }

        return "edit";
    }

    public String getGeneralFormsReport() {
        // Intake functionality removed
        request.setAttribute("generalIntakeNodes", new ArrayList<>());

        return "generalFormsReport";
    }

    public String edit() {
        String id = request.getParameter("id");

        if (id == null || id.equals("")) {
            Object o = request.getAttribute("demographicNo");

            if (o instanceof String) {
                id = (String) o;
            }

            if (o instanceof Long) {
                id = String.valueOf(o);
            }
        }

        // Validate id is present and numeric before the DAO lookup.
        // Use \d{1,9} (not \d{1,10}) to prevent Integer.parseInt overflow
        // (10-digit values can exceed Integer.MAX_VALUE = 2,147,483,647).
        // Also require a positive value, since DemographicDaoImpl.getClientByDemographicNo
        // throws IllegalArgumentException when demographicNo <= 0.
        if (id == null || !id.matches("\\d{1,9}") || Integer.parseInt(id) <= 0) {
            logger.warn("Invalid id rejected in edit: {}", LogSafe.sanitize(id)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            return ERROR;
        }

        // An unknown client is refused as an invalid id is. (The removed session copy below used to
        // fail on the null record instead.) Checked on the DAO's own answer: after setEditAttributes,
        // request.getAttribute("client") falls back through Struts to this action's request-bound
        // client property when the record is missing.
        Demographic client = clientManager.getClientByDemographicNo(id);
        if (client == null) {
            return ERROR;
        }
        setEditAttributes(request, id, client);

        LogAction.log("read", "pmm client record", id, request);

        // This client's sex, age and number used to be copied into the session here. Nothing read
        // the first two, and the session "demographicId" was what any page's ${demographicId}
        // fell back to when its own action set no such attribute: the client viewed last in any
        // window (issue #4673). The edit page reads the client from setEditAttributes above.

        return "edit";
    }

    public String getLinks() {
        return "links";
    }

    public String refer() {
        ClientReferral referral = this.getReferral();

        int clientId = Integer.parseInt(request.getParameter("id"));
        LoggedInInfo loggedInInfo = requireActiveSession(request);

        Program p1 = this.getProgram();

        Integer selectVacancyId = p1.getVacancyId();
        int programId = p1.getId();
        // if it's local
        if (programId != 0) {
            Program p = programManager.getProgram(programId);
            referral.setClientId((long) clientId);
            referral.setProgramId((long) programId);
            referral.setProviderNo(loggedInInfo.getLoggedInProviderNo());

            referral.setFacilityId(loggedInInfo.getCurrentFacility().getId());

            referral.setReferralDate(new Date());
            referral.setProgramType(p.getType());
            ClientManagerFormBean tabBean = this.getView();
            if (tabBean.getTab().equals("Refer to vacancy")) {
                //p = getMatchVacancy(p); //???????
                if (selectVacancyId != null) {
                    referral.setVacancyId(selectVacancyId);
                    referral.setSelectVacancy(vacancyDao.getVacancyById(selectVacancyId).getName());
                }

            } else {
                String vacancyId = request.getParameter("vacancyId");
                if (vacancyId == null || vacancyId.trim().length() == 0) {
                    referral.setSelectVacancy("none");
                } else {
                    Vacancy v = null;
                    try {
                        v = vacancyDao.getVacancyById(Integer.parseInt(vacancyId.trim()));
                    } catch (Exception e) {
                        MiscUtils.getLogger().error("error", e);
                    }
                    if (v != null) {
                        referral.setVacancyId(Integer.parseInt(vacancyId.trim()));
                        referral.setSelectVacancy(v.getName());
                    }
                }
            }

            referToLocalAgencyProgram(request, referral, p);
        }

        setEditAttributes(request, String.valueOf(clientId));
        this.setProgram(new Program());
        this.setReferral(new ClientReferral());

        return "edit";
    }

    private void referToLocalAgencyProgram(HttpServletRequest request, ClientReferral referral, Program p) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        Program program = programManager.getProgram(p.getId());

        referral.setStatus(ClientReferral.STATUS_ACTIVE);

        boolean success = true;
        try {
            clientManager.processReferral(referral);
        } catch (AlreadyAdmittedException e) {
            addActionMessage(getText("refer.already_admitted"));
            success = false;
        } catch (AlreadyQueuedException e) {
            addActionMessage(getText("refer.already_referred"));
            success = false;
        } catch (ServiceRestrictionException e) {
            addActionMessage(getText("refer.service_restricted", new String[]{e.getRestriction().getComments(), e.getRestriction().getProvider().getFormattedName()}));

            // store this for display
            this.setServiceRestriction(e.getRestriction());

            // going to need this in case of override
            this.setReferral(referral);

            // store permission
            request.setAttribute("hasOverridePermission", caseManagementManager.hasAccessRight("Service restriction override on referral", "access", loggedInInfo.getLoggedInProviderNo(), String.valueOf(referral.getClientId()), "" + program.getId()));

            // jump to service restriction error page to allow overrides, etc.
            // return "service_restriction_error";
        }

        if (success) {
            addActionMessage(getText("refer.success"));
        }

        LogAction.log("write", "referral", String.valueOf(referral.getClientId()), request);
    }

    public String refer_select_program() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        Program p = this.getProgram();
        ClientReferral r = getReferral();
        String id = request.getParameter("id");
        setEditAttributes(request, id);

        // if it's a local referral
        long programId = p.getId();
        if (programId != 0) {
            Program program = programManager.getProgram(programId);
            p.setName(program.getName());
            request.setAttribute("program", program);
        }

        request.setAttribute("do_refer", true);
        request.setAttribute("temporaryAdmission", programManager.getEnabled());

        return "edit";
    }

    public String vacancy_refer_select_program() {
        Program p = this.getProgram();
        ClientReferral r = this.getReferral();
        r.setSelectVacancy(request.getParameter("vacancyName"));
        this.setReferral(r);
        String id = request.getParameter("id");
        setEditAttributes(request, id);

        // if it's a local referral
        long programId = p.getId();
        if (programId != 0) {
            Program program = programManager.getProgram(programId);
            p.setName(program.getName());
            p.setVacancyName(request.getParameter("vacancyName"));
            String vacancyIdParam = request.getParameter("vacancyId");
            if (vacancyIdParam != null && !vacancyIdParam.trim().isEmpty()) {
                try {
                    p.setVacancyId(Integer.valueOf(vacancyIdParam.trim()));
                } catch (NumberFormatException e) {
                    logger.error("Invalid vacancyId parameter: {}", LogSafe.sanitize(vacancyIdParam), e);
                }
            }
            request.setAttribute("program", program);
        }

        request.setAttribute("do_refer", true);
        request.setAttribute("temporaryAdmission", programManager.getEnabled());

        //return "edit";
        return "refer_vacancy";
    }

    public String service_restrict() {
        LoggedInInfo loggedInInfo = requireActiveSession(request);

        ProgramClientRestriction restriction = this.getServiceRestriction();
        Integer days = this.getServiceRestrictionLength();

        Program p = this.getProgram();
        String id = request.getParameter("id");

        restriction.setProgramId(p.getId());
        restriction.setDemographicNo(Integer.valueOf(id));
        restriction.setStartDate(new Date());
        restriction.setProviderNo(loggedInInfo.getLoggedInProviderNo());
        Calendar cal = new GregorianCalendar();
        cal.setTime(new Date());
        cal.set(Calendar.HOUR, 23);
        cal.set(Calendar.MINUTE, 59);
        cal.set(Calendar.SECOND, 59);
        cal.set(Calendar.DATE, cal.get(Calendar.DATE) + days);
        restriction.setEndDate(cal.getTime());
        restriction.setEnabled(true);

        boolean success;
        try {
            clientRestrictionManager.saveClientRestriction(restriction);
            success = true;
        } catch (ClientAlreadyRestrictedException e) {
            addActionMessage(getText("restrict.already_restricted"));
            success = false;
        }

        if (success) {
            addActionMessage(getText("restrict.success"));
        }
        this.setProgram(new Program());
        this.setServiceRestriction(new ProgramClientRestriction());
        this.setServiceRestrictionLength(null);

        Facility facility = (Facility) request.getSession().getAttribute("currentFacility");
        if (facility != null) {
            request.setAttribute("serviceRestrictions", clientRestrictionManager.getActiveRestrictionsForClient(Integer.valueOf(id), facility.getId(), new Date()));
        } else {
            request.setAttribute("serviceRestrictions", clientRestrictionManager.getActiveRestrictionsForClient(Integer.valueOf(id), 0, new Date()));
        }

        setEditAttributes(request, id);
        LogAction.log("write", "service_restriction", id, request);

        return "edit";
    }

    public String restrict_select_program() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        Program p = this.getProgram();
        String id = request.getParameter("id");
        setEditAttributes(request, id);

        Program program = programManager.getProgram(p.getId());
        p.setName(program.getName());

        request.setAttribute("do_restrict", true);
        request.setAttribute("can_restrict", caseManagementManager.hasAccessRight("Create service restriction", "access", loggedInInfo.getLoggedInProviderNo(), id, "" + p.getId()));
        request.setAttribute("program", program);

        return "edit";
    }

    public String terminate_early() {

        int programClientRestrictionId = Integer.parseInt(request.getParameter("restrictionId"));
        LoggedInInfo loggedInInfo = requireActiveSession(request);
        clientRestrictionManager.terminateEarly(programClientRestrictionId, loggedInInfo.getLoggedInProviderNo());

        return edit();
    }

    public String override_restriction() {
        ProgramClientRestriction restriction = this.getServiceRestriction();
        LoggedInInfo loggedInInfo = requireActiveSession(request);

        ClientReferral referral = this.getReferral();

        if (!caseManagementManager.hasAccessRight("Service restriction override on referral", "access", loggedInInfo.getLoggedInProviderNo(), "" + restriction.getDemographicNo(), "" + restriction.getProgramId())) {
            this.setReferral(new ClientReferral());
            setEditAttributes(request, "" + referral.getClientId());

            return "edit";
        }

        boolean success = true;
        try {
            clientManager.processReferral(referral, true);
        } catch (AlreadyAdmittedException e) {
            addActionMessage(getText("refer.already_admitted"));
            success = false;
        } catch (AlreadyQueuedException e) {
            addActionMessage(getText("refer.already_referred"));
            success = false;
        } catch (ServiceRestrictionException e) {
            throw new RuntimeException("service restriction encountered during override");
        }

        if (success) {
            addActionMessage(getText("refer.success"));
        }
        this.setProgram(new Program());
        this.setReferral(new ClientReferral());
        setEditAttributes(request, "" + referral.getClientId());
        LogAction.log("write", "referral", String.valueOf(referral.getClientId()), request);

        return "edit";
    }


    public String save() {
        return edit();
    }



    public String save_joint_admission() {
        JointAdmission jadmission = new JointAdmission();

        String headClientId = request.getParameter("headClientId");
        String clientId = request.getParameter("dependentClientId");
        String type = request.getParameter("type");
        Integer headInteger = Integer.valueOf(headClientId);
        Integer clientInteger = Integer.valueOf(clientId);

        jadmission.setAdmissionDate(new Date());
        jadmission.setHeadClientId(headInteger);
        jadmission.setArchived(false);
        jadmission.setClientId(clientInteger);
        jadmission.setProviderNo((String) request.getSession().getAttribute("user"));
        jadmission.setTypeId(Integer.valueOf(type));
        clientManager.saveJointAdmission(jadmission);
        setEditAttributes(request, request.getParameter("clientId"));

        return "edit";
    }

    public String remove_joint_admission() {
        String clientId = request.getParameter("dependentClientId");
        try {
            // Session read via getAttribute("user"), not a session write.
            // FP (CWE-501): reads authenticated provider from own session (set by Login2Action post-auth).
            // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
            clientManager.removeJointAdmission(Integer.valueOf(clientId), (String) request.getSession().getAttribute("user"));
        } catch (NumberFormatException e) {
            logger.warn("Invalid dependentClientId rejected in remove_joint_admission: {}", LogSafe.sanitize(clientId)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            setEditAttributes(request, request.getParameter("clientId"));
            return "edit";
        }
        setEditAttributes(request, request.getParameter("clientId"));
        return "edit";
    }

    public String search_programs() {
        Program criteria = this.getProgram();
        List<Program> programs = programManager.search(criteria);
        request.setAttribute("programs", programs);

        ProgramUtils.addProgramRestrictions(request);

        return "search_programs";
    }


    public String update() {
        return edit();
    }

    public String view_referral() {
        String referralId = request.getParameter("referralId");
        ClientReferral referral = clientManager.getClientReferral(referralId);
        Demographic client = clientManager.getClientByDemographicNo("" + referral.getClientId());

        String providerNo = referral.getProviderNo();
        Provider provider = providerManager.getProvider(providerNo);


        this.setReferral(referral);
        this.setClient(client);
        this.setProvider(provider);
        // The referral/completion date-change history (audit actions update_referral_date and
        // update_completion_date) was removed (#6029): nothing writes those actions and no page
        // renders the history, so the two audit-log reads only ever produced empty, unused lists.

        return "view_referral";
    }

    public String view_admission() {
        String admissionId = request.getParameter("admissionId");
        Admission admission = admissionManager.getAdmission(Long.valueOf(admissionId));
        Demographic client = clientManager.getClientByDemographicNo("" + admission.getClientId());
        String providerNo = admission.getProviderNo();
        Provider provider = providerManager.getProvider(providerNo);


        this.setAdmission(admission);
        this.setClient(client);
        this.setProvider(provider);
        // The admission/discharge date-change history (audit actions update_admission_date and
        // update_discharge_date) was removed (#6029) for the same reason as view_referral's.

        return "view_admission";
    }

    private boolean isInDomain(long programId, List<?> programDomain) {
        for (int x = 0; x < programDomain.size(); x++) {
            ProgramProvider p = (ProgramProvider) programDomain.get(x);

            if (p.getProgramId().longValue() == programId) {
                return true;
            }
        }

        return false;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private void setEditAttributes(HttpServletRequest request, String demographicNo) {
        setEditAttributes(request, demographicNo, clientManager.getClientByDemographicNo(demographicNo));
    }

    /** As {@link #setEditAttributes(HttpServletRequest, String)}, with the client already loaded. */
    private void setEditAttributes(HttpServletRequest request, String demographicNo, Demographic client) {
        LoggedInInfo loggedInInfo = requireActiveSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        Integer facilityId = loggedInInfo.getCurrentFacility().getId();
        ClientManagerFormBean tabBean = this.getView();
        Integer demographicId = Integer.valueOf(demographicNo);

        request.setAttribute("id", demographicNo);
        request.setAttribute("client", client);

        // program domain
        List<Program> programDomain = new ArrayList<Program>();

        for (Iterator<?> i = providerManager.getProgramDomain(providerNo).iterator(); i.hasNext(); ) {
            ProgramProvider programProvider = (ProgramProvider) i.next();
            programDomain.add(programManager.getProgram(programProvider.getProgramId()));
        }

        request.setAttribute("programDomain", programDomain);

        // check role permission
        HttpSession se = request.getSession();
        List admissions = admissionManager.getCurrentAdmissions(Integer.valueOf(demographicNo));
        for (Iterator it = admissions.iterator(); it.hasNext(); ) {
            Admission admission = (Admission) it.next();
            String inProgramId = String.valueOf(admission.getProgramId());
            String inProgramType = admission.getProgramType();
            if ("service".equalsIgnoreCase(inProgramType)) {
                se.setAttribute("performAdmissionService", Boolean.valueOf(caseManagementManager.hasAccessRight("perform admissions", "access", providerNo, demographicNo, inProgramId)));

            }
        }

        String tabOverride = (String) request.getAttribute("tab.override");

        if (tabOverride != null && tabOverride.length() > 0) {
            tabBean.setTab(tabOverride);
        }

        if (tabBean.getTab().equals("Summary")) {

            // request.setAttribute("admissions", admissionManager.getCurrentAdmissions(Integer.valueOf(demographicNo)));
            // only allow bed/service programs show up.(not external program)
            List<Admission> currentAdmissionList = admissionManager.getCurrentAdmissionsByFacility(demographicId, facilityId);
            ArrayList<AdmissionForDisplay> admissionList = new ArrayList<AdmissionForDisplay>();
            for (Admission admission1 : currentAdmissionList) {
                if (!"External".equalsIgnoreCase(programManager.getProgram(admission1.getProgramId()).getType())) {
                    admissionList.add(new AdmissionForDisplay(admission1));
                }
            }
            request.setAttribute("admissions", admissionList);

            // Intake functionality removed
            request.setAttribute("mostRecentQuickIntake", null);


            request.setAttribute("referrals", getReferralsForSummary(loggedInInfo, Integer.parseInt(demographicNo), facilityId));


            // CDS
            populateCdsData(request, Integer.parseInt(demographicNo), facilityId, providerNo);
        }

        /* history */
        if (tabBean.getTab().equals("History")) {
            ArrayList<AdmissionForDisplay> allResults = new ArrayList<AdmissionForDisplay>();

            List<Admission> addLocalAdmissions = admissionManager.getAdmissionsByFacility(demographicId, facilityId);
            for (Admission admission : addLocalAdmissions)
                allResults.add(new AdmissionForDisplay(admission));

            request.setAttribute("admissionHistory", allResults);
            request.setAttribute("referralHistory", getReferralsForHistory(loggedInInfo, demographicId, facilityId));
        }

        List<?> currentAdmissions = admissionManager.getCurrentAdmissions(Integer.valueOf(demographicNo));

        for (int x = 0; x < currentAdmissions.size(); x++) {
            Admission admission = (Admission) currentAdmissions.get(x);

            if (isInDomain(admission.getProgramId().longValue(), providerManager.getProgramDomain(providerNo))) {
                request.setAttribute("isInProgramDomain", Boolean.TRUE);
                break;
            }
        }

        /* forms */
        if (tabBean.getTab().equals("Forms")) {
            // Intake functionality removed
            request.setAttribute("regIntakes", new ArrayList<>());
            request.setAttribute("quickIntakes", new ArrayList<>());
            request.setAttribute("indepthIntakes", new ArrayList<>());
            request.setAttribute("generalIntakes", new ArrayList<>());
            request.setAttribute("programIntakes", new ArrayList<>());
            request.setAttribute("programsWithIntake", new ArrayList<>());

            request.setAttribute("indepthIntakeNodes", new ArrayList<>());
            request.setAttribute("generalIntakeNodes", new ArrayList<>());


            // CDS forms
            int clientId = Integer.parseInt(demographicNo);
            List<CdsClientForm> cdsForms = cdsClientFormDao.findByFacilityClient(facilityId, clientId);
            request.setAttribute("cdsForms", cdsForms);


        }

        /* refer */
        if (tabBean.getTab().equals("Refer") || tabBean.getTab().equals("Refer to vacancy")) {
            List<ClientReferral> clientReferrals = clientManager.getActiveReferrals(demographicNo, String.valueOf(facilityId));
            List<ClientReferral> clientReferralDisplay = new ArrayList<ClientReferral>();
            for (ClientReferral cr : clientReferrals) {
                Vacancy v = vacancyDao.getVacancyById(cr.getVacancyId() == null ? 0 : cr.getVacancyId());
                if (v != null) {
                    cr.setVacancyTemplateName(vacancyTemplateDao.getVacancyTemplate(v.getTemplateId()).getName());
                }
                clientReferralDisplay.add(cr);
            }
            request.setAttribute("referrals", clientReferralDisplay);

            if (tabBean.getTab().equals("Refer to vacancy")) {
                WaitListService s = new WaitListService();
                List<VacancyDisplayBO> vacancyDisplayBOs = s.listVacanciesForAllWaitListPrograms();

                List<Program> vacancyPrograms = new ArrayList<Program>();

                for (int j = 0; j < vacancyDisplayBOs.size(); j++) {
                    Program program = programManager.getProgram(vacancyDisplayBOs.get(j).getProgramId());

                    program.setVacancyName(vacancyDisplayBOs.get(j).getVacancyName());
                    program.setDateCreated(vacancyDisplayBOs.get(j).getCreated().toString());

                    int vacancyId = vacancyDisplayBOs.get(j).getVacancyID();
                    List<MatchBO> matchList = matchingManager.getClientMatches(vacancyId);
                    double percentageMatch = 0;
                    for (int k = 0; k < matchList.size(); k++) {
                        percentageMatch = percentageMatch + matchList.get(k).getPercentageMatch();
                    }

                    program.setVacancyId(vacancyId);
                    program.setMatches(percentageMatch);
                    program.setVacancyTemplateName(vacancyDisplayBOs.get(j).getVacancyTemplateName());
                    vacancyPrograms.add(program);
                }

                request.setAttribute("programs", vacancyPrograms);
            }

        }

        /* service restrictions */
        if (tabBean.getTab().equals("Service Restrictions")) {
            request.setAttribute("serviceRestrictions", clientRestrictionManager.getActiveRestrictionsForClient(Integer.valueOf(demographicNo), facilityId, new Date()));

            request.setAttribute("serviceRestrictionList", lookupManager.LoadCodeList("SRT", true, null, null));
        }

        /* discharge */
        if (tabBean.getTab().equals("Discharge")) {
            request.setAttribute("communityPrograms", programManager.getCommunityPrograms());
            request.setAttribute("serviceAdmissions", admissionManager.getCurrentServiceProgramAdmission(Integer.valueOf(demographicNo)));
            request.setAttribute("temporaryAdmissions", admissionManager.getCurrentTemporaryProgramAdmission(Integer.valueOf(demographicNo)));
            request.setAttribute("current_community_program", admissionManager.getCurrentCommunityProgramAdmission(Integer.valueOf(demographicNo)));
            request.setAttribute("dischargeReasons", lookupManager.LoadCodeList("DRN", true, null, null));
        }

        /* Relations */
        DemographicRelationship demoRelation = new DemographicRelationship();
        List<Map<String, Object>> relList = demoRelation.getDemographicRelationshipsWithNamePhone(loggedInInfo, demographicNo, facilityId);
        List<JointAdmission> list = clientManager.getDependents(Integer.valueOf(demographicNo));
        JointAdmission clientsJadm = clientManager.getJointAdmission(Integer.valueOf(demographicNo));
        int familySize = list.size() + 1;
        if (familySize > 1) {
            request.setAttribute("groupHead", "yes");
        }
        if (clientsJadm != null) {
            request.setAttribute("dependentOn", clientsJadm.getHeadClientId());
            List<JointAdmission> depList = clientManager.getDependents(clientsJadm.getHeadClientId());
            familySize = depList.size() + 1;
            Demographic headClientDemo = clientManager.getClientByDemographicNo("" + clientsJadm.getHeadClientId());
            request.setAttribute("groupName", headClientDemo.getFormattedName() + " Group");
        }

        if (relList != null && relList.size() > 0) {
            for (Map<String, Object> h : relList) {
                String demographic = (String) h.get("demographicNo");
                Integer demoLong = Integer.valueOf(demographic);
                JointAdmission demoJadm = clientManager.getJointAdmission(demoLong);

                // IS PERSON JOINTLY ADMITTED WITH ME, They will either have the same HeadClient or be my headClient
                if (clientsJadm != null && clientsJadm.getHeadClientId().longValue() == demoLong) { // they're my head client
                    h.put("jointAdmission", "head");
                } else if (demoJadm != null && clientsJadm != null && clientsJadm.getHeadClientId().longValue() == demoJadm.getHeadClientId().longValue()) {
                    // They depend on the same person i do!
                    h.put("jointAdmission", "dependent");
                } else if (demoJadm != null && demoJadm.getHeadClientId().longValue() == Long.valueOf(demographicNo).longValue()) {
                    // They depend on me
                    h.put("jointAdmission", "dependent");
                }
                // Can this person be added to my depended List
                if (clientsJadm == null && demoJadm == null && clientManager.getDependents(demoLong).size() == 0) {
                    // yes if - i am not dependent on anyone
                    // - this person is not dependent on someone
                    // - this person is not a head of a family already
                    h.put("dependentable", "yes");
                }
                if (demoJadm != null) { // DEPENDS ON SOMEONE
                    h.put("dependentOn", demoJadm.getHeadClientId());
                    if (demoJadm.getHeadClientId().longValue() == Long.valueOf(demographicNo).longValue()) {
                        h.put("dependent", demoJadm.getTypeId());
                    }
                } else if (clientsJadm != null && clientsJadm.getHeadClientId().longValue() == demoLong) { // HEAD PERSON WON'T DEPEND ON ANYONE
                    h.put("dependent", Long.valueOf(0));
                }
            }
            request.setAttribute("relations", relList);
            request.setAttribute("relationSize", familySize);

        }
    }


    private List<ReferralSummaryDisplay> getReferralsForSummary(LoggedInInfo loggedInInfo, Integer demographicNo, Integer facilityId) {
        ArrayList<ReferralSummaryDisplay> allResults = new ArrayList<ReferralSummaryDisplay>();

        List<ClientReferral> tempResults = clientManager.getActiveReferrals(String.valueOf(demographicNo), String.valueOf(facilityId));
        for (ClientReferral clientReferral : tempResults) {
            String vacancyName = clientReferral.getSelectVacancy();
            if (vacancyName != null) {
                List<Vacancy> vlist = vacancyDao.getVacanciesByName(vacancyName); //assume vacancyName is unique.
                if (vlist.size() > 0) {
                    Integer vacancyTemplateId = vlist.get(0).getTemplateId();
                    clientReferral.setVacancyTemplateName(vacancyTemplateDao.getVacancyTemplate(vacancyTemplateId).getName());
                }
            }
            allResults.add(new ReferralSummaryDisplay(clientReferral));

        }

        return (allResults);
    }

    private List<ReferralHistoryDisplay> getReferralsForHistory(LoggedInInfo loggedInInfo, Integer demographicNo, Integer facilityId) {
        ArrayList<ReferralHistoryDisplay> allResults = new ArrayList<ReferralHistoryDisplay>();

        for (ClientReferral clientReferral : clientManager.getReferralsByFacility(demographicNo, facilityId))
            allResults.add(new ReferralHistoryDisplay(clientReferral));

        return (allResults);
    }

    public static String getEscapedAdmissionSelectionDisplay(int admissionId) {
        Admission admission = admissionDao.getAdmission((long) admissionId);

        StringBuilder sb = new StringBuilder();
        if (admission != null) {
            sb.append(admission.getProgramName());
            sb.append(" ( ");
            sb.append(DateFormatUtils.ISO_DATE_FORMAT.format(admission.getAdmissionDate()));
            sb.append(" - ");
            if (admission.getDischargeDate() == null) sb.append("current");
            else sb.append(DateFormatUtils.ISO_DATE_FORMAT.format(admission.getDischargeDate()));
            sb.append(" )");
        }
        return (Encode.forHtml(sb.toString()));
    }

    public static String getEscapedProviderDisplay(String providerNo) {
        Provider provider = providerDao.getProvider(providerNo);

        return (Encode.forHtml(provider.getFormattedName()));
    }

    public static String getEscapedDateDisplay(Date d) {
        String display = DateFormatUtils.ISO_DATE_FORMAT.format(d);

        return (Encode.forHtml(display));
    }

    @Autowired
    public void setClientRestrictionManager(ClientRestrictionManager clientRestrictionManager) {
        this.clientRestrictionManager = clientRestrictionManager;
    }


    public void setLookupManager(LookupManager lookupManager) {
        this.lookupManager = lookupManager;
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

    public void setProviderManager(ProviderManager mgr) {
        this.providerManager = mgr;
    }


    private static LoggedInInfo requireActiveSession(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("missing required sec object (_pmm_management)");
        }
        return loggedInInfo;
    }

    private void populateCdsData(HttpServletRequest request, Integer demographicNo, Integer facilityId, String providerNo) {
        List<Admission> admissions = admissionDao.getAdmissions(demographicNo);
        List<Program> domain = null;


        ArrayList<CdsClientForm> allLatestCdsForms = new ArrayList<CdsClientForm>();

        boolean restrict = "true".equals(CarlosProperties.getInstance().getProperty("caisi.cds.restrict_by_program_domain", "false"));
        if (restrict) {
            domain = programManager.getProgramDomain(providerNo);
        }

        for (Admission admission : admissions) {
            CdsClientForm cdsClientForm = cdsClientFormDao.findLatestByFacilityAdmissionId(facilityId, admission.getId().intValue(), null);
            if (cdsClientForm != null) {
                if (restrict) {
                    if (isAdmissionInDomain(admission, domain)) {
                        allLatestCdsForms.add(cdsClientForm);
                    }
                } else {
                    allLatestCdsForms.add(cdsClientForm);
                }
            }
        }

        request.setAttribute("allLatestCdsForms", allLatestCdsForms);
    }

    private boolean isAdmissionInDomain(Admission admission, List<Program> domain) {
        for (Program p : domain) {
            if (p.getId().intValue() == admission.getProgramId().intValue()) {
                return true;
            }
        }
        return false;
    }

    public static String getCdsProgramDisplayString(CdsClientForm cdsClientForm) {
        Admission admission = admissionDao.getAdmission(cdsClientForm.getAdmissionId());
        Program program = programDao.getProgram(admission.getProgramId());

        String displayString = program.getName() + " : " + DateFormatUtils.ISO_DATE_FORMAT.format(admission.getAdmissionDate());
        return (Encode.forHtml(displayString));
    }

    private ClientManagerFormBean view;
    private Admission admission;
    private Program program;
    private ClientReferral referral;
    private ProgramClientRestriction serviceRestriction;
    private Integer serviceRestrictionLength;
    private CaisiFormInstance form;
    private Demographic client;
    private Provider provider;

    @StrutsParameter(depth = 1)
    public ClientManagerFormBean getView() {
        return view;
    }

    @StrutsParameter
    public void setView(ClientManagerFormBean view) {
        this.view = view;
    }

    @StrutsParameter(depth = 1)
    public Admission getAdmission() {
        return admission;
    }

    @StrutsParameter
    public void setAdmission(Admission admission) {
        this.admission = admission;
    }

    @StrutsParameter(depth = 1)
    public Program getProgram() {
        return program;
    }

    @StrutsParameter
    public void setProgram(Program program) {
        this.program = program;
    }


    @StrutsParameter(depth = 1)
    public ClientReferral getReferral() {
        return referral;
    }

    @StrutsParameter
    public void setReferral(ClientReferral referral) {
        this.referral = referral;
    }

    @StrutsParameter(depth = 1)
    public ProgramClientRestriction getServiceRestriction() {
        return serviceRestriction;
    }

    @StrutsParameter
    public void setServiceRestriction(ProgramClientRestriction serviceRestriction) {
        this.serviceRestriction = serviceRestriction;
    }

    public Integer getServiceRestrictionLength() {
        return serviceRestrictionLength;
    }

    @StrutsParameter
    public void setServiceRestrictionLength(Integer serviceRestrictionLength) {
        this.serviceRestrictionLength = serviceRestrictionLength;
    }

    @StrutsParameter(depth = 1)
    public CaisiFormInstance getForm() {
        return form;
    }

    @StrutsParameter
    public void setForm(CaisiFormInstance form) {
        this.form = form;
    }

    @StrutsParameter(depth = 1)
    public Demographic getClient() {
        return client;
    }

    @StrutsParameter
    public void setClient(Demographic client) {
        this.client = client;
    }

    @StrutsParameter(depth = 1)
    public Provider getProvider() {
        return provider;
    }

    @StrutsParameter
    public void setProvider(Provider provider) {
        this.provider = provider;
    }

}
