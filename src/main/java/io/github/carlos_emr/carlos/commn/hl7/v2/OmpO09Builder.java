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
 */

package io.github.carlos_emr.carlos.commn.hl7.v2;

import io.github.carlos_emr.carlos.phone.PhoneWire;

import java.io.UnsupportedEncodingException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import java.util.Base64;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.adapter.XtnPhoneComposer;
import io.github.carlos_emr.carlos.commn.Gender;
import io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.cds.security.CdsNativeBaselineKeys;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDrugReferenceLookupService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportConfigurationService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportedDispenseUnitResolver;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.DoseText;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;

import io.github.carlos_emr.CarlosProperties;
import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.model.DataTypeException;
import ca.uhn.hl7v2.model.v26.datatype.CQ;
import ca.uhn.hl7v2.model.v26.datatype.CWE;
import ca.uhn.hl7v2.model.v26.datatype.CX;
import ca.uhn.hl7v2.model.v26.datatype.DTM;
import ca.uhn.hl7v2.model.v26.datatype.FT;
import ca.uhn.hl7v2.model.v26.datatype.RPT;
import ca.uhn.hl7v2.model.v26.datatype.XAD;
import ca.uhn.hl7v2.model.v26.datatype.XCN;
import ca.uhn.hl7v2.model.v26.datatype.XON;
import ca.uhn.hl7v2.model.v26.datatype.XPN;
import ca.uhn.hl7v2.model.v26.datatype.XTN;
import ca.uhn.hl7v2.model.v26.group.OMP_O09_ORDER;
import ca.uhn.hl7v2.model.v26.group.OMP_O09_PATIENT;
import ca.uhn.hl7v2.model.v26.group.OMP_O09_TIMING;
import ca.uhn.hl7v2.model.v26.message.OMP_O09;
import ca.uhn.hl7v2.model.v26.segment.MSH;
import ca.uhn.hl7v2.model.v26.segment.NTE;
import ca.uhn.hl7v2.model.v26.segment.ORC;
import ca.uhn.hl7v2.model.v26.segment.PID;
import ca.uhn.hl7v2.model.v26.segment.RXO;
import ca.uhn.hl7v2.model.v26.segment.SFT;
import ca.uhn.hl7v2.model.v26.segment.TQ1;

/**
 * Builds HL7 v2.6 OMP_O09 (Pharmacy/Treatment Order) messages for prescription data.
 *
 * <p>Used by {@link io.github.carlos_emr.carlos.web.PrescriptionQrCodeUIBean} to generate
 * QR codes containing prescription data in HL7 format.
 *
 * <p>Extracted from the removed Oscar-to-Oscar communication package. Contains the
 * HL7 segment-filling utilities that were previously in DataTypeUtils, scoped to
 * only what OMP_O09 message construction requires.
 *
 * @since 2026-04-03
 */
public final class OmpO09Builder {
    private static final Logger logger = MiscUtils.getLogger();

    private static final Pattern NULL_IDENTIFIER = Pattern.compile("[Nn][Uu][Ll][Ll]");
    private static final String HL7_VERSION_ID = "2.6";
    private static final int NTE_COMMENT_MAX_SIZE = 65536;
    private static final SimpleDateFormat dateTimeFormatter = new SimpleDateFormat("yyyyMMddHHmmss");

    private OmpO09Builder() {
        // not meant to be instantiated
    }

