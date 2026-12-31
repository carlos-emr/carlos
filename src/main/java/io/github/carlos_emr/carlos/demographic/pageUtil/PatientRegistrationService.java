/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.LinkedHashMap;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.DemographicExtArchive;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.waitinglist.service.WaitingListService;

/**
 * Stores a new patient with everything that the form asked for: consents, phone numbers, care team, the place on a waiting
 * list and the first entry of the history. All of it is stored or none.
 *
 * @since 2026-12-31
 */
@Service
public class PatientRegistrationService {

    /** The fields of the form that become rows with a name and a value. */
    private static final List<String> EXTENSIONS = List.of("aboriginal", "cytolNum", "ethnicity", "area", "statusNum",
            "fNationCom", "given_consent", "rxInteractionWarningLevel", "primaryEMR", "phoneComment", "usSigned",
            "privacyConsent", "informedConsent", "HasPrimaryCarePhysician", "EmploymentStatus", "PHU",
            "fNationFamilyNumber", "fNationFamilyPosition", "labelfNationCom");

    private final DemographicDao patients;
    private final DemographicCustDao customs;
    private final DemographicExtDao extensions;
    private final DemographicArchiveDao archives;
    private final DemographicExtArchiveDao extensionArchives;
    private final PatientPhonePersister phones;
    private final PatientConsentManager consents;
    private final WaitingListService waitingLists;

    PatientRegistrationService(DemographicDao patients, DemographicCustDao customs, DemographicExtDao extensions,
            DemographicArchiveDao archives, DemographicExtArchiveDao extensionArchives, PatientPhonePersister phones,
            PatientConsentManager consents, WaitingListService waitingLists) {
        this.patients = patients;
        this.customs = customs;
        this.extensions = extensions;
        this.archives = archives;
        this.extensionArchives = extensionArchives;
        this.phones = phones;
        this.consents = consents;
        this.waitingLists = waitingLists;
    }

    /**
     * Stores the patient. The patient of the registration has the new number afterwards.
     *
     * @param storageStarted called in the transaction before anything is stored, so that the form's token learns how it ends
     * @return the number of the new patient
     */
    @Transactional
    public int register(LoggedInInfo user, PatientRegistrationCommand registration, Runnable storageStarted) {
        storageStarted.run();
        String provider = user.getLoggedInProviderNo();
        Demographic patient = registration.patient();
        patients.save(patient);
        int number = patient.getDemographicNo();

        for (DemographicConsentInput consent : registration.consents()) {
            if (!consents.addEditConsentRecord(user, number, consent.typeId(), true,
                    consent.choice() == DemographicConsentInput.Choice.OPT_OUT)) {
                throw new IllegalStateException("Consent was not recorded during patient registration");
            }
        }
        PatientFormFields fields = registration.fields();
        phones.save(fields, patient, provider, new LinkedHashMap<>(), registration.phones());
        registration.custom().setId(number);
        customs.persist(registration.custom());
        addExtensions(fields, number, provider);
        OtherIdManager.saveIdDemographic(number, "meditech_id", fields.text("meditech_id"));
        archive(number);
        if (registration.waitingList() > 0) {
            waitingLists.add(registration.waitingList(), number, fields.text("waiting_list_note"),
                    fields.text("waiting_list_referral_date"));
        }
        return number;
    }

    private void addExtensions(PatientFormFields fields, int patient, String provider) {
        for (String key : EXTENSIONS) {
            extensions.addKey(provider, patient, key, fields.text(key), "");
        }
        // The fields that the clinic has added to the form.
        String configured = CarlosProperties.getInstance().getProperty("demographicExt");
        if (configured != null) {
            for (String name : configured.split("\\|")) {
                String key = name.replace(' ', '_');
                if (!DemographicPhoneForm.EXTRA_KEYS.contains(key)) {
                    extensions.addKey(provider, patient, key, fields.text(key), "");
                }
            }
        }
    }

    /** The history begins with the patient as registered. */
    private void archive(int patient) {
        Long archiveId = archives.archiveRecord(patients.getDemographic(String.valueOf(patient)));
        for (DemographicExt extension : extensions.getDemographicExtByDemographicNo(patient)) {
            DemographicExtArchive archived = new DemographicExtArchive(extension);
            archived.setArchiveId(archiveId);
            extensionArchives.saveEntity(archived);
        }
    }
}
