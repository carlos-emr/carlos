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

package io.github.carlos_emr.carlos.lab.ca.on;

import java.io.Serializable;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.function.IntPredicate;

import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Obx;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Orc;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Pid;
import io.github.carlos_emr.carlos.commn.dao.LabTestResultsDao;
import io.github.carlos_emr.carlos.commn.dao.MdsZMNDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.LabPatientPhysicianInfo;
import io.github.carlos_emr.carlos.commn.model.LabTestResults;
import io.github.carlos_emr.carlos.commn.model.MdsMSH;
import io.github.carlos_emr.carlos.commn.model.MdsOBX;
import io.github.carlos_emr.carlos.commn.model.MdsZMN;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/**
 * @author Jay Gallagher
 */
public class CommonLabTestValues {

    private static Logger logger = MiscUtils.getLogger();

    private CommonLabTestValues() {
        // prevent instantiation
    }

    public static String getReferenceRange(String minimum, String maximum) {
        String retval = "";
        if (minimum != null && maximum != null) {
            if (!minimum.equals("") && !maximum.equals("")) {
                if (minimum.equals(maximum)) {
                    retval = minimum;
                } else {
                    retval = minimum + " - " + maximum;
                }
            }
        }
        return retval;
    }

    public record LabTestKey(String name, String code) {}
    public record PendingObservation(String report, String position, String observed) {}

    public static ArrayList<Hashtable<String, Serializable>> findUniqueLabsForPatient(String demographic) {
        return findUniqueLabsForPatient(demographic, null, null);
    }

    /** Collect notices during Row Display's existing pass over the patient's routed source reports. */
    public static ArrayList<Hashtable<String, Serializable>> findUniqueLabsForPatient(String demographic,
            Map<LabTestKey, List<PendingObservation>> pendingNotes, IntPredicate readableReport) {
        CarlosProperties op = CarlosProperties.getInstance();
        String cml = op.getProperty("CML_LABS");
        String mds = op.getProperty("MDS_LABS");
        String pathnet = op.getProperty("PATHNET_LABS");
        String hl7text = op.getProperty("HL7TEXT_LABS");
        ArrayList<Hashtable<String, Serializable>> labs = new ArrayList<Hashtable<String, Serializable>>();
        if (cml != null && cml.trim().equals("yes")) {
            ArrayList<Hashtable<String, Serializable>> cmlLabs = findUniqueLabsForPatientCML(demographic);
            labs.addAll(cmlLabs);
        }
        if (mds != null && mds.trim().equals("yes")) {
            ArrayList<Hashtable<String, Serializable>> mdsLabs = findUniqueLabsForPatientMDS(demographic);
            labs.addAll(mdsLabs);
        }
        if (pathnet != null && pathnet.trim().equals("yes")) {
            ArrayList<Hashtable<String, Serializable>> pathLabs = findUniqueLabsForPatientExcelleris(demographic);
            labs.addAll(pathLabs);
        }
        if (hl7text != null && hl7text.trim().equals("yes")) {
            ArrayList<Hashtable<String, Serializable>> hl7Labs = findUniqueLabsForPatientHL7Text(demographic, pendingNotes, readableReport);
            labs.addAll(hl7Labs);
        }
        return labs;
    }

    //Method returns unique test names for a patient
    //List is used to compile a cummalitive lab profile
    //Hashtable return in list
    //"testName" : Name of test eg. CHOL/HDL RATIO, CHOLESTEROL, CREATININE
    //"labType" : Vendor of lab eg. MDS, CML, BCP(Excelleris)
    //"title" : Heading of lab group eg. CHEMISTRY, HEMATOLOGY
    public static ArrayList<Hashtable<String, Serializable>> findUniqueLabsForPatientCML(String demographic) {
        //Need to check which labs are active
        ArrayList<Hashtable<String, Serializable>> labList = new ArrayList<Hashtable<String, Serializable>>();
        LabTestResultsDao dao = SpringUtils.getBean(LabTestResultsDao.class);

        for (Object[] i : dao.findUniqueTestNames(ConversionUtils.fromIntString(demographic), "CML")) {
            String labType = String.valueOf(i[0]);
            String title = String.valueOf(i[1]);
            String testNam = String.valueOf(i[2]);
            Hashtable<String, Serializable> h = new Hashtable<String, Serializable>();
            h.put("testName", testNam);
            h.put("labType", labType);
            h.put("title", title);
            labList.add(h);
        }

        return labList;
    }

