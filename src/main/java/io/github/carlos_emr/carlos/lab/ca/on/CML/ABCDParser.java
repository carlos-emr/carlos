/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.lab.ca.on.CML;

import io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao;

import java.io.BufferedReader;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.LabPatientPhysicianInfoDao;
import io.github.carlos_emr.carlos.commn.dao.LabReportInformationDao;
import io.github.carlos_emr.carlos.commn.dao.LabTestResultsDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.LabPatientPhysicianInfo;
import io.github.carlos_emr.carlos.commn.model.LabReportInformation;
import io.github.carlos_emr.carlos.commn.model.LabTestResults;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.demographic.data.DemographicMerged;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.lab.ca.all.upload.ProviderLabRouting;

/**
 * @author root
 */
public class ABCDParser {
    Logger logger = MiscUtils.getLogger();

    Atype reportFile = null;
    ArrayList<Atype> atypes = new ArrayList<Atype>();

    private final PatientLabRoutingDao patientLabRoutingDao;
    private final LabReportInformationDao labReportInformationDao;
    private final LabPatientPhysicianInfoDao labPatientPhysicianInfoDao;
    private final LabTestResultsDao labTestResultsDao;
    private final LabRoutingLookupDao labRoutingLookupDao;
    private final ProviderLabRouting providerLabRouting;

    /**
     * Creates a new instance of ABCDParser backed by the supplied DAOs and router.
     *
     * @param patientLabRoutingDao PatientLabRoutingDao patient routing DAO
     * @param labReportInformationDao LabReportInformationDao report header DAO
     * @param labPatientPhysicianInfoDao LabPatientPhysicianInfoDao patient/physician info DAO
     * @param labTestResultsDao LabTestResultsDao test results DAO
     * @param labRoutingLookupDao LabRoutingLookupDao patient and provider lookup DAO
     * @param providerLabRouting ProviderLabRouting provider routing helper
     */
    public ABCDParser(PatientLabRoutingDao patientLabRoutingDao,
                      LabReportInformationDao labReportInformationDao,
                      LabPatientPhysicianInfoDao labPatientPhysicianInfoDao,
                      LabTestResultsDao labTestResultsDao,
                      LabRoutingLookupDao labRoutingLookupDao,
                      ProviderLabRouting providerLabRouting) {
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.labReportInformationDao = labReportInformationDao;
        this.labPatientPhysicianInfoDao = labPatientPhysicianInfoDao;
        this.labTestResultsDao = labTestResultsDao;
        this.labRoutingLookupDao = labRoutingLookupDao;
        this.providerLabRouting = providerLabRouting;
    }

    public void save() throws SQLException {
        logger.info("Starting save");
        HashMap<String, String> htable = getProviderHash();
        for (int i = 0; i < atypes.size(); i++) {// for each report
            Atype report = atypes.get(i);
            logger.info("Saving Report for " + report.locationId + " printed on " + report.printDate + " " + report.printTime + " # B " + report.totalBType + " #C " + report.totalCType + " #D " + report.totalDType);
            String id = report.save(report.locationId, report.printDate, report.printTime, report.totalBType, report.totalCType, report.totalDType); //save AType to Database and return ID
            logger.info("Report save to the database ID =" + id);
            if (null != id) {
                for (int j = 0; j < report.btypes.size(); j++) {
                    Btype patient = report.btypes.get(j);
                    String patientId = patient.save(id);

                    addToProviderLabTable(patient.docNum, htable, patientId);
                    patientRouteReport(patientId, patient.pLastName, patient.pFirstName, patient.pSex, patient.pDOB, patient.pHealthNum);

                    for (int k = 0; k < patient.cdtypes.size(); k++) {
                        Object labResult = patient.cdtypes.get(k);
                        //la
                        //Ctype labResult = (Ctype) patient.ctypes.get(k);
                        if (labResult instanceof Ctype) {
                            ((Ctype) labResult).save(patientId);
                        } else if (labResult instanceof Dtype) {
                            ((Dtype) labResult).save(patientId);
                        }
                    }
                }
            }
            //report.btypes;
        }
    }

    /** Routes this report using an exact provider identifier before the legacy check-digit fallback. */
    private void addToProviderLabTable(String docNum, HashMap<String, String> htable, String labId) throws SQLException {

        String providerNo = resolveProvider(docNum, htable);

        providerLabRouting.route(labId, providerNo, "CML");
    }