    /**
     * Collaborators used lazily when building prescription QR messages.
     *
     * @param patientHistory      IntFunction returning chart orders for a patient id
     * @param drugReferenceLookup Supplier returning the DrugRef lookup service when verifying a DIN
     * @param receipts            ReceiptReader reading sealed CDS medication receipts when needed
     * @param baselineKeys        Supplier returning baseline verification keys when needed
     */
    public record Dependencies(
            IntFunction<List<Drug>> patientHistory,
            Supplier<CdsExportDrugReferenceLookupService> drugReferenceLookup,
            CdsImportedDispenseUnitResolver.ReceiptReader receipts,
            Supplier<CdsNativeBaselineKeys> baselineKeys) {

        /**
         * Builds lazy dependency providers backed by the supplied Spring beans.
         *
         * @param drugDao             DrugDao returning chart orders
         * @param drugReferenceLookup CdsExportDrugReferenceLookupService verifying DIN entries
         * @param preparations        CdsImportPreparationDao reading sealed receipts
         * @param configuration       CdsImportConfigurationService supplying baseline keys
         * @return Dependencies provider bundle
         */
        public static Dependencies of(
                DrugDao drugDao,
                CdsExportDrugReferenceLookupService drugReferenceLookup,
                CdsImportPreparationDao preparations,
                CdsImportConfigurationService configuration) {
            return new Dependencies(
                    drugDao::findByDemographicId,
                    () -> drugReferenceLookup,
                    (patient, targets, rows) ->
                            preparations.forEachMedicationReceipt(patient, targets, rows),
                    () -> configuration.nativeBaselineKeys());
        }
    }

    /**
     * Builds an OMP_O09 HL7 message from a prescription with its associated drugs.
     *
     * @param clinic       Clinic the clinic issuing the prescription
     * @param provider     Provider the prescribing provider
     * @param demographic  Demographic the patient
     * @param prescription Prescription the prescription record
     * @param drugs        List of Drug objects in this prescription
     * @param dependencies Dependencies lazy collaborators for DIN and dispense-unit verification
     * @return OMP_O09 the constructed HL7 message
     * @throws HL7Exception if HL7 message construction fails
     * @throws UnsupportedEncodingException if encoding fails
     */
    public static OMP_O09 makeOmpO09(Clinic clinic, Provider provider, Demographic demographic, Prescription prescription, List<Drug> drugs, Dependencies dependencies) throws HL7Exception, UnsupportedEncodingException {
        return makeOmpO09(clinic, provider, demographic, prescription, drugs, Map.of(), dependencies);
    }

    /**
     * Build the message with the chart's separate phone extensions.
     *
     * @param clinic            Clinic the clinic issuing the prescription
     * @param provider          Provider the prescribing provider
     * @param demographic       Demographic the patient
     * @param prescription      Prescription the prescription record
     * @param drugs             List of Drug objects in this prescription
     * @param patientExtensions Map of chart phone extensions
     * @param dependencies      Dependencies lazy collaborators for DIN and dispense-unit verification
     * @return OMP_O09 the constructed HL7 message
     * @throws HL7Exception if HL7 message construction fails
     * @throws UnsupportedEncodingException if encoding fails
     */
    public static OMP_O09 makeOmpO09(Clinic clinic, Provider provider, Demographic demographic,
                                     Prescription prescription, List<Drug> drugs, Map<String, String> patientExtensions,
                                     Dependencies dependencies)
            throws HL7Exception, UnsupportedEncodingException {
        OMP_O09 prescriptionMsg = new OMP_O09();

        fillMsh(prescriptionMsg.getMSH(), new Date(), clinic.getClinicName(), "OMP", "O09", "OMP_O09", HL7_VERSION_ID);
        fillSft(prescriptionMsg.getSFT(), CarlosProperties.getBuildTag(), CarlosProperties.getBuildDate());

        OMP_O09_PATIENT patient = prescriptionMsg.getPATIENT();
        fillPid(patient.getPID(), 1, demographic, patientExtensions);

        String rxComments = prescription.getComments();
        if (rxComments != null)
            fillNte(prescriptionMsg.getNTE(0), "Rx Comments", null, rxComments.getBytes());

        int drugCounter = 0;
        Map<String, Boolean> verifiedDins = new HashMap<>();
        var dispensing = resolveDispenseUnits(drugs, dependencies);
        for (Drug drug : drugs) {
            OMP_O09_ORDER order = prescriptionMsg.getORDER(drugCounter);
            fillOrc(order, prescription, provider, clinic);
            fillTq1(order, drug);
            fillRxo(order.getRXO(), drug, verifiedDins, dispensing.state(drug), dependencies);

            String special = drug.getSpecial();
            if (special != null) fillNte(order.getNTE(0), "Prescription Text", null, special.getBytes());

            drugCounter++;
        }

        return (prescriptionMsg);
    }

