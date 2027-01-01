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
import java.util.Optional;
import java.util.Properties;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingStatusTypesDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanC12;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MspErrorCodes;
import io.github.carlos_emr.carlos.billings.ca.bc.administration.TeleplanCorrectionFormWCB;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillTransactionsViewModel;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillTransactionsViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillTypeFragmentViewModel;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData.BillingVisit;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.service.LegacyBillingCorrectionVersion;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Reads a claim to WorkSafeBC for the page that corrects it.
 *
 * @since 2026-12-31
 */
@Component
public class WcbCorrectionLoader {

    /** Where the query of the claim has the number of the report. */
    private static final int REPORT = 61;

    private final BillingmasterDAO claims;
    private final ProviderDao providers;
    private final BillingBCDao places;
    private final TeleplanC12Dao refusals;
    private final BillingStatusTypesDao statusTypes;
    private final BillTransactionsViewModelAssembler billTransactions;

    @Autowired
    public WcbCorrectionLoader(@Qualifier("billingmasterDAO") BillingmasterDAO claims, ProviderDao providers, BillingBCDao places,
            TeleplanC12Dao refusals, BillingStatusTypesDao statusTypes, BillTransactionsViewModelAssembler billTransactions) {
        this.claims = claims;
        this.providers = providers;
        this.places = places;
        this.refusals = refusals;
        this.statusTypes = statusTypes;
        this.billTransactions = billTransactions;
    }

    /**
     * Compatibility constructor for callers that only inspect the correction version.
     */
    WcbCorrectionLoader(BillingmasterDAO claims, ProviderDao providers, BillingBCDao places, TeleplanC12Dao refusals) {
        this(claims, providers, places, refusals, null, null);
    }

    /** @return empty if the claim has no report, or more than one */
    public Optional<WcbCorrectionViewModel> find(int claim) {
        return find(claim, null);
    }

    /**
     * Reads a claim to WorkSafeBC together with its billing type drop-down and transaction history.
     *
     * @param claim int billingmaster claim number
     * @param user  LoggedInInfo current signed-in user for transaction history authorization
     * @return Optional<WcbCorrectionViewModel> empty if the claim has no report, or more than one
     */
    public Optional<WcbCorrectionViewModel> find(int claim, LoggedInInfo user) {
        List<Object[]> rows = claims.select_user_bill_report_wcb(claim);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        TeleplanCorrectionFormWCB shown = new TeleplanCorrectionFormWCB(rows);
        int reportId = ((Number) rows.getFirst()[REPORT]).intValue();
        BillTransactionsViewModel transactions = (billTransactions == null || user == null)
                ? BillTransactionsViewModel.unauthorized()
                : billTransactions.forBillNo(shown.getBillingNo(), user);
        BillTypeFragmentViewModel billTypeFragment = statusTypes == null
                ? BillTypeFragmentViewModel.empty(shown.getStatus())
                : BillTypeFragmentViewModel.from(statusTypes, shown.getStatus(), WcbCorrectionViewModel.STATUS_CHOICES);
        return Optional.of(new WcbCorrectionViewModel(shown, reportId, physicians(),
                places.findBillingVisits("BC").stream().map(BillingVisit::new).toList(), refusals(claim),
                LegacyBillingCorrectionVersion.bcWcbCorrection(shown, reportId), transactions, billTypeFragment));
    }

    private List<WcbCorrectionViewModel.Physician> physicians() {
        return providers.getActiveProviders().stream().filter(provider -> StringUtils.isNotEmpty(provider.getOhipNo()))
                .map(provider -> new WcbCorrectionViewModel.Physician(provider.getProviderNo(), provider.getLastName(), provider.getFirstName()))
                .toList();
    }

    private List<String> refusals(int claim) {
        Properties texts = new MspErrorCodes();
        return refusals.select_c12_record("O", Integer.toString(claim)).stream()
                .flatMap(refusal -> codes(refusal).filter(code -> code != null && StringUtils.isNotBlank(texts.getProperty(code)))
                        .map(code -> refusal.getDataSeq() + " " + code + " - " + texts.getProperty(code)))
                .toList();
    }

    private static Stream<String> codes(TeleplanC12 refusal) {
        return Stream.of(refusal.getExp1(), refusal.getExp2(), refusal.getExp3(), refusal.getExp4(), refusal.getExp5(),
                refusal.getExp6(), refusal.getExp7());
    }
}
