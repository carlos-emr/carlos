/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.fax.core.FaxCoverForm;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import io.github.carlos_emr.carlos.fax.provider.FaxDestination;
import io.github.carlos_emr.carlos.managers.ConsultationSignatureService;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.prescript.data.RxProviderData;
import io.github.carlos_emr.carlos.utility.ClinicLogoUtility;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.logging.log4j.Logger;
import org.openpdf.text.DocumentException;

/**
 * Assembles a request-bound {@link ConsultationLetterDto} and fax-transmission context
 * from an authenticated consultation request, applying preview overlays, letterhead
 * lookup, clinic/provider resolution, and fail-closed signature verification before
 * any PDF stream is opened.
 *
 * @since 2026-12-19
 */
public final class ConsultationLetterDataAssembler {

    static final String FAX_TRANSMISSION_ATTRIBUTE = "consultationFaxTransmission";
    static final String FAX_COPY_TO_ATTRIBUTE = "consultationFaxCopyToRecipients";
    static final String SIGNATURE_ERROR_MESSAGE = "Unable to verify consultation signature.";

    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();

    private ConsultationLetterDataAssembler() {
    }

    /**
     * Immutable bundle of assembled letter DTO and request-specific fax metadata.
     *
     * @param letter             ConsultationLetterDto resolved letter payload
     * @param faxTransmission    boolean true when generating a consultation fax PDF
     * @param copyToDestinations List of formatted fax copy-to display lines
     */
    record AssembledLetter(
            ConsultationLetterDto letter,
            boolean faxTransmission,
            List<String> copyToDestinations) {
    }

    /**
     * Spring collaborators required to assemble a consultation letter without container lookups.
     *
     * @param programDao              ProgramDao used for program-based letterheads
     * @param clinicDao               ClinicDAO used for clinic header details
     * @param providerDao             ProviderDao used for referring and MRP footer details
     * @param demographicManager      DemographicManager used for MRP fallback lookup
     * @param digitalSignatureManager DigitalSignatureManager used for fail-closed signature verification
     * @param lookupListManager       LookupListManager used for unsaved appointment-instruction labels
     * @param detailsFactory          ConsultationRequestDetailsFactory creating request-scoped form loaders
     */
    public record Dependencies(
            ProgramDao programDao,
            ClinicDAO clinicDao,
            ProviderDao providerDao,
            DemographicManager demographicManager,
            DigitalSignatureManager digitalSignatureManager,
            LookupListManager lookupListManager,
            ConsultationRequestDetailsFactory detailsFactory) {
    }