    static void fillRxo(RXO rxo, Drug drug, Dependencies dependencies) throws HL7Exception {
        fillRxo(rxo, drug, new HashMap<>(), resolveDispenseUnits(List.of(drug), dependencies).state(drug), dependencies);
    }

    private static CdsImportedDispenseUnitResolver resolveDispenseUnits(List<Drug> drugs, Dependencies dependencies) {
        var recorded = drugs.stream().filter(drug -> RxUtil.hasUnitName(drug.getUnitName())).toList();
        return CdsImportedDispenseUnitResolver.resolveWithHistory(recorded,
                dependencies.patientHistory(), dependencies.receipts(), dependencies.baselineKeys());
    }

    private static String verifiedDin(Drug drug, Map<String, Boolean> verifiedDins, Dependencies dependencies) {
        String din = drug.getRegionalIdentifier();
        String catalogue = drug.getGcnSeqNo();
        if (din == null || !din.matches("[0-9]{8}") || catalogue == null || !catalogue.matches("[0-9]{1,10}")
                || Long.parseLong(catalogue) == 0L) return null;
        Boolean verified = verifiedDins.get(din);
        if (verified == null) {
            try {
                var reference = dependencies.drugReferenceLookup().get().read(din);
                verified = reference != null && din.equals(reference.din());
            } catch (java.io.IOException unavailable) {
                logger.warn("DrugRef could not verify a product identifier for the prescription QR. {}",
                        LogSafe.exceptionTrace(unavailable));
                verified = false;
            }
            verifiedDins.put(din, verified);
        }
        return verified ? din : null;
    }

