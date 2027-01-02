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
import java.util.Vector;

import jakarta.servlet.http.HttpServletRequest;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.prescript.data.RxCodesData;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.sig.ParsedSig;
import io.github.carlos_emr.carlos.prescript.util.LimitedUseCode;
import io.github.carlos_emr.carlos.prescript.util.LimitedUseLookup;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.DoseText;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Assembles {@link RxWriteScriptViewModel} for the retired legacy editor {@code WEB-INF/jsp/rx/WriteScript.jsp}.
 *
 * @since 2027-01-01
 */
public final class RxWriteScriptViewModelAssembler {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final Map<String, String> SEVERITY_LABELS = Map.of("1", "Mild", "2", "Moderate", "3", "Severe");
    private static final Map<String, String> SEVERITY_COLORS = Map.of("1", "yellow", "2", "orange", "3", "red");
    private static final Map<String, String> ONSET_LABELS = Map.of("1", "Immediate", "2", "Gradual", "3", "Slow");

    private RxWriteScriptViewModelAssembler() {
    }

    /**
     * Builds an immutable {@link RxWriteScriptViewModel} from the authorised Rx workspace and request.
     *
     * @param request current HTTP request
     * @param loggedInInfo authenticated caller
     * @param bean authorised {@link RxSessionBean}
     * @return immutable view model for {@code rx/WriteScript.jsp}
     */
    public static RxWriteScriptViewModel assemble(HttpServletRequest request, LoggedInInfo loggedInInfo,
            RxSessionBean bean) {
        RxWriteScriptForm thisForm = (RxWriteScriptForm) request.getAttribute("RxWriteScriptForm");
        if (thisForm == null) {
            thisForm = new RxWriteScriptForm();
            request.setAttribute("RxWriteScriptForm", thisForm);
        }
        RxPrescriptionData.Prescription stagedDose = null;
        ParsedSig stagedDirections = null;
        LegacySigPreviewService.LegacyEditorView legacyView = LegacySigPreviewService.legacyEditorView(null, null, request);
        boolean isCustom = true;
        String quan = "";
        Integer recordedRepeat = null;
        String atcCode = null;
        String randomId = "";
        String draftRevision = "";

        if (bean.getStashIndex() > -1) {
            RxPrescriptionData.Prescription rx = bean.getStashItem(bean.getStashIndex());
            stagedDose = rx;
            stagedDirections = RxUtil.readStoredDirections(rx);
            legacyView = LegacySigPreviewService.legacyEditorView(rx, stagedDirections, request);
            randomId = String.valueOf(rx.getRandomId());
            draftRevision = Objects.toString(rx.getDraftRevision(), "");
            thisForm.setDemographicNo(bean.getDemographicNo());
            thisForm.setRxDate(RxUtil.DateToString(rx.getRxDate(), "yyyy-MM-dd"));
            thisForm.setEndDate(RxUtil.DateToString(rx.getEndDate(), "yyyy-MM-dd"));
            String writtenDate = RxUtil.DateToString(rx.getWrittenDate(), "yyyy-MM-dd");
            thisForm.setWrittenDate(writtenDate.isEmpty() ? RxUtil.DateToString(RxUtil.Today(), "yyyy-MM-dd") : writtenDate);

            isCustom = rx.usesCustomNameEditor();
            if (!isCustom) {
                thisForm.setGenericName(rx.getGenericName());
                thisForm.setBrandName(rx.getBrandName());
                thisForm.setGCN_SEQNO(rx.getGCN_SEQNO());
                thisForm.setCustomName("");
            } else {
                thisForm.setGenericName("");
                thisForm.setBrandName("");
                thisForm.setGCN_SEQNO("0");
                thisForm.setCustomName(rx.getCustomName());
            }
            quan = Objects.toString(rx.getRecordedQuantity(), "");
            thisForm.setTakeMin(rx.getTakeMinString());
            thisForm.setTakeMax(rx.getTakeMaxString());
            thisForm.setFrequencyCode(rx.getFrequencyCode());
            thisForm.setDuration(rx.getDuration());
            thisForm.setDurationUnit(rx.getDurationUnit());
            thisForm.setQuantity(quan);
            thisForm.setDosage(rx.getDosage());
            recordedRepeat = rx.getRecordedRepeat();
            thisForm.setRepeat(rx.getRepeat());
            String lastRefill = RxUtil.DateToString(rx.getLastRefillDate(), "yyyy-MM-dd");
            thisForm.setLastRefillDate(StringUtils.isEmpty(lastRefill) ? "yyyy-mm-dd" : lastRefill);
            thisForm.setNosubs(rx.getNosubs());
            thisForm.setPrn(rx.getPrn());
            if (rx.getSpecial() == null || rx.getSpecial().length() < 6) {
                MiscUtils.getLogger().warn("The drug instructions passed to the display were blank or truncated");
            }
            thisForm.setSpecial(rx.getSpecial());
            thisForm.setLongTerm(rx.getLongTerm());
            thisForm.setPastMed(rx.getPastMed());
            thisForm.setShortTerm(rx.getShortTerm());
            thisForm.setDispenseInternal(rx.getDispenseInternal());
            thisForm.setPatientCompliance(rx.getPatientCompliance());
            thisForm.setAtcCode(rx.getAtcCode());
            thisForm.setRegionalIdentifier(rx.getRegionalIdentifier());
            thisForm.setUnit(rx.getUnit());
            thisForm.setUnitName(rx.getUnitName());
            thisForm.setMethod(rx.getMethod());
            thisForm.setRoute(rx.getRoute());
            thisForm.setCustomInstr(rx.getCustomInstr());
            thisForm.setOutsideProviderName(rx.getOutsideProviderName());
            thisForm.setOutsideProviderOhip(rx.getOutsideProviderOhip());
            atcCode = rx.getAtcCode();
        } else {
            isCustom = StringUtils.isAllBlank(thisForm.getBrandName(), thisForm.getGenericName());
        }

        RxPatientData.Patient patient = RxPatientData.getPatient(loggedInInfo, thisForm.getDemographicNo());
        String regionalIdentifier = Objects.toString(thisForm.getRegionalIdentifier(), "");
        int specialStringLen = thisForm.getSpecial() == null ? 0 : thisForm.getSpecial().length();

        String compString = buildCompString(request.getAttribute("components"));
        RxCodesData codesData = new RxCodesData();
        RxCodesData.FrequencyCode[] freq = codesData.getFrequencyCodes();
        String[] spec = codesData.getSpecialInstructions();

        String initialDailyMin = "";
        String initialDailyMax = "";
        String currentFreqCode = StringUtils.trimToEmpty(thisForm.getFrequencyCode());
        List<RxWriteScriptViewModel.FrequencyOption> frequencyOptions = new ArrayList<>(freq.length);
        List<String> freqMins = new ArrayList<>(freq.length);
        List<String> freqMaxs = new ArrayList<>(freq.length);
        for (RxCodesData.FrequencyCode code : freq) {
            String dMin = StringUtils.defaultString(code.getDailyMin());
            String dMax = StringUtils.defaultString(code.getDailyMax());
            if (currentFreqCode.equals(code.getFreqCode())) {
                initialDailyMin = dMin;
                initialDailyMax = dMax;
            }
            frequencyOptions.add(new RxWriteScriptViewModel.FrequencyOption(code.getFreqCode(), dMin, dMax));
            freqMins.add(dMin);
            freqMaxs.add(dMax);
        }

        LegacySigPreviewService.LegacyQuantityPreview initialPreview = LegacySigPreviewService.initialLegacyPreview(
                stagedDose,
                new LegacySigPreviewService.InitialPreviewInput(
                        thisForm.getTakeMin(), thisForm.getTakeMax(), thisForm.getFrequencyCode(),
                        initialDailyMin, initialDailyMax, thisForm.getDuration(), thisForm.getDurationUnit(),
                        thisForm.getUnit(), thisForm.getUnitName(), quan),
                request);
        boolean initialAutoQty = initialPreview.available()
                && !StringUtils.isEmpty(quan)
                && initialPreview.suggestedMaxText().equals(quan.trim());

        boolean hasPendingSubmission = false;
        List<RxWriteScriptViewModel.DraftToken> draftTokens = new ArrayList<>();
        List<RxWriteScriptViewModel.StashRow> stashRows = new ArrayList<>();
        String ctx = request.getContextPath();
        RxPrescriptionData.Prescription[] stash = bean.getStash();
        for (int i = 0; i < stash.length; i++) {
            RxPrescriptionData.Prescription card = stash[i];
            if (card.getPendingSubmission() != null) {
                hasPendingSubmission = true;
            }
            draftTokens.add(new RxWriteScriptViewModel.DraftToken(
                    card.getRandomId(), Objects.toString(card.getDraftRevision(), ""), card.getCalculationSequence()));
            String din = card.getRegionalIdentifier();
            String infoUrl = ctx + "/rx/drugInfo?GN=" + SafeEncode.forUriComponent(Objects.toString(card.getGenericName(), ""))
                    + (din != null && !din.isEmpty() && !"null".equals(din) && !"0".equals(din)
                            ? "&DIN=" + SafeEncode.forUriComponent(din) : "");
            stashRows.add(new RxWriteScriptViewModel.StashRow(
                    card.getRandomId(), Objects.toString(card.getDraftRevision(), ""), i == bean.getStashIndex(),
                    Objects.toString(card.getRxDisplay(), ""), card.isCustomNote(),
                    Objects.toString(card.getPrescribingName(), ""), Objects.toString(card.getGenericName(), ""),
                    Objects.toString(din, ""), infoUrl));
        }

        CarlosProperties props = CarlosProperties.getInstance();
        boolean billRegionOntario = "ON".equals(props.getProperty("billregion"));
        List<RxWriteScriptViewModel.LuCodeRow> luRows = new ArrayList<>();
        if (billRegionOntario) {
            ArrayList<LimitedUseCode> luList = LimitedUseLookup.getLUInfoForDin(regionalIdentifier);
            if (luList != null) {
                for (LimitedUseCode code : luList) {
                    luRows.add(new RxWriteScriptViewModel.LuCodeRow(code.getUseId(), code.getTxt()));
                }
            }
        }

        RxSessionBean.AllergyCheck allergyCheck = bean.checkProductAllergies(loggedInInfo, atcCode, regionalIdentifier);
        List<RxWriteScriptViewModel.AllergyWarning> warnings = new ArrayList<>();
        for (Allergy allergy : allergyCheck.warnings()) {
            warnings.add(new RxWriteScriptViewModel.AllergyWarning(
                    Objects.toString(allergy.getDescription(), ""),
                    Objects.toString(allergy.getReaction(), ""),
                    SEVERITY_LABELS.getOrDefault(allergy.getSeverityOfReaction(), "Unknown"),
                    SEVERITY_COLORS.getOrDefault(allergy.getSeverityOfReaction(), "red"),
                    ONSET_LABELS.getOrDefault(allergy.getOnsetOfReaction(), "Unknown")));
        }
        List<String> unchecked = new ArrayList<>();
        if (!allergyCheck.failed()) {
            for (Allergy allergy : allergyCheck.unchecked()) {
                unchecked.add(Objects.toString(allergy.getDescription(), ""));
            }
        }

        Map<String, Object> config = new LinkedHashMap<>();
        config.put("ctx", ctx);
        config.put("demographicNo", bean.getDemographicNo());
        config.put("atcCode", Objects.toString(atcCode, ""));
        config.put("freqMin", freqMins);
        config.put("freqMax", freqMaxs);
        config.put("first", specialStringLen != 0);
        config.put("method", Objects.toString(thisForm.getMethod(), ""));
        config.put("unit", Objects.toString(thisForm.getUnit(), ""));
        config.put("route", Objects.toString(thisForm.getRoute(), ""));
        config.put("frequencyCode", Objects.toString(thisForm.getFrequencyCode(), ""));
        config.put("durationUnit", Objects.toString(thisForm.getDurationUnit(), ""));
        config.put("renalDosingEnabled", "yes".equals(props.getProperty("RENAL_DOSING_DS")));

        String configJson;
        try {
            configJson = OBJECT_MAPPER.writeValueAsString(config);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize WriteScript configuration", e);
        }

        String encodedDin = SafeEncode.forUriComponent(regionalIdentifier);
        return new RxWriteScriptViewModel(
                bean.getDemographicNo(),
                patient == null ? "" : Objects.toString(patient.getFirstName(), ""),
                patient == null ? "" : Objects.toString(patient.getSurname(), ""),
                hasPendingSubmission,
                List.copyOf(draftTokens),
                randomId,
                draftRevision,
                isCustom,
                Objects.toString(thisForm.getGenericName(), ""),
                Objects.toString(thisForm.getBrandName(), ""),
                Objects.toString(thisForm.getCustomName(), ""),
                compString,
                regionalIdentifier,
                Objects.toString(thisForm.getAtcCode(), ""),
                Objects.toString(thisForm.getGCN_SEQNO(), ""),
                Objects.toString(thisForm.getDosage(), ""),
                Objects.toString(thisForm.getRxDate(), ""),
                Objects.toString(thisForm.getWrittenDate(), ""),
                Objects.toString(thisForm.getLastRefillDate(), ""),
                stagedDose != null && stagedDose.isFavoriteEndDateRequired(),
                stagedDose == null ? "" : RxUtil.DateToString(stagedDose.getAuthoredFavoriteEndDate(), "yyyy-MM-dd"),
                stagedDose == null ? "" : Objects.toString(DoseText.ofNumericText(stagedDose.getQuantity()), ""),
                stagedDose != null && stagedDose.isFavoriteCourse(),
                stagedDose == null ? "" : Objects.toString(stagedDose.getDuration(), ""),
                stagedDose == null ? "" : Objects.toString(stagedDose.getDurationUnit(), ""),
                Objects.toString(thisForm.getTakeMin(), ""),
                Objects.toString(thisForm.getTakeMax(), ""),
                stagedDose == null ? "" : Objects.toString(stagedDose.getExactTakeMin(), ""),
                stagedDose == null ? "" : Objects.toString(stagedDose.getExactTakeMax(), ""),
                stagedDose == null ? "" : StringUtils.defaultString(stagedDose.getDrugForm()),
                StringUtils.defaultString(thisForm.getUnit()),
                Objects.toString(legacyView.administrationUnit(), ""),
                Integer.toString(stagedDirections == null ? 1 : stagedDirections.suggestionSites()),
                Boolean.toString(stagedDirections != null && stagedDirections.calendarDependent()),
                Boolean.toString(legacyView.canRedrawFromFields()),
                stagedDirections == null ? "" : Objects.toString(stagedDirections.pairedPlace(), ""),
                thisForm.getPrn(),
                Objects.toString(thisForm.getDuration(), ""),
                Objects.toString(thisForm.getDurationUnit(), ""),
                stagedDose != null && stagedDose.isFavoriteCourse() && StringUtils.isEmpty(stagedDose.getDurationUnit()),
                Objects.toString(thisForm.getQuantity(), ""),
                initialAutoQty,
                Objects.toString(thisForm.getUnitName(), ""),
                initialPreview.available() ? initialPreview.suggestedMinText() : "",
                initialPreview.available() ? initialPreview.suggestedMaxText() : "",
                Objects.toString(initialPreview.quantityNotice(), ""),
                Objects.toString(recordedRepeat, ""),
                thisForm.getNosubs(),
                thisForm.getLongTerm() == null ? "" : thisForm.getLongTerm().toString(),
                thisForm.getPastMed() == null ? "" : thisForm.getPastMed().toString(),
                thisForm.getPatientCompliance() == null ? "" : thisForm.getPatientCompliance().toString(),
                String.valueOf(thisForm.getDispenseInternal()),
                String.valueOf(thisForm.getShortTerm()),
                thisForm.getCustomInstr(),
                Objects.toString(thisForm.getSpecial(), ""),
                Objects.toString(thisForm.getOutsideProviderName(), ""),
                Objects.toString(thisForm.getOutsideProviderOhip(), ""),
                "yes".equals(props.getProperty("SHOW_ODB_LINK")),
                "http://216.176.50.202/formulary/SearchServlet?sort=genericName&section=1&pcg=%25&manufacturerID=%25&keywords="
                        + encodedDin + "&searchType=drugID&Search=Search&phrase=exact",
                billRegionOntario,
                "https://www.healthinfo.moh.gov.on.ca/formulary/SearchServlet?searchType=drugID&keywords=" + encodedDin,
                List.copyOf(luRows),
                List.copyOf(frequencyOptions),
                spec == null ? List.of() : List.of(spec),
                List.copyOf(warnings),
                allergyCheck.failed(),
                List.copyOf(unchecked),
                List.copyOf(stashRows),
                configJson);
    }

    private static String buildCompString(Object attribute) {
        if (!(attribute instanceof Vector<?> comps)) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Object item : comps) {
            if (item instanceof RxDrugData.DrugMonograph.DrugComponent dc) {
                sb.append(dc.name).append(' ').append(dc.strength).append(' ').append(dc.unit).append('\n');
            }
        }
        return sb.toString();
    }
}
