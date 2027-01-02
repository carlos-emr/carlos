/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;

import io.github.carlos_emr.carlos.billing.CA.model.BillingDetail;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.entities.Billingmaster;

/** Snapshot of the legacy billing and billingdetail rows replaced by an ON or BC correction. */
public final class LegacyBillingCorrectionVersion {
    private LegacyBillingCorrectionVersion() {
    }

    /** Include in-place edits and same-day saves, even if the header date has not changed. */
    public static String of(Billing b, List<BillingDetail> details) {
        StringBuilder state = new StringBuilder();
        for (Object field : new Object[] {b.getId(), b.getStatus(), b.getTotal(), b.getContent(), b.getHin(), b.getDob(),
                b.getVisitType(), b.getVisitDate(), b.getClinicRefCode(), b.getProviderNo(), b.getUpdateDate()}) {
            appendField(state, field);
        }
        details.stream().sorted(Comparator.comparing(BillingDetail::getId, Comparator.nullsFirst(Comparator.naturalOrder())))
                .forEach(detail -> {
                    for (Object field : new Object[] {detail.getId(), detail.getStatus(), detail.getServiceCode(),
                            detail.getServiceDesc(), detail.getBillingAmount(), detail.getDiagnosticCode(),
                            detail.getAppointmentDate(), detail.getBillingUnit()}) {
                        appendField(state, field);
                    }
                });
        return digest(state);
    }

    /** BC Adjust Bill replaces claim fields, invoice fields and the latest notes. */
    public static String bcAdjustment(Billing bill, Billingmaster line, String correspondence, String message) {
        StringBuilder state = new StringBuilder();
        for (Object field : new Object[] {
                bill.getId(), bill.getDemographicNo(), bill.getBillingtype(), bill.getStatus(), bill.getBillingDate(),
                bill.getProviderNo(), bill.getProviderOhipNo(), bill.getUpdateDate(), bill.getUpdateTime(),
                bill.getTotal(), line.getBillingmasterNo(), line.getBillingNo(), line.getCreatedate(),
                line.getBillingstatus(), line.getDemographicNo(), line.getAppointmentNo(), line.getClaimcode(),
                line.getDatacenter(), line.getPayeeNo(), line.getPractitionerNo(), line.getPhn(),
                line.getNameVerify(), line.getDependentNum(), line.getBillingUnit(), line.getClarificationCode(),
                line.getAnatomicalArea(), line.getAfterHour(), line.getNewProgram(), line.getBillingCode(),
                line.getBillAmount(), line.getPaymentMode(), line.getServiceDate(), line.getServiceToDay(),
                line.getSubmissionCode(), line.getExtendedSubmissionCode(), line.getDxCode1(), line.getDxCode2(),
                line.getDxCode3(), line.getDxExpansion(), line.getServiceLocation(), line.getReferralFlag1(),
                line.getReferralNo1(), line.getReferralFlag2(), line.getReferralNo2(), line.getTimeCall(),
                line.getServiceStartTime(), line.getServiceEndTime(), line.getBirthDate(), line.getOfficeNumber(),
                line.getCorrespondenceCode(), line.getClaimComment(), line.getMvaClaimCode(), line.getIcbcClaimNo(),
                line.getOriginalClaim(), line.getFacilityNo(), line.getFacilitySubNo(), line.getFillerClaim(),
                line.getOinInsurerCode(), line.getOinRegistrationNo(), line.getOinBirthdate(), line.getOinFirstName(),
                line.getOinSecondName(), line.getOinSurname(), line.getOinSexCode(), line.getOinAddress(),
                line.getOinAddress2(), line.getOinAddress3(), line.getOinAddress4(), line.getOinPostalcode(),
                line.getPaymentMethod(), line.getWcbId(), correspondence, message}) {
            appendField(state, field);
        }
        return digest(state);
    }

    /** Native claim and report columns in the same order on display and under the save locks. */
    public static String bcWcbCorrection(List<?> fields) {
        StringBuilder state = new StringBuilder();
        for (Object field : fields) {
            appendField(state, field);
        }
        return digest(state);
    }

    private static String digest(StringBuilder state) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(state.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    /** Length-prefixed, so no field's text can be read as a boundary between two fields. */
    private static void appendField(StringBuilder state, Object field) {
        if (field == null) {
            state.append("-;");
            return;
        }
        // The persisted fields include JDBC dates and times. Their toInstant() is unsupported.
        // Keep the epoch milliseconds used by existing review forms.
        String text = field instanceof Date date ? Long.toString(date.getTime()) : field.toString();
        state.append(text.length()).append(':').append(text).append(';');
    }
}