    private static void fillRxo(RXO rxo, Drug drug, Map<String, Boolean> verifiedDins,
            CdsImportedDispenseUnitResolver.State dispenseState, Dependencies dependencies) throws HL7Exception {
        boolean unconfirmedDispenseUnit = RxUtil.hasUnitName(drug.getUnitName())
                && dispenseState != CdsImportedDispenseUnitResolver.State.CONFIRMED;
        CWE drugType = rxo.getRequestedGiveCode();

        StringBuilder drugTypeSb = new StringBuilder();
        if (StringUtils.isNotBlank(drug.getGenericName())) drugTypeSb.append(drug.getGenericName());
        if (StringUtils.isNotBlank(drug.getBrandName())) {
            drugTypeSb.append('(');
            drugTypeSb.append(drug.getBrandName());
            drugTypeSb.append(')');
        }
        if (drugTypeSb.length() == 0 && StringUtils.isNotBlank(drug.getCustomName())) {
            drugTypeSb.append(drug.getCustomName());
        }
        drugType.getText().setValue(wireText(drugTypeSb.toString()));
        String din = verifiedDin(drug, verifiedDins, dependencies);
        if (din != null) {
            drugType.getIdentifier().setValue(din);
            drugType.getNameOfCodingSystem().setValue("DIN");
        }
        String doseUnit = RxUtil.recordedDoseUnit(drug.getUnit(), drug.getDrugForm(), drug.getDosage(), drug.getCdsDoseText());
        float minimum = drug.getTakeMin();
        float maximum = drug.getTakeMax();
        if (doseUnit != null) {
            String doseText = drug.getCdsDoseText();
            if (StringUtils.isNotBlank(doseText)) {
                if (RxUtil.isStringToNumber(doseText)) {
                    rxo.getRequestedGiveAmountMinimum().setValue(DoseText.of(new java.math.BigDecimal(doseText.trim())));
                }
                rxo.getRequestedGiveUnits().getText().setValue(wireText(doseUnit));
            } else if (Float.isFinite(minimum) && Float.isFinite(maximum) && minimum > 0 && maximum >= minimum) {
                rxo.getRequestedGiveAmountMinimum().setValue(DoseText.of(minimum));
                if (maximum > minimum) {
                    rxo.getRequestedGiveAmountMaximum().setValue(DoseText.of(maximum));
                }
                rxo.getRequestedGiveUnits().getText().setValue(wireText(doseUnit));
            }
        }
        String quantity = drug.getQuantity();
        var dispenseAmount = RxUtil.isStringToNumber(quantity) ? new java.math.BigDecimal(quantity.trim()) : null;
        String unitName = unconfirmedDispenseUnit ? null : RxUtil.recordedDispenseUnit(drug.getUnitName());
        // The prescription editor records zero when no dispensing quantity was entered.
        if (dispenseAmount != null && dispenseAmount.signum() > 0) {
            rxo.getRequestedDispenseAmount().setValue(DoseText.of(dispenseAmount));
            if (unitName != null) {
                rxo.getRequestedDispenseUnits().getText().setValue(wireText(unitName));
            }
        }

        CWE dosageForm = rxo.getRequestedDosageForm();
        dosageForm.getText().setValue(wireText(drug.getDrugForm()));

        CWE specialInstructions = rxo.getProviderSPharmacyTreatmentInstructions(0);
        specialInstructions.getText().setValue(wireText(drug.getSpecialInstruction()));
        int instruction = 1;
        if (StringUtils.isNotBlank(drug.getCdsDoseText())) {
            rxo.getProviderSPharmacyTreatmentInstructions(instruction++).getText()
                    .setValue(wireText("Dose as recorded: " + (RxUtil.isStringToNumber(drug.getCdsDoseText())
                            ? drug.getCdsDoseText() : RxUtil.recordedDoseText(drug.getCdsDoseText(), doseUnit))));
        }
        String recordedQuantity = RxUtil.recordedDispenseText(quantity, unitName);
        if (dispenseAmount == null && recordedQuantity != null) {
            rxo.getProviderSPharmacyTreatmentInstructions(instruction++).getText()
                    .setValue(wireText("Quantity as recorded: " + recordedQuantity));
        }
        if (unconfirmedDispenseUnit) {
            rxo.getProviderSPharmacyTreatmentInstructions(instruction++).getText()
                    .setValue("Dispensing unit unconfirmed. Review original prescription.");
        }
        String strength = drug.getDosage();
        if (StringUtils.isNotBlank(strength)) {
            if (doseUnit == null && RxUtil.isStringToNumber(strength)) {
                strength = RxUtil.recordedDoseText(strength, drug.getUnit());
            }
            rxo.getProviderSPharmacyTreatmentInstructions(instruction++).getText()
                    .setValue(wireText("Product strength as recorded: " + strength));
        }
        // RXO-2 on its own may be interpreted as a fixed dose. Keep an unconfirmed bound in RXO-6.2.
        boolean minimumOnly = RxUtil.isOnlyRecordedDoseBound(minimum, maximum);
        if (StringUtils.isBlank(drug.getCdsDoseText()) && (minimumOnly || RxUtil.isOnlyRecordedDoseBound(maximum, minimum))) {
            String amount = RxUtil.recordedDoseText(DoseText.of(minimumOnly ? minimum : maximum), doseUnit);
            String notice = minimumOnly ? "Recorded minimum only: " + amount + ". Upper dose unconfirmed."
                    : "Recorded maximum only: " + amount + ". Lower dose unconfirmed.";
            rxo.getProviderSPharmacyTreatmentInstructions(instruction++).getText().setValue(wireText(notice));
        } else if (StringUtils.isBlank(drug.getCdsDoseText()) && Float.isFinite(minimum) && Float.isFinite(maximum)
                && minimum > 0 && maximum > 0 && (doseUnit == null || maximum < minimum)) {
            String range = minimum == maximum ? DoseText.of(minimum) : DoseText.of(minimum) + "-" + DoseText.of(maximum);
            String notice = (minimum == maximum ? "Dose as recorded: " : "Dose bounds as recorded: ") + RxUtil.recordedDoseText(range, doseUnit)
                    + (doseUnit == null ? ". Dose unit unconfirmed." : ". Dose range requires review.");
            rxo.getProviderSPharmacyTreatmentInstructions(instruction++).getText().setValue(wireText(notice));
        }
        String identifier = drug.getRegionalIdentifier();
        if (din == null && StringUtils.isNotBlank(identifier) && !NULL_IDENTIFIER.matcher(identifier.strip()).matches()) {
            rxo.getProviderSPharmacyTreatmentInstructions(instruction).getText()
                    .setValue(wireText("Product identifier as recorded: " + identifier + ". Coding system unconfirmed."));
        }

        CWE administraionRouteMethod = rxo.getProviderSAdministrationInstructions(0);
        StringBuilder routeMethodSb = new StringBuilder();
        if (drug.getRoute() != null) routeMethodSb.append(drug.getRoute());
        if (drug.getMethod() != null) {
            if (routeMethodSb.length() > 0) routeMethodSb.append(", ");
            routeMethodSb.append(drug.getMethod());
        }
        administraionRouteMethod.getText().setValue(wireText(routeMethodSb.toString()));

        rxo.getAllowSubstitutions().setValue(String.valueOf(!drug.isNoSubs()));
    }

