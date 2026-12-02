/**
 * Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * The Pharmacists Clinic
 * Faculty of Pharmaceutical Sciences
 * University of British Columbia
 * Vancouver, British Columbia, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean;

import io.github.carlos_emr.carlos.prescript.util.DrugStrength;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.DoseText;
import io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails;
import java.util.Locale;
import java.util.Set;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;

/*
 * Author: Dennis Warren
 * Company: Colcamex Resources
 * Date: November 2014
 * For: UBC Pharmacy Clinic and McMaster Department of Family Medicine
 *
 * Defines medication data for:
 * 	WHAT I TAKE : Generic name / dose / delivery
 * 	HOW I TAKE IT : Once per day with food / bid, pid etc...
 * 	WHY I TAKE IT : ICD9 code / special reasons
 *  SPECIAL INSTRUCTIONS : additional instructions
 *
 */
public class BpmhDrug implements java.io.Serializable {

    private static final long serialVersionUID = 1L;
    private static final Set<String> HEADING_STRENGTH_UNITS = Set.of(
            "mg", "mcg", "g", "ml", "l", "iu", "u", "unit", "units", "%");

    private String id;
    private String demographicId;
    private String genericName;
    private String atc;
    private String customName;
    private String takeMin;
    private String takeMax;
    private String freqCode;
    private String duration;
    private String durUnit;
    private String quantity;
    private String repeat;
    private String prn;
    private String special;
    private String unit;
    private String method;
    private String drugForm;
    private String route;
    private String dosage;
    private String position;
    private String customInstructions;
    private String special_instruction;
    private String outsideProviderName;
    private String outsideProviderOhip;
    private String customNote;
    private String comment; // used as instructions in the BPMH. saved in drugs.comment
    // drug reason - why I take it - drugReason table
    private String codingSystem;
    private String code;
    private String comments; // used as Why I Take it custom comments. saved in drugReason.comments
    // dx interpret - diagnosticcode table

    private String what;
    private String how;
    private boolean dispenseUnitUnconfirmed;
    private String conflictingWrittenQuantity;
    private String conflictingChartQuantity;
    private String recordedMinimumOnly;
    private String recordedMaximumOnly;
    private String why;
    private String instruction;
    /** Patient-reported medication use recorded during BPMH review, supplementing rather than replacing chart directions. */
    private String patientReportedUse;

    /** Medication description entered directly on the BPMH form for a patient-reported item with no chart {@code Drug} row. */
    private String reportedMedication;

    /** Opaque digest of the chart medication row version and rendered BPMH summary that the clinician reviewed. */
    private String reviewedVersion;

    /** Display flag indicating the underlying chart row changed during review; does not replace {@link #reviewedVersion}. */
    private boolean reviewChanged;

    /** The review flag is retained in local history and used to display dispensing uncertainty. */
    @jakarta.xml.bind.annotation.XmlTransient
    public boolean isDispenseUnitUnconfirmed() {
        return dispenseUnitUnconfirmed;
    }

    public void setDispenseUnitUnconfirmed(boolean value) {
        dispenseUnitUnconfirmed = value;
    }

    /**
     * Returns the patient-reported medication use recorded during BPMH reconciliation.
     *
     * <p>This value supplements the chart directions displayed in {@link #getHow()} and does not replace them.</p>
     *
     * @return String the patient-reported use text, or {@code null} when none was entered
     */
    @jakarta.xml.bind.annotation.XmlTransient
    public String getPatientReportedUse() {
        return patientReportedUse;
    }

    /**
     * Sets the patient-reported medication use recorded during BPMH reconciliation.
     *
     * @param patientReportedUse String the patient-reported use text supplementing chart directions, or {@code null}
     */
    public void setPatientReportedUse(String patientReportedUse) {
        this.patientReportedUse = patientReportedUse;
    }

    /**
     * Returns the free-text medication name/strength entered for a patient-reported row that has no chart {@code Drug} record.
     *
     * @return String the patient-reported medication description, or {@code null} for chart-backed rows
     */
    @jakarta.xml.bind.annotation.XmlTransient
    public String getReportedMedication() {
        return reportedMedication;
    }