    //Method returns unique test names for a patient
    //List is used to compile a cummalitive lab profile
    //Hashtable return in list
    //"testName" : Name of test eg. CHOL/HDL RATIO, CHOLESTEROL, CREATININE
    //"labType" : Vendor of lab eg. MDS, CML, BCP(Excelleris)
    //"title" : Heading of lab group eg. CHEMISTRY, HEMATOLOGY
    public static ArrayList<Hashtable<String, Serializable>> findUniqueLabsForPatientMDS(String demographic) {
        //Need to check which labs are active
        ArrayList<Hashtable<String, Serializable>> labList = new ArrayList<Hashtable<String, Serializable>>();
        PatientLabRoutingDao dao = SpringUtils.getBean(PatientLabRoutingDao.class);
        for (Object[] i : dao.findUniqueTestNames(ConversionUtils.fromIntString(demographic), "MDS")) {
            String status = String.valueOf(i[2]);
            if (status.equals("D") || status.equals("I") || status.equals("X") || status.equals("W")) continue;

            String testNam = "Unknown";
            String labType = String.valueOf(i[0]);
            String title = ""; //TODO:oscar.Misc.getString(rs,"title");

            String obserIden = String.valueOf(i[1]); //reportname or observationIden
            int first = obserIden.indexOf('^');
            int second = obserIden.indexOf('^', first + 1);
            // if both markers are found
            if (first != -1 && second != -1) {
                testNam = obserIden.substring(first + 1, second);
            }

            Hashtable<String, Serializable> h = new Hashtable<String, Serializable>();
            h.put("testName", testNam);
            h.put("labType", labType);
            h.put("title", title);
            labList.add(h);
        }

        return labList;
    }

    public static ArrayList<Hashtable<String, Serializable>> findUniqueLabsForPatientExcelleris(String demographic) {
        ArrayList<Hashtable<String, Serializable>> labList = new ArrayList<Hashtable<String, Serializable>>();

        PatientLabRoutingDao dao = SpringUtils.getBean(PatientLabRoutingDao.class);
        for (Object[] i : dao.findUniqueTestNamesForPatientExcelleris(ConversionUtils.fromIntString(demographic), "BCP")) {
            String testNam = String.valueOf(i[1]);
            testNam = testNam.substring(1 + testNam.indexOf('^'));
            String labType = String.valueOf(i[0]);
            String title = ""; //TODO:oscar.Misc.getString(rs,"title");

            Hashtable<String, Serializable> h = new Hashtable<String, Serializable>();
            h.put("testName", testNam);
            h.put("labType", labType);
            h.put("title", title);
            labList.add(h);
        }
        return labList;
    }

    public static ArrayList<Hashtable<String, Serializable>> findUniqueLabsForPatientHL7Text(String demographic) {
        return findUniqueLabsForPatientHL7Text(demographic, null, null);
    }

