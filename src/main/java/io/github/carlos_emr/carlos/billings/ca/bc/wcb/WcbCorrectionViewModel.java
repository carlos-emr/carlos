/**
 * Copyright (c) 2001-2002. Andromedia. All Rights Reserved.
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
 * This software was written for
 * Andromedia, to be provided as
 * part of the OSCAR McMaster
 * EMR System
 * <p>
 * Modifications by CARLOS Contributors, 2026: rewritten from billingTeleplanCorrectionWCB.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.wcb;

import java.util.List;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.billings.ca.bc.administration.TeleplanCorrectionFormWCB;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillTransactionsViewModel;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillTypeFragmentViewModel;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData.BillingVisit;

/**
 * What the page that corrects a claim to WorkSafeBC shows.
 *
 * @param claim             the claim, its patient and its report
 * @param report            number of the report
 * @param physicians        who can bill
 * @param places            where a service can take place
 * @param refusals          why WorkSafeBC refused the claim
 * @param correctionVersion snapshot of the claim and report shown on the page
 * @param billTransactions  transaction history view model for {@code billTransactions.jsp}
 * @param billTypeFragment  status drop-down view model for {@code billType_frag.jsp}
 */
public record WcbCorrectionViewModel(TeleplanCorrectionFormWCB claim, int report, List<Physician> physicians,
                                     List<BillingVisit> places, List<String> refusals, String correctionVersion,
                                     BillTransactionsViewModel billTransactions,
                                     BillTypeFragmentViewModel billTypeFragment) {

    /** Allowed status codes offered in the billing type drop-down. */
    static final String[] STATUS_CHOICES = {"O", "P", "N", "B", "X", "T", "C", "D"};

    /** A physician who can bill. */
    public record Physician(String number, String lastName, String firstName) {
    }

    /** The report has an inactive physician, whom the list does not offer. */
    public boolean physicianMissing() {
        return physicians.stream().noneMatch(physician -> physician.number().equals(claim.getProviderNo()));
    }

    /** The report names a place that the list does not offer. */
    public boolean placeMissing() {
        return places.stream().noneMatch(place -> place.getVisitType().equals(StringUtils.defaultString(claim.getServiceLocation())));
    }

    /** The claim is the second one of its report. */
    public boolean extraFee() {
        return StringUtils.isNotBlank(claim.getBillingCode()) && claim.getBillingCode().equals(claim.getW_extrafeeitem())
                && !claim.getBillingCode().equals(claim.getW_feeitem());
    }

    /** A settled claim can only be read. */
    public boolean settled() {
        return "S".equals(claim.getStatus());
    }

    /** What the claim can be changed to, for {@code billType_frag.jsp}. */
    public String[] statusChoices() {
        return STATUS_CHOICES.clone();
    }
}
