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

import com.google.common.base.Ascii;
import java.io.Serializable;
import io.github.carlos_emr.carlos.mds.data.MDSSegmentData;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoField;
import java.util.regex.Pattern;
import java.util.*;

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
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.util.ObservationTime;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/**
 * @author Jay Gallagher
 */
public class CommonLabTestValues {

    private static Logger logger = MiscUtils.getLogger();

    // Pin the legacy two-digit year window so a stored observation never changes century on reread.
    private static final DateTimeFormatter CML_DASHED = cmlDateFormat("dd-MMM-");
    private static final DateTimeFormatter CML_SPACED = cmlDateFormat("dd MMM ");
    private static final DateTimeFormatter CML_TIMESTAMP = DateTimeFormatter
            .ofPattern("uuuu-MM-dd HH:mm:ss", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    private static DateTimeFormatter cmlDateFormat(String prefix) {
        return new DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(prefix)
                .appendValueReduced(ChronoField.YEAR, 2, 2, 1950)
                .toFormatter(Locale.ENGLISH).withResolverStyle(ResolverStyle.STRICT);
    }

    /** The CML B record carries a local collection date or time. Never infer a missing date. */
    private static Date parseCmlCollectionDate(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.strip();
        try {
            LocalDateTime collected = switch (value.length()) {
                case 9 -> LocalDate.parse(value, value.charAt(2) == '-' ? CML_DASHED : CML_SPACED).atStartOfDay();
                case 10 -> LocalDate.parse(value, DateTimeFormatter.ISO_LOCAL_DATE).atStartOfDay();
                case 19 -> LocalDateTime.parse(value, CML_TIMESTAMP);
                default -> null;
            };
            if (collected == null || collected.getYear() < 1) {
                return null;
            }
            var zoned = collected.atZone(ZoneId.systemDefault());
            // A local time inside a daylight-saving gap would otherwise be shifted forward.
            return zoned.toLocalDateTime().equals(collected) ? Date.from(zoned.toInstant()) : null;
        } catch (DateTimeParseException _) {
            return null;
        }
    }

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

    public static ArrayList<Hashtable<String, Serializable>> findUniqueLabsForPatient(String demographic) {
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
            ArrayList<Hashtable<String, Serializable>> hl7Labs = findUniqueLabsForPatientHL7Text(demographic);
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

            String testNam = mdsTestName((String) i[1]);
            String labType = String.valueOf(i[0]);
            String title = "";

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
        ArrayList<Hashtable<String, Serializable>> labList = new ArrayList<Hashtable<String, Serializable>>();

        PatientLabRoutingDao dao = SpringUtils.getBean(PatientLabRoutingDao.class);
        for (PatientLabRouting p : dao.findByDemographicAndLabType(ConversionUtils.fromIntString(demographic), "HL7")) {
            MessageHandler h = Factory.getHandler("" + p.getLabNo());
            if (h == null) continue;
            for (int i = 0; i < h.getOBRCount(); i++) {
                for (int j = 0; j < h.getOBXCount(i); j++) {

                    String status = h.getOBXResultStatus(i, j);
                    if (status.equals("DNS") || status.equals("P") || status.equals("Pending")) continue;

                    String name = MessageHandler.displayName(h, i, j, "");
                    if (name.isBlank()) continue;
                    Hashtable<String, Serializable> t = new Hashtable<String, Serializable>();
                    t.put("testName", name);
                    t.put("labType", "HL7");
                    t.put("title", ""); //TODO... not sure what title should be
                    t.put("identCode", h.getOBXIdentifier(i, j));
                    if (!labList.contains(t)) labList.add(t);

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
        return findTestHistory(labType, demographicNo, testName, identCode).values();
    }

    /** Returns the selected readings and any indication that the history is incomplete. */
    public static TestHistory findTestHistory(String labType, Integer demographicNo, String testName, String identCode) {
        if ("HL7".equals(labType)) {
            return hl7History(demographicNo, testName, identCode == null ? null : identCode.replace("_amp_", "&"));
        }
        HashMap<String, Serializable> accessionMap = new HashMap<String, Serializable>();
        LinkedHashMap<String, Map<String, Serializable>> labMap = new LinkedHashMap<String, Map<String, Serializable>>();
        ArrayList<Map<String, Serializable>> labList = new ArrayList<Map<String, Serializable>>();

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
                Date dateB = parseCmlCollectionDate(collDate);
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
            return new TestHistory(labList, false);
        } else if (labType != null && labType.equals("MDS")) {
            labList.addAll(mdsValues(demographicNo, testName));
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
        }
        labList.sort(NEWEST_FIRST);
        return new TestHistory(labList, false);
    }

    private static final Comparator<Map<String, Serializable>> NEWEST_FIRST = Comparator.comparing(
            row -> ObservationTime.parse((String) row.get("collDate")),
            Comparator.nullsLast(Comparator.reverseOrder()));

    /**
     * A reused code can produce a partial history. Keep that warning separate from
     * the readings so it can never be plotted or counted as an observation.
     */
    public record TestHistory(ArrayList<Map<String, Serializable>> values, boolean hasUnmatchedResults) { }

    private static TestHistory hl7History(Integer demographicNo, String testName, String identifier) {
        var values = new ArrayList<Map<String, Serializable>>();
        String requested = Objects.toString(testName, "").trim();
        if (identifier == null || requested.isEmpty()) {
            return new TestHistory(values, true);
        }

        MeasurementDao dao = SpringUtils.getBean(MeasurementDao.class);
        boolean unmatched = false;
        for (Object lab : dao.findLabNumbers(demographicNo == null ? 0 : demographicNo, identifier)) {
            String labNo = String.valueOf(lab);
            MessageHandler handler = Factory.getHandler(labNo);
            if (handler == null) {
                unmatched = true;
                continue;
            }
            for (int i = 0; i < handler.getOBRCount(); i++) {
                for (int j = 0; j < handler.getOBXCount(i); j++) {
                    if (!identifier.equals(handler.getOBXIdentifier(i, j))
                            || !MessageHandler.isCurrentMeasurement(handler, i, j)) continue;

                    String result = handler.getOBXResult(i, j);
                    if (result == null || result.isBlank() || "DNR".equals(result)
                            || "DNS".equals(handler.getOBXResultStatus(i, j))) continue;

                    // Use the viewer's code fallback for code-only rows, never its localized unnamed placeholder.
                    String name = MessageHandler.displayName(handler, i, j, "");
                    if (!matchesTest(requested, name, identifier)) {
                        unmatched |= !identifier.isBlank();
                        continue;
                    }
                    values.add(hl7Reading(handler, i, j, labNo, name, result));
                }
            }
        }
        values.sort(NEWEST_FIRST);
        return new TestHistory(values, unmatched);
    }

    private static boolean matchesTest(String requested, String name, String identifier) {
        if (requested.equals(name)) return true;
        // MEDITECH reports e.g. "NEUTROPHILS #" with and without " - AUTO".
        // Only recognize this suffix on coded tests. Both names are already decoded (K+ is literal).
        return !identifier.isBlank() && !name.isBlank()
                && (isAutoVariant(requested, name) || isAutoVariant(name, requested));
    }

    private static boolean isAutoVariant(String name, String base) {
        return name.startsWith(base) && Ascii.equalsIgnoreCase(name.substring(base.length()), " - Auto");
    }

    private static Map<String, Serializable> hl7Reading(MessageHandler handler, int i, int j,
                                                         String labNo, String name, String result) {
        Map<String, Serializable> row = new HashMap<>();
        row.put("testName", name);
        String flag = handler.getOBXAbnormalFlag(i, j);
        row.put("abn", flag);
        row.put("measurementFlag", MessageHandler.measurementFlag(handler, i, j, flag));
        row.put("result", result);
        row.put("range", handler.getOBXReferenceRange(i, j));
        row.put("units", handler.getOBXUnits(i, j));
        row.put("lab_no", labNo);
        String time = MessageHandler.measurementTime(handler, i, j);
        row.put("collDate", time == null || time.isBlank() ? handler.getServiceDate() : time);
        return row;
    }

    // The first two fields identify the client and accession. Only an explicit
    // third numeric field denotes a revision. A numeric accession is still an ID.
    private static final Pattern MDS_REVISION = Pattern.compile("([^-]+-[^-]+)-([0-9]+)");

    private record MdsRevision(Date firstDate, BigInteger version, Integer segmentId) { }

    private static String mdsTestName(String identifier) {
        // OBX-3 can be either code^name or code^name^coding-system.
        String[] fields = ensureNonNull(identifier).split("\\^", 3);
        return fields.length > 1 && !fields[1].isBlank() ? fields[1] : "Unknown";
    }

    private static Collection<Map<String, Serializable>> mdsValues(Integer demographicNo, String testName) {
        PatientLabRoutingDao dao = SpringUtils.getBean(PatientLabRoutingDao.class);
        MdsZMNDao zmnDao = SpringUtils.getBean(MdsZMNDao.class);
        Map<String, MdsRevision> revisions = new HashMap<>();
        Map<Integer, List<Map<String, Serializable>>> results = new LinkedHashMap<>();
        Map<Integer, Map<String, Object[]>> detailsBySegment = new HashMap<>();

        // The DAO orders by message date. Reused accessions outside the four-month
        // window start a new series without removing the earlier observation.
        for (Object[] row : dao.findMdsRoutings(demographicNo == null ? 0 : demographicNo, testName, "MDS")) {
            MdsMSH message = (MdsMSH) row[0];
            String identifier = (String) row[1];
            String status = (String) row[2];
            if ("I".equals(status) || "W".equals(status) || "X".equals(status) || "D".equals(status)) {
                continue;
            }
            String name = mdsTestName(identifier);
            if (!Ascii.equalsIgnoreCase(name, ensureNonNull(testName))) {
                continue;
            }
            Integer segment = message.getId();
            Date date = message.getDateTime();
            var revision = MDS_REVISION.matcher(ensureNonNull(message.getControlId()));
            if (!results.containsKey(segment) && date != null && revision.matches()) {
                String accession = revision.group(1);
                BigInteger version = new BigInteger(revision.group(2));
                MdsRevision previous = revisions.get(accession);
                Date firstDate = date;
                if (previous != null && UtilDateUtilities.getNumMonths(previous.firstDate(), date) < 4) {
                    if (version.compareTo(previous.version()) <= 0) {
                        continue;
                    }
                    firstDate = previous.firstDate();
                    results.remove(previous.segmentId());
                }
                revisions.put(accession, new MdsRevision(firstDate, version, segment));
            }

            Map<String, Object[]> mnemonics = detailsBySegment.computeIfAbsent(segment, id -> {
                Map<String, Object[]> indexed = new HashMap<>();
                for (Object[] detail : zmnDao.findMnemonicsBySegmentId(id)) {
                    indexed.put((String) detail[0], detail);
                }
                return indexed;
            });
            Object[] details = mnemonics.get(MDSSegmentData.mnemonicOf(identifier));
            Map<String, Serializable> value = new HashMap<>();
            value.put("testName", name);
            value.put("abn", ensureNonNull((String) row[4]));
            value.put("result", ensureNonNull((String) row[3]));
            value.put("range", details == null ? "" : ensureNonNull((String) details[3]));
            value.put("units", details == null ? "" : ensureNonNull((String) details[2]));
            value.put("lab_no", String.valueOf(segment));
            value.put("collDate", ConversionUtils.toTimestampString(date));
            value.put("collDateDate", date);
            results.computeIfAbsent(segment, ignored -> new ArrayList<>()).add(value);
        }
        return results.values().stream().flatMap(List::stream).toList();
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

            String collDate = ConversionUtils.toDateString(parseCmlCollectionDate(lpp.getCollectionDate()));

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

    private static String ensureNonNull(String str) {
        if (str == null) {
            return "";
        }
        return str;
    }
}