    /**
     * Sets the free-text medication name/strength for a patient-reported row that has no chart {@code Drug} record.
     *
     * @param reportedMedication String the patient-reported medication description, or {@code null}
     */
    public void setReportedMedication(String reportedMedication) {
        this.reportedMedication = reportedMedication;
    }

    /**
     * Returns the version digest of the chart medication row that the clinician reviewed when the BPMH form was loaded.
     *
     * @return String the reviewed chart row version digest, or {@code null} for patient-reported or historical rows
     */
    @jakarta.xml.bind.annotation.XmlTransient
    public String getReviewedVersion() {
        return reviewedVersion;
    }

    /**
     * Sets the version digest of the chart medication row that the clinician reviewed.
     *
     * @param reviewedVersion String the reviewed chart row version digest, or {@code null}
     */
    public void setReviewedVersion(String reviewedVersion) {
        this.reviewedVersion = reviewedVersion;
    }

    /**
     * Returns whether this row should be highlighted as new or changed since the clinician began reviewing the form.
     *
     * <p>This is a UI display flag only and does not replace {@link #getReviewedVersion()}.</p>
     *
     * @return boolean {@code true} if the chart row changed after review began
     */
    @jakarta.xml.bind.annotation.XmlTransient
    public boolean isReviewChanged() {
        return reviewChanged;
    }

    /**
     * Sets whether this row should be highlighted as new or changed since the clinician began reviewing the form.
     *
     * @param reviewChanged boolean {@code true} to mark the row as changed for display without replacing {@link #getReviewedVersion()}
     */
    public void setReviewChanged(boolean reviewChanged) {
        this.reviewChanged = reviewChanged;
    }

    /*
     * Treats what disease or reason?
     */
    public String getWhy() {
        if (this.why == null) {
            return "";
        }
        return this.why;
    }

    public void setWhy(String why) {
        this.why = why;
    }

    /*
     * Prescription details. Take once per day with food
     */
    public String getHow() {
        if (how == null) {
            usePrescriptionDirections(null, getSpecial_instruction(),
                    (!getCustomName().isBlank() && getDosage().isBlank())
                            || org.apache.commons.lang3.Strings.CI.equals(getUnit(), getDrugForm()) ? getUnit() : null,
                    isPrnFlagged());
        }
        return how;
    }

    /** Dispensing quantities that require reconciliation when the historical prescription and chart disagree. */
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    @jakarta.xml.bind.annotation.XmlTransient
    public String getConflictingWrittenQuantity() { return conflictingWrittenQuantity; }

    public void setConflictingWrittenQuantity(String value) { conflictingWrittenQuantity = value; }

    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    @jakarta.xml.bind.annotation.XmlTransient
    public String getConflictingChartQuantity() { return conflictingChartQuantity; }

    public void setConflictingChartQuantity(String value) { conflictingChartQuantity = value; }

    /** Recorded lower bound shown to the reviewer when the upper bound is unknown. */
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    @jakarta.xml.bind.annotation.XmlTransient
    public String getRecordedMinimumOnly() {
        return recordedMinimumOnly;
    }

    public void setRecordedMinimumOnly(String value) {
        recordedMinimumOnly = value;
    }

    /** Recorded upper bound shown to the reviewer when the lower bound is unknown. */
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    @jakarta.xml.bind.annotation.XmlTransient
    public String getRecordedMaximumOnly() {
        return recordedMaximumOnly;
    }

    public void setRecordedMaximumOnly(String value) {
        recordedMaximumOnly = value;
    }

