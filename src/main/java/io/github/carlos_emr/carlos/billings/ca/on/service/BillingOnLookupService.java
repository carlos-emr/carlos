/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Properties;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingProviderDto;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingGroupNumber;
import io.github.carlos_emr.carlos.billings.ca.on.dto.ProviderDropdownEntry;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONFilenameDao;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONFilename;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.commn.model.ClinicLocation;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderSite;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.SxmlMisc;

/**
 * Lookup-and-mutation service used by ON billing controllers and assemblers.
 * Mostly read-side helpers (provider lists, provider OHIP/name maps,
 * appointment-status lookup, current billing-demographic-id resolution) plus one mutation
 * ({@link #updateApptStatus}). Sits in {@code service/} because the
 * mutation makes it side-effect-bearing per the package-info contract;
 * the reads stay co-located so the entire surface is one file.
 *
 * @since 2026-04-26
 */
@org.springframework.stereotype.Service
@org.springframework.transaction.annotation.Transactional(readOnly = true)
public class BillingOnLookupService {

    private static final String SPECIALTY_CODE_TAG = "xml_p_specialty_code";
    private static final Logger _logger = MiscUtils.getLogger();

    private final OscarAppointmentDao appointmentDao;
    private final ProfessionalSpecialistDao professionalSpecialistDao;
    private final ClinicLocationDao clinicLocationDao;
    private final ProviderDao providerDao;
    private final BillingPaymentTypeDao billingPaymentTypeDao;
    private final DemographicManager demographicManager;
    private final BillingONFilenameDao billingONFilenameDao;
    private final ProviderSiteDao providerSiteDao;
    private final AppointmentArchiveDao appointmentArchiveDao;

    /** Test-friendly constructor — package-private, takes DAO mocks directly. */
    BillingOnLookupService(OscarAppointmentDao appointmentDao, ProfessionalSpecialistDao professionalSpecialistDao, ClinicLocationDao clinicLocationDao, ProviderDao providerDao, BillingPaymentTypeDao billingPaymentTypeDao, DemographicManager demographicManager, BillingONFilenameDao billingONFilenameDao, ProviderSiteDao providerSiteDao, AppointmentArchiveDao appointmentArchiveDao) {
        this.appointmentDao = appointmentDao;
        this.professionalSpecialistDao = professionalSpecialistDao;
        this.clinicLocationDao = clinicLocationDao;
        this.providerDao = providerDao;
        this.billingPaymentTypeDao = billingPaymentTypeDao;
        this.demographicManager = demographicManager;
        this.billingONFilenameDao = billingONFilenameDao;
        this.providerSiteDao = providerSiteDao;
        this.appointmentArchiveDao = appointmentArchiveDao;
    }

    /**

     * Returns cur team provider str.

     *

     * @param provider_no String

     * @return List<String>

     */

    public List<ProviderDropdownEntry> getCurTeamProviderStr(String provider_no) {
        List<ProviderDropdownEntry> retval = new ArrayList<>();
        List<Provider> ps = providerDao.getCurrentTeamProviders(provider_no);
        for (Provider p : ps) {
            retval.add(new ProviderDropdownEntry(
                    p.getProviderNo(),
                    p.getLastName(),
                    p.getFirstName(),
                    p.getOhipNo(),
                    billingGroupNo(p),
                    getXMLStringWithDefault(p.getComments(), SPECIALTY_CODE_TAG, "00")));
        }
        return retval;
    }

    /**

     * Returns cur site provider str.

     *

     * @param provider_no String

     * @return List<String>

     */