    public static ArrayList<Hashtable<String, Serializable>> findUniqueLabsForPatientHL7Text(String demographic,
            Map<LabTestKey, List<PendingObservation>> pendingNotes, IntPredicate readableReport) {
        Integer patient = ConversionUtils.fromIntString(demographic);
        Set<Integer> visited = new HashSet<>();
        ArrayList<Hashtable<String, Serializable>> labList = new ArrayList<Hashtable<String, Serializable>>();

        PatientLabRoutingDao dao = SpringUtils.getBean(PatientLabRoutingDao.class);
        for (PatientLabRouting p : dao.findByDemographicAndLabType(patient, "HL7")) {
            if (!visited.add(p.getLabNo())) continue;
            FiledPositions filed = null;
            Boolean mayReadPending = null;
            MessageHandler h = Factory.getHandler("" + p.getLabNo());
            for (int i = 0; i < h.getOBRCount(); i++) {
                for (int j = 0; j < h.getOBXCount(i); j++) {

                    String status = h.getOBXResultStatus(i, j);
                    if (status.equals("DNS") || status.equals("P") || status.equals("Pending")) continue;

                    Hashtable<String, Serializable> t = new Hashtable<String, Serializable>();
                    t.put("testName", h.getOBXName(i, j));
                    t.put("labType", "HL7");
                    t.put("title", ""); //TODO... not sure what title should be
                    t.put("identCode", h.getOBXIdentifier(i, j));
                    if (!labList.contains(t)) labList.add(t);
                    if (pendingNotes != null && patient != null && patient > 0
                            && Hl7textResultsData.isFinalPendingResult(h.getOBXResult(i, j), status) && !h.isTestResultBlocked(i, j)) {
                        if (mayReadPending == null) mayReadPending = readableReport.test(p.getLabNo());
                        if (!mayReadPending) continue;
                        String code = h.getOBXIdentifier(i, j);
                        String report = String.valueOf(p.getLabNo());
                        if (filed == null) filed = new FiledPositions(SpringUtils.getBean(MeasurementDao.class), patient, report);
                        String position = i + "-" + j;
                        if (!filed.couldHaveFiled(code, position)) {
                            String observed = h.getTimeStamp(i, j);
                            var note = new PendingObservation(report, position,
                                    observed == null || observed.isBlank() ? h.getServiceDate() : observed);
                            pendingNotes.computeIfAbsent(new LabTestKey(h.getOBXName(i, j), code),
                                    key -> new ArrayList<>()).add(note);
                        }
                    }

                }
            }
        }

        return labList;
    }

    /**
     * Returns hashtables with the following characteristics
     * //first field is lab_no,
     * //second field is result
     * //third field is observation date
     */
    public static ArrayList<Hashtable<String, Serializable>> findValuesByLoinc(String demographicNo, String loincCode) {
        ArrayList<Hashtable<String, Serializable>> labList = new ArrayList<Hashtable<String, Serializable>>();

        MeasurementDao dao = SpringUtils.getBean(MeasurementDao.class);
        for (Object[] i : dao.findMeasurementsByDemographicIdAndLocationCode(ConversionUtils.fromIntString(demographicNo), loincCode)) {
            String dataField = String.valueOf(i[0]);
            String dateObserved = String.valueOf(i[1]);
            String labNo = String.valueOf(i[2]);
            String abnormal = String.valueOf(i[3]);

            Hashtable<String, Serializable> h = new Hashtable<String, Serializable>();
            h.put("lab_no", labNo);
            h.put("result", dataField);
            h.put("date", dateObserved);
            h.put("abn", abnormal);
            h.put("collDateDate", dateObserved);
            putValueType(h, i, 4);
            labList.add(h);
        }

        return labList;
    }

    /**
     * Reads measurement values matching the patient's LOINC/location identifier.
     * Each map contains {@code lab_no}, {@code result}, {@code date}, {@code abn},
     * {@code collDateDate} and {@code units}. Values are strings produced by
     * {@link String#valueOf(Object)}, including the string {@code "null"} for null columns;
     * {@code date} and {@code collDateDate} contain the same observed-date string.
     *
     * @param demographicNo String patient identifier converted to an integer for the DAO
     * @param loincCode String LOINC/location code passed to the measurement DAO
     * @return {@code List<Map<String, Serializable>>} in DAO result order, empty when no values match
     */
    public static List<Map<String, Serializable>> findValuesByLoinc2(String demographicNo, String loincCode) {
        ArrayList<Map<String, Serializable>> labList = new ArrayList<Map<String, Serializable>>();

        MeasurementDao dao = SpringUtils.getBean(MeasurementDao.class);
        for (Object[] i : dao.findMeasurementsWithIdentifiersByDemographicIdAndLocationCode(ConversionUtils.fromIntString(demographicNo), loincCode)) {
            String dataField = String.valueOf(i[0]);
            String dateObserved = String.valueOf(i[1]);
            String labNo = String.valueOf(i[2]);
            String abnormal = String.valueOf(i[3]);
            String units = String.valueOf(i[4]);

            HashMap<String, Serializable> h = new HashMap<String, Serializable>();
            h.put("lab_no", labNo);
            h.put("result", dataField);
            h.put("date", dateObserved);
            h.put("abn", abnormal);
            h.put("collDateDate", dateObserved);
            h.put("units", units);
            putValueType(h, i, 5);
            labList.add(h);
        }

        return labList;
    }

