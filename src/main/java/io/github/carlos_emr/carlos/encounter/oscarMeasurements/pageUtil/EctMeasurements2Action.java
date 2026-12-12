/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import org.apache.struts2.ActionSupport;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.logging.log4j.Logger;
import org.owasp.encoder.Encode;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.validator.GenericValidator;
import org.apache.struts2.ServletActionContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDaoImpl.SearchCriteria;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetCustomization;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.util.ConversionUtils;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class EctMeasurements2Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    
    private static final ObjectMapper objectMapper = new ObjectMapper();
    private static final Logger logger = MiscUtils.getLogger();

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @SuppressFBWarnings(value = {"XSS_SERVLET", "IMPROPER_UNICODE", "UNVALIDATED_REDIRECT"}, justification = "XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink. case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute() throws ServletException, IOException {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            logger.warn("Rejected measurement submission request with method {} from {}",
                    LogSafe.sanitize(String.valueOf(request.getMethod())),
                    LogSafe.sanitize(String.valueOf(request.getRemoteAddr())));
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_measurement", "w",
                null)) {
            logger.warn("Denied measurement submission request with method {} from {}",
                    LogSafe.sanitize(String.valueOf(request.getMethod())),
                    LogSafe.sanitize(String.valueOf(request.getRemoteAddr())));
            throw new SecurityException("missing required sec object (_measurement)");
        }

        String demographicNo;
        try {
            demographicNo = EncounterPatientContext.requireDemographicNo(request);
        } catch (IllegalArgumentException invalidPatient) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, invalidPatient.getMessage());
            return NONE;
        }
        PatientRecordAccess.require(securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request),
                demographicNo, "_measurement", "w");

        boolean ajax = (request.getParameter("ajax") != null) ? Boolean.valueOf(request.getParameter("ajax")) : false;
        boolean skipCreateNote = (request.getParameter("skipCreateNote") != null)
                ? Boolean.valueOf(request.getParameter("skipCreateNote"))
                : false;

        HttpSession session = request.getSession();

        String providerNo = (String) session.getAttribute("user");

        String template = request.getParameter("template");
        MeasurementFlowSheet mFlowsheet = null;
        if (template != null) {
            WebApplicationContext ctx = WebApplicationContextUtils
                    .getRequiredWebApplicationContext(session.getServletContext());
            FlowSheetCustomizationDao flowSheetCustomizationDao = (FlowSheetCustomizationDao) ctx
                    .getBean(FlowSheetCustomizationDao.class);
            MeasurementTemplateFlowSheetConfig templateConfig = MeasurementTemplateFlowSheetConfig.getInstance();

            List<FlowSheetCustomization> custList = flowSheetCustomizationDao.getFlowSheetCustomizations(template,
                    (String) session.getAttribute("user"), Integer.parseInt(demographicNo));
            mFlowsheet = templateConfig.getFlowSheet(template, custList);
        }

        String numType = request.getParameter("numType");
        int iType = Integer.parseInt(numType);

        String textOnEncounter = ""; // "**"+StringUtils.rightPad(by,80,"*")+"\\n";

        // if parent window content has changed then we need to propagate change so
        // we do not write to parent
        String parentChanged = request.getParameter("parentChanged");
        request.setAttribute("parentChanged", parentChanged);

        boolean valid = true;

        EctValidation ectValidation = new EctValidation();

        String inputValueName, inputTypeName, inputTypeDisplayName, mInstrcName, commentsName;
        String dateName, validationName, inputValue, inputType, inputTypeDisplay, mInstrc;
        String comments, dateObserved, validation;

        String regExp = null;
        Double dMax = Double.valueOf(0);
        Double dMin = Double.valueOf(0);
        Integer iMax = 0;
        Integer iMin = 0;
        Boolean numeric = null;

        List<Validations> vs = null;
        String regCharExp;
        // goes through each type to check if the input value is valid
        for (int i = 0; i < iType; i++) {
            inputValueName = "inputValue-" + i;
            inputTypeName = "inputType-" + i;
            inputTypeDisplayName = "inputTypeDisplayName-" + i;
            mInstrcName = "inputMInstrc-" + i;
            commentsName = "comments-" + i;
            dateName = "date-" + i;
            inputValue = request.getParameter(inputValueName);
            inputType = request.getParameter(inputTypeName);
            inputTypeDisplay = request.getParameter(inputTypeDisplayName);
            mInstrc = request.getParameter(mInstrcName);
            comments = request.getParameter(commentsName);
            dateObserved = request.getParameter(dateName);

            if (StringUtils.isEmpty(inputValue)) {
                continue;
            }

            // Every rule field is per row: a row whose type has no rule must not inherit the
            // previous row's (e.g. a numeric rule refusing a free-text ECG report).
            regExp = null;
            dMax = Double.valueOf(0);
            dMin = Double.valueOf(0);
            iMax = 0;
            iMin = 0;
            numeric = null;

            vs = ectValidation.getValidationType(inputType, mInstrc);
            regCharExp = ectValidation.getRegCharacterExp();

            if (!vs.isEmpty()) {
                Validations v = vs.iterator().next();
                dMax = v.getMaxValue();
                dMin = v.getMinValue();
                iMax = v.getMaxLength();
                iMin = v.getMinLength();
                regExp = v.getRegularExp();
                numeric = v.isNumeric();
            }

            if (dMax == null) {
                dMax = Double.valueOf(0);
            }
            if (dMin == null) {
                dMin = Double.valueOf(0);
            }
            if (iMax == null) {
                iMax = 0;
            }
            if (iMin == null) {
                iMin = 0;
            }
            if (!ectValidation.isInRange(dMax, dMin, inputValue)) {
                addActionError(getText("errors.range", new String[]{inputTypeDisplay, io.github.carlos_emr.carlos.utility.DoseText.of(dMin.doubleValue()),
                        io.github.carlos_emr.carlos.utility.DoseText.of(dMax.doubleValue())}));
                valid = false;
            }
            if (!ectValidation.maxLength(iMax, inputValue)) {
                addActionError(getText("errors.maxlength", new String[]{inputTypeDisplay, Integer.toString(iMax)}));
                valid = false;
            }
            if (!ectValidation.minLength(iMin, inputValue)) {
                addActionError(getText("errors.minlength", new String[]{inputTypeDisplay, Integer.toString(iMin)}));
                valid = false;
            }

            if (!ectValidation.matchRegExp(regExp, inputValue)) {
                addActionError(getText("errors.invalid", new String[]{inputTypeDisplay}));
                valid = false;
            }
            if (!ectValidation.isValidBloodPressure(regExp, inputValue)) {
                addActionError(getText("error.bloodPressure"));
                valid = false;
            }
            if (!ectValidation.isDate(dateObserved) && inputValue.compareTo("") != 0) {
                addActionError(getText("errors.invalidDate", new String[]{inputTypeDisplay}));
                valid = false;
            }
            if (!ectValidation.isNumeric(numeric, inputValue)) {
                addActionError(getText("errors.numeric", new String[]{inputTypeDisplay}));
                valid = false;
            }
        }

        // Write to database and to encounter form if all the input values are valid
        if (valid) {
            for (int i = 0; i < iType; i++) {

                inputValueName = "inputValue-" + i;
                inputTypeName = "inputType-" + i;
                mInstrcName = "inputMInstrc-" + i;
                commentsName = "comments-" + i;
                validationName = "validation-" + i;
                dateName = "date-" + i;

                inputValue = request.getParameter(inputValueName);
                inputType = request.getParameter(inputTypeName);
                mInstrc = request.getParameter(mInstrcName);
                comments = request.getParameter(commentsName);
                validation = request.getParameter(validationName);
                dateObserved = request.getParameter(dateName);

                org.apache.commons.validator.GenericValidator gValidator = new org.apache.commons.validator.GenericValidator();
                if (!GenericValidator.isBlankOrNull(inputValue)) {

                    // Find if the same data has already been entered into the system
                    MeasurementDao dao = SpringUtils.getBean(MeasurementDao.class);
                    SearchCriteria sc = new SearchCriteria();
                    sc.setDemographicNo(demographicNo);
                    sc.setDataField(inputValue);
                    sc.setMeasuringInstrc(mInstrc);
                    sc.setComments(comments);
                    sc.setDateObserved(ConversionUtils.fromDateString(dateObserved));
                    sc.setType(inputType);
                    List<Measurement> ms = dao.find(sc);

                    if (ms.isEmpty()) {
                        // Write to the Dababase if all input values are valid
                        Measurement m = new Measurement();
                        m.setType(inputType);
                        m.setDemographicId(Integer.parseInt(demographicNo));
                        m.setProviderNo(providerNo);
                        m.setDataField(inputValue);
                        m.setMeasuringInstruction(mInstrc);
                        m.setComments(comments);
                        m.setDateObserved(ConversionUtils.fromDateString(dateObserved));
                        m.setAppointmentNo(0);
                        dao.persist(m);
                        // One audit row per reading stored, filed under the patient and named by the
                        // reading's id. The value, its type and the comment are clinical content and
                        // stay in the measurements table (this overload has no data column for them).
                        LogAction.addLog(providerNo, LogConst.ADD, LogConst.CON_MEASUREMENT, String.valueOf(m.getId()),
                                request.getRemoteAddr(), demographicNo);

                        // prepare input values for writing to the encounter form
                        if (mFlowsheet == null) {
                            textOnEncounter = textOnEncounter + inputType + "    " + inputValue + " " + mInstrc + " "
                                    + comments + "\n";
                        } else {
                            textOnEncounter += mFlowsheet.getFlowSheetItem(inputType).getDisplayName() + "    "
                                    + inputValue + " " + comments + "\n";
                        }
                    }
                }

            }
            // textOnEncounter = textOnEncounter +
            // "**********************************************************************************\\n";

        } else {
            if (ajax) {
                ObjectNode obj = objectMapper.createObjectNode();
                ArrayNode errorObj = objectMapper.createArrayNode();
                for (String error : getActionErrors()) {
                    if (error != null && !error.trim().isEmpty()) {
                        errorObj.add(error);
                    }
                }
                obj.set("errors", errorObj);
                response.setContentType("application/json");
                response.setCharacterEncoding("UTF-8");
                response.getWriter().write(obj.toString());
                return NONE;
            }

            response.sendRedirect(request.getContextPath() + "/encounter/oscarMeasurements/ViewAddMeasurementData");
            return NONE;
        }

        if (valid && !skipCreateNote) {
            // create note
            String prog_no = new EctProgram(session).getProgram(providerNo);
            CaseManagementManager cmm = (CaseManagementManager) SpringUtils.getBean(CaseManagementManager.class);

            SecRoleDao secRoleDao = (SecRoleDao) SpringUtils.getBean(SecRoleDao.class);
            SecRole doctorRole = secRoleDao.findByName("doctor");
            String reporter_caisi_role = doctorRole.getId().toString();

            SimpleDateFormat df = new SimpleDateFormat("dd-MMM-yyyy");
            Date date = new Date();
            String formattedDate = "[" + df.format(date) + " .: ]";
            textOnEncounter = formattedDate + "\n" + textOnEncounter;

            CaseManagementNote cmn = new CaseManagementNote();
            cmn.setUpdate_date(date);
            cmn.setObservation_date(date);
            cmn.setDemographic_no(demographicNo);
            cmn.setProviderNo(providerNo);
            cmn.setNote(textOnEncounter);
            cmn.setSigned(true);
            cmn.setSigning_provider_no(providerNo);
            cmn.setProgram_no(prog_no);
            cmn.setReporter_caisi_role(reporter_caisi_role);

            cmn.setReporter_program_team("0");
            cmn.setLocked(false);
            cmn.setHistory(textOnEncounter + "-----hi story----");
            cmn.setPosition(0);
            cmn.setAppointmentNo(0);

            cmm.saveNoteSimple(cmn);

        } // create note

        session.removeAttribute("textOnEncounter");
        if (ajax) {
            ObjectNode json = objectMapper.createObjectNode();
            json.put("encounterText", textOnEncounter);
            json.put("demographicNo", demographicNo);

            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");

            objectMapper.writeValue(response.getWriter(), json);
            return NONE;
        } else {
            request.setAttribute("textOnEncounter", Encode.forJavaScript(textOnEncounter));
            return SUCCESS;
        }
    }
}