    /** Compares only the values present in this chart row or saved snapshot. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    @jakarta.xml.bind.annotation.XmlTransient
    public String getConflictingWrittenRepeats() {
        return PrescriptionDispensingFooter.conflictingRepeats(getSpecial(), getRepeat());
    }

    /**
     * Builds the full directions for the English BPMH printout. When {@link #getHow()} is blank,
     * a chart medication shows a recorded one-sided dose with the other bound marked unconfirmed,
     * or an availability message if neither bound is known. Recorded quantity and repeat conflicts
     * follow the directions. A short page-one cell can point to the full text on a continuation
     * page. Patient-reported entries have their own use field.
     *
     * @return String printable directions and any review messages for this row
     */
    @com.fasterxml.jackson.annotation.JsonIgnore
    @jakarta.xml.bind.annotation.XmlTransient
    public String getHowForPrint() {
        String directions = getHow();
        if (directions.isBlank()) {
            if (StringUtils.isNotBlank(recordedMinimumOnly)) {
                directions = "Directions unconfirmed. Recorded minimum: " + recordedMinimumOnly + ". Maximum unconfirmed.";
            } else if (StringUtils.isNotBlank(recordedMaximumOnly)) {
                directions = "Directions unconfirmed. Recorded maximum: " + recordedMaximumOnly + ". Minimum unconfirmed.";
            } else if (StringUtils.isBlank(reportedMedication) && (StringUtils.isNotBlank(id) || StringUtils.isNotBlank(what))) {
                directions = "Unavailable";
            }
        }
        if (dispenseUnitUnconfirmed) directions += "\nVerify the dispensing unit against the original prescription.";
        if (conflictingWrittenQuantity != null && conflictingChartQuantity != null) {
            directions += "\nVerify dispensing quantity. Written: " + conflictingWrittenQuantity + ". Chart: " + conflictingChartQuantity + ".";
        }
        String writtenRepeats = getConflictingWrittenRepeats();
        if (writtenRepeats != null) {
            directions += "\nVerify repeats. Written: " + writtenRepeats + ". Chart: " + getRepeat() + ".";
        }
        return directions;
    }

    /**
     * Populates {@code how} from the recorded prescription directions, stripping only recognized Rx envelope lines
     * (medication heading, generated numeric {@code Qty: ... Repeats: ...} trailer, and duplicate pharmacy instruction)
     * so authored multi-line and taper steps stay intact.
     *
     * <p>When no authored direction line remains, falls back to structured dosing from {@code takeMin}, {@code takeMax},
     * {@code method}, {@code freqCode}, and {@code route} when both bounds and the administered unit are known.
     * A partial dose remains available for review with {@code how} empty
     * (and callers with a recorded {@code cdsDoseText} may then invoke {@link #useRecordedDoseText(String, String, boolean)}).
     * Always replaces {@code how}.</p>
     *
     * @param brandName String brand name used to recognize a generated heading line, or {@code null}
     * @param pharmacyInstruction String separate pharmacy instruction that may be duplicated in {@code special}, or {@code null}
     * @param doseUnit String verified administered dose unit to allow structured fallback, or {@code null} when callers
     *     intend to defer to {@link #useRecordedDoseText(String, String, boolean)} or when no unambiguous dose unit is recorded
     */
    public void usePrescriptionDirections(String brandName, String pharmacyInstruction, String doseUnit) {
        usePrescriptionDirections(brandName, pharmacyInstruction, doseUnit, isPrnFlagged());
    }

    /**
     * Populates {@code how} from recorded prescription directions or structured fallback dosing, appending {@code PRN}
     * to structured fallback output when {@code prn} is {@code true} while leaving authored directions unchanged.
     *
     * <p>Callers should pass {@code doseUnit = null} when no unambiguous dose unit is known or when deferring empty
     * authored directions to the CDS fallback {@link #useRecordedDoseText(String, String, boolean)}. Always replaces
     * {@code how}.</p>
     *
     * @param brandName String brand name used to recognize a generated heading line, or {@code null}
     * @param pharmacyInstruction String separate pharmacy instruction that may be duplicated in {@code special}, or {@code null}
     * @param doseUnit String verified administered dose unit for structured fallback, or {@code null}
     * @param prn boolean {@code true} if the source prescription is marked PRN (as needed)
     */
    public void usePrescriptionDirections(String brandName, String pharmacyInstruction, String doseUnit, boolean prn) {
        usePrescriptionDirections(brandName, pharmacyInstruction, doseUnit, prn, null);
    }

    /**
     * Uses recorded directions, recognizing a dispensing trailer by a known unit or package.
     * Historical free text in the dispense unit column cannot identify a trailer.
     *
     * @param brandName String medication heading, or null
     * @param pharmacyInstruction String separately recorded pharmacy instructions, or null
     * @param doseUnit String verified administered dose unit, or null
     * @param prn boolean whether structured fallback directions are as needed
     * @param dispenseUnit String separately stored dispense unit/package, or null
     */
    public void usePrescriptionDirections(String brandName, String pharmacyInstruction, String doseUnit, boolean prn,
            String dispenseUnit) {
        usePrescriptionDirections(brandName, pharmacyInstruction, doseUnit, prn, getQuantity(), dispenseUnit);
    }

