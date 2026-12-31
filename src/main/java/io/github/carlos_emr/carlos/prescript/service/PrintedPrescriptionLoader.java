/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.service;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxPreviewSnapshot;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;

/**
 * Loads a saved prescription as it is printed. What it returns belongs to the request alone: the open cards and the
 * reprint of the patient in the session are neither read nor changed. The caller has checked the right to the patient.
 *
 * @since 2026-12-31
 */
@Service
public class PrintedPrescriptionLoader {

    private final PrescriptionDao prescriptions;

    public PrintedPrescriptionLoader(PrescriptionDao prescriptions) {
        this.prescriptions = prescriptions;
    }

    /** @return nothing if the patient has no prescription with this number, or if no drug is left on it */
    @Transactional(readOnly = true)
    public Optional<RxPreviewSnapshot> load(int demographicNo, int scriptNo) {
        Prescription prescription = prescriptions.find(scriptNo);
        // The drugs of another patient are not even read.
        if (prescription == null || !Objects.equals(prescription.getDemographicId(), demographicNo)) {
            return Optional.empty();
        }
        List<RxPrescriptionData.Prescription> drugs =
                new RxPrescriptionData().getPrescriptionsByScriptNo(scriptNo, demographicNo);
        if (drugs.isEmpty()) {
            return Optional.empty();
        }
        RxSessionBean printed = new RxSessionBean();
        printed.setDemographicNo(demographicNo);
        printed.setProviderNo(prescription.getProviderNo());
        // Every saved line, also the same drug twice. addStashItem would drop the second one and load the warnings.
        printed.getStashList().addAll(drugs);
        return Optional.of(new RxPreviewSnapshot(printed, Integer.toString(scriptNo), prescription.getComments()));
    }
}
