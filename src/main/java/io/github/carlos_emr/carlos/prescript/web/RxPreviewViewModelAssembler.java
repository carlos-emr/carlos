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
package io.github.carlos_emr.carlos.prescript.web;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.ISO36612;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.data.RxProviderData;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxPreviewSnapshot;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxReprintWorkspace;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.service.RxPharmacyService;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.providers.data.ProSignatureData;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.web.PrescriptionQrCodeUIBean;

/**
 * Assembles {@link RxPreviewViewModel} for {@code rx/Preview2.jsp} and {@code carlosrx/Preview2.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class RxPreviewViewModelAssembler {

    private final DemographicManager demographicManager;
    private final RxPharmacyService pharmacyService;
    private final UserPropertyDAO userPropertyDAO;

    /**
     * Creates a new assembler with constructor-injected dependencies.
     *
     * @param demographicManager DemographicManager for First Nations band extension lookups
     * @param pharmacyService RxPharmacyService for destination pharmacy details
     * @param userPropertyDAO UserPropertyDAO for provider print preferences
     */
    public RxPreviewViewModelAssembler(DemographicManager demographicManager,
            RxPharmacyService pharmacyService, UserPropertyDAO userPropertyDAO) {
        this.demographicManager = demographicManager;
        this.pharmacyService = pharmacyService;
        this.userPropertyDAO = userPropertyDAO;
    }

    /**
     * Result of preparing a prescription preview.
     *
     * @param viewModel assembled model when rendering should proceed
     * @param errorStatus optional HTTP error status when reprint details are incomplete
     * @param errorMessage optional fixed error message when {@code errorStatus} is set
     */
    public record AssemblyResult(RxPreviewViewModel viewModel, Integer errorStatus, String errorMessage) {
    }

    /**
     * Builds the preview view model for the resolved workspace or persisted snapshot.
     *
     * @param request current HTTP request
     * @param loggedInInfo authenticated caller
     * @param activeBean authorised {@link RxSessionBean} for the patient
     * @param previewSnapshot persisted snapshot when a {@code scriptId} was requested, or {@code null}
     * @param carlosRx {@code true} for CARLOS Rx, {@code false} for classic Rx
     * @return assembly result containing either the view model or an error status
     */
    public AssemblyResult assemble(HttpServletRequest request, LoggedInInfo loggedInInfo,
            RxSessionBean activeBean, RxPreviewSnapshot previewSnapshot, boolean carlosRx) {
        HttpSession session = request.getSession(false);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        RxSessionBean bean = activeBean;
        Date rxDate = carlosRx ? null : RxUtil.Today();
        RxReprintWorkspace.Entry reprintEntry = previewSnapshot == null && session != null
                ? RxReprintWorkspace.findForRequest(request, session, bean.getDemographicNo())
                : null;
        String rePrint;
        if (previewSnapshot != null) {
            rePrint = "true".equals(request.getParameter("rePrint")) ? "true" : "";
        } else {
            rePrint = reprintEntry != null ? "true" : "";
        }
        boolean isReprint = "true".equalsIgnoreCase(rePrint);

        String reprintedBy = "";
        if (carlosRx) {
            reprintedBy = RxReprintWorkspace.reprintedBy(loggedInInfo);
            if (isReprint && reprintedBy.isEmpty()) {
                return new AssemblyResult(null, 500, "Incomplete prescription reprint details");
            }
        } else if (session != null && session.getAttribute("user") instanceof String userNo) {
            reprintedBy = Objects.toString(ProviderData.getProviderName(userNo), "");
        }

        String signingProvider;
        RxProviderData.Provider provider;
        if (previewSnapshot != null || reprintEntry != null) {
            bean = previewSnapshot != null ? previewSnapshot.bean() : reprintEntry.bean();
            signingProvider = bean.getStashItem(0).getProviderNo();
            if (!carlosRx) {
                rxDate = bean.getStashItem(0).getRxDate();
            }
            provider = new RxProviderData().getProvider(signingProvider);
        } else {
            signingProvider = bean.getProviderNo();
            provider = new RxProviderData().getProvider(signingProvider);
            if (!carlosRx) {
                for (int idx = 0; idx < bean.getStashSize(); idx++) {
                    Date candidate = bean.getStashItem(idx).getRxDate();
                    if (candidate != null && candidate.after(rxDate)) {
                        rxDate = candidate;
                    }
                }
            }
        }

        boolean hasVoidedOrder = carlosRx && Arrays.stream(bean.getStash())
                .anyMatch(RxPrescriptionData.Prescription::isVoidedOrSuperseded);
        if (carlosRx) {
            for (int idx = 0; idx < bean.getStashSize(); idx++) {
                Date candidate = bean.getStashItem(idx).getRxDate();
                if (candidate != null && (rxDate == null || candidate.after(rxDate))) {
                    rxDate = candidate;
                }
            }
        }

        RxPatientData.Patient patient = RxPatientData.getPatient(loggedInInfo, bean.getDemographicNo());
        String patientAddress = Objects.toString(patient.getAddress(), "");
        String patientCity = Objects.toString(patient.getCity(), "");
        String patientProvince = patient.getProvince() == null ? "" : ISO36612.forAddress(patient.getProvince());
        String patientPostal = Objects.toString(patient.getPostal(), "");
        String patientPhone = Objects.toString(patient.getPhone(), "");
        String patientHin = Objects.toString(patient.getHin(), "");
        String patientDobStr = RxUtil.DateToString(patient.getDOB(), "MMM d, yyyy");
        int check = (!patientCity.trim().isEmpty() ? 1 : 0) | (!patientProvince.trim().isEmpty() ? 2 : 0);
        String patientCityPostal = String.format("%s%s%s %s",
                patientCity,
                check == 3 ? ", " : check == 2 ? "" : " ",
                patientProvince,
                patientPostal);

        ProSignatureData sig = new ProSignatureData();
        String doctorName = sig.hasSignature(signingProvider)
                ? sig.getSignature(signingProvider)
                : provider.getFirstName() + ' ' + provider.getSurname();
        String pracNo = Objects.toString(provider.getPractitionerNo(), "");
        String clinicDisplayName = Objects.toString(provider.getClinicName(), "").replaceAll("\\(\\d{6}\\)", "");
        String clinicTitleHidden = (clinicDisplayName + "\n"
                + Objects.toString(provider.getClinicAddress(), "") + "\n"
                + Objects.toString(provider.getClinicCity(), "") + "   "
                + Objects.toString(provider.getClinicPostal(), ""));

        String infirmaryAddress = resolveAttributeString(request, session, "infirmaryView_programAddress");
        UserProperty phoneProp = userPropertyDAO.getProp(provider.getProviderNo(), "rxPhone");
        UserProperty faxProp = userPropertyDAO.getProp(provider.getProviderNo(), "faxnumber");
        String clinicPhone;
        String clinicFax;
        if (infirmaryAddress.isEmpty()) {
            clinicPhone = Objects.toString(provider.getClinicPhone(), "");
            clinicFax = Objects.toString(provider.getClinicFax(), "");
        } else {
            clinicPhone = resolveAttributeString(request, session, "infirmaryView_programTel");
            clinicFax = resolveAttributeString(request, session, "infirmaryView_programFax");
        }
        if (phoneProp != null && phoneProp.getValue() != null && !phoneProp.getValue().isEmpty()) {
            clinicPhone = phoneProp.getValue();
        }
        if (faxProp != null && faxProp.getValue() != null && !faxProp.getValue().isEmpty()) {
            clinicFax = faxProp.getValue();
        }

        CarlosProperties props = CarlosProperties.getInstance();
        String bandNumber = resolveBandNumber(props, loggedInInfo, bean.getDemographicNo());
        String pharmacyId = Objects.toString(request.getParameter("pharmacyId"), "");
        String pharmaFax = "";
        String pharmaName = "";
        if (!pharmacyId.isBlank() && !"null".equalsIgnoreCase(pharmacyId)) {
            PharmacyInfo pharmacy = pharmacyService.getPharmacy(pharmacyId);
            if (pharmacy != null) {
                pharmaFax = Objects.toString(pharmacy.getFax(), "");
                pharmaName = Objects.toString(pharmacy.getName(), "");
            }
        }

        UserProperty showDobProp = userPropertyDAO.getProp(signingProvider, UserProperty.RX_SHOW_PATIENT_DOB);
        boolean showPatientDob = showDobProp != null && "yes".equalsIgnoreCase(showDobProp.getValue());

        boolean hasRxStampSignature = hasStampSignature(signingProvider);
        String signatureId = "";
        String ctx = request.getContextPath();
        String signatureUrl = ctx + "/images/1x1.gif";
        if (bean.getStashSize() > 0 && bean.getStashItem(0).getDigitalSignatureId() != null) {
            Integer storedId = bean.getStashItem(0).getDigitalSignatureId();
            signatureId = String.valueOf(storedId);
            signatureUrl = ctx + "/imageRenderingServlet?source=signature_stored&digitalSignatureId=" + storedId;
        } else if (previewSnapshot == null && !isReprint && hasRxStampSignature) {
            signatureUrl = ctx + "/provider/providerSignatureImage?providerNo=" + SafeEncode.forUriComponent(signingProvider);
        }

        String scriptId = bean.getStashSize() > 0 ? Objects.toString(bean.getStashItem(0).getScript_no(), "") : "";
        boolean qrEnabled = PrescriptionQrCodeUIBean.isPrescriptionQrCodeEnabledForProvider(providerNo);
        List<RxPreviewViewModel.MedicationLine> medications = new ArrayList<>();
        StringBuilder strRx = new StringBuilder();
        StringBuilder strRxNoNewLines = new StringBuilder();
        int stashSize = bean.getStashSize();
        for (int i = 0; i < stashSize; i++) {
            RxPrescriptionData.Prescription rx = bean.getStashItem(i);
            boolean lastDrug = i == stashSize - 1;
            String rawOutLine = Objects.toString(rx.getFullOutLine(), "");
            boolean error = rawOutLine.length() <= 6;
            List<String> lines = List.of(rawOutLine.split(";", -1));
            boolean showQr = lastDrug && !hasVoidedOrder && qrEnabled;
            String encodedScriptId = SafeEncode.forUriComponent(scriptId);
            String qrUrl = ctx + "/contentRenderingServlet/prescription_qr_code_" + encodedScriptId
                    + ".png?source=prescriptionQrCode&prescriptionId=" + encodedScriptId;
            medications.add(new RxPreviewViewModel.MedicationLine(rawOutLine, lines, error, lastDrug, showQr, qrUrl));
            strRx.append(rawOutLine).append(";;");
            strRxNoNewLines.append(rawOutLine.replace(";", " ")).append('\n');
        }
        String rxForPdf = strRx.toString().replace(";", System.getProperty("line.separator"));
        String historyComment = "";
        if (hasVoidedOrder) {
            historyComment = previewSnapshot != null
                    ? Objects.toString(previewSnapshot.comment(), "")
                    : (reprintEntry != null ? Objects.toString(reprintEntry.comment(), "") : "");
        }
        RxPrescriptionData.Prescription first = stashSize > 0 ? bean.getStashItem(0) : null;
        String originalPrintDate = first == null ? "" : Objects.toString(first.getPrintDate(), "");
        int numPrints = first == null ? 0 : first.getNumPrints();

        RxPreviewViewModel model = new RxPreviewViewModel(
                carlosRx,
                bean.getDemographicNo(),
                scriptId,
                previewSnapshot == null ? "" : Objects.toString(previewSnapshot.printReview(), ""),
                RxUtil.DateToString(rxDate, "MMMM d, yyyy", request.getLocale()),
                RxUtil.DateToString(rxDate, "MMMM d, yyyy"),
                Objects.toString(patient.getFirstName(), ""),
                Objects.toString(patient.getSurname(), ""),
                patientDobStr,
                showPatientDob,
                patientAddress,
                patientCityPostal,
                patientPhone,
                patientHin,
                !"false".equals(props.getProperty("showRxHin", "")),
                "true".equals(props.getProperty("showRxBandNumber")),
                bandNumber,
                Objects.toString(doctorName, ""),
                pracNo,
                clinicDisplayName,
                Objects.toString(provider.getClinicAddress(), ""),
                Objects.toString(provider.getClinicCity(), ""),
                Objects.toString(provider.getClinicProvince(), ""),
                Objects.toString(provider.getClinicPostal(), ""),
                clinicTitleHidden,
                clinicPhone,
                clinicFax,
                carlosRx ? (infirmaryAddress.isEmpty() ? Objects.toString(provider.getClinicFax(), "") : clinicFax) : "",
                "yes".equals(props.getProperty("RXFAX")),
                infirmaryAddress,
                pharmacyId,
                pharmaFax,
                pharmaName,
                hasVoidedOrder,
                historyComment,
                isReprint && first != null && (!carlosRx || !hasVoidedOrder),
                reprintedBy,
                originalPrintDate,
                numPrints,
                signatureId,
                signatureUrl,
                List.copyOf(medications),
                rxForPdf,
                strRxNoNewLines.toString(),
                parseFooterRows(props.getProperty("RX_FOOTER")),
                Objects.toString(props.getProperty("FORMS_PROMOTEXT"), ""),
                Objects.toString(props.getProperty("DEFAULT_FAX_COVERPAGE_COMMENT", ""), ""),
                isReprint ? "rePrint" : "print");
        return new AssemblyResult(model, null, null);
    }

    private String resolveBandNumber(CarlosProperties props, LoggedInInfo loggedInInfo, int demographicNo) {
        if (!"true".equalsIgnoreCase(props.getProperty("FIRST_NATIONS_MODULE"))) {
            return "";
        }
        String bandNumber = extValue(loggedInInfo, demographicNo, "statusNum");
        if (!bandNumber.isEmpty()) {
            return bandNumber;
        }
        String bandName = extValue(loggedInInfo, demographicNo, "fNationCom");
        String bandFamily = extValue(loggedInInfo, demographicNo, "fNationFamilyNumber");
        String bandFamilyPosition = extValue(loggedInInfo, demographicNo, "fNationFamilyPosition");
        StringBuilder combined = new StringBuilder();
        if (!bandName.isEmpty()) {
            combined.append(bandName);
        }
        if (!bandFamily.isEmpty()) {
            combined.append('-').append(bandFamily);
        }
        if (!bandFamilyPosition.isEmpty()) {
            combined.append('-').append(bandFamilyPosition);
        }
        return combined.toString();
    }

    private String extValue(LoggedInInfo loggedInInfo, int demographicNo, String key) {
        DemographicExt ext = demographicManager.getDemographicExt(loggedInInfo, demographicNo, key);
        return ext == null ? "" : Objects.toString(ext.getValue(), "");
    }

    private static boolean hasStampSignature(String signingProvider) {
        if (signingProvider == null || signingProvider.trim().isEmpty()) {
            return false;
        }
        try {
            File imageFolder = new File(CarlosProperties.getInstance().getEformImageDirectory());
            File rxStampFile = PathValidationUtils.validatePath(
                    UserProperty.CONSULT_SIGNATURE_PREFIX + signingProvider + ".png", imageFolder);
            return rxStampFile.exists();
        } catch (SecurityException e) {
            MiscUtils.getLogger().warn("Blocked unexpected Rx signature stamp path for provider {}",
                    LogSafe.sanitize(signingProvider), e);
            return false;
        }
    }

    static List<RxPreviewViewModel.FooterRow> parseFooterRows(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        Document fragment = Jsoup.parseBodyFragment("<table><tbody>" + raw + "</tbody></table>");
        List<RxPreviewViewModel.FooterRow> rows = new ArrayList<>();
        for (Element tr : fragment.select("tr")) {
            List<RxPreviewViewModel.FooterCell> cells = new ArrayList<>();
            for (Element cell : tr.children()) {
                String tag = cell.tagName();
                if ("td".equals(tag) || "th".equals(tag)) {
                    String rawColspan = cell.attr("colspan");
                    String colspan = rawColspan.matches("[0-9]+") ? rawColspan : "";
                    cells.add(new RxPreviewViewModel.FooterCell(
                            colspan, cell.className(), cell.text()));
                }
            }
            if (!cells.isEmpty()) {
                rows.add(new RxPreviewViewModel.FooterRow(tr.className(), cells));
            }
        }
        if (rows.isEmpty()) {
            String plainText = Jsoup.parseBodyFragment(raw).text();
            if (!plainText.isBlank()) {
                return List.of(new RxPreviewViewModel.FooterRow(
                        "", List.of(new RxPreviewViewModel.FooterCell("2", "", plainText))));
            }
        }
        return List.copyOf(rows);
    }

    private static String resolveAttributeString(HttpServletRequest request, HttpSession session, String name) {
        Object value = request.getAttribute(name);
        if (value == null && session != null) {
            value = session.getAttribute(name);
        }
        return value == null ? "" : value.toString();
    }
}
