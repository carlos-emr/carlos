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
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class RptInitializeFrequencyOfRelevantTestsCDMReportController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;
    private final MeasurementDao measurementDao;

    public RptInitializeFrequencyOfRelevantTestsCDMReportController(SecurityInfoManager securityInfoManager,
            MeasurementDao measurementDao) {
        this.securityInfoManager = securityInfoManager;
        this.measurementDao = measurementDao;
    }

    @RequestMapping(path = "/oscarReport/oscarMeasurements/InitializeFrequencyOfRelevantTestsCDMReport",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "input",
            view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/InitializeFrequencyOfRelevantTestsCDMReport.jsp")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/CDMReport.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws ServletException, IOException {

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_report", "r", null)) {
            throw new SecurityException("missing required sec object (_report)");
        }
        if (!CdmReportContexts.bind(request)) {
            CdmReportContexts.refuse(response, messages);
            return NONE;
        }


        ArrayList<String> reportMsg = new ArrayList<String>();
        ArrayList<String> headings = new ArrayList<String>();
        RptMeasurementsData mData = new RptMeasurementsData();
        String[] patientSeenCheckbox = this.getPatientSeenCheckbox();
        String startDateA = this.getStartDateA();
        String endDateA = this.getEndDateA();
        int nbPatient = 0;

        if (!validateForm(request, messages)) {
            return INPUT;
        }

        addHeading(headings, request, messages);
        if (patientSeenCheckbox != null) {
            nbPatient = mData.getNbPatientSeen(startDateA, endDateA);
            String msg = messages.text("oscarReport.CDMReport.msgPatientSeen", Integer.toString(nbPatient), startDateA, endDateA);
            MiscUtils.getLogger().debug(msg);
            reportMsg.add(msg);
            reportMsg.add("");
        }
        getFrequenceOfTestPerformed(request, messages, reportMsg);

        String title = messages.text("oscarReport.CDMReport.msgFrequencyOfRelevantTestsBeingPerformed");
        request.setAttribute("title", title);
        request.setAttribute("messages", reportMsg);
        return SUCCESS;
    }

    private ArrayList<String> addHeading(ArrayList<String> headings, HttpServletRequest request, PageMessages messages) {
        String hd = messages.text("oscarReport.CDMReport.msgFrequency");
        MiscUtils.getLogger().debug(hd);
        headings.add(hd);
        hd = messages.text("oscarReport.CDMReport.msgPercentage");
        MiscUtils.getLogger().debug(hd);
        headings.add(hd);
        return headings;
    }

    private boolean validateForm(HttpServletRequest request, PageMessages messages) {
        EctValidation ectValidation = new EctValidation();
        String[] startDateD = this.getStartDateD();
        String[] endDateD = this.getEndDateD();
        String[] frequencyCheckbox = this.getFrequencyCheckbox();
        boolean valid = true;
        // The hidden type/instruction fields are echoes of the session definitions; anything else
        // is a tampered request and its row is skipped, here and in the report loop.
        CdmReportSelectionValidator selection = CdmReportSelectionValidator.fromSession(request);

        if (frequencyCheckbox != null) {

            for (int i = 0; i < frequencyCheckbox.length; i++) {
                // The index is request data: parse and range-check it before any array access.
                int ctr = selection.acceptedRow(frequencyCheckbox[i], CdmReportSelectionValidator.length(startDateD),
                        CdmReportSelectionValidator.length(endDateD));
                if (ctr < 0) {
                    continue;
                }
                String startDate = startDateD[ctr];
                String endDate = endDateD[ctr];
                String measurementType = selection.acceptedMeasurementType(ctr, (String) this.getValue(request,
                        "measurementTypeD" + ctr));
                if (measurementType == null) {
                    continue;
                }

                if (ctr >= CdmReportSelectionValidator.length(getExactly())
                        || ctr >= CdmReportSelectionValidator.length(getMoreThan())
                        || ctr >= CdmReportSelectionValidator.length(getLessThan())
                        || getExactly()[ctr] < 0 || getMoreThan()[ctr] < 0 || getLessThan()[ctr] < 0) {
                    messages.addError("oscarReport.CDMReport.msgInvalidValue", measurementType);
                    valid = false;
                }

                if (!ectValidation.isDate(startDate)) {
                    messages.addError("oscarReport.CDMReport.msgInvalidDate", measurementType);

                    valid = false;
                }
                if (!ectValidation.isDate(endDate)) {
                    messages.addError("oscarReport.CDMReport.msgInvalidDate", measurementType);

                    valid = false;
                }
            }
        }
        if (!selection.isValid()) {
            messages.addError("oscarReport.CDMReport.msgInvalidSelection");
        }
        return valid && selection.isValid();
    }

    /**
     * Gets the frequency of tests performed during a time period
     *
     * @return ArrayList which contain the result in String format
     */
    private ArrayList<String> getFrequenceOfTestPerformed(HttpServletRequest request, PageMessages messages,
            ArrayList<String> percentageMsg) {
        String[] startDateD = this.getStartDateD();
        String[] endDateD = this.getEndDateD();
        int[] exactly = this.getExactly();
        int[] moreThan = this.getMoreThan();
        int[] lessThan = this.getLessThan();
        String[] frequencyCheckbox = this.getFrequencyCheckbox();

        RptMeasurementsData mData = new RptMeasurementsData();
        CdmReportSelectionValidator selection = CdmReportSelectionValidator.fromSession(request);

        if (frequencyCheckbox != null) {
            try {

                for (int i = 0; i < frequencyCheckbox.length; i++) {
                    // The index is request data: parse and range-check it before any array access.
                    int ctr = selection.acceptedRow(frequencyCheckbox[i], CdmReportSelectionValidator.length(startDateD),
                            CdmReportSelectionValidator.length(endDateD), CdmReportSelectionValidator.length(exactly),
                            CdmReportSelectionValidator.length(moreThan), CdmReportSelectionValidator.length(lessThan));
                    if (ctr < 0) {
                        continue;
                    }
                    String startDate = startDateD[ctr];
                    String endDate = endDateD[ctr];
                    int exact = exactly[ctr];
                    int more = moreThan[ctr];
                    int less = lessThan[ctr];

                    // Only a type the server rendered for this row may drive the patient-wide queries.
                    String measurementType = selection.acceptedMeasurementType(ctr, (String) this.getValue(request,
                            "measurementTypeD" + ctr));
                    if (measurementType == null) {
                        continue;
                    }
                    // The posted value(mNbInstrcsDN) count is ignored: the rendered list bounds the loop.
                    int iNumMInstrc = selection.instructionCount(ctr);
                    ArrayList patients = mData.getPatientsSeen(startDate, endDate);
                    int nbPatients = patients.size();

                    for (int j = 0; j < iNumMInstrc; j++) {

                        double exactPercentage = 0;
                        double morePercentage = 0;
                        double lessPercentage = 0;
                        int nbExact = 0;
                        int nbMore = 0;
                        int nbLess = 0;
                        int nbTest = 0;

                        String mInstrc = selection.acceptedMeasuringInstruction(ctr, (String) this.getValue(request,
                                "mInstrcsCheckboxD" + ctr + j));
                        if (mInstrc != null) {
                            for (int k = 0; k < nbPatients; k++) {
                                String patient = (String) patients.get(k);

                                List<Measurement> ms = measurementDao.findByDemoNoTypeDateAndMeasuringInstruction(ConversionUtils.fromIntString(patient), ConversionUtils.fromDateString(startDate), ConversionUtils.fromDateString(endDate), measurementType, mInstrc);
                                nbTest = ms.size();

                                if (nbTest == exact) {
                                    nbExact++;
                                }
                                if (nbTest > more) {
                                    nbMore++;
                                }
                                if (nbTest < less) {
                                    nbLess++;
                                }

                                if (nbPatients != 0) {
                                    exactPercentage = Math.round(((double) nbExact / (double) nbPatients) * 100);
                                    morePercentage = Math.round(((double) nbMore / (double) nbPatients) * 100);
                                    lessPercentage = Math.round(((double) nbLess / (double) nbPatients) * 100);
                                }

                            }

                            String[] param0 = {startDate, endDate, measurementType, mInstrc, Double.toString(nbExact) + "/" + Double.toString(nbPatients) + " (" + Double.toString(exactPercentage) + "%)", Integer.toString(exact)};
                            String msg = messages.text("oscarReport.CDMReport.msgFrequencyOfRelevantTestsExact", (Object[]) param0);
                            MiscUtils.getLogger().debug(msg);
                            percentageMsg.add(msg);
                            String[] param1 = {startDate, endDate, measurementType, mInstrc, Double.toString(nbMore) + "/" + Double.toString(nbPatients) + " (" + Double.toString(morePercentage) + "%)", Integer.toString(more)};
                            msg = messages.text("oscarReport.CDMReport.msgFrequencyOfRelevantTestsMoreThan", (Object[]) param1);
                            MiscUtils.getLogger().debug(msg);
                            percentageMsg.add(msg);
                            String[] param2 = {startDate, endDate, measurementType, mInstrc, Double.toString(nbLess) + "/" + Double.toString(nbPatients) + " (" + Double.toString(lessPercentage) + "%)", Integer.toString(less)};
                            msg = messages.text("oscarReport.CDMReport.msgFrequencyOfRelevantTestsLessThan", (Object[]) param2);
                            MiscUtils.getLogger().debug(msg);
                            percentageMsg.add(msg);
                            percentageMsg.add("");
                        }
                    }
                }
            } catch (Exception e) {
                throw new IllegalStateException("Unable to complete CDM frequency report", e);
            }
        } else {
            MiscUtils.getLogger().debug("guideline checkbox is null");
        }
        return percentageMsg;
    }
    private final Map values = new HashMap();

    public void setValue(String key, Object value) {
        values.put(key, value);
    }

    /**
     * Returns a {@code value(key)} form field. Struts 7 never binds these names through
     * {@link #setValue}, so the posted request parameter is the source; see
     * {@link MappedFormValues}.
     */
    public Object getValue(HttpServletRequest request, String key) {
        Object value = values.get(key);
        return value != null ? value : MappedFormValues.get(request, key);
    }

    @FormField
    private String[] patientSeenCheckbox;

    public String[] getPatientSeenCheckbox() {
        return patientSeenCheckbox;
    }

    public void setPatientSeenCheckbox(String[] patientSeenCheckbox) {
        this.patientSeenCheckbox = patientSeenCheckbox;
    }

    @FormField
    private String startDateA;

    public String getStartDateA() {
        return startDateA;
    }

    public void setStartDateA(String startDateA) {
        this.startDateA = startDateA;
    }

    @FormField
    private String endDateA;

    public String getEndDateA() {
        return endDateA;
    }

    public void setEndDateA(String endDateA) {
        this.endDateA = endDateA;
    }


    /******************************************************************
     *Getter and Setter for Frequency of Relevant tests being performed
     ******************************************************************/
    @FormField
    private String[] frequencyCheckbox;

    public String[] getFrequencyCheckbox() {
        return frequencyCheckbox;
    }

    public void setFrequencyCheckbox(String[] frequencyCheckbox) {
        this.frequencyCheckbox = frequencyCheckbox;
    }

    @FormField
    private String[] startDateD;

    public String[] getStartDateD() {
        return startDateD;
    }

    public void setStartDateD(String[] startDateD) {
        this.startDateD = startDateD;
    }

    @FormField
    private String[] endDateD;

    public String[] getEndDateD() {
        return endDateD;
    }

    public void setEndDateD(String[] endDateD) {
        this.endDateD = endDateD;
    }

    @FormField
    private int[] exactly;

    public int[] getExactly() {
        return exactly;
    }

    public void setExactly(int[] exactly) {
        this.exactly = exactly;
    }

    @FormField
    private int[] moreThan;

    public int[] getMoreThan() {
        return moreThan;
    }

    public void setMoreThan(int[] moreThan) {
        this.moreThan = moreThan;
    }

    @FormField
    private int[] lessThan;

    public int[] getLessThan() {
        return lessThan;
    }

    public void setLessThan(int[] lessThan) {
        this.lessThan = lessThan;
    }
}