    public List<ProviderDropdownEntry> getCurSiteProviderStr(String provider_no) {
        List<ProviderDropdownEntry> retval = new ArrayList<>();

        List<ProviderSite> sites = providerSiteDao.findByProviderNo(provider_no);
        List<Integer> siteIds = new ArrayList<Integer>();
        for (ProviderSite site : sites) {
            siteIds.add(site.getId().getSiteId());
        }

        try {
            for (Provider p : providerSiteDao.findActiveProvidersWithSites(provider_no)) {
                retval.add(new ProviderDropdownEntry(
                        p.getProviderNo(),
                        p.getLastName(),
                        p.getFirstName(),
                        p.getOhipNo(),
                        billingGroupNo(p),
                        getXMLStringWithDefault(p.getComments(), SPECIALTY_CODE_TAG, "00")));
            }
        } catch (RuntimeException e) {
            // Rethrow: a blank dropdown blocks the selection, and from a
            // truncated one the user picks out of the wrong subset. Both are
            // worse than the error page.
            _logger.error("Failed to load provider dropdown list (returning {} entries before failure); rethrowing",
                    retval.size(), e);
            throw e;
        }

        return retval;
    }

    /**

     * Returns cur provider str.

     * @return List<String>

     */

    public List<ProviderDropdownEntry> getCurProviderStr() {
        List<ProviderDropdownEntry> retval = new ArrayList<>();
        List<Provider> ps = providerDao.getBillableProviders();
        for (Provider p : ps) {
            retval.add(new ProviderDropdownEntry(
                    p.getProviderNo(),
                    p.getLastName(),
                    p.getFirstName(),
                    p.getOhipNo(),
                    billingGroupNo(p),
                    getXMLStringWithDefault(p.getComments(), SPECIALTY_CODE_TAG, "00")));
        }
        return retval;
    }

    /**
     * The provider's MOH billing group number, normalized: the stored text
     * is free-form (see {@link BillingGroupNumber}), and every consumer of
     * this service must see the same four-character key the OHIP file and
     * the disk name use. A blank value is the solo group {@code 0000}.
     */
    private static String billingGroupNo(Provider p) {
        return BillingGroupNumber.normalize(
                SxmlMisc.getXmlContent(p.getComments(), "<xml_p_billinggroup_no>", "</xml_p_billinggroup_no>"));
    }

    private String getXMLStringWithDefault(String xmlStr, String xmlName, String strDefault) {
        String retval = SxmlMisc.getXmlContent(xmlStr, "<" + xmlName + ">", "</" + xmlName + ">");
        retval = retval == null || "".equals(retval) ? strDefault : retval;
        return retval;
    }

    /**

     * Returns prop provider o h i p.

     * @return Properties

     */

    public Properties getPropProviderOHIP() {
        Properties retval = new Properties();
        List<Provider> ps = providerDao.getBillableProviders();

        String proid = "";
        String proOHIP = "";

        for (Provider p : ps) {
            proid = p.getProviderNo();
            proOHIP = p.getOhipNo();
            retval.setProperty(proid, proOHIP);
        }

        return retval;
    }

    /**

     * Returns prop provider name.

     * @return Properties

     */

    public Properties getPropProviderName() {
        Properties retval = new Properties();

        List<Provider> ps = providerDao.getProviders();
        String proid = "";
        String proName = "";
        for (Provider p : ps) {
            proid = p.getProviderNo();
            proName = p.getLastName() + "," + p.getFirstName();
            retval.setProperty(proid, proName);
        }

        return retval;
    }

    /**

     * Returns provider obj.

     *

     * @param providerNo String

     * @return BillingProviderDto

     */

    public BillingProviderDto getProviderObj(String providerNo) {
        BillingProviderDto pObj = null;

        List<Provider> ps = new ArrayList<Provider>();
        if ("all".equals(providerNo)) {
            ps = providerDao.getActiveProviders();
        } else if (providerNo != null) {
            Provider p = providerDao.getProvider(providerNo);
            if (p != null && "1".equals(p.getStatus()))
                ps.add(p);
        }
        String specialty_code;
        String billinggroup_no;

        for (Provider p : ps) {
            pObj = new BillingProviderDto();
            billinggroup_no = billingGroupNo(p);
            specialty_code = getXMLStringWithDefault(p.getComments(), SPECIALTY_CODE_TAG, "00");
            pObj.setProviderNo(p.getProviderNo());
            pObj.setLastName(p.getLastName());
            pObj.setFirstName(p.getFirstName());
            pObj.setOhipNo(p.getOhipNo());
            pObj.setRmaNo(p.getRmaNo());
            pObj.setSpecialtyCode(specialty_code);
            pObj.setBillingGroupNo(billinggroup_no);
        }

        return pObj;
    }