    /**
     * Loads and verifies all data needed to render a consultation letter from an HTTP request.
     *
     * @param request      HttpServletRequest carrying {@code reqId} and optional preview/signature attributes
     * @param loggedInInfo LoggedInInfo authenticated session context
     * @param dependencies Dependencies injected Spring DAOs and managers
     * @return AssembledLetter verified letter payload ready for rendering
     * @throws DocumentException if signature resolution or ownership verification fails
     */
    static AssembledLetter assembleFromRequest(
            HttpServletRequest request, LoggedInInfo loggedInInfo, Dependencies dependencies)
            throws DocumentException {
        if (request == null) {
            throw new DocumentException("Consultation request context is required");
        }
        if (dependencies == null || dependencies.detailsFactory() == null) {
            throw new DocumentException("Consultation details factory is required");
        }
        String reqId = resolveRequestId(request);
        EctConsultationFormRequestUtil form = dependencies.detailsFactory().create();
        form.estRequestFromId(loggedInInfo, reqId);

        LookupListManager lookupListManager = dependencies == null ? null : dependencies.lookupListManager();
        if (ConsultationPreviewOverlay.requested(request)) {
            ConsultationPreviewOverlay.apply(
                    form, request, ConsultationPreviewOverlay.appointmentInstructionLabelResolver(
                            loggedInInfo, lookupListManager));
        }

        Locale locale = LocaleUtils.resolveBundleLocale(request);
        CarlosProperties props = CarlosProperties.getInstance();
        Clinic clinic = loadClinicSafely(dependencies == null ? null : dependencies.clinicDao());
        String clinicName = clinic == null ? "" : safe(clinic.getClinicName());

        String resolvedLetterheadName = resolveLetterheadName(
                safe(form.letterheadName), safe(form.letterheadTitle), clinicName,
                dependencies == null ? null : dependencies.programDao());

        ConsultationLetterDto.Letterhead letterhead = new ConsultationLetterDto.Letterhead(
                resolvedLetterheadName,
                safe(form.letterheadAddress),
                safe(form.letterheadPhone),
                safe(form.letterheadFax),
                clinicName,
                clinic == null ? "" : safe(clinic.getClinicAddress()),
                clinic == null ? "" : safe(clinic.getClinicCity()),
                clinic == null ? "" : safe(clinic.getClinicProvince()),
                clinic == null ? "" : safe(clinic.getClinicPostal()),
                clinic == null ? "" : safe(clinic.getClinicPhone()),
                clinic == null ? "" : safe(clinic.getClinicFax()));

        boolean appointmentInstructionsLookup = props.getBooleanProperty(
                "CONSULTATION_APPOINTMENT_INSTRUCTIONS_LOOKUP", "true");
        boolean multisites = IsPropertiesOn.isMultisitesEnable();

        String serviceName = resolveServiceName(form);
        ConsultationLetterDto.Request requestSection = new ConsultationLetterDto.Request(
                safe(form.pwb),
                safe(form.referalDate),
                form.urgency,
                serviceName,
                safe(form.getAppointmentInstructionsLabel()),
                appointmentInstructionsLookup,
                multisites);

        ConsultationLetterDto.Specialist specialistSection = resolveSpecialist(form);

        ConsultationLetterDto.Patient patientSection = new ConsultationLetterDto.Patient(
                safe(form.patientName),
                safe(form.patientAddress),
                safe(form.patientPhone),
                safe(form.patientCellPhone),
                safe(form.patientWPhone),
                safe(form.patientEmail),
                safe(form.patientDOB),
                safe(form.patientSex),
                safe(form.patientHealthCardType),
                safe(form.patientHealthNum),
                safe(form.patientHealthCardVersionCode),
                safe(form.appointmentDate),
                safe(form.appointmentHour),
                safe(form.appointmentMinute),
                safe(form.appointmentPm),
                safe(form.patientChartNo));

        ConsultationLetterDto.Clinical clinicalSection = new ConsultationLetterDto.Clinical(
                form.reasonForConsultation,
                form.clinicalInformation,
                form.concurrentProblems,
                form.currentMedications,
                form.allergies,
                safe(props.getProperty("significantConcurrentProblemsTitle", "")),
                safe(props.getProperty("currentMedicationsTitle", "")));

        ConsultationLetterDto.Footer footerSection = resolveFooter(
                form, props, loggedInInfo,
                dependencies == null ? null : dependencies.providerDao(),
                dependencies == null ? null : dependencies.demographicManager());

        SignatureResolution signature = resolveSignatureFailClosed(
                request, form, dependencies == null ? null : dependencies.digitalSignatureManager());
        File logoFile = ClinicLogoUtility.resolveConsultationLogo(form.siteName);
        boolean logoRequested = logoFile != null || props.getProperty("faxLogoInConsultation") != null;

        ConsultationLetterDto.Images imagesSection = new ConsultationLetterDto.Images(
                signature.requested(),
                signature.bytes(),
                logoRequested,
                logoFile,
                null);

        ConsultationLetterDto dto = new ConsultationLetterDto(
                locale,
                letterhead,
                requestSection,
                specialistSection,
                patientSection,
                clinicalSection,
                footerSection,
                imagesSection);

        boolean faxTransmission = isFaxTransmission(request);
        List<String> copyToLines = faxTransmission ? resolveCopyToLines(request) : List.of();
        return new AssembledLetter(dto, faxTransmission, copyToLines);
    }

    /**
     * Resolves {@code reqId} giving strict anti-IDOR precedence to the request attribute
     * over any client-supplied query/form parameter.
     */
    static String resolveRequestId(HttpServletRequest request) {
        Object attributeValue = request.getAttribute("reqId");
        if (attributeValue != null) {
            return attributeValue.toString();
        }
        return request.getParameter("reqId");
    }

