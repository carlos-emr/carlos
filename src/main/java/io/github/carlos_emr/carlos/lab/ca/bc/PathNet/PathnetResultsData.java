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

package io.github.carlos_emr.carlos.lab.ca.bc.PathNet;


import io.github.carlos_emr.carlos.billing.CA.BC.dao.*;
import io.github.carlos_emr.carlos.billing.CA.BC.model.*;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.billing.CA.BC.util.PathNetLabResults;
import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

import java.sql.Timestamp;
import java.util.*;

/**
 * @author Jay Gallagher
 */
public class PathnetResultsData {
    private final ConsultDocsDao consultDocsDao;
    private final ConsultResponseDocDao consultResponseDocDao;
    private final Hl7MessageDao hl7MsgDao;
    private final Hl7MshDao hl7MshDao;
    private final Hl7ObrDao hl7ObrDao;
    private final Hl7ObxDao hl7ObxDao;
    private final Hl7OrcDao hl7OrcDao;
    private final Hl7PidDao hl7PidDao;
    private final EFormDocsDao eformDocsDao;
    private final PatientLabRoutingDao patientLabRoutingDao;

    /**
     * Creates a PathnetResultsData helper backed by the supplied DAOs.
     *
     * @param consultDocsDao ConsultDocsDao consultation request attachment DAO
     * @param consultResponseDocDao ConsultResponseDocDao consultation response attachment DAO
     * @param hl7MsgDao Hl7MessageDao PathNet HL7 message DAO
     * @param hl7MshDao Hl7MshDao PathNet MSH DAO
     * @param hl7ObrDao Hl7ObrDao PathNet OBR DAO
     * @param hl7ObxDao Hl7ObxDao PathNet OBX DAO
     * @param hl7OrcDao Hl7OrcDao PathNet ORC DAO
     * @param hl7PidDao Hl7PidDao PathNet PID DAO
     * @param eformDocsDao EFormDocsDao eForm attachment DAO
     * @param patientLabRoutingDao PatientLabRoutingDao patient lab routing DAO
     */
    public PathnetResultsData(ConsultDocsDao consultDocsDao,
                              ConsultResponseDocDao consultResponseDocDao,
                              Hl7MessageDao hl7MsgDao,
                              Hl7MshDao hl7MshDao,
                              Hl7ObrDao hl7ObrDao,
                              Hl7ObxDao hl7ObxDao,
                              Hl7OrcDao hl7OrcDao,
                              Hl7PidDao hl7PidDao,
                              EFormDocsDao eformDocsDao,
                              PatientLabRoutingDao patientLabRoutingDao) {
        this.consultDocsDao = consultDocsDao;
        this.consultResponseDocDao = consultResponseDocDao;
        this.hl7MsgDao = hl7MsgDao;
        this.hl7MshDao = hl7MshDao;
        this.hl7ObrDao = hl7ObrDao;
        this.hl7ObxDao = hl7ObxDao;
        this.hl7OrcDao = hl7OrcDao;
        this.hl7PidDao = hl7PidDao;
        this.eformDocsDao = eformDocsDao;
        this.patientLabRoutingDao = patientLabRoutingDao;
    }

    Logger logger = MiscUtils.getLogger();

    /**
     * Populates ArrayList with labs attached to a consultation
     */
    // Populates labs for consult request
    public ArrayList<LabResultData> populatePathnetResultsData(String demographicNo, String consultationId, boolean attached) {
        java.util.Set<String> attachedLabs = LabResultData.attachedLabKeys(consultDocsDao.findLabs(ConversionUtils.fromIntString(consultationId)), demographicNo);
        List<Object[]> labsBCP = hl7MsgDao.findByDemographicAndLabType(ConversionUtils.fromIntString(demographicNo), "BCP");
        return populatePathnetResultsData(attachedLabs, labsBCP, attached);
    }

    public ArrayList<LabResultData> populatePathnetResultsDataEForm(String demographicNo, String fdid, boolean attached) {
        java.util.Set<String> attachedLabs = LabResultData.attachedLabKeys(eformDocsDao.findLabs(ConversionUtils.fromIntString(fdid)), demographicNo);
        List<Object[]> labsBCP = hl7MsgDao.findByDemographicAndLabType(ConversionUtils.fromIntString(demographicNo), "BCP");
        return populatePathnetResultsData(attachedLabs, labsBCP, attached);
    }

    // Populates labs for consult response
    public ArrayList<LabResultData> populatePathnetResultsDataConsultResponse(String demographicNo, String consultationId, boolean attached) {
        java.util.Set<String> attachedLabs = LabResultData.attachedLabKeys(consultResponseDocDao.findLabs(ConversionUtils.fromIntString(consultationId)), demographicNo);
        List<Object[]> labsBCP = hl7MsgDao.findByDemographicAndLabType(ConversionUtils.fromIntString(demographicNo), "BCP");
        return populatePathnetResultsData(attachedLabs, labsBCP, attached);
    }

