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
 * Modifications by CARLOS Contributors, 2026.
 */

package io.github.carlos_emr.carlos.prescript.data;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.FavoriteDao;
import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.sig.NoQuantityReason;
import io.github.carlos_emr.carlos.prescript.sig.SigClarification;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.providers.data.ProSignatureData;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.utility.DoseText;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.Map;
import java.util.Date;
import java.util.GregorianCalendar;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportedDispenseUnitResolver;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.Vector;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class RxPrescriptionData {

    private static final Logger logger = MiscUtils.getLogger();

    static int safeLength(String value) {
        return value == null ? 0 : value.length();
    }

    static String textViewLineForFullOutline(String fullOutLine) {
        return StringUtils.defaultString(fullOutLine).replace(";", "\n");
    }

    /**
     * The prescriber, clinic and patient lines that open a stored prescription's text view, one per line in a fixed
     * order. A value the record doesn't have is written as an empty line, not the word "null", so every line keeps its
     * place for the readers of the stored text (the REST {@code PrescriptionTo1} and the SOAP {@code
     * PrescriptionTransfer}).
     *
     * @param doctorName the prescriber's signature, or {@code null} to use the provider's first and last name
     */
    public static String textViewHeader(String doctorName, RxProviderData.Provider provider, RxPatientData.Patient patient,
                                        Date today) {
        StringBuilder header = new StringBuilder();
        for (String line : new String[] {
                doctorName != null ? doctorName : joinPresent(provider.getFirstName(), provider.getSurname()),
                provider.getClinicName(),
                provider.getClinicAddress(),
                provider.getClinicCity(),
                provider.getClinicPostal(),
                provider.getClinicPhone(),
                provider.getClinicFax(),
                joinPresent(patient.getFirstName(), patient.getSurname()),
                patient.getAddress(),
                joinPresent(patient.getCity(), patient.getPostal()),
                patient.getPhone(),
                RxUtil.DateToString(today, "MMMM d, yyyy")}) {
            header.append(StringUtils.defaultString(line)).append('\n');
        }
        return header.toString();
    }

    /** The two values that are present, separated by a space ("" when neither is). */
    private static String joinPresent(String first, String second) {
        return Stream.of(first, second).filter(StringUtils::isNotEmpty).collect(Collectors.joining(" "));
    }

    /**
     * Renders a stored prescription outline ({@link #getFullOutLine(String)}) as HTML, one line per
     * {@code ";"}-separated part joined with {@code <br />}.
     *
     * <p>The outline carries the drug name and instructions exactly as the prescriber entered them,
     * so each part is HTML-encoded here, once, at output. The split happens before encoding because
     * an encoded character such as {@code &amp;} itself contains a {@code ";"} (#3952).
     *
     * @param fullOutLine the stored outline; {@code null} renders as empty
     * @return HTML-safe markup with a {@code <br />} between the outline's lines
     */
    public static String fullOutLineToHtml(String fullOutLine) {
        StringJoiner html = new StringJoiner("<br />");
        for (String part : StringUtils.defaultString(fullOutLine).split(";", -1)) {
            html.add(SafeEncode.forHtmlContent(part));
        }
        return html.toString();
    }

    public static String getFullOutLine(String special) {
        String ret = "";
        if (special != null) {
            if (special.length() > 0) {
                int i;
                String[] arr = special.split("\n");
                for (i = 0; i < arr.length; i++) {
                    ret += arr[i].trim();
                    if (i < arr.length - 1) {
                        ret += "; ";
                    }
                }
            }
        } else {
            logger.warn("Drugs special field was null, this means nothing will print.");
        }

        return ret;
    }

    public Prescription getPrescription(int drugId) {
        DrugDao drugDao = SpringUtils.getBean(DrugDao.class);
        return prescriptionFromDrug(drugDao.find(drugId));
    }

    /**
     * Loads a history item once, allowing a stale selection to be reported as unavailable.
     *
     * @param drugId the selected drug row identifier
     * @return the persisted prescription, or null if its row no longer exists
     */
    public Prescription getPrescriptionIfPresent(int drugId) {
        DrugDao drugDao = SpringUtils.getBean(DrugDao.class);
        Drug drug = drugDao.find(drugId);
        return drug == null ? null : prescriptionFromDrug(drug);
    }

    /** Resolve the import evidence once for all selected medications on the authorized patient. */
    public Map<Integer, Prescription> getRenewalSelection(int patient, Collection<Integer> ids) {
        if (ids.isEmpty()) return Map.of();
        var dao = SpringUtils.getBean(DrugDao.class);
        var selected = dao.findSelectedForPatient(patient, ids);
        var evidence = CdsImportedDispenseUnitResolver.resolveWithHistory(selected, dao::findByDemographicId);
        var byId = new HashMap<Integer, Prescription>();
        for (Drug drug : selected) {
            byId.put(drug.getId(), prescriptionFromDrug(drug, evidence.state(drug)));
        }
        return byId;
    }

    private Prescription prescriptionFromDrug(Drug drug) {
        return prescriptionFromDrug(drug, resolveDispenseUnit(drug).state(drug));
    }

    private static CdsImportedDispenseUnitResolver resolveDispenseUnit(Drug drug) {
        return resolveDispenseUnits(List.of(drug));
    }

    private static CdsImportedDispenseUnitResolver resolveDispenseUnits(Collection<Drug> drugs) {
        return CdsImportedDispenseUnitResolver.resolveWithHistory(drugs,
                patient -> SpringUtils.getBean(DrugDao.class).findByDemographicId(patient));
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private Prescription prescriptionFromDrug(Drug drug, CdsImportedDispenseUnitResolver.State dispensing) {
        int drugId = drug.getId();
        Prescription prescription = new Prescription(drugId, drug.getProviderNo(), drug.getDemographicId());
        prescription.voidedOrSuperseded = MedicationTimeline.isVoidedOrSuperseded(drug);
        prescription.setSourceRowVersion(drug.getRowVersion());
        prescription.setRxCreatedDate(drug.getCreateDate());
        prescription.setRxDate(drug.getRxDate());
        prescription.setEndDate(drug.getEndDate());
        prescription.setWrittenDate(drug.getWrittenDate());
        prescription.setBrandName(drug.getBrandName());
        prescription.setGCN_SEQNO(drug.getGcnSeqNo());
        prescription.setCustomName(drug.getCustomName());
        prescription.setTakeMin(drug.getTakeMin());
        prescription.setTakeMax(drug.getTakeMax());
        prescription.setFrequencyCode(drug.getFreqCode());
        String dur = drug.getDuration();
        if (StringUtils.isBlank(dur) || dur.equalsIgnoreCase("null")) dur = "";
        prescription.setDuration(dur);
        prescription.setDurationUnit(drug.getDurUnit());
        prescription.setQuantity(drug.getQuantity());
        prescription.setRepeat(drug.getRepeat() == null ? 0 : drug.getRepeat());
        prescription.setLastRefillDate(drug.getLastRefillDate());
        prescription.setNosubs(drug.isNoSubs());
        prescription.setPrn(drug.isPrn());
        prescription.setSpecial(drug.getSpecial());
        prescription.setArchived(String.valueOf(drug.isArchived()));
        prescription.setGenericName(drug.getGenericName());
        prescription.setAtcCode(drug.getAtc());
        prescription.setScript_no(drug.getScriptNo() == null ? null : drug.getScriptNo().toString());
        prescription.setRegionalIdentifier(drug.getRegionalIdentifier());
        prescription.setUnit(drug.getUnit());
        prescription.setMethod(drug.getMethod());
        prescription.setRoute(drug.getRoute());
        prescription.recordCatalogRouteFromPersisted(drug.getRoute(), drug.getDrugForm());
        prescription.setDrugForm(drug.getDrugForm());
        prescription.setCustomInstr(drug.isCustomInstructions());
        prescription.setDosage(drug.getDosage());
        prescription.setMedicationComponents(drug.getMedicationComponents());
        prescription.recordMedicationFields(drug, dispensing);
        prescription.setLongTerm(drug.getLongTerm());
        prescription.setShortTerm(drug.getShortTerm());
        prescription.setCustomNote(drug.isCustomNote());
        prescription.setPastMed(drug.getPastMed());
        prescription.setDispenseInternal(Boolean.TRUE.equals(drug.getDispenseInternal()));
        prescription.setStartDateUnknown(drug.getStartDateUnknown());
        prescription.setComment(drug.getComment());
        prescription.setPatientCompliance(drug.getPatientCompliance());
        prescription.setOutsideProviderName(drug.getOutsideProviderName());
        prescription.setOutsideProviderOhip(drug.getOutsideProviderOhip());
        prescription.setSpecialInstruction(drug.getSpecialInstruction());
        prescription.setPickupDate(drug.getPickUpDateTime());
        prescription.setPickupTime(drug.getPickUpDateTime());
        prescription.setProtocol(drug.getProtocol());
        prescription.setPriorRxProtocol(drug.getPriorRxProtocol());
        prescription.setETreatmentType(drug.getETreatmentType());
        prescription.setRxStatus(drug.getRxStatus());
        prescription.setCdsCurrentness(drug.getCdsCurrentness());
        prescription.setCdsDoseText(drug.getCdsDoseText());
        prescription.setCdsProjectionIncomplete(drug.getCdsProjectionIncomplete());
        prescription.setCdsSubstitutionNotAllowed(drug.getNoSubs());
        prescription.setCdsNonAuthoritative(drug.getNonAuthoritative());
        if (drug.getDispenseInterval() != null) prescription.setDispenseInterval(drug.getDispenseInterval());
        copyRefills(drug, prescription);
        prescription.setHideCpp(drug.getHideFromCpp());
        prescription.recordSourceNullDefaults(drug.nullDefaultColumnsMask());

        String prescriptionSpecial = prescription.getSpecial();
        if (prescriptionSpecial == null || prescriptionSpecial.length() <= 6) {
            logger.warn("Prescription instructions are absent or unusually short");
        }
        prescription.setDispenseInternal(Boolean.TRUE.equals(drug.getDispenseInternal()));
        prescription.setPharmacyId(drug.getPharmacyId());
        // Read it like toPrescription does. The Long Term toggle saves this same prescription
        // again as a new drugs row, which would otherwise lose the tick (#5056).
        if (drug.isNonAuthoritative() != null) prescription.setNonAuthoritative(drug.isNonAuthoritative());
        return prescription;
    }

    public Prescription newPrescription(String providerNo, int demographicNo) {
        // Create new prescription (only in memory)
        return new Prescription(0, providerNo, demographicNo);
    }

    /**
     * Creates an in-memory prescription from an available favorite.
     *
     * @param providerNo the prescribing provider
     * @param demographicNo the current patient
     * @param favorite the non-null favorite to copy
     * @return an unsaved prescription containing the favorite's instructions
     * @throws IllegalArgumentException if the favorite is unavailable
     */
    public Prescription newPrescription(String providerNo, int demographicNo, Favorite favorite) {
        if (favorite == null) throw new IllegalArgumentException("Prescription favorite is unavailable");
        // Create new prescription from favorite (only in memory)
        Prescription prescription = new Prescription(0, providerNo, demographicNo);

        Date issued = RxUtil.Today();
        prescription.setRxDate(issued);
        prescription.setWrittenDate(new Date(issued.getTime()));
        prescription.setEndDate(null);
        prescription.setBrandName(favorite.getBN());
        prescription.setGCN_SEQNO(favorite.getGCN_SEQNO());
        prescription.setCustomName(favorite.getCustomName());
        prescription.setTakeMin(favorite.getTakeMin());
        prescription.setTakeMax(favorite.getTakeMax());
        prescription.setFrequencyCode(favorite.getFrequencyCode());
        prescription.setDuration(favorite.getDuration());
        prescription.setDurationUnit(favorite.getDurationUnit());
        prescription.setFavoriteCourse(prescription.hasRecordedDuration());
        prescription.setRepeat(favorite.getRepeat());
        if (favorite.getRecordedRepeat() == null) prescription.recordSourceNullDefaults(4);
        prescription.setNosubs(favorite.getNosubs());
        prescription.setPrn(favorite.getPrn());
        prescription.setSpecial(favorite.getSpecial());
        prescription.setGenericName(favorite.getGN());
        prescription.setAtcCode(favorite.getAtcCode());
        prescription.setRegionalIdentifier(favorite.getRegionalIdentifier());
        prescription.setUnit(favorite.getUnit());
        prescription.setMethod(favorite.getMethod());
        prescription.setRoute(favorite.getRoute());
        prescription.recordCatalogRouteFromPersisted(favorite.getRoute(), favorite.getDrugForm());
        prescription.setDrugForm(favorite.getDrugForm());
        prescription.setCustomInstr(favorite.getCustomInstr());
        prescription.setDosage(favorite.getDosage());
        prescription.setMedicationComponents(favorite.getMedicationComponents());
        prescription.recordStoredMedicationText(
                favorite.getQuantity(), favorite.getUnitName(), favorite.getDosage(),
                StagedSig.CardOrigin.FAVORITE_TEMPLATE);
        prescription.setDispenseInternal(Boolean.TRUE.equals(favorite.getDispenseInternal()));
        RxUtil.normalizeCarriedQuantity(prescription, favorite.getQuantity(), favorite.getUnitName());
        // A time-based supply cannot replace a fractional or textual treatment course.
        if (prescription.isFavoriteCourse() && (Drug.wholeQuantity(favorite.getDuration()) == null
                || RxUtil.findNDays(favorite.getDurationUnit()) == 0)) {
            prescription.setDurationSpecifiedByUser(true);
        }

        return prescription;
    }

    /**
     * Creates the in-memory copy that re-prescribing (ReRx) stages from a saved prescription.
     *
     * <p>A renewal defaults to what the prescriber set on the old card, with two deliberate
     * exceptions (clinical guidance on #5169, settling #5056):</p>
     * <ul>
     *   <li>the Non-Authoritative tick is not copied: a renewal is itself an original
     *       prescription, so it starts authoritative;</li>
     *   <li>the Comment is not copied: it belongs to one prescribing of a given set of
     *       medications.</li>
     * </ul>
     * <p>A reprint, which shows the original script, keeps both. The copy starts and is written
     * today, has no end date, and records the old drug as its {@code drugReferenceId}.</p>
     *
     * @param providerNo the prescribing provider
     * @param demographicNo the current patient
     * @param rePrescribe the saved prescription being re-prescribed
     * @return an unsaved prescription staged from {@code rePrescribe}
     */
    public Prescription newPrescription(String providerNo, int demographicNo, Prescription rePrescribe) {
        rePrescribe.requireSafeImportedRenewal();
        // Create new prescription
        Prescription prescription = new Prescription(0, providerNo, demographicNo);

        Date issued = RxUtil.Today();
        prescription.setRxDate(issued);
        prescription.setWrittenDate(new Date(issued.getTime()));
        prescription.setEndDate(null);
        prescription.setBrandName(rePrescribe.getBrandName());
        prescription.setGCN_SEQNO(rePrescribe.getGCN_SEQNO());
        prescription.setCustomName(rePrescribe.getCustomName());
        prescription.copyDoseFrom(rePrescribe);
        prescription.setFrequencyCode(rePrescribe.getFrequencyCode());
        prescription.setDuration(rePrescribe.getDuration());
        prescription.setDurationProvenance(rePrescribe.getStagedSig().durationProvenance());
        prescription.setDurationUnit(rePrescribe.getDurationUnit());
        prescription.setQuantity(rePrescribe.getQuantity());
        prescription.setRepeat(rePrescribe.getRepeat());
        prescription.recordSourceNullDefaults(rePrescribe.sourceNullDefaultColumns & 7);
        prescription.setLastRefillDate(rePrescribe.getLastRefillDate());
        prescription.setNosubs(rePrescribe.getNosubs());
        prescription.setPrn(rePrescribe.getPrn());
        prescription.setSpecial(rePrescribe.getSpecial());
        prescription.setGenericName(rePrescribe.getGenericName());
        prescription.setAtcCode(rePrescribe.getAtcCode());
        prescription.setScript_no(rePrescribe.getScript_no());
        prescription.setRegionalIdentifier(rePrescribe.getRegionalIdentifier());
        prescription.setUnit(rePrescribe.getUnit());
        // CDS imports without a separate dispense unit can echo the dose unit into unitName.
        // The renewed native row no longer carries that import marker.
        prescription.setUnitName(rePrescribe.getRecordedUnitName());
        prescription.setMethod(rePrescribe.getMethod());
        prescription.setRoute(rePrescribe.getRoute());
        if (!rePrescribe.getCatalogRoute().isEmpty()) {
            prescription.setCatalogRoute(rePrescribe.getCatalogRoute());
        } else {
            prescription.recordCatalogRouteFromPersisted(rePrescribe.getRoute(), rePrescribe.getDrugForm());
        }
        prescription.setDrugForm(rePrescribe.getDrugForm());
        prescription.setCustomInstr(rePrescribe.getCustomInstr());
        prescription.setDosage(rePrescribe.getDosage());
        prescription.setMedicationComponents(rePrescribe.getMedicationComponents());
        prescription.recordStoredMedicationText(
                rePrescribe.getRecordedQuantity(),
                rePrescribe.getRecordedUnitName(),
                rePrescribe.getRecordedDosage(),
                StagedSig.CardOrigin.RENEWAL_FROM_ISSUED);
        prescription.setLongTerm(rePrescribe.getLongTerm());
        prescription.setShortTerm(rePrescribe.getShortTerm());
        prescription.setCustomNote(rePrescribe.isCustomNote());
        // Past-medication and course status belong to the source, not this new course.
        prescription.setDispenseInternal(rePrescribe.isDispenseInternal());
        prescription.setPatientCompliance(rePrescribe.getPatientCompliance());
        prescription.setOutsideProviderName(rePrescribe.getOutsideProviderName());
        prescription.setOutsideProviderOhip(rePrescribe.getOutsideProviderOhip());
        prescription.setSpecialInstruction(rePrescribe.getSpecialInstruction());
        prescription.setPickupDate(rePrescribe.getPickupDate());
        prescription.setPickupTime(rePrescribe.getPickupTime());
        prescription.setETreatmentType(rePrescribe.getETreatmentType());
        if (rePrescribe.getDispenseInterval() != null)
            prescription.setDispenseInterval(rePrescribe.getDispenseInterval());
        if (rePrescribe.getRefillDuration() != null) prescription.setRefillDuration(rePrescribe.getRefillDuration());
        if (rePrescribe.getRefillQuantity() != null) prescription.setRefillQuantity(rePrescribe.getRefillQuantity());
        prescription.setDrugReferenceId(rePrescribe.getDrugId());
        prescription.setSourceRowVersion(rePrescribe.getSourceRowVersion());
        prescription.setDispenseInternal(rePrescribe.getDispenseInternal());
        prescription.setProtocol(rePrescribe.getProtocol());
        prescription.setPriorRxProtocol(rePrescribe.getPriorRxProtocol());
        // The Comment and the Non-Authoritative tick are deliberately not copied (see Javadoc).
        return prescription;
    }

    public Prescription[] getPrescriptionsByPatient(int demographicNo) {
        DrugDao dao = SpringUtils.getBean(DrugDao.class);
        return toPatientPrescriptions(demographicNo, dao.findByDemographicIdOrderByPosition(demographicNo, false));
    }

    public Prescription[] getPrescriptionsByPatientForExport(int demographicNo) {
        DrugDao dao = SpringUtils.getBean(DrugDao.class);
        var chart = dao.findByDemographicIdOrderByPositionForExport(demographicNo, null);
        return toPatientPrescriptions(demographicNo, chart, CdsImportedDispenseUnitResolver.resolveWithHistory(chart, patient -> chart));
    }

    private Prescription[] toPatientPrescriptions(int demographicNo, List<Drug> drugs) {
        return toPatientPrescriptions(demographicNo, drugs, resolveDispenseUnits(drugs));
    }

    private Prescription[] toPatientPrescriptions(int demographicNo, List<Drug> drugs, CdsImportedDispenseUnitResolver dispensing) {
        return drugs.stream().map(drug -> toPrescription(drug, demographicNo, dispensing)).toArray(Prescription[]::new);
    }

    public Prescription toPrescription(Drug drug, int demographicNo) {
        return toPrescription(drug, demographicNo, resolveDispenseUnit(drug));
    }

    public Prescription toPrescription(Drug drug, int demographicNo, CdsImportedDispenseUnitResolver dispensing) {
        Prescription p = new Prescription(drug.getId(), drug.getProviderNo(), demographicNo);
        p.voidedOrSuperseded = MedicationTimeline.isVoidedOrSuperseded(drug);
        p.setSourceRowVersion(drug.getRowVersion());
        p.setRxCreatedDate(drug.getCreateDate());
        copyCourseFields(drug, p);
        p.setEndDate(drug.getEndDate());
        p.setWrittenDate(drug.getWrittenDate());
        p.setLastRefillDate(drug.getLastRefillDate());
        p.setArchived(String.valueOf(drug.isArchived()));
        p.setScript_no(drug.getScriptNo() == null ? null : drug.getScriptNo().toString());
        p.setMedicationComponents(drug.getMedicationComponents());
        p.setLongTerm(drug.getLongTerm());
        p.setShortTerm(drug.getShortTerm());
        p.setPastMed(drug.getPastMed());
        p.setDispenseInternal(Boolean.TRUE.equals(drug.getDispenseInternal()));
        p.setStartDateUnknown(drug.getStartDateUnknown());
        p.setComment(drug.getComment());
        p.setPatientCompliance(drug.getPatientCompliance());
        p.setOutsideProviderName(drug.getOutsideProviderName());
        p.setOutsideProviderOhip(drug.getOutsideProviderOhip());
        p.setPickupDate(drug.getPickUpDateTime());
        p.setPickupTime(drug.getPickUpDateTime());
        p.setProtocol(drug.getProtocol());
        p.setPriorRxProtocol(drug.getPriorRxProtocol());
        p.setETreatmentType(drug.getETreatmentType());
        p.setRxStatus(drug.getRxStatus());
        p.setCdsCurrentness(drug.getCdsCurrentness());
        p.setCdsDoseText(drug.getCdsDoseText());
        p.setCdsProjectionIncomplete(drug.getCdsProjectionIncomplete());
        p.setCdsSubstitutionNotAllowed(drug.getNoSubs());
        p.setCdsNonAuthoritative(drug.getNonAuthoritative());
        p.setHideCpp(drug.getHideFromCpp());
        p.recordMedicationFields(drug, dispensing.state(drug));
        p.recordSourceNullDefaults(drug.nullDefaultColumnsMask());
        p.setPharmacyId(drug.getPharmacyId());
        if (drug.isNonAuthoritative() != null) p.setNonAuthoritative(drug.isNonAuthoritative());
        p.discontinued = drug.isDiscontinued();
        p.setArchivedDate(drug.getArchivedDate());
        return p;
    }

    /** The stored directions, product and supply determine whether a duration already includes refills. */
    private static void copyCourseFields(Drug drug, Prescription p) {
        p.setRxDate(drug.getRxDate());
        p.setBrandName(drug.getBrandName());
        p.setGCN_SEQNO(drug.getGcnSeqNo());
        p.setCustomName(drug.getCustomName());
        p.setTakeMin(drug.getTakeMin());
        p.setTakeMax(drug.getTakeMax());
        p.setFrequencyCode(drug.getFreqCode());
        p.setDuration(drug.getDuration());
        p.setDurationUnit(drug.getDurUnit());
        p.setQuantity(drug.getQuantity());
        p.setRepeat(drug.getRepeat() == null ? 0 : drug.getRepeat());
        p.setNosubs(drug.isNoSubs());
        p.setPrn(drug.isPrn());
        p.setSpecial(drug.getSpecial());
        p.setSpecialInstruction(drug.getSpecialInstruction());
        p.setGenericName(drug.getGenericName());
        p.setAtcCode(drug.getAtc());
        p.setRegionalIdentifier(drug.getRegionalIdentifier());
        p.setUnit(drug.getUnit());
        p.setMethod(drug.getMethod());
        p.setRoute(drug.getRoute());
        p.recordCatalogRouteFromPersisted(drug.getRoute(), drug.getDrugForm());
        p.setDrugForm(drug.getDrugForm());
        p.setCustomInstr(drug.isCustomInstructions());
        p.setDosage(drug.getDosage());
        p.setCustomNote(drug.isCustomNote());
        if (drug.getDispenseInterval() != null) p.setDispenseInterval(drug.getDispenseInterval());
        copyRefills(drug, p);
    }

    /** Imported optional refill values are independent; native rows retain their legacy zero defaults. */
    private static void copyRefills(Drug source, Prescription target) {
        if (source.getCdsCurrentness() != null) {
            target.refillDuration = source.getRefillDuration();
            target.refillQuantity = source.getRefillQuantity();
        } else {
            if (source.getRefillDuration() != null) target.setRefillDuration(source.getRefillDuration());
            if (source.getRefillQuantity() != null) target.setRefillQuantity(source.getRefillQuantity());
        }
    }

    public Prescription[] getPrescriptionScriptsByPatientATC(int demographicNo, String atc) {
        DrugDao dao = SpringUtils.getBean(DrugDao.class);
        return toPatientPrescriptions(demographicNo, dao.findByDemographicIdAndAtc(demographicNo, atc));
    }

    // do not return customed drugs
    public Prescription[] getPrescriptionScriptsByPatientRegionalIdentifier(int demographicNo, String regionalIdentifier) {
        DrugDao dao = SpringUtils.getBean(DrugDao.class);
        return toPatientPrescriptions(demographicNo, dao.findByDemographicIdAndRegion(demographicNo, regionalIdentifier));
    }

    public Prescription getLatestPrescriptionScriptByPatientDrugId(int demographicNo, String drugId) {
        DrugDao dao = SpringUtils.getBean(DrugDao.class);
        List<Drug> drugs = dao.findByDemographicIdAndDrugId(demographicNo, Integer.parseInt(drugId));
        if (drugs.isEmpty()) return null;
        return toPrescription(drugs.get(0), demographicNo);
    }

    /** A merge-aware history read may also return drugs owned by a directly linked child chart. */
    static Set<Integer> historyOwners(int demographicNo, java.util.stream.Stream<Drug> rows) {
        Set<Integer> owners = new HashSet<>();
        owners.add(demographicNo);
        if (rows.anyMatch(drug -> !owners.contains(drug.getDemographicId()))) {
            owners.addAll(SpringUtils.getBean(DemographicDao.class).getMergedDemographics(demographicNo));
        }
        return owners;
    }

    /** Keep the persisted prescription alongside its drug until both owners have been checked. */
    private record ScriptLine(Drug drug, io.github.carlos_emr.carlos.commn.model.Prescription script) {
        static List<ScriptLine> from(List<Object[]> pairs) {
            return pairs.stream().map(pair -> new ScriptLine((Drug) pair[0],
                    (io.github.carlos_emr.carlos.commn.model.Prescription) pair[1])).toList();
        }
    }

    /** Compatibility lookup for callers limited to the DAO's direct history. */
    public Prescription[] getPrescriptionScriptsByPatient(int demographicNo) {
        DrugDao dao = SpringUtils.getBean(DrugDao.class);
        var pairs = ScriptLine.from(dao.findDrugsAndPrescriptions(demographicNo));
        return groupedHistory(demographicNo, pairs, historyOwners(demographicNo, pairs.stream().map(ScriptLine::drug)));
    }

    /** Review the full script history from an authorized open chart, including parent and nested charts. */
    public Prescription[] getPrescriptionScriptsByPatient(LoggedInInfo caller, int demographicNo) {
        DrugDao dao = SpringUtils.getBean(DrugDao.class);
        IntFunction<List<ScriptLine>> lookup = chart -> ScriptLine.from(dao.findDrugsAndPrescriptions(chart));
        var review = RxMedicationReview.complete(caller, demographicNo, lookup.apply(demographicNo), lookup, ScriptLine::drug);
        return groupedHistory(demographicNo, review.rows(), review.owners());
    }

    private Prescription[] groupedHistory(int demographicNo, List<ScriptLine> pairs, Set<Integer> owners) {
        // Both history views render one heading per script. Manual profile ordering can
        // interleave scripts, so keep the first-seen order of scripts and of their lines.
        var scripts = new LinkedHashMap<String, List<Prescription>>();
        for (Prescription line : toPatientScripts(demographicNo, pairs, owners)) {
            scripts.computeIfAbsent(line.getScript_no(), key -> new ArrayList<>()).add(line);
        }
        return scripts.values().stream().flatMap(List::stream).toArray(Prescription[]::new);
    }

    private Prescription toPrescription(int demographicNo, Drug drug, io.github.carlos_emr.carlos.commn.model.Prescription rx,
                                        CdsImportedDispenseUnitResolver dispensing) {
        Prescription prescription = toPrescription(drug, demographicNo, dispensing);
        if (!rx.isReprinted()) prescription.setNumPrints(1);
        else prescription.setNumPrints(rx.getReprintCount() + 1);

        // A saved script can contain lines entered by another provider. The script header
        // owns the signature and attribution for both the reprint and its print history.
        if (rx.getProviderNo() != null && !rx.getProviderNo().isBlank()) {
            prescription.providerNo = rx.getProviderNo();
        }
        prescription.scriptEnteredDate = rx.getDatePrescribed();
        prescription.setPrintDate(rx.getDatePrinted());
        prescription.setDatesReprinted(rx.getDatesReprinted());
		prescription.setDigitalSignatureId(rx.getDigitalSignatureId());
        return prescription;
    }

    public List<Prescription> getPrescriptionsByScriptNo(int script_no, int demographicNo) {
        DrugDao dao = SpringUtils.getBean(DrugDao.class);
        var pairs = ScriptLine.from(dao.findDrugsAndPrescriptionsByScriptNumber(script_no, demographicNo));
        return toPatientScripts(demographicNo, pairs, Set.of(demographicNo));
    }

    /**
     * A long-term toggle saves a replacement on the same script. Exclude only the superseded
     * version so independently prescribed lines survive even if they have identical directions.
     */
    public static boolean isSupersededScriptLine(Drug drug) {
        return drug.isArchived() && (Drug.ARCHIVED_REASON_LT_ENABLED.equals(drug.getArchivedReason())
                || Drug.ARCHIVED_REASON_LT_DISABLED.equals(drug.getArchivedReason()));
    }

    private List<Prescription> toPatientScripts(int demographicNo, List<ScriptLine> pairs, Set<Integer> owners) {
        // Conversion assigns the requested patient to the result. Verify both stored owners before
        // reading import receipts or attaching print and signature details to a medication.
        var owned = pairs.stream().filter(pair -> {
            Integer owner = pair.drug().getDemographicId();
            return owner != null && owners.contains(owner) && owner.equals(pair.script().getDemographicId())
                    && !isSupersededScriptLine(pair.drug());
        }).toList();
        var dispensing = resolveDispenseUnits(owned.stream().map(ScriptLine::drug).toList());
        List<Prescription> prescriptions = new ArrayList<>(owned.size());
        for (ScriptLine pair : owned) {
            prescriptions.add(toPrescription(demographicNo, pair.drug(), pair.script(), dispensing));
        }
        return prescriptions;
    }

    /**
     * Returns candidates for the legacy ATC and regional code lookups. For compatibility,
     * these include all long-term rows, even stopped or archived courses. Both lookups
     * check {@link Prescription#isCurrent()} before including a code. Use
     * {@link #getActivePrescriptionsByPatient(int)} for the patient's active prescriptions.
     */
    public Prescription[] getPrescriptionsByPatientHideDeleted(int demographicNo) {
        List<Prescription> lst = new ArrayList<Prescription>();
        DrugDao dao = SpringUtils.getBean(DrugDao.class);

        var drugs = dao.findByDemographicId(demographicNo);
        var dispensing = CdsImportedDispenseUnitResolver.resolveWithHistory(drugs, patient -> drugs);
        for (Drug drug : drugs) {
            if ((drug.isCurrent() && !drug.isArchived() && !drug.isDeleted() && !drug.isDiscontinued()) || drug.isLongTerm()) {
                lst.add(toPrescription(drug, demographicNo, dispensing));
            }
        }
        return lst.toArray(new Prescription[lst.size()]);
    }

    public Prescription[] getActivePrescriptionsByPatient(int demographicNo) {
        return activePrescriptions(demographicNo, SpringUtils.getBean(DrugDao.class).findByDemographicId(demographicNo));
    }

    /** Interaction checks from a linked chart need the primary and every linked course. */
    public Prescription[] getActivePrescriptionsForReview(LoggedInInfo caller, int demographicNo) {
        var dao = SpringUtils.getBean(DrugDao.class);
        return activePrescriptions(demographicNo, RxMedicationReview.complete(caller, demographicNo,
                dao.findByDemographicId(demographicNo), dao::findByDemographicId));
    }

    private Prescription[] activePrescriptions(int demographicNo, List<Drug> drugs) {
        List<Prescription> lst = new ArrayList<>();
        var dispensing = CdsImportedDispenseUnitResolver.resolveWithHistory(drugs, patient -> drugs);
        for (Drug drug : drugs) {
            Prescription p = toPrescription(drug, demographicNo, dispensing);
            if (MedicationActivity.isActive(drug)) {
                lst.add(p);
            }
        }
        return lst.toArray(new Prescription[lst.size()]);
    }

    public Vector getCurrentATCCodesByPatient(int demographicNo) {
        List<String> result = new ArrayList<String>();

        Prescription[] p = getPrescriptionsByPatientHideDeleted(demographicNo);
        for (int i = 0; i < p.length; i++) {
            if (p[i].isCurrent()) {
                if (!result.contains(p[i].getAtcCode())) {
                    if (p[i].isValidAtcCode()) result.add(p[i].getAtcCode());
                }
            }
        }
        return new Vector(result);
    }

    public List<String> getCurrentRegionalIdentifiersCodesByPatient(int demographicNo) {
        List<String> result = new ArrayList<String>();

        Prescription[] p = getPrescriptionsByPatientHideDeleted(demographicNo);
        for (int i = 0; i < p.length; i++) {
            if (p[i].isCurrent()) {
                if (!result.contains(p[i].getRegionalIdentifier())) {
                    if (p[i].getRegionalIdentifier() != null && p[i].getRegionalIdentifier().trim().length() != 0) {
                        result.add(p[i].getRegionalIdentifier());
                    }
                }
            }
        }
        return result;
    }

    /**
     * Returns the patient's medication list, one entry per product and regimen, newest first.
     * See {@link UniqueMedicationList} for which rows merge and which copy is listed. Full
     * prescription history is available separately through {@link #getPrescriptionsByPatient(int)}.
     */
    public Prescription[] getUniquePrescriptionsByPatient(int demographicNo) {
        return getUniquePrescriptionsByPatient(demographicNo, false);
    }

    /** Current medications for consultations and flowsheets, without the history fallback. */
    public Prescription[] getCurrentUniquePrescriptionsByPatient(int demographicNo) {
        return getUniquePrescriptionsByPatient(demographicNo, true);
    }

    private Prescription[] getUniquePrescriptionsByPatient(int demographicNo, boolean currentOnly) {
        DrugDao dao = SpringUtils.getBean(DrugDao.class);
        List<Prescription> result = new ArrayList<>();
        var chart = dao.findByDemographicId(demographicNo);
        var drugs = currentOnly ? UniqueMedicationList.currentForDisplay(chart) : UniqueMedicationList.select(chart);
        var dispensing = CdsImportedDispenseUnitResolver.resolveWithHistory(drugs, patient -> chart);
        for (Drug drug : drugs) {
            Prescription prescription = toPrescription(drug, demographicNo, dispensing);
            prescription.setPosition(drug.getPosition());
            if (!io.github.carlos_emr.carlos.util.StringUtils.filled(drug.getSpecial())) {
                prescription.chartDescription = MedicationDisplay.text(drug);
            }
            result.add(prescription);
        }
        return result.toArray(new Prescription[0]);
    }

    public Favorite[] getFavorites(String providerNo) {
        FavoriteDao dao = SpringUtils.getBean(FavoriteDao.class);

        List<Favorite> result = new ArrayList<Favorite>();

        for (io.github.carlos_emr.carlos.commn.model.Favorite f : dao.findByProviderNo(providerNo))
            result.add(toFavorite(f));

        return result.toArray(new Favorite[result.size()]);
    }

    private Favorite toFavorite(io.github.carlos_emr.carlos.commn.model.Favorite f) {
        Favorite favorite = new Favorite(f.getId(), f.getProviderNo(), f.getName(), f.getBn(), f.getGcnSeqno(), f.getCustomName(), f.getTakeMin(), f.getTakeMax(), f.getFrequencyCode(), f.getDuration(), f.getDurationUnit(), f.getQuantity(), f.getRepeat(), f.isNosubs(), f.isPrn(), f.getSpecial(), f.getGn(), f.getAtc(), f.getRegionalIdentifier(), f.getUnit(), f.getUnitName(), f.getMethod(), f.getRoute(), f.getDrugForm(), f.isCustomInstructions(), f.getDosage());
        favorite.setRecordedRepeat(f.getRecordedRepeat());
        favorite.setDispenseInternal(f.isDispenseInternal());
        favorite.medicationComponents = f.getMedicationComponents();
        return favorite;
    }

    public Favorite getFavorite(int favoriteId) {
        FavoriteDao dao = SpringUtils.getBean(FavoriteDao.class);
        io.github.carlos_emr.carlos.commn.model.Favorite result = dao.find(favoriteId);
        if (result == null) return null;
        return toFavorite(result);
    }

    public boolean deleteFavorite(int favoriteId) {
        FavoriteDao dao = SpringUtils.getBean(FavoriteDao.class);
        return dao.remove(favoriteId);
    }

    /**
     * This function is used to save a set of prescribed drugs to as one prescription. This is for historical purposes
     *
     * @param bean This is the rx session bean
     * @return This returns the insert id of the script to be included the drugs table
     */
    public String saveScript(LoggedInInfo loggedInInfo, RxSessionBean bean) {
        /*
         * create table prescription ( script_no int(10) auto_increment primary key, provider_no varchar(6), demographic_no int(10), date_prescribed date, date_printed date, dates_reprinted text, textView text);
         */
        String provider_no = bean.getProviderNo();
        int demographic_no = bean.getDemographicNo();

        Date today = RxUtil.Today();

        StringBuilder textView = new StringBuilder();

        // ///create full text view
        RxPatientData.Patient patient = null;
        RxProviderData.Provider provider = null;
        try {
            patient = RxPatientData.getPatient(loggedInInfo, demographic_no);
            provider = new RxProviderData().getProvider(provider_no);
        } catch (Exception e) {
            logger.error("Prescription operation failed ({})", e.getClass().getSimpleName());
        }
        ProSignatureData sig = new ProSignatureData();
        String doctorName = sig.hasSignature(bean.getProviderNo()) ? sig.getSignature(bean.getProviderNo()) : null;
        textView.append(textViewHeader(doctorName, provider, patient, today));

        String txt;
        for (int i = 0; i < bean.getStashSize(); i++) {
            Prescription rx = bean.getStashItem(i);

            String fullOutLine = rx.getFullOutLine();
            if (fullOutLine == null || fullOutLine.length() < 6) {
                logger.warn("Drug full outline appears to be null or empty (length={})", safeLength(fullOutLine));
            }

            txt = textViewLineForFullOutline(fullOutLine);
            textView.append("\n" + txt);
        }
        // textView.append();

        io.github.carlos_emr.carlos.commn.model.Prescription rx = new io.github.carlos_emr.carlos.commn.model.Prescription();
        rx.setProviderNo(provider_no);
        rx.setDemographicId(demographic_no);
        rx.setDatePrescribed(today);
        rx.setDatePrinted(today);
        rx.setTextView(textView.toString());

        PrescriptionDao dao = SpringUtils.getBean(PrescriptionDao.class);
        dao.persist(rx);
        return rx.getId().toString();
    }

    public String getScriptComment(String scriptNo) {
        PrescriptionDao dao = SpringUtils.getBean(PrescriptionDao.class);
        io.github.carlos_emr.carlos.commn.model.Prescription p = dao.find(ConversionUtils.fromIntString(scriptNo));
        if (p == null) return null;

        return p.getComments();
    }

    /**
     * Extracts canonical ophthalmic/otic catalog organ tokens ({@code "ophthalmic"}, {@code "otic"}, or
     * {@code "ophthalmic otic"}) from DrugRef or persisted route text using word boundaries so unrelated words
     * ending in {@code -otic} (such as {@code antibiotic} or {@code narcotic}) do not match.
     *
     * @param route String catalog or persisted route text, possibly {@code null}
     * @return String canonical organ route tokens, or empty string when neither token appears as a whole word
     * @since 2026-12-25
     */
    public static String extractOrganCatalogRoute(String route) {
        return StagedSig.extractOrganCatalogRoute(route);
    }

    // erased an orfin }
    public static class Prescription implements Cloneable, Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        int drugId;
        String providerNo;
        int demographicNo;
        long randomId = 0;
        private String pendingSubmission;
        public String getPendingSubmission() { return pendingSubmission; }
        public void setPendingSubmission(String token) { pendingSubmission = token; }
        private Long sourceRowVersion;
        public Long getSourceRowVersion() { return sourceRowVersion; }
        public void setSourceRowVersion(Long version) { sourceRowVersion = version; }
        private Date savedCreateDate;

        private RxDraftVersion draftVersion = RxDraftVersion.fresh();

        /** The identity of this draft version, independent of its reusable numeric card key. */
        public String getDraftRevision() {
            return draftVersion.draftRevision();
        }

        /** Consumes the rendered draft version before persistence while holding the workspace lock. */
        public void advanceDraftRevision() {
            draftVersion = draftVersion.advanceRevision();
        }

        public int getCalculationSequence() {
            return draftVersion.calculationSequence();
        }

        /**
         * Advances and returns the card's calculation/clinical-field sequence while holding the workspace lock.
         *
         * @return int the incremented sequence recorded on this card
         */
        public int advanceCalculationSequence() {
            draftVersion = draftVersion.advanceSequence();
            return draftVersion.calculationSequence();
        }

        /**
         * Accepts a new calculation based on the current state, or superseding only calculations
         * from the same browser window. Inline and legacy edits end that window's sequence.
         *
         * @param acknowledged int last sequence observed by the requesting window
         * @param window String identity of the requesting browser window, or null for a sequential caller
         * @return boolean whether the observed state still permits a calculation
         */
        public boolean canCalculateFrom(int acknowledged, String window) {
            return draftVersion.canCalculateFrom(acknowledged, window);
        }

        /**
         * Publishes an acknowledged calculation and its window after the response is written.
         *
         * @param calculated Prescription the calculated copy
         * @param sequence int the new request sequence
         * @param acknowledged int the last sequence observed by the caller
         * @param window String identity of the requesting browser window, or null
         */
        public void applyWindowCalculation(Prescription calculated, int sequence, int acknowledged, String window) {
            RxDraftVersion nextVersion = draftVersion.withWindowCalculation(sequence, acknowledged, window);
            applyCalculation(calculated, sequence);
            draftVersion = nextVersion;
        }

        /** The parser replaces scalar fields and creates a fresh policy result. */
        public Prescription copyForCalculation() {
            Prescription copy = new Prescription(drugId, providerNo, demographicNo);
            copyDraftFieldsTo(copy);
            return copy;
        }

        /**
         * Publishes the fields of this validated draft to another instance of the same card.
         * The caller holds the patient's workspace lock while publishing the whole submission.
         *
         * @param copy Prescription card with the same patient, provider and prescription identity
         */
        public void copyDraftFieldsTo(Prescription copy) {
            copy.randomId = randomId;
            copy.pendingSubmission = pendingSubmission;
            copy.sourceRowVersion = sourceRowVersion;
            copy.savedCreateDate = savedCreateDate;
            copy.draftVersion = draftVersion;
            copy.sourceNullDefaultColumns = sourceNullDefaultColumns;
            copy.rxCreatedDate = rxCreatedDate;
            copy.rxDate = rxDate;
            copy.endDate = endDate;
            copy.pickupDate = pickupDate;
            copy.pickupTime = pickupTime;
            copy.writtenDate = writtenDate;
            copy.writtenDateFormat = writtenDateFormat;
            copy.rxDateFormat = rxDateFormat;
            copy.cdsCurrentness = cdsCurrentness;
            copy.cdsDoseText = cdsDoseText;
            copy.cdsProjectionIncomplete = cdsProjectionIncomplete;
            copy.cdsSubstitutionNotAllowed = cdsSubstitutionNotAllowed;
            copy.cdsNonAuthoritative = cdsNonAuthoritative;
            copy.voidedOrSuperseded = voidedOrSuperseded;
            copy.scriptEnteredDate = scriptEnteredDate;
            copy.printDate = printDate;
            copy.numPrints = numPrints;
            copy.BN = BN;
            copy.GCN_SEQNO = GCN_SEQNO;
            copy.customName = customName;
            copy.takeMin = takeMin;
            copy.takeMax = takeMax;
            copy.frequencyCode = frequencyCode;
            copy.duration = duration;
            copy.durationUnit = durationUnit;
            copy.quantity = quantity;
            copy.unitName = unitName;
            copy.repeat = repeat;
            copy.lastRefillDate = lastRefillDate;
            copy.nosubs = nosubs;
            copy.prn = prn;
            copy.longTerm = longTerm;
            copy.shortTerm = shortTerm;
            copy.pastMed = pastMed;
            copy.startDateUnknown = startDateUnknown;
            copy.patientCompliance = patientCompliance;
            copy.special = special;
            copy.issuedCardDirections = issuedCardDirections;
            copy.genericName = genericName;
            copy.archived = archived;
            copy.atcCode = atcCode;
            copy.script_no = script_no;
            copy.regionalIdentifier = regionalIdentifier;
            copy.method = method;
            copy.unit = unit;
            copy.route = route;
            copy.drugForm = drugForm;
            copy.dosage = dosage;
            copy.medicationComponents = medicationComponents;
            copy.outsideProviderName = outsideProviderName;
            copy.outsideProviderOhip = outsideProviderOhip;
            copy.custom = custom;
            copy.discontinued = discontinued;
            copy.lastArchDate = lastArchDate;
            copy.lastArchReason = lastArchReason;
            copy.archivedDate = archivedDate;
            copy.discontinuedLatest = discontinuedLatest;
            copy.special_instruction = special_instruction;
            copy.customNote = customNote;
            copy.nonAuthoritative = nonAuthoritative;
            copy.eTreatmentType = eTreatmentType;
            copy.hideCpp = hideCpp;
            copy.rxStatus = rxStatus;
            copy.refillDuration = refillDuration;
            copy.refillQuantity = refillQuantity;
            copy.dispenseInterval = dispenseInterval;
            copy.position = position;
            copy.comment = comment;
            copy.drugFormList = drugFormList;
            copy.datesReprinted = datesReprinted;
            copy.dispenseInternal = dispenseInternal;
            copy.stagedSig = stagedSig;
            copy.drugReferenceId = drugReferenceId;
            copy.drugReasonCode = drugReasonCode;
            copy.drugReasonCodeSystem = drugReasonCodeSystem;
            copy.drugPrescribed = drugPrescribed;
            copy.protocol = protocol;
            copy.priorRxProtocol = priorRxProtocol;
            copy.pharmacyId = pharmacyId;
            copy.digitalSignatureId = digitalSignatureId;
        }

        /**
         * Publishes the calculated fields only after preparing the response.
         *
         * <p>Callers must hold the workspace ({@code RxSessionBean}) lock. This method does not validate
         * {@code sequence}; it records {@code sequence} directly as {@link #getCalculationSequence()}.</p>
         *
         * @param calculated Prescription the cloned working copy containing the newly calculated dosing fields
         * @param sequence int the calculation sequence to record on this card
         */
        public void applyCalculation(Prescription calculated, int sequence) {
            special = calculated.special;
            issuedCardDirections = calculated.issuedCardDirections;
            route = calculated.route;
            method = calculated.method;
            takeMin = calculated.takeMin;
            takeMax = calculated.takeMax;
            duration = calculated.duration;
            durationUnit = calculated.durationUnit;
            frequencyCode = calculated.frequencyCode;
            prn = calculated.prn;
            quantity = calculated.quantity;
            unitName = calculated.unitName;
            stagedSig = stagedSig.withAppliedCalculationFrom(calculated.stagedSig);
            draftVersion = draftVersion.withSequence(sequence);
        }

        /** Copies the displayed dispense values and their original recorded values as a unit. */
        public void copyDispenseFieldsFrom(Prescription source) {
            quantity = source.quantity;
            unitName = source.unitName;
            stagedSig = stagedSig.withDispenseOwnershipFrom(source.stagedSig);
        }

        // Immutable value object holding staged provenance, quantity ownership, dose bounds, validation, and edit flags.
        private StagedSig stagedSig = StagedSig.EMPTY;

        /**
         * Returns the immutable staged-calculation state snapshot for this prescribing card.
         *
         * @return StagedSig current staged state, never {@code null}
         */
        public StagedSig getStagedSig() {
            return stagedSig;
        }

        /**
         * Restores a previously captured quantity origin and default quantity without disturbing other state.
         *
         * @param origin     StagedSig.QuantityOrigin quantity ownership to restore
         * @param defaultQty String default quantity to preserve
         */
        public void restoreQuantityOriginAndDefault(StagedSig.QuantityOrigin origin, String defaultQty) {
            stagedSig = stagedSig.withQuantityOriginAndDefault(origin, defaultQty);
        }

        /**
         * Records all direction-parsing feedback atomically on this card, marking directions as parsed.
         *
         * @param reason         NoQuantityReason why no quantity was suggested, or {@code null}
         * @param unread         String unread direction fragment
         * @param calcUnit       String informational measured unit ({@code mL} or {@code g}), or empty
         * @param atMost         boolean whether the calculated quantity is an as-needed upper bound
         * @param skipped        String skipped dosing/numeric words
         * @param clarifications List of structured clarification codes raised while reading directions
         * @param violations     List of policy/clarification violation strings
         * @param unreadable     boolean whether parsing failed unexpectedly ({@code ParsedSig.UNREADABLE})
         */
        public void recordParseFeedback(NoQuantityReason reason, String unread, String calcUnit, boolean atMost,
                                        String skipped,
                                        List<io.github.carlos_emr.carlos.prescript.sig.SigClarification> clarifications,
                                        List<String> violations, boolean unreadable) {
            stagedSig = stagedSig.withParseFeedback(
                    reason, unread, calcUnit, atMost, skipped, clarifications, violations, unreadable);
        }

        /**
         * Clears stale direction-parser feedback and notices after a direct legacy structured-field save.
         */
        public void clearStaleFeedbackForStructuredUpdate() {
            stagedSig = stagedSig.withClearedLegacyFeedback();
        }

        /** Whether this card's current directions have been parsed by the direction parser. */
        public boolean isDirectionsParsed() { return stagedSig.directionsParsed(); }

        /** Whether the last parse of this card's directions failed unexpectedly ({@code ParsedSig.UNREADABLE}). */
        public boolean isDirectionsUnreadable() { return stagedSig.parseUnreadable(); }

        /** Whether the dose, frequency or length was changed beside the directions since they were read. */
        public boolean hasEditedDosingField() { return stagedSig.dosingFieldEdited(); }

        public void markDosingFieldEdited() { stagedSig = stagedSig.withDosingFieldEdited(); }

        /** Losing a known strength must not turn a dose in mg into a one-tablet default. */
        public boolean isKnownStrengthRequired() { return stagedSig.knownStrengthRequired(); }

        /** Whether the card has had its product changed since the last directions edit. */
        public boolean hasChangedProduct() { return stagedSig.productChanged(); }

        public void recordProductChange(boolean missingStrength) {
            stagedSig = stagedSig.withProductChange(missingStrength);
        }

        /** A new directions calculation supersedes older edits, but cannot restore a missing strength. */
        public void acceptParsedDirections() {
            stagedSig = stagedSig.withAcceptedParsedDirections();
        }

        /** A structured edit takes precedence over any future re-reading of the same text for a renamed product. */
        public void markStructuredDirectionsEdited() {
            stagedSig = stagedSig.withStructuredDirectionsEdited().withCarriedDirections(true);
        }

        /** The parser writes both exact fractions. A numeric edit clears only the bound it replaces. */
        public boolean hasParsedDose() {
            return stagedSig.exactDoseBounds().hasAnyParsed();
        }

        public boolean hasStructuredOverrides() {
            StagedSig.ExactDoseBounds bounds = stagedSig.exactDoseBounds();
            return stagedSig.structuredDirectionsEdited()
                    || (stagedSig.carriedDirections() && (!bounds.hasParsedMin() || !bounds.hasParsedMax()));
        }

        /** Preserve each recorded or edited field independently of a recalculated bound on the same dose. */
        public void retainStructuredOverridesFrom(Prescription source) {
            stagedSig = stagedSig.withStructuredDirectionsEdited();
            StagedSig.ExactDoseBounds sourceBounds = source.stagedSig.exactDoseBounds();
            if (!sourceBounds.hasParsedMin()) setTakeMin(source.takeMin);
            if (!sourceBounds.hasParsedMax()) setTakeMax(source.takeMax);
            // A generated bound conflicting with the manual one must be reviewed. Keep its parsed origin
            // so a further product change can calculate it again.
            if (takeMin > takeMax && takeMax > 0) {
                StagedSig.ExactDoseBounds currentBounds = stagedSig.exactDoseBounds();
                if (currentBounds.hasParsedMax()) setTakeMax(BigDecimal.ZERO, BigDecimal.ONE);
                else if (currentBounds.hasParsedMin()) setTakeMin(BigDecimal.ZERO, BigDecimal.ONE);
            }
            method = source.method;
            route = source.route;
            frequencyCode = source.frequencyCode;
            prn = source.prn;
            duration = source.duration;
            durationUnit = source.durationUnit;
            stagedSig = stagedSig.withDurationProvenance(source.stagedSig.durationProvenance());
        }

        /**
         * Whether CARLOS, not the prescriber, chose what the quantity field holds now: the prescriber's default, a
         * calculated count, or a blank left by directions that could not be counted.
         *
         * @return boolean {@code false} for a typed or recorded quantity
         */
        public boolean isQuantitySuggested() { return stagedSig.isQuantitySuggested(); }

        /**
         * Fills in a quantity that CARLOS chose. {@link #setQuantity} is for every other source.
         *
         * @param suggestion String calculated or default quantity
         */
        public void suggestQuantity(String suggestion) {
            setQuantity(suggestion);
            stagedSig = stagedSig.withSuggestedQuantity();
        }

        /**
         * Fills in the prescriber's default quantity and remembers it for directions that give no length.
         *
         * @param quantityText String the default quantity setting
         */
        public void suggestDefaultQuantity(String quantityText) {
            setQuantity(quantityText);
            stagedSig = stagedSig.withDefaultQuantity(quantityText);
        }

        /** Marks the quantity as the prescriber's own: it was typed, even when that left the number unchanged. */
        public void claimQuantity() {
            stagedSig = stagedSig.withClaimedQuantity();
        }

        /** Whether the quantity was typed on this card, in contrast to one carried from the chart or a favourite. */
        public boolean isQuantityTyped() { return stagedSig.isQuantityTyped(); }

        /** What the directions calculated to when a prescriber-owned quantity was kept instead, or empty. */
        public String getDirectionsCountedQuantity() { return stagedSig.quantityFeedback().directionsCountedQuantity(); }

        public void setDirectionsCountedQuantity(String counted) {
            stagedSig = stagedSig.withDirectionsCountedQuantity(counted);
        }

        /** The carried quantity replaced when a renewal's directions were edited to a new count, or empty. */
        public String getPreviousCarriedQuantity() { return stagedSig.quantityFeedback().previousCarriedQuantity(); }

        public void setPreviousCarriedQuantity(String carried) {
            stagedSig = stagedSig.withPreviousCarriedQuantity(carried);
        }

        /**
         * The default quantity this card started with, or {@code null} when it started with a recorded quantity
         * or the prescriber's setting is empty.
         */
        public String getDefaultQuantity() { return stagedSig.defaultQuantity(); }

        /**
         * Leaves the quantity blank: none is displayed, stored or printed until one is entered. Zero would be
         * printed on the prescription as {@code Qty:0}.
         */
        public void leaveQuantityBlank() {
            setQuantity("0");
            unitName = null;
            stagedSig = stagedSig.withClearedQuantity()
                    .withStoredProvenance(stagedSig.storedProvenance().withBlankDispenseFields());
        }

        /** Whether the quantity was explicitly left blank (displays empty and persists SQL {@code NULL}s). */
        public boolean isQuantityBlank() { return stagedSig.storedProvenance().isBlankDispense(); }

        /** Why the directions last read suggest no quantity, or {@code null} when there is nothing to explain. */
        public NoQuantityReason getNoQuantityReason() { return stagedSig.quantityFeedback().noQuantityReason(); }

        /** The words of the directions that were not understood, as typed; empty when that is not the reason. */
        public String getUnreadDirections() { return stagedSig.quantityFeedback().unreadDirections(); }

        public void setNoQuantityReason(NoQuantityReason reason, String unread) {
            stagedSig = stagedSig.withNoQuantityReason(reason, unread);
        }

        /** Informational unit ({@code mL} or {@code g}) for a calculated measured quantity, never written to {@code unitName}. */
        public String getCalculatedQuantityUnit() { return stagedSig.quantityFeedback().calculatedQuantityUnit(); }

        /** Whether the calculated quantity is an upper bound for an as-needed direction (Decision 3). */
        public boolean isQuantityAtMost() { return stagedSig.quantityFeedback().quantityAtMost(); }

        /** Dosing or numeric words set aside while reading the directions (S17, D2). */
        public String getSkippedDirections() { return stagedSig.quantityFeedback().skippedDirections(); }

        public void setCalculationDetails(String unit, boolean atMost, String skipped) {
            stagedSig = stagedSig.withCalculationDetails(unit, atMost, skipped);
        }

        /** Structured clarification codes raised while reading the directions, for localized display (S22). */
        public List<io.github.carlos_emr.carlos.prescript.sig.SigClarification> getClarifications() {
            return stagedSig.clarifications();
        }

        public void setClarifications(List<io.github.carlos_emr.carlos.prescript.sig.SigClarification> clarifications) {
            stagedSig = stagedSig.withClarifications(clarifications);
        }

        /** Verified package wording from the issued prescription, kept only on the staged card. */
        public String getCarriedPackageUnit() { return stagedSig.storedProvenance().carriedPackageUnit(); }

        /** Discards clinical details that belong to a product being replaced on the card. */
        public void clearProductSpecificDetails() {
            medicationComponents = null;
            stagedSig = stagedSig.withStoredProvenance(stagedSig.storedProvenance().withCarriedPackageUnit(null));
        }

        private int sourceNullDefaultColumns;

        /** A recorded or manually edited card keeps its directions when it is rendered again. */
        public boolean hasCarriedDirections() { return stagedSig.carriedDirections(); }

        /** Keeps accepted structured directions when a later page render restores the draft. */
        public void retainStructuredDirections() { stagedSig = stagedSig.withCarriedDirections(true); }

        /**
         * Returns the staged card's provenance ({@link StagedSig.CardOrigin#NEW},
         * {@link StagedSig.CardOrigin#RENEWAL_FROM_ISSUED}, or {@link StagedSig.CardOrigin#FAVORITE_TEMPLATE}).
         *
         * @return StagedSig.CardOrigin card provenance
         */
        public StagedSig.CardOrigin getCardOrigin() { return stagedSig.cardOrigin(); }

        /**
         * Marks this card as an already-issued chart renewal so S19 {@code asIssued} checks can
         * distinguish unchanged renewals from favorites and newly authored cards.
         */
        public void markIssuedRenewal() {
            stagedSig = stagedSig.withCardOrigin(StagedSig.CardOrigin.RENEWAL_FROM_ISSUED).withCarriedDirections(true);
        }

        /**
         * Marks this card as staged from a saved favorite template (not yet issued for this patient).
         */
        public void markFavoriteTemplate() {
            stagedSig = stagedSig.withCardOrigin(StagedSig.CardOrigin.FAVORITE_TEMPLATE).withCarriedDirections(true);
        }

        /**
         * Returns {@code true} only when this card is an unedited renewal of an already-issued
         * chart prescription (never a favorite template or renamed product).
         *
         * @return boolean {@code true} when exempt from save blockers under S19 {@code asIssued}
         */
        public boolean isUnchangedIssuedRenewal() {
            return stagedSig.isUnchangedIssuedRenewal(draftVersion.calculationSequence());
        }

        /**
         * Returns the immutable DrugRef/catalog route hint (e.g. {@code ophthalmic}, {@code otic}),
         * distinct from the mutable parsed SIG {@link #getRoute()}.
         *
         * @return String catalog route hint, or empty string when none is set
         */
        public String getCatalogRoute() { return stagedSig.catalogRoute(); }

        /**
         * Updates the immutable DrugRef/catalog route hint (or clears it on product change).
         *
         * @param catalogRoute String catalog route text, or empty/null to clear
         */
        public void setCatalogRoute(String catalogRoute) {
            stagedSig = stagedSig.withCatalogRoute(catalogRoute);
        }

        /**
         * Captures ophthalmic/otic catalog organ route metadata when {@code catalogRoute} contains
         * whole-word {@code ophthalmic}/{@code ophth}/{@code eye} or {@code otic}/{@code ear} tokens,
         * ignoring unrelated words ending in {@code -otic} (such as {@code antibiotic} or {@code narcotic}).
         *
         * @param catalogRoute String DrugRef or persisted catalog route text, possibly {@code null}
         */
        public void recordCatalogRouteIfOrgan(String catalogRoute) {
            String organ = StagedSig.extractOrganCatalogRoute(catalogRoute);
            if (!organ.isEmpty()) {
                stagedSig = stagedSig.withCatalogRoute(organ);
            }
        }

        /**
         * Captures ophthalmic/otic catalog organ metadata from both a persisted {@code route} and
         * {@code drugForm} on chart/favorite reload so cards whose persisted {@code route} was cleared or
         * abbreviated by an earlier SIG parse still retain their catalog organ hint.
         *
         * @param persistedRoute    String persisted route column, possibly {@code null}
         * @param persistedDrugForm String persisted drugForm column, possibly {@code null}
         */
        public void recordCatalogRouteFromPersisted(String persistedRoute, String persistedDrugForm) {
            String fromRoute = StagedSig.extractOrganCatalogRoute(persistedRoute);
            String fromForm = StagedSig.extractOrganCatalogRoute(persistedDrugForm);
            if (fromRoute.isEmpty()) {
                if (!fromForm.isEmpty()) {
                    stagedSig = stagedSig.withCatalogRoute(fromForm);
                }
                return;
            }
            if (fromForm.isEmpty() || fromRoute.equals(fromForm)) {
                stagedSig = stagedSig.withCatalogRoute(fromRoute);
                return;
            }
            stagedSig = stagedSig.withCatalogRoute(StagedSig.extractOrganCatalogRoute(fromRoute + " " + fromForm));
        }

        /**
         * Clears only the mutable parsed SIG route without disturbing the immutable catalog route hint.
         */
        public void clearParsedRoute() {
            this.route = "";
        }

        void recordSourceNullDefaults(int mask) {
            this.sourceNullDefaultColumns = mask;
        }

        void recordStoredMedicationText(String quantityText, String dispenseUnit, String dosageText) {
            recordStoredMedicationText(quantityText, dispenseUnit, dosageText, StagedSig.CardOrigin.RENEWAL_FROM_ISSUED);
        }

        void recordStoredMedicationText(String quantityText, String dispenseUnit, String dosageText,
                                        StagedSig.CardOrigin origin) {
            stagedSig = stagedSig
                    .withCardOrigin(origin)
                    .withCarriedDirections(true)
                    .withStoredProvenance(stagedSig.storedProvenance()
                            .withStoredMedicationText(quantityText, dispenseUnit, dosageText));
        }

        private void setFavoriteCourse(boolean favorite) {
            stagedSig = stagedSig.withStoredProvenance(
                    stagedSig.storedProvenance().withFavoriteCourse(favorite));
        }

        private void setDurationProvenance(StagedSig.DurationProvenance provenance) {
            stagedSig = stagedSig.withDurationProvenance(provenance);
        }

        /**
         * Whether the staged dispensing fields still represent an unchanged historical prescription or favorite.
         */
        public boolean hasRecordedDispenseFields() {
            return stagedSig.storedProvenance().isPreservedStored();
        }

        /**
         * Returns the exact stored quantity text (preserving SQL {@code NULL}) when unchanged since load,
         * {@code null} when explicitly blanked, or the updated {@code quantity} value otherwise.
         *
         * @return String exact quantity text, or {@code null} when none was recorded or blanked
         */
        public String getRecordedQuantity() {
            StagedSig.StoredProvenance stored = stagedSig.storedProvenance();
            if (stored.isBlankDispense()) return null;
            return stored.isPreservedStored() ? stored.storedQuantity() : quantity;
        }

        /**
         * Returns the exact stored dispense unit text when unchanged since load, {@code null} when explicitly
         * blanked, or the updated {@code unitName}.
         *
         * @return String exact dispense unit text, or {@code null} when none was recorded or blanked
         */
        public String getRecordedUnitName() {
            StagedSig.StoredProvenance stored = stagedSig.storedProvenance();
            if (stored.isBlankDispense()) return null;
            return stored.isPreservedStored() ? stored.storedUnitName() : getUnitName();
        }

        /**
         * Returns the exact stored product strength text when unchanged since load, or the updated {@code dosage}.
         *
         * @return String exact product strength text, or {@code null} when none was recorded
         */
        public String getRecordedDosage() {
            return stagedSig.storedProvenance().preserveStoredDosage()
                    ? stagedSig.storedProvenance().storedDosage() : getDosage();
        }

        java.util.Date rxCreatedDate = null;
        java.util.Date rxDate = null;
        java.util.Date endDate = null;
        java.util.Date pickupDate = null;
        java.util.Date pickupTime = null;
        java.util.Date writtenDate = null;
        String writtenDateFormat = null;
        String rxDateFormat = null;
        private String cdsCurrentness;
        private String cdsDoseText;
        private Boolean cdsProjectionIncomplete;
        private Boolean cdsSubstitutionNotAllowed;
        private Boolean cdsNonAuthoritative;
        private java.util.Date scriptEnteredDate;
        java.util.Date printDate = null;
        int numPrints = 0;
        String BN = null; // regular
		String GCN_SEQNO; // regular
        String customName = null; // custom
        float takeMin = 0;
        float takeMax = 0;
        String frequencyCode = null;
        String duration = null;
        String durationUnit = null;
        String quantity = null;
        int repeat = 0;
        java.util.Date lastRefillDate = null;
        boolean nosubs = false;
        boolean prn = false;
        Boolean longTerm = null;
        boolean shortTerm = false;
        Boolean pastMed = null;
        boolean startDateUnknown = false;
        Boolean patientCompliance = null;
        String special = null;
        private String issuedCardDirections;
        String genericName = null;
        boolean archived = false; // ADDED BY JAY DEC 3 2002
        String atcCode = null;
        String script_no = null;
        String regionalIdentifier = null;
        String method = null;
        String unit = null;
        String unitName = null;
        String route = null;
        String drugForm = null;
        String dosage = null;

        /** Exact historical spelling retained solely for a source-marked archive and reconciliation. */
        public String getUnconfirmedDispenseUnit() { return stagedSig.storedProvenance().unconfirmedDispenseUnit(); }

        private void recordMedicationFields(Drug drug, CdsImportedDispenseUnitResolver.State state) {
            String effective = state.effectiveUnit(drug);
            setUnitName(effective);
            recordStoredMedicationText(drug.getQuantity(), effective, drug.getDosage(),
                    StagedSig.CardOrigin.RENEWAL_FROM_ISSUED);
            String unconfirmed = state == CdsImportedDispenseUnitResolver.State.UNCONFIRMED ? drug.getUnitName() : null;
            stagedSig = stagedSig.withStoredProvenance(
                    stagedSig.storedProvenance().withUnconfirmedDispenseUnit(unconfirmed));
        }
        private String medicationComponents;

        public String getMedicationComponents() { return medicationComponents; }
        public void setMedicationComponents(String value) { medicationComponents = value; }
        String outsideProviderName = null;
        String outsideProviderOhip = null;
        boolean custom = false;
        private final String docType = "Rx";
        private boolean discontinued = false; //indicate if the prescript has isDisontinued before.
        private String lastArchDate = null;
        private String lastArchReason = null;
        private Date archivedDate;
        private boolean discontinuedLatest = false;
        String special_instruction = null;
        private boolean customNote = false;
        private boolean voidedOrSuperseded;
        boolean nonAuthoritative = false;
        String eTreatmentType = null;
        private boolean hideCpp = false;
        String rxStatus = null;
        private Integer refillDuration = 0;
        private Integer refillQuantity = 0;
        private String dispenseInterval = "";
        private int position = 0;
        private String comment = null;

        private String drugFormList = "";
        private String datesReprinted = "";
        private boolean dispenseInternal = false;

        private int drugReferenceId;

        private String drugReasonCode;
        private String drugReasonCodeSystem;

		/*
		 * used to determine exactly what was prescribed instead
		 * of depending on the brand name every time.
		 */
		private String drugPrescribed;

		/**
		 * Gets the exact drug that was prescribed.
		 * <p>
		 * This field stores the actual prescribed drug name, allowing the system to determine
		 * exactly what was prescribed instead of depending on the brand name every time.
		 * This is particularly important for generic vs. brand name prescriptions and
		 * for tracking prescription accuracy.
		 * </p>
		 *
		 * @return String the prescribed drug name, or null if not set
		 */
		public String getDrugPrescribed() {
			return drugPrescribed;
		}

		/**
		 * Sets the exact drug that was prescribed.
		 * <p>
		 * This field stores the actual prescribed drug name, allowing the system to determine
		 * exactly what was prescribed instead of depending on the brand name every time.
		 * This is particularly important for generic vs. brand name prescriptions and
		 * for tracking prescription accuracy.
		 * </p>
		 *
		 * @param drugPrescribed String the prescribed drug name to set
		 */
		public void setDrugPrescribed(String drugPrescribed) {
			this.drugPrescribed = drugPrescribed;
		}

        private String protocol;
        private String priorRxProtocol;
        private Integer pharmacyId;

		private Integer digitalSignatureId;

		public Integer getDigitalSignatureId() {
			return digitalSignatureId;
		}

		public void setDigitalSignatureId(Integer digitalSignatureId) {
			this.digitalSignatureId = digitalSignatureId;
		}

        public String getDrugReasonCode() {
            return drugReasonCode;
        }

        public void setDrugReasonCode(String drugReasonCode) {
            this.drugReasonCode = drugReasonCode;
        }

        public String getDrugReasonCodeSystem() {
            return drugReasonCodeSystem;
        }

        public void setDrugReasonCodeSystem(String drugReasonCodeSystem) {
            this.drugReasonCodeSystem = drugReasonCodeSystem;
        }

        public List<String> getPolicyViolations() {
            // Add Favorite also checks stored messages. Reconcile only the parser's dispensing
            // question, leaving any independently recorded policy violations in force.
            List<String> issues = stagedSig.policyViolations();
            if (issues.size() == 1 && getClarifications().contains(SigClarification.DISPENSING)
                    && SigClarification.DISPENSING.message().equals(issues.getFirst())
                    && RxUtil.confirmsRefillOrder(RxUtil.trimSpecial(this), this)) {
                return List.of();
            }
            return issues;
        }

        public void setPolicyViolations(List<String> policyViolations) {
            stagedSig = stagedSig.withPolicyViolations(policyViolations);
        }

        public void setDrugReferenceId(int drugId2) {
            this.drugReferenceId = drugId2;

        }

        public int getDrugReferenceId() {
            return drugReferenceId;
        }

        /** The stored row whose version must still match when this draft is saved. */
        public int sourceDrugId() {
            return getDrugId() > 0 ? getDrugId() : getDrugReferenceId();
        }

        public boolean getStartDateUnknown() {
            return startDateUnknown;
        }

        public void setStartDateUnknown(boolean startDateUnknown) {
            this.startDateUnknown = startDateUnknown;
        }

        public String getComment() {
            return comment;
        }

        public void setComment(String comment) {
            this.comment = comment;
        }

        public String getDatesReprinted() {
            return datesReprinted;
        }

        public void setDatesReprinted(String datesReprinted) {
            this.datesReprinted = datesReprinted;
        }

        public String getDrugFormList() {
            return drugFormList;
        }

        public void setDrugFormList(String drugFormList) {
            this.drugFormList = drugFormList;
        }

        public int getPosition() {
            return position;
        }

        public void setPosition(int position) {
            this.position = position;
        }

        public boolean isHideCpp() {
            return hideCpp;
        }

        public void setHideCpp(boolean hideCpp) {
            this.hideCpp = hideCpp;
        }

        public String getETreatmentType() {
            return eTreatmentType;
        }

        public void setETreatmentType(String treatmentType) {
            eTreatmentType = treatmentType;
        }

        public String getRxStatus() {
            return rxStatus;
        }

        public void setRxStatus(String status) {
            rxStatus = status;
        }

        /** A correction remains in the signed history but cannot be renewed or faxed again. */
        public boolean isVoidedOrSuperseded() {
            return voidedOrSuperseded;
        }

        public boolean isCustomNote() {
            return customNote;
        }

        public void setCustomNote(boolean b) {
            customNote = b;
        }

        // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
        @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
        public boolean isMitte() {
            return org.apache.commons.lang3.Strings.CI.equalsAny(unitName,
                    "d", "day", "days", "w", "wk", "wks", "week", "weeks",
                    "m", "mo", "mos", "month", "months");
        }

        public boolean isDurationSpecifiedByUser() {
            return stagedSig.durationProvenance().isSpecifiedByUser();
        }

        public void setDurationSpecifiedByUser(boolean b) {
            if (b) {
                stagedSig = stagedSig.withDurationProvenance(StagedSig.DurationProvenance.USER_SPECIFIED);
            } else if (stagedSig.durationProvenance().isSpecifiedByUser()) {
                stagedSig = stagedSig.withDurationProvenance(StagedSig.DurationProvenance.NONE);
            }
        }

        public boolean isDurationFromMitte() {
            return stagedSig.durationProvenance().isFromMitte();
        }

        public void setDurationFromMitte(boolean fromMitte) {
            if (fromMitte) {
                stagedSig = stagedSig.withDurationProvenance(StagedSig.DurationProvenance.MITTE);
            } else if (stagedSig.durationProvenance().isFromMitte()) {
                stagedSig = stagedSig.withDurationProvenance(StagedSig.DurationProvenance.USER_SPECIFIED);
            }
        }

        public String getSpecialInstruction() {
            return special_instruction;
        }

        public void setSpecialInstruction(String s) {
            special_instruction = s;
        }

        public boolean isLongTerm() {
            boolean trueFalse = Boolean.FALSE;
            if (longTerm != null) {
                trueFalse = longTerm;
            }
            return trueFalse;
        }

        public boolean isDiscontinuedLatest() {
            return this.discontinuedLatest;
        }

        public void setDiscontinuedLatest(boolean dl) {
            this.discontinuedLatest = dl;
        }

        public String getLastArchDate() {
            return this.lastArchDate;
        }

        public void setLastArchDate(String lastArchDate) {
            this.lastArchDate = lastArchDate;
        }

        public String getLastArchReason() {
            return this.lastArchReason;
        }

        public void setLastArchReason(String lastArchReason) {
            this.lastArchReason = lastArchReason;
        }

        public boolean isDiscontinued() {
            return this.discontinued;
        }

        public void setDiscontinued(boolean discon) {
            this.discontinued = discon;
        }

        public void setArchivedDate(Date ad) {
            this.archivedDate = ad;
        }

        public Date getArchivedDate() {
            return this.archivedDate;
        }

        // RxDrugData.GCN gcn = null;
        public Prescription(int drugId, String providerNo, int demographicNo) {
            this.drugId = drugId;
            this.providerNo = providerNo;
            this.demographicNo = demographicNo;
        }

        public long getRandomId() {
            return this.randomId;
        }

        public void setRandomId(long randomId) {
            this.randomId = randomId;
        }

        public int getNumPrints() {
            return this.numPrints;
        }

        public void setNumPrints(int numPrints) {
            this.numPrints = numPrints;
        }

        /** Reprint headings use the saved script date, independent of the order of its medication lines. */
        public java.util.Date getScriptEnteredDate() {
            return scriptEnteredDate;
        }

        public java.util.Date getPrintDate() {
            return this.printDate;
        }

        public void setPrintDate(java.util.Date printDate) {
            this.printDate = printDate;
        }

        public void setScript_no(String script_no) {
            this.script_no = script_no;
        }

        public String getScript_no() {
            return this.script_no;
        }


        public String getGenericName() {
            return genericName;
        }

        public void setGenericName(String genericName) {
            this.genericName = genericName;
        }

        // ADDED BY JAY DEC 03 2002
        public boolean isArchived() {
            return this.archived;
        }

        public void setArchived(String tf) {
            this.archived = Boolean.parseBoolean(tf);
        }

        //////////////////////////////
        public int getDrugId() {
            return this.drugId;
        }

        /** Restores the last committed row after a correction-save transaction rolls back. */
        public void restoreSavedIdentity(int previousDrugId, String previousScriptNo, String previousDraftRevision) {
            restoreSavedIdentity(previousDrugId, previousScriptNo, previousDraftRevision, getCalculationSequence());
        }

        /**
         * Restores the last committed row and its pre-save calculation sequence after a save transaction rolls back.
         *
         * @param previousDrugId int previously persisted drug identifier
         * @param previousScriptNo String previously persisted script number
         * @param previousDraftRevision String pre-save draft revision token
         * @param previousCalculationSequence int pre-save calculation sequence acknowledged by the browser
         */
        public void restoreSavedIdentity(int previousDrugId, String previousScriptNo, String previousDraftRevision,
                int previousCalculationSequence) {
            this.drugId = previousDrugId;
            this.script_no = previousScriptNo;
            this.draftVersion = new RxDraftVersion(
                    previousDraftRevision, previousCalculationSequence, null, draftVersion.calculationWindowStart());
        }

        public String getProviderNo() {
            return this.providerNo;
        }

        public int getDemographicNo() {
            return this.demographicNo;
        }

        public java.util.Date getRxDate() {
            return this.rxDate;
        }

        public void setRxDate(java.util.Date RHS) {
            this.rxDate = RHS;
        }

        public java.util.Date getPickupDate() {
            return this.pickupDate;
        }

        public void setPickupDate(java.util.Date RHS) {
            this.pickupDate = RHS;
        }

        public java.util.Date getPickupTime() {
            return this.pickupTime;
        }

        public void setPickupTime(java.util.Date RHS) {
            this.pickupTime = RHS;
        }

        public java.util.Date getEndDate() {
            if (this.isDiscontinued()) return this.archivedDate;
            else return this.endDate;
        }

        public void setEndDate(java.util.Date RHS) {
            this.endDate = RHS;
            if (isFavoriteCourse()) {
                stagedSig = stagedSig.withStoredProvenance(
                        stagedSig.storedProvenance().withAuthoredFavoriteEndDate(RHS == null ? null : RHS.toInstant()));
            }
        }

        public java.util.Date getWrittenDate() {
            return this.writtenDate;
        }

        public void setWrittenDate(java.util.Date RHS) {
            this.writtenDate = RHS;
        }

        public String getWrittenDateFormat() {
            return this.writtenDateFormat;
        }

        public void setWrittenDateFormat(String RHS) {
            this.writtenDateFormat = RHS;
        }

        public String getRxDateFormat() {
            return this.rxDateFormat;
        }

        public void setRxDateFormat(String RHS) {
            this.rxDateFormat = RHS;
        }

        public String getProtocol() {
            return protocol;
        }

        public void setProtocol(String protocol) {
            this.protocol = protocol;
        }


        public String getPriorRxProtocol() {
            return priorRxProtocol;
        }

        public void setPriorRxProtocol(String priorRxProtocol) {
            this.priorRxProtocol = priorRxProtocol;
        }

        public Integer getPharmacyId() {
            return pharmacyId;
        }

        public void setPharmacyId(Integer pharmacyId) {
            this.pharmacyId = pharmacyId;
        }

        /** Keep chart and print consumers consistent with the regimen chosen by UniqueMedicationList. */
        public boolean isCurrent() {
            if (isArchived() || isDiscontinued() || isCustomNote()) return false;
            if (cdsCurrentness != null) return "CURRENT".equals(cdsCurrentness);
            return MedicationActivity.isActiveCourse(isLongTerm(), getStartDateUnknown() ? null : getRxDate(),
                    getEndDate(), isPastMed(), getRxStatus());
        }

        /** Whether this draft carries an explicitly recorded course from a prescription favorite. */
        public boolean isFavoriteCourse() {
            return stagedSig.storedProvenance().favoriteCourse();
        }

        /** Blank and numeric zero both mark an unspecified course on a prescription favorite. */
        public boolean hasRecordedDuration() {
            return hasRecordedDuration(duration);
        }

        static boolean hasRecordedDuration(String duration) {
            return StringUtils.isNotBlank(duration) && !"0".equals(DoseText.ofNumericText(duration));
        }

        /** An unquantified or unrepresentable favorite course needs an end date chosen by the prescriber. */
        public boolean isFavoriteEndDateRequired() {
            return isFavoriteCourse() && calculatedCourseEnd() == null;
        }

        public Date getAuthoredFavoriteEndDate() {
            java.time.Instant authored = stagedSig.storedProvenance().authoredFavoriteEndDate();
            return authored == null ? null : Date.from(authored);
        }

        public boolean hasValidFavoriteEndDate() {
            Date authored = getAuthoredFavoriteEndDate();
            return !isFavoriteEndDateRequired() || authored != null && getRxDate() != null
                    && org.apache.commons.lang3.time.DateUtils.truncatedCompareTo(
                            authored, getRxDate(), java.util.Calendar.DATE) >= 0;
        }

        public void calcEndDate() {
            // Imported dispense duration/refills do not establish a treatment discontinuation date.
            if (cdsCurrentness != null) return;
            RxUtil.applyMitteDuration(this);
            Date calculated = calculatedCourseEnd();
            if (calculated != null) endDate = calculated;
            else if (isFavoriteCourse()) endDate = getAuthoredFavoriteEndDate();
        }

        /** Only a matching projection can be an end calculated from a padded start date. */
        static boolean matchesCalculatedEnd(Drug drug, Date end) {
            var course = new Prescription(0, null, 0);
            copyCourseFields(drug, course);
            course.setUnitName(drug.getUnitName());
            Date calculated = course.calculatedCourseEnd();
            if (calculated != null && org.apache.commons.lang3.time.DateUtils.isSameDay(calculated, end)) return true;

            // Older native saves multiplied even a complete written course by the number of fills.
            // That date is no more precise than the padded start from which it was calculated.
            if (course.getRepeat() <= 0 || StringUtils.isBlank(course.duration)) return false;
            Date legacy = course.calculatedCourseEnd(true);
            return legacy != null && org.apache.commons.lang3.time.DateUtils.isSameDay(legacy, end);
        }

        /** Whether the written course ends after the last year that an end date can be stored in. */
        public boolean isEndBeyondCalendar() {
            return getRxDate() != null && StringUtils.isNotBlank(duration) && numericCourse(duration) != null
                    && RxUtil.findNDays(durationUnit) > 0 && calculatedCourseEnd() == null;
        }

        /** End dates have day precision. Include every fill before rounding a partial day upward. */
        private Date calculatedCourseEnd() {
            return calculatedCourseEnd(false);
        }

        private Date calculatedCourseEnd(boolean legacyRefills) {
            if (getRxDate() == null) return null;
            int days;
            if (StringUtils.isBlank(duration)) {
                days = RxUtil.mitteEndDateDays(this);
            } else {
                BigDecimal amount = numericCourse(duration);
                int daysPerUnit = (int) RxUtil.findNDays(durationUnit);
                if (amount == null || isFavoriteCourse() && amount.signum() > 0 && daysPerUnit == 0) return null;
                try {
                    long fills = !legacyRefills && RxUtil.coversAllFills(this) ? 1L : 1L + Math.max(0, getRepeat());
                    days = amount.multiply(BigDecimal.valueOf(daysPerUnit)).multiply(BigDecimal.valueOf(fills))
                            .setScale(0, RoundingMode.CEILING).intValueExact();
                } catch (ArithmeticException unrepresentable) {
                    return null;
                }
            }
            GregorianCalendar calendar = new GregorianCalendar(Locale.CANADA);
            calendar.setTime(getRxDate());
            calendar.add(java.util.Calendar.DATE, days);
            return calendar.get(java.util.Calendar.YEAR) <= 9999 ? calendar.getTime() : null;
        }

        private static BigDecimal numericCourse(String duration) {
            String plain = DoseText.ofNumericText(duration);
            // DoseText leaves unrepresentable exponents and historical prose unchanged.
            if (StringUtils.isEmpty(plain)) return null;
            boolean hasDecimalPoint = false;
            for (int i = 0; i < plain.length(); i++) {
                char ch = plain.charAt(i);
                if (ch == '.' && !hasDecimalPoint && i > 0 && i < plain.length() - 1) {
                    hasDecimalPoint = true;
                } else if (ch < '0' || ch > '9') {
                    return null;
                }
            }
            return new BigDecimal(plain);
        }

        public String getBrandName() {
            return this.BN;
        }

        public void setBrandName(String RHS) {
            this.BN = RHS;
            // this.gcn=null;
        }

		/**
		 * Retrieves the Generic Code Number Sequence Number (GCN_SEQNO) for this prescription drug.
		 * The GCN_SEQNO is a unique identifier used in drug reference systems to identify specific drug products.
		 *
		 * @return String the Generic Code Number Sequence Number, or null if not set
		 * @since 2022-12-16
		 */
		public String getGCN_SEQNO() {
            return this.GCN_SEQNO;
        }

		/**
		 * Sets the Generic Code Number Sequence Number (GCN_SEQNO) for this prescription drug.
		 * The GCN_SEQNO is a unique identifier used in drug reference systems to identify specific drug products.
		 *
		 * @param RHS String the Generic Code Number Sequence Number to set
		 * @since 2022-12-16
		 */
		public void setGCN_SEQNO(String RHS) {
            this.GCN_SEQNO = RHS;
            // this.gcn=null;
        }

        /*
         * public RxDrugData.GCN getGCN() { if (this.gcn==null) { this.gcn = new RxDrugData().getGCN(this.BN, this.GCN_SEQNO); }
         *
         * return gcn; }
         */
        /** An untitled custom note or a new blank custom drug still uses the custom name editor. */
        public boolean usesCustomNameEditor() {
            return isCustomNote() || isCustom() || getPrescribingName().isEmpty();
        }

        /** The identity to show and print without converting a generic-only product into a brand. */
        public String getPrescribingName() {
            return java.util.stream.Stream.of(getCustomName(), getBrandName(), getGenericName(), getDrugPrescribed())
                    .filter(io.github.carlos_emr.carlos.util.StringUtils::filled).findFirst().orElse("");
        }

        public boolean isCustom() {
			return this.customName != null;
        }

        public String getCustomName() {
            return this.customName;
        }

        // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
        @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
        public void setCustomName(String RHS) {
            this.customName = RHS;
            if (this.customName != null) {
                if (this.customName.equalsIgnoreCase("null") || this.customName.equalsIgnoreCase("")) {
                    this.customName = null;
                }
            }
        }

        public float getTakeMin() {
            return this.takeMin;
        }

        private void copyDoseFrom(Prescription source) {
            takeMin = source.takeMin;
            takeMax = source.takeMax;
            stagedSig = stagedSig.withExactDoseBounds(source.stagedSig.exactDoseBounds());
        }

        public void setTakeMin(float RHS) {
            this.takeMin = RHS;
            stagedSig = stagedSig.withExactDoseBounds(stagedSig.exactDoseBounds().withMin(null));
        }

        /** Keeps the authored minimum for the editor's dispensing calculation. */
        public void setTakeMin(java.math.BigDecimal numerator, java.math.BigDecimal denominator) {
            if (denominator.signum() <= 0) throw new IllegalArgumentException("Dose denominator must be positive");
            takeMin = numerator.divide(denominator, java.math.MathContext.DECIMAL64).floatValue();
            stagedSig = stagedSig.withExactDoseBounds(
                    stagedSig.exactDoseBounds().withMin(new io.github.carlos_emr.carlos.prescript.sig.ExactAmount(numerator, denominator)));
        }

        /** @return the parsed numerator and denominator, or null when only a numeric minimum is known */
        public String getExactTakeMin() { return stagedSig.exactDoseBounds().minText(); }

        /** @return ExactAmount exact parsed lower dose, or {@code null} when only a numeric minimum is known */
        public io.github.carlos_emr.carlos.prescript.sig.ExactAmount getExactTakeMinAmount() {
            return stagedSig.exactDoseBounds().min();
        }

        /** Returns the staged ratio only when the maximum came from an exact parsed dose. */
        public String getExactTakeMax() {
            return stagedSig.exactDoseBounds().maxText();
        }

        /** @return ExactAmount exact parsed upper dose, or {@code null} when only a numeric maximum is known */
        public io.github.carlos_emr.carlos.prescript.sig.ExactAmount getExactTakeMaxAmount() {
            return stagedSig.exactDoseBounds().max();
        }

        public String getTakeMinString() {
            return RxUtil.FloatToString(this.takeMin);
        }

        public float getTakeMax() {
            return this.takeMax;
        }

        public void setTakeMax(float RHS) {
            this.takeMax = RHS;
            stagedSig = stagedSig.withExactDoseBounds(stagedSig.exactDoseBounds().withMax(null));
        }

        /**
         * Records an authored exact dose for calculations while retaining the legacy float projection.
         * A later numeric edit through {@link #setTakeMax(float)} discards this parsed fraction.
         *
         * @param numerator BigDecimal exact parsed dose numerator
         * @param denominator BigDecimal positive parsed dose denominator
         * @throws IllegalArgumentException when the denominator is not positive
         */
        public void setTakeMax(java.math.BigDecimal numerator, java.math.BigDecimal denominator) {
            if (denominator.signum() <= 0) throw new IllegalArgumentException("Dose denominator must be positive");
            takeMax = numerator.divide(denominator, java.math.MathContext.DECIMAL64).floatValue();
            stagedSig = stagedSig.withExactDoseBounds(
                    stagedSig.exactDoseBounds().withMax(new io.github.carlos_emr.carlos.prescript.sig.ExactAmount(numerator, denominator)));
        }

        /** @return BigDecimal exact parsed numerator, or null for legacy/numerically edited doses */
        public java.math.BigDecimal getTakeMaxNumerator() {
            io.github.carlos_emr.carlos.prescript.sig.ExactAmount max = stagedSig.exactDoseBounds().max();
            return max == null ? null : max.numerator();
        }

        /** @return BigDecimal exact parsed denominator, or null for legacy/numerically edited doses */
        public java.math.BigDecimal getTakeMaxDenominator() {
            io.github.carlos_emr.carlos.prescript.sig.ExactAmount max = stagedSig.exactDoseBounds().max();
            return max == null ? null : max.denominator();
        }

        public String getTakeMaxString() {
            return RxUtil.FloatToString(this.takeMax);
        }

        public String getFrequencyCode() {
            return this.frequencyCode;
        }

        public void setFrequencyCode(String RHS) {
            this.frequencyCode = RHS;
        }

        public String getDuration() {
            return this.duration;
        }

        public void setDuration(String RHS) {
            this.duration = RHS;
            if (stagedSig.durationProvenance().isEstimatedFromQuantity()) {
                stagedSig = stagedSig.withDurationProvenance(StagedSig.DurationProvenance.NONE);
            }
        }

        /** An estimated course can be discarded when a later edit makes it impossible to calculate. */
        public void applyEstimatedDuration(String estimate, String unit) {
            duration = estimate;
            durationUnit = unit;
            if (estimate != null) {
                stagedSig = stagedSig.withDurationProvenance(StagedSig.DurationProvenance.ESTIMATED_FROM_QUANTITY);
            } else if (stagedSig.durationProvenance().isEstimatedFromQuantity()) {
                stagedSig = stagedSig.withDurationProvenance(StagedSig.DurationProvenance.NONE);
            }
        }

        public boolean isDurationEstimatedFromQuantity() {
            return stagedSig.durationProvenance().isEstimatedFromQuantity();
        }

        public String getDurationUnit() {
            return this.durationUnit;
        }

        public void setDurationUnit(String RHS) {
            if (!Objects.equals(this.durationUnit, RHS)
                    && stagedSig.durationProvenance().isEstimatedFromQuantity()) {
                stagedSig = stagedSig.withDurationProvenance(StagedSig.DurationProvenance.NONE);
            }
            this.durationUnit = RHS;
        }

        public String getQuantity() {
            return quantity == null ? "" : quantity;
        }

        /** The combined quantity and unit displayed on the staged prescription card. */
        public String getDispenseQuantityText() {
            StagedSig.StoredProvenance stored = stagedSig.storedProvenance();
            if (stored.isBlankDispense() || (stored.isPreservedStored() && stored.storedQuantity() == null)) return "";
            return PrescriptionDispensingFooter.quantityWithUnit(getQuantity(), unitName);
        }

        /** Updates the editor's display fields while keeping the source quantity and unit for an unchanged renewal. */
        public void setCarriedDispenseDisplay(String amount, String displayUnit) {
            setCarriedDispenseDisplay(amount, displayUnit, null);
        }

        /** Carries the verified package measurement independently of the editable amount and repeats. */
        public void setCarriedDispenseDisplay(String amount, String displayUnit, String sourcePackageUnit) {
            stagedSig = stagedSig.withStoredProvenance(
                    stagedSig.storedProvenance().withCarriedPackageUnit(sourcePackageUnit));
            if (amount != null && !amount.isBlank()) quantity = amount;
            unitName = displayUnit;
        }

        public void setQuantity(String RHS) {
            StagedSig updated = stagedSig.withQuantitySetDirectly();
            StagedSig.StoredProvenance stored = updated.storedProvenance();
            if (!Objects.equals(this.quantity, RHS)
                    || stored.isBlankDispense()
                    || (stored.isPreservedStored() && stored.storedQuantity() == null && "0".equals(RHS))) {
                updated = updated.withStoredProvenance(stored.withoutPreservedDispenseFields());
            }
            stagedSig = updated;
            if (RHS == null || RHS.equals("null") || RHS.length() < 1) {
                this.quantity = "0";
            } else {
                this.quantity = RHS;
            }
        }

        public int getRepeat() {
            return this.repeat;
        }

        /** SQL NULL means the refill count has never been recorded. */
        public Integer getRecordedRepeat() {
            return (sourceNullDefaultColumns & 4) != 0 && repeat == 0 ? null : repeat;
        }

        public void setRepeat(int RHS) {
            sourceNullDefaultColumns &= ~4;
            this.repeat = RHS;
        }

        public java.util.Date getLastRefillDate() {
            return this.lastRefillDate;
        }

        public void setLastRefillDate(java.util.Date RHS) {
            this.lastRefillDate = RHS;
        }

        public boolean getNosubs() {
            return this.nosubs;
        }

        public int getNosubsInt() {
            if (this.getNosubs() == true) {
                return 1;
            } else {
                return 0;
            }
        }

        public void setNosubs(boolean RHS) {
            this.nosubs = RHS;
        }

        public void setNosubs(int RHS) {
            if (RHS == 0) {
                this.setNosubs(false);
            } else {
                this.setNosubs(true);
            }
        }

        public boolean isPrn() {//conventional name for getter of boolean variable
            return this.prn;
        }

        public boolean getPrn() {
            return this.prn;
        }

        public int getPrnInt() {
            if (this.getPrn() == true) {
                return 1;
            } else {
                return 0;
            }
        }

        public void setPrn(boolean RHS) {
            this.prn = RHS;
        }

        public void setPrn(int RHS) {
            if (RHS == 0) {
                this.setPrn(false);
            } else {
                this.setPrn(true);
            }
        }

        public Boolean getLongTerm() {
            return this.longTerm;
        }

        public void setLongTerm(Boolean trueFalseNull) {
            this.longTerm = trueFalseNull;
        }

        public boolean getShortTerm() {
            return this.shortTerm;
        }

        public void setShortTerm(boolean st) {
            this.shortTerm = st;
        }

        public void setNonAuthoritative(boolean nonAuthoritative) {
            this.nonAuthoritative = nonAuthoritative;
        }

        public boolean isNonAuthoritative() {
            return this.nonAuthoritative;
        }

        public boolean isPastMed() {
            boolean trueFalse = Boolean.FALSE;
            if (this.pastMed != null) {
                trueFalse = this.pastMed;
            }
            return trueFalse;
        }

        public Boolean getPastMed() {
            return this.pastMed;
        }

        public void setPastMed(Boolean trueFalseNull) {
            this.pastMed = trueFalseNull;
        }

        public boolean getDispenseInternal() {
            return isDispenseInternal();
        }

        public boolean isDispenseInternal() {
            return dispenseInternal;
        }

        public void setDispenseInternal(boolean dispenseInternal) {
            this.dispenseInternal = dispenseInternal;
        }

        public boolean isPatientCompliance() {
            boolean trueFalse = Boolean.FALSE;
            if (this.patientCompliance != null) {
                trueFalse = this.patientCompliance;
            }
            return trueFalse;
        }

        public Boolean getPatientCompliance() {
            return this.patientCompliance;
        }

        public void setPatientCompliance(Boolean trueFalseNull) {
            this.patientCompliance = trueFalseNull;
        }

        public String getSpecial() {

            //if (special == null || special.length() < 6) {
            if (special == null || special.length() < 4) {
                // the reason this is here is because Tomislav/Caisi was having massive problems tracking down
                // drugs that randomly go missing in prescriptions, like a list of 20 drugs and 3 would be missing on the prescription.
                // it was tracked down to some code which required a special, but we couldn't figure out why a special was required or missing.
                // so now we have code to log an error when a drug is missing a special, we still don't know why it's required or missing
                // but at least we know which drug does it.
                logger.warn("Someone is retrieving the drug special but it appears to be blank (length={})", safeLength(special));
            }

            return special;
        }

        public String getOutsideProviderName() {
            return this.outsideProviderName;
        }

        public void setOutsideProviderName(String outsideProviderName) {
            this.outsideProviderName = outsideProviderName;
        }

        public String getOutsideProviderOhip() {
            return this.outsideProviderOhip;
        }

        public void setOutsideProviderOhip(String outsideProviderOhip) {
            this.outsideProviderOhip = outsideProviderOhip;
        }

        /**
         * Retains the exact directions still displayed in the editor when Save and Print
         * replaces the draft text with a formatted prescription. Subsequent quantity or
         * repeat edits can make the printed footer differ from the current card values.
         *
         * @param text String formatted prescription including the product and footer
         */
        public void retainIssuedText(String text) {
            useIssuedText(text, null);
        }

        /** The editor keeps the original directions when Save &amp; Print adds a heading and dispensing footer. */
        public String editableDirections() {
            return issuedCardDirections == null ? getSpecial() : issuedCardDirections;
        }

        /** Keep the editable text alongside the issued prescription until the next directions change. */
        public void useIssuedText(String issued, String editorText) {
            String directions = editorText == null ? editableDirections() : editorText;
            setSpecial(issued);
            issuedCardDirections = Objects.toString(directions, "");
        }

        /** @return String original editor text for a retained issued card, or null after a directions edit */
        public String issuedCardDirections() {
            return issuedCardDirections;
        }

        public void setSpecial(String RHS) {
            issuedCardDirections = null;

            //if (RHS == null || RHS.length() < 6) {
            if (RHS == null || RHS.length() < 4) {
                logger.warn("Someone is setting the drug special but it appears to be blank (incomingLength={})", safeLength(RHS));
            }

            if (RHS != null) {
                if (!RHS.equals("null")) {
                    special = RHS;
                } else {
                    special = null;
                }
            } else {
                special = null;
            }

            //if (special == null || special.length() < 6) {
            if (special == null || special.length() < 4) {
                logger.warn("after processing the drug special but it appears to be blank (length={})", safeLength(special));
            }
        }

        public String getSpecialDisplay() {
            String ret = "";

            String s = this.getSpecial();

            if (s != null) {
                if (s.length() > 0) {
                    ret = "<br>";

                    int i;
                    String[] arr = s.split("\n");

                    for (i = 0; i < arr.length; i++) {
                        ret += arr[i].trim();
                        if (i < arr.length - 1) {
                            ret += "; ";
                        }
                    }
                }
            }

            return ret;
        }

        //function used for passing data to LogAction; maps to data column in log table
        public String getAuditString() {
            return getFullOutLine();
        }

        // Only unique chart views populate this. Signed scripts must use the stored prescription text.
        private transient String chartDescription;

        public String getFullOutLine() {
            String description = chartDescription == null ? getSpecial() : chartDescription;
            return RxPrescriptionData.getFullOutLine(withDispensingRestrictions(description, getNosubs(),
                    getRefillQuantity(), getRefillDuration(), cdsCurrentness != null));
        }

        /** Include separately stored dispensing instructions in signed outlines and timeline descriptions. */
        static String withDispensingRestrictions(String description, boolean noSubstitution,
                                                  Integer quantity, Integer days, boolean imported) {
            if (StringUtils.isBlank(description)) return "";
            var text = new StringBuilder(description);
            if (noSubstitution) text.append("\nSUBSTITUTION NOT ALLOWED");
            if ((quantity != null && quantity > 0) || (days != null && days > 0)) {
                text.append("\nRefill: Qty:").append(Objects.toString(quantity, imported ? "Unknown" : "0"))
                        .append(" Duration:").append(days == null && imported ? "Unknown" : Objects.toString(days, "0") + " Days");
            }
            return text.toString();
        }

        // The health passport has only ten characters for the dose and ten for the frequency.
        private static final String SEE_RX = "See Rx";

        public String getDosageDisplay() {
            if (cdsDoseText != null) return cdsDoseText;
            return writtenRegimenForDisplay().isEmpty() ? recordedDoseForDisplay() : SEE_RX;
        }

        private String recordedDoseForDisplay() {
            return getTakeMin() > 0 && getTakeMax() > 0 ? DoseText.range(getTakeMin(), getTakeMax()) : "";
        }

        // Missing dose bounds are not zero doses. A stored opening dose also cannot describe a taper.
        private String writtenRegimenForDisplay() {
            String directions = issuedCardDirections;
            if (directions == null && StringUtils.isNotBlank(special)) {
                directions = RxUtil.trimSpecial(this);
            }
            if (StringUtils.isBlank(directions)) {
                return "";
            }
            return getTakeMin() <= 0 || getTakeMax() <= 0 || RxUtil.needsWrittenRegimen(directions)
                    ? directions : "";
        }

        public String getCdsCurrentness() { return cdsCurrentness; }


        public void setCdsCurrentness(String value) { this.cdsCurrentness = value; }

        public String getCdsDoseText() { return cdsDoseText; }

        public void setCdsDoseText(String value) { this.cdsDoseText = value; }

        public Boolean getCdsProjectionIncomplete() { return cdsProjectionIncomplete; }

        public void setCdsProjectionIncomplete(Boolean value) { this.cdsProjectionIncomplete = value; }

        public Boolean getCdsSubstitutionNotAllowed() { return cdsSubstitutionNotAllowed; }

        public void setCdsSubstitutionNotAllowed(Boolean value) { this.cdsSubstitutionNotAllowed = value; }

        public Boolean getCdsNonAuthoritative() { return cdsNonAuthoritative; }

        public void setCdsNonAuthoritative(Boolean value) { this.cdsNonAuthoritative = value; }

        /** Imported history cannot silently resolve unknown currentness, substitution or authority. */
        public void requireSafeImportedRenewal() {
            if (getUnconfirmedDispenseUnit() != null) throw PrescriptionDispensingFooter.ConflictingInstructionsException.unconfirmedUnit();
            requireOrderedDose();
            PrescriptionDispensingFooter.requireConsistentDispensing(getSpecial(), getRecordedQuantity(), getRecordedUnitName(), getRecordedRepeat());
            if (cdsCurrentness != null && (!"CURRENT".equals(cdsCurrentness)
                    || !Boolean.FALSE.equals(cdsProjectionIncomplete)
                    || cdsSubstitutionNotAllowed == null || cdsNonAuthoritative == null
                    || Boolean.TRUE.equals(cdsNonAuthoritative)
                    || io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationDose.parse(cdsDoseText).isEmpty())) {
                throw io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationCompatibilityException.renewalRequiresReview();
            }
        }

        public String getFreqDisplay() {
            String ret = this.getFrequencyCode();
            if (this.getPrn()) {
                ret += " PRN ";
            }
            return ret;
        }

        // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
        @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
        public String getRxDisplay() {
            try {
                StringBuilder ret = new StringBuilder(getDrugName());
                String directions = writtenRegimenForDisplay();
                if (!directions.isEmpty()) {
                    ret.append(directions);
                    if (getPrn() && !RxUtil.directionsSpecifyPrn(directions)) {
                        ret.append(" PRN ");
                    }
                } else {
                    ret.append(recordedDoseForDisplay());
                    String freq = StringUtils.trimToNull(getFrequencyCode());
                    if (freq != null && !"null".equalsIgnoreCase(freq)) {
                        ret.append(' ').append(freq);
                    }
                    if (getPrn()) {
                        ret.append(" PRN ");
                    }
                    appendDurationDisplay(ret);
                }

                String rawQuantity = StringUtils.trimToNull(getQuantity());
                if (rawQuantity != null && !"null".equalsIgnoreCase(rawQuantity) && !isZeroQuantityText(rawQuantity)) {
                    String displayQuantity = getDispenseQuantityText();
                    if (!displayQuantity.isBlank()) {
                        ret.append("  ").append(displayQuantity).append(" Qty");
                    }
                }
                ret.append("  Repeats: ").append(this.getRepeat());

                if (this.getNosubs()) {
                    ret.append(" No subs ");
                }

                return ret.toString();
            } catch (Exception e) {
                logger.error("Prescription operation failed ({})", e.getClass().getSimpleName());
                return null;
            }
        }

        // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison against literal "null" sentinel; not a security decision.
        @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison against literal null sentinel; not a security decision")
        private void appendDurationDisplay(StringBuilder ret) {
            String rawDuration = StringUtils.trimToNull(this.getDuration());
            if (rawDuration == null || "null".equalsIgnoreCase(rawDuration)) {
                return;
            }
            BigDecimal parsedDuration = parseDisplayDuration(rawDuration);
            if (parsedDuration != null && parsedDuration.compareTo(BigDecimal.ZERO) <= 0) {
                return;
            }
            ret.append(' ').append(rawDuration);
            String unitLabel = durationUnitDisplayLabel(getDurationUnit());
            if (!unitLabel.isEmpty()) {
                ret.append(' ').append(unitLabel);
                if (parsedDuration != null && parsedDuration.compareTo(BigDecimal.ONE) > 0) {
                    ret.append('s');
                }
            }
        }

        private static BigDecimal parseDisplayDuration(String rawDuration) {
            try {
                return new BigDecimal(rawDuration);
            } catch (Exception durationCalcException) {
                logger.error("Prescription duration could not be parsed ({})",
                        durationCalcException.getClass().getSimpleName());
                return null;
            }
        }

        private static String durationUnitDisplayLabel(String unit) {
            if ("D".equals(unit)) {
                return "Day";
            }
            if ("W".equals(unit)) {
                return "Week";
            }
            if ("M".equals(unit)) {
                return "Month";
            }
            return "";
        }

        private static boolean isZeroQuantityText(String rawQuantity) {
            try {
                return new BigDecimal(rawQuantity).compareTo(BigDecimal.ZERO) == 0;
            } catch (NumberFormatException _) {
                return false;
            }
        }

        public String getDrugName() {
            return StringUtils.defaultIfBlank(getPrescribingName(), "Unknown") + " ";
        }

        public String getFullFrequency() {
            if (cdsDoseText == null && !writtenRegimenForDisplay().isEmpty()) {
                return SEE_RX;
            }
            String dose = recordedDoseForDisplay();
            String freq = StringUtils.trimToEmpty(getFrequencyCode());
            return (dose + " " + freq).strip();
        }

        public String getFullDuration() {
            String amount = StringUtils.defaultString(duration);
            String unit = StringUtils.trimToEmpty(durationUnit);
            if (amount.isEmpty() || unit.isEmpty()) return amount;
            BigDecimal numeric = numericCourse(duration);
            if (numeric == null) return amount + " " + unit;
            String label = switch (com.google.common.base.Ascii.toUpperCase(unit)) {
                case "D" -> "Day";
                case "W" -> "Week";
                case "M" -> "Month";
                default -> unit;
            };
            if (label.equals(unit)) return amount + " " + unit;
            return amount + " " + label + (numeric.signum() > 0 && numeric.compareTo(BigDecimal.ONE) != 0 ? "s" : "");
        }

        public void Delete() {
            try {
                DrugDao drugDao = (DrugDao) SpringUtils.getBean(DrugDao.class);
                Drug drug = drugDao.find(getDrugId());
                if (drug != null) {
                    drug.archive();
                    drugDao.merge(drug);
                }
            } catch (Exception e) {
                logger.error("Prescription operation failed ({})", e.getClass().getSimpleName());
            }
        }

        public boolean Save() {
            return Save(null);
        }


        public boolean Print(LoggedInInfo loggedInInfo) {
            PrescriptionDao dao = SpringUtils.getBean(PrescriptionDao.class);
            io.github.carlos_emr.carlos.commn.model.Prescription p = dao.find(ConversionUtils.fromIntString(getScript_no()));
            String providerNo = loggedInInfo.getLoggedInProviderNo();

            if (p == null) return false;

            String dates_reprinted = p.getDatesReprinted();
            String now = DateUtils.format("yyyy-MM-dd HH:mm:ss", new Date());
            if (dates_reprinted != null && dates_reprinted.length() > 0) {
                dates_reprinted += "," + now + ";" + providerNo;
            } else {
                dates_reprinted = now + ";" + providerNo;
            }
            p.setDatesReprinted(dates_reprinted);
            dao.merge(p);
            this.setNumPrints(this.getNumPrints() + 1);

            return true;

        }

        public int getNextPosition() {
            DrugDao dao = SpringUtils.getBean(DrugDao.class);
            int position = dao.getMaxPosition(this.getDemographicNo());
            return (position + 1);
        }

        /** An absent historical upper bound may be zero. Two recorded bounds must agree on their order. */
        public void requireOrderedDose() {
            StagedSig.ExactDoseBounds bounds = stagedSig.exactDoseBounds();
            // Only historical rows may carry a one-sided dose without reconciling a product edit.
            if (stagedSig.productChanged() && ((takeMin > 0 && takeMax == 0 && bounds.hasParsedMax() && !bounds.hasParsedMin())
                    || (takeMax > 0 && takeMin == 0 && bounds.hasParsedMin() && !bounds.hasParsedMax()))) {
                throw new Drug.InvalidDoseRangeException();
            }
            Drug.requireOrderableDose(takeMin, takeMax);
        }

        public boolean Save(String scriptId) {
            requireOrderedDose();
            PrescriptionDispensingFooter.requireConsistentDispensing(getSpecial(), getRecordedQuantity(),
                    getRecordedUnitName(), getRecordedRepeat());
            this.calcEndDate();
            if (!hasValidFavoriteEndDate()) throw new IllegalArgumentException("Select an end date for this favorite course.");
            return saveRecordedCopy(scriptId);
        }

        /** Writes the recorded row as a new version without deriving new dose bounds or an end date. */
        public boolean saveRecordedCopy(String scriptId) {
            // Redact PHI - log only metadata (length), not prescription instructions
            String specialValue = getSpecial();
            if (specialValue == null || specialValue.length() < 6) {
                logger.warn("drug special appears to be null or empty (length={})",
                        specialValue == null ? 0 : specialValue.length());
            }

            DrugDao dao = SpringUtils.getBean(DrugDao.class);
            Drug drug = new Drug();

            this.position = this.getNextPosition();
            syncDrug(drug, ConversionUtils.fromIntString(scriptId));
            dao.persist(drug);
            drugId = drug.getId();
            sourceRowVersion = drug.getRowVersion();
            savedCreateDate = drug.getCreateDate();
            stagedSig = stagedSig.withProductChanged(false);

            return true;
        }

        /**
         * The {@code create_date} of the row the last save of this card wrote, or {@code null}
         * before it is saved. The row this save replaces is archived at this time (issue #6480).
         */
        public Date getSavedCreateDate() {
            return savedCreateDate == null ? null : new Date(savedCreateDate.getTime());
        }

        private void syncDrug(Drug drug, Integer scriptId) {
            // the fields set are based on previous code, I don't know the details of why which are and are not set and can not audit it at this point in time.
            if (cdsCurrentness == null) drug.setProviderNo(getProviderNo());
            else drug.setImportedPrescriberNo(getProviderNo());
            drug.setDemographicId(getDemographicNo());
            drug.setRxDate(getRxDate());
            drug.setEndDate(getEndDate());
            drug.setWrittenDate(getWrittenDate());
            drug.setBrandName(getBrandName());
            drug.setGcnSeqNo(getGCN_SEQNO());
            drug.setCustomName(getCustomName());
            drug.setTakeMin(getTakeMin());
            drug.setTakeMax(getTakeMax());
            drug.setFreqCode(getFrequencyCode());
            drug.setDuration(getDuration());
            drug.setDurUnit(getDurationUnit());
            drug.setQuantity(getQuantity());
            drug.setRepeat(getRepeat());
            drug.setLastRefillDate(getLastRefillDate());
            drug.setNoSubs(cdsCurrentness == null ? Boolean.valueOf(getNosubs()) : cdsSubstitutionNotAllowed);
            drug.setPrn(getPrn());
            drug.setSpecial(getSpecial());
            drug.setGenericName(getGenericName());
            drug.setScriptNo(scriptId);
            drug.setAtc(atcCode);
            drug.setRegionalIdentifier(regionalIdentifier);
            drug.setUnit(getUnit());
            drug.setMethod(getMethod());
            drug.setRoute(getRoute());
            drug.setDrugForm(getDrugForm());
            drug.setOutsideProviderName(getOutsideProviderName());
            drug.setOutsideProviderOhip(getOutsideProviderOhip());
            drug.setCustomInstructions(getCustomInstr());
            drug.setDosage(getDosage());
            drug.setMedicationComponents(getMedicationComponents());
            drug.setUnitName(getUnitName());
            StagedSig.StoredProvenance stored = stagedSig.storedProvenance();
            if (stored.isBlankDispense() || stored.isPreservedStored() || stored.preserveStoredDosage()) {
                String exactQuantity;
                String exactUnitName;
                if (stored.isBlankDispense()) {
                    exactQuantity = null;
                    exactUnitName = null;
                } else {
                    exactQuantity = stored.isPreservedStored() ? stored.storedQuantity() : drug.getQuantity();
                    if (stored.unconfirmedDispenseUnit() != null) {
                        // A non-prescribing status copy must keep the original unconfirmed spelling for review.
                        exactUnitName = stored.unconfirmedDispenseUnit();
                    } else {
                        exactUnitName = stored.isPreservedStored() ? stored.storedUnitName() : drug.getUnitName();
                    }
                }
                drug.setExactMedicationDetails(
                        exactQuantity,
                        exactUnitName,
                        stored.preserveStoredDosage() ? stored.storedDosage() : drug.getDosage(),
                        getMedicationComponents());
            }
            drug.setLongTerm(getLongTerm());
            drug.setShortTerm(getShortTerm());
            drug.setCustomNote(isCustomNote());
            drug.setPastMed(getPastMed());
            drug.setDispenseInternal(getDispenseInternal());
            drug.setSpecialInstruction(getSpecialInstruction());
            drug.setPatientCompliance(getPatientCompliance());
            drug.setNonAuthoritative(cdsCurrentness == null ? Boolean.valueOf(isNonAuthoritative()) : cdsNonAuthoritative);
            drug.setPickUpDateTime(getPickupDate());
            drug.setETreatmentType(getETreatmentType());
            drug.setRxStatus(getRxStatus());
            drug.setCdsCurrentness(getCdsCurrentness());
            drug.setCdsDoseText(getCdsDoseText());
            drug.setCdsProjectionIncomplete(getCdsProjectionIncomplete());
            drug.setDispenseInterval(getDispenseInterval());
            if (cdsCurrentness == null) {
                drug.setRefillQuantity(getRefillQuantity());
                drug.setRefillDuration(getRefillDuration());
            } else {
                drug.setImportedRefillQuantity(getRefillQuantity());
                drug.setImportedRefillDuration(getRefillDuration());
            }
            drug.setHideFromCpp(isHideCpp());
            drug.setPosition(position);
            if (cdsCurrentness == null) drug.setComment(getComment());
            else drug.setImportedProviderNotes(getComment());
            drug.setStartDateUnknown(getStartDateUnknown());
            drug.setDispenseInternal(getDispenseInternal());
            drug.setProtocol(protocol);
            drug.setPriorRxProtocol(priorRxProtocol);
            drug.setPharmacyId(getPharmacyId());
            drug.restoreNullDefaultColumns(sourceNullDefaultColumns);
        }

        // Favorites store a single instructions field. Use the two current editor values
        // so a previous product heading or an earlier pharmacy note cannot leak into a template.
        private String favoriteInstructions() {
            String directions = Objects.toString(editableDirections(), "");
            String extra = getSpecialInstruction();
            if (StringUtils.isBlank(extra) || "null".equalsIgnoreCase(extra)) return directions;
            String text = directions.replace("\r\n", "\n").stripTrailing();
            String note = extra.replace("\r\n", "\n").strip();
            if (text.isEmpty()) return note;
            if (text.equals(note) || text.endsWith("\n" + note)) return text;
            return text + "\n" + note;
        }

        public boolean AddToFavorites(String providerNo, String favoriteName) {
            Favorite fav = new Favorite(0, providerNo, favoriteName, getBrandName(), getGCN_SEQNO(),
                    getCustomName(), getTakeMin(), getTakeMax(), getFrequencyCode(), getDuration(), getDurationUnit(),
                    getRecordedQuantity(), getRepeat(), getNosubsInt(), getPrnInt(), favoriteInstructions(),
                    getGenericName(), getAtcCode(), getRegionalIdentifier(), getUnit(), getRecordedUnitName(),
                    getMethod(), getRoute(), getDrugForm(), getCustomInstr(), getRecordedDosage());
            fav.setRecordedRepeat(this.getRecordedRepeat());
            fav.special = PrescriptionDispensingFooter.favoriteDirections(fav.special, fav.quantity, fav.unitName,
                    fav.repeat, fav.nosubs, getCarriedPackageUnit());
            fav.setDispenseInternal(this.getDispenseInternal());
            fav.setMedicationComponents(getMedicationComponents());

            return fav.Save();
        }

        /**
         * Getter for property atcCode.
         *
         * @return Value of property atcCode.
         */
        public java.lang.String getAtcCode() {
            return atcCode;
        }

        /**
         * Checks to see if atcCode is not null or an emtpy string
         */
        public boolean isValidAtcCode() {
            if (atcCode != null && !atcCode.trim().equals("")) {
                return true;
            }
            return false;
        }

        /**
         * Setter for property atcCode.
         *
         * @param atcCode New value of property atcCode.
         */
        public void setAtcCode(java.lang.String atcCode) {
            this.atcCode = atcCode;
        }

        /**
         * Getter for property regionalIdentifier.
         *
         * @return Value of property regionalIdentifier.
         */
        public java.lang.String getRegionalIdentifier() {
            return regionalIdentifier;
        }

        /**
         * Setter for property regionalIdentifier.
         *
         * @param regionalIdentifier New value of property regionalIdentifier.
         */
        public void setRegionalIdentifier(java.lang.String regionalIdentifier) {
            this.regionalIdentifier = regionalIdentifier;
        }

        /**
         * Getter for property method.
         *
         * @return Value of property method.
         */
        public java.lang.String getMethod() {
            return method;
        }

        /**
         * Setter for property method.
         *
         * @param method New value of property method.
         */
        public void setMethod(java.lang.String method) {
            this.method = method;
        }

        /**
         * Getter for property unit.
         *
         * @return Value of property unit.
         */
        public java.lang.String getUnit() {
            return unit;
        }

        /**
         * Setter for property unit.
         *
         * @param unit New value of property unit.
         */
        public void setUnit(java.lang.String unit) {
            this.unit = unit;
        }

        /**
         * Getter for property unitName
         *
         * @return Value of property unitName.
         */
        public java.lang.String getUnitName() {
            return unitName;
        }

        /**
         * Setter for property unitName.
         *
         * @param unitName New value of property unitName.
         */
        public void setUnitName(java.lang.String unitName) {
            StagedSig.StoredProvenance stored = stagedSig.storedProvenance();
            if (!Objects.equals(this.unitName, unitName)
                    || (stored.isBlankDispense() && unitName != null)) {
                stagedSig = stagedSig.withStoredProvenance(stored.withoutPreservedDispenseFields());
            }
            this.unitName = unitName;
        }

        /**
         * Getter for property route.
         *
         * @return Value of property route.
         */
        public java.lang.String getRoute() {
            return route;
        }

        /**
         * Setter for property route. Updates only the mutable SIG route; catalog organ route
         * metadata is recorded explicitly at DrugRef/database load sites via
         * {@link #recordCatalogRouteIfOrgan(String)}.
         *
         * @param route New value of property route.
         */
        public void setRoute(java.lang.String route) {
            this.route = route;
        }

        public java.lang.String getDrugForm() {
            return drugForm;
        }

        public void setDrugForm(java.lang.String drugForm) {
            this.drugForm = drugForm;
        }

        /**
         * Setter for property custom (does it have customized directions)
         *
         * @param custom value for custom
         */
        public void setCustomInstr(boolean custom) {
            this.custom = custom;
        }

        public boolean getCustomInstr() {
            return this.custom;
        }

        /**
         * Getter for property rxCreatedDate.
         *
         * @return Value of property rxCreatedDate.
         */
        public java.util.Date getRxCreatedDate() {
            return rxCreatedDate;
        }

        /**
         * Setter for property rxCreatedDate.
         *
         * @param rxCreatedDate New value of property rxCreatedDate.
         */
        public void setRxCreatedDate(java.util.Date rxCreatedDate) {
            this.rxCreatedDate = rxCreatedDate;
        }

        /**
         * Getter for property dosage.
         *
         * @return Value of property dosage.
         */
        public java.lang.String getDosage() {
            return dosage;
        }

        /**
         * Setter for property dosage.
         *
         * @param dosage New value of property dosage.
         */
        public void setDosage(java.lang.String dosage) {
            this.dosage = dosage;
            stagedSig = stagedSig.withStoredProvenance(stagedSig.storedProvenance().withoutPreservedDosage());
        }

        public Integer getRefillDuration() {
            return refillDuration;
        }

        public void setRefillDuration(int refillDuration) {
            this.refillDuration = refillDuration;
        }

        public Integer getRefillQuantity() {
            return refillQuantity;
        }

        public void setRefillQuantity(int refillQuantity) {
            this.refillQuantity = refillQuantity;
        }

        public String getDispenseInterval() {
            return dispenseInterval;
        }

        public void setDispenseInterval(String dispenseInterval) {
            this.dispenseInterval = dispenseInterval;
        }

    }

    public static class Favorite {

        int favoriteId;
        String providerNo;
        String favoriteName;
        String BN;
		String GCN_SEQNO;
        String customName;
        float takeMin;
        float takeMax;
        String frequencyCode;
        String duration;
        String durationUnit;
        String quantity;
        private Integer repeat;
        boolean nosubs;
        boolean prn;
        boolean customInstr;
        String special;
        String GN;
        String atcCode;
        String regionalIdentifier;
        String unit;
        String unitName;
        String method;
        String route;
        String drugForm;
        String dosage;
        Boolean dispenseInternal;

		public Favorite(int favoriteId, String providerNo, String favoriteName, String BN, String GCN_SEQNO, String customName, float takeMin, float takeMax, String frequencyCode, String duration, String durationUnit, String quantity, int repeat, int nosubs, int prn, String special, String GN, String atc, String regionalIdentifier, String unit, String unitName, String method, String route, String drugForm, boolean customInstr, String dosage) {
            this.favoriteId = favoriteId;
            this.providerNo = providerNo;
            this.favoriteName = favoriteName;
            this.BN = BN;
            this.GCN_SEQNO = GCN_SEQNO;
            this.customName = customName;
            this.takeMin = takeMin;
            this.takeMax = takeMax;
            this.frequencyCode = frequencyCode;
            this.duration = duration;
            this.durationUnit = durationUnit;
            this.quantity = quantity;
            this.repeat = repeat;
            this.nosubs = RxUtil.IntToBool(nosubs);
            this.prn = RxUtil.IntToBool(prn);
            this.special = special;
            this.GN = GN;
            this.atcCode = atc;
            this.regionalIdentifier = regionalIdentifier;
            this.unit = unit;
            this.unitName = unitName;
            this.method = method;
            this.route = route;
            this.drugForm = drugForm;
            this.customInstr = customInstr;
            this.dosage = dosage;
        }

		public Favorite(int favoriteId, String providerNo, String favoriteName, String BN, String GCN_SEQNO, String customName, float takeMin, float takeMax, String frequencyCode, String duration, String durationUnit, String quantity, int repeat, boolean nosubs, boolean prn, String special, String GN, String atc, String regionalIdentifier, String unit, String unitName, String method, String route, String drugForm, boolean customInstr, String dosage) {
            this.favoriteId = favoriteId;
            this.providerNo = providerNo;
            this.favoriteName = favoriteName;
            this.BN = BN;
            this.GCN_SEQNO = GCN_SEQNO;
            this.customName = customName;
            this.takeMin = takeMin;
            this.takeMax = takeMax;
            this.frequencyCode = frequencyCode;
            this.duration = duration;
            this.durationUnit = durationUnit;
            this.quantity = quantity;
            this.repeat = repeat;
            this.nosubs = nosubs;
            this.prn = prn;
            this.special = special;
            this.GN = GN;
            this.atcCode = atc;
            this.regionalIdentifier = regionalIdentifier;
            this.unit = unit;
            this.unitName = unitName;
            this.method = method;
            this.route = route;
            this.drugForm = drugForm;
            this.customInstr = customInstr;
            this.dosage = dosage;
        }

        public String getGN() {
            return this.GN;
        }

        public void setGN(String RHS) {
            this.GN = RHS;
        }

        public int getFavoriteId() {
            return this.favoriteId;
        }

        public String getProviderNo() {
            return this.providerNo;
        }

        public String getFavoriteName() {
            return this.favoriteName;
        }

        public void setFavoriteName(String RHS) {
            this.favoriteName = RHS;
        }

        public String getBN() {
            return this.BN;
        }

        public void setBN(String RHS) {
            this.BN = RHS;
        }

		public String getGCN_SEQNO() {
            return this.GCN_SEQNO;
        }

		public void setGCN_SEQNO(String RHS) {
            this.GCN_SEQNO = RHS;
        }

        /** The favorite editor uses the stored custom name, or an empty name field for an unnamed product. */
        public boolean usesCustomNameEditor() {
            return io.github.carlos_emr.carlos.util.StringUtils.filled(customName)
                    || !io.github.carlos_emr.carlos.util.StringUtils.filled(BN)
                    && !io.github.carlos_emr.carlos.util.StringUtils.filled(GN);
        }

        public String getCustomName() {
            return this.customName;
        }

        public void setCustomName(String RHS) {
            this.customName = RHS;
        }

        public float getTakeMin() {
            return this.takeMin;
        }

        public void setTakeMin(float RHS) {
            this.takeMin = RHS;
        }

        public String getTakeMinString() {
            return RxUtil.FloatToString(this.takeMin);
        }

        public float getTakeMax() {
            return this.takeMax;
        }

        public void setTakeMax(float RHS) {
            this.takeMax = RHS;
        }

        public String getTakeMaxString() {
            return RxUtil.FloatToString(this.takeMax);
        }

        public String getFrequencyCode() {
            return this.frequencyCode;
        }

        public void setFrequencyCode(String RHS) {
            this.frequencyCode = RHS;
        }

        public String getDuration() {
            return this.duration;
        }

        public void setDuration(String RHS) {
            this.duration = RHS;
        }

        public String getDurationUnit() {
            return this.durationUnit;
        }

        public void setDurationUnit(String RHS) {
            this.durationUnit = RHS;
        }

        public String getQuantity() {
            return this.quantity;
        }

        /** Returns the full quantity shown in the favourite editor's single supply field. */
        public String getQuantityWithUnit() {
            return PrescriptionDispensingFooter.quantityWithUnit(quantity, unitName);
        }

        public void setQuantity(String RHS) {
            this.quantity = RHS;
        }

        public int getRepeat() {
            return repeat == null ? 0 : repeat;
        }

        public Integer getRecordedRepeat() { return repeat; }

        public void setRecordedRepeat(Integer value) { repeat = value; }

        public void setRepeat(int RHS) {
            this.repeat = RHS;
        }

        /** Drops a verified generated footer before editing the separate dispensing fields. */
        public void removeGeneratedDispensingFooter() {
            special = PrescriptionDispensingFooter.removeFrom(special, quantity, unitName, repeat, null, nosubs);
        }

        public boolean getNosubs() {
            return this.nosubs;
        }

        public void setNosubs(boolean RHS) {
            this.nosubs = RHS;
        }

        public int getNosubsInt() {
            if (this.getNosubs() == true) {
                return 1;
            } else {
                return 0;
            }
        }

        public boolean getPrn() {
            return this.prn;
        }

        public void setPrn(boolean RHS) {
            this.prn = RHS;
        }

        public int getPrnInt() {
            if (this.getPrn() == true) {
                return 1;
            } else {
                return 0;
            }
        }

        public String getSpecial() {
            return this.special;
        }

        public void setSpecial(String RHS) {
            this.special = RHS;
        }

        public boolean getCustomInstr() {
            return this.customInstr;
        }

        public void setCustomInstr(boolean customInstr) {
            this.customInstr = customInstr;
        }

        public Boolean getDispenseInternal() {
            return dispenseInternal;
        }

        public void setDispenseInternal(Boolean dispenseInternal) {
            this.dispenseInternal = dispenseInternal;
        }

        private String medicationComponents;
        private boolean medicationComponentsModified;

        public String getMedicationComponents() { return medicationComponents; }

        public void setMedicationComponents(String value) {
            medicationComponents = value;
            medicationComponentsModified = true;
        }

        public boolean Save() {

            // A favorite may carry an OSCAR minimum with an unconfirmed upper bound.
            String special = getSpecial();
            if (special == null || special.length() < 4) {
                //if (getSpecial() == null || getSpecial().length() < 6) {
                logger.warn("drug special appears to be null or empty (length={})", safeLength(special));
            }
            FavoriteDao dao = SpringUtils.getBean(FavoriteDao.class);
            if (getFavoriteId() == 0) {
                var candidate = syncFavorite(new io.github.carlos_emr.carlos.commn.model.Favorite());
                candidate.markRecordedComponentsKnown();
                var favorite = dao.createOrFind(candidate);
                favoriteId = favorite.getId();
            } else {
                var favorite = dao.find(getFavoriteId());
                if (favorite == null) throw new IllegalStateException("Prescription favorite is unavailable");
                dao.merge(syncFavorite(favorite));
            }
            return true;
        }

        private io.github.carlos_emr.carlos.commn.model.Favorite syncFavorite(io.github.carlos_emr.carlos.commn.model.Favorite f) {
            String title = this.getFavoriteName() == null ? f.getName() : this.getFavoriteName();
            if (StringUtils.isBlank(title)) throw new IllegalArgumentException("Favorite name is required");
            f.setName(io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails.requireFits(title, 50));
            f.setProviderNo(this.getProviderNo());
            f.setBn(this.getBN());
            f.setGcnSeqno(StringUtils.defaultIfBlank(this.getGCN_SEQNO(), "0"));
            f.setCustomName(this.getCustomName());
            if (Float.compare(f.getTakeMin(), getTakeMin()) != 0) f.setTakeMin(getTakeMin());
            if (Float.compare(f.getTakeMax(), getTakeMax()) != 0) f.setTakeMax(getTakeMax());
            f.setFrequencyCode(this.getFrequencyCode());
            f.setDuration(this.getDuration());
            f.setDurationUnit(this.getDurationUnit());
            f.setQuantity(this.getQuantity());
            f.setRecordedRepeat(getRecordedRepeat());
            f.setNosubs(this.getNosubsInt() != 0);
            f.setPrn(this.getPrnInt() != 0);
            // A newly staged custom drug may have no instructions yet. The favorites
            // column is NOT NULL; normalize before both duplicate lookup and persistence.
            f.setSpecial(this.getSpecial() == null ? "" : this.getSpecial());
            f.setGn(this.getGN());
            f.setAtc(this.getAtcCode());
            f.setRegionalIdentifier(this.getRegionalIdentifier());
            f.setUnit(this.getUnit());
            f.setUnitName(this.getUnitName());
            f.setMethod(this.getMethod());
            f.setRoute(this.getRoute());
            f.setDrugForm(this.getDrugForm());
            if (f.isCustomInstructions() != this.getCustomInstr()) f.setCustomInstructions(this.getCustomInstr());
            f.setDosage(this.getDosage());
            if (medicationComponentsModified) f.setMedicationComponents(medicationComponents);
            f.setDispenseInternal(Boolean.TRUE.equals(this.getDispenseInternal()));
            return f;
        }

        /**
         * Getter for property atcCode.
         *
         * @return Value of property atcCode.
         */
        public java.lang.String getAtcCode() {
            return atcCode;
        }

        /**
         * Setter for property atcCode.
         *
         * @param atcCode New value of property atcCode.
         */
        public void setAtcCode(java.lang.String atcCode) {
            this.atcCode = atcCode;
        }

        /**
         * Getter for property regionalIdentifier.
         *
         * @return Value of property regionalIdentifier.
         */
        public java.lang.String getRegionalIdentifier() {
            return regionalIdentifier;
        }

        /**
         * Setter for property regionalIdentifier.
         *
         * @param regionalIdentifier New value of property regionalIdentifier.
         */
        public void setRegionalIdentifier(java.lang.String regionalIdentifier) {
            this.regionalIdentifier = regionalIdentifier;
        }

        /**
         * Getter for property unit.
         *
         * @return Value of property unit.
         */
        public java.lang.String getUnit() {
            return unit;
        }

        /**
         * Setter for property unit.
         *
         * @param unit New value of property unit.
         */
        public void setUnit(java.lang.String unit) {
            this.unit = unit;
        }

        /**
         * Getter for property unitName.
         *
         * @return Value of property unitName.
         */
        public java.lang.String getUnitName() {
            return unitName;
        }

        /**
         * Setter for property unitName.
         *
         * @param unitName New value of property unitName.
         */
        public void setUnitName(java.lang.String unitName) {
            this.unitName = unitName;
        }

        /**
         * Getter for property method.
         *
         * @return Value of property method.
         */
        public java.lang.String getMethod() {
            return method;
        }

        /**
         * Setter for property method.
         *
         * @param method New value of property method.
         */
        public void setMethod(java.lang.String method) {
            this.method = method;
        }

        /**
         * Getter for property route.
         *
         * @return Value of property route.
         */
        public java.lang.String getRoute() {
            return route;
        }

        /**
         * Setter for property route.
         *
         * @param route New value of property route.
         */
        public void setRoute(java.lang.String route) {
            this.route = route;
        }

        public java.lang.String getDrugForm() {
            return drugForm;
        }

        public void setDrugForm(java.lang.String drugForm) {
            this.drugForm = drugForm;
        }

        /**
         * Getter for property dosage.
         *
         * @return Value of property dosage.
         */
        public java.lang.String getDosage() {
            return dosage;
        }

        /**
         * Setter for property dosage.
         *
         * @param dosage New value of property dosage.
         */
        public void setDosage(java.lang.String dosage) {
            this.dosage = dosage;
        }

    }

    public static boolean addToFavorites(String providerNo, String favoriteName, Drug drug) {
        var resolution = resolveDispenseUnit(drug);
        var dispensing = resolution.state(drug);
        dispensing.requireSafeRenewal();
        if (drug.getCdsCurrentness() != null) {
            new RxPrescriptionData().toPrescription(drug, drug.getDemographicId(), resolution)
                    .requireSafeImportedRenewal();
        }
        Favorite fav = new Favorite(0, providerNo, favoriteName, drug.getBrandName(), drug.getGcnSeqNo(), drug.getCustomName(), drug.getTakeMin(), drug.getTakeMax(), drug.getFreqCode(), drug.getDuration(), drug.getDurUnit(), drug.getQuantity(), drug.getRepeat() == null ? 0 : drug.getRepeat(), drug.isNoSubs(), drug.isPrn(), drug.getSpecial(), drug.getGenericName(), drug.getAtc(), drug.getRegionalIdentifier(), drug.getUnit(), dispensing.effectiveUnit(drug), drug.getMethod(), drug.getRoute(), drug.getDrugForm(), drug.isCustomInstructions(),
                drug.getDosage());
        fav.setRecordedRepeat(drug.getRepeat());
        fav.special = PrescriptionDispensingFooter.favoriteDirections(fav.special, fav.quantity, fav.unitName,
                fav.repeat, fav.nosubs, null);
        fav.setMedicationComponents(drug.getMedicationComponents());
        fav.setDispenseInternal(drug.getDispenseInternal());
        return fav.Save();
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() + "[protected]";
    }

}
