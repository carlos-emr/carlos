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

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.fax.provider.FaxDestination;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderException;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.data.RxProviderData;
import io.github.carlos_emr.carlos.prescript.data.RxSatelliteClinicAddress;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxPreviewSnapshot;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxReprintWorkspace;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.service.RxPharmacyService;
import io.github.carlos_emr.carlos.providers.data.ProSignatureData;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.DigitalSignatureUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Assembles {@link RxViewScriptViewModel} for {@code rx/ViewScript2.jsp} and {@code carlosrx/ViewScript2.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class RxViewScriptViewModelAssembler {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final ProviderManager providerManager;
    private final OscarAppointmentDao appointmentDao;
    private final SiteDao siteDao;
    private final RxPharmacyService pharmacyService;
    private final PrescriptionDao prescriptionDao;
    private final SecurityInfoManager securityInfoManager;
    private final FaxManager faxManager;

    /**
     * Creates a new assembler with constructor-injected dependencies.
     *
     * @param providerManager ProviderManager for prescriber contact details
     * @param appointmentDao OscarAppointmentDao for multisite visit clinic selection
     * @param siteDao SiteDao for active multisite locations
     * @param pharmacyService RxPharmacyService for destination pharmacy lookup
     * @param prescriptionDao PrescriptionDao for persisted fax/signature gates
     * @param securityInfoManager SecurityInfoManager for script-level fax and write permissions
     * @param faxManager FaxManager for configured outgoing fax gateway accounts
     */
    public RxViewScriptViewModelAssembler(ProviderManager providerManager,
            OscarAppointmentDao appointmentDao, SiteDao siteDao, RxPharmacyService pharmacyService,
            PrescriptionDao prescriptionDao, SecurityInfoManager securityInfoManager, FaxManager faxManager) {
        this.providerManager = providerManager;
        this.appointmentDao = appointmentDao;
        this.siteDao = siteDao;
        this.pharmacyService = pharmacyService;
        this.prescriptionDao = prescriptionDao;
        this.securityInfoManager = securityInfoManager;
        this.faxManager = faxManager;
    }

    /**
     * Builds the view model for the prescription print/fax window.
     *
     * @param request current HTTP request
     * @param loggedInInfo authenticated caller
     * @param activeBean authorised {@link RxSessionBean} for the patient
     * @param previewSnapshot persisted snapshot loaded for this window, or {@code null}
     * @param stampApplied whether the prescriber stamp was applied on this request
     * @param carlosRx {@code true} for CARLOS Rx, {@code false} for classic Rx
     * @return immutable view model for the JSP
     */
    public RxViewScriptViewModel assemble(HttpServletRequest request, LoggedInInfo loggedInInfo,
            RxSessionBean activeBean, RxPreviewSnapshot previewSnapshot, boolean stampApplied, boolean carlosRx) {
        HttpSession session = request.getSession(false);
        String ctx = request.getContextPath();
        String actionPath = carlosRx ? "carlosrx" : "rx";
        int demographicNo = activeBean.getDemographicNo();
        String chartContext = Objects.toString(ChartProgramContext.token(request), "");
        Provider provider = providerManager.getProvider(activeBean.getProviderNo());
        String preferredSenderPhone = provider == null ? "" : Objects.toString(provider.getWorkPhone(), "");

        RxReprintWorkspace.Entry reprintEntry = session == null
                ? null : RxReprintWorkspace.findForRequest(request, session, demographicNo);
        boolean isReprint = reprintEntry != null;
        String reprintFlag = isReprint ? "true" : "false";
        String scriptIdForFax = previewSnapshot == null ? "" : Objects.toString(previewSnapshot.scriptId(), "");

        RxSessionBean bean;
        if (previewSnapshot != null) {
            bean = previewSnapshot.bean();
        } else {
            RxSessionBean emptyPreview = new RxSessionBean();
            emptyPreview.setDemographicNo(demographicNo);
            emptyPreview.setProviderNo(activeBean.getProviderNo());
            bean = emptyPreview;
        }

        List<String> vecAddressName = new ArrayList<>();
        List<String> vecAddressHtml = new ArrayList<>();
        String appointmentAddressIndex = buildSatelliteAddresses(
                request, demographicNo, bean.getProviderNo(), vecAddressName, vecAddressHtml);
        String selectedAddr = appointmentAddressIndex != null
                ? appointmentAddressIndex
                : (session == null ? null : Objects.toString(session.getAttribute("RX_ADDR"), null));
        List<RxViewScriptViewModel.AddressOption> addressOptions = new ArrayList<>(vecAddressName.size());
        for (int i = 0; i < vecAddressName.size(); i++) {
            addressOptions.add(new RxViewScriptViewModel.AddressOption(
                    i, vecAddressName.get(i), String.valueOf(i).equals(selectedAddr)));
        }

        List<RxViewScriptViewModel.PageSizeOption> pageSizes = buildPageSizes(session, carlosRx);

        String comment = reprintEntry != null ? Objects.toString(reprintEntry.comment(), "")
                : (previewSnapshot != null ? Objects.toString(previewSnapshot.comment(), "") : "");

        String pharmacyId = request.getParameter("pharmacyId");
        PharmacyInfo pharmacy = null;
        String prefPharmacy = "";
        String prefPharmacyId = "";
        if (pharmacyId != null && !"null".equalsIgnoreCase(pharmacyId)) {
            pharmacy = pharmacyService.getPharmacy(pharmacyId);
            if (pharmacy != null) {
                prefPharmacy = Objects.toString(pharmacy.getName(), "").trim();
                prefPharmacyId = String.valueOf(pharmacy.getId()).trim();
            }
        }
        String pharmacyPhone = RxPharmacyService.composePharmacyPhone(pharmacy);
        String pharmacyPhoneSegment = pharmacyPhone.isEmpty() ? "" : " Tel: " + pharmacyPhone;
        Map<String, Object> pharmacyPreview = null;
        if (pharmacy != null) {
            pharmacyPreview = new LinkedHashMap<>();
            pharmacyPreview.put("id", prefPharmacyId);
            pharmacyPreview.put("name", pharmacy.getName());
            pharmacyPreview.put("address", pharmacy.getAddress());
            pharmacyPreview.put("city", pharmacy.getCity());
            pharmacyPreview.put("province", pharmacy.getProvince());
            pharmacyPreview.put("postalCode", pharmacy.getPostalCode());
            pharmacyPreview.put("phone1", pharmacy.getPhone1());
            pharmacyPreview.put("phone2", pharmacy.getPhone2());
            pharmacyPreview.put("fax", pharmacy.getFax());
            pharmacyPreview.put("email", pharmacy.getEmail());
            pharmacyPreview.put("notes", pharmacy.getNotes());
        }

        String signatureRequestId = session == null ? ""
                : DigitalSignatureUtils.issue(session, loggedInInfo.getLoggedInProviderNo(),
                        ModuleType.PRESCRIPTION, demographicNo);

        boolean hasVoidedOrder = carlosRx && Arrays.stream(bean.getStash())
                .anyMatch(RxPrescriptionData.Prescription::isVoidedOrSuperseded);
        boolean canWriteScript = false;
        boolean canFaxScript = false;
        boolean faxTargetSigned = false;
        try {
            if (!scriptIdForFax.isEmpty()) {
                Prescription faxTarget = prescriptionDao.find(Integer.parseInt(scriptIdForFax));
                boolean matchingTarget = carlosRx
                        ? faxTarget != null && Objects.equals(faxTarget.getDemographicId(), demographicNo)
                        : faxTarget != null && faxTarget.getDemographicId() != null;
                if (matchingTarget) {
                    String targetPatient = String.valueOf(faxTarget.getDemographicId());
                    boolean hasWrite = securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "w", targetPatient)
                            && securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", targetPatient);
                    canWriteScript = !hasVoidedOrder && hasWrite;
                    canFaxScript = (carlosRx ? canWriteScript : hasWrite)
                            && securityInfoManager.hasPrivilege(loggedInInfo, "_fax", "w", null);
                    faxTargetSigned = faxTarget.getDigitalSignatureId() != null;
                }
            }
        } catch (RuntimeException e) {
            MiscUtils.getLogger().warn("Fax gate could not be resolved; leaving Fax disabled", e);
            canWriteScript = false;
            canFaxScript = false;
            faxTargetSigned = false;
        }

        CarlosProperties props = CarlosProperties.getInstance();
        boolean rxFaxEnabled = props.isRxFaxEnabled();
        boolean rxSignatureEnabled = props.isRxSignatureEnabled();
        List<FaxConfig> faxConfigs = Collections.emptyList();
        if (rxFaxEnabled) {
            try {
                List<FaxConfig> loaded = faxManager.getFaxGatewayAccounts(loggedInInfo);
                if (loaded != null) {
                    faxConfigs = loaded;
                }
            } catch (RuntimeException e) {
                MiscUtils.getLogger().warn("Fax sender accounts could not be loaded; leaving Fax disabled", e);
            }
        }
        Set<String> usableFaxSenderNumbers = new HashSet<>();
        for (FaxConfig account : faxConfigs) {
            if (account.getFaxNumber() == null || account.getFaxNumber().isBlank()) {
                continue;
            }
            try {
                FaxDestination.forQueue(pharmacy == null ? null : pharmacy.faxAsNumber(), account.getProviderType());
                usableFaxSenderNumbers.add(account.getFaxNumber());
            } catch (FaxProviderException _invalidDestination) {
                // Leave this account disabled; the server repeats validation at submission.
            }
        }
        boolean hasFaxSenderAccount = !faxConfigs.isEmpty();
        boolean hasPharmacyFax = !usableFaxSenderNumbers.isEmpty();
        String selectedFaxSenderNumber = FaxDestination.selectContactSender(
                faxConfigs, usableFaxSenderNumbers, preferredSenderPhone);
        List<RxViewScriptViewModel.FaxSenderOption> faxSenders = new ArrayList<>(faxConfigs.size());
        for (FaxConfig account : faxConfigs) {
            String number = Objects.toString(account.getFaxNumber(), "");
            boolean usable = usableFaxSenderNumbers.contains(number);
            faxSenders.add(new RxViewScriptViewModel.FaxSenderOption(
                    number,
                    Objects.toString(account.getAccountName(), ""),
                    !usable,
                    usable && Objects.equals(selectedFaxSenderNumber, number)));
        }

        boolean previewAvailable = bean.getStashSize() > 0;
        boolean faxDisabled = !canFaxScript || !faxTargetSigned || !hasPharmacyFax
                || !hasFaxSenderAccount || !previewAvailable;
        boolean showFaxExtensionWarning = pharmacy != null && rxFaxEnabled
                && !FaxDestination.storedContact(pharmacy.getFax()).extension().isEmpty();

        boolean showSignaturePad = carlosRx
                ? previewAvailable && rxSignatureEnabled && canWriteScript && !isReprint
                        && (!faxTargetSigned || stampApplied)
                : rxSignatureEnabled
                        && (bean.getStashSize() == 0 || bean.getStashItem(0).getDigitalSignatureId() == null
                                || stampApplied);

        String previewIframeSrc = ctx + "/" + actionPath + "/ViewPreview2?scriptId="
                + SafeEncode.forUriComponent(scriptIdForFax)
                + "&demographicNo=" + demographicNo
                + "&rePrint=" + reprintFlag
                + "&pharmacyId=" + SafeEncode.forUriComponent(StringUtils.noNull(pharmacyId))
                + (chartContext.isEmpty() ? "" : "&chartContext=" + SafeEncode.forUriComponent(chartContext));
        String signatureIframeSrc = ctx + "/signature_pad/tabletSignature?inWindow=true&"
                + DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY + "=" + SafeEncode.forUriComponent(signatureRequestId)
                + "&saveToDB=true&demographicNo=" + demographicNo
                + "&" + ModuleType.class.getSimpleName() + "=" + ModuleType.PRESCRIPTION;

        List<RxViewScriptViewModel.DrugInfoLink> drugInfoLinks = buildDrugInfoLinks(
                ctx, actionPath, demographicNo, bean, carlosRx);

        Map<String, Object> config = new LinkedHashMap<>();
        config.put("ctx", ctx);
        config.put("actionPath", actionPath);
        config.put("carlosRx", carlosRx);
        config.put("demographicNo", demographicNo);
        config.put("providerNo", Objects.toString(bean.getProviderNo(), ""));
        config.put("providerName", Objects.toString(ProviderData.getProviderName(bean.getProviderNo()), ""));
        config.put("loggedInProviderName",
                loggedInInfo.getLoggedInProvider() == null ? ""
                        : Objects.toString(loggedInInfo.getLoggedInProvider().getFormattedName(), ""));
        config.put("chartContext", chartContext);
        config.put("scriptId", scriptIdForFax);
        config.put("comment", comment);
        config.put("savedAdditionalNotesHash", RxSourceVersionValidator.commentDigest(comment));
        config.put("previewAvailable", previewAvailable);
        config.put("hasPreview", carlosRx ? (previewAvailable && !hasVoidedOrder) : previewAvailable);
        config.put("isReprint", isReprint);
        config.put("rxFaxEnabled", rxFaxEnabled);
        config.put("hasPharmacyFax", hasPharmacyFax);
        config.put("hasFaxSenderAccount", hasFaxSenderAccount);
        config.put("canFaxScript", canFaxScript);
        config.put("hasStoredSignature", faxTargetSigned);
        config.put("signatureRequestId", signatureRequestId);
        config.put("pasteAsterisk", props.isPropertyActive("rx_paste_asterisk"));
        config.put("prefPharmacy", prefPharmacy);
        config.put("pharmacyFax", pharmacy == null ? "" : Objects.toString(pharmacy.getFax(), ""));
        config.put("pharmacyPhoneSegment", pharmacyPhoneSegment);
        config.put("faxTimestamp", new SimpleDateFormat("dd-MMM-yyyy hh:mm a").format(Calendar.getInstance().getTime()));
        config.put("initialPharmacy", pharmacyPreview);
        config.put("satelliteAddresses", vecAddressHtml);
        config.put("pdfActionBase", ctx + (carlosRx ? "/carlosrx/createcustomedpdf" : "/form/createcustomedpdf"));
        config.put("closeUrl", ctx + "/rx/close.html");

        String configJson;
        try {
            configJson = OBJECT_MAPPER.writeValueAsString(config);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize prescription view script configuration", e);
        }

        return new RxViewScriptViewModel(
                carlosRx,
                demographicNo,
                chartContext,
                scriptIdForFax,
                previewAvailable,
                previewIframeSrc,
                isReprint,
                hasVoidedOrder,
                comment,
                rxFaxEnabled,
                rxSignatureEnabled,
                canWriteScript,
                canFaxScript,
                faxTargetSigned,
                stampApplied,
                hasPharmacyFax,
                hasFaxSenderAccount,
                faxDisabled,
                pharmacy != null,
                prefPharmacy,
                pharmacy == null ? "" : Objects.toString(pharmacy.getFax(), ""),
                showFaxExtensionWarning,
                showSignaturePad,
                DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY,
                signatureRequestId,
                signatureIframeSrc,
                List.copyOf(addressOptions),
                List.copyOf(pageSizes),
                List.copyOf(faxSenders),
                List.copyOf(drugInfoLinks),
                configJson);
    }

    private String buildSatelliteAddresses(HttpServletRequest request, int demographicNo, String providerNo,
            List<String> names, List<String> htmlBlocks) {
        String appointmentAddressIndex = null;
        CarlosProperties props = CarlosProperties.getInstance();
        boolean multisites = IsPropertiesOn.isMultisitesEnable();
        if (!multisites && props.getProperty("clinicSatelliteName") == null) {
            return null;
        }
        RxProviderData.Provider rxProvider = new RxProviderData().getProvider(providerNo);
        ProSignatureData sig = new ProSignatureData();
        String doctorName = sig.hasSignature(providerNo)
                ? sig.getSignature(providerNo)
                : rxProvider.getFirstName() + ' ' + rxProvider.getSurname();
        ResourceBundle rb = LocaleUtils.getBundle(LocaleUtils.resolveBundleLocale(request));
        String encodedDoctorName = SafeEncode.forHtml(doctorName);
        String encodedTelLabel = SafeEncode.forHtml(rb.getString("RxPreview.msgTel"));
        String encodedFaxLabel = SafeEncode.forHtml(rb.getString("RxPreview.msgFax"));

        if (multisites) {
            Appointment currentAppointment = EncounterPatientContext.currentAppointment(
                    request, String.valueOf(demographicNo), appointmentDao);
            String location = currentAppointment == null ? null : currentAppointment.getLocation();
            List<Site> sites = siteDao.getActiveSitesByProviderNo(providerNo);
            for (int i = 0; i < sites.size(); i++) {
                Site s = sites.get(i);
                names.add(s.getName());
                htmlBlocks.add(RxSatelliteClinicAddress.html(encodedDoctorName, s.getName(), s.getAddress(),
                        s.getCity(), s.getProvince(), s.getPostal(), s.getPhone(), s.getFax(),
                        encodedTelLabel, encodedFaxLabel));
                if (Objects.equals(s.getName(), location)) {
                    appointmentAddressIndex = String.valueOf(i);
                }
            }
        } else {
            String[] temp0 = props.getProperty("clinicSatelliteName", "").split("\\|");
            String[] temp1 = props.getProperty("clinicSatelliteAddress", "").split("\\|");
            String[] temp2 = props.getProperty("clinicSatelliteCity", "").split("\\|");
            String[] temp3 = props.getProperty("clinicSatelliteProvince", "").split("\\|");
            String[] temp4 = props.getProperty("clinicSatellitePostal", "").split("\\|");
            String[] temp5 = props.getProperty("clinicSatellitePhone", "").split("\\|");
            String[] temp6 = props.getProperty("clinicSatelliteFax", "").split("\\|");
            for (int i = 0; i < temp0.length; i++) {
                names.add(temp0[i]);
                htmlBlocks.add(RxSatelliteClinicAddress.html(encodedDoctorName, temp0[i],
                        RxSatelliteClinicAddress.at(temp1, i), RxSatelliteClinicAddress.at(temp2, i),
                        RxSatelliteClinicAddress.at(temp3, i), RxSatelliteClinicAddress.at(temp4, i),
                        RxSatelliteClinicAddress.at(temp5, i), RxSatelliteClinicAddress.at(temp6, i),
                        encodedTelLabel, encodedFaxLabel));
            }
        }
        return appointmentAddressIndex;
    }

    private static List<RxViewScriptViewModel.PageSizeOption> buildPageSizes(HttpSession session, boolean carlosRx) {
        String stored = session == null ? "" : Objects.toString(session.getAttribute("rxPageSize"), "");
        List<String> values = carlosRx
                ? List.of("PageSize.A4", "PageSize.A6", "PageSize.Letter", "PageSize.HALFLETTER")
                : List.of("PageSize.A4", "PageSize.A6", "PageSize.Letter");
        List<String> labels = carlosRx
                ? List.of("A4", "A6", "Letter", "Half Letter")
                : List.of("A4 page", "A6 page", "Letter page");
        String effective = carlosRx && !values.contains(stored) ? "PageSize.Letter" : stored;
        List<RxViewScriptViewModel.PageSizeOption> options = new ArrayList<>(values.size());
        for (int i = 0; i < values.size(); i++) {
            String value = values.get(i);
            options.add(new RxViewScriptViewModel.PageSizeOption(value, labels.get(i), Objects.equals(effective, value)));
        }
        return options;
    }

    private static List<RxViewScriptViewModel.DrugInfoLink> buildDrugInfoLinks(String ctx, String actionPath,
            int demographicNo, RxSessionBean bean, boolean carlosRx) {
        List<RxViewScriptViewModel.DrugInfoLink> links = new ArrayList<>();
        for (int i = 0; i < bean.getStashSize(); i++) {
            RxPrescriptionData.Prescription rx = bean.getStashItem(i);
            if (rx.isCustom()) {
                continue;
            }
            String gn = Objects.toString(rx.getGenericName(), "");
            String bn = Objects.toString(rx.getBrandName(), "");
            String rawDin = rx.getRegionalIdentifier();
            String din = rawDin != null && !rawDin.isEmpty() && !"null".equals(rawDin) && !"0".equals(rawDin)
                    ? rawDin : "";
            StringBuilder url = new StringBuilder(ctx).append('/').append(actionPath).append("/drugInfo?");
            if (carlosRx) {
                url.append("demographicNo=").append(demographicNo).append("&GN=");
            } else {
                url.append("GN=");
            }
            url.append(SafeEncode.forUriComponent(gn));
            if (!din.isEmpty()) {
                url.append("&DIN=").append(SafeEncode.forUriComponent(din));
            }
            links.add(new RxViewScriptViewModel.DrugInfoLink(gn, bn, din, url.toString()));
        }
        return links;
    }
}