    // Populates labs private shared method
    private ArrayList<LabResultData> populatePathnetResultsData(java.util.Set<String> attachedLabs, List<Object[]> labsBCP, boolean attached) {
        ArrayList<LabResultData> labResults = new ArrayList<LabResultData>();
        try {
            LabResultData lbData = new LabResultData(LabResultData.EXCELLERIS);

            for (Object[] o : labsBCP) {
                Hl7Message m = (Hl7Message) o[0];
                PatientLabRouting r = (PatientLabRouting) o[1];

                lbData.labType = LabResultData.EXCELLERIS;
                lbData.segmentID = "" + m.getId();
                lbData.labPatientId = "" + r.getId();
                lbData.dateTime = findPathnetObservationDate(lbData.segmentID);
                lbData.discipline = findPathnetDisipline(lbData.segmentID);

                if (attached && attachedLabs.contains(LabResultData.labKey(lbData.labType, lbData.segmentID))) labResults.add(lbData);
                else if (!attached && !attachedLabs.contains(LabResultData.labKey(lbData.labType, lbData.segmentID))) labResults.add(lbData);

                lbData = new LabResultData(LabResultData.EXCELLERIS);
            }
        } catch (Exception e) {
            logger.error("exception in CMLPopulate: ({})", e.getClass().getSimpleName());
        }
        return labResults;
    }

    /**
     * End Populates labs attached to consultation
     */


    public ArrayList<LabResultData> populatePathnetResultsData(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, Integer labNo) {
        if (providerNo == null) {
            providerNo = "";
        }
        if (patientFirstName == null) {
            patientFirstName = "";
        }
        if (patientLastName == null) {
            patientLastName = "";
        }
        if (patientHealthNumber == null) {
            patientHealthNumber = "";
        }
        if (status == null) {
            status = "";
        }

        ArrayList<LabResultData> labResults = new ArrayList<LabResultData>();
        try {
			List<PathNetLabResults> pathNetLabResultsList = null;

            if (labNo != null && labNo.intValue() > 0) {
				pathNetLabResultsList = hl7MshDao.findPathnetResultsByLabNo(labNo);
            } else {
                if (demographicNo == null) {
					pathNetLabResultsList = hl7MshDao.findPathnetResultsDataByPatientNameHinStatusAndProvider(patientLastName + "%^" + patientFirstName + "%", "%" + patientHealthNumber + "%", "%" + status + "%", providerNo.equals("") ? "%" : providerNo, "BCP");
                } else {
					pathNetLabResultsList = hl7MshDao.findPathnetResultsDeomgraphicNo(ConversionUtils.fromIntString(demographicNo), "BCP");
                }
            }

			for (PathNetLabResults o : pathNetLabResultsList) {
				Hl7Msh msh = o.getHl7Msh();
				Hl7Pid pid = o.getHl7Pid();
				Hl7Orc orc = o.getHl7Orc();

				String providerLabRoutingStatus = null;
				if (Objects.nonNull(o.getProviderLabRouting())) {
					providerLabRoutingStatus = o.getProviderLabRouting().getStatus();
				}

                LabResultData lbData = new LabResultData(LabResultData.EXCELLERIS);
                lbData.labType = LabResultData.EXCELLERIS;
                lbData.segmentID = "" + pid.getMessageId();

				if (demographicNo == null && !providerNo.equals("0") && providerLabRoutingStatus != null) {
					lbData.acknowledgedStatus = providerLabRoutingStatus;
                } else {
                    lbData.acknowledgedStatus = "U";
                }

                lbData.accessionNumber = justGetAccessionNumber(orc.getFillerOrderNumber());

                lbData.healthNumber = pid.getExternalId();
                lbData.patientName = pid.getPatientName();
                if (lbData.patientName != null) {
                    lbData.patientName = lbData.patientName.replaceAll("\\^", " ");
                }
                lbData.sex = pid.getSex();
                lbData.resultStatus = "0"; //TODO
                // solve lbData.resultStatus.add(oscar.Misc.getString(rs,"abnormalFlag"));
                lbData.dateTime = ConversionUtils.toTimestampString(msh.getDateTime());

                //priority
                lbData.priority = "----";
                lbData.requestingClient = justGetDocName(orc.getOrderingProvider());
                lbData.reportStatus = o.getMinResultStatus();
                lbData.finalRes = "F".equals(lbData.reportStatus);

                labResults.add(lbData);
            }
        } catch (Exception e) {
            logger.error("exception in pathnetPopulate ({})", e.getClass().getSimpleName());
        }
        return labResults;
    }

    public String findPathnetObservationDate(String labId) {
        Timestamp date = hl7PidDao.findObservationDateByMessageId(ConversionUtils.fromIntString(labId));
        if (date != null) {
            return ConversionUtils.toDateString(date);
        }
        return "";
    }