    /** CWE text must stay within one ER7 segment, including authored CR, LF and CRLF. */
    private static String wireText(String value) {
        return value == null ? null : value.replace("\r", "\\X0D\\").replace("\n", "\\X0A\\");
    }

    static void fillTq1(OMP_O09_ORDER order, Drug drug) throws HL7Exception {
        OMP_O09_TIMING timing = order.getTIMING(0);
        TQ1 tq1 = timing.getTQ1();

        RPT rpt = tq1.getRepeatPattern(0);
        rpt.getGeneralTimingSpecification().setValue(wireText(drug.getFreqCode()));

        CQ serviceDuration = tq1.getServiceDuration();
        String recordedDuration = drug.getDuration();
        if (RxUtil.isStringToNumber(recordedDuration)) {
            var duration = new java.math.BigDecimal(recordedDuration.trim());
            if (duration.signum() > 0) {
                serviceDuration.getQuantity().setValue(DoseText.of(duration));
                serviceDuration.getUnits().getText().setValue(wireText(drug.getDurUnit()));
            }
        } else if (StringUtils.isNotBlank(recordedDuration) && !NULL_IDENTIFIER.matcher(recordedDuration.strip()).matches()) {
            tq1.getTextInstruction().setValue(wireText("Duration as recorded: " + durationWithRecordedUnit(recordedDuration, drug.getDurUnit())));
        }

        tq1.getStartDateTime().setValue(getAsHl7FormattedString(drug.getRxDate()));
        tq1.getEndDateTime().setValue(getAsHl7FormattedString(drug.getEndDate()));
    }

    private static final Pattern UNQUALIFIED_DURATION_RANGE_OR_FRACTION =
            Pattern.compile("[0-9]++(?:\\.[0-9]++)?+\\h*+(?:[-–—/]|to)\\h*+[0-9]++(?:\\.[0-9]++)?+"
                            + "|[0-9]++\\h++[0-9]++\\h*+/\\h*+[0-9]++",
                    Pattern.CASE_INSENSITIVE);

    private static String durationWithRecordedUnit(String duration, String unit) {
        if (StringUtils.isBlank(unit) || !UNQUALIFIED_DURATION_RANGE_OR_FRACTION.matcher(duration.strip()).matches()) return duration;
        String unitText = switch (com.google.common.base.Ascii.toUpperCase(unit.strip())) {
            case "D" -> "days";
            case "W" -> "weeks";
            case "M" -> "months";
            default -> unit.strip();
        };
        return duration.stripTrailing() + " " + unitText;
    }

    private static void fillOrc(OMP_O09_ORDER order, Prescription prescription, Provider provider, Clinic clinic) throws HL7Exception {
        ORC orc = order.getORC();

        orc.getOrderControl().setValue("NW");

        if (prescription.getId() != null) {
            orc.getPlacerOrderNumber().getEntityIdentifier().setValue(prescription.getId().toString());
        }

        fillXcn(orc.getOrderingProvider(0), provider);
        orc.getOrderEffectiveDateTime().setValue(getAsHl7FormattedString(prescription.getDatePrescribed()));

        XON xon = orc.getOrderingFacilityName(0);
        xon.getOrganizationName().setValue(StringUtils.trimToNull(clinic.getClinicName()));

        XAD xad = orc.getOrderingFacilityAddress(0);
        fillXAD(xad, clinic, null, "O");

        XTN xtn = orc.getOrderingFacilityPhoneNumber(0);
        XtnPhoneComposer.fillUnformatted(xtn, PhoneWire.number(clinic.getClinicPhone()));
    }

