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


package io.github.carlos_emr.carlos.lab.ca.on;

import io.github.carlos_emr.carlos.documentManager.data.LabAttachmentReference;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.Set;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.LabReportInformationDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.LabReportInformation;
import io.github.carlos_emr.carlos.utility.DateUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.lab.ca.bc.PathNet.PathnetResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.CML.CMLLabTest;
import io.github.carlos_emr.carlos.lab.ca.on.Spire.SpireLabTest;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;


/**
 * @author Jay Gallagher
 */
public class LabResultData implements Comparable<LabResultData> {

    Logger logger = MiscUtils.getLogger();
	OscarLogDao oscarLogDao = (OscarLogDao) SpringUtils.getBean(OscarLogDao.class);

    public static final String CML = "CML";
    public static final String EPSILON = "Epsilon";
    public static final String MDS = "MDS";
    public static final String EXCELLERIS = "BCP"; //EXCELLERIS
    public static final String DOCUMENT = "DOC"; //INTERNAL DOCUMENT
    public static final String HRM = "HRM";
    public static final String Spire = "Spire";
    public static final String ALPHAHL7 = "ALPHA";
    public static final String TRUENORTH = "TRUENORTH";

    //HL7TEXT handles all messages types recieved as a hl7 formatted string
    public static String HL7TEXT = "HL7";

    private static final Set<String> REPORT_TYPES =
            Set.of(CML, EPSILON, MDS, EXCELLERIS, DOCUMENT, HRM, Spire, ALPHAHL7, TRUENORTH, HL7TEXT);

    private boolean attachmentUnavailable;

    public String segmentID;
    public String labPatientId;
    public String acknowledgedStatus;

    public String accessionNumber;
    public String healthNumber;
    public String patientName;
    public String sex;
    public String resultStatus;
    public int finalResultsCount = 0;
    public String lastUpdateDate;
    public String dateTime;
    private String dateTimeOrder;
    private Date dateTimeObr;
    public String priority;
    public String requestingClient;
    public String discipline;
    public String reportStatus;
    public boolean abn = false;
    public String labType; // ie CML or MDS
    public boolean finalRes = true;
    public Boolean isMatchedToPatient = null;
    public String multiLabId;
    public String label;
    public String description;
    public boolean cancelledReport = false;

    private Integer ackCount = null;
    private Integer multiplAckCount = null;
    private transient boolean multipleAckCountUnavailable;
    private ArrayList<Integer> duplicateLabIds = new ArrayList<Integer>();

    public LabResultData() {
    }

    public LabResultData(String labT) {
        if (CML.equals(labT)) {
            labType = CML;
        } else if (MDS.equals(labT)) {
            labType = MDS;
        } else if (EXCELLERIS.equals(labT)) {
            labType = EXCELLERIS;
        } else if (HL7TEXT.equals(labT)) {
            labType = HL7TEXT;
        } else if (EPSILON.equals(labT)) {
            labType = EPSILON;
        } else if (HRM.equals(labT)) {
            labType = HRM;
        } else if (Spire.equals(labT)) {
            labType = Spire;
        }

    }

    /**
     * Whether a request names a type of report exactly as it is stored. The database compares it without case, accents and trailing
     * spaces, so another spelling would find the report without the access rules of its type.
     */
    public static boolean isReportType(String type) {
        return type != null && REPORT_TYPES.contains(type);
    }

    /**
     * Stands in a list for a report whose data are missing or unreadable, so that the gap is visible.
     *
     * @param labType the report's lab type
     * @return a row without details; the caller adds the report's number and routing status
     */
    public static LabResultData unavailable(String labType) {
        LabResultData missing = new LabResultData(labType);
        missing.label = "Lab report unavailable";
        missing.description = "";
        missing.patientName = "";
        missing.dateTime = "";
        missing.finalRes = false;
        missing.setAttachmentUnavailable(true);
        return missing;
    }

    public String getLabPatientId() {
        return this.labPatientId;
    }

    public void setLabPatientId(String lpi) {
        this.labPatientId = lpi;
    }

    public boolean isAttachmentUnavailable() {
        return attachmentUnavailable;
    }

    public void setAttachmentUnavailable(boolean attachmentUnavailable) {
        this.attachmentUnavailable = attachmentUnavailable;
    }