    public int findNumOfFinalResults(String labId) {
        return hl7PidDao.findByObservationResultStatusAndMessageId("F", ConversionUtils.fromIntString(labId)).size();
    }

    public boolean isLabLinkedWithPatient(String labId) {
        for (PatientLabRouting p : patientLabRoutingDao.findByLabNoAndLabType(ConversionUtils.fromIntString(labId), "BCP")) {
            String demo = "" + p.getDemographicNo();
            if (demo != null && !demo.trim().equals("0")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Extracts the accession from known legacy version suffixes; preserves ordinary identifiers.
     * @param s String the filler identifier, possibly null or empty
     * @return String the accession, or an empty string when no identifier is supplied
     */
    public String justGetAccessionNumber(String s) {
        if (s == null || s.isBlank()) return "";
        String[] nums = s.split("-", -1);
        if (nums.length == 3) {
            return nums[0];
        } else if (nums.length == 5) {
            return nums[0] + "-" + nums[1] + "-" + nums[2];
        } else {
            return s;
        }
    }

    /**
     * Finds the accession's report versions within the legacy four-month date window.
     * @param labId reviewed PathNet message identifier
     * @return comma-separated matching message identifiers, or labId when no accession/date
     *         is available or lookup fails
     */
    public String getMatchingLabs(String labId) {
        return getMatchingLabs(labId, false);
    }

    /**
     * Resolves a source version chain, optionally propagating lookup failures for atomic mutations.
     * @param labId selected report identifier
     * @param failOnLookupError true when fallback to only the selected version would hide a partial operation
     * @return versions in clinical order
     */
    public String getMatchingLabs(String labId, boolean failOnLookupError) {
        try {
            List<Object[]> source = hl7OrcDao.findFillerAndStatusChageByMessageId(ConversionUtils.fromIntString(labId));
            // Multiple distinct fillers do not establish one unambiguous version accession.
            if (source.size() != 1) return labId;
            String accessionNum = justGetAccessionNumber((String) source.get(0)[0]);
            Date labDate = (Date) source.get(0)[1];

            // No matching lab/accession means no version chain, not a wildcard search.
            if (accessionNum.isBlank() || labDate == null) {
                return labId;
            }

            Set<String> versions = new LinkedHashSet<>();
            for (Object[] o : hl7PidDao.findByFillerOrderNumber("%" + accessionNum + "%")) {
                // LIKE is only a prefilter: substring and wildcard hits are never version identity.
                if (accessionNum.equals(justGetAccessionNumber((String) o[2]))
                        && withinVersionWindow((Date) o[1], labDate)) {
                    versions.add(String.valueOf(o[0]));
                }
            }
            versions.add(labId);
            return String.join(",", versions);
        } catch (Exception e) {
            if (failOnLookupError) throw new IllegalStateException("Lab version lookup failed", e);
            logger.error("exception in PathnetResultsData ({})", e.getClass().getSimpleName());
            return labId;
        }
    }

    private static boolean withinVersionWindow(Date candidate, Date reviewed) {
        if (candidate == null) return false;
        return candidate.before(reviewed)
                ? UtilDateUtilities.getNumMonths(candidate, reviewed) < 4
                : UtilDateUtilities.getNumMonths(reviewed, candidate) < 4;
    }

    public String justGetDocName(String s) {
        String ret = s;
        int i = s.indexOf("^");
        if (i != -1) {
            ret = s.substring(i + 1).replaceAll("\\^", " ");
        }
        return ret;
    }

    public String findPathnetOrderingProvider(String labId) {
        for (Object[] o : hl7OrcDao.findOrcAndPidByMessageId(ConversionUtils.fromIntString(labId))) {
            Hl7Orc orc = (Hl7Orc) o[0];
            return justGetDocName(orc.getOrderingProvider());
        }

        return "";
    }

    public String findPathnetStatus(String labId) {
        for (Object[] o : hl7ObrDao.findMinResultStatusByMessageId(ConversionUtils.fromIntString(labId))) {
            return String.valueOf(o[0]);
        }
        return "";
    }

    public String findPathnetDisipline(String labId) {
        StringBuilder ret = new StringBuilder();
        try {
            boolean first = true;
            for (Object[] o : hl7ObrDao.findByMessageId(ConversionUtils.fromIntString(labId))) {
                Hl7Obr obr = (Hl7Obr) o[1];
                if (!first) {
                    ret.append("/");
                }
                ret.append(obr.getDiagnosticServiceSectId());
                first = false;
            }

        } catch (Exception e) {
            logger.error("exception in MDSResultsData ({})", e.getClass().getSimpleName());
        }
        return ret.toString();
    }

    public int findPathnetAdnormalResults(String labId) {
        return hl7ObxDao.findByMessageIdAndAbnormalFlags(ConversionUtils.fromIntString(labId),
                Arrays.asList("A", "AA", "H", "HH", "L", "LL", "<", ">")).size();
    }
}
