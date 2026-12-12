/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Companion writes for machine callers that already hold the patient's transaction and lock. */
public final class PatientPhoneCompanions {
    private static final String PREFERENCE = "phone_preference";
    private static final String COMMENT = "phoneComment";

    private PatientPhoneCompanions() {}

    private static DemographicExt latest(DemographicExtDao dao, int patient, String key) {
        var row = dao.getLatestDemographicExt(patient, key);
        if (row != null && !key.equals(row.getKey()))
            throw new IllegalStateException("Patient phone companion key collides with another chart field");
        return row;
    }

    public static void record(DemographicExtDao dao, int patient, String provider, DemographicExt extra,
                              List<MachinePhoneInput> inputs) {
        int marked = 0;
        String selected = null;
        var cleared = new ArrayList<String>();
        for (var input : inputs) {
            if (input.field().kind() != PhoneFieldKind.PATIENT_PHONE) continue;
            String slot = input.field().key() != null ? "cell"
                    : "phone".equals(input.field().column()) ? "home" : "work";
            if (input.marked()) {
                marked++;
                selected = slot;
            } else if (input.emptied()) cleared.add(slot);
        }
        if (marked != 0 || !cleared.isEmpty()) {
            var row = latest(dao, patient, PREFERENCE);
            if (marked == 1 || row != null && (marked > 1 || cleared.contains(row.getValue()))) {
                if (row == null) row = new DemographicExt(provider, patient, PREFERENCE, "");
                row.setValue(marked == 1 ? selected : "");
                dao.saveEntity(row);
            }
        }
        List<PhoneOriginalRow> rows = new ArrayList<>();
        Integer physicalId = extra == null ? patient : extra.getId();
        for (var input : inputs)
            input.archive(rows, physicalId, extra == null ? input.normalized() : extra.storedValue(), marked > 1);
        if (inputs.stream().anyMatch(input -> input.movedText() != null)) {
            var note = latest(dao, patient, COMMENT);
            String before = note == null ? null : note.getValue();
            String after = MachinePhoneInput.append(before, inputs);
            if (!Objects.equals(before, after)) {
                if (note == null) note = new DemographicExt(provider, patient, COMMENT, after);
                else note.setValue(after);
                dao.saveEntity(note);
                MachinePhoneInput.archiveNote(rows, Objects.requireNonNull(note.getId()), before, after, inputs);
            }
        }
        if (!rows.isEmpty()) SpringUtils.getBean(PhoneOriginalDao.class).save(rows, physicalId.toString());
    }
}