    private void usePrescriptionDirections(String brandName, String pharmacyInstruction, String doseUnit, boolean prn,
            String dispenseQuantity, String dispenseUnit) {
        recordedMinimumOnly = null;
        recordedMaximumOnly = null;
        String text = StringUtils.defaultString(getSpecial()).replace("\r\n", "\n").replace('\r', '\n');
        int lineBreak = text.indexOf('\n');
        String first = lineBreak < 0 ? text : text.substring(0, lineBreak);
        String headingStrength = ObjectUtils.firstNonNull(medicationHeadingStrength(first, brandName),
                medicationHeadingStrength(first, getCustomName()), medicationHeadingStrength(first, getGenericName()));
        boolean hasHeading = headingStrength != null;
        if (hasHeading) {
            text = lineBreak < 0 ? "" : text.substring(lineBreak + 1);
            if (!headingStrength.isEmpty() && !containsProductField(DrugStrength.identityText(getWhat()),
                    DrugStrength.identityText(headingStrength))) {
                what = (getWhat() + " " + headingStrength).strip();
            }
        }
        String trustedUnit = RxUtil.isDispenseUnit(dispenseUnit) ? dispenseUnit : null;
        conflictingWrittenQuantity = PrescriptionDispensingFooter.conflictingQuantity(text, dispenseQuantity, trustedUnit);
        conflictingChartQuantity = conflictingWrittenQuantity == null ? null : RxUtil.recordedDispenseText(dispenseQuantity, trustedUnit);
        int repeats = NumberUtils.toInt(getRepeat(), -1);
        String body = PrescriptionDispensingFooter.beforeFooter(text, dispenseQuantity, trustedUnit, pharmacyInstruction,
                repeats < 0 ? null : repeats);
        boolean hasFooter = !body.equals(text);
        if (!hasFooter) {
            String legacyBody = RxUtil.stripDispensingTrailer(text, RxUtil.recordedDispenseText(dispenseQuantity, trustedUnit));
            hasFooter = !legacyBody.stripTrailing().equals(text.stripTrailing());
            if (hasFooter || hasHeading) body = withoutPharmacyInstruction(hasFooter ? legacyBody : body, pharmacyInstruction);
            else if (isDispensingInstruction(body) && body.strip().equals(normalizedPharmacyInstruction(pharmacyInstruction).strip())) {
                body = "";
            }
        }
        text = hasFooter ? PrescriptionDispensingFooter.removeLimitedUseCodes(body) : body;
        if (!text.isBlank()) {
            how = text;
            return;
        }
        useStructuredBounds(doseUnit, prn);
    }

    private static boolean isDispensingInstruction(String text) {
        String trimmed = text.stripLeading();
        String verb = "Dispense";
        return trimmed.length() > verb.length() && trimmed.regionMatches(true, 0, verb, 0, verb.length())
                && Character.isWhitespace(trimmed.charAt(verb.length())) && trimmed.stripTrailing().indexOf('\n') < 0;
    }

    private static String normalizedPharmacyInstruction(String instruction) {
        return StringUtils.defaultString(instruction).replace("\r\n", "\n").replace('\r', '\n').stripTrailing();
    }

    private static String withoutPharmacyInstruction(String text, String instruction) {
        if (StringUtils.isBlank(instruction)) return text;
        String pharmacy = normalizedPharmacyInstruction(instruction);
        String body = text.stripTrailing();
        if (body.equals(pharmacy)) return "";
        String suffix = "\n" + pharmacy;
        return body.endsWith(suffix) ? body.substring(0, body.length() - suffix.length()) : text;
    }

    /** Uses a dispensing amount provided separately from the BPMH row. */
    public void usePrescriptionDirections(String brandName, String pharmacyInstruction, String doseUnit,
            String dispenseQuantity, String dispenseUnit) {
        usePrescriptionDirections(brandName, pharmacyInstruction, doseUnit, isPrnFlagged(), dispenseQuantity, dispenseUnit);
    }

