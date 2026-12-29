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
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Date;
import java.util.List;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public final class RxReasonController extends PageSupport {

    private static final String METHOD_ARCHIVE_REASON = "archiveReason";
    private static final String PARAM_DRUG_ID = "drugId";
    private static final String ATTR_DEMO_NO = "demoNo";
    /** The shape of every id this action parses: 1-9 digits, so parseInt cannot overflow. */
    private static final String ID_PATTERN = "\\d{1,9}";

    private final SecurityInfoManager securityInfoManager;
    private final DrugDao drugDao;
    private final DrugReasonDao drugReasonDao;
    private final Icd9Dao icd9Dao;

    public RxReasonController(SecurityInfoManager securityInfoManager, DrugDao drugDao, DrugReasonDao drugReasonDao,
            Icd9Dao icd9Dao) {
        this.securityInfoManager = securityInfoManager;
        this.drugDao = drugDao;
        this.drugReasonDao = drugReasonDao;
        this.icd9Dao = icd9Dao;
    }

    @RequestMapping(path = "/carlosrx/RxReason", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "close", view = "/carlosrx/close.html")
    @Outcome(view = "/WEB-INF/jsp/carlosrx/SelectReason.jsp")
    public String rxReason(HttpServletRequest request, HttpServletResponse response, PageMessages messages) throws IOException {
        return execute(request, response, messages);
    }

    @RequestMapping(path = "/rx/RxReason", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "close", view = "/rx/close.html")
    @Outcome(view = "/WEB-INF/jsp/rx/SelectReason.jsp")
    public String rxRxReason(HttpServletRequest request, HttpServletResponse response, PageMessages messages) throws IOException {
        return execute(request, response, messages);
    }

    /**
     * Opens the drug-reason popup for a patient's drug, or, on POST, adds or archives a reason.
     *
     * <p>SearchDrug3 opens the popup with a GET naming {@code demographicNo} and {@code drugId};
     * that view needs {@code _rx} read, for the patient too. Adding and archiving reasons write
     * the patient's chart: they are POST-only (SelectReason.jsp's forms POST, CSRFGuard does not
     * check GET) and need {@code _rx} write, globally and for the patient (#3908). A GET that
     * names a write ({@code method=addDrugReason} / {@code archiveReason}) is refused with 405.</p>
     *
     * @return {@code "success"} to render SelectReason.jsp, {@code "close"} after a reason is
     *         added, or {@code NONE} after a 405
     * @throws java.io.IOException when the 405 cannot be sent
     */
    public String execute(HttpServletRequest request, HttpServletResponse response, PageMessages messages) throws java.io.IOException {
        String method = request.getParameter("method");
        boolean write = METHOD_ARCHIVE_REASON.equals(method) || "addDrugReason".equals(method);
        if (!"POST".equals(request.getMethod())) {
            if (write) {
                response.setHeader("Allow", "POST");
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
                return NONE;
            }
            return view(request);
        }
        if (METHOD_ARCHIVE_REASON.equals(method)) {
            return archiveReason(request, response, messages);
        }
        return addDrugReason(request, response, messages);
    }

    /** The popup for one of the patient's drugs; reads only. */
    private String view(HttpServletRequest request) {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_rx", "r", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }
        int[] drugAndPatient = requireDrugOfPatient(request, "r");
        request.setAttribute(PARAM_DRUG_ID, drugAndPatient[0]);
        request.setAttribute(ATTR_DEMO_NO, drugAndPatient[1]);
        return SUCCESS;
    }

    /**
     * The request's drug and patient, after authorising the caller for that patient at
     * {@code privilege} (patient-level {@code _rx} and record access) and checking that the drug
     * is that patient's.
     *
     * @return {@code {drugId, demographicNo}}
     * @throws SecurityException when the ids are malformed, the caller may not access the patient,
     *                           or the drug is missing or another patient's
     */
    private int[] requireDrugOfPatient(HttpServletRequest request, String privilege) {
        String drugIdStr = request.getParameter(PARAM_DRUG_ID);
        String demographicNo = request.getParameter("demographicNo");
        if (drugIdStr == null || !drugIdStr.matches(ID_PATTERN)
                || demographicNo == null || !demographicNo.matches(ID_PATTERN)) {
            throw new SecurityException("missing required sec object (_rx)");
        }
        int drugId = Integer.parseInt(drugIdStr);
        int demographic = Integer.parseInt(demographicNo);
        RxRequestedPatientAccess.requirePatient(securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request),
                demographic, "_rx", privilege);
        Drug drug = drugDao.find(drugId);
        if (drug == null || drug.getDemographicId() == null || drug.getDemographicId() != demographic) {
            throw new SecurityException("missing required sec object (_rx)");
        }
        return new int[] {drugId, demographic};
    }

    private boolean refuseUnlessPost(HttpServletRequest request, HttpServletResponse response) {
        if ("POST".equals(request.getMethod())) {
            return false;
        }
        try {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return true;
    }

    /*
     * Needed for a new Drug Reason
     *
    private Integer drugId = null;
    private String codingSystem = null;    // (icd9,icd10,etc...) OR protocol
    private String code = null;   // (250 (for icd9) or could be the protocol identifier )
    private String comments = null;
    private Boolean primaryReasonFlag;
    private String providerNo = null;
    private Integer demographicNo = null;
     */
    public String addDrugReason(HttpServletRequest request, HttpServletResponse response, PageMessages messages) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        // Files a reason on the patient's drug: _rx write, globally and for the patient (#3908).
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_rx", "w", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }


        String codingSystem = request.getParameter("codingSystem");
        String primaryReasonFlagStr = request.getParameter("primaryReasonFlag");
        String comments = request.getParameter("comments");
        String code = request.getParameter("jsonDxSearch");

        String drugIdStr = request.getParameter(PARAM_DRUG_ID);
        String demographicNo = request.getParameter("demographicNo");
        String providerNo = (String) request.getSession().getAttribute("user");

        // The reason is filed on this patient's drug: patient-level _rx write and record access,
        // and the drug must be that patient's (#3908).
        requireDrugOfPatient(request, "w");

        request.setAttribute(PARAM_DRUG_ID, Integer.parseInt(drugIdStr));
        request.setAttribute(ATTR_DEMO_NO, Integer.parseInt(demographicNo));

        // A missing box is "no code", like an empty one, not a NullPointerException in the lookup.
        if (code == null || code.trim().isEmpty()) {
            request.setAttribute("message", messages.text("SelectReason.error.codeEmpty"));
            return SUCCESS;
        }
        code = code.trim();

        List<Icd9> list = icd9Dao.getIcd9Code(code);
        if (list.size() == 0) {
            request.setAttribute("message", messages.text("SelectReason.error.codeValid"));
            return SUCCESS;
        }

        if (drugReasonDao.hasReason(Integer.parseInt(drugIdStr), codingSystem, code, true)) {
            request.setAttribute("message", messages.text("SelectReason.error.duplicateCode"));
            return SUCCESS;
        }


        boolean primaryReasonFlag = true;
        if (!"true".equals(primaryReasonFlagStr)) {
            primaryReasonFlag = false;
        }

        DrugReason dr = new DrugReason();

        dr.setDrugId(Integer.parseInt(drugIdStr));
        dr.setProviderNo(providerNo);
        dr.setDemographicNo(Integer.parseInt(demographicNo));

        dr.setCodingSystem(codingSystem);
        dr.setCode(code);
        dr.setComments(comments);
        dr.setPrimaryReasonFlag(primaryReasonFlag);
        dr.setArchivedFlag(false);
        dr.setDateCoded(new Date());

        drugReasonDao.addNewDrugReason(dr);

        String ip = request.getRemoteAddr();
        // The reason is named by id and by the medication row it belongs to. Its diagnostic code and
        // comment are clinical content and are not copied into the audit log.
        LogAction.addLog(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(), LogConst.ADD, LogConst.CON_DRUGREASON, "" + dr.getId(), ip, demographicNo, "drugId=" + dr.getDrugId());

        return "close";
    }

    /**
     * Used for archiving the current reason, will set the value of the archived flag to true and set the reason.
     * And will show a success message to the user
     * @return "success" which will redirect back to the "SelectReason.jsp" page
     */
    public String archiveReason(HttpServletRequest request, HttpServletResponse response, PageMessages messages) {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        // Archiving changes the reason's patient's chart: _rx write, globally and for the patient (#3908).
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_rx", "w", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }

        String reasonId = request.getParameter("reasonId");
        String archiveReason = request.getParameter(METHOD_ARCHIVE_REASON);

        if (reasonId == null || !reasonId.matches(ID_PATTERN)) {
            throw new SecurityException("missing required sec object (_rx)");
        }
        DrugReason drugReason = drugReasonDao.find(Integer.parseInt(reasonId));
        // Archiving changes the reason's patient's chart: authorise that patient (#3908).
        if (drugReason == null || drugReason.getDemographicNo() == null) {
            throw new SecurityException("missing required sec object (_rx)");
        }
        RxRequestedPatientAccess.requirePatient(securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request),
                drugReason.getDemographicNo(), "_rx", "w");

        drugReason.setArchivedFlag(true);
        drugReason.setArchivedReason(archiveReason);

        drugReasonDao.merge(drugReason);

        request.setAttribute(PARAM_DRUG_ID, drugReason.getDrugId());
        request.setAttribute(ATTR_DEMO_NO, drugReason.getDemographicNo());

        String ip = request.getRemoteAddr();
        LogAction.addLog(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(), LogConst.ARCHIVE, LogConst.CON_DRUGREASON, "" + drugReason.getId(), ip, "" + drugReason.getDemographicNo(), "drugId=" + drugReason.getDrugId());

        request.setAttribute("message", messages.text("SelectReason.msg.archived"));
        return SUCCESS;
    }
}
