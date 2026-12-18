/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.logging.log4j.Logger;
import org.openpdf.text.DocumentException;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.fax.core.FaxCoverForm;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import io.github.carlos_emr.carlos.managers.ConsultationSignatureService;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.prescript.data.RxProviderData;
import io.github.carlos_emr.carlos.utility.ClinicLogoUtility;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Resolves an HTTP consultation request into a request-free {@link ConsultationLetterDto}
 * plus optional fax transmission context for {@link ConsultationLetterRenderer}.
 *
 * @since 2026-12-18
 */
final class ConsultationLetterAssembler {

    static final String FAX_CONTEXT_ATTRIBUTE = "consultationPdfFaxContext";
    static final String SIGNATURE_ERROR_MESSAGE =
            "The consultation request could not be printed because its stored signature could not be verified or rendered.";

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private ConsultationLetterAssembler() {
    }

    /** Resolved request-path consultation letter payload with optional fax metadata. */
    record AssembledLetter(
            ConsultationLetterDto letter,
            boolean faxContext,
            List<FaxRecipient> faxCopyRecipients) {
    }

    static AssembledLetter assembleFromRequest(HttpServletRequest request, LoggedInInfo loggedInInfo)
            throws DocumentException {
        if (request == null) {
            throw new DocumentException("Consultation request is missing");
        }
        String reqId = resolveReqIdAttributeFirst(request);
        EctConsultationFormRequestUtil form = new EctConsultationFormRequestUtil();
        form.estRequestFromId(loggedInInfo, reqId);
        if (ConsultationPreviewOverlay.requested(request)) {
            ConsultationPreviewOverlay.apply(
                    form,
                    request,
                    ConsultationPreviewOverlay.appointmentInstructionLabelResolver(loggedInInfo));
        }

        Locale locale = LocaleUtils.resolveBundleLocale(request);
        Clinic clinic = loadClinic();
        ConsultationLetterDto.Letterhead letterhead = buildLetterhead(form, clinic);
        ConsultationLetterDto.Request reqSection = buildRequestSection(form);
        ConsultationLetterDto.Specialist specialist = buildSpecialist(form);
        ConsultationLetterDto.Patient patient = buildPatient(form);
        ConsultationLetterDto.Clinical clinical = buildClinical(form);
        ConsultationLetterDto.Footer footer = buildFooter(form);
        ConsultationLetterDto.Images images = buildImages(request, form);

        ConsultationLetterDto dto = new ConsultationLetterDto(
                locale, letterhead, reqSection, specialist, patient, clinical, footer, images);

        boolean faxContext = isFaxTransmission(request);
        List<FaxRecipient> copyRecipients = faxContext ? extractFaxCopyRecipients(request) : List.of();
        return new AssembledLetter(dto, faxContext, copyRecipients);
    }

    /** "Attribute wins" precedence: attribute takes priority over raw query/form parameter. */
    private static String resolveReqIdAttributeFirst(HttpServletRequest request) {
        Object attr = request.getAttribute("reqId");
        if (attr != null) {
            return String.valueOf(attr);
        }
        return request.getParameter("reqId");
    }

    private static Clinic loadClinic() {
        try {
            ClinicDAO clinicDao = SpringUtils.getBean(ClinicDAO.class);
            return clinicDao == null ? null : clinicDao.getClinic();
        } catch (RuntimeException ex) {
            LOGGER.warn("Unable to load clinic metadata ({})", ex.getClass().getName());
            return null;
        }
    }

    private static ConsultationLetterDto.Letterhead buildLetterhead(
            EctConsultationFormRequestUtil form, Clinic clinic) {
        String clinicName = clinic == null ? "" : safe(clinic.getClinicName());
        String clinicAddress = clinic == null ? "" : safe(clinic.getClinicAddress());
        String clinicCity = clinic == null ? "" : safe(clinic.getClinicCity());
        String clinicProvince = clinic == null ? "" : safe(clinic.getClinicProvince());
        String clinicPostal = clinic == null ? "" : safe(clinic.getClinicPostal());
        String clinicPhone = clinic == null ? "" : safe(clinic.getClinicPhone());
        String clinicFax = clinic == null ? "" : safe(clinic.getClinicFax());

        String resolvedName = resolveLetterheadName(form.letterheadName, form.letterheadTitle, clinicName);
        return new ConsultationLetterDto.Letterhead(
                resolvedName,
                form.letterheadAddress,
                form.letterheadPhone,
                form.letterheadFax,
                clinicName,
                clinicAddress,
                clinicCity,
                clinicProvince,
                clinicPostal,
                clinicPhone,
                clinicFax);
    }