    // ---- HL7 segment helpers (extracted from DataTypeUtils) ----

    private static String getAsHl7FormattedString(Date date) {
        if (date == null) return null;
        synchronized (dateTimeFormatter) {
            return (dateTimeFormatter.format(date));
        }
    }

    private static void fillMsh(MSH msh, Date dateOfMessage, String clinicName, String messageCode, String triggerEvent, String messageStructure, String hl7VersionId) throws DataTypeException {
        msh.getFieldSeparator().setValue("|");
        msh.getEncodingCharacters().setValue("^~\\&");
        msh.getVersionID().getVersionID().setValue(hl7VersionId);
        msh.getDateTimeOfMessage().setValue(getAsHl7FormattedString(dateOfMessage));
        msh.getSendingApplication().getNamespaceID().setValue("OSCAR");
        msh.getSendingFacility().getNamespaceID().setValue(clinicName);
        msh.getMessageType().getMessageCode().setValue(messageCode);
        msh.getMessageType().getTriggerEvent().setValue(triggerEvent);
        msh.getMessageType().getMessageStructure().setValue(messageStructure);
    }

    private static void fillSft(SFT sft, String version, String build) throws DataTypeException {
        sft.getSoftwareVendorOrganization().getOrganizationName().setValue("OSCARMcMaster");
        sft.getSoftwareCertifiedVersionOrReleaseNumber().setValue(version);
        sft.getSoftwareProductName().setValue("OSCAR");
        sft.getSoftwareBinaryID().setValue(build);
    }

    private static void fillPid(PID pid, int pidNumber, Demographic demographic, Map<String, String> extensions)
            throws HL7Exception {
        pid.getSetIDPID().setValue(String.valueOf(pidNumber));

        CX cx = pid.getPatientIdentifierList(0);
        cx.getIDNumber().setValue(demographic.getHin());
        cx.getIdentifierTypeCode().setValue("HEALTH_NUMBER");
        cx.getIdentifierCheckDigit().setValue(demographic.getVer());
        cx.getAssigningJurisdiction().getIdentifier().setValue(demographic.getHcType());

        // Calendar, not GregorianCalendar: this local also receives
        // demographic.getBirthDay(), which is declared Calendar.
        Calendar tempCalendar = new GregorianCalendar();
        if (demographic.getEffDate() != null) {
            tempCalendar.setTime(demographic.getEffDate());
            cx.getEffectiveDate().setYearMonthDayPrecision(tempCalendar.get(GregorianCalendar.YEAR), tempCalendar.get(GregorianCalendar.MONTH) + 1, tempCalendar.get(GregorianCalendar.DAY_OF_MONTH));
        }

        if (demographic.getHcRenewDate() != null) {
            tempCalendar.setTime(demographic.getHcRenewDate());
            cx.getExpirationDate().setYearMonthDayPrecision(tempCalendar.get(GregorianCalendar.YEAR), tempCalendar.get(GregorianCalendar.MONTH) + 1, tempCalendar.get(GregorianCalendar.DAY_OF_MONTH));
        }

        XPN xpn = pid.getPatientName(0);
        xpn.getFamilyName().getSurname().setValue(demographic.getLastName());
        xpn.getGivenName().setValue(demographic.getFirstName());
        xpn.getNameTypeCode().setValue("L");

        if (demographic.getBirthDay() != null) {
            DTM bday = pid.getDateTimeOfBirth();
            tempCalendar = demographic.getBirthDay();
            bday.setDatePrecision(tempCalendar.get(GregorianCalendar.YEAR), tempCalendar.get(GregorianCalendar.MONTH) + 1, tempCalendar.get(GregorianCalendar.DAY_OF_MONTH));
        }

        pid.getAdministrativeSex().setValue(getHl7Gender(demographic.getSex(), demographic.getDemographicNo()));

        XAD address = pid.getPatientAddress(0);
        fillXAD(address, demographic, null, "H");

        XTN phone = pid.getPhoneNumberHome(0);
        XtnPhoneComposer.fillUnformatted(phone,
                PhoneColumn.withPatientExtension(PhoneWire.number(demographic.getPhone()), extensions.get("hPhoneExt")));
        if (!demographic.getPhone2().isEmpty()) {
            XtnPhoneComposer.fillUnformatted(pid.getPhoneNumberBusiness(0),
                    PhoneColumn.withPatientExtension(PhoneWire.number(demographic.getPhone2()), extensions.get("wPhoneExt")));
        }

        pid.getPrimaryLanguage().getIdentifier().setValue(demographic.getSpokenLanguage());
        pid.getCitizenship(0).getIdentifier().setValue(demographic.getCitizenship());
    }