    /**

     * Returns provider obj list.

     *

     * @param providerNo String

     * @return List<BillingProviderDto>

     */

    public List<BillingProviderDto> getProviderObjList(String providerNo) {
        BillingProviderDto pObj = null;
        List<BillingProviderDto> res = new ArrayList<BillingProviderDto>();

        List<Provider> ps = new ArrayList<Provider>();
        if (providerNo.equals("all")) {
            ps = providerDao.getActiveProviders();
        } else {
            Provider p = providerDao.getProvider(providerNo);
            if (p.getStatus().equals("1"))
                ps.add(p);
        }
        String specialty_code;
        String billinggroup_no;
        for (Provider p : ps) {
            pObj = new BillingProviderDto();
            billinggroup_no = billingGroupNo(p);
            specialty_code = getXMLStringWithDefault(p.getComments(), SPECIALTY_CODE_TAG, "00");
            pObj.setProviderNo(p.getProviderNo());
            pObj.setLastName(p.getLastName());
            pObj.setFirstName(p.getFirstName());
            pObj.setOhipNo(p.getOhipNo());
            pObj.setRmaNo(p.getRmaNo());
            pObj.setSpecialtyCode(specialty_code);
            pObj.setBillingGroupNo(billinggroup_no);
            res.add(pObj);
        }

        return res;
    }

    /**

     * Returns provider.

     *

     * @param diskId String

     * @return List<BillingProviderDto>

     */

    /**
     * Every provider number recorded on a disk's filename rows, billable or not.
     * {@link #getProvider(String)} keeps only billable providers; the difference
     * is what a regeneration would silently omit.
     */
    public List<String> getDiskProviderNos(String diskId) {
        List<String> providerNos = new ArrayList<>();
        for (BillingONFilename f : billingONFilenameDao.findByDiskId(Integer.parseInt(diskId))) {
            providerNos.add(f.getProviderNo());
        }
        return providerNos;
    }

    public List<BillingProviderDto> getProvider(String diskId) {
        List<BillingProviderDto> retval = new ArrayList<BillingProviderDto>();
        String providerNo = null;

        List<BillingONFilename> fs = billingONFilenameDao.findByDiskId(Integer.parseInt(diskId));
        for (BillingONFilename f : fs) {
            providerNo = f.getProviderNo();

            Provider p = providerDao.getProvider(providerNo);
            if (p != null && p.getStatus().equals("1") && p.getOhipNo().length() > 0) {
                String specialty_code;
                String billinggroup_no;
                billinggroup_no = billingGroupNo(p);
                specialty_code = getXMLStringWithDefault(p.getComments(), SPECIALTY_CODE_TAG, "00");

                BillingProviderDto pObj = new BillingProviderDto();
                pObj.setProviderNo(p.getProviderNo());
                pObj.setLastName(p.getLastName());
                pObj.setFirstName(p.getFirstName());
                pObj.setOhipNo(p.getOhipNo());
                pObj.setSpecialtyCode(specialty_code);
                pObj.setBillingGroupNo(billinggroup_no);
                retval.add(pObj);
            }
        }
        return retval;
    }

    /**

     * Returns cur solo provider.

     * @return List<BillingProviderDto>

     */