    /**
     * Returns hashtable with the following characteristics
     * //first field is testName,
     * //second field is abn : abnormal or normal, A or N
     * //third field is result
     * //fourth field is unit
     * //fifth field is range
     * //sixth field is date : collection Date
     */
    public static ArrayList<Map<String, Serializable>> findValuesForTest(String labType, Integer demographicNo, String testName) {
        return findValuesForTest(labType, demographicNo, testName, "NULL");
    }

    public static ArrayList<Map<String, Serializable>> findValuesForTest(String labType, Integer demographicNo, String testName, String identCode) {
        return findValuesForTest(labType, demographicNo, testName, identCode, null);
    }

    public static ArrayList<Map<String, Serializable>> findValuesForTest(String labType, Integer demographicNo,
            String testName, String identCode, IntPredicate readableReport) {
        HashMap<String, Serializable> accessionMap = new HashMap<String, Serializable>();
        LinkedHashMap<String, Map<String, Serializable>> labMap = new LinkedHashMap<String, Map<String, Serializable>>();
        ArrayList<Map<String, Serializable>> labList = new ArrayList<Map<String, Serializable>>();
        if (identCode != null) {
            identCode = identCode.replace("_amp_", "&");
        }

        if (labType != null && labType.equals("CML")) {
            // LabTestResultsDao daos = SpringUtils.getBean(LabTestResultsDao.class);
            PatientLabRoutingDao dao = SpringUtils.getBean(PatientLabRoutingDao.class);
            for (Object[] i : dao.findRoutingsAndTests(demographicNo == null ? 0 : demographicNo, labType, testName)) {
                PatientLabRouting p = (PatientLabRouting) i[0];
                LabTestResults ltr = (LabTestResults) i[1];
                LabPatientPhysicianInfo lfp = (LabPatientPhysicianInfo) i[2];

                String testNam = ltr.getTestName();
                String abn = ltr.getAbn();
                String result = ltr.getResult();
                String range = getReferenceRange(ltr.getMinimum(), ltr.getMaximum());
                String units = ltr.getUnits();
                String collDate = lfp.getCollectionDate();
                String lab_no = String.valueOf(p.getLabNo());
                String accessionNum = lfp.getAccessionNum();

                Date dateA = (Date) accessionMap.get(accessionNum);
                Date dateB = collDate == null ? null : UtilDateUtilities.getDateFromString(collDate, "dd-MMM-yy");
                if (dateB == null || dateA == null || dateA.before(dateB)) {
                    int monthsBetween = 0;
                    if (dateA != null && dateB != null) {
                        monthsBetween = UtilDateUtilities.getNumMonths(dateA, dateB);
                    }
                    if (monthsBetween < 4) {
                        if (dateB != null) accessionMap.put(accessionNum, dateB);
                        Map<String, Serializable> h = new HashMap<>();
                        h.put("testName", testNam);
                        h.put("abn", abn);
                        h.put("result", result);
                        h.put("range", range);
                        h.put("units", units);
                        h.put("lab_no", lab_no);
                        h.put("collDate", collDate);
                        h.put("collDateDate", dateB);
                        //labList.add(h);
                        labMap.put(dateB == null ? String.valueOf(accessionNum) + ":undated:" + lab_no : accessionNum, h);
                    }
                }
            }

            labList.addAll(labMap.values());
            // Preserve undated observations as visibly unusable, ahead of dated results.
            // Never fabricate today's date or let an older normal result silently hide them.
            labList.sort(java.util.Comparator.comparing(
                    row -> (Date) row.get("collDateDate"),
                    java.util.Comparator.nullsFirst(java.util.Comparator.reverseOrder())));
            return labList;
        } else if (labType != null && labType.equals("MDS")) {
            PatientLabRoutingDao dao = SpringUtils.getBean(PatientLabRoutingDao.class);
            MdsZMNDao zmDao = SpringUtils.getBean(MdsZMNDao.class);

            for (Object[] i : dao.findMdsRoutings(demographicNo == null ? 0 : demographicNo, testName, "MDS")) {
                MdsOBX x = (MdsOBX) i[0];
                MdsMSH m = (MdsMSH) i[1];
                PatientLabRouting p = (PatientLabRouting) i[2];

                String testNam = parseObservationId(x.getObservationIdentifier());

                String abn = x.getAbnormalFlags(); //abnormalFlags from mdsOBX
                String result = x.getObservationValue(); //mdsOBX observationValue
                String segId = String.valueOf(x.getId());
                String range = "";
                String units = "";
                String collDate = ConversionUtils.toTimestampString(m.getDateTime());
                String messageConID = m.getControlId();
                String accessionNum = messageConID.substring(0, messageConID.lastIndexOf("-"));
                String version = messageConID.substring(messageConID.lastIndexOf("-") + 1);
                String status = x.getObservationResultStatus();

                // Skip the result if it is not supposed to be displayed
                if (status.equals("I") || status.equals("W") || status.equals("X") || status.equals("D")) {
                    continue;
                }

                // Only retieve the latest measurement for each accessionNum
                Hashtable<String, Serializable> ht = (Hashtable<String, Serializable>) accessionMap.get(accessionNum);
                if (ht == null || Integer.parseInt((String) ht.get("mapNum")) < Integer.parseInt(version)) {

                    int monthsBetween = 0;
                    if (ht != null) {
                        Date dateA = UtilDateUtilities.StringToDate((String) ht.get("date"), "yyyyMMdd");
                        Date dateB = UtilDateUtilities.StringToDate(collDate, "yyyyMMdd");
                        if (dateA.before(dateB)) {
                            monthsBetween = UtilDateUtilities.getNumMonths(dateA, dateB);
                        } else {
                            monthsBetween = UtilDateUtilities.getNumMonths(dateB, dateA);
                        }
                    }
                    if (monthsBetween < 4) {
                        ht = new Hashtable<String, Serializable>();
                        ht.put("date", collDate);
                        ht.put("mapNum", version);
                        accessionMap.put(accessionNum, ht);

                        MdsZMN mdsZmn = zmDao.findBySegmentIdAndReportName(ConversionUtils.fromIntString(segId), testNam);

                        if (mdsZmn != null) {
                            range = mdsZmn.getReferenceRange();
                            units = mdsZmn.getUnits();
                        }

                        Hashtable<String, Serializable> h = new Hashtable<String, Serializable>();
                        h.put("testName", testNam);
                        h.put("abn", abn);
                        h.put("result", result);
                        h.put("range", range);
                        h.put("units", units);
                        h.put("lab_no", segId);
                        h.put("collDate", collDate);
                        h.put("collDateDate", UtilDateUtilities.getDateFromString(collDate, "yyyy-MM-dd HH:mm:ss"));
                        labMap.put(accessionNum, h);
                    }
                }
            }
        } else if (labType != null && labType.equals("BCP")) {
            PatientLabRoutingDao dao = SpringUtils
                    .getBean(PatientLabRoutingDao.class);

            for (Object[] i : dao.findHl7InfoForRoutingsAndTests(demographicNo == null ? 0 : demographicNo, "BCP", testName)) {
                // PatientLabRouting p = (PatientLabRouting) i[0];
                // Hl7Msh m = (Hl7Msh) i[1];
                Hl7Pid pi = (Hl7Pid) i[2];
                // Hl7Obr r = (Hl7Obr) i[3];
                Hl7Obx x = (Hl7Obx) i[4];
                Hl7Orc c = (Hl7Orc) i[5];

                String testNam = parseObservationId(x.getObservationIdentifier());

                String abn = x.getAbnormalFlags();
                String result = x.getObservationResults();
                String segId = pi.getSetId();
                String range = x.getReferenceRange();
                String units = x.getUnits();
                String collDate = ConversionUtils.toTimestampString(x.getObservationDateTime());
                String accessionNum = c.getFillerOrderNumber();

                // get just the accession number
                String[] ss = accessionNum.split("-");
                if (ss.length == 3) accessionNum = ss[0];
                else accessionNum = ss[1];

                Date dateA = (Date) accessionMap.get(accessionNum);
                Date dateB = UtilDateUtilities.getDateFromString(collDate, "yyyy-MM-dd HH:mm:ss");
                if (dateA == null || dateA.before(dateB)) {
                    int monthsBetween = 0;
                    if (dateA != null) {
                        monthsBetween = UtilDateUtilities.getNumMonths(dateA, dateB);
                    }
                    if (monthsBetween < 4) {
                        accessionMap.put(accessionNum, dateB);
                        Hashtable<String, Serializable> h = new Hashtable<String, Serializable>();
                        h.put("testName", testNam);
                        h.put("abn", abn);
                        h.put("result", result);
                        h.put("range", range);
                        h.put("units", units);
                        h.put("lab_no", segId);
                        h.put("collDate", collDate);
                        h.put("collDateDate", dateB);
                        labMap.put(accessionNum, h);
                    }
                }
            }
            labList.addAll(labMap.values());

        } else if (labType != null && labType.equals("HL7")) {
            MeasurementDao dao = SpringUtils.getBean(MeasurementDao.class);
            // The history reads each value from its report. A value filed as text is labelled so (#6122),
            // matched by its report and its OBX position: another result with the same code in that report
            // may be a number.
            Set<String> textResults = new HashSet<>();
            for (Object[] position : dao.findTextResultPositions(demographicNo == null ? 0 : demographicNo, identCode)) {
                textResults.add(position[0] + "/" + position[1]);
            }

            for (Object lNo : dao.findLabNumbers(demographicNo == null ? 0 : demographicNo, identCode)) {
                String lab_no = String.valueOf(lNo);
                FiledPositions filed = null;
                if (readableReport != null) {
                    Integer report = io.github.carlos_emr.carlos.lab.service.LabPatientAccess.positiveIdentity(lab_no);
                    if (report == null || !readableReport.test(report)) continue;
                }
                Boolean uniqueCode = null;

                MessageHandler handler = Factory.getHandler(lab_no);
                // One history row for each observation of this identifier in the report, each marked by its
                // own OBR-OBX position: a report can hold 5.7 and then a filed Not detected with the same
                // code, and the graph can then count the text result it leaves out (#6142 review).
                for (int i = 0; i < handler.getOBRCount(); i++) {
                    for (int j = 0; j < handler.getOBXCount(i); j++) {
                        if (!handler.getOBXIdentifier(i, j).equals(identCode)) {
                            continue;
                        }
                        String result = handler.getOBXResult(i, j);

                        // A filed sibling with the same identifier does not make Pending a history row.
                        if (Hl7textResultsData.isFinalPendingResult(result, handler.getOBXResultStatus(i, j))) {
                            if (handler.isTestResultBlocked(i, j)) continue;
                            if (filed == null) filed = new FiledPositions(dao, demographicNo, lab_no);
                            if (!filed.pendingPositions.contains(i + "-" + j)) {
                                // A legacy measurement with no position can confirm this source row only if
                                // both its stored code/value match and the code identifies just one observation.
                                if (!filed.unpositionedPendingCodes.contains(identCode.trim())) continue;
                                if (uniqueCode == null) uniqueCode = hasSingleObservation(handler, identCode);
                                if (!uniqueCode) continue;
                            }
                        }
                        // only add measurements with actual results
                        if (!result.equals("")) {
                            HashMap<String, Serializable> h = new HashMap<String, Serializable>();
                            h.put("testName", testName);
                            h.put("abn", handler.getOBXAbnormalFlag(i, j));
                            h.put("result", result);
                            h.put("range", handler.getOBXReferenceRange(i, j));
                            h.put("units", handler.getOBXUnits(i, j));
                            h.put("lab_no", lab_no);
                            if (textResults.contains(lab_no + "/" + i + "-" + j)) {
                                h.put(VALUE_TYPE, MeasurementsExt.TEXT_VALUE_TYPE);
                            }

                            String collDate = handler.getServiceDate();
                            if (collDate == null || collDate.isEmpty()) {
                                collDate = handler.getTimeStamp(i, j);
                            }
                            h.put("collDate", collDate);
                            labList.add(h);
                        }
                    }
                }
            }


        }
        // sort the lab list
        Collections.sort(labList, new Comparator<Map<String, Serializable>>() {
            @Override
            public int compare(Map o1, Map o2) {
                SimpleDateFormat simpleDateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm");
                Date dateOne = new Date();
                Date dateTwo = new Date();
                try {
                    dateOne = simpleDateFormat.parse((String) o1.get("collDate"));
                    dateTwo = simpleDateFormat.parse((String) o2.get("collDate"));
                } catch (ParseException e) {
                    logger.error("Issue while parsing date for commons test values. Using current date.");
                } finally {
                    return dateOne.before(dateTwo) ? 1 : dateOne.equals(dateTwo) ? 0 : -1;
                }
            }
        });

        return labList;
    }

