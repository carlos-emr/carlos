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
import java.util.List;
import java.util.Locale;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.clinic.ClinicData;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.prescript.data.RxProviderData;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.ClinicLogoUtility;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Clean-room assembler converting an HTTP-request-backed {@link EctConsultationFormRequestUtil}
 * into a self-contained {@link ConsultationLetterDto}.
 *
 * @since 2026-12-18
 */
final class ConsultationLetterAssembler {

    private static final String PROGRAM_LETTERHEAD_PREFIX = "prog_";

    private ConsultationLetterAssembler() {
    }

    static ConsultationLetterDto assembleFromRequest(
            EctConsultationFormRequestUtil reqFrm,
            ClinicData clinic,
            CarlosProperties props,
            Locale locale,
            boolean suppressSignature,
            byte[] signatureImageOverride) {
        String resolvedLetterheadName = resolveLetterheadName(reqFrm, clinic);
        ConsultationLetterDto.Letterhead letterhead = new ConsultationLetterDto.Letterhead(
                resolvedLetterheadName,
                reqFrm.letterheadAddress,
                reqFrm.letterheadPhone,
                reqFrm.letterheadFax,
                clinic.getClinicName(),
                clinic.getClinicAddress(),
                clinic.getClinicCity(),
                clinic.getClinicProvince(),
                clinic.getClinicPostal(),
                clinic.getClinicPhone(),
                clinic.getClinicFax());

        boolean appointmentInstructionsLookup = props.getBooleanProperty(
                "CONSULTATION_APPOINTMENT_INSTRUCTIONS_LOOKUP", "true");
        ConsultationLetterDto.Request reqSection = new ConsultationLetterDto.Request(
                reqFrm.pwb,
                reqFrm.referalDate,
                reqFrm.urgency,
                reqFrm.getServiceName(reqFrm.service),
                reqFrm.getAppointmentInstructionsLabel(),
                appointmentInstructionsLookup,
                IsPropertiesOn.isMultisitesEnable());

        ProfessionalSpecialist ps = reqFrm.getProfessionalSpecialist();
        ConsultationLetterDto.Specialist specialist = ps == null
                ? null
                : new ConsultationLetterDto.Specialist(
                        ps.getFormattedTitle(),
                        ps.getPhoneNumber(),
                        ps.getFaxNumber(),
                        ps.getStreetAddress());

        ConsultationLetterDto.Patient patient = new ConsultationLetterDto.Patient(
                reqFrm.patientName,
                reqFrm.patientAddress,
                reqFrm.patientPhone,
                reqFrm.patientCellPhone,
                reqFrm.patientWPhone,
                reqFrm.patientEmail,
                reqFrm.patientDOB,
                reqFrm.patientSex,
                reqFrm.patientHealthCardType,
                reqFrm.patientHealthNum,
                reqFrm.patientHealthCardVersionCode,
                reqFrm.appointmentDate,
                reqFrm.appointmentHour,
                reqFrm.appointmentMinute,
                reqFrm.appointmentPm,
                reqFrm.patientChartNo);

        ConsultationLetterDto.Clinical clinical = new ConsultationLetterDto.Clinical(
                reqFrm.reasonForConsultation,
                reqFrm.clinicalInformation,
                reqFrm.concurrentProblems,
                reqFrm.currentMedications,
                reqFrm.allergies,
                props.getProperty("significantConcurrentProblemsTitle", ""),
                props.getProperty("currentMedicationsTitle", ""));

        ConsultationLetterDto.Footer footer = resolveFooter(reqFrm, props);

        boolean signatureRequested = ConsultationPDFCreator.shouldRenderSignature(
                suppressSignature, signatureImageOverride, reqFrm.signatureImg);
        byte[] signatureBytes = null;
        if (signatureRequested) {
            DigitalSignatureManager sigManager =
                    (signatureImageOverride != null && signatureImageOverride.length > 0)
                            ? null
                            : SpringUtils.getBean(DigitalSignatureManager.class);
            signatureBytes = ConsultationPDFCreator.resolveSignatureBytes(
                    signatureImageOverride, reqFrm.signatureImg, reqFrm.demoNo, sigManager);
        }

        boolean logoRequested = props.getProperty("faxLogoInConsultation") != null;
        File logoFile = logoRequested ? ClinicLogoUtility.resolveConsultationLogo(reqFrm.siteName) : null;
        ConsultationLetterDto.Images images = new ConsultationLetterDto.Images(
                signatureRequested, signatureBytes, logoRequested, logoFile, null);

        return new ConsultationLetterDto(
                locale == null ? Locale.ENGLISH : locale,
                letterhead,
                reqSection,
                specialist,
                patient,
                clinical,
                footer,
                images);
    }

    static String resolveLetterheadName(EctConsultationFormRequestUtil reqFrm, ClinicData clinic) {
        String clinicName = clinic == null ? "" : nullToEmpty(clinic.getClinicName());
        String raw = reqFrm == null ? "" : nullToEmpty(reqFrm.letterheadName);
        if (raw.startsWith(PROGRAM_LETTERHEAD_PREFIX)) {
            try {
                int programId = Integer.parseInt(raw.substring(PROGRAM_LETTERHEAD_PREFIX.length()).trim());
                ProgramDao programDao = SpringUtils.getBean(ProgramDao.class);
                String programName = programDao.getProgramName(programId);
                return programName != null && !programName.isBlank() ? programName : clinicName;
            } catch (NumberFormatException e) {
                return clinicName;
            }
        }
        if (!raw.isBlank() && !"-1".equals(raw) && !raw.equals(clinicName)) {
            RxProviderData.Provider provider = new RxProviderData().getProvider(raw);
            if (provider != null && provider.getSurname() != null) {
                String firstName = nullToEmpty(provider.getFirstName());
                if (!"Dr".equals(reqFrm.letterheadTitle)) {
                    firstName = firstName.replace("Dr. ", "");
                }
                return (firstName + " " + provider.getSurname()).trim();
            }
        }
        return clinicName;
    }

    private static ConsultationLetterDto.Footer resolveFooter(
            EctConsultationFormRequestUtil reqFrm, CarlosProperties props) {
        boolean printReferring = props.getBooleanProperty("printPDF_referring_prac", "yes");
        boolean printFamilyDoc = props.getBooleanProperty("mrp_model", "yes");

        ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);

        String referringName = "";
        String referringOhip = "";
        if (printReferring && reqFrm.providerNo != null && !reqFrm.providerNo.isBlank()) {
            Provider referrer = providerDao.getProvider(reqFrm.providerNo);
            if (referrer != null) {
                referringName = nullToEmpty(referrer.getFormattedName());
                referringOhip = nullToEmpty(referrer.getOhipNo());
            }
        }

        String familyDocName = "";
        String familyDocOhip = "";
        if (printFamilyDoc && reqFrm.demoNo != null && !reqFrm.demoNo.isBlank()) {
            List<Provider> mrps = providerDao.getProviderByPatientId(ConversionUtils.fromIntString(reqFrm.demoNo));
            if (mrps != null && !mrps.isEmpty() && mrps.get(0) != null) {
                Provider mrp = mrps.get(0);
                familyDocName = nullToEmpty(mrp.getFormattedName());
                familyDocOhip = nullToEmpty(mrp.getOhipNo());
            }
        }

        return new ConsultationLetterDto.Footer(
                printReferring, referringName, referringOhip,
                printFamilyDoc, familyDocName, familyDocOhip);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
