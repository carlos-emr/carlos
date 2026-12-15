/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.phone.MachinePhoneInput;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.phone.PhoneWire;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicTo1;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Reconcile the two wire representations of a patient's cell and comment under the chart lock.
 * Only this patient's actual rows may supply a preimage. The manager still binds and validates
 * every submitted id and performs the writes in request order.
 */
final class RestPatientPhones {
    private static final String CELL = "demo_cell";
    private static final String COMMENT = "phoneComment";
    private static final String PREFERENCE = "phone_preference";
    private final List<DemographicExt> extras = new ArrayList<>();
    private final Map<String, DemographicExt> stored = new HashMap<>();
    private final Map<Integer, DemographicExt> byId = new HashMap<>();
    private final List<MachinePhoneInput> inputs = new ArrayList<>();
    private final Map<MachinePhoneInput, DemographicExt> owners = new java.util.IdentityHashMap<>();
    private final Demographic patient;
    private final String provider;
    private String beforeNotes;
    private DemographicExt notes;
    private int marked;

    RestPatientPhones(Demographic patient, String provider, List<DemographicExt> previous) {
        this.patient = patient;
        this.provider = provider;
        if (patient.getExtras() != null) extras.addAll(Arrays.asList(patient.getExtras()));
        for (var ext : previous) {
            if (!Objects.equals(ext.getDemographicNo(), patient.getDemographicNo())) continue;
            stored.put(ext.getKey(), ext);
            byId.put(ext.getId(), ext);
        }
    }

    void apply(Demographic old, DemographicTo1 sent) {
        var home = MachinePhoneInput.read("demographic", "phone", old.phoneAsNumber().stored(), sent.getPhone());
        var work = MachinePhoneInput.read("demographic", "phone2", old.phone2AsNumber().stored(), sent.getAlternativePhone());
        patient.applyPhoneUpdate(old, home.normalized(), work.normalized());
        inputs.add(home);
        inputs.add(work);
        var oldCell = stored.get(CELL);
        String top = sent.getCellPhone();
        boolean changedTop = top != null && !Objects.equals(top, oldCell == null ? "" : PhoneWire.shown(oldCell.getValue()));
        DemographicExt cell = null;
        var empty = new ArrayList<DemographicExt>();
        for (int i = 0; i < extras.size(); i++) {
            var row = extras.get(i);
            if (!PhoneFields.isContactKey("demographicExt", row.getKey())
                    && !COMMENT.equals(row.getKey()) && !PREFERENCE.equals(row.getKey())) continue;
            row.setDemographicNo(patient.getDemographicNo());
            var prior = original(row);
            String raw = sent.getExtras().get(i).getValue();
            if (COMMENT.equals(row.getKey()) || PREFERENCE.equals(row.getKey())) continue;
            boolean currentCell = CELL.equals(row.getKey()) && (oldCell == null || renamed(oldCell) || prior == oldCell);
            if (currentCell && changedTop) raw = top;
            var input = applyExtra(row, prior, raw);
            if (currentCell) cell = row;
            if (row.getId() == null && !input.changed()) empty.add(row);
        }
        extras.removeAll(empty);
        if (cell == null && top != null && (changedTop || oldCell != null && !renamed(oldCell))) {
            cell = newCompanion(CELL);
            applyExtra(cell, oldCell, top);
        }
        patient.setCellPhone(cell != null ? cell.getValue() : (oldCell != null && !renamed(oldCell) ? oldCell.getValue() : ""));
        notes = submitted(COMMENT);
        var oldComment = stored.get(COMMENT);
        String previousComment = oldComment == null || renamed(oldComment) ? null : oldComment.getValue();
        beforeNotes = notes == null ? previousComment : notes.getValue();
        String comment = sent.getPhoneComment();
        if (comment != null && !comment.equals(Objects.toString(previousComment, ""))) beforeNotes = comment;
        String after = MachinePhoneInput.append(beforeNotes, inputs);
        if (!Objects.equals(previousComment, after) || notes != null) {
            notes = companion(COMMENT);
            notes.setValue(after);
        }
        patient.setPhoneComment(after);
        var preference = submitted(PREFERENCE);
        var oldPreference = stored.get(PREFERENCE);
        if (preference == null && oldPreference != null && !renamed(oldPreference)) preference = oldPreference;
        String selected = preference == null ? null : preference.getValue();
        String desired = selected;
        for (var input : inputs) {
            String slot = input.field().key() == null
                    ? ("phone".equals(input.field().column()) ? "home" : "work")
                    : CELL.equals(input.field().key()) ? "cell" : null;
            if (slot == null) continue;
            if (input.marked()) {
                marked++;
                desired = slot;
            } else if (slot.equals(desired) && input.emptied()) desired = "";
        }
        if (marked > 1) desired = "";
        if (!Objects.equals(selected, desired) && (preference != null || !desired.isEmpty()))
            companion(PREFERENCE).setValue(desired);
        patient.setExtras(extras.toArray(DemographicExt[]::new));
    }

