/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026. Derived from FrmCustomedPDFServlet.
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.ISO36612;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.data.RxProviderData;
import io.github.carlos_emr.carlos.prescript.data.RxSatelliteClinicAddress;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.providers.data.ProSignatureData;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/**
 * Takes a prescription for a fax from the record.
 *
 * <p>The fax leaves the clinic under the stored signature of the prescriber. So the drugs, the notes, the prescriber, the
 * patient, the date, the clinic and the note about a reprint are those of the record, never those of the request: an old
 * preview or a changed request could otherwise put other drugs or another patient above the signature. The request only says in
 * which order the drugs are, and which of the clinics that the prescriber can choose is meant.</p>
 */
@Component
public class RxFaxContentLoader {

    private static final Logger log = MiscUtils.getLogger();
    private static final String TELEPHONE_LABEL = "RxPreview.msgTel";

    private final ProviderDao providers;
    private final DemographicManager patients;
    private final SiteDao sites;

    public RxFaxContentLoader(ProviderDao providers, DemographicManager patients, SiteDao sites) {
        this.providers = providers;
        this.patients = patients;
        this.sites = sites;
    }

    /**
     * @param reviewed the page sends what the user reviewed, and the fax has to agree with it
     * @return nothing if the record has no drugs, an incomplete one, or no patient
     * @throws StalePreviewException if a drug was voided since, or if the record is no longer what the user reviewed
     */
    Optional<PrintedPrescription> load(Prescription prescription, RxPrescriptionPdfForm form, boolean reviewed,
                                       LoggedInInfo user, HttpServletRequest request) {
        if (prescription == null || prescription.getDemographicId() == null) {
            return Optional.empty();
        }
        List<RxPrescriptionData.Prescription> drugs =
                new RxPrescriptionData().getPrescriptionsByScriptNo(form.script(), prescription.getDemographicId());
        Optional<List<String>> lines = lines(drugs);
        if (lines.isEmpty()) {
            return Optional.empty();
        }
        String newline = System.lineSeparator();
        List<String> ordered;
        if (reviewed) {
            // The same rows as those of the fax: a drug can be added while the notes and the signature stay the same.
            if (!RxPreviewSnapshot.printReview(prescription, drugs).equals(form.previewReview())) {
                throw new StalePreviewException();
            }
            ordered = RxFaxLines.inReviewedOrder(form.previewMedication(), drugs, lines.get());
        } else {
            ordered = RxFaxLines.inShownOrder(lines.get(), RxFaxLines.shown(form.rx(), newline));
        }

        Locale locale = LocaleUtils.resolveBundleLocale(request);
        String prescriberNo = prescription.getProviderNo();
        Provider prescriber = isBlank(prescriberNo) ? null : providers.getProvider(prescriberNo);
        String name = name(prescriberNo, prescriber);
        Optional<PrintedPrescription.Patient> patient = patient(user, prescription.getDemographicId(), locale);
        if (patient.isEmpty()) {
            return Optional.empty();
        }
        PrintedPrescription.Reprint reprint = reprint(request.getSession(false), prescription, drugs.getFirst());
        PrintedPrescription content = new PrintedPrescription(clinic(prescriberNo, form.scAddress(), locale), patient.get(), name,
                prescriber == null ? "" : text(prescriber.getPractitionerNo()), date(drugs), RxFaxLines.text(ordered, newline),
                text(prescription.getComments()), reprint);
        if (reviewed) {
            requireSameReprint(form, reprint);
        }
        return Optional.of(content);
    }

    /** @return the text of each drug; nothing if there is none or one without a text */
    private static Optional<List<String>> lines(List<RxPrescriptionData.Prescription> drugs) {
        List<String> lines = new ArrayList<>();
        for (RxPrescriptionData.Prescription drug : drugs) {
            // A voided order can keep its text. The whole signed prescription is refused, instead of a fax without one line.
            if (drug.isVoidedOrSuperseded()) {
                throw new StalePreviewException();
            }
            String line = RxFaxLines.ofRecord(drug, System.lineSeparator());
            if (isBlank(line)) {
                log.warn("Refusing to fax prescription with an incomplete drug line");
                return Optional.empty();
            }
            lines.add(line);
        }
        if (lines.isEmpty()) {
            log.warn("Refusing to fax prescription: its record has no drug lines");
            return Optional.empty();
        }
        return Optional.of(lines);
    }

    /** The text that the prescriber chose for the signature line, or else the name. */
    private static String name(String prescriberNo, Provider prescriber) {
        if (isBlank(prescriberNo)) {
            return "";
        }
        ProSignatureData chosen = new ProSignatureData();
        if (chosen.hasSignature(prescriberNo)) {
            return text(chosen.getSignature(prescriberNo));
        }
        return prescriber == null ? "" : (text(prescriber.getFirstName()) + " " + text(prescriber.getLastName())).trim();
    }

    /** The latest day among the drugs, as in the preview. */
    private static String date(List<RxPrescriptionData.Prescription> drugs) {
        Date latest = null;
        for (RxPrescriptionData.Prescription drug : drugs) {
            Date date = drug.getRxDate();
            if (date != null && (latest == null || date.after(latest))) {
                latest = date;
            }
        }
        return latest == null ? "" : RxUtil.DateToString(latest, "MMMM d, yyyy");
    }

