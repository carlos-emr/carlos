/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;

import static io.github.carlos_emr.carlos.demographic.pageUtil.DemographicPhoneForm.EXTRA_KEYS;
import static io.github.carlos_emr.carlos.demographic.pageUtil.DemographicPhoneForm.PREFERENCE;

/**
 * Stores the phone numbers of a patient that have rows of their own (cell, extensions, the preferred number), and what was
 * entered where CARLOS changed a number. It works in the transaction in which the patient is stored.
 *
 * @since 2026-12-31
 */
@Component
class PatientPhonePersister {

    private static final List<String> NUMBERS = List.of("hPhoneExt", "wPhoneExt", "demo_cell");

    private final DemographicExtDao extensions;
    private final PhoneOriginalDao originals;

    PatientPhonePersister(DemographicExtDao extensions, PhoneOriginalDao originals) {
        this.extensions = extensions;
        this.originals = originals;
    }

    /** The rows of a patient that hold phone numbers, by their key. Of several with one key the last counts, as on the page. */
    static Map<String, DemographicExt> phoneRows(List<DemographicExt> rows) {
        Map<String, DemographicExt> phones = new LinkedHashMap<>();
        for (DemographicExt row : rows) {
            if (EXTRA_KEYS.contains(row.getKey())) {
                phones.put(row.getKey(), row);
            }
        }
        return phones;
    }

    /**
     * The result, or a refusal: the index of the database can take two keys for the same that the form keeps apart.
     *
     * @param rows the stored rows of the patient that hold phone numbers
     */
    PhoneFormResult checkKeys(int patient, Map<String, DemographicExt> rows, PhoneFormResult result) {
        if (result.refused()) {
            return result;
        }
        Map<String, String> conflicts = new LinkedHashMap<>();
        for (String key : NUMBERS) {
            if (result.toStore().containsKey(key) && isTakenByAnotherKey(patient, key, rows)) {
                conflicts.put(key, "phone.error.contactKeyConflict");
            }
        }
        boolean choosesANumber = result.preferred() != null && !result.preferred().isEmpty();
        if (choosesANumber && isTakenByAnotherKey(patient, PREFERENCE, rows)) {
            conflicts.put(PREFERENCE, "phone.error.preferenceKeyConflict");
        }
        return conflicts.isEmpty() ? result : new PhoneFormResult(Map.of(), conflicts, Map.of(), null, List.of());
    }

    private boolean isTakenByAnotherKey(int patient, String key, Map<String, DemographicExt> rows) {
        if (rows.containsKey(key)) {
            return false;
        }
        DemographicExt existing = extensions.getLatestDemographicExt(patient, key);
        return existing != null && !key.equals(existing.getKey());
    }

    /**
     * Stores the rows that change.
     *
     * @param rows gets the new rows as well
     */
    void save(PatientFormFields fields, Demographic patient, String provider, Map<String, DemographicExt> rows,
            PhoneFormResult result) {
        Map<String, String> changes = new LinkedHashMap<>();
        for (String key : NUMBERS) {
            if (result.toStore().containsKey(key)) {
                changes.put(key, result.toStore().get(key));
            }
        }
        DemographicExt preference = rows.get(PREFERENCE);
        String previous = preference == null ? null : preference.storedValue();
        String preferred = DemographicPhoneForm.submittedPreference(fields, result, previous);
        if (preferred != null && !preferred.equals(previous == null ? "" : previous)) {
            changes.put(PREFERENCE, preferred);
        }
        changes.forEach((key, value) -> store(patient, provider, rows, key, value));
        result.serverFixes().forEach(fix -> keepOriginal(patient, rows, fix));
    }

    private void store(Demographic patient, String provider, Map<String, DemographicExt> rows, String key, String value) {
        DemographicExt row = rows.get(key);
        if (row == null) {
            row = new DemographicExt(provider, patient.getDemographicNo(), key, value);
            rows.put(key, row);
        } else {
            row.setProviderNo(provider);
            row.setValue(value);
        }
        extensions.saveEntity(row);
    }

    private void keepOriginal(Demographic patient, Map<String, DemographicExt> rows, PhoneOriginalRow fix) {
        String key;
        String after;
        if (fix.table().equals("demographic")) {
            key = patient.getDemographicNo().toString();
            after = fix.field().equals("phone") ? patient.phoneAsNumber().stored() : patient.phone2AsNumber().stored();
        } else {
            DemographicExt row = rows.get(fix.field());
            key = row.getId().toString();
            after = row.storedValue();
        }
        originals.save(List.of(new PhoneOriginalRow(fix.runId(), fix.route(), fix.kind(), fix.table(), fix.field(), key,
                fix.before(), after, fix.fix(), fix.detailJson())), key);
    }
}
