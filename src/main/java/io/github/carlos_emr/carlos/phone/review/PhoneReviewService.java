/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.review;

import java.util.HashMap;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.ListName;
import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.Query;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Collects the pages of the review with the rows that a user may see, and remembers what was seen. */
@Service
public class PhoneReviewService {

    private static final String DEMOGRAPHIC = "_demographic";

    private final SecurityInfoManager rights;
    private final PhoneReviewDao reviews;
    private final ClinicDAO clinics;

    public PhoneReviewService(SecurityInfoManager rights, PhoneReviewDao reviews, ClinicDAO clinics) {
        this.rights = rights;
        this.reviews = reviews;
        this.clinics = clinics;
    }

    public boolean mayChange(LoggedInInfo user) {
        return rights.hasPrivilege(user, "_admin", SecurityInfoManager.WRITE, null);
    }

    /** @param write whether the user may change what the page shows */
    public PhoneReviewViewModel page(LoggedInInfo user, Query query, boolean write) {
        // The same chart can stand in many groups and in the history: each is decided once for this page.
        Map<String, Boolean> decisions = new HashMap<>();
        return reviews.page(query, write, rights.hasPrivilegeReadOnly(user, DEMOGRAPHIC, SecurityInfoManager.READ, null),
                patient -> decisions.computeIfAbsent(patient, chart ->
                        rights.hasPrivilegeReadOnly(user, DEMOGRAPHIC, SecurityInfoManager.READ, chart)
                                && rights.isAllowedAccessToPatientRecord(user, Integer.valueOf(chart))),
                write ? managedClinic(query) : null);
    }

    /** The clinic that the administration can edit, if the page is about a clinic. */
    private String managedClinic(Query query) {
        if (!"clinic".equals(query.table()) || query.record() == null || Integer.parseInt(query.record()) <= 0) {
            return null;
        }
        Clinic clinic = clinics.getClinic();
        return clinic == null || clinic.getId() == null ? null : clinic.getId().toString();
    }

    /** @param through the highest number of the list that was shown */
    @Transactional
    public void markSeen(ListName list, long through) {
        reviews.markSeen(list, through);
    }
}