    private void useStructuredBounds(String doseUnit, boolean prn) {
        double minimum = NumberUtils.toDouble(getTakeMin(), Double.NaN);
        double maximum = NumberUtils.toDouble(getTakeMax(), Double.NaN);
        boolean hasMinimum = Double.isFinite(minimum) && minimum > 0;
        boolean hasMaximum = Double.isFinite(maximum) && maximum > 0;
        if (hasMinimum && missingBound(getTakeMax(), maximum)) {
            recordedMinimumOnly = RxUtil.recordedDoseText(getTakeMin(), doseUnit);
        } else if (hasMaximum && missingBound(getTakeMin(), minimum)) {
            recordedMaximumOnly = RxUtil.recordedDoseText(getTakeMax(), doseUnit);
        }
        if (!hasMinimum || !hasMaximum || minimum > maximum || StringUtils.isBlank(doseUnit)) {
            how = "";
            return;
        }
        String amount = getTakeMin();
        if (minimum < maximum) {
            amount += " to " + getTakeMax();
        }
        setStructuredDirections(amount + " " + doseUnit, prn);
    }

    private static boolean missingBound(String text, double value) {
        // A null database bound reads as zero. The legacy editor also used -1 for missing.
        return text.isBlank() || value == 0 || value == -1;
    }

    /**
     * Populates {@code how} from a CDS-recorded dose string when authored directions were blank.
     *
     * <p>A bare amount or written range uses the separately recorded dose unit.</p>
     *
     * @param dose String recorded CDS dose text (must be non-null)
     * @param doseUnit String verified administered dose unit to append when {@code dose} is unitless, or {@code null}
     */
    public void useRecordedDoseText(String dose, String doseUnit) {
        useRecordedDoseText(dose, doseUnit, isPrnFlagged());
    }

    /**
     * Populates {@code how} from a CDS-recorded dose string when authored directions were blank, optionally appending
     * {@code PRN} when the prescription is flagged as needed. Always replaces {@code how}.
     *
     * @param dose String recorded CDS dose text (must be non-null)
     * @param doseUnit String verified administered dose unit to append when {@code dose} is unitless, or {@code null}
     * @param prn boolean {@code true} if the source prescription is marked PRN (as needed)
     */
    public void useRecordedDoseText(String dose, String doseUnit, boolean prn) {
        recordedMinimumOnly = null;
        recordedMaximumOnly = null;
        setStructuredDirections(RxUtil.recordedDoseText(dose, doseUnit), prn);
    }

    private boolean isPrnFlagged() {
        String value = StringUtils.trimToEmpty(getPrn());
        return Boolean.parseBoolean(value) || org.apache.commons.lang3.Strings.CI.equals("PRN", value);
    }

    private void setStructuredDirections(String amount, boolean prn) {
        String frequency = getFreqCode();
        boolean appendPrn = prn && !hasPrnToken(frequency);
        how = String.join(" ", java.util.stream.Stream.of(getMethod(), amount, frequency, getRoute(),
                        appendPrn ? "as needed (PRN)" : null)
                .filter(StringUtils::isNotBlank).toList());
    }

    private static boolean hasPrnToken(String text) {
        if (StringUtils.isBlank(text)) return false;
        int start = 0;
        while (start < text.length()) {
            while (start < text.length() && !Character.isLetterOrDigit(text.charAt(start))) start++;
            int end = start;
            while (end < text.length() && Character.isLetterOrDigit(text.charAt(end))) end++;
            if (org.apache.commons.lang3.Strings.CI.equals("PRN", text.substring(start, end))) {
                return true;
            }
            start = end;
        }
        return false;
    }

    /** Returns a heading's unrecorded written strength, empty for an already represented heading, or null. */
    private String medicationHeadingStrength(String first, String name) {
        if (StringUtils.isBlank(name)) return null;
        String heading = first.strip();
        String trimmedName = name.strip();
        if (heading.equals(trimmedName)) return "";
        if (!heading.startsWith(trimmedName + " ")) return null;
        String suffix = heading.substring(trimmedName.length() + 1).strip();
        String dosageText = getDosage().strip();
        if (dosageText.isEmpty()) {
            int numberEnd = DoseText.numberEnd(suffix, 0);
            return numberEnd > 0 && HEADING_STRENGTH_UNITS.contains(suffix.substring(numberEnd).strip().toLowerCase(Locale.ROOT))
                    ? suffix : null;
        }
        String dosageWithUnit = (dosageText + " " + getUnit().strip()).strip();
        return DrugStrength.sameIdentityText(suffix, dosageText) || DrugStrength.sameIdentityText(suffix, dosageWithUnit)
                ? "" : null;
    }

