/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.inboxhub.display;

import java.util.Optional;

import io.github.carlos_emr.carlos.inboxhub.query.InboxhubQuery;

/**
 * The search of the inbox as its page sends it. What a request leaves out keeps the usual value of
 * {@link InboxhubQuery}; an empty status is a choice of its own and stands for every status.
 */
public record InboxhubSearchForm(Boolean viewMode, Boolean doc, Boolean lab, Boolean hrm, Boolean unmatched,
                                 Boolean acknowledgedToday, String abnormal, String searchAll, String searchProviderNo,
                                 String searchProviderName, String patientFirstName, String patientLastName,
                                 String patientHealthNumber, String status, String startDate, String endDate) {

    /** A new query, which the caller may complete. */
    public InboxhubQuery toQuery() {
        InboxhubQuery query = new InboxhubQuery();
        Optional.ofNullable(viewMode).ifPresent(query::setViewMode);
        Optional.ofNullable(doc).ifPresent(query::setDoc);
        Optional.ofNullable(lab).ifPresent(query::setLab);
        Optional.ofNullable(hrm).ifPresent(query::setHrm);
        Optional.ofNullable(unmatched).ifPresent(query::setUnmatched);
        Optional.ofNullable(acknowledgedToday).ifPresent(query::setAcknowledgedToday);
        Optional.ofNullable(abnormal).ifPresent(query::setAbnormal);
        Optional.ofNullable(searchAll).ifPresent(query::setSearchAll);
        Optional.ofNullable(searchProviderNo).ifPresent(query::setSearchProviderNo);
        Optional.ofNullable(searchProviderName).ifPresent(query::setSearchProviderName);
        Optional.ofNullable(patientFirstName).ifPresent(query::setPatientFirstName);
        Optional.ofNullable(patientLastName).ifPresent(query::setPatientLastName);
        Optional.ofNullable(patientHealthNumber).ifPresent(query::setPatientHealthNumber);
        Optional.ofNullable(status).ifPresent(query::setStatus);
        Optional.ofNullable(startDate).ifPresent(query::setStartDate);
        Optional.ofNullable(endDate).ifPresent(query::setEndDate);
        return query;
    }
}