    private static String resolveLetterheadName(String letterheadName, String letterheadTitle, String clinicName) {
        if (letterheadName == null || letterheadName.isBlank() || "-1".equals(letterheadName)) {
            return clinicName;
        }
        if (letterheadName.startsWith("prog_")) {
            try {
                int programId = Integer.parseInt(letterheadName.substring(5));
                ProgramDao programDao = SpringUtils.getBean(ProgramDao.class);
                String programName = programDao == null ? null : programDao.getProgramName(programId);
                return (programName != null && !programName.isBlank()) ? programName : clinicName;
            } catch (RuntimeException ex) {
                LOGGER.warn("Unable to resolve program letterhead ({})", ex.getClass().getName());
                return clinicName;
            }
        }
        if (letterheadName.equals(clinicName)) {
            return clinicName;
        }
        try {
            RxProviderData.Provider provider = new RxProviderData().getProvider(letterheadName);
            if (provider != null) {
                String firstName = safe(provider.getFirstName());
                if (!"Dr".equals(letterheadTitle) && firstName.startsWith("Dr. ")) {
                    firstName = firstName.substring(4);
                }
                String fullName = (firstName + " " + safe(provider.getSurname())).trim();
                if (!fullName.isEmpty()) {
                    return fullName;
                }
            }
        } catch (RuntimeException ex) {
            LOGGER.warn("Unable to resolve provider letterhead ({})", ex.getClass().getName());
        }
        return clinicName;
    }

    private static ConsultationLetterDto.Request buildRequestSection(EctConsultationFormRequestUtil form) {
        CarlosProperties props = CarlosProperties.getInstance();
        boolean apptLookup = props.isPropertyActive("CONSULTATION_APPOINTMENT_INSTRUCTIONS_LOOKUP");
        boolean multisites = IsPropertiesOn.isMultisitesEnable();
        String serviceName = form.service == null ? "" : safe(form.getServiceName(form.service));
        return new ConsultationLetterDto.Request(
                form.pwb,
                form.referalDate,
                form.urgency,
                serviceName,
                form.getAppointmentInstructionsLabel(),
                apptLookup,
                multisites);
    }

    private static ConsultationLetterDto.Specialist buildSpecialist(EctConsultationFormRequestUtil form) {
        String name = form.specialist == null ? "" : safe(form.getSpecailistsName(form.specialist));
        if (name.isBlank() && isBlank(form.specPhone) && isBlank(form.specFax) && isBlank(form.specAddr)) {
            return null;
        }
        return new ConsultationLetterDto.Specialist(name, form.specPhone, form.specFax, form.specAddr);
    }

    private static ConsultationLetterDto.Patient buildPatient(EctConsultationFormRequestUtil form) {
        String cellPhone = !isBlank(form.demographicCellPhone) ? form.demographicCellPhone : form.patientCellPhone;
        return new ConsultationLetterDto.Patient(
                form.patientName,
                form.patientAddress,
                form.patientPhone,
                cellPhone,
                form.patientWPhone,
                form.patientEmail,
                form.patientDOB,
                form.patientSex,
                form.patientHealthCardType,
                form.patientHealthNum,
                form.patientHealthCardVersionCode,
                form.appointmentDate,
                form.appointmentHour,
                form.appointmentMinute,
                form.appointmentPm,
                form.patientChartNo);
    }

    private static ConsultationLetterDto.Clinical buildClinical(EctConsultationFormRequestUtil form) {
        CarlosProperties props = CarlosProperties.getInstance();
        String sigProbTitle = props.getProperty("significantConcurrentProblemsTitle", "");
        String currMedTitle = props.getProperty("currentMedicationsTitle", "");
        return new ConsultationLetterDto.Clinical(
                form.reasonForConsultation,
                form.clinicalInformation,
                form.concurrentProblems,
                form.currentMedications,
                form.allergies,
                sigProbTitle,
                currMedTitle);
    }

    private static ConsultationLetterDto.Footer buildFooter(EctConsultationFormRequestUtil form) {
        CarlosProperties props = CarlosProperties.getInstance();
        boolean printReferring = "yes".equalsIgnoreCase(props.getProperty("printPDF_referring_prac", ""));
        boolean printMrp = "yes".equalsIgnoreCase(props.getProperty("mrp_model", ""));

        String referringName = "";
        String referringNumber = "";
        if (printReferring && !isBlank(form.providerNo)) {
            RxProviderData.Provider provider = lookupProviderSafely(form.providerNo);
            if (provider != null) {
                referringName = (safe(provider.getFirstName()) + " " + safe(provider.getSurname())).trim();
                referringNumber = safe(provider.getPractitionerNo()).trim();
            }
        }

        String familyDocName = "";
        String familyDocNumber = "";
        if (printMrp) {
            String familyProviderNo = !isBlank(form.mrp) ? form.mrp : form.familyPhysician;
            if (!isBlank(familyProviderNo)) {
                RxProviderData.Provider provider = lookupProviderSafely(familyProviderNo);
                if (provider != null) {
                    familyDocName = (safe(provider.getFirstName()) + " " + safe(provider.getSurname())).trim();
                    familyDocNumber = safe(provider.getPractitionerNo()).trim();
                } else {
                    familyDocName = safe(form.getFamilyDoctor()).trim();
                }
            }
        }

        return new ConsultationLetterDto.Footer(
                printReferring, referringName, referringNumber, printMrp, familyDocName, familyDocNumber);
    }