    /**
     * Key of a value row that holds {@link MeasurementsExt#TEXT_VALUE_TYPE} when the result was filed as
     * text (#6122); absent otherwise. The grid, value history and Row Display label such a value.
     */
    public static final String VALUE_TYPE = "valueType";

    /** Copies a query row's trailing value_type column, when present and set, into a value row. */
    private static void putValueType(Map<String, Serializable> row, Object[] columns, int index) {
        if (columns.length > index && columns[index] != null) {
            row.put(VALUE_TYPE, String.valueOf(columns[index]));
        }
    }

    /** {@code true} when a value row from this class was filed as text (#6122). */
    public static boolean isTextResult(Map<String, ?> row) {
        return row != null && MeasurementsExt.TEXT_VALUE_TYPE.equals(row.get(VALUE_TYPE));
    }

    private static boolean hasSingleObservation(MessageHandler handler, String code) {
        int matches = 0;
        for (int i = 0; i < handler.getOBRCount(); i++) {
            for (int j = 0; j < handler.getOBXCount(i); j++) {
                if (code.equals(handler.getOBXIdentifier(i, j)) && ++matches > 1) return false;
            }
        }
        return matches == 1;
    }

    /** Position is authoritative. Rows predating that field can only be ruled out by their identifier. */
    private static final class FiledPositions {
        private final Set<String> positions = new HashSet<>();
        private final Set<String> pendingPositions = new HashSet<>();
        private final Set<String> unpositionedCodes = new HashSet<>();
        private final Set<String> unpositionedPendingCodes = new HashSet<>();