    /** Preserve exact short identifiers; strip a check digit only from longer identifiers. */
    static String resolveProvider(String doctorNumber, HashMap<String, String> providers) {
        String provider = doctorNumber == null ? null : providers.get(doctorNumber);
        if ((provider == null || "null".equals(provider)) && doctorNumber != null && doctorNumber.length() > 1) {
            provider = providers.get(doctorNumber.substring(0, doctorNumber.length() - 1));
        }
        return provider == null || "null".equals(provider) ? "0" : provider;
    }

    /////


    /**
     * Routes a CML report only to an unambiguous patient head; a missing HIN always stays unmatched.
     * @param labId legacy CML report identity
     * @param lastName supplied patient surname
     * @param firstName supplied patient given name
     * @param sex supplied patient sex
     * @param dob supplied patient birth date
     * @param hin supplied health identifier, which may be missing or UNKNOWN
     */
    public void patientRouteReport(String labId, String lastName, String firstName, String sex, String dob, String hin) {

        String demo = "0";
        //19481015
        String dobYear = "%";
        String dobMonth = "%";
        String dobDay = "%";
        String hinMod = hin == null ? "" : hin;

        if (hinMod.length() == 12) {
            hinMod = hinMod.substring(0, 10);
        }

        if (dob != null && dob.length() == 8) {
            dobYear = dob.substring(0, 4);
            dobMonth = dob.substring(4, 6);
            dobDay = dob.substring(6, 8);
        }

        int[] countHolder = new int[] { 0 };
        java.util.List<LabRoutingLookupDao.Patient> matches = LabRoutingLookupDao.isMissingCmlHin(hinMod)
                ? java.util.List.of() : labRoutingLookupDao
                .findCmlPatients(hinMod, dobYear, dobMonth, dobDay, sex, lastName, firstName,
                        CarlosProperties.getInstance().getBooleanProperty("LAB_NOMATCH_NAMES", "yes"));
        demo = executePatientLookup(matches, countHolder);
        int count = countHolder[0];


        if (count != 1) {
            demo = "0";
            logger.info("Could not find patient for lab: " + labId + "# of possible matches :" + count);
        }

        PatientLabRouting p = new PatientLabRouting();
        p.setDemographicNo(Integer.parseInt(demo));
        p.setLabNo(Integer.parseInt(labId));
        p.setLabType("CML");
        patientLabRoutingDao.persist(p);

    }
    /////

    /** Resolve distinct patient heads; ambiguous or cyclic matches stay unmatched. */
    private static String executePatientLookup(java.util.List<LabRoutingLookupDao.Patient> matches, int[] countHolder) {
        String demo = "0";
        if (matches.isEmpty()) return demo;
        DemographicMerged mergeChain = new DemographicMerged();
        Set<Integer> matchedHeads = new HashSet<>();
        boolean unresolvedChain = false;
        for (LabRoutingLookupDao.Patient match : matches) {
            Integer head = mergeChain.findHead(match.demographicNo());
            if (head == null) unresolvedChain = true;
            else if (matchedHeads.add(head)) {
                countHolder[0]++;
                demo = head.toString();
            }
        }
        if (unresolvedChain) { countHolder[0] = 0; demo = "0"; }
        return demo;
    }

    private HashMap<String, String> getProviderHash() {
        HashMap<String, String> providers = new HashMap<>();
        for (LabRoutingLookupDao.ProviderIdentifier provider : labRoutingLookupDao
                .findCmlProviderIdentifiers()) {
            if (!provider.ohipNo().equals("null") && !provider.providerNo().equals("null")) {
                providers.put(provider.ohipNo(), provider.providerNo());
            }
        }
        return providers;
    }

    public void parse(BufferedReader in) throws Exception {
        logger.info("Begin parsing");
        String str;
        while ((str = in.readLine()) != null) {
            process(str);
        }
        if (atypes.isEmpty() || atypes.stream().allMatch(report -> report.btypes.isEmpty())) {
            throw new IllegalArgumentException("CML upload contains no patient reports");
        }
    }


    public ArrayList<String> d(String s) {
        ArrayList<String> arr = new ArrayList<String>();
        while (s.indexOf('^') != -1) {
            int ind = s.indexOf('^');
            arr.add(s.substring(0, ind));
            s = s.substring(ind + 1);

        }
        return arr;
    }

    void process(String str) {
        if (str != null && !str.trim().equals("")) {

            ArrayList<String> a = d(str);

            String lineType = a.get(0);

            if (lineType.equals("A")) {
                logger.info("Processing new report");
                reportFile = new Atype();
                reportFile.populate(a);
                atypes.add(reportFile);
            }

            if (reportFile != null) {
                reportFile.read(lineType, a);
            }//ELSE need to throw an exception shouldn't happen
        }
    }

