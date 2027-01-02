/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors.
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
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.util.DrugPriceEstimate;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;

/**
 * Assembles {@link RxPrescribeViewModel} for {@code rx/prescribe.jsp} and {@code carlosrx/prescribe.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class RxPrescribeViewModelAssembler {

    public static final String REQUEST_ATTRIBUTE = "prescribeView";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final PartialDateDao partialDateDao;

    /**
     * Creates a new assembler with constructor-injected partial date access.
     *
     * @param partialDateDao PartialDateDao used by CARLOS Rx partial start and written dates
     */
    public RxPrescribeViewModelAssembler(PartialDateDao partialDateDao) {
        this.partialDateDao = partialDateDao;
    }

    /**
     * Populates {@value #REQUEST_ATTRIBUTE} on the request using the rendered card list already set on it.
     *
     * @param request current HTTP request holding {@code listRxDrugs} and optional {@code rxStageErrorKey}
     * @param carlosRx {@code true} for {@code carlosrx/prescribe.jsp}, {@code false} for {@code rx/prescribe.jsp}
     */
    @SuppressWarnings("unchecked")
    public void populate(HttpServletRequest request, boolean carlosRx) {
        Object attribute = request.getAttribute("listRxDrugs");
        List<RxPrescriptionData.Prescription> cards = attribute instanceof List<?> list
                ? (List<RxPrescriptionData.Prescription>) list
                : List.of();
        String stageErrorKey = request.getAttribute(RxStagedCards.STAGE_ERROR_KEY_ATTRIBUTE) instanceof String key
                ? key : "";
        request.setAttribute(REQUEST_ATTRIBUTE, assemble(request, cards, stageErrorKey, carlosRx));
    }

    /**
     * Builds an immutable {@link RxPrescribeViewModel} for the given staged prescription cards.
     *
     * @param request current HTTP request
     * @param listRxDrugs staged cards in render order
     * @param stageErrorKey optional resource bundle key when staging refused a card
     * @param carlosRx {@code true} for {@code carlosrx/prescribe.jsp}, {@code false} for {@code rx/prescribe.jsp}
     * @return immutable view model for the JSP fragment
     */
    public RxPrescribeViewModel assemble(HttpServletRequest request,
            List<RxPrescriptionData.Prescription> listRxDrugs, String stageErrorKey, boolean carlosRx) {
        CarlosProperties props = CarlosProperties.getInstance();
        String ctx = request.getContextPath();
        String actionPath = carlosRx ? "carlosrx" : "rx";
        String specialInstructionsUrl = ctx + "/" + actionPath + "/searchSpecialInstructions";
        String dxSearchUrl = ctx + "/dxCodeSearchICD9JSON";
        String instructionsSuggestUrl = ctx + "/" + actionPath + "/writeScriptSuggestInstructions";
        boolean autocompleteInstructions = props.isPropertyActive("AUTOCOMPLETE_RX_INSTRUCTIONS");
        boolean renalDosingEnabled = "yes".equals(props.getProperty("RENAL_DOSING_DS"));
        boolean ontarioLucEnabled = "ON".equals(props.getProperty("billregion"));

        List<RxPrescribeViewModel.CardView> cardViews = new ArrayList<>();
        if (listRxDrugs != null) {
            int total = listRxDrugs.size();
            for (int index = 0; index < total; index++) {
                RxPrescriptionData.Prescription rx = listRxDrugs.get(index);
                boolean isLast = index == total - 1;
                cardViews.add(buildCard(request, rx, carlosRx, isLast, specialInstructionsUrl, dxSearchUrl,
                        renalDosingEnabled, ontarioLucEnabled));
            }
        }
        return new RxPrescribeViewModel(
                carlosRx,
                List.copyOf(cardViews),
                Objects.toString(stageErrorKey, ""),
                autocompleteInstructions,
                instructionsSuggestUrl);
    }

    private RxPrescribeViewModel.CardView buildCard(HttpServletRequest request,
            RxPrescriptionData.Prescription rx, boolean carlosRx, boolean isLastInBatch,
            String specialInstructionsUrl, String dxSearchUrl,
            boolean renalDosingEnabled, boolean ontarioLucEnabled) {
        String rowId = Long.toString(rx.getRandomId());
        String instructions = rx.editableDirections();
        int instructionRows = instructions == null ? 1
                : Math.max(1, Math.min(4, instructions.trim().split("\\r\\n|\\r|\\n", -1).length));
        String specialInstruction = rx.getSpecialInstruction();
        boolean specInstPresent = specialInstruction != null
                && !"null".equalsIgnoreCase(specialInstruction)
                && !specialInstruction.trim().isEmpty();

        String startDate = carlosRx && partialDateDao != null
                ? Objects.toString(partialDateDao.getDatePartial(rx.getRxDate(), rx.getRxDateFormat()), "")
                : RxUtil.DateToString(rx.getRxDate(), "yyyy-MM-dd");
        String writtenDate = carlosRx && partialDateDao != null
                ? Objects.toString(partialDateDao.getDatePartial(rx.getWrittenDate(), rx.getWrittenDateFormat()), "")
                : RxUtil.DateToString(rx.getWrittenDate(), "yyyy-MM-dd");
        String lastRefillDate = RxUtil.DateToString(rx.getLastRefillDate(), "yyyy-MM-dd");
        String pickupDate = RxUtil.DateToString(rx.getPickupDate(), "yyyy-MM-dd");
        String pickupTime = RxUtil.DateToString(rx.getPickupTime(), "HH:mm");

        boolean customDrug = rx.usesCustomNameEditor();
        String customName = Objects.toString(rx.getCustomName(), "");
        String genericName = rx.getGenericName();
        if (genericName == null || genericName.isBlank() || "null".equalsIgnoreCase(genericName)) {
            genericName = "";
        }
        String drugPrescribed = Objects.toString(rx.getDrugPrescribed(), "");
        String drugName;
        if (customDrug) {
            drugName = customName;
        } else if (!drugPrescribed.isEmpty()) {
            drugName = drugPrescribed;
        } else {
            drugName = rx.getPrescribingName();
        }
        if (drugName == null || "null".equalsIgnoreCase(drugName)) {
            drugName = "";
        }

        String rawAtc = rx.getAtcCode();
        String atcCode = rawAtc == null || rawAtc.trim().isEmpty() ? "" : rawAtc;
        String atcTitle = atcCode.isEmpty() ? "" : "ATC: " + atcCode;
        String regionalIdentifier = Objects.toString(rx.getRegionalIdentifier(), "");
        String route = rx.getRoute();
        if (route == null || "null".equalsIgnoreCase(route)) {
            route = "";
        }
        String outsideProviderName = Objects.toString(rx.getOutsideProviderName(), "");
        String outsideProviderOhip = Objects.toString(rx.getOutsideProviderOhip(), "");
        boolean outsideProvider = !outsideProviderOhip.isBlank() || !outsideProviderName.isBlank();

        String drugForm = Objects.toString(rx.getDrugForm(), "");
        String drugFormList = rx.getDrugFormList();
        List<String> drugFormOptions = drugFormList != null && drugFormList.indexOf(',') != -1
                ? List.of(drugFormList.split(",")) : List.of();

        int drugReferenceId = carlosRx && rx.getDrugId() > 0 ? 0 : rx.getDrugReferenceId();
        String quantity = rx.getQuantity();
        String quantityText = Objects.toString(rx.getDispenseQuantityText(), "");
        String unitName = rx.getUnitName();
        String priceQuantity = DrugPriceEstimate.dispenseQuantity(quantity, unitName, drugForm);
        String quantityNotice = Objects.toString(StagedSigNoticeFormatter.notice(rx, request), "");
        String policyNotice = Objects.toString(StagedSigNoticeFormatter.initialPolicyNotice(rx, request), "");
        List<String> cardWarnings = rx.getPolicyViolations();
        String restoredPolicy = !rx.isCustomNote() && !rx.isUnchangedIssuedRenewal()
                && cardWarnings != null && !cardWarnings.isEmpty()
                ? String.join(" ", cardWarnings) : "";

        boolean discontinuedLatest = rx.isDiscontinuedLatest();
        String archivedReason = discontinuedLatest ? Objects.toString(rx.getLastArchReason(), "") : "";
        String archivedDate = discontinuedLatest ? Objects.toString(rx.getLastArchDate(), "") : "";

        Map<String, Object> init = new LinkedHashMap<>();
        init.put("rowId", rowId);
        init.put("drugName", drugName);
        init.put("atcCode", atcCode);
        init.put("din", regionalIdentifier);
        init.put("priceQuantity", priceQuantity);
        init.put("carriedDirections", rx.hasCarriedDirections());
        init.put("customDrug", customDrug);
        init.put("drugReferenceId", drugReferenceId);
        init.put("discontinuedLatest", discontinuedLatest);
        init.put("archivedReason", archivedReason);
        init.put("archivedDate", archivedDate);
        init.put("lastInBatch", isLastInBatch);
        init.put("specialInstructionsUrl", specialInstructionsUrl);
        init.put("dxSearchUrl", dxSearchUrl);
        init.put("renalDosingEnabled", renalDosingEnabled);
        init.put("ontarioLucEnabled", ontarioLucEnabled);
        init.put("carlosRx", carlosRx);

        String initJson;
        try {
            initJson = OBJECT_MAPPER.writeValueAsString(init);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize prescription card initialization metadata", e);
        }

        return new RxPrescribeViewModel.CardView(
                rowId,
                drugReferenceId,
                rx.isUnchangedIssuedRenewal(),
                rx.getCalculationSequence(),
                restoredPolicy,
                atcTitle,
                atcCode,
                regionalIdentifier,
                Objects.toString(rx.getDraftRevision(), ""),
                customDrug,
                rx.isCustomNote(),
                drugName,
                genericName,
                Objects.toString(instructions, ""),
                instructionRows,
                specInstPresent ? specialInstruction : "",
                specInstPresent,
                quantityText,
                priceQuantity,
                quantityNotice,
                policyNotice,
                Objects.toString(rx.getRecordedRepeat(), ""),
                Objects.toString(rx.getMethod(), ""),
                route,
                Objects.toString(rx.getFrequencyCode(), ""),
                Objects.toString(rx.getTakeMinString(), ""),
                Objects.toString(rx.getTakeMaxString(), ""),
                Objects.toString(rx.getDuration(), ""),
                Objects.toString(rx.getDurationUnit(), ""),
                rx.getPrn(),
                rx.getLongTerm(),
                rx.getShortTerm(),
                rx.getPastMed(),
                rx.getPatientCompliance(),
                rx.isNonAuthoritative(),
                rx.getNosubs(),
                startDate,
                rx.getStartDateUnknown(),
                lastRefillDate,
                writtenDate,
                Objects.toString(rx.getProtocol(), ""),
                pickupDate,
                pickupTime,
                Objects.toString(rx.getComment(), ""),
                Objects.toString(rx.getETreatmentType(), ""),
                Objects.toString(rx.getRxStatus(), ""),
                drugForm,
                drugFormOptions,
                outsideProvider,
                outsideProviderName,
                outsideProviderOhip,
                rx.getRefillDuration(),
                rx.getRefillQuantity(),
                Objects.toString(rx.getDispenseInterval(), ""),
                rx.getPendingSubmission() != null,
                rx.isFavoriteCourse(),
                rx.isFavoriteEndDateRequired(),
                RxUtil.DateToString(rx.getAuthoredFavoriteEndDate(), "yyyy-MM-dd"),
                renalDosingEnabled,
                ontarioLucEnabled,
                initJson);
    }
}