        FiledPositions(MeasurementDao dao, Integer patient, String report) {
            for (Object[] row : dao.findFiledLabPositions(patient, report)) {
                if (row[0] != null && !row[0].toString().isBlank()) {
                    positions.add(row[0].toString());
                    if (Hl7textResultsData.isPendingResult((String) row[2])) pendingPositions.add(row[0].toString());
                } else {
                    String code = Objects.toString(row[1], "").trim();
                    unpositionedCodes.add(code);
                    if (!code.isEmpty() && Hl7textResultsData.isPendingResult((String) row[2])) {
                        unpositionedPendingCodes.add(code);
                    }
                }
            }
        }

        boolean couldHaveFiled(String code, String position) {
            return positions.contains(position) || unpositionedCodes.contains("")
                    || unpositionedCodes.contains(code.trim());
        }
    }

    private static String parseObservationId(String id) {
        int carrotIndex = id.indexOf('^');
        if (carrotIndex == -1)
            return id;
        return id.substring(carrotIndex + 1);
    }

    /**
     * Returns hashtable with the following characteristics
     * //first field is testName,
     * //second field is abn : abnormal or normal, A or N
     * //third field is result
     * //fourth field is unit
     * //fifth field is range
     * //sixth field is date : collection Date
     */
    public static ArrayList<Hashtable<String, Serializable>> findValuesForDemographic(String demographicNo) {
        ArrayList<Hashtable<String, Serializable>> labList = new ArrayList<Hashtable<String, Serializable>>();

        PatientLabRoutingDao dao = SpringUtils.getBean(PatientLabRoutingDao.class);
        for (Object[] i : dao.findRoutingsAndTests(ConversionUtils.fromIntString(demographicNo), "CML")) {
            PatientLabRouting p = (PatientLabRouting) i[0];
            LabTestResults ltr = (LabTestResults) i[1];
            LabPatientPhysicianInfo lpp = (LabPatientPhysicianInfo) i[2];

            Integer id = ltr.getId();
            String testNam = ensureNonNull(ltr.getTestName());
            String abn = ensureNonNull(ltr.getAbn());
            String result = ensureNonNull(ltr.getResult());
            String min = ltr.getMinimum();
            String max = ltr.getMaximum();
            String range = getReferenceRange(min, max);
            String units = ensureNonNull(ltr.getUnits());
            String location = ensureNonNull(ltr.getLocationId());
            String description = ensureNonNull(ltr.getDescription());
            String accession = ensureNonNull(lpp.getAccessionNum());

            String collDate = parseDate(lpp.getCollectionDate());

            Hashtable<String, Serializable> h = new Hashtable<String, Serializable>();
            h.put("id", id);
            h.put("testName", testNam);
            h.put("abn", abn);
            h.put("result", result);
            h.put("range", range);
            h.put("min", min);
            h.put("max", max);
            h.put("units", units);
            h.put("location", location);
            h.put("description", description);
            h.put("accession", accession);
            h.put("collDate", collDate);
            labList.add(h);
        }

        for (Object[] i : dao.findTests(ConversionUtils.fromIntString(demographicNo), "MDS")) {
            MdsOBX x = (MdsOBX) i[0];
            MdsMSH m = (MdsMSH) i[0];
            PatientLabRouting p = (PatientLabRouting) i[0];


            String obserIden = parseObservationId(x.getObservationIdentifier());
            int first = x.getObservationIdentifier().indexOf('^');
            int second = x.getObservationIdentifier().substring(first + 1).indexOf('^');
            String testNam = x.getObservationIdentifier().substring(first + 1, second + first + 1);

            String abn = x.getAbnormalFlags();
            String result = x.getObservationValue();
            String segId = ConversionUtils.toIntString(x.getId());
            String range = "";
            String units = "";

            String collDate = ConversionUtils.toDateString(m.getDateTime());

            MdsZMNDao zDao = SpringUtils.getBean(MdsZMNDao.class);
            MdsZMN mdsZmn = zDao.findBySegmentIdAndResultMnemonic(ConversionUtils.fromIntString(segId), obserIden);
            if (mdsZmn != null) {
                range = mdsZmn.getReferenceRange();
                units = mdsZmn.getUnits();
            }

            Hashtable<String, Serializable> h = new Hashtable<String, Serializable>();
            h.put("testName", testNam);
            h.put("abn", abn);
            h.put("result", result);
            h.put("range", range);
            h.put("units", units);
            h.put("collDate", collDate);
            labList.add(h);
        }

        return labList;
    }

    private static String parseDate(String date) {
        Date collDateAsDate = ConversionUtils.fromDateString(date, "dd-MMM-yy");
        String collDate = "";
        if (collDateAsDate != null) {
            collDate = ConversionUtils.toDateString(collDateAsDate);
        }
        return collDate;
    }

    private static String ensureNonNull(String str) {
        if (str == null) {
            return "";
        }
        return str;
    }
}