    ////
    class Atype {// line: Report information
        Btype labreport = null;
        public ArrayList<Btype> btypes = new ArrayList<Btype>();

        public void read(String lineType, ArrayList<String> list) {
            if (lineType.equals("B")) {
                labreport = new Btype();
                labreport.populate(list);
                btypes.add(labreport);
            } else if (lineType.equals("A")) {
                return;
            }
            labreport.process(lineType, list);

        }

        public String save(String locationId, String printDate, String printTime, String totalB, String totalC, String totalD) {
            LabReportInformation l = new LabReportInformation();
            l.setLocationId(locationId);
            l.setPrintDate(printDate);
            l.setPrintTime(printTime);
            l.setTotalBType(totalB);
            l.setTotalCType(totalC);
            l.setTotalDType(totalD);
            labReportInformationDao.persist(l);

            return String.valueOf(l.getId());
        }

        public Atype() {

        }

        void populate(ArrayList<String> lst) {
            if (lst.size() == 7) { // must equal 7
                this.locationId = lst.get(1);
                this.printDate = lst.get(2);
                this.printTime = lst.get(3);
                this.totalBType = lst.get(4);
                this.totalCType = lst.get(5);
                this.totalDType = lst.get(6);
            }
        }

        String locationId = null; //  2. (e.g. 70 = CML Mississauga)
        String printDate = null; //  3. YYYYMMDD
        String printTime = null; //  4. HH:MM
        String totalBType = null; //  5. number of B-type lines (= # of reports)
        String totalCType = null; //  6. number of C-type lines
        String totalDType = null; //  7. number of D-type lines
    }

    class Btype { //line: Patient and Physician information
        /** Populates exactly one complete 22-field patient/physician record; malformed records fail before routing. */
        void populate(ArrayList<String> lst) {
            if (lst.size() != 22) {
                throw new IllegalArgumentException("CML B record must contain exactly 22 fields");
            }
            this.accessionNum = lst.get(1);
            this.physicianAccountNum = lst.get(2);
            this.serviceDate = lst.get(3);
            this.pFirstName = lst.get(4);
            this.pLastName = lst.get(5);
            this.pSex = lst.get(6);
            this.pHealthNum = lst.get(7);
            this.pDOB = lst.get(8);
            this.status = lst.get(9);
            this.docNum = lst.get(10);
            this.docName = lst.get(11);
            this.docAddr1 = lst.get(12);
            this.docAddr2 = lst.get(13);
            this.docAddr3 = lst.get(14);
            this.docPostal = lst.get(15);
            this.docRoute = lst.get(16);
            this.comment1 = lst.get(17);
            this.comment2 = lst.get(18);
            this.pPhone = lst.get(19);
            this.docPhone = lst.get(20);
            this.collectionDate = lst.get(21);
            MiscUtils.getLogger().debug("B " + pFirstName + " " + pLastName + " " + pHealthNum + " " + docRoute + docNum);
        }

        public String save(String id) {

            LabPatientPhysicianInfo l = new LabPatientPhysicianInfo();
            l.setLabReportInfoId(Integer.parseInt(id));
            l.setAccessionNum(this.accessionNum);
            l.setPhysicianAccountNum(this.physicianAccountNum);
            l.setServiceDate(this.serviceDate);
            l.setPatientFirstName(this.pFirstName);
            l.setPatientLastName(this.pLastName);
            l.setPatientSex(this.pSex);
            l.setPatientHin(this.pHealthNum);
            l.setPatientDob(this.pDOB);
            l.setLabStatus(this.status);
            l.setDocNum(this.docNum);
            l.setDocName(this.docName);
            l.setDocAddress1(this.docAddr1);
            l.setDocAddress2(this.docAddr2);
            l.setDocAddress3(this.docAddr3);
            l.setDocPostal(this.docPostal);
            l.setDocRoute(this.docRoute);
            l.setComment1(this.comment1);
            l.setComment2(this.comment2);
            l.setPatientPhone(this.pPhone);
            l.setDocPhone(this.docPhone);
            l.setCollectionDate(this.collectionDate);

            labPatientPhysicianInfoDao.persist(l);

            return String.valueOf(l.getId());

        }


        public void process(String lineType, ArrayList<String> list) {
            if (lineType.equals("C")) {
                Ctype c = new Ctype();
                c.populate(list);
                ctypes.add(c);
                cdtypes.add(c);
            } else if (lineType.equals("D")) {
                Dtype d = new Dtype();
                d.populate(list);
                dtypes.add(d);
                cdtypes.add(d);
            }
        }

