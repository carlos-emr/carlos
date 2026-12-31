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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.DemographicExtArchive;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.waitinglist.service.WaitingListService;

/**
 * Stores what was entered in the master record of a patient: all of it or nothing.
 *
 * <p>The row of the patient is locked before anything is read, so two saves of one patient follow each other (issue #4225).
 * A form that carries the version it was opened from is refused when the record has another one by now: it would put back
 * every field that a colleague has changed since.</p>
 *
 * @since 2026-12-31
 */
@Service
public class MasterRecordService {

    private final DemographicDao patients;
    private final DemographicCustDao customs;
    private final DemographicExtDao extensions;
    private final DemographicArchiveDao archives;
    private final DemographicExtArchiveDao extensionArchives;
    private final PatientPhonePersister phones;
    private final PatientConsentManager consents;
    private final WaitingListService waitingLists;

    MasterRecordService(DemographicDao patients, DemographicCustDao customs, DemographicExtDao extensions,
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
     * Stores the form.
     *
     * @param draft a copy of the patient with the form applied, to show what differs if the form is too old
     * @return {@code false} if the form names a waiting list that the patient has never been on: everything else is stored
     *         then, and the user has to be asked about the list
     * @throws MasterRecordRefusedException if nothing was stored
     * @throws DemographicConsentInput.InvalidChoiceException if a consent has a value that is none; nothing was stored
     */
    @Transactional
    public boolean save(LoggedInInfo user, MasterRecordCommand change, Demographic draft) {
        int patient = change.patient();
        Demographic current = patients.findForUpdate(patient);
        if (current == null) {
            throw new MasterRecordRefusedException(new MasterRecordRefusedException.Missing());
        }
        List<DemographicExt> storedRows = extensions.getDemographicExtByDemographicNo(patient);
        Map<String, DemographicExt> phoneRows = PatientPhonePersister.phoneRows(storedRows);
        PhoneFormResult numbers = change.phones(current, phoneRows);
        refuseIfStale(change, draft, current, numbers);
        numbers = phones.checkKeys(patient, phoneRows, numbers);
        if (numbers.refused()) {
            throw new MasterRecordRefusedException(new MasterRecordRefusedException.Phones(numbers));
        }

        change.applyTo(current);
        DemographicPhoneForm.applyNumbers(current, numbers.toStore());
        // The form was checked against a copy that was read before the lock. A part that it keeps, such as the name of the
        // referral doctor, can be longer now, and the column it is composed into can then overflow.
        List<String> tooLong = current.validateFieldLengths();
        if (!tooLong.isEmpty()) {
            throw new MasterRecordRefusedException(new MasterRecordRefusedException.TooLong(tooLong));
        }

        saveConsents(user, patient, change.fields());
        phones.save(change.fields(), current, change.provider(), phoneRows, numbers);
        List<DemographicExt> archived = saveExtensions(change.extensionRows(), storedRows);
        archived.addAll(phoneRows.values());
        OtherIdManager.saveIdDemographic(patient, "meditech_id", change.fields().text("meditech_id"));
        archive(current, archived);
        patients.save(current);
        saveCustom(change);
        return change.waitingList() == 0 || waitingLists.changeOrPutBack(change.waitingList(), patient,
                change.fields().text("waiting_list_note"), change.fields().text("waiting_list_referral_date"));
    }

    private void refuseIfStale(MasterRecordCommand change, Demographic draft, Demographic current, PhoneFormResult numbers) {
        String opened = DemographicEditVersion.submitted(change.fields().text(DemographicEditVersion.PARAMETER));
        if (opened == null) {
            return;
        }
        Map<String, String> currentExtensions = extensions.getAllValuesForDemo(change.patient());
        DemographicCust currentCustom = customs.find(change.patient());
        String currentVersion = DemographicEditVersion.of(current, currentExtensions, currentCustom);
        if (currentVersion.equals(opened)) {
            return;
        }
        // The page shows the numbers as they were typed. They never reach the locked row.
        change.fields().ifPresent("phone", draft::setPhone);
        change.fields().ifPresent("phone2", draft::setPhone2);
        Map<String, String> entered = change.enteredExtensions(numbers, currentExtensions.get(DemographicPhoneForm.PREFERENCE));
        throw new MasterRecordRefusedException(new MasterRecordRefusedException.Stale(currentVersion,
                DemographicEditVersion.differences(draft, entered, change.customRow(currentCustom), current,
                        currentExtensions, currentCustom)));
    }

    private void saveConsents(LoggedInInfo user, int patient, PatientFormFields fields) {
        if (!CarlosProperties.getInstance().getBooleanProperty("USE_NEW_PATIENT_CONSENT_MODULE", "true")) {
            return;
        }
        for (DemographicConsentInput consent : DemographicConsentInput.parse(consents.getActiveConsentTypes(), fields::all, true)) {
            if (consent.choice() == DemographicConsentInput.Choice.CLEAR) {
                consents.deleteConsent(user, patient, consent.typeId());
            } else if (!consents.addEditConsentRecord(user, patient, consent.typeId(), true,
                    consent.choice() == DemographicConsentInput.Choice.OPT_OUT)) {
                throw new IllegalStateException("Consent was not recorded during patient update");
            }
        }
    }

    /**
     * Stores the rows with a name. A row is matched to the stored one by its name, never by a number from the form: a form
     * that was opened before the rows existed has none, and a number could belong to another patient.
     *
     * @return the rows that belong into the history: the stored ones and those that the form did not show
     */
    private List<DemographicExt> saveExtensions(MasterRecordCommand.ExtensionRows rows, List<DemographicExt> storedRows) {
        List<DemographicExt> archived = new ArrayList<>(rows.entered());
        Map<String, Integer> numbers = new HashMap<>();
        for (DemographicExt stored : storedRows) {
            if (!DemographicPhoneForm.EXTRA_KEYS.contains(stored.getKey())) {
                numbers.putIfAbsent(stored.getKey(), stored.getId());
                if (rows.kept().contains(stored.getKey())) {
                    archived.add(stored);
                }
            }
        }
        for (DemographicExt entered : rows.entered()) {
            entered.setId(numbers.get(entered.getKey()));
            extensions.saveEntity(entered);
            numbers.putIfAbsent(entered.getKey(), entered.getId());
        }
        return archived;
    }

    private void archive(Demographic patient, List<DemographicExt> rows) {
        Long archiveId = archives.archiveRecord(patient);
        for (DemographicExt row : rows) {
            DemographicExtArchive archived = new DemographicExtArchive(row);
            archived.setArchiveId(archiveId);
            extensionArchives.saveEntity(archived);
        }
    }

    private void saveCustom(MasterRecordCommand change) {
        DemographicCust custom = customs.find(change.patient());
        if (custom == null) {
            customs.persist(change.customRow(null));
        } else {
            change.applyTo(custom);
            customs.merge(custom);
        }
    }
}