    static String resolveLetterheadName(
            String storedLetterhead, String letterheadTitle, String clinicName, ProgramDao programDao) {
        String trimmed = safe(storedLetterhead).trim();
        if (trimmed.isEmpty()) {
            return clinicName;
        }
        if (trimmed.startsWith("prog_")) {
            String suffix = trimmed.substring("prog_".length()).trim();
            try {
                Integer programId = Integer.valueOf(suffix);
                String programName = programDao == null ? null : programDao.getProgramName(programId);
                return programName == null ? "" : programName;
            } catch (RuntimeException e) {
                logger.warn("Unable to resolve consultation letterhead program name");
                return clinicName;
            }
        }
        if (!"-1".equals(trimmed) && !trimmed.equals(clinicName)) {
            RxProviderData.Provider provider = lookupProviderSafely(trimmed);
            if (provider != null && provider.getSurname() != null && !provider.getSurname().isBlank()) {
                return formatLetterheadProviderName(provider, letterheadTitle);
            }
        }
        return clinicName;
    }

    static String formatLetterheadProviderName(RxProviderData.Provider provider, String letterheadTitle) {
        String first = safe(provider.getFirstName()).trim();
        String last = safe(provider.getSurname()).trim();
        String title = safe(letterheadTitle).trim();

        boolean wantsDoctorTitle = "Dr".equalsIgnoreCase(title) || "Dr.".equalsIgnoreCase(title);
        String strippedFirst = stripDoctorPrefix(first);
        StringBuilder name = new StringBuilder();
        if (wantsDoctorTitle) {
            name.append("Dr. ");
        } else if (!title.isEmpty()) {
            name.append(title).append(' ');
        }
        if (!strippedFirst.isEmpty()) {
            name.append(strippedFirst);
        }
        if (!last.isEmpty()) {
            if (!name.isEmpty()) {
                name.append(' ');
            }
            name.append(last);
        }
        return name.toString().trim();
    }

    private static String stripDoctorPrefix(String text) {
        String result = text;
        while (result.regionMatches(true, 0, "Dr.", 0, 3)) {
            result = result.substring(3).trim();
        }
        if (result.regionMatches(true, 0, "Dr ", 0, 3)) {
            result = result.substring(3).trim();
        }
        return result;
    }

    private static Clinic loadClinicSafely(ClinicDAO clinicDao) {
        try {
            return clinicDao == null ? null : clinicDao.getClinic();
        } catch (RuntimeException e) {
            logger.warn("Clinic lookup unavailable while building consultation letter");
            return null;
        }
    }