    public String getAttachmentKey() {
        return LabAttachmentReference
                .stored(labType, Integer.parseInt(segmentID)).key();
    }

    public String getSegmentID() {
        return this.segmentID;
    }

    public void setSegmentID(String sid) {
        this.segmentID = sid;
    }

    public boolean isAbnormal() {
        // For documents, the abn field is pre-set when loading data from the database
        // For labs, we calculate abnormal status on-demand based on lab type.
        if (EXCELLERIS.equals(this.labType)) {
            //logger.debug("excelleris is doc type");
            PathnetResultsData prd = newPathnetResultsData();
            if (prd.findPathnetAdnormalResults(this.segmentID) > 0) {
                this.abn = true;
            }
        } else if (CML.equals(this.labType) || EPSILON.equals(this.labType)) {

            //logger.debug("cml is doc type");
            CMLLabTest cml = new CMLLabTest();
            if (cml.findCMLAdnormalResults(this.segmentID) > 0) {
                this.abn = true;
            }
        }
        // For DOCUMENT type, abn is already set from Document.abnormal field

        return abn;


    }

	public String getLabType() {
		return labType;
	}

    /**
     * Keeps the stored status for display. Excelleris handlers decode OBR-25 before storage,
     * so their completed and corrected reports follow the same listing policy as F and C.
     * Only a completed correction is final when Ontario supplies two statuses.
     *
     * @param status report status from the chart or inbox query
     */
    public void applyListingReportStatus(String status) {
        reportStatus = status;
        finalRes = HRM.equals(labType) || switch (status) {
            case "F", "C" -> true;
            case "complete", "Completed", "corrected", "Corrected", "Completed/Corrected" -> HL7TEXT.equals(labType);
            case null, default -> false;
        };
    }

    public boolean isFinal() {
        return finalRes;
    }

    public boolean isReportCancelled() {
        return cancelledReport;
    }

    public boolean isMDS() {
        boolean ret = false;
        if (MDS.equals(labType)) {
            ret = true;
        }
        return ret;
    }

    public boolean isCML() {
        boolean ret = false;
        if (CML.equals(labType)) {
            ret = true;
        }
        return ret;
    }

    public boolean isHL7TEXT() {
        boolean ret = false;
        if (HL7TEXT.equals(labType)) {
            ret = true;
        }
        return ret;
    }

    public boolean isDocument() {
        boolean ret = false;
        if (DOCUMENT.equals(labType)) {
            ret = true;
        }
        return ret;
    }

    public boolean isHRM() {
        boolean ret = false;
        if (HRM.equals(labType)) {
            ret = true;
        }
        return ret;
    }
    ////

    public static boolean isMDS(String type) {
        boolean ret = false;
        if (MDS.equals(type)) {
            ret = true;
        }
        return ret;
    }

    public static boolean isCML(String type) {
        boolean ret = false;
        if (CML.equals(type)) {
            ret = true;
        }
        return ret;
    }

    public static boolean isHL7TEXT(String type) {
        boolean ret = false;
        if (HL7TEXT.equals(type)) {
            ret = true;
        }
        return ret;
    }

    public static boolean isDocument(String type) {
        boolean ret = false;
        if (DOCUMENT.equals(type)) {
            ret = true;
        }
        return ret;
    }

    public static boolean isHRM(String type) {
        boolean ret = false;
        if (HRM.equals(type)) {
            ret = true;
        }
        return ret;
    }