    public List<BillingProviderDto> getCurSoloProvider() {
        List<BillingProviderDto> retval = new ArrayList<BillingProviderDto>();
        String specialty_code;
        String billinggroup_no;

        List<Provider> ps = providerDao.getBillableProviders();
        for (Provider p : ps) {
            billinggroup_no = billingGroupNo(p);
            specialty_code = getXMLStringWithDefault(p.getComments(), SPECIALTY_CODE_TAG, "00");
            if (!BillingGroupNumber.SOLO.equals(billinggroup_no))
                continue;
            BillingProviderDto pObj = new BillingProviderDto();
            pObj.setProviderNo(p.getProviderNo());
            pObj.setLastName(p.getLastName());
            pObj.setFirstName(p.getFirstName());
            pObj.setOhipNo(p.getOhipNo());
            pObj.setSpecialtyCode(specialty_code);
            pObj.setBillingGroupNo(billinggroup_no);
            retval.add(pObj);
        }

        return retval;
    }

    /**

     * Returns cur grp provider.

     * @return List<BillingProviderDto>

     */

    public List<BillingProviderDto> getCurGrpProvider() {
        List<BillingProviderDto> retval = new ArrayList<BillingProviderDto>();
        String specialty_code;
        String billinggroup_no;

        List<Provider> ps = providerDao.getBillableProviders();
        for (Provider p : ps) {
            billinggroup_no = billingGroupNo(p);
            specialty_code = getXMLStringWithDefault(p.getComments(), SPECIALTY_CODE_TAG, "00");
            if (BillingGroupNumber.SOLO.equals(billinggroup_no))
                continue;
            BillingProviderDto pObj = new BillingProviderDto();
            pObj.setProviderNo(p.getProviderNo());
            pObj.setLastName(p.getLastName());
            pObj.setFirstName(p.getFirstName());
            pObj.setOhipNo(p.getOhipNo());
            pObj.setSpecialtyCode(specialty_code);
            pObj.setBillingGroupNo(billinggroup_no);
            retval.add(pObj);
        }

        return retval;
    }

    /**
     * Locks appointment {@code apptNo}'s row ({@code SELECT ... FOR UPDATE}) until the caller's
     * transaction ends, and loads its current version into that transaction.
     *
     * <p>The bill save takes this lock before it inserts a claim for the appointment, and the
     * schedule unbill takes it before it reads the appointment's claims. The two therefore run
     * one after the other: an unbill either sees the claim a save committed (and refuses or
     * deletes it with the rest), or finishes before that save inserts it. Without the lock an
     * unbill could miss a claim being saved and reopen an appointment that was just billed,
     * which lets it be billed a second time. Take it before any claim-header lock, as both
     * callers do, so the two never wait on each other in opposite order.</p>
     *
     * @param apptNo the appointment number
     * @throws NumberFormatException if {@code apptNo} is not a number
     * @throws org.springframework.transaction.IllegalTransactionStateException if no transaction
     *         is active (a lock outside one would be released at once)
     */
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void lockAppointment(String apptNo) {
        appointmentDao.findForUpdate(Integer.valueOf(apptNo));
    }

    /**
     * Updates appt status.
     *
     * @param apptNo String
     * @param status String
     * @param userNo String
     * @return boolean
     */
    @org.springframework.transaction.annotation.Transactional
    public boolean updateApptStatus(String apptNo, String status, String userNo) {
        // Method-level @Transactional overrides the class-level
        // readOnly=true. Without this override the merge below silently
        // does not flush at commit (Hibernate sets flush mode MANUAL on
        // readOnly transactions), losing the update.
        Appointment appt = appointmentDao.find(Integer.valueOf(apptNo));
        if (appt != null) {
            // appointmentArchive holds the versions an appointment replaced, so archive before the
            // status changes (issue #4589); archiving afterwards would store the new status.
            appointmentArchiveDao.archiveAppointment(appt);
            appt.setStatus(status);
            appt.setLastUpdateUser(userNo);
            appt.setUpdateDateTime(new Date());
            appointmentDao.merge(appt);
            return true;
        }
        _logger.warn("BillingOnLookupService.updateApptStatus: appointment {} not found; status {} not applied", // NOSONAR javasecurity:S5145 — sanitized with LogSafe
                LogSafe.sanitize(apptNo), LogSafe.sanitize(status));
        return false;
    }

