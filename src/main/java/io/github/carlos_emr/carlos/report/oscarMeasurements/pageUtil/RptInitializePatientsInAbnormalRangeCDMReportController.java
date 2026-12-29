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

package io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctValidation;
import io.github.carlos_emr.carlos.report.oscarMeasurements.data.RptMeasurementsData;
import io.github.carlos_emr.carlos.util.ConversionUtils;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.*;

import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class RptInitializePatientsInAbnormalRangeCDMReportController extends PageSupport {
    private static final String INVALID_VALUE_MESSAGE = "oscarReport.CDMReport.msgInvalidValue";


    private final SecurityInfoManager securityInfoManager;
    private final MeasurementDao measurementDao;

    public RptInitializePatientsInAbnormalRangeCDMReportController(SecurityInfoManager securityInfoManager,
            MeasurementDao measurementDao) {
        this.securityInfoManager = securityInfoManager;
        this.measurementDao = measurementDao;
    }

    @RequestMapping(path = "/oscarReport/oscarMeasurements/InitializePatientsInAbnormalRangeCDMReport",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "input",
            view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/InitializePatientsInAbnormalRangeCDMReport.jsp")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/CDMReport.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute RptInitializePatientsInAbnormalRangeCDMReportForm form, BindingResult problems,
            PageMessages messages)
            throws ServletException, IOException {
        if (problems.hasErrors()) {
            messages.addErrors(problems);
            return INPUT;
        }

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_report", "r", null)) {
            throw new SecurityException("missing required sec object (_report)");
        }
        if (!CdmReportContexts.bind(request)) {
            CdmReportContexts.refuse(response, messages);
            return NONE;
        }



        RptMeasurementsData mData = new RptMeasurementsData();
        String[] patientSeenCheckbox = form.getPatientSeenCheckbox();
        String startDateA = form.getStartDateA();
        String endDateA = form.getEndDateA();

        ArrayList<String> reportMsg = new ArrayList<String>();

        if (!validateForm(request, form, messages)) {
            MiscUtils.getLogger().debug("the form is invalid");
            return INPUT;
        }

        if (patientSeenCheckbox != null) {
            int nbPatient = mData.getNbPatientSeen(startDateA, endDateA);
            String msg = messages.text("oscarReport.CDMReport.msgPatientSeen", Integer.toString(nbPatient), startDateA, endDateA);
            MiscUtils.getLogger().debug(msg);
            reportMsg.add(msg);
            reportMsg.add("");
        }

        getInAbnormalRangePercentage(request, form, messages, reportMsg);
        String title = messages.text("oscarReport.CDMReport.msgPercentageOfPatientInAbnormalRange");
        request.setAttribute("title", title);
        request.setAttribute("messages", reportMsg);

        return SUCCESS;
    }

    /*****************************************************************************************
     * validate the input value
     *
     * @return boolean
     ******************************************************************************************/
    private boolean validateForm(HttpServletRequest request, RptInitializePatientsInAbnormalRangeCDMReportForm form,
            PageMessages messages) {
        EctValidation ectValidation = new EctValidation();

        String[] startDateC = form.getStartDateC();
        String[] endDateC = form.getEndDateC();
        String[] upperBound = form.getUpperBound();
        String[] lowerBound = form.getLowerBound();
        String[] abnormalCheckbox = form.getAbnormalCheckbox();
        boolean valid = true;
        // The hidden type/instruction fields are echoes of the session definitions; anything else
        // is a tampered request and its row is skipped, here and in the report loop.
        CdmReportSelectionValidator selection = CdmReportSelectionValidator.fromSession(request);

        if (abnormalCheckbox != null) {

            for (int i = 0; i < abnormalCheckbox.length; i++) {
                // The index is request data: parse and range-check it before any array access.
                int ctr = selection.acceptedRow(abnormalCheckbox[i], CdmReportSelectionValidator.length(startDateC),
                        CdmReportSelectionValidator.length(endDateC), CdmReportSelectionValidator.length(upperBound),
                        CdmReportSelectionValidator.length(lowerBound));
                if (ctr < 0) {
                    continue;
                }
                String startDate = startDateC[ctr];
                String endDate = endDateC[ctr];
                String upper = upperBound[ctr];
                String lower = lowerBound[ctr];
                String measurementType = selection.acceptedMeasurementType(ctr, MappedFormValues.get(request,
                        "measurementTypeC" + ctr));
                if (measurementType == null) {
                    continue;
                }
                // The aggregate is also queried when no instruction checkbox is selected.
                if (new RptCheckGuideline().getValidation(measurementType) == 1
                        && (RptCheckGuideline.numericValue(upper) == null
                        || RptCheckGuideline.numericValue(lower) == null)) {
                    messages.addError(INVALID_VALUE_MESSAGE, measurementType);
                    valid = false;
                    continue;
                }
                // The posted value(mNbInstrcsCN) count is ignored: the rendered list bounds the loop.
                int iNumMInstrc = selection.instructionCount(ctr);
                String upperMsg = messages.text("oscarReport.CDMReport.msgUpperBoundValue", measurementType);
                String lowerMsg = messages.text("oscarReport.CDMReport.msgLowerBoundValue", measurementType);

                if (!ectValidation.isDate(startDate)) {
                    messages.addError("oscarReport.CDMReport.msgInvalidDate", measurementType);

                    valid = false;
                }
                if (!ectValidation.isDate(endDate)) {
                    messages.addError("oscarReport.CDMReport.msgInvalidDate", measurementType);

                    valid = false;
                }
                for (int j = 0; j < iNumMInstrc; j++) {

                    String mInstrc = selection.acceptedMeasuringInstruction(ctr, MappedFormValues.get(request,
                            "mInstrcsCheckboxC" + ctr + j));
                    if (mInstrc != null) {
                        List<Validations> vs = ectValidation.getValidationType(measurementType, mInstrc);
                        String regExp = null;
                        double dMax = 0;
                        double dMin = 0;

                        if (!vs.isEmpty()) {
                            Validations v = vs.iterator().next();
                            // A non-numeric rule (Yes/No/NA, Provided/Revised/Reviewed) stores no bounds; unboxing
                            // its NULL max/min into a double threw before any report line was produced.
                            dMax = v.getMaxValue() != null ? v.getMaxValue() : 0;
                            dMin = v.getMinValue() != null ? v.getMinValue() : 0;
                            regExp = v.getRegularExp();
                        }

                        if (!ectValidation.isInRange(dMax, dMin, upper)) {
                            messages.addError("oscarReport.CDMReport.msgOutOfRange", upperMsg, Double.toString(dMin), Double.toString(dMax));

                            valid = false;
                        } else if (!ectValidation.isInRange(dMax, dMin, lower)) {
                            messages.addError("oscarReport.CDMReport.msgOutOfRange", lowerMsg, Double.toString(dMin), Double.toString(dMax));

                            valid = false;
                        } else if (!ectValidation.matchRegExp(regExp, upper)) {
                            messages.addError(INVALID_VALUE_MESSAGE, upperMsg);

                            valid = false;
                        } else if (!ectValidation.matchRegExp(regExp, lower)) {
                            messages.addError(INVALID_VALUE_MESSAGE, lowerMsg);

                            valid = false;
                        } else if (!ectValidation.isValidBloodPressure(regExp, upper)) {
                            messages.addError("errors.bloodPressure");

                            valid = false;
                        } else if (!ectValidation.isValidBloodPressure(regExp, lower)) {
                            messages.addError("errors.bloodPressure");

                            valid = false;
                        }

                    }
                }
            }
        }
        if (!selection.isValid()) {
            messages.addError("oscarReport.CDMReport.msgInvalidSelection");
        }
        return valid && selection.isValid();
    }

    /**
     * Gets the number of Patient in the abnormal range during a time period
     *
     * @return ArrayList which contain the result in String format
     */
    private ArrayList<String> getInAbnormalRangePercentage(HttpServletRequest request,
            RptInitializePatientsInAbnormalRangeCDMReportForm form,
            PageMessages messages, ArrayList<String> metGLPercentageMsg) {
        String[] startDateC = form.getStartDateC();
        String[] endDateC = form.getEndDateC();
        String[] upperBound = form.getUpperBound();
        String[] lowerBound = form.getLowerBound();
        String[] abnormalCheckbox = form.getAbnormalCheckbox();
        RptCheckGuideline checkGuideline = new RptCheckGuideline();
        CdmReportSelectionValidator selection = CdmReportSelectionValidator.fromSession(request);

        if (abnormalCheckbox != null) {
            try {
                MiscUtils.getLogger().debug("the length of abnormal range checkbox is " + abnormalCheckbox.length);

                for (int i = 0; i < abnormalCheckbox.length; i++) {
                    // The index is request data: parse and range-check it before any array access.
                    int ctr = selection.acceptedRow(abnormalCheckbox[i], CdmReportSelectionValidator.length(startDateC),
                            CdmReportSelectionValidator.length(endDateC), CdmReportSelectionValidator.length(upperBound),
                            CdmReportSelectionValidator.length(lowerBound));
                    if (ctr < 0) {
                        continue;
                    }
                    MiscUtils.getLogger().debug("the value of abnormal range Checkbox is: " + ctr);
                    String startDate = startDateC[ctr];
                    String endDate = endDateC[ctr];
                    String upper = upperBound[ctr];
                    String lower = lowerBound[ctr];
                    // Only a type the server rendered for this row may drive the patient-wide queries.
                    String measurementType = selection.acceptedMeasurementType(ctr, MappedFormValues.get(request,
                            "measurementTypeC" + ctr));
                    if (measurementType == null) {
                        continue;
                    }
                    // The posted value(mNbInstrcsCN) count is ignored: the rendered list bounds the loop.
                    int iNumMInstrc = selection.instructionCount(ctr);
                    double nbMetGL = 0;
                    double metGLPercentage = 0;

                    for (int j = 0; j < iNumMInstrc; j++) {
                        metGLPercentage = 0;
                        nbMetGL = 0;

                        String mInstrc = selection.acceptedMeasuringInstruction(ctr, MappedFormValues.get(request,
                                "mInstrcsCheckboxC" + ctr + j));
                        if (mInstrc != null) {
                            List<Object[]> os = measurementDao.findLastEntered(ConversionUtils.fromDateString(startDate),
                                    ConversionUtils.fromDateString(endDate), measurementType, mInstrc);
                            double nbGeneral = 0;
                            if (measurementType.compareTo("BP") == 0) {
                                for (Object[] o : os) {
                                    Integer demographicNo = (Integer) o[0];
                                    Date maxDateEntered = (Date) o[1];

                                    for (Measurement m : measurementDao.findByDemographicNoTypeAndDate(demographicNo, maxDateEntered, measurementType, mInstrc)) {
                                        if (checkGuideline.isBloodPressureMetGuideline(m.getDataField(), upper, "<")
                                                && checkGuideline.isBloodPressureMetGuideline(m.getDataField(), lower, ">")) {
                                            nbMetGL++;
                                        }
                                    }
                                    nbGeneral++;
                                }
                                if (nbGeneral != 0) {
                                    MiscUtils.getLogger().debug("the total number of patients seen: "
                                            + nbGeneral + " nb of them pass the test: " + nbMetGL);
                                    metGLPercentage = Math.round(nbMetGL / nbGeneral * 100);
                                }

                                String[] param = {startDate, endDate, measurementType, mInstrc, lower, upper, "(" + nbMetGL + "/" + nbGeneral + ")" + Double.toString(metGLPercentage)};
                                String msg = messages.text("oscarReport.CDMReport.msgNbOfPatientsInAbnormalRange", (Object[]) param);
                                MiscUtils.getLogger().debug(msg);
                                metGLPercentageMsg.add(msg);
                            } else if (checkGuideline.getValidation(measurementType) == 1) {
                                for (Object[] o : os) {
                                    Integer demographicNo = (Integer) o[0];
                                    Date maxDateEntered = (Date) o[1];

                                    List<Object[]> dfs = measurementDao.findByDemoNoDateTypeMeasuringInstrAndDataField(demographicNo,
                                            maxDateEntered, measurementType, mInstrc, upper, lower);

                                    if (!dfs.isEmpty()) {
                                        nbMetGL++;
                                    }
                                    nbGeneral++;
                                }

                                if (nbGeneral != 0) {
                                    metGLPercentage = Math.round(nbMetGL / nbGeneral * 100);
                                }

                                String[] param = {startDate, endDate, measurementType, mInstrc, lower, upper, "(" + nbMetGL + "/" + nbGeneral + ")" + Double.toString(metGLPercentage)};
                                String msg = messages.text("oscarReport.CDMReport.msgNbOfPatientsInAbnormalRange", (Object[]) param);
                                MiscUtils.getLogger().debug(msg);
                                metGLPercentageMsg.add(msg);
                            } else {
                                for (Object[] o : os) {
                                    Integer demographicNo = (Integer) o[0];
                                    Date maxDateEntered = (Date) o[1];

                                    for (Measurement m : measurementDao.findByDemographicNoTypeAndDate(demographicNo, maxDateEntered, measurementType, mInstrc)) {
                                        if (checkGuideline.isYesNoMetGuideline(m.getDataField(), upper)) {
                                            nbMetGL++;
                                        }
                                        break;
                                    }
                                    nbGeneral++;
                                }
                                if (nbGeneral != 0) {
                                    metGLPercentage = Math.round(nbMetGL / nbGeneral * 100);
                                }
                                String[] param = {startDate, endDate, measurementType, mInstrc, upper, "(" + nbMetGL + "/" + nbGeneral + ")" + Double.toString(metGLPercentage)};
                                String msg = messages.text("oscarReport.CDMReport.msgNbOfPatientsIs", (Object[]) param);
                                MiscUtils.getLogger().debug(msg);
                                metGLPercentageMsg.add(msg);
                            }
                        }
                    }

                    // percentage of patients who are in abnormal range for the same test with all measuring instruction
                    metGLPercentage = 0;
                    nbMetGL = 0;

                    List<Object[]> os = measurementDao.findLastEntered(ConversionUtils.fromDateString(startDate), ConversionUtils.fromDateString(endDate), measurementType);
                    double nbGeneral = 0;

                    if (measurementType.compareTo("BP") == 0) {
                        for (Object[] o : os) {
                            Integer demographicNo = (Integer) o[0];
                            Date maxDateEntered = (Date) o[1];

                            for (Measurement m : measurementDao.findByDemoNoDateAndType(demographicNo, maxDateEntered, measurementType)) {
                                if (checkGuideline.isBloodPressureMetGuideline(m.getDataField(), upper, "<")
                                        && checkGuideline.isBloodPressureMetGuideline(m.getDataField(), lower, ">")) {
                                    nbMetGL++;
                                }
                            }
                            nbGeneral++;
                        }
                        if (nbGeneral != 0) {
                            MiscUtils.getLogger().debug("the total number of patients seen: " + nbGeneral + " nb of them pass the test: " + nbMetGL);
                            metGLPercentage = Math.round(nbMetGL / nbGeneral * 100);
                        }
                        String[] param = {startDate, endDate, measurementType, "", lower, upper, "(" + nbMetGL + "/" + nbGeneral + ")" + Double.toString(metGLPercentage)};
                        String msg = messages.text("oscarReport.CDMReport.msgNbOfPatientsInAbnormalRange", (Object[]) param);
                        MiscUtils.getLogger().debug(msg);
                        metGLPercentageMsg.add(msg);
                    } else if (checkGuideline.getValidation(measurementType) == 1) {
                        for (Object[] o : os) {
                            Integer demographicNo = (Integer) o[0];
                            Date maxDateEntered = (Date) o[1];
                            List<Object[]> data = measurementDao.findByDemoNoDateTypeAndDataField(demographicNo, maxDateEntered, measurementType, upper, lower);
                            if (!data.isEmpty()) {
                                nbMetGL++;
                            }
                            nbGeneral++;
                        }

                        if (nbGeneral != 0) {
                            metGLPercentage = Math.round(nbMetGL / nbGeneral * 100);
                        }
                        String[] param = {startDate, endDate, measurementType, "", lower, upper, "(" + nbMetGL + "/" + nbGeneral + ")" + Double.toString(metGLPercentage)};
                        String msg = messages.text("oscarReport.CDMReport.msgNbOfPatientsInAbnormalRange", (Object[]) param);
                        MiscUtils.getLogger().debug(msg);
                        metGLPercentageMsg.add(msg);
                    } else {
                        for (Object[] o : os) {
                            Integer demographicNo = (Integer) o[0];
                            Date maxDateEntered = (Date) o[1];

                            for (Measurement m : measurementDao.findByDemoNoDateAndType(demographicNo, maxDateEntered, measurementType)) {
                                if (checkGuideline.isYesNoMetGuideline(m.getDataField(), upper)) {
                                    nbMetGL++;
                                }
                            }
                            nbGeneral++;
                        }
                        if (nbGeneral != 0) {
                            metGLPercentage = Math.round(nbMetGL / nbGeneral * 100);
                        }
                        String[] param = {startDate, endDate, measurementType, "", upper, "(" + nbMetGL + "/" + nbGeneral + ")" + Double.toString(metGLPercentage)};
                        String msg = messages.text("oscarReport.CDMReport.msgNbOfPatientsIs", (Object[]) param);
                        MiscUtils.getLogger().debug(msg);
                        metGLPercentageMsg.add(msg);
                    }
                }
            } catch (Exception e) {
                throw new IllegalStateException("Unable to complete CDM range report", e);
            }
        } else {
            MiscUtils.getLogger().debug("guideline checkbox is null");
        }
        return metGLPercentageMsg;
    }
}