    /**
     * The clinic of the prescriber, also if somebody else sends the fax. The printed fax number is the official one of the
     * clinic, which the pharmacy calls back, and not that of the line that sends.
     *
     * @param block the satellite clinic that the page sent. Only one that this prescriber can choose counts
     */
    private PrintedPrescription.Clinic clinic(String prescriberNo, String block, Locale locale) {
        RxProviderData.Provider clinic = prescriberNo == null ? null : new RxProviderData().getProvider(prescriberNo);
        if (RxSatelliteClinicAddress.clinicPart(block) != null) {
            // The offered block and not that of the request: it is composed with each value encoded once.
            String offered = RxSatelliteClinicAddress.offeredBlock(RxSatelliteClinicAddress.blocksFor(sites, prescriberNo,
                    SafeEncode.forHtml(LocaleUtils.getMessage(locale, TELEPHONE_LABEL)),
                    SafeEncode.forHtml(LocaleUtils.getMessage(locale, "RxPreview.msgFax"))), block);
            if (offered != null) {
                return PrintedPrescription.Clinic.satellite(offered);
            }
            log.warn("Fax named a satellite clinic block its prescriber is not offered; using the main clinic header");
        }
        if (clinic == null) {
            return new PrintedPrescription.Clinic("", "", "", false);
        }
        // The preview prints the name without the number of the clinic, too.
        String heading = text(clinic.getClinicName()).replaceAll("\\(\\d{6}\\)", "") + "\n" + text(clinic.getClinicAddress())
                + "\n" + text(clinic.getClinicCity()) + "   " + text(clinic.getClinicPostal());
        return new PrintedPrescription.Clinic(heading, text(clinic.getClinicPhone()), text(clinic.getClinicFax()), false);
    }

    /** @return nothing without a patient: a signed prescription without a name is no valid fax */
    private Optional<PrintedPrescription.Patient> patient(LoggedInInfo user, Integer patientNo, Locale locale) {
        Demographic patient;
        try {
            patient = patients.getDemographic(user, patientNo);
        } catch (PatientDirectiveException refused) {
            log.warn("Refusing to fax prescription: a directive refused the demographic read ({})",
                    refused.getClass().getSimpleName());
            return Optional.empty();
        }
        if (patient == null) {
            log.warn("Refusing to fax prescription: its demographic row is missing");
            return Optional.empty();
        }
        String province = patient.getProvince() == null ? "" : ISO36612.forAddress(patient.getProvince());
        return Optional.of(new PrintedPrescription.Patient((text(patient.getFirstName()) + " " + text(patient.getLastName())).trim(),
                RxUtil.DateToString(patient.getBirthDay() == null ? null : patient.getBirthDay().getTime(), "MMM d, yyyy"),
                text(patient.getAddress()), cityPostal(text(patient.getCity()), province, text(patient.getPostal())),
                text(patient.getHin()),
                LocaleUtils.getMessage(locale, TELEPHONE_LABEL) + ": " + text(patient.getPhone()),
                // The preview has no chart number, so there is none in the fax.
                ""));
    }

    /**
     * City, province and postal code as the preview writes them: "Hamilton, ON L8S 4L8", "ON L8S 4L8" and, without a province,
     * "Hamilton  L8S 4L8" with two spaces. Change it here and in {@code rx/Preview2.jsp} together.
     */
    static String cityPostal(String city, String province, String postal) {
        String separator = " ";
        if (!province.trim().isEmpty()) {
            separator = city.trim().isEmpty() ? "" : ", ";
        }
        return city + separator + province + " " + postal;
    }

    /** A reprint is one that was opened for this patient, with this prescription. */
    private static PrintedPrescription.Reprint reprint(HttpSession session, Prescription prescription,
                                                       RxPrescriptionData.Prescription first) {
        RxReprintWorkspace.Entry reprint = RxReprintWorkspace.find(session, prescription.getDemographicId());
        boolean reprinting = reprint != null && reprint.bean().getStashSize() > 0
                && String.valueOf(prescription.getId()).equals(reprint.bean().getStashItem(0).getScript_no());
        return reprinting ? new PrintedPrescription.Reprint(Objects.toString(first.getPrintDate(), ""),
                String.valueOf(first.getNumPrints())) : null;
    }

    /** Another window can replace the reprint of this patient without a change of the drugs. */
    private static void requireSameReprint(RxPrescriptionPdfForm form, PrintedPrescription.Reprint reprint) {
        // A first print sends none of the three. A reprint without a known first day sends an empty day.
        String reviewed = Objects.toString(form.rxReprint(), "false");
        String day = "true".equals(reviewed) ? form.origPrintDate() : text(form.origPrintDate());
        if (!reviewed.equals(String.valueOf(reprint != null)) || !(reprint == null ? "" : reprint.originalDate()).equals(day)
                || !(reprint == null ? "" : reprint.count()).equals(text(form.numPrints()))) {
            throw new StalePreviewException();
        }
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    private static String text(String value) {
        return Objects.toString(value, "");
    }
}
