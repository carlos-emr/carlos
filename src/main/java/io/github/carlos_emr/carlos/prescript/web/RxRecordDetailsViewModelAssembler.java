/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026.
 * Extracted from WEB-INF/jsp/common/rxRecordDetails.jspf so the prescription
 * details fragment requires no scriptlets or SpringUtils lookups.
 */
package io.github.carlos_emr.carlos.prescript.web;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.managers.CodingSystemManager;
import io.github.carlos_emr.carlos.managers.PharmacyManager;
import io.github.carlos_emr.carlos.prescript.data.UniqueMedicationList;
import io.github.carlos_emr.carlos.rx.StaticScriptBean;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;

/**
 * Assembles an {@link RxRecordDetailsViewModel} from an authorized {@link Drug} record.
 *
 * @since 2027-01-01
 */
@Service
public class RxRecordDetailsViewModelAssembler {

    private final PartialDateDao partialDateDao;
    private final DrugReasonDao drugReasonDao;
    private final CodingSystemManager codingSystemManager;
    private final PharmacyManager pharmacyManager;
    private final ProviderDao providerDao;
    private final DemographicDao demographicDao;

    /**
     * Creates a new assembler with constructor-injected dependencies.
     *
     * @param partialDateDao PartialDateDao for partial Rx and written date precision
     * @param drugReasonDao DrugReasonDao for active problem codes linked to the drug
     * @param codingSystemManager CodingSystemManager for problem code descriptions
     * @param pharmacyManager PharmacyManager for preferred pharmacy lookup
     * @param providerDao ProviderDao for local prescriber names
     * @param demographicDao DemographicDao for patient display names
     */
    public RxRecordDetailsViewModelAssembler(PartialDateDao partialDateDao, DrugReasonDao drugReasonDao,
            CodingSystemManager codingSystemManager, PharmacyManager pharmacyManager,
            ProviderDao providerDao, DemographicDao demographicDao) {
        this.partialDateDao = partialDateDao;
        this.drugReasonDao = drugReasonDao;
        this.codingSystemManager = codingSystemManager;
        this.pharmacyManager = pharmacyManager;
        this.providerDao = providerDao;
        this.demographicDao = demographicDao;
    }

