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
 * Modifications by CARLOS Contributors, 2026: rewritten from DemographicExtService2Action.java.
 */
package io.github.carlos_emr.carlos.commn.service;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.phone.MachinePhoneInput;
import io.github.carlos_emr.carlos.phone.PatientPhoneCompanions;
import io.github.carlos_emr.carlos.phone.PhoneField;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;

/** Stores one of the values that the master record of a patient has beside its fixed fields. */
@Service
public class DemographicExtensionService {

    private final DemographicDao patients;
    private final DemographicExtDao extensions;
    private final PhoneOriginalDao phoneOriginals;

    public DemographicExtensionService(DemographicDao patients, DemographicExtDao extensions,
                                       PhoneOriginalDao phoneOriginals) {
        this.patients = patients;
        this.extensions = extensions;
        this.phoneOriginals = phoneOriginals;
    }

    /**
     * Stores the value under the rules for phone numbers, if the key is one, with what follows from it: the preferred
     * phone, the comment and the archive.
     *
     * @param value may be null; a phone number then stays as it is
     * @return the number of the stored row, empty if the patient does not exist or there is still no such row
     */
    @Transactional
    public Optional<Integer> save(int patient, String key, String value, String providerNo) {
        // The lock comes first: more than one spelling of the key can lead to the same row.
        if (patients.findForUpdate(patient) == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(writeExtension(patient, key, value, providerNo)).map(DemographicExt::getId);
    }

    private DemographicExt writeExtension(int patient, String requestedKey, String value, String providerNo) {
        DemographicExt row = extensions.getDemographicExt(patient, requestedKey);
        // The database compares keys without regard to case, so the row can have another spelling.
        String key = row == null ? requestedKey : row.getKey();
        PhoneField contact = PhoneFields.find("demographicExt", key)
                .filter(field -> field.category() == PhoneField.Category.CONTACT).orElse(null);

        if (contact != null && value == null) return row;
        var input = contact == null ? null : MachinePhoneInput.read("eform-endpoint", "demographicExt", key,
                row == null ? null : row.storedValue(), value, null);
        if (input != null && !input.changed()) return row;
        String stored = input == null ? value : input.normalized();
        if (row == null) {
            row = new DemographicExt(providerNo, patient, key, stored);
            row.setDateCreated(Date.from(Instant.now()));
            extensions.persist(row);
        } else {
            row.setValue(stored);
            extensions.merge(row);
        }
        if (input != null) {
            PatientPhoneCompanions.record(extensions, phoneOriginals, patient, providerNo, row, List.of(input));
        }
        LogAction.addLog(providerNo, "write", row.getId().toString(), auditDetail(contact, key, value));
        return row;
    }

    private static String auditDetail(PhoneField contact, String key, String value) {
        if (contact != null) {
            return contact.key();
        }
        if ("informedConsent".equals(key) && ("yes".equals(value) || "no".equals(value))) {
            return value;
        }
        return "demographicExt.value";
    }
}
