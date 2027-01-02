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
 * <p>
 * composePharmacyPhone ported from Open-O (openo-beta/Open-O PR #2494,
 * Liam Stanziani, 2026); modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.prescript.service;

import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.StringJoiner;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicPharmacyDao;
import io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao;
import io.github.carlos_emr.carlos.commn.model.DemographicPharmacy;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxPharmacyForm;

/**
 * The pharmacies that the clinic has on file, and which of them a patient uses.
 *
 * <p>The list of a patient is read, and then written back as whole rows. So that two users do not undo each other's
 * changes, everything that changes a list first locks the row of the patient ({@link DemographicDao#lockForMerge}) and
 * reads the list only then, in READ COMMITTED. Whoever also locks the pharmacy does that before.</p>
 */
@Service
public class RxPharmacyService {

    /** A run of CR/LF inside a stored phone value; collapsed so the fax note stays on one line. */
    private static final Pattern LINE_BREAKS = Pattern.compile("[\\r\\n]+");

    private final PharmacyInfoDao pharmacyInfoDao;
    private final DemographicPharmacyDao demographicPharmacyDao;
    private final DemographicDao demographicDao;
    private final PhoneOriginalDao phoneOriginals;
    private final PlatformTransactionManager transactionManager;
    private final TransactionTemplate readCommitted;

