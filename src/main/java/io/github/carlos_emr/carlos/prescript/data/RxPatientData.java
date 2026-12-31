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

package io.github.carlos_emr.carlos.prescript.data;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.builder.ToStringBuilder;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.DiseasesDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Diseases;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public class RxPatientData {
    private static Logger logger = MiscUtils.getLogger();
    // Resolve against the active Spring context for each operation. A cached static bean
    // can outlive its context and send later requests/tests to a stale manager instance.
    private static DemographicManager demographicManager() {
        return SpringUtils.getBean(DemographicManager.class);
    }

    private RxPatientData() {
        // prevent instantiation
    }

    /* Patient Search */

    public static Patient[] PatientSearch(LoggedInInfo loggedInInfo, String surname, String firstName) {

        Patient[] arr = {};
        List<Patient> patients = new ArrayList<Patient>();
        List<Demographic> demographics = demographicManager().searchDemographic(loggedInInfo, surname + "," + firstName);
        for (Demographic demographic : demographics) {
            Patient p = new Patient(demographic);
            patients.add(p);
        }
        return patients.toArray(arr);
    }

    /* Patient Information */

    public static Patient getPatient(LoggedInInfo loggedInInfo, int demographicNo) {
        Demographic demographic = demographicManager().getDemographic(loggedInInfo, demographicNo);
        return new Patient(demographic);
    }

    public static Patient getPatient(LoggedInInfo loggedInInfo, String demographicNo) {
        Demographic demographic = demographicManager().getDemographic(loggedInInfo, demographicNo);
        return new Patient(demographic);
    }

    private static int calcAge(java.util.Date DOB) {
        if (DOB == null) return 0;

        GregorianCalendar now = new GregorianCalendar();
        int curYear = now.get(Calendar.YEAR);
        int curMonth = (now.get(Calendar.MONTH) + 1);
        int curDay = now.get(Calendar.DAY_OF_MONTH);

        Calendar cal = new GregorianCalendar();
        cal.setTime(DOB);
        int iYear = cal.get(Calendar.YEAR);
        int iMonth = (cal.get(Calendar.MONTH) + 1);
        int iDay = cal.get(Calendar.DAY_OF_MONTH);
        int age = 0;

        if (curMonth > iMonth || (curMonth == iMonth && curDay >= iDay)) {
            age = curYear - iYear;
        } else {
            age = curYear - iYear - 1;
        }

        return age;
    }

    /**
     * Select the rows for both prescribing profiles in saved position order.
     * The Current query excludes non-current imports, including suspended courses.
     * Inactive and the grouped views need history, with archived rows reserved for All.
     * Each editor can sort or group its own copy without changing the source list.
     */
    public static List<Drug> getMedicationProfile(LoggedInInfo loggedInInfo, int demographicNo,
                                                  boolean showAll, String status, String term, String location) {
        var manager = SpringUtils.getBean(CaseManagementManager.class);
        boolean inactive = "inactive".equals(status);
        boolean active = "active".equals(status);
        boolean grouped = "true".equals(term) || "acute".equals(term)
                || "internal".equals(location) || "external".equals(location);
        java.util.function.IntFunction<List<Drug>> lookup = chart -> showAll || inactive || grouped
                ? manager.getPrescriptions(loggedInInfo, chart, true)
                : manager.getCurrentPrescriptions(chart);
        var rows = RxMedicationReview.complete(loggedInInfo, demographicNo, lookup.apply(demographicNo), lookup);
        rows.removeIf(drug -> (!showAll && drug.isArchived())
                || (inactive && UniqueMedicationList.isActive(drug))
                || (active && !UniqueMedicationList.isActive(drug))
                || ("true".equals(term) && !drug.isLongTerm())
                || ("acute".equals(term) && drug.isLongTerm())
                || ("internal".equals(location) && hasOutsideProvider(drug))
                || ("external".equals(location) && !hasOutsideProvider(drug)));
        return rows;
    }

    /** Request-local details for the rows returned by getMedicationProfile, including linked charts. */
    public record MedicationDetails(Map<Integer, String> startFormats, Map<Integer, List<DrugReason>> reasons) {
        public List<DrugReason> reasonsFor(Integer drugId) {
            return reasons.getOrDefault(drugId, List.of());
        }
    }

    /** Load only the visible rows, without changing the profile's saved order. */
    public static MedicationDetails getMedicationDetails(List<Drug> profile) {
        List<Integer> ids = profile.stream().map(Drug::getId).filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return new MedicationDetails(Collections.emptyMap(), Collections.emptyMap());
        }
        return new MedicationDetails(
                SpringUtils.getBean(PartialDateDao.class).findFormatsByTableFieldAndIds(
                        PartialDate.DRUGS, PartialDate.DRUGS_STARTDATE, ids),
                SpringUtils.getBean(DrugReasonDao.class).findActiveReasonsByDrugIds(ids));
    }

    /** Each linked chart has its own order. A swap needs two distinct positions in the open chart. */
    public static boolean canSwapPositions(int demographicNo, Drug current, Drug neighbor) {
        Integer owner = demographicNo;
        return current != null && neighbor != null
                && owner.equals(current.getDemographicId()) && owner.equals(neighbor.getDemographicId())
                && current.getPosition() != null && neighbor.getPosition() != null
                && !current.getPosition().equals(neighbor.getPosition());
    }

    /** Imported prescribers can have just a name or just an identifier. */
    public static boolean hasOutsideProvider(Drug drug) {
        return StringUtils.isNotBlank(drug.getOutsideProviderName())
                || StringUtils.isNotBlank(drug.getOutsideProviderOhip());
    }

    public static class Patient {
        private Demographic demographic = null;
        private final AllergyDao allergyDao = SpringUtils.getBean(AllergyDao.class);
        private PartialDateDao partialDateDao = (PartialDateDao) SpringUtils.getBean(PartialDateDao.class);

        public Patient(Demographic demographic) {
            this.demographic = demographic;

            if (demographic == null) MiscUtils.getLogger().warn("Demographic is not set!");
        }

        public Demographic getDemographic() {
            return this.demographic;
        }

        public int getDemographicNo() {
            if (demographic != null) {
                return demographic.getDemographicNo();
            } else {
                MiscUtils.getLogger().warn("DemographicNo is not set!");
                return -1;
            }
        }

        public String getSurname() {
            if (demographic != null) return demographic.getLastName();
            else return "";
        }

        public String getFirstName() {
            if (demographic != null) return demographic.getFirstName();
            else return "";
        }

        public String getSex() {
            if (demographic != null) return demographic.getSex();
            else return "";
        }

        public String getHin() {
            if (demographic != null) return demographic.getHin();
            else return "";
        }

        public java.util.Date getDOB() {
            Date dob = null;
            if (demographic != null && demographic.getBirthDay() != null) dob = demographic.getBirthDay().getTime();

            return dob;
        }

        public int getAge() {
            return calcAge(this.getDOB());
        }

        public String getAddress() {
            if (demographic != null) return demographic.getAddress();
            else return "";
        }

        public String getCity() {
            if (demographic != null) return demographic.getCity();
            else return "";
        }

        public String getProvince() {
            if (demographic != null) return demographic.getProvince();
            else return "";
        }

        public String getPostal() {
            if (demographic != null) return demographic.getPostal();
            else return "";
        }

        public String getPhone() {
            if (demographic != null) return demographic.getPhone();
            else return "";
        }

        public String getChartNo() {
            if (demographic != null) return demographic.getChartNo();
            else return "";
        }

        /**
         * Finds an allergy only when it belongs to this patient.
         *
         * @param id allergy identifier
         * @return the allergy when found and owned by this patient; {@code null} when the
         *         allergy does not exist or belongs to a different patient
         */
        public Allergy getAllergy(int id) {
            Allergy allergy = allergyDao.find(id);
            if (allergy == null) {
                return null;
            }
            if (allergy.getDemographicNo() != getDemographicNo()) {
                MiscUtils.getLogger().warn("Blocked cross-patient allergy access: demographicNo={} sessionDemographicNo={}",
                        allergy.getDemographicNo(), getDemographicNo());
                return null;
            }
            PartialDate pd = partialDateDao.getPartialDate(PartialDate.ALLERGIES, allergy.getId(), PartialDate.ALLERGIES_STARTDATE);
            if (pd != null) allergy.setStartDateFormat(pd.getFormat());

            return allergy;
        }

        public Allergy[] getAllergies(LoggedInInfo loggedInInfo) {
            Integer demographicNo = getDemographicNo();
            List<Allergy> allergies = allergyDao.findAllergies(demographicNo);

            return (allergies.toArray(new Allergy[0]));
        }

        public Allergy[] getActiveAllergies() {
            List<Allergy> allergies = allergyDao.findActiveAllergies(getDemographicNo());
            return allergies.toArray(new Allergy[allergies.size()]);
        }

        public void addAllergy(java.util.Date entryDate, Allergy allergy) {
            // One transaction: the two DAOs commit separately otherwise, and a failure of the
            // partial-date write would leave a committed allergy row that an idempotent retry
            // (#3488) would then insert a second time.
            new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class))
                    .executeWithoutResult(status -> persistAllergy(entryDate, allergy));
        }

        /** Writes the allergy and its partial date; callers supply the transaction. */
        private void persistAllergy(java.util.Date entryDate, Allergy allergy) {
            allergy.setEntryDate(entryDate);
            allergyDao.persist(allergy);
            partialDateDao.setPartialDate(PartialDate.ALLERGIES, allergy.getId(), PartialDate.ALLERGIES_STARTDATE, allergy.getStartDateFormat());
        }

        /**
         * Records {@code replacement} as the amendment of this patient's allergy {@code originalId}:
         * the original is archived and the replacement added in one transaction, and only while the
         * original is still active. A form opened before someone else amended or inactivated the
         * same allergy therefore cannot add a second active version of it (issue #4410); the caller
         * is told so instead, and nothing is written.
         *
         * @param entryDate the replacement's entry date
         * @param replacement the new version of the allergy, not yet persisted
         * @param originalId the allergy being amended
         * @return true when the original was archived and the replacement added; false, with
         *         nothing written, when the original is no longer an active allergy of this patient
         */
        public boolean amendActiveAllergy(java.util.Date entryDate, Allergy replacement, int originalId) {
            Boolean amended = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class))
                    .execute(status -> {
                        // Archive first: the conditional UPDATE is the arbiter between two
                        // concurrent amendments, and losing it must leave no replacement behind.
                        if (allergyDao.archiveIfActive(originalId, getDemographicNo()) != 1) {
                            return Boolean.FALSE;
                        }
                        persistAllergy(entryDate, replacement);
                        return Boolean.TRUE;
                    });
            return Boolean.TRUE.equals(amended);
        }

        private boolean setAllergyArchive(int allergyId, boolean archive) {
            Allergy allergy = allergyDao.find(allergyId);
            if (allergy == null) {
                return false;
            }
            if (allergy.getDemographicNo() != getDemographicNo()) {
                MiscUtils.getLogger().warn("Blocked cross-patient allergy archive: demographicNo={} sessionDemographicNo={}",
                        allergy.getDemographicNo(), getDemographicNo());
                return false;
            }
            allergy.setArchived(archive);
            allergyDao.merge(allergy);
            return true;
        }

        public boolean deleteAllergy(int allergyId) {
            return (setAllergyArchive(allergyId, true));
        }

        public boolean activateAllergy(int allergyId) {
            return (setAllergyArchive(allergyId, false));
        }

        public Diseases[] getDiseases() {
            DiseasesDao diseasesDao = SpringUtils.getBean(DiseasesDao.class);
            List<Diseases> diseases = diseasesDao.findByDemographicNo(getDemographicNo());
            return diseases.toArray(new Diseases[diseases.size()]);
        }

        public Diseases addDisease(String ICD9, java.util.Date entryDate) {
            DiseasesDao diseasesDao = SpringUtils.getBean(DiseasesDao.class);
            Diseases disease = new Diseases();
            disease.setDemographicNo(getDemographicNo());
            disease.setIcd9Entry(ICD9);
            disease.setEntryDate(entryDate);
            diseasesDao.persist(disease);
            return disease;
        }

        public RxPrescriptionData.Prescription[] getPrescribedDrugsUnique() {
            return new RxPrescriptionData().getUniquePrescriptionsByPatient(this.getDemographicNo());
        }

        public RxPrescriptionData.Prescription[] getPrescribedDrugs() {
            return new RxPrescriptionData().getPrescriptionsByPatient(this.getDemographicNo());
        }

        public RxPrescriptionData.Prescription[] getPrescribedDrugScripts() {
            return new RxPrescriptionData().getPrescriptionScriptsByPatient(this.getDemographicNo());
        }

        public RxPrescriptionData.Prescription[] getPrescribedDrugScripts(LoggedInInfo caller) {
            return new RxPrescriptionData().getPrescriptionScriptsByPatient(caller, getDemographicNo());
        }

        @Override
        public String toString() {
            return new ToStringBuilder(this)
                    .append("demographic", demographic)
                    .append("partialDateDao", partialDateDao)
                    .toString();
        }
    }

    @Override
    public String toString() {
        return new ToStringBuilder(this)
                .toString();
    }
}
