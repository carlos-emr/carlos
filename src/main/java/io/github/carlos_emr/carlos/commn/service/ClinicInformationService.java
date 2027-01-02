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
 * Modifications by CARLOS Contributors, 2026: rewritten from ClinicManage2Action.java.
 */

package io.github.carlos_emr.carlos.commn.service;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences.CLINIC_SETTINGS_KEYS;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;

/**
 * The address and the numbers of the clinic, with the clinical settings that apply to everybody in it. Both are on one
 * page and are stored together or not at all.
 *
 * @since 2026-12-31
 */
@Service
public class ClinicInformationService {

    private final ClinicDAO clinicDao;
    private final SystemPreferencesDao preferences;
    private final PhoneOriginalDao phoneOriginals;
    private final PlatformTransactionManager transactionManager;

    public ClinicInformationService(ClinicDAO clinicDao, SystemPreferencesDao preferences,
            PhoneOriginalDao phoneOriginals, PlatformTransactionManager transactionManager) {
        this.clinicDao = clinicDao;
        this.preferences = preferences;
        this.phoneOriginals = phoneOriginals;
        this.transactionManager = transactionManager;
    }

    /** @param rxInteractionWarningLevel 0 (show all) to 4 (none); anything else counts as 0 */
    public record ClinicalSettings(boolean enableDigitalSignatures, int rxInteractionWarningLevel,
                                   boolean enableGroupNotes, boolean enableEncounterTime) {
        public ClinicalSettings {
            if (rxInteractionWarningLevel < 0 || rxInteractionWarningLevel > 4) {
                rxInteractionWarningLevel = 0;
            }
        }
    }

    public ClinicalSettings settings() {
        return new ClinicalSettings(preferences.isReadBooleanPreference(CLINIC_SETTINGS_KEYS.enable_digital_signatures),
                preferences.getReadIntPreference(CLINIC_SETTINGS_KEYS.rx_interaction_warning_level, 0, 0, 4),
                preferences.isReadBooleanPreference(CLINIC_SETTINGS_KEYS.enable_group_notes),
                preferences.isReadBooleanPreference(CLINIC_SETTINGS_KEYS.enable_encounter_time));
    }

    /**
     * @param shownId  the clinic that the form showed; {@code null} if there was none yet
     * @param details  puts the typed name and address into the clinic; the numbers follow rules of their own
     * @param settings {@code null} leaves the settings as they are
     * @param request  holds the numbers
     * @throws OptimisticLockingFailureException when the clinic is another one by now, or an old one with the number 0,
     *                                           which can only be read
     */
    @Transactional
    public void save(Integer shownId, Consumer<Clinic> details, ClinicalSettings settings, HttpServletRequest request) {
        // The whole row is written back. Locked before it is read, it cannot undo what a colleague saves meanwhile.
        Clinic stored = clinicDao.getClinicForUpdate();
        Integer storedId = stored == null ? null : stored.getId();
        if (!Objects.equals(shownId, storedId) || stored != null && storedId <= 0) {
            throw new OptimisticLockingFailureException("The form belongs to another clinic");
        }
        Clinic clinic = stored == null ? new Clinic() : stored;
        PhoneColumnForm phones = phones(clinic, request);
        phones.save(phones.requireValid(), () -> {
            details.accept(clinic);
            clinicDao.save(clinic);
        }, clinic::getId, phoneOriginals, transactionManager);
        if (settings != null) {
            store(settings);
        }
    }

    private static PhoneColumnForm phones(Clinic clinic, HttpServletRequest request) {
        String phone = "appointment.addappointment.msgPhone";
        String fax = "admin.provider.formFax";
        PhoneColumnForm phones = new PhoneColumnForm(request, "clinic", null);
        phones.add("clinic_phone", "clinicPhone", phone, clinic.getClinicPhone(), clinic::setClinicPhone,
                () -> clinic.clinicPhoneAsNumber().stored());
        phones.add("clinic_fax", "clinicFax", fax, clinic.getClinicFax(), clinic::setClinicFax,
                () -> clinic.clinicFaxAsNumber().stored());
        phones.addList("clinic_delim_phone", "clinicDelimPhone", phone, clinic.storedClinicDelimPhone(),
                clinic::setClinicDelimPhone, clinic::storedClinicDelimPhone);
        phones.addList("clinic_delim_fax", "clinicDelimFax", fax, clinic.storedClinicDelimFax(),
                clinic::setClinicDelimFax, clinic::storedClinicDelimFax);
        return phones;
    }

    private void store(ClinicalSettings settings) {
        Map<CLINIC_SETTINGS_KEYS, String> values = new EnumMap<>(CLINIC_SETTINGS_KEYS.class);
        values.put(CLINIC_SETTINGS_KEYS.enable_digital_signatures, String.valueOf(settings.enableDigitalSignatures()));
        values.put(CLINIC_SETTINGS_KEYS.rx_interaction_warning_level, String.valueOf(settings.rxInteractionWarningLevel()));
        values.put(CLINIC_SETTINGS_KEYS.enable_group_notes, String.valueOf(settings.enableGroupNotes()));
        values.put(CLINIC_SETTINGS_KEYS.enable_encounter_time, String.valueOf(settings.enableEncounterTime()));
        preferences.upsertPreferences(values);
    }
}