    private static void fillNte(NTE nte, String subject, String fileName, byte[] data) throws HL7Exception, UnsupportedEncodingException {
        nte.getCommentType().getText().setValue(subject);
        if (fileName != null) nte.getCommentType().getNameOfCodingSystem().setValue(fileName);

        String stringData = new String(Base64.getEncoder().encode(data), MiscUtils.DEFAULT_UTF8_ENCODING);
        int dataLength = stringData.length();
        int chunks = dataLength / NTE_COMMENT_MAX_SIZE;
        if (dataLength % NTE_COMMENT_MAX_SIZE != 0) chunks++;

        for (int i = 0; i < chunks; i++) {
            FT commentPortion = nte.getComment(i);
            int startIndex = i * NTE_COMMENT_MAX_SIZE;
            int endIndex = Math.min(dataLength, startIndex + NTE_COMMENT_MAX_SIZE);
            commentPortion.setValue(stringData.substring(startIndex, endIndex));
        }
    }

    private static void fillXcn(XCN xcn, Provider provider) throws DataTypeException {
        xcn.getIDNumber().setValue(provider.getProviderNo());
        xcn.getFamilyName().getSurname().setValue(provider.getLastName());
        xcn.getGivenName().setValue(provider.getFirstName());
        xcn.getPrefixEgDR().setValue(provider.getTitle());
    }

    private static void fillXAD(XAD xad, Clinic clinic, String country, String addressType) throws DataTypeException {
        xad.getStreetAddress().getStreetOrMailingAddress().setValue(StringUtils.trimToNull(clinic.getClinicAddress()));
        xad.getCity().setValue(StringUtils.trimToNull(clinic.getClinicCity()));
        xad.getStateOrProvince().setValue(StringUtils.trimToNull(clinic.getClinicProvince()));
        if (country != null) xad.getCountry().setValue(StringUtils.trimToNull(country));
        xad.getZipOrPostalCode().setValue(StringUtils.trimToNull(clinic.getClinicPostal()));
        xad.getAddressType().setValue(addressType);
    }

    private static void fillXAD(XAD xad, Demographic demographic, String country, String addressType) throws DataTypeException {
        xad.getStreetAddress().getStreetOrMailingAddress().setValue(StringUtils.trimToNull(demographic.getAddress()));
        xad.getCity().setValue(StringUtils.trimToNull(demographic.getCity()));
        xad.getStateOrProvince().setValue(StringUtils.trimToNull(demographic.getProvince()));
        if (country != null) xad.getCountry().setValue(StringUtils.trimToNull(country));
        xad.getZipOrPostalCode().setValue(StringUtils.trimToNull(demographic.getPostal()));
        xad.getAddressType().setValue(addressType);
    }

    private static String getHl7Gender(String oscarGender, Integer demographicNo) {
        Gender gender = null;
        try {
            gender = Gender.valueOf(oscarGender);
        } catch (NullPointerException e) {
            // no gender set
        } catch (Exception e) {
            logger.error("Invalid gender code while building prescription HL7; using unknown gender, demographicNo={}",
                    LogSafe.sanitize(String.valueOf(demographicNo)));
        }

        if (gender == null) return "U";
        if (Gender.M == gender) return "M";
        if (Gender.F == gender) return "F";
        return "U";
    }
}