        ArrayList<Ctype> ctypes = new ArrayList<Ctype>();
        ArrayList<Dtype> dtypes = new ArrayList<Dtype>();
        ArrayList<ParentType> cdtypes = new ArrayList<ParentType>();
        String accessionNum = null;        //  2. CML Accession number (minus first char)
        String physicianAccountNum = null; //  3. Physician Account number
        String serviceDate = null;         //  4. YYYYMMDD
        String pFirstName = null;          //  5. Patient: First name
        String pLastName = null;           //  6. Patient: Last name
        String pSex = null;                //  7. Sex F or M
        String pHealthNum = null;          //  8. Patient: Health number
        String pDOB = null;                //  9. Patient: Birth date
        String status = null;              // 10. Final or Partial F or P
        String docNum = null;              // 11. Physician: Number
        String docName = null;             // 12. Physician: Name
        String docAddr1 = null;            // 13. Physician: Address line 1
        String docAddr2 = null;            // 14. Physician: Address line 2
        String docAddr3 = null;            // 15. Physician: Address line 3
        String docPostal = null;           // 16. Physician: Postal code
        String docRoute = null;            // 17. Physician: Route number
        String comment1 = null;            // 18. Comment 1
        String comment2 = null;            // 19. Comment 2
        String pPhone = null;              // 20. Patient: Phone number
        String docPhone = null;            // 21. Physician: Phone number
        String collectionDate = null;      // 22. Collection date "DD MMM YY"
    }

    class Ctype implements ParentType { //line: Test results

        void populate(ArrayList<String> lst) {
            if (lst.size() == 12) { // must equal 12
                this.title = lst.get(1);
                this.notUsed1 = lst.get(2);
                this.notUsed2 = lst.get(3);
                this.testName = lst.get(4);
                this.abn = lst.get(5);
                this.minimum = lst.get(6);
                this.maximum = lst.get(7);
                this.units = lst.get(8);
                this.result = lst.get(9);
                this.locationId = lst.get(10);
                this.last = lst.get(11);
                MiscUtils.getLogger().debug("C " + title + " " + testName + " " + abn + " " + result + " (" + minimum + "-" + maximum + ")");
            }
        }

        public String save(String id) {
            LabTestResults l = new LabTestResults();
            l.setLabPatientPhysicianInfoId(Integer.parseInt(id));
            l.setTitle(this.title);
            l.setNotUsed1(this.notUsed1);
            l.setNotUsed2(this.notUsed2);
            l.setTestName(this.testName);
            l.setAbn(this.abn);
            l.setMinimum(this.minimum);
            l.setMaximum(this.maximum);
            l.setUnits(this.units);
            l.setResult(this.result);
            l.setLocationId(this.locationId);
            l.setLast(this.last);
            l.setLineType("C");
            labTestResultsDao.persist(l);

            return String.valueOf(l.getId());
        }


        String title = null;       //  2. Title
        String notUsed1 = null;    //  3. Not used ?
        String notUsed2 = null;    //  4. Not used ?
        String testName = null;    //  5. Test name
        String abn = null;     //  6. Normal/Abnormal N or A
        String minimum = null;     //  7. Minimum
        String maximum = null;     //  8. Maximum
        String units = null;       //  9. Units
        String result = null;      // 10. Result
        String locationId = null;  // 11. Location Id (Test performed at )
        String last = null;        // 12. Last Y or N
    }

    class Dtype implements ParentType { //line: Comments/Titles

        void populate(ArrayList<String> lst) {
            if (lst.size() == 6) { // must equal 6
                this.title = lst.get(1);
                this.notUsed1 = lst.get(2);
                this.description = lst.get(3);
                this.locationId = lst.get(4);
                this.last = lst.get(5);
                MiscUtils.getLogger().debug("D " + title + " " + description);
            } else {
                MiscUtils.getLogger().debug("DTYPE INVALID");
            }
        }


        public String save(String id) {
            LabTestResults l = new LabTestResults();
            l.setLabPatientPhysicianInfoId(Integer.parseInt(id));
            l.setTitle(this.title);
            l.setNotUsed1(this.notUsed1);
            l.setDescription(this.description);
            l.setLocationId(this.locationId);
            l.setLast(this.last);
            l.setLineType("D");

            labTestResultsDao.persist(l);

            return l.getId().toString();

        }

        String title = null;       // 2. Title
        String notUsed1 = null;    // 3. not used ?
        String description = null; // 4. Description/Comment
        String locationId = null;  // 5. Location Id
        String last = null;        // 6. Last Y or N
    }
    ////

}

interface ParentType {
    //for type safety
}