    private static RxProviderData.Provider lookupProviderSafely(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return null;
        }
        try {
            return new RxProviderData().getProvider(providerNo.trim());
        } catch (RuntimeException e) {
            logger.warn("Provider lookup failed while assembling consultation letter");
            return null;
        }
    }

    private static String resolveServiceName(EctConsultationFormRequestUtil form) {
        if (form.service == null || form.service.isBlank()) {
            return "";
        }
        try {
            String resolved = form.getServiceName(form.service);
            return resolved != null ? resolved : "";
        } catch (RuntimeException e) {
            return "";
        }
    }

    private static ConsultationLetterDto.Specialist resolveSpecialist(EctConsultationFormRequestUtil form) {
        ProfessionalSpecialist ps = form.professionalSpecialist;
        if (ps != null) {
            String formattedName = safe(ps.getFormattedTitle()).trim();
            if (formattedName.isEmpty()) {
                formattedName = safe(ps.getFormattedName()).trim();
            }
            if (formattedName.isEmpty()) {
                formattedName = joinName(ps.getFirstName(), ps.getLastName());
            }
            String phone = nonBlankOrFallback(ps.getPhoneNumber(), form.specPhone);
            String fax = nonBlankOrFallback(ps.getFaxNumber(), form.specFax);
            String address = nonBlankOrFallback(ps.getStreetAddress(), form.specAddr);
            return new ConsultationLetterDto.Specialist(formattedName, phone, fax, address);
        }
        if (hasAnyNonBlank(form.directoryConsultantName, form.specPhone, form.specFax, form.specAddr)) {
            return new ConsultationLetterDto.Specialist(
                    safe(form.directoryConsultantName),
                    safe(form.specPhone),
                    safe(form.specFax),
                    safe(form.specAddr));
        }
        return null;
    }

    private static Provider resolveMrpProvider(
            ProviderDao providerDao, DemographicManager demographicManager,
            String rawDemoNo, LoggedInInfo loggedInInfo) {
        Integer demoId = parsePositiveInt(rawDemoNo);
        if (demoId == null || providerDao == null) {
            return null;
        }
        try {
            List<Provider> providers = providerDao.getProviderByPatientId(demoId);
            if (providers != null) {
                for (Provider candidate : providers) {
                    if (candidate != null) {
                        return candidate;
                    }
                }
            }
        } catch (RuntimeException e) {
            logger.warn("Provider lookup by patient id unavailable while assembling consultation footer");
        }
        try {
            if (demographicManager != null) {
                Demographic demo = demographicManager.getDemographic(loggedInInfo, demoId);
                String mrpProviderNo = demo == null ? null : safe(demo.getProviderNo()).trim();
                if (mrpProviderNo != null && !mrpProviderNo.isEmpty()) {
                    return providerDao.getProvider(mrpProviderNo);
                }
            }
        } catch (RuntimeException e) {
            logger.warn("Demographic MRP fallback unavailable while assembling consultation footer");
        }
        return null;
    }

    private static String formatProviderDisplayName(Provider provider) {
        String fullName = joinName(provider.getFirstName(), provider.getLastName());
        if (!fullName.isEmpty()) {
            return fullName;
        }
        return safe(provider.getFormattedName()).trim();
    }

    private static Integer parsePositiveInt(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (!trimmed.matches("\\d{1,10}")) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(trimmed);
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException _) {
            return null;
        }
    }

    private static ConsultationLetterDto.Footer resolveFooter(
            EctConsultationFormRequestUtil form, CarlosProperties props, LoggedInInfo loggedInInfo,
            ProviderDao providerDao, DemographicManager demographicManager) {
        boolean printReferring = props.getBooleanProperty("printPDF_referring_prac", "yes");
        boolean printFamilyDoctor = props.getBooleanProperty("mrp_model", "yes");

        String referringName = "";
        String referringNumber = "";
        if (printReferring && form.providerNo != null && !form.providerNo.isBlank()) {
            String trimmedProviderNo = form.providerNo.trim();
            if (providerDao != null) {
                try {
                    Provider referring = providerDao.getProvider(trimmedProviderNo);
                    if (referring != null) {
                        referringName = formatProviderDisplayName(referring);
                        referringNumber = safe(referring.getOhipNo()).trim();
                    }
                } catch (RuntimeException e) {
                    logger.warn("Referring provider lookup failed while assembling consultation footer");
                }
            } else {
                RxProviderData.Provider referring = lookupProviderSafely(trimmedProviderNo);
                if (referring != null) {
                    referringName = joinName(referring.getFirstName(), referring.getSurname());
                    referringNumber = safe(referring.getPractitionerNo()).trim();
                }
            }
        }

        String familyDoctorName = "";
        String familyDoctorNumber = "";
        if (printFamilyDoctor) {
            Provider mrp = resolveMrpProvider(providerDao, demographicManager, form.demoNo, loggedInInfo);
            if (mrp != null) {
                familyDoctorName = formatProviderDisplayName(mrp);
                familyDoctorNumber = safe(mrp.getOhipNo()).trim();
            }
        }

        return new ConsultationLetterDto.Footer(
                printReferring, referringName, referringNumber,
                printFamilyDoctor, familyDoctorName, familyDoctorNumber);
    }

    private record SignatureResolution(boolean requested, byte[] bytes) {
    }

    private static SignatureResolution resolveSignatureFailClosed(
            HttpServletRequest request, EctConsultationFormRequestUtil form,
            DigitalSignatureManager signatureManager) throws DocumentException {
        if (Boolean.TRUE.equals(request.getAttribute(ConsultationSignatureService.SUPPRESS_SIGNATURE_ATTRIBUTE))) {
            return new SignatureResolution(false, null);
        }

        Object overrideAttr = request.getAttribute(ConsultationSignatureService.SIGNATURE_IMAGE_OVERRIDE_ATTRIBUTE);
        if (overrideAttr instanceof byte[] overrideBytes && overrideBytes.length > 0) {
            return new SignatureResolution(true, overrideBytes);
        }

        String storedSigIdText = form.signatureImg;
        if (storedSigIdText == null || storedSigIdText.isBlank()) {
            return new SignatureResolution(false, null);
        }

        try {
            int signatureId = Integer.parseInt(storedSigIdText.trim());
            int patientDemographicId = Integer.parseInt(safe(form.demoNo).trim());

            if (signatureManager == null) {
                throw failSignature(request, "DigitalSignatureManager unavailable");
            }
            DigitalSignature metadata = signatureManager.getDigitalSignatureMetadata(signatureId);
            if (metadata == null
                    || metadata.getModuleType() != ModuleType.CONSULTATION
                    || metadata.getDemographicId() == null
                    || metadata.getDemographicId().intValue() != patientDemographicId) {
                throw failSignature(request, "Consultation signature ownership or module verification failed");
            }

            DigitalSignature fullSignature = signatureManager.getDigitalSignature(signatureId);
            byte[] imageBytes = fullSignature == null ? null : fullSignature.getSignatureImage();
            if (imageBytes == null || imageBytes.length == 0) {
                throw failSignature(request, "Stored consultation signature image payload is missing");
            }
            return new SignatureResolution(true, imageBytes);
        } catch (DocumentException e) {
            throw e;
        } catch (RuntimeException e) {
            throw failSignature(request, "Consultation signature verification failed");
        }
    }

    private static DocumentException failSignature(HttpServletRequest request, String logDetail) {
        logger.warn("{}", logDetail);
        if (request != null) {
            request.setAttribute("errorMessage", SIGNATURE_ERROR_MESSAGE);
        }
        return new DocumentException(SIGNATURE_ERROR_MESSAGE);
    }

    private static boolean isFaxTransmission(HttpServletRequest request) {
        if (Boolean.TRUE.equals(request.getAttribute(FAX_TRANSMISSION_ATTRIBUTE))) {
            return true;
        }
        if ("true".equalsIgnoreCase(request.getParameter("fax"))) {
            return true;
        }
        String senderFax = request.getParameter("senderFaxNumber");
        String recipientFax = request.getParameter("recipientFaxNumber");
        return (senderFax != null && !senderFax.isBlank())
                || (recipientFax != null && !recipientFax.isBlank());
    }

    /**
     * The people this letter is copied to, from the request that sends or prints it. The fax log is
     * not a source: it also holds the people of earlier faxes, sent or failed.
     */
    private static List<String> resolveCopyToLines(HttpServletRequest request) {
        Map<String, String> formattedByKey = new LinkedHashMap<>();

        Object attrCopies = request.getAttribute(FAX_COPY_TO_ATTRIBUTE);
        if (attrCopies instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                if (item instanceof FaxRecipient recipient) {
                    addCopyToRecipient(formattedByKey, recipient);
                }
            }
        } else {
            for (FaxRecipient nativeCopy : FaxCoverForm.nativeCopies(request)) {
                addCopyToRecipient(formattedByKey, nativeCopy);
            }
            String[] jsonFragments = request.getParameterValues("faxRecipients");
            if (jsonFragments != null) {
                for (String fragment : jsonFragments) {
                    if (fragment == null || fragment.isBlank()) {
                        continue;
                    }
                    try {
                        JsonNode node = JSON_MAPPER.readTree("{" + fragment + "}");
                        if (node instanceof ObjectNode objectNode) {
                            addCopyToRecipient(formattedByKey, new FaxRecipient(objectNode));
                        }
                    } catch (Exception ignored) {
                        // Copy-to validation happens before render in the fax submission service.
                    }
                }
            }
        }

        return new ArrayList<>(formattedByKey.values());
    }

    private static void addCopyToRecipient(Map<String, String> formattedByKey, FaxRecipient recipient) {
        if (recipient == null) {
            return;
        }
        String name = safe(recipient.getName()).trim();
        String rawFax = recipient.getRawFax() != null ? recipient.getRawFax() : recipient.getFax();
        String displayFax = "";
        if (rawFax != null && !rawFax.isBlank()) {
            var stored = FaxDestination.storedContact(rawFax);
            displayFax = stored.isNumber() ? stored.toString() : rawFax.trim();
        }
        if (name.isEmpty() && displayFax.isEmpty()) {
            return;
        }
        String key = (name + "|" + displayFax).toLowerCase(Locale.ROOT);
        String line = name.isEmpty() ? displayFax : (displayFax.isEmpty() ? name : name + " (" + displayFax + ")");
        formattedByKey.putIfAbsent(key, line);
    }

    private static String joinName(String first, String last) {
        String f = safe(first).trim();
        String l = safe(last).trim();
        if (f.isEmpty()) {
            return l;
        }
        if (l.isEmpty()) {
            return f;
        }
        return f + " " + l;
    }

    private static String nonBlankOrFallback(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) {
            return primary;
        }
        return safe(fallback);
    }

    private static boolean hasAnyNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return true;
            }
        }
        return false;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
