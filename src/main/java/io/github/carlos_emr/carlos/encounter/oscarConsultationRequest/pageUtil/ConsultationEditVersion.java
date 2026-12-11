/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.util.Comparator;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestExtDao;
import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequestExt;
import org.apache.commons.codec.digest.DigestUtils;

/** Identifies the stored consultation, extension fields and active attachments an edit form can replace. */
public final class ConsultationEditVersion {
    public static final String PARAMETER = "consultationVersion";

    private ConsultationEditVersion() { }

    /**
     * Computes the version of the consultation and all active relationships in the caller's transaction.
     *
     * @param request ConsultationRequest the stored consultation
     * @param extras ConsultationRequestExtDao the consultation extension store
     * @param attachments ConsultDocsDao the consultation relationship store
     * @return String the fingerprint of the current editable state
     */
    public static String current(ConsultationRequest request, ConsultationRequestExtDao extras, ConsultDocsDao attachments) {
        return of(request, extras.getConsultationRequestExts(request.getId()), attachments.findByRequestId(request.getId()));
    }

    static String of(ConsultationRequest request, List<ConsultationRequestExt> extras, List<ConsultDocs> attachments) {
        // Legacy lastUpdateDate is nullable and second-precision. Include the stored fields so a
        // fax or response status change in the same second is still visible to the comparison.
        StringBuilder state = new StringBuilder();
        append(state, request.getId(), request.getDemographicId(), request.getLastUpdateDate(),
                request.getReferralDate(), request.getServiceId(), request.getSpecialistId(), request.getDemographicContactId(),
                request.getSignatureImg(), request.getProviderNo(), request.getLetterheadName(), request.getLetterheadAddress(),
                request.getLetterheadPhone(), request.getLetterheadFax(), request.getAppointmentDate(), request.getAppointmentTime(),
                request.getReasonForReferral(), request.getClinicalInfo(), request.getCurrentMeds(), request.getAllergies(),
                request.getStatus(), request.getStatusText(), request.getSendTo(), request.getConcurrentProblems(),
                request.getUrgency(), request.getAppointmentInstructions(), request.getSiteName(), request.isPatientWillBook(),
                request.getFollowUpDate(), extras.size());
        extras.stream().sorted(Comparator.comparing(ConsultationRequestExt::getId)).forEach(
                e -> append(state, e.getId(), e.getKey(), e.getValue()));
        append(state, attachments.size());
        attachments.stream().sorted(Comparator.comparing(ConsultDocs::getId)).forEach(
                a -> append(state, a.getId(), a.getDocType(), a.getLabType(), a.getDocumentNo()));
        return DigestUtils.sha256Hex(state.toString());
    }

    private static void append(StringBuilder state, Object... values) {
        for (Object value : values) {
            if (value == null) {
                state.append("-1:");
            } else {
                String field = value instanceof Date date ? Long.toString(date.getTime()) : value.toString();
                state.append(field.length()).append(':').append(field);
            }
        }
    }
}