    public String getDiscipline() {
        if (attachmentUnavailable) return null;
        if (CML.equals(this.labType)) {
            CMLLabTest cml = new CMLLabTest();
            this.discipline = cml.getDiscipline(this.segmentID);
        } else if (EXCELLERIS.equals(this.labType)) {
            PathnetResultsData prd = newPathnetResultsData();
            this.discipline = prd.findPathnetDisipline(this.segmentID);
        } else if (Spire.equals(this.labType)) {
            SpireLabTest spire = new SpireLabTest(
                    SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class),
                    SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.LabPatientPhysicianInfoDao.class),
                    SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class),
                    SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.LabReportInformationDao.class),
                    SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.LabTestResultsDao.class));
            this.discipline = spire.getDiscipline(this.segmentID);
        }
        return this.discipline;
    }

    private static PathnetResultsData newPathnetResultsData() {
        return new PathnetResultsData(
                SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao.class),
                SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao.class),
                SpringUtils.getBean(io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7MessageDao.class),
                SpringUtils.getBean(io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7MshDao.class),
                SpringUtils.getBean(io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7ObrDao.class),
                SpringUtils.getBean(io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7ObxDao.class),
                SpringUtils.getBean(io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7OrcDao.class),
                SpringUtils.getBean(io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7PidDao.class),
                SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.EFormDocsDao.class),
                SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class));
    }

    public String getPatientName() {
        return this.patientName;
    }

    public String getHealthNumber() {
        return this.healthNumber;
    }

    public String getSex() {
        return this.sex;
    }

	public String getResultStatus(){
		return this.resultStatus;
	}

	public String getLastUpdateDate() {
		return lastUpdateDate;
	}

	public void setLastUpdateDate(String lastUpdateDate) {
		this.lastUpdateDate = lastUpdateDate;
	}

    public boolean isMatchedToPatient() {
        if (logger.isDebugEnabled()) {
            logger.debug("in isMatchedToPatient, segmentID={}, labType={}",
                    LogSafe.sanitize(this.segmentID), LogSafe.sanitize(this.labType));
        }
        if (this.isMatchedToPatient == null) {
            CommonLabResultData commonLabResultData = new CommonLabResultData();
            if (this.labType.equals("DOC")) {
                this.isMatchedToPatient = commonLabResultData.isDocLinkedWithPatient(this.segmentID, this.labType);
            } else if (this.labType.equals("HRM")) {
                this.isMatchedToPatient = commonLabResultData.isHRMLinkedWithPatient(this.segmentID, this.labType);
            } else {
                this.isMatchedToPatient = commonLabResultData.isLabLinkedWithPatient(this.segmentID, this.labType);
            }
        }
        return this.isMatchedToPatient;
    }


    public String getDateTime() {
        return this.dateTime;
    }

    public String getAcknowledgedStatus() {
        return this.acknowledgedStatus;
    }

    public void setAcknowledgedStatus(String as) {
        this.acknowledgedStatus = as;
    }

    public String getReportStatus() {
		/* if (EXCELLERIS.equals(this.labType)){
            PathnetResultsData prd = new PathnetResultsData();
            this.reportStatus = prd.findPathnetStatus(this.segmentID);
        }*/
        return this.reportStatus;
    }

    public String getPriority() {
        return this.priority;
    }


    public String getRequestingClient() {
		/*if (EXCELLERIS.equals(this.labType)){
            PathnetResultsData prd = new PathnetResultsData();
            this.requestingClient = prd.findPathnetOrderingProvider(this.segmentID);
        }*/
        return this.requestingClient;
    }

    /** Sets the full date to sort by when {@link #dateTime} is less than that, such as a year alone. */
    public void setDateTimeOrder(String dateTimeOrder) {
        this.dateTimeOrder = dateTimeOrder;
    }

    /** @return the text of the date to sort by: {@link #getDateTime()} unless another was set */
    public String getDateTimeOrder() {
        return dateTimeOrder == null ? getDateTime() : dateTimeOrder;
    }

    public Date getDateObj() {
        if (attachmentUnavailable) return null;
        if (EXCELLERIS.equals(this.labType)) {

            this.dateTimeObr = UtilDateUtilities.getDateFromString(this.getDateTime(), "yyyy-MM-dd HH:mm:ss");
        } else if (HL7TEXT.equals(this.labType) || Spire.equals(this.labType)) {
            String time = this.getDateTime();
            if (time == null) {
                return null;
            }
            time = time.trim();
            String fullFormat = "yyyy-MM-dd HH:mm:ss";
            if (time.length() > fullFormat.length()) {
                // Native SQL received timestamps include fractional seconds, even .0.
                // This legacy parser uses whole-second precision; reject other suffixes.
                if (!time.substring(fullFormat.length()).matches("\\.[0-9]{1,9}")) return null;
                time = time.substring(0, fullFormat.length());
            }
            String dateFormat = fullFormat.substring(0, time.length());
            this.dateTimeObr = UtilDateUtilities.getDateFromString(time, dateFormat);
        } else if (CML.equals(this.labType)) {
            String date = "";

            LabReportInformationDao dao = SpringUtils.getBean(LabReportInformationDao.class);
            for (Object[] i : dao.findReportsByPhysicianId(Integer.parseInt(this.getSegmentID()))) {
                LabReportInformation lri = (LabReportInformation) i[0];
                date = lri.getPrintDate() + lri.getPrintTime();
            }
            this.dateTimeObr = UtilDateUtilities.getDateFromString(date, "yyyyMMddHH:mm");
        }

        return this.dateTimeObr;
    }

    public String getDateObjFormated() {
        return DateUtils.formatDate(this.dateTimeObr, null);
    }

    public String getDescription() {
        return this.description;
    }

	public boolean hasRead(String providerNo) {
		String type = isHRM() ? "hrm" : (isDocument() ? "document" : "lab");
		return oscarLogDao.hasRead(providerNo, type, segmentID);
	}

    public void setDescription(String description) {
        this.description = description;
    }

    public void setDateObj(Date d) {
        this.dateTimeObr = d;
    }

    @Override
    public int compareTo(LabResultData other) {
        int result = Comparator.nullsLast(Comparator.<Date>reverseOrder()).compare(getDateObj(), other.getDateObj());
        if (result != 0) return result;
        result = Integer.compare(other.finalResultsCount, finalResultsCount);
        if (result != 0) return result;
        result = compareSegmentIds(segmentID, other.segmentID);
        if (result != 0) return result;
        return Comparator.nullsLast(Comparator.<String>naturalOrder()).compare(labType, other.labType);
    }

    private static int compareSegmentIds(String left, String right) {
        if (left == null || right == null) {
            return Comparator.nullsLast(Comparator.<String>reverseOrder()).compare(left, right);
        }
        boolean leftNumeric = left.matches("[0-9]+");
        boolean rightNumeric = right.matches("[0-9]+");
        if (leftNumeric && rightNumeric) {
            return new java.math.BigInteger(right).compareTo(new java.math.BigInteger(left));
        }
        if (leftNumeric != rightNumeric) return leftNumeric ? -1 : 1;
        return right.compareTo(left);
    }

    public CompareId getComparatorId() {
        return new CompareId();
    }


    /**
     * Keys ({@link #labKey}) of the labs attached to a consultation, consultation response or eForm,
     * for the CML, MDS and PathNet (BCP) "attached vs. not attached" split.
     *
     * <p>Source-qualified rows match only a routing of the same source and patient. Different
     * sources may share a number and both remain attached. For legacy rows without a stored
     * source, recover a key only when this patient's joined routings identify one lab source;
     * foreign-patient and document routings never count.</p>
     *
     * @param attachmentRoutingRows {@code findLabs} rows: {@code [attachment, PatientLabRouting]}
     * @param demographicNo the patient whose listing is being built
     * @return the unambiguous {@code "TYPE:number"} keys; never {@code null}
     */
    public static java.util.Set<String> attachedLabKeys(java.util.List<Object[]> attachmentRoutingRows, String demographicNo) {
        java.util.Map<Integer, java.util.Set<String>> typesByLabNo = new java.util.HashMap<>();
        java.util.Set<String> keys = new java.util.HashSet<>();
        if (attachmentRoutingRows != null && demographicNo != null) {
            for (Object[] row : attachmentRoutingRows) {
                if (row == null || row.length < 2 || !(row[1] instanceof PatientLabRouting routing)) {
                    continue;
                }
                if (routing.getDemographicNo() == null || !demographicNo.trim().equals(routing.getDemographicNo().toString())
                        || routing.getLabType() == null || DOCUMENT.equals(routing.getLabType())) {
                    continue;
                }
                String storedSource = switch (row[0]) {
                    case io.github.carlos_emr.carlos.commn.model.ConsultDocs doc -> doc.getLabType();
                    case io.github.carlos_emr.carlos.commn.model.ConsultResponseDoc doc -> doc.getLabType();
                    case io.github.carlos_emr.carlos.commn.model.EFormDocs doc -> doc.getLabType();
                    case null, default -> null;
                };
                if (storedSource != null) {
                    if (storedSource.equals(routing.getLabType())) {
                        keys.add(labKey(storedSource, String.valueOf(routing.getLabNo())));
                    }
                    continue;
                }
                typesByLabNo.computeIfAbsent(routing.getLabNo(), k -> new java.util.HashSet<>()).add(routing.getLabType());
            }
        }
        for (java.util.Map.Entry<Integer, java.util.Set<String>> entry : typesByLabNo.entrySet()) {
            if (entry.getValue().size() == 1) {
                keys.add(labKey(entry.getValue().iterator().next(), String.valueOf(entry.getKey())));
            }
        }
        return keys;
    }

    /**
     * The {@code "TYPE:number"} key {@link #attachedLabKeys} produces, for a candidate lab.
     *
     * @param labType the listing's lab type, e.g. {@link #CML}
     * @param labNumber the candidate's lab number ({@link #segmentID})
     * @return the key
     */
    public static String labKey(String labType, String labNumber) {
        return labType + ":" + labNumber;
    }

    public class CompareId implements Comparator<LabResultData> {

        public int compare(LabResultData lab1, LabResultData lab2) {
            int labPatientId1 = Integer.parseInt(lab1.labPatientId);
            int labPatientId2 = Integer.parseInt(lab2.labPatientId);

            if (labPatientId1 < labPatientId2)
                return -1;
            else if (labPatientId1 > labPatientId2)
                return 1;
            else
                return 0;
        }
    }

    public String getDisciplineDisplayString() {
        String temp;

        if ("REF_I12".equals(discipline)) temp = "REFERRAL";
        else if (discipline != null && discipline.startsWith("ORU_R01:"))
            return (discipline.substring("ORU_R01:".length()));
        else temp = discipline;

        return (StringUtils.maxLenString(temp, 13, 10, "..."));
    }


    public int getAckCount() {
        if (ackCount == null) {
            CommonLabResultData data = new CommonLabResultData();
            ackCount = data.getAckCount(this.segmentID, this.labType);
        }

        return (ackCount);
    }

    public void setAckCount(Integer ackCount) {
        this.ackCount = ackCount;
    }

    /**
     * Returns whether {@link #ackCount} has already been populated (e.g. by a batch loader or test)
     * without triggering a lazy database lookup.
     *
     * @return boolean {@code true} when {@code ackCount} is non-null
     */
    public boolean hasPreloadedAckCount() {
        return this.ackCount != null;
    }

    public int getMultipleAckCount() {
        if (multiplAckCount == null) {

            // String[] multiId = this.multiLabId.split(",");
            CommonLabResultData data = new CommonLabResultData();
            String[] multiId;
            try {
                multiId = data.getMatchingLabs(this.segmentID, this.labType).split(",");
            } catch (io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData.IncompleteCmlVersionChainException unavailable) {
                // This optional listing aggregate must not hide otherwise readable reports.
                // Individual acknowledgements remain real; chain-dependent writes stay strict.
                logger.warn("CML acknowledgement history is incomplete; aggregate count withheld");
                multipleAckCountUnavailable = true;
                multiplAckCount = -1;
                return multiplAckCount;
            }
            int count = 0;
            if (multiId.length == 1) {
                count = -1;
            } else {
                for (int i = 0; i < multiId.length; i++) {
                    count = count + data.getAckCount(multiId[i], this.labType);
                }
            }
            multiplAckCount = count;
        }

        return (multiplAckCount);
    }

    public void setMultipleAckCount(Integer multipleAckCount) {
        this.multiplAckCount = multipleAckCount;
        this.multipleAckCountUnavailable = false;
    }

    /**
     * Returns whether {@link #multiplAckCount} has already been populated (e.g. by a batch loader or
     * test) without triggering a lazy database lookup.
     *
     * @return boolean {@code true} when {@code multiplAckCount} is non-null
     */
    public boolean hasPreloadedMultipleAckCount() {
        return this.multiplAckCount != null;
    }

    /**
     * Marks the aggregate acknowledgement count as unavailable when a CML version chain is
     * incomplete, matching the lazy fallback in {@link #getMultipleAckCount()}.
     */
    public void markMultipleAckCountUnavailable() {
        this.multipleAckCountUnavailable = true;
        this.multiplAckCount = -1;
    }

    /** Display state only: preserve the existing JSON/XML acknowledgement-count contract. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isMultipleAckCountUnavailable() {
        getMultipleAckCount();
        return multipleAckCountUnavailable;
    }

    public ArrayList<Integer> getDuplicateLabIds() {
        return (duplicateLabIds);
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

}