    public void setHow(String how) {
        this.how = how;
    }

    /*
     * Drug Generic name, Strength, Dose/Delivery
     */
    public String getWhat() {
        if (StringUtils.isNotBlank(reportedMedication)) {
            return reportedMedication;
        }

        if (this.what != null) {
            return this.what;
        }

        return describeProduct(null);
    }

    /** Retains the chart product and ordered ingredient strengths in the reviewed and printed summary. */
    public void useChartProduct(String brandName, String components) {
        what = describeProduct(brandName);
        if (components == null) return;
        MedicationDetails recorded = MedicationDetails.read(null, null, null, components);
        if (recorded.isComponentDataInvalid()) {
            what = (what + " (component details unavailable)").strip();
            return;
        }
        String details = recorded.getComponents().stream().filter(java.util.Objects::nonNull)
                .map(item -> String.join(" ", java.util.stream.Stream.of(item.getName(), item.getStrength(), item.getUnit())
                        .filter(StringUtils::isNotBlank).toList()))
                .filter(StringUtils::isNotBlank).collect(java.util.stream.Collectors.joining(" + "));
        if (!details.isEmpty() && !what.equals(details)) what = what.isEmpty() ? details : what + " (" + details + ")";
    }

    private String describeProduct(String brandName) {
        String name = StringUtils.firstNonBlank(getGenericName(), getCustomName(), brandName, "");
        StringBuilder text = new StringBuilder(StringUtils.defaultString(name));
        String dosage = getDosage().strip();
        if (!dosage.isEmpty() && (DoseText.numberEnd(dosage, 0) == dosage.length() || dosage.matches("\\d++(?:\\h++\\d++/\\d++|/\\d++|\\h*+[-–]\\h*+\\d++(?:/\\d++)?+)"))
                && !getUnit().isBlank()) {
            // If the product name shows a different strength, keep this recorded amount and its unit together.
            dosage = (dosage + " " + getUnit()).strip();
        }
        for (String field : java.util.List.of(dosage, getUnit(), getDrugForm())) {
            if (field.isBlank()) continue;
            if (!containsProductField(DrugStrength.identityText(text.toString()), DrugStrength.identityText(field))) {
                if (!text.isEmpty()) text.append(' ');
                text.append(field);
            }
        }
        return text.toString();
    }

    private static boolean containsProductField(String product, String field) {
        boolean numeric = Character.isDigit(field.charAt(0)) || field.charAt(0) == '.';
        String before = numeric ? "[#\\p{L}\\d.\\p{Pd}]" : "[\\p{L}]";
        String after = numeric ? "(?![\\d.\\p{Pd}])" : "(?![\\p{L}\\d])";
        if (numeric && DoseText.numberEnd(field, 0) == field.length()) after += "(?!\\h*[/⁄∕])";
        var matcher = java.util.regex.Pattern.compile("(?<!" + before + ")" + java.util.regex.Pattern.quote(field)
                + after, java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE).matcher(product);
        while (matcher.find()) {
            if (numeric) {
                int start = matcher.start();
                while (start > 0) {
                    char previous = product.charAt(start - 1);
                    if (!Character.isWhitespace(previous) && !Character.isSpaceChar(previous)) break;
                    start--;
                }
                if (start > 0 && "/⁄∕".indexOf(product.charAt(start - 1)) >= 0) continue;
            }
            if (!DrugStrength.sameIdentityText(matcher.group(), field)) continue;
            int end = matcher.end();
            if (end == product.length() || !Character.isLetter(product.codePointAt(end))
                    || Character.isDigit(field.charAt(field.length() - 1))
                    && DrugStrength.startsWithStrengthUnit(product, end)) return true;
        }
        return false;
    }

    public void setWhat(String what) {
        this.what = what;
    }

    /*
     * Additional special instructions
     *
     */
    public String getInstruction() {
        return this.instruction;
    }