    private MachinePhoneInput applyExtra(DemographicExt row, DemographicExt prior, String raw) {
        var input = MachinePhoneInput.read("demographicExt", row.getKey(),
                prior == null ? null : prior.storedValue(), raw);
        if (!input.changed() && prior != null) row.keepStoredValue(prior);
        else row.setValue(input.normalized());
        inputs.add(input);
        owners.put(input, row);
        return input;
    }

    private DemographicExt submitted(String key) {
        var current = stored.get(key);
        DemographicExt last = null;
        DemographicExt lastNew = null;
        for (var extra : extras) {
            if (!key.equals(extra.getKey())) continue;
            if (current != null && current.getId() != null && current.getId().equals(extra.getId())) return extra;
            if (extra.getId() == null) lastNew = extra;
            last = extra;
        }
        if (current != null && current.getId() != null && !renamed(current)) {
            return lastNew;
        }
        return last;
    }

    private boolean renamed(DemographicExt previous) {
        for (var row : extras)
            if (previous.getId() != null && previous.getId().equals(row.getId())
                    && !Objects.equals(previous.getKey(), row.getKey())) return true;
        return false;
    }

    private DemographicExt original(DemographicExt row) {
        var prior = row.getId() == null ? stored.get(row.getKey()) : byId.get(row.getId());
        if (prior == null || !row.getKey().equals(prior.getKey())) return null;
        if (row.getId() == null) {
            if (renamed(prior) || extras.stream()
                    .anyMatch(other -> other != row && row.getKey().equals(other.getKey()))) return null;
            row.setId(prior.getId());
            row.setHidden(prior.isHidden());
        }
        if (row.getDateCreated() == null) row.setDateCreated(prior.getDateCreated());
        return prior;
    }

    private DemographicExt companion(String key) {
        var result = submitted(key);
        return result != null ? result : newCompanion(key);
    }

    private DemographicExt newCompanion(String key) {
        var result = new DemographicExt(provider, patient.getDemographicNo(), key, "");
        var current = stored.get(key);
        if (current != null && current.getId() != null && !renamed(current)) {
            result.setId(current.getId());
            result.setHidden(current.isHidden());
            result.setDateCreated(current.getDateCreated());
        } else {
            original(result);
        }
        extras.add(result);
        return result;
    }

    /** Called after IDENTITY inserts and before this same transaction commits. */
    void record() {
        List<PhoneOriginalRow> rows = new ArrayList<>();
        for (var input : inputs) {
            var owner = owners.get(input);
            String actual = owner != null ? owner.storedValue()
                    : "phone".equals(input.field().column()) ? patient.phoneAsNumber().stored()
                    : patient.phone2AsNumber().stored();
            input.archive(rows, owner == null ? patient.getDemographicNo() : owner.getId(), actual, marked > 1);
        }
        if (notes != null) MachinePhoneInput.archiveNote(rows, notes.getId(), beforeNotes, notes.getValue(), inputs);
        if (!rows.isEmpty()) SpringUtils.getBean(PhoneOriginalDao.class).save(rows, patient.getDemographicNo().toString());
    }
}