    /**

     * Returns appt status.

     *

     * @param apptNo String

     * @return String

     */

    public String getApptStatus(String apptNo) {
        String retval = "T";

        Appointment appt = appointmentDao.find(Integer.valueOf(apptNo));
        if (appt != null) {
            retval = appt.getStatus();
        }

        return retval;
    }

    // The claim header reserves one character. Never infer male from missing data.
    static String billingSex(String sex) {
        return switch (sex == null ? null : sex.trim()) {
            case "M", "m" -> "1";
            case "F", "f" -> "2";
            case null, default -> " ";
        };
    }

    /**

     * Returns patient cur billing demographic.

     *

     * @param loggedInInfo LoggedInInfo

     * @param demoNo String

     * @return List<String>

     */

    public List<String> getPatientCurBillingDemographic(LoggedInInfo loggedInInfo, String demoNo) {
        List<String> retval = null;
        Demographic d = demographicManager.getDemographic(loggedInInfo, demoNo);
        if (d != null) {
            retval = new ArrayList<String>();
            retval.add(d.getLastName());
            retval.add(d.getFirstName());
            retval.add(d.getYearOfBirth() + d.getMonthOfBirth() + d.getDateOfBirth());
            retval.add(d.getHin() == null ? "" : d.getHin());
            retval.add(d.getVer() == null ? "" : d.getVer());
            retval.add(d.getHcType() == null ? "" : d.getHcType());
            retval.add(billingSex(d.getSex()));
            retval.add(d.getFamilyDoctor() == null ? "" : d.getFamilyDoctor());
            retval.add(d.getProviderNo() == null ? "" : d.getProviderNo());
            retval.add(d.getRosterStatus() == null ? "" : d.getRosterStatus());
        }
        return retval;
    }

    /**

     * Returns refer doc spet.

     *

     * @param billingNo String

     * @return String

     */

    public String getReferDocSpet(String billingNo) {
        String retval = null;
        ProfessionalSpecialist specialist = professionalSpecialistDao.getByReferralNo(billingNo);
        if (specialist != null) {
            return specialist.getSpecialtyType();
        }

        return retval;
    }

    /**

     * Returns patient cur billing demo.

     *

     * @param loggedInInfo LoggedInInfo

     * @param demoNo String

     * @return List<String>

     */

    public List<String> getPatientCurBillingDemo(LoggedInInfo loggedInInfo, String demoNo) {
        List<String> retval = null;
        Demographic d = demographicManager.getDemographic(loggedInInfo, demoNo);
        if (d != null) {
            retval = new ArrayList<String>();
            retval.add(d.getLastName());
            retval.add(d.getFirstName());
            retval.add(d.getYearOfBirth() + d.getMonthOfBirth() + d.getDateOfBirth());
            retval.add(d.getHin());
            retval.add(d.getVer());
            retval.add(d.getHcType());
            retval.add(billingSex(d.getSex()));
            retval.add(d.getFamilyDoctor() == null ? "" : d.getFamilyDoctor());
            retval.add(d.getProviderNo() == null ? "" : d.getProviderNo());
        }
        return retval;
    }

    /**

     * Returns payment type.

     * @return List<String>

     */

    public List<String> getPaymentType() {
        List<String> retval = new ArrayList<String>();
        List<BillingPaymentType> bs = billingPaymentTypeDao.findAll();
        for (BillingPaymentType b : bs) {
            retval.add("" + b.getId());
            retval.add(b.getPaymentType());
        }

        return retval;
    }

    /**

     * Returns facilty num.

     * @return List<String>

     */

    public List<String> getFacilty_num() {
        List<String> retval = new ArrayList<String>();
        List<ClinicLocation> clinicLocations = clinicLocationDao.findByClinicNo(1);
        for (ClinicLocation clinicLocation : clinicLocations) {
            retval.add(clinicLocation.getClinicLocationNo());
            retval.add(clinicLocation.getClinicLocationName());
        }

        return retval;
    }

}