    public void setInstruction(String instruction) {
        this.instruction = instruction;
    }


    // -------------------------------JPA POJO------------------------------------- //

    public String getTakeMin() {
        if (this.takeMin == null) {
            return "";
        }
        return takeMin;
    }

    public void setTakeMin(String takeMin) {
        this.takeMin = takeMin;
    }

    public String getTakeMax() {
        if (this.takeMax == null) {
            return "";
        }
        return takeMax;
    }

    public void setTakeMax(String takeMax) {
        this.takeMax = takeMax;
    }

    public String getFreqCode() {
        if (this.freqCode == null) {
            return "";
        }
        return freqCode;
    }

    public void setFreqCode(String freqCode) {
        this.freqCode = freqCode;
    }

    public String getDurUnit() {
        return durUnit;
    }

    public void setDurUnit(String durUnit) {
        this.durUnit = durUnit;
    }

    public String getDuration() {
        return duration;
    }

    public void setDuration(String duration) {
        this.duration = duration;
    }

    public String getQuantity() {
        return quantity;
    }

    public void setQuantity(String quantity) {
        this.quantity = quantity;
    }

    public String getRepeat() {
        return repeat;
    }

    public void setRepeat(String repeat) {
        this.repeat = repeat;
    }

    public String getPrn() {
        return prn;
    }

    public void setPrn(String prn) {
        this.prn = prn;
    }

    public String getSpecial() {
        return special;
    }

    public void setSpecial(String special) {
        this.special = special;
    }

    public String getUnit() {
        if (unit == null) {
            return "";
        }
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public String getMethod() {
        if (this.method == null) {
            return "";
        }
        return method;
    }

    public void setMethod(String method) {
        this.method = method;
    }

    public String getRoute() {
        if (this.route == null) {
            return "";
        }
        return route;
    }

    public void setRoute(String route) {
        this.route = route;
    }

    public String getDosage() {
        if (dosage == null) {
            return "";
        }
        return dosage;
    }

    public void setDosage(String dosage) {
        this.dosage = dosage;
    }

    public String getPosition() {
        return position;
    }

    public void setPosition(String position) {
        this.position = position;
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public String getCodingSystem() {
        return codingSystem;
    }

    public void setCodingSystem(String codingSystem) {
        this.codingSystem = codingSystem;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getComments() {
        return comments;
    }

    public void setComments(String comments) {
        this.comments = comments;
    }

    public String getSpecial_instruction() {
        if (this.special_instruction == null) {
            return "";
        }
        return special_instruction;
    }

    public void setSpecial_instruction(String special_instruction) {
        this.special_instruction = special_instruction;
    }

    public String getGenericName() {
        if (genericName == null) {
            return "";
        }
        return genericName;
    }

    public void setGenericName(String genericName) {
        this.genericName = genericName;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getDemographicId() {
        return demographicId;
    }

    public void setDemographicId(String demographicId) {
        this.demographicId = demographicId;
    }

    public String getAtc() {
        return atc;
    }

    public void setAtc(String atc) {
        this.atc = atc;
    }

    public String getCustomName() {
        if (customName == null) {
            return "";
        }
        return customName;
    }

    public void setCustomName(String customName) {
        this.customName = customName;
    }

    public String getDrugForm() {
        if (this.drugForm == null) {
            return "";
        }
        return drugForm;
    }

    public void setDrugForm(String drugForm) {
        this.drugForm = drugForm;
    }

    public String getCustomInstructions() {
        if (this.customInstructions == null) {
            return "";
        }
        return customInstructions;
    }

    public void setCustomInstructions(String customInstructions) {
        this.customInstructions = customInstructions;
    }

    public String getOutsideProviderName() {
        return outsideProviderName;
    }

    public void setOutsideProviderName(String outsideProviderName) {
        this.outsideProviderName = outsideProviderName;
    }

    public String getOutsideProviderOhip() {
        return outsideProviderOhip;
    }

    public void setOutsideProviderOhip(String outsideProviderOhip) {
        this.outsideProviderOhip = outsideProviderOhip;
    }

    public String getCustomNote() {
        return customNote;
    }

    public void setCustomNote(String customNote) {
        this.customNote = customNote;
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() + "[protected]";
    }

}