    private static RxProviderData.Provider lookupProviderSafely(String providerNo) {
        try {
            return new RxProviderData().getProvider(providerNo);
        } catch (RuntimeException ex) {
            LOGGER.warn("Unable to resolve provider footer record ({})", ex.getClass().getName());
            return null;
        }
    }

    private static ConsultationLetterDto.Images buildImages(
            HttpServletRequest request, EctConsultationFormRequestUtil form) throws DocumentException {
        boolean signatureRequested = false;
        byte[] signatureBytes = null;

        // Precedence 1: SUPPRESS_SIGNATURE_ATTRIBUTE == Boolean.TRUE wins over everything.
        boolean suppressed = Boolean.TRUE.equals(
                request.getAttribute(ConsultationSignatureService.SUPPRESS_SIGNATURE_ATTRIBUTE));
        if (!suppressed) {
            Object overrideAttr = request.getAttribute(ConsultationSignatureService.SIGNATURE_IMAGE_OVERRIDE_ATTRIBUTE);
            if (overrideAttr instanceof byte[] overrideBytes && overrideBytes.length > 0) {
                // Precedence 2: non-empty override bytes rendered directly without DigitalSignatureManager.
                signatureRequested = true;
                signatureBytes = overrideBytes;
            } else if (!isBlank(form.signatureImg)) {
                // Precedence 3: stored digital signature ID verified for ModuleType.CONSULTATION & exact patient.
                signatureRequested = true;
                signatureBytes = verifyAndLoadStoredSignature(request, form.signatureImg, form.demoNo);
            }
        }

        boolean logoRequested = CarlosProperties.getInstance().getProperty("faxLogoInConsultation") != null;
        File logoFile = logoRequested ? ClinicLogoUtility.resolveConsultationLogo(form.siteName) : null;

        return new ConsultationLetterDto.Images(signatureRequested, signatureBytes, logoRequested, logoFile, null);
    }

    private static byte[] verifyAndLoadStoredSignature(
            HttpServletRequest request, String rawSignatureId, String rawDemoNo) throws DocumentException {
        try {
            int signatureId = Integer.parseInt(rawSignatureId.trim());
            int expectedDemoId = Integer.parseInt(safe(rawDemoNo).trim());

            DigitalSignatureManager manager = SpringUtils.getBean(DigitalSignatureManager.class);
            if (manager == null) {
                throw failSignature(request);
            }
            DigitalSignature metadata = manager.getDigitalSignatureMetadata(signatureId);
            if (metadata == null
                    || metadata.getModuleType() != ModuleType.CONSULTATION
                    || metadata.getDemographicId() == null
                    || metadata.getDemographicId().intValue() != expectedDemoId) {
                throw failSignature(request);
            }
            DigitalSignature full = manager.getDigitalSignature(signatureId);
            byte[] bytes = full == null ? null : full.getSignatureImage();
            if (bytes == null || bytes.length == 0) {
                throw failSignature(request);
            }
            return bytes;
        } catch (DocumentException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            LOGGER.error("Consultation signature verification failed ({})", ex.getClass().getName());
            throw failSignature(request);
        }
    }

    static DocumentException failSignature(HttpServletRequest request) {
        if (request != null) {
            request.setAttribute("errorMessage", SIGNATURE_ERROR_MESSAGE);
        }
        return new DocumentException(SIGNATURE_ERROR_MESSAGE);
    }

    private static boolean isFaxTransmission(HttpServletRequest request) {
        if (Boolean.TRUE.equals(request.getAttribute(FAX_CONTEXT_ATTRIBUTE))) {
            return true;
        }
        String senderFax = request.getParameter("senderFaxNumber");
        return senderFax != null && !senderFax.isBlank();
    }

    private static List<FaxRecipient> extractFaxCopyRecipients(HttpServletRequest request) {
        List<FaxRecipient> copies = new ArrayList<>();
        Object attrCopies = request.getAttribute("copyToRecipients");
        if (attrCopies instanceof Collection<?> collection) {
            for (Object item : collection) {
                if (item instanceof FaxRecipient recipient) {
                    copies.add(recipient);
                }
            }
        }
        copies.addAll(FaxCoverForm.nativeCopies(request));
        String[] jsonFragments = request.getParameterValues("faxRecipients");
        if (jsonFragments != null) {
            for (String fragment : jsonFragments) {
                if (fragment == null || fragment.isBlank()) {
                    continue;
                }
                try {
                    String trimmed = fragment.trim();
                    String json = trimmed.startsWith("{") ? trimmed : "{" + trimmed + "}";
                    if (OBJECT_MAPPER.readTree(json) instanceof ObjectNode node) {
                        copies.add(new FaxRecipient(node));
                    }
                } catch (Exception ex) {
                    LOGGER.warn("Skipping malformed copy-to fragment during consultation letter rendering ({})",
                            ex.getClass().getName());
                }
            }
        }
        return copies;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