    public RxPharmacyService(PharmacyInfoDao pharmacyInfoDao, DemographicPharmacyDao demographicPharmacyDao,
            DemographicDao demographicDao, PhoneOriginalDao phoneOriginals,
            PlatformTransactionManager transactionManager) {
        this.pharmacyInfoDao = pharmacyInfoDao;
        this.demographicPharmacyDao = demographicPharmacyDao;
        this.demographicDao = demographicDao;
        this.phoneOriginals = phoneOriginals;
        this.transactionManager = transactionManager;
        this.readCommitted = new TransactionTemplate(transactionManager);
        this.readCommitted.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    public List<PharmacyInfo> getPharmacies() {
        return pharmacyInfoDao.getAllPharmacies();
    }

    /**
     * @param id a value of a request
     * @return {@code null} if there is no such pharmacy, also when the value is no number
     */
    public PharmacyInfo getPharmacy(String id) {
        Integer number = parsePharmacyId(id);
        return number == null ? null : getPharmacy(number);
    }

    public PharmacyInfo getPharmacy(int id) {
        return pharmacyInfoDao.getPharmacy(id);
    }

    /** Parse the positive MariaDB INT identifier without accepting signs or non-ASCII digits. */
    private static Integer parsePharmacyId(String id) {
        if (id == null || !id.matches("[0-9]{1,10}")) return null;
        try {
            int candidate = Integer.parseInt(id);
            return candidate > 0 ? candidate : null;
        } catch (NumberFormatException outOfRange) {
            return null;
        }
    }

    /** Save an interactive editor's checked entity, including its native unchanged values. */
    @Transactional
    public void savePharmacy(PharmacyInfo pharmacy) {
        persistPharmacy(pharmacy);
    }

    /**
     * Applies validated telephone changes, updates the pharmacy fields, and persists the pharmacy
     * together with any server-fixed phone originals in a single transaction.
     *
     * @param pharmacy PharmacyInfo new or existing pharmacy entity
     * @param form RxPharmacyForm submitted non-phone pharmacy fields
     * @param phones PhoneColumnForm phone column bindings for the pharmacy
     * @param checked PhoneFormResult validated phone form result
     * @since 2027-01-01
     */
    @Transactional
    public void savePharmacy(PharmacyInfo pharmacy, RxPharmacyForm form, PhoneColumnForm phones,
            PhoneFormResult checked) {
        phones.save(checked, () -> {
            pharmacy.setName(form.pharmacyName());
            pharmacy.setAddress(form.pharmacyAddress());
            pharmacy.setCity(form.pharmacyCity());
            pharmacy.setProvince(form.pharmacyProvince());
            pharmacy.setPostalCode(form.pharmacyPostalCode());
            pharmacy.setEmail(form.pharmacyEmail());
            pharmacy.setServiceLocationIdentifier(form.pharmacyServiceLocationId());
            pharmacy.setNotes(form.pharmacyNotes());
            persistPharmacy(pharmacy);
        }, pharmacy::getId, phoneOriginals, transactionManager);
    }

    private void persistPharmacy(PharmacyInfo pharmacy) {
        pharmacy.setStatus(PharmacyInfo.ACTIVE);
        pharmacy.setAddDate(new Date());
        if (pharmacy.getId() == null) pharmacyInfoDao.persist(pharmacy);
        else pharmacyInfoDao.merge(pharmacy);
    }

    /**
     * Takes the pharmacy from every patient who uses it, too. Each patient has a transaction of their own, because
     * whoever changes something of a patient waits as long as the patient is locked, and there can be thousands. The
     * last transaction deletes the pharmacy, and takes it from those who have chosen it since the beginning.
     *
     * <p>After a failure the pharmacy is still active, for fewer patients. Deleting it again goes on from there.</p>
     *
     * <p>A transaction of the caller is suspended: one around all patients would hold the lock of each of them to the
     * end, and its rollback does not bring the pharmacy back. The caller must not hold a lock of the pharmacy or of a
     * patient who uses it, because the deletion would wait for it in vain.</p>
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void deletePharmacy(int id) {
        for (int demographicNo : demographicPharmacyDao.findDemographicNosByPharmacyId(id)) {
            readCommitted.executeWithoutResult(status -> unlinkPharmacy(id, demographicNo));
        }
        readCommitted.executeWithoutResult(status -> {
            pharmacyInfoDao.deletePharmacy(id);
            // From here on nobody can choose the pharmacy: this list is complete.
            for (int demographicNo : demographicPharmacyDao.findDemographicNosByPharmacyId(id)) {
                unlinkPharmacy(id, demographicNo);
            }
        });
    }

    public Long countPatients(int pharmacyId) {
        return demographicPharmacyDao.getTotalDemographicsPreferedToPharmacyByPharmacyId(pharmacyId);
    }

    /** @return the pharmacies of the patient in the preferred order, or {@code null} if there are none */
    public List<PharmacyInfo> getPatientPharmacies(int demographicNo) {
        List<DemographicPharmacy> links = demographicPharmacyDao.findByDemographicId(demographicNo);
        if (links.isEmpty()) {
            return null;
        }
        List<PharmacyInfo> pharmacies =
                pharmacyInfoDao.getPharmacies(links.stream().map(DemographicPharmacy::getPharmacyId).toList());
        for (DemographicPharmacy link : links) {
            for (PharmacyInfo pharmacy : pharmacies) {
                if (link.getPharmacyId() == pharmacy.getId()) {
                    pharmacy.setPreferredOrder(link.getPreferredOrder());
                    pharmacy.setDemoAddDate(link.getAddDate());
                    break;
                }
            }
        }
        Collections.sort(pharmacies);
        return pharmacies;
    }

    /**
     * Adds a pharmacy to those of the patient, or moves it.
     *
     * @param preferredOrder the place of the pharmacy among those of the patient, beginning with 1
     * @return {@code null} if there is no such pharmacy or no such patient, or if the pharmacy is deleted and the
     *         patient does not use it; the list of the patient stays as it is then
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PharmacyInfo setPreferredPharmacy(int pharmacyId, int demographicNo, int preferredOrder) {
        PharmacyInfo pharmacy = pharmacyInfoDao.findForShare(pharmacyId);
        if (pharmacy == null || !demographicDao.lockForMerge(demographicNo)
                || PharmacyInfo.DELETED.equals(pharmacy.getStatus()) && !usesPharmacy(demographicNo, pharmacyId)) {
            return null;
        }
        demographicPharmacyDao.addPharmacyToDemographic(pharmacyId, demographicNo, preferredOrder);
        pharmacy.setPreferredOrder(preferredOrder);
        return pharmacy;
    }

    private boolean usesPharmacy(int demographicNo, int pharmacyId) {
        return demographicPharmacyDao.findByDemographicId(demographicNo).stream()
                .anyMatch(link -> link.getPharmacyId() == pharmacyId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void unlinkPharmacy(int pharmacyId, int demographicNo) {
        demographicDao.lockForMerge(demographicNo);
        demographicPharmacyDao.unlinkPharmacy(pharmacyId, demographicNo);
    }

    /**
     * Composes a pharmacy's telephone numbers into the single value shown wherever a pharmacy is
     * named to a provider: the "Rx faxed to" encounter note written by {@code rx/ViewScript2.jsp}
     * and the pharmacy block printed on the prescription PDF.
     *
     * <p>{@code phone1} and {@code phone2} are joined with a single space, skipping whichever is
     * null or blank, so the result never contains a stray separator or the literal {@code "null"}.
     * Each number is trimmed and any embedded CR/LF run is collapsed to one space so the chart
     * note stays on one line. Otherwise the numbers are returned verbatim: stored pharmacy phone
     * fields are unvalidated, admin-entered free text in mixed formats, so this method does not
     * normalise them and callers must still encode the result for their output context.</p>
     *
     * <p>Ported from Open-O PR #2494 (openo-beta/Open-O, LiamStanziani).</p>
     *
     * @param pharmacy the pharmacy, may be null
     * @return the joined phone numbers, or {@code ""} when the pharmacy is null or has none on file;
     *         never null
     * @since 2026-09-26
     */
    public static String composePharmacyPhone(PharmacyInfo pharmacy) {
        if (pharmacy == null) {
            return "";
        }
        StringJoiner phones = new StringJoiner(" ");
        for (String phone : new String[]{pharmacy.getPhone1(), pharmacy.getPhone2()}) {
            if (phone != null) {
                String cleaned = LINE_BREAKS.matcher(phone).replaceAll(" ").trim();
                if (!cleaned.isEmpty()) {
                    phones.add(cleaned);
                }
            }
        }
        return phones.toString();
    }
}