    /**
     * Builds the view model for a single reviewed prescription.
     *
     * @param loggedInInfo LoggedInInfo current authenticated caller
     * @param drug Drug authorized prescription entity
     * @return RxRecordDetailsViewModel raw display values for JSTL rendering
     */
    public RxRecordDetailsViewModel assemble(LoggedInInfo loggedInInfo, Drug drug) {
        Objects.requireNonNull(drug, "drug must not be null");
        SimpleDateFormat dateTimeFormatter = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        // A pick-up date saved without a time is stored at midnight and shows as the date alone, as on the static script.
        SimpleDateFormat dateOnlyFormatter = new SimpleDateFormat("yyyy-MM-dd");

        RxRecordDetailsViewModel.Builder builder = RxRecordDetailsViewModel.builder();
        builder.providerName = drug.getCdsCurrentness() == null
                ? providerDao.getProviderName(drug.getProviderNo())
                : (drug.getOutsideProviderName() == null ? "Unknown source prescriber" : drug.getOutsideProviderName());

        Demographic patient = demographicDao.getDemographic(String.valueOf(drug.getDemographicId()));
        builder.patientName = patient != null ? patient.getDisplayName() : "";

        builder.drugName = StringUtils.trimToEmpty(drug.getDrugName());
        if (hasValue(drug.getBrandName())) {
            builder.brandName = drug.getBrandName();
        }
        if (hasValue(drug.getCustomName())) {
            builder.customName = drug.getCustomName();
        }

        String precision = partialDateDao.getFormat(PartialDate.DRUGS, drug.getId(), PartialDate.DRUGS_STARTDATE);
        boolean partial = UniqueMedicationList.partialDate(precision);
        if (UniqueMedicationList.recordedStart(drug, partial) != null) {
            builder.rxDate = partialDateDao.getDatePartial(drug.getRxDate(), precision);
        }
        Date recordedEnd = UniqueMedicationList.recordedEnd(drug, partial);
        if (recordedEnd != null) {
            builder.rxEndDate = UtilDateUtilities.DateToString(recordedEnd);
            builder.uncertainDuration = UniqueMedicationList.uncertainDuration(drug);
        }
        if (UniqueMedicationList.recordedDate(drug.getWrittenDate()) != null) {
            builder.writtenDate = partialDateDao.getDatePartial(
                    drug.getWrittenDate(), PartialDate.DRUGS, drug.getId(), PartialDate.DRUGS_WRITTENDATE);
        }
        builder.createDate = drug.getCreateDate() != null ? dateTimeFormatter.format(drug.getCreateDate()) : "";

        PharmacyInfo pharmacy = drug.getPharmacyId() != null
                ? pharmacyManager.getPharmacy(loggedInInfo, drug.getPharmacyId())
                : null;
        builder.pharmacyName = pharmacy != null ? pharmacy.getName() : "";
        builder.atc = StringUtils.trimToEmpty(drug.getAtc());
        builder.din = StringUtils.trimToEmpty(drug.getRegionalIdentifier());
        builder.rxText = drug.getSpecial();
        builder.specialInstructions = drug.getSpecialInstruction();
        builder.dosage = drug.getDosageDisplay();
        builder.frequency = drug.getFreqCode();
        builder.duration = drug.getDuration();
        builder.durationUnit = drug.getDurUnit();
        builder.quantity = drug.getQuantity();
        builder.repeats = drug.getRepeat() != null ? String.valueOf(drug.getRepeat()) : "";
        builder.refillDuration = drug.getRefillDuration() != null ? String.valueOf(drug.getRefillDuration()) : "";
        builder.refillQuantity = drug.getRefillQuantity() != null ? String.valueOf(drug.getRefillQuantity()) : "";
        builder.dispenseInterval = drug.getDispenseInterval();
        builder.pickupDateTime = drug.getPickUpDateTime() != null
                ? (StaticScriptBean.hasPickupTime(drug.getPickUpDateTime()) ? dateTimeFormatter : dateOnlyFormatter)
                        .format(drug.getPickUpDateTime())
                : "";
        builder.unit = StringUtils.trimToEmpty(drug.getUnit());
        builder.method = StringUtils.trimToEmpty(drug.getMethod());
        builder.route = StringUtils.trimToEmpty(drug.getRoute());
        builder.drugForm = StringUtils.trimToEmpty(drug.getDrugForm());
        builder.strength = StringUtils.trimToEmpty(drug.getDosage());
        if (hasValue(drug.getUnitName())) {
            builder.unitName = StringUtils.trimToEmpty(drug.getUnitName());
        }

        builder.longTermKey = triStateKey(drug.getLongTerm());
        builder.shortTerm = drug.getShortTerm() != null ? String.valueOf(drug.getShortTerm()) : "";
        builder.pastMedKey = triStateKey(drug.getPastMed());
        builder.patientComplianceKey = triStateKey(drug.getPatientCompliance());
        builder.lastRefillDate = drug.getLastRefillDate() != null ? dateTimeFormatter.format(drug.getLastRefillDate()) : "";
        builder.eTreatmentType = StringUtils.trimToEmpty(drug.getETreatmentType());
        builder.rxStatus = StringUtils.trimToEmpty(drug.getRxStatus());

        builder.showOutsideProvider = drug.getOutsideProviderName() != null || drug.getOutsideProviderOhip() != null;
        builder.outsideProviderName = StringUtils.trimToEmpty(drug.getOutsideProviderName());
        builder.outsideProviderOhip = StringUtils.trimToEmpty(drug.getOutsideProviderOhip());

        builder.showArchived = drug.getArchivedDate() != null || drug.getArchivedReason() != null;
        builder.archivedDate = drug.getArchivedDate() != null ? dateTimeFormatter.format(drug.getArchivedDate()) : "";
        builder.archivedReason = StringUtils.trimToEmpty(drug.getArchivedReason());

        builder.protocol = StringUtils.trimToEmpty(drug.getProtocol());
        builder.priorRxProtocol = StringUtils.trimToEmpty(drug.getPriorRxProtocol());
        builder.cdsCurrentness = drug.getCdsCurrentness();
        builder.nonAuthoritative = drug.getCdsCurrentness() != null && drug.getNonAuthoritative() == null
                ? "Unknown"
                : Objects.toString(drug.isNonAuthoritative(), "");
        builder.noSubs = drug.getCdsCurrentness() != null && drug.getNoSubs() == null
                ? "Unknown"
                : Boolean.toString(drug.isNoSubs());
        builder.problemCodes = buildProblemCodes(drug.getId());
        builder.comment = drug.getComment();
        return builder.build();
    }

    private List<String> buildProblemCodes(Integer drugId) {
        List<DrugReason> drugReasonList = drugReasonDao.getReasonsForDrugID(drugId, true);
        if (drugReasonList == null || drugReasonList.isEmpty()) {
            return List.of();
        }
        List<String> codes = new ArrayList<>(drugReasonList.size());
        for (DrugReason dr : drugReasonList) {
            String codeSystem = dr.getCodingSystem();
            String code = dr.getCode();
            String codeDescription = codingSystemManager.getCodeDescription(codeSystem, code);
            if (codeDescription == null || codeDescription.isEmpty()) {
                codeDescription = dr.getComments();
            }
            StringBuilder line = new StringBuilder();
            if (codeDescription != null) {
                line.append(codeDescription);
            }
            if (codeSystem != null && !codeSystem.isEmpty() && code != null && !code.isEmpty()) {
                line.append(" (").append(codeSystem).append(':').append(code).append(')');
            }
            codes.add(line.toString());
        }
        return codes;
    }

    private static boolean hasValue(String value) {
        return value != null && !value.equalsIgnoreCase("null");
    }

    private static String triStateKey(Boolean value) {
        if (value == null) {
            return "WriteScript.msgUnset";
        }
        return value ? "WriteScript.msgYes" : "WriteScript.msgNo";
    }
}
