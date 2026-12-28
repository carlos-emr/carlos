/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 */

package io.github.carlos_emr.carlos.commn.model;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Objects;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails;
import io.github.carlos_emr.carlos.prescript.util.DrugStrength;
import java.util.Calendar;
import java.util.Comparator;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.Set;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import jakarta.persistence.Transient;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.DoseText;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@Entity
@Table(name = "drugs")
public class Drug extends AbstractModel<Integer> implements Serializable {

    @jakarta.persistence.Version
    @Column(name = "row_version", nullable = false)
    @org.hibernate.annotations.ColumnDefault("0")
    private Long rowVersion;

    public Long getRowVersion() { return rowVersion; }
    public void setRowVersion(Long version) { this.rowVersion = version; }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "drugid")
    private Integer id = null;
    @Column(name = "provider_no")
    private String providerNo = null;
    @Column(name = "demographic_no")
    private Integer demographicId = null;
    @Column(name = "rx_date")
    @Temporal(TemporalType.DATE)
    private Date rxDate = new Date();
    @Column(name = "end_date")
    @Temporal(TemporalType.DATE)
    private Date endDate = null;
    @Column(name = "written_date")
    @Temporal(TemporalType.DATE)
    private Date writtenDate = null;
    @Column(name = "BN")
    private String brandName = null;
    @Column(name = "GCN_SEQNO")
	private String gcnSeqNo = "0";
    private String customName = null;
    @Column(name = "takemin")
    private Float takeMin = 0f;
    @Column(name = "takemax")
    private Float takeMax = 0f;
    @Column(name = "freqcode")
    private String freqCode = null;
    @Column(length = 1024)
    private String duration = null;
    @Column(name = "durunit")
    private String durUnit = null;
    @Column(length = 1024)
    private String quantity = null;

    @Transient
    private Boolean restQuantitySubmitted;
    @Transient
    private boolean restMinimumOmitted;
    @Transient
    private boolean restMaximumOmitted;
    @Transient
    private boolean restRepeatsOmitted;
    @Column(name = "`repeat`")
    private Integer repeat = 0;
    @Column(name = "last_refill_date")
    @Temporal(TemporalType.DATE)
    private Date lastRefillDate = null;
    @Column(name = "nosubs")
    private Boolean noSubs = Boolean.FALSE;
    private boolean prn;
    @Column(columnDefinition = "MEDIUMTEXT")
    private String special = null;
    @Column(columnDefinition = "MEDIUMTEXT")
    private String special_instruction = null;
    private boolean archived;
    @Column(name = "archived_reason")
    private String archivedReason;
    @Column(name = "archived_date")
    @Temporal(TemporalType.TIMESTAMP)
    private Date archivedDate;
    @Column(name = "archived_before_lifecycle")
    private Boolean archivedBeforeLifecycle;
    @Column(name = "archived_date_before_lifecycle")
    @Temporal(TemporalType.TIMESTAMP)
    private Date archivedDateBeforeLifecycle;
    @Column(name = "archived_reason_before_lifecycle", length = 100)
    private String archivedReasonBeforeLifecycle;
    @Column(name = "GN")
    private String genericName = null;
    @Column(name = "ATC")
    private String atc = null;
    @Column(name = "script_no")
    private Integer scriptNo = 0;
    @Column(name = "regional_identifier")
    private String regionalIdentifier = null;
    private String unit = null;
    @Column(length = 50)
    private String method = null;
    private String route = null;
    @Column(name = "drug_form")
    private String drugForm = null;
    @Column(name = "create_date")
    @Temporal(TemporalType.TIMESTAMP)
    private Date createDate = new Date();
    @Column(columnDefinition = "MEDIUMTEXT")
    private String dosage = null;

    @Column(name = "medication_components", columnDefinition = "MEDIUMTEXT")
    private String medicationComponents;

    /**
     * Returns the JSON-encoded medication component list stored for this prescription, if any.
     *
     * @return String JSON-encoded medication components, or {@code null} when not recorded
     */
    public String getMedicationComponents() { return medicationComponents; }

    /**
     * Sets the JSON-encoded medication component list for this prescription.
     *
     * @param medicationComponents String JSON-encoded medication components, or {@code null} when absent or cleared
     */
    public void setMedicationComponents(String medicationComponents) { this.medicationComponents = medicationComponents; }

    @Transient
    private boolean exactMedicationDetails;
    @Transient
    private boolean exactComponentsSupplied;
    @Transient
    private DrugStrength pendingStrengthEcho;

    /** True only for an explicitly detailed REST order converted from a submitted request. */
    public boolean hasDetailedRestOrder() { return restQuantitySubmitted != null && exactMedicationDetails; }

    /** A replacement can omit the source ingredients used by the legacy read projection. */
    public void deferRestStrengthEcho(Float amount, String strengthUnit) {
        pendingStrengthEcho = new DrugStrength(amount, strengthUnit);
    }

    /** Verify after identifying the actual source product, and before writing a new order. */
    public void validateRestStrengthEcho() {
        if (pendingStrengthEcho != null) {
            MedicationDetails.validateRecordedDrugStrength(dosage, medicationComponents, drugForm, genericName,
                    pendingStrengthEcho.amount(), pendingStrengthEcho.unit());
        }
    }

    /**
     * Applies exact opt-in REST medication fields verbatim, preserving significant spaces and explicit {@code null} values,
     * and marks this instance so subsequent unchanged-value preservation does not overwrite them with legacy projections.
     *
     * @param quantity String exact dispense quantity text, or {@code null}
     * @param dispenseUnit String exact dispense unit text, or {@code null}
     * @param dosage String exact dosage or strength text, or {@code null}
     * @param components String JSON-encoded medication components, or {@code null}
     */
    public void setExactMedicationDetails(String quantity, String dispenseUnit, String dosage, String components) {
        setExactMedicationDetails(quantity, dispenseUnit, dosage, components, components != null);
    }

    /** Records whether a REST client explicitly cleared the ingredients on a same-product edit. */
    public void setExactMedicationDetails(String quantity, String dispenseUnit, String dosage, String components,
            boolean componentsSupplied) {
        this.quantity = quantity;
        this.unitName = dispenseUnit;
        this.dosage = dosage;
        this.medicationComponents = components;
        exactMedicationDetails = true;
        exactComponentsSupplied = componentsSupplied;
    }

    /** Compares the product identity carried by the legacy medication editor, after trimming surrounding whitespace. */
    public boolean hasSameProduct(Drug other) {
        boolean sameCatalogueId = StringUtils.defaultIfBlank(gcnSeqNo, "0").equals(StringUtils.defaultIfBlank(other.gcnSeqNo, "0"));
        boolean knownProduct = sameCatalogueId && StringUtils.isNotBlank(gcnSeqNo) && !"0".equals(gcnSeqNo)
                || StringUtils.isNotBlank(regionalIdentifier) && sameStoredText(regionalIdentifier, other.regionalIdentifier);
        boolean sameForm = Objects.equals(StringUtils.trimToNull(drugForm), StringUtils.trimToNull(other.drugForm))
                || knownProduct && StringUtils.isBlank(other.drugForm);
        return (restQuantitySubmitted != null || sameCatalogueId)
                && sameStoredText(regionalIdentifier, other.regionalIdentifier)
                && sameStoredText(brandName, other.brandName) && sameStoredText(genericName, other.genericName)
                && sameStoredText(customName, other.customName) && sameForm;
    }

    /** Restores same-product detail, then reconciles the written dispensing values before saving a replacement. */
    public void prepareForReplacement(Drug original) {
        prepareForReplacement(original, original.getUnitName());
    }

    public void prepareForReplacement(Drug original, String originalDispenseUnit) {
        if (!hasSameProduct(original)) {
            validateRestStrengthEcho();
            io.github.carlos_emr.carlos.prescript.util.RxUtil.validateWrittenDispensing(this);
            return;
        }
        preserveUnchangedMedicationValues(original);
        validateRestStrengthEcho();
        special = io.github.carlos_emr.carlos.prescript.util.RxUtil.reconcileDispensingInstructions(original, this, originalDispenseUnit);
    }

    /**
     * Captures which nullable default-valued columns on this {@code Drug} currently hold SQL {@code NULL},
     * so replacement rows created through legacy prescription loaders retain those {@code NULL} markers
     * when their effective values remain at their Java defaults.
     *
     * @return int bitmask of default-valued nullable columns that are {@code null} on this row
     */
    public int nullDefaultColumnsMask() {
        int mask = 0;
        if (takeMin == null) mask |= 1;
        if (takeMax == null) mask |= 2;
        if (repeat == null) mask |= 4;
        if (customInstructions == null) mask |= 8;
        if (shortTerm == null) mask |= 16;
        if (customNote == null) mask |= 32;
        if (hideFromCpp == null) mask |= 64;
        if (startDateUnknown == null) mask |= 128;
        if (dispenseInternal == null) mask |= 256;
        return mask;
    }

    /**
     * Restores SQL {@code NULL} on any column flagged in {@code nullMask} whose current value on this
     * {@code Drug} is still its Java default ({@code 0}, {@code 0f}, or {@code false}).
     *
     * @param nullMask int bitmask returned by {@link #nullDefaultColumnsMask()}
     */
    public void restoreNullDefaultColumns(int nullMask) {
        if ((nullMask & 1) != 0 && getTakeMin() == 0f) takeMin = null;
        if ((nullMask & 2) != 0 && getTakeMax() == 0f) takeMax = null;
        if ((nullMask & 4) != 0 && Integer.valueOf(0).equals(repeat)) repeat = null;
        if ((nullMask & 8) != 0 && !isCustomInstructions()) customInstructions = null;
        if ((nullMask & 16) != 0 && !getShortTerm()) shortTerm = null;
        if ((nullMask & 32) != 0 && !isCustomNote()) customNote = null;
        if ((nullMask & 64) != 0 && !getHideFromCpp()) hideFromCpp = null;
        if ((nullMask & 128) != 0 && !getStartDateUnknown()) startDateUnknown = null;
        if ((nullMask & 256) != 0 && !Boolean.TRUE.equals(dispenseInternal)) dispenseInternal = null;
    }

    @Column(name = "custom_instructions")
    private Boolean customInstructions = false;
    private String unitName = null;
    @Column(name = "long_term")
    private Boolean longTerm = null;
    @Column(name = "short_term")
    private Boolean shortTerm = false;
    @Column(name = "past_med")
    private Boolean pastMed = null;
    @Column(name = "patient_compliance")
    private Boolean patientCompliance = null;
    @Column(name = "outside_provider_name")
    private String outsideProviderName = null;
    @Column(name = "outside_provider_ohip")
    private String outsideProviderOhip = null;
    @Column(name = "hide_from_drug_profile")
    @org.hibernate.annotations.OptimisticLock(excluded = true)
    private Boolean hideFromDrugProfile;
    @Column(name = "custom_note")
    private Boolean customNote = false;
    @Column(name = "non_authoritative")
    private Boolean nonAuthoritative = false;
    @Column(name = "pickup_datetime")
    @Temporal(jakarta.persistence.TemporalType.TIMESTAMP)
    private Date pickupDateTime;
    private String eTreatmentType = null;
    private String rxStatus = null;

    /** Imported currentness is independent from archive state and prescription lifecycle. */
    @Column(name = "cds_currentness", length = 16)
    private String cdsCurrentness;

    /** Exact imported dose text, including fractions/ranges that cannot be represented by float. */
    @Column(name = "cds_dose_text", length = 120)
    private String cdsDoseText;

    /** NULL identifies untouched native records; imported incomplete projections require clinical reconciliation. */
    @Column(name = "cds_projection_incomplete")
    private Boolean cdsProjectionIncomplete;
    @Column(name = "hide_cpp")
    @org.hibernate.annotations.OptimisticLock(excluded = true)
    private Boolean hideFromCpp = false;
    @Column(name = "refill_duration")
    private Integer refillDuration;
    @Column(name = "refill_quantity")
    private Integer refillQuantity;
    @Column(name = "dispense_interval")
    private String dispenseInterval;
    @Column(name = "position")
    @org.hibernate.annotations.OptimisticLock(excluded = true)
    private Integer position;
    @Column(name = "start_date_unknown")
    private Boolean startDateUnknown = false;
    @Column(columnDefinition = "MEDIUMTEXT")
    private String comment;

    @Temporal(TemporalType.TIMESTAMP)
    @org.hibernate.annotations.OptimisticLock(excluded = true)
    private Date lastUpdateDate;

    private Boolean dispenseInternal = false;

    private String protocol = null;
    private String priorRxProtocol = null;

    @Column(name = "pharmacyId")
    private Integer pharmacyId;

    public static final String DELETED = "deleted";
    public static final String DOSE_CHANGE = "doseChange";
    public static final String NOT_SELECTED = "notSelected";
    public static final String UNKNOWN = "unknown";
    public static final String ADVERSE_REACTION = "adverseReaction";
    public static final String ALLERGY = "allergy";
    public static final String INEFFECTIVE_TREATMENT = "ineffectiveTreatment";
    public static final String PRESCRIBING_ERROR = "prescribingError";
    public static final String NO_LONGER_NECESSARY = "noLongerNecessary";
    public static final String SIMPLIFYING_TREATMENT = "simplifyingTreatment";
    public static final String PATIENT_REQUEST = "patientRequest";
    public static final String REPRESCRIBED = "represcribed";
    public static final String NEW_SCIENTIFIC_EVIDENCE = "newScientificEvidence";
    public static final String INCREASED_RISK_BENEFIT_RATIO = "increasedRiskBenefitRatio";
    public static final String DISCONTINUED_BY_ANOTHER_PHYSICIAN = "discontinuedByAnotherPhysician";
    public static final String COST = "cost";
    public static final String DRUG_INTERACTION = "drugInteraction";
	public static final String ARCHIVED_REASON_LT_ENABLED = "Updated Long-term status: ON";
	public static final String ARCHIVED_REASON_LT_DISABLED = "Updated Long-term status: OFF";
    public static final String OTHER = "other";

    public Drug() {
    }

    public Drug(RxPrescriptionData.Prescription drug) {
        id = drug.getDrugId();
        this.providerNo = drug.getProviderNo();
        this.demographicId = drug.getDemographicNo();
        this.rxDate = drug.getRxDate();
        this.endDate = drug.getEndDate();
        this.writtenDate = drug.getWrittenDate();
        this.brandName = drug.getBrandName();
        this.gcnSeqNo = drug.getGCN_SEQNO();
        this.customName = drug.getCustomName();
        this.takeMin = drug.getTakeMin();
        this.takeMax = drug.getTakeMax();
        this.freqCode = drug.getFrequencyCode();
        this.duration = drug.getDuration();
        this.durUnit = drug.getDurationUnit();
        this.quantity = drug.getQuantity();
        this.medicationComponents = drug.getMedicationComponents();
        this.repeat = drug.getRepeat();
        this.lastRefillDate = drug.getLastRefillDate();
        this.noSubs = drug.getCdsCurrentness() == null
                ? Boolean.valueOf(drug.getNosubs()) : drug.getCdsSubstitutionNotAllowed();
        this.prn = drug.getPrn();
        this.special = drug.getSpecial();
        this.special_instruction = drug.getSpecialInstruction();
        this.cdsCurrentness = drug.getCdsCurrentness();
        this.cdsDoseText = drug.getCdsDoseText();
        this.cdsProjectionIncomplete = drug.getCdsProjectionIncomplete();
        this.archived = drug.isArchived();
        this.archivedReason = drug.getLastArchReason();
        this.archivedDate = drug.getArchivedDate();
        this.genericName = drug.getGenericName();
        this.atc = drug.getAtcCode();
        if (drug.getScript_no() == null || drug.getScript_no().trim().length() == 0) this.scriptNo = null;
        else this.scriptNo = Integer.parseInt(drug.getScript_no());
        this.regionalIdentifier = drug.getRegionalIdentifier();
        this.unit = drug.getUnit();
        this.method = drug.getMethod();
        this.route = drug.getRoute();
        this.drugForm = drug.getDrugForm();
        this.createDate = drug.getRxCreatedDate();
        this.dosage = drug.getDosage();
        this.customInstructions = drug.getCustomInstr();
        this.unitName = drug.getUnitName();
        this.longTerm = drug.getLongTerm();
        this.shortTerm = drug.getShortTerm();
        this.pastMed = drug.getPastMed();
        this.patientCompliance = drug.getPatientCompliance();
        this.outsideProviderName = drug.getOutsideProviderName();
        this.outsideProviderOhip = drug.getOutsideProviderOhip();
        this.hideFromDrugProfile = false;
        this.customNote = drug.isCustomNote();
        if (drug.getCdsCurrentness() != null) {
            this.nonAuthoritative = drug.getCdsNonAuthoritative();
            this.comment = drug.getComment();
        }
        this.eTreatmentType = drug.getETreatmentType();
        this.rxStatus = drug.getRxStatus();
        this.refillDuration = drug.getRefillDuration();
        this.refillQuantity = drug.getRefillQuantity();
        this.dispenseInterval = drug.getDispenseInterval();
        this.dispenseInternal = drug.getDispenseInternal();
        this.protocol = drug.getProtocol();
        this.pharmacyId = drug.getPharmacyId();
    }

    @PreUpdate
    @PrePersist
    protected void autoSetUpdateTime() {
        lastUpdateDate = new Date();
    }

    public void setId(Integer i) {
        this.id = i;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public boolean isCustom() {
		return this.customName != null && !"null".equalsIgnoreCase(this.customName);
    }

    public String getDrugName() {
        String ret;
        if (this.isCustom()) {

            if (this.customName != null) {
                ret = this.customName + " ";
            } else {
                ret = "Unknown ";
            }
        } else {
            ret = this.getBrandName() + " ";
        }
        return ret;
    }

    public Boolean isHideFromDrugProfile() {
        return Boolean.TRUE.equals(hideFromDrugProfile);
    }

    public void setHideFromDrugProfile(Boolean c) {
        this.hideFromDrugProfile = c;
    }

    /**
     * @param stored String original course duration
     * @return Integer duration representable in the legacy REST field, or null
     */
    public static Integer legacyDuration(String stored) {
        if (stored == null) return null;
        try {
            return Integer.valueOf(stored);
        } catch (NumberFormatException textDuration) {
            return null;
        }
    }

    /**
     * A stored quantity as the whole number the REST transfer objects carry.
     *
     * <p>{@code drugs.quantity} and {@code favorites.quantity} are text: a quantity of 2.5 (mL) is
     * stored as "2.5", and an imported one may read "100 mL". The transfer objects type the
     * quantity as an {@code Integer}, which cannot carry either, and rounding would report a
     * different amount.
     *
     * @param stored the stored quantity text, which may be {@code null}
     * @return the quantity when the text is a whole number ("30", "30.0"), otherwise {@code null}
     */
    public static Integer wholeQuantity(String stored) {
        if (stored == null) {
            return null;
        }
        try {
            return new BigDecimal(stored.trim()).intValueExact();
        } catch (NumberFormatException | ArithmeticException _) {
            return null;
        }
    }

    public String getDosageDisplay() {
        if (cdsDoseText != null) return cdsDoseText;
        // The Rx record already shows the written directions. Missing bounds are not a zero dose.
        return getTakeMin() > 0 && getTakeMax() > 0 ? DoseText.range(getTakeMin(), getTakeMax()) : "";
    }

    public boolean isDeleted() {
        if (isArchived() && DELETED.equals(getArchivedReason())) {
            return true;
        }
        return false;
    }

    public boolean isDiscontinued() {
        String ar = getArchivedReason();
        if (isArchived()
                && (UNKNOWN.equals(ar) || NOT_SELECTED.equals(ar) || DOSE_CHANGE.equals(ar) || ADVERSE_REACTION.equals(ar) || ALLERGY.equals(ar) || INEFFECTIVE_TREATMENT.equals(ar) || PRESCRIBING_ERROR.equals(ar) || NO_LONGER_NECESSARY.equals(ar) || SIMPLIFYING_TREATMENT.equals(ar) || PATIENT_REQUEST.equals(ar) || NEW_SCIENTIFIC_EVIDENCE.equals(ar) || INCREASED_RISK_BENEFIT_RATIO.equals(ar) || DISCONTINUED_BY_ANOTHER_PHYSICIAN.equals(ar) || COST.equals(ar) || DRUG_INTERACTION.equals(ar) || REPRESCRIBED.equals(ar) || "cds:Aborted".equals(ar) || OTHER.equals(ar))) {
            return true;
        }
        return false;
    }

    public Boolean isNonAuthoritative() {
        if (nonAuthoritative == null) return false;
        return nonAuthoritative;
    }

    /** Nullable source value; absence is not electronic dispensing authority. */
    public Boolean getNonAuthoritative() { return nonAuthoritative; }

    public String getCdsCurrentness() { return cdsCurrentness; }

    public void setCdsCurrentness(String currentness) {
        if (currentness != null && !java.util.Set.of("CURRENT", "HISTORICAL", "SUSPENDED", "NEW", "UNKNOWN").contains(currentness)) {
            throw new IllegalArgumentException("Invalid CDS medication currentness");
        }
        this.cdsCurrentness = currentness;
    }

    public String getCdsDoseText() { return cdsDoseText; }

    public Boolean getCdsProjectionIncomplete() { return cdsProjectionIncomplete; }

    public void setCdsProjectionIncomplete(Boolean value) { this.cdsProjectionIncomplete = value; }

    public void setCdsDoseText(String value) {
        if (value != null && value.codePointCount(0, value.length()) > 120) throw new IllegalArgumentException("Imported dose exceeds target capacity");
        this.cdsDoseText = value;
    }

    public void setNonAuthoritative(Boolean nonAuthoritative) {
        this.nonAuthoritative = nonAuthoritative;
    }

    public Integer getRefillDuration() {
        return refillDuration;
    }

    public void setRefillDuration(int refillDuration) {
        this.refillDuration = refillDuration;
    }

    /** Retains an absent imported refill duration independently of refill quantity. */
    public void setImportedRefillDuration(Integer refillDuration) {
        this.refillDuration = refillDuration;
    }

    public Integer getRefillQuantity() {
        return refillQuantity;
    }

    public void setRefillQuantity(int refillQuantity) {
        this.refillQuantity = refillQuantity;
    }

    /** Retains an absent imported refill quantity independently of refill duration. */
    public void setImportedRefillQuantity(Integer refillQuantity) {
        this.refillQuantity = refillQuantity;
    }

    public String getDispenseInterval() {
        return dispenseInterval;
    }

    public void setDispenseInterval(String dispenseInterval) {
        this.dispenseInterval = dispenseInterval;
    }

    public Date getPickUpDateTime() {
        return pickupDateTime;
    }

    public void setPickUpDateTime(Date pickupDateTime) {
        this.pickupDateTime = pickupDateTime;
    }

    public void setETreatmentType(String eTreatmentType) {
        this.eTreatmentType = StringUtils.trimToNull(eTreatmentType);
    }

    public String getETreatmentType() {
        return eTreatmentType;
    }

    public void setRxStatus(String status) {
        this.rxStatus = StringUtils.trimToNull(status);
    }

    public String getRxStatus() {
        return rxStatus;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = StringUtils.trimToNull(providerNo);
    }

    /** Empty means the imported original prescriber is not a resolved local provider, never the importer. */
    public void setImportedPrescriberNo(String providerNo) {
        if (providerNo != null && !providerNo.isEmpty() && (providerNo.isBlank()
                || providerNo.codePointCount(0, providerNo.length()) > 6
                || providerNo.chars().anyMatch(c -> c < 32 || c == 127))) {
            throw new IllegalArgumentException("Invalid imported prescriber reference");
        }
        this.providerNo = providerNo == null ? "" : providerNo;
    }

    public Integer getDemographicId() {
        return demographicId;
    }

    public void setDemographicId(Integer demographicId) {
        this.demographicId = demographicId;
    }

    public boolean getHideFromCpp() {
        return Boolean.TRUE.equals(hideFromCpp);
    }

    public void setHideFromCpp(boolean hideFromCpp) {
        this.hideFromCpp = hideFromCpp;
    }

    public Date getRxDate() {
        return rxDate;
    }

    public void setRxDate(Date rxDate) {
        this.rxDate = rxDate;
    }

    public Date getEndDate() {
        if (this.isDiscontinued()) return archivedDate;
        else return endDate;
    }

    /** The original scheduled end before a later archival event overrides getEndDate(). */
    public Date scheduledEndDate() {
        return endDate;
    }

    public void setEndDate(Date endDate) {
        this.endDate = endDate;
    }

    public String getBrandName() {
        return brandName;
    }

    public void setBrandName(String brandName) {
        this.brandName = StringUtils.trimToNull(brandName);
    }

	public String getGcnSeqNo() {
        return gcnSeqNo;
    }

	public void setGcnSeqNo(String gcnSeqNo) {
        this.gcnSeqNo = gcnSeqNo;
    }

    public String getCustomName() {
        return customName;
    }

    public void setCustomName(String customName) {
        this.customName = StringUtils.trimToNull(customName);
    }

    /**
     * Retain source values that the legacy REST medication cannot return on an unrelated edit.
     * Assign the stored fields directly because the public setters trim newly submitted text.
     *
     * @param source Drug holding the original prescription before replacement
     */
    public void preserveUnchangedMedicationValues(Drug source) {
        if (!hasSameProduct(source)) return;
        gcnSeqNo = source.gcnSeqNo;
        regionalIdentifier = source.regionalIdentifier;
        brandName = source.brandName;
        genericName = source.genericName;
        customName = source.customName;
        if (sameStoredText(drugForm, source.drugForm) || StringUtils.isAllBlank(drugForm, source.drugForm)) drugForm = source.drugForm;
        if (sameStoredText(special_instruction, source.special_instruction)) special_instruction = source.special_instruction;
        if (sameStoredText(route, source.route)) route = source.route;
        if (sameStoredText(freqCode, source.freqCode)) freqCode = source.freqCode;
        if (sameStoredText(method, source.method)) method = source.method;

        if (hasDetailedRestOrder()) {
            if (dispenseInterval == null) dispenseInterval = source.dispenseInterval;
            if (refillQuantity == null) refillQuantity = source.refillQuantity;
            if (refillDuration == null) refillDuration = source.refillDuration;
        }
        if (exactMedicationDetails) {
            if (sameStoredText(special, source.special)) special = source.special;
        } else {
            preserveDispensingValues(source);
        }
        preserveStrength(source);
        if (restQuantitySubmitted != null && source.duration != null) {
            // The legacy API sends an integer. Preserve textual courses and the spelling of an echoed whole number.
            Integer published = legacyDuration(source.duration);
            if (Objects.equals(duration, Objects.toString(published, null))) duration = source.duration;
        }
        if (restMinimumOmitted) takeMin = source.takeMin;
        if (restMaximumOmitted) takeMax = source.takeMax;
        if (restRepeatsOmitted) repeat = source.repeat;
        // The default native DTO reads an unknown dose bound as zero. Only detailed clients can distinguish that echo.
        int nulls = source.nullDefaultColumnsMask();
        if (restQuantitySubmitted != null) nulls &= exactMedicationDetails ? ~7 : ~4;
        restoreNullDefaultColumns(nulls);
    }

    private void preserveDispensingValues(Drug source) {
        Integer publishedQuantity = wholeQuantity(source.quantity);
        if (source.quantity == null && quantity == null && unitName == null) {
            unitName = source.unitName;
        } else if (source.quantity != null && (unitName == null || sameStoredText(unitName, source.unitName))
                && (Boolean.FALSE.equals(restQuantitySubmitted) || publishedQuantity == null && quantity == null
                    || quantity != null && Objects.equals(Objects.toString(publishedQuantity, null), quantity))) {
            quantity = source.quantity;
            unitName = source.unitName;
        } else if (Boolean.TRUE.equals(restQuantitySubmitted) && quantity != null && unitName == null) {
            // The REST client can replace the amount but has no field for the dispense unit.
            unitName = StringUtils.getIfBlank(source.unitName,
                    () -> publishedQuantity == null ? embeddedDispenseUnit(source.quantity) : null);
        }
        if (sameStoredText(special, source.special)) {
            special = source.special;
        }
    }

    private void preserveStrength(Drug source) {
        boolean hasDoseUnit = RxUtil.recordedDoseUnit(source.unit, source.drugForm, source.dosage, source.cdsDoseText) != null;
        if (exactMedicationDetails) {
            // An omitted ingredient list leaves the stored text intact on an unrelated edit.
            // Explicit clears and a changed product or dosage must not restore the former list.
            if (!exactComponentsSupplied && medicationComponents == null && Objects.equals(dosage, source.dosage)) {
                medicationComponents = source.medicationComponents;
            }
            if (Objects.equals(dosage, source.dosage) || hasDoseUnit) {
                unit = source.unit;
            } else if (unit == null) {
                unit = MedicationDetails.legacyStrength(dosage, medicationComponents, drugForm, genericName).storageUnit();
            }
            return;
        }
        String projection = MedicationDetails.legacyStrength(source.dosage, source.medicationComponents,
                source.drugForm, source.genericName).dosageText();
        if (dosage == null || dosage.equals(projection)) {
            dosage = source.dosage;
            if (source.dosage != null || unit == null) unit = source.unit;
            medicationComponents = source.medicationComponents;
        } else if (source.dosage != null && hasDoseUnit) {
            unit = source.unit;
        }
    }

    private static final int MAX_UNIT_NAME_LENGTH = 50;

    private static final Set<String> QUANTITY_CONNECTIVES = Set.of(
            "and", "to", "or", "thru", "through", "plus", "minus", "by", "x", "et", "ou", "a", "\u00E0");

    private static String embeddedDispenseUnit(String storedQuantity) {
        String text = StringUtils.stripToEmpty(storedQuantity);
        int amountStart = text.startsWith("+") || text.startsWith("-") ? 1 : 0;
        int amountEnd = DoseText.numberEnd(text, amountStart);
        String suffix = text.substring(RxUtil.skipDispenseSpace(text, amountEnd));
        if (suffix.isEmpty()) return null;
        if (amountEnd > amountStart && isEmbeddedDispenseUnit(suffix) && RxUtil.isDispenseUnit(suffix)) return suffix;
        throw new IllegalArgumentException("The stored dispense unit could not be determined");
    }

    /**
     * Reports whether the text following a leading decimal quantity names a dispense unit rather than
     * a fraction, range, compound phrase or multiplier (such as {@code "/2 bottle"}, {@code "and 1/2 tablets"},
     * {@code "1 tab to 2 tabs"}, or {@code "x 100 mL"}), and fits the {@code drugs.unitName} column width.
     *
     * @param suffix String text immediately following the leading decimal amount, already stripped of leading blanks
     * @return boolean {@code true} when {@code suffix} is a bounded dispense unit name (optionally with a parenthesized container size)
     */
    // FindSecBugs IMPROPER_UNICODE: NFC classifies unit syntax only. The original unit spelling is stored.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "NFC classifies unit syntax only. The original unit spelling is stored.")
    public static boolean isEmbeddedDispenseUnit(String suffix) {
        if (suffix == null || suffix.isEmpty() || suffix.length() > MAX_UNIT_NAME_LENGTH) {
            return false;
        }
        String unit = RxUtil.normalizeDispenseSpacing(java.text.Normalizer.normalize(suffix, java.text.Normalizer.Form.NFC));
        int index = 0;
        int words = 0;
        while (index < unit.length()) {
            int codePoint = unit.codePointAt(index);
            if (Character.isWhitespace(codePoint)) {
                index += Character.charCount(codePoint);
                continue;
            }
            if (codePoint == '(') {
                return words > 0 && isParenthesizedContainerSize(unit.substring(index).stripTrailing());
            }
            int wordEnd = lettersEnd(unit, index);
            if (wordEnd == index) {
                return false;
            }
            String word = unit.substring(index, wordEnd).toLowerCase(Locale.ROOT);
            if (QUANTITY_CONNECTIVES.contains(word)) {
                return false;
            }
            words++;
            index = wordEnd;
        }
        return words > 0;
    }

    private static boolean isParenthesizedContainerSize(String rest) {
        if (!rest.endsWith(")")) {
            return false;
        }
        String container = rest.substring(1, rest.length() - 1).strip();
        int numEnd = DoseText.numberEnd(container, 0);
        if (numEnd == 0) {
            return false;
        }
        String containerUnit = container.substring(numEnd).strip();
        return !containerUnit.isEmpty() && lettersEnd(containerUnit, 0) == containerUnit.length();
    }

    private static int lettersEnd(String text, int start) {
        int index = start;
        while (index < text.length()) {
            int codePoint = text.codePointAt(index);
            if (!Character.isLetter(codePoint)) break;
            index += Character.charCount(codePoint);
        }
        return index;
    }

    /**
     * Records which fields the legacy REST client supplied so a same-product edit can retain omitted values.
     *
     * @param quantitySubmitted boolean indicating that the integer quantity member was present
     * @param minimumSubmitted boolean indicating that the minimum dose member was present
     * @param maximumSubmitted boolean indicating that the maximum dose member was present
     */
    public void recordRestFieldPresence(boolean quantitySubmitted, boolean minimumSubmitted, boolean maximumSubmitted) {
        recordRestFieldPresence(quantitySubmitted, minimumSubmitted, maximumSubmitted, true);
    }

    /** Records omission separately for each prescription field accepted by REST. */
    public void recordRestFieldPresence(boolean quantitySubmitted, boolean minimumSubmitted, boolean maximumSubmitted,
            boolean repeatsSubmitted) {
        restRepeatsOmitted = !repeatsSubmitted;
        restQuantitySubmitted = quantitySubmitted;
        restMinimumOmitted = !minimumSubmitted;
        restMaximumOmitted = !maximumSubmitted;
        if (restMinimumOmitted) takeMin = null;
        if (restMaximumOmitted) takeMax = null;
    }

    /**
     * Validates the final bounds of a REST medication after any omitted values have been restored.
     * Native medication objects bypass this REST check. A zero maximum records an unspecified upper
     * bound. Negative or nonfinite bounds are refused unless carried forward unchanged on the same product.
     * An edit may carry forward both original bounds verbatim on the same product, including a
     * historical range that a new prescription could not use.
     *
     * @param source Drug holding the prescription being replaced, or null for a new medication
     * @throws InvalidDoseRangeException if new or changed bounds are negative, nonfinite or the minimum exceeds a positive maximum
     */
    public void requireValidRestDoseRange(Drug source) {
        if (restQuantitySubmitted == null) return;
        float minimum = getTakeMin();
        float maximum = getTakeMax();
        if (Float.isFinite(minimum) && Float.isFinite(maximum)
                && minimum >= 0f && maximum >= 0f && (maximum == 0f || minimum <= maximum)) return;
        if (source != null && hasSameProduct(source)) {
            boolean sameMinimum = Objects.equals(takeMin, source.takeMin);
            boolean sameMaximum = Objects.equals(takeMax, source.takeMax);
            if (sameMinimum && sameMaximum) return;
            // A recorded legacy sentinel remains unspecified when only the other bound changes.
            if ((sameMinimum && minimum == -1f && RxUtil.isOnlyRecordedDoseBound(maximum, minimum))
                    || (sameMaximum && maximum == -1f && RxUtil.isOnlyRecordedDoseBound(minimum, maximum))) return;
        }
        throw new InvalidDoseRangeException();
    }

    /**
     * Checks dose bounds before issue or renewal. Recorded bounds must be finite, nonnegative and ordered.
     * A single positive bound can have a legacy zero or -1 counterpart. Two zeros allow text-only directions.
     */
    public static void requireOrderableDose(float minimum, float maximum) {
        if (RxUtil.isOnlyRecordedDoseBound(minimum, maximum) || RxUtil.isOnlyRecordedDoseBound(maximum, minimum)) return;
        if (!Float.isFinite(minimum) || !Float.isFinite(maximum) || minimum < 0 || minimum > maximum) {
            throw new InvalidDoseRangeException();
        }
    }

    /**
     * Indicates that the submitted REST dose range cannot be saved. The REST exception mapper returns a
     * field-specific validation error without exposing the prescribed amounts.
     *
     * @since 2026-11-26
     */
    public static final class InvalidDoseRangeException extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
    }

    private static boolean sameStoredText(String submitted, String stored) {
        return Objects.equals(submitted, stored) || Objects.equals(submitted, StringUtils.trimToNull(stored));
    }

    public float getTakeMin() {
        return takeMin == null ? 0f : takeMin;
    }

    /** Returns the stored minimum, including an unrecorded bound. */
    public Float recordedTakeMin() {
        return takeMin;
    }

    public void setTakeMin(float takeMin) {
        this.takeMin = takeMin;
    }

    public float getTakeMax() {
        return takeMax == null ? 0f : takeMax;
    }

    /** Returns the stored maximum, including an unrecorded bound. */
    public Float recordedTakeMax() {
        return takeMax;
    }

    public void setTakeMax(float takeMax) {
        this.takeMax = takeMax;
    }

    public String getFreqCode() {
        return freqCode;
    }

    public void setFreqCode(String freqCode) {
        this.freqCode = StringUtils.trimToNull(freqCode);
    }

    public String getDuration() {
        return duration;
    }

    public void setDuration(String duration) {
        this.duration = StringUtils.trimToNull(duration);
    }

    public String getDurUnit() {
        return durUnit;
    }

    public void setDurUnit(String durUnit) {
        this.durUnit = StringUtils.trimToNull(durUnit);
    }

    public String getQuantity() {
        return quantity;
    }

    public void setQuantity(String quantity) {
        this.quantity = StringUtils.trimToNull(quantity);
    }

    public Integer getRepeat() {
        return repeat;
    }

    public void setRepeat(Integer repeat) {
        this.repeat = repeat;
    }

    public Date getLastRefillDate() {
        return lastRefillDate;
    }

    public void setLastRefillDate(Date lastRefillDate) {
        this.lastRefillDate = lastRefillDate;
    }

    public boolean isNoSubs() {
        return Boolean.TRUE.equals(noSubs);
    }

    /** Nullable native value for source-unknown substitution; boolean display helpers are not evidence. */
    public Boolean getNoSubs() { return noSubs; }

    public void setNoSubs(Boolean noSubs) { this.noSubs = noSubs; }

    public void setNoSubs(boolean noSubs) {
        this.noSubs = noSubs;
    }

    public boolean isPrn() {
        return prn;
    }

    public void setPrn(boolean prn) {
        this.prn = prn;
    }

    public String getSpecial() {
        return special;
    }

    public void setSpecial(String special) {
        this.special = StringUtils.trimToNull(special);
    }

    /** Restores the separate, verified archive texts exactly, including leading spaces and SQL NULLs. */
    public void setImportedArchiveRegimen(String quantity, String dispenseUnit, String written, String pharmacy) {
        this.quantity = quantity;
        if (dispenseUnit != null) this.unitName = dispenseUnit;
        this.special = written;
        this.special_instruction = pharmacy;
    }

    public String getSpecialInstruction() {
        return special_instruction;
    }

    public void setSpecialInstruction(String si) {
        special_instruction = StringUtils.trimToNull(si);
    }

    public boolean isArchived() {
        return archived;
    }

    public void setArchived(boolean archived) {
        this.archived = archived;
    }

    /**
     * Archives this medication with the given reason and date, capturing the pre-lifecycle archive state once
     * before the first observed lifecycle change.
     *
     * <p>Blank reasons are normalized to {@code null}. The {@code archivedBeforeLifecycle},
     * {@code archivedDateBeforeLifecycle}, and {@code archivedReasonBeforeLifecycle} snapshot fields are written
     * only if no prior lifecycle snapshot has been recorded and the call actually changes the archive status,
     * reason, or date.</p>
     *
     * @param reason String archival reason text (blank values are normalized to {@code null})
     * @param date Date archival timestamp, or {@code null}
     */
    public void archive(String reason, Date date) {
        String normalizedReason = StringUtils.trimToNull(reason);
        if (!archived || !java.util.Objects.equals(archivedReason, normalizedReason)
                || !java.util.Objects.equals(archivedDate, date)) {
            rememberArchiveState();
        }
        archived = true;
        archivedReason = normalizedReason;
        archivedDate = date;
    }

    /**
     * Marks this medication as archived without modifying any recorded archive date or reason, capturing
     * the pre-lifecycle archive state if this is the first observed transition from active to archived.
     */
    public void archive() {
        if (!archived) {
            rememberArchiveState();
            archived = true;
        }
    }

    private void rememberArchiveState() {
        if (archivedBeforeLifecycle == null) {
            archivedBeforeLifecycle = archived;
            archivedDateBeforeLifecycle = archivedDate == null ? null : new Date(archivedDate.getTime());
            archivedReasonBeforeLifecycle = archivedReason;
        }
    }

    public String getGenericName() {
        return genericName;
    }

    public void setGenericName(String genericName) {
        this.genericName = StringUtils.trimToNull(genericName);
    }

    public String getAtc() {
        return atc;
    }

    public void setAtc(String atc) {
        this.atc = StringUtils.trimToNull(atc);
    }

    public Integer getScriptNo() {
        return scriptNo;
    }

    public void setScriptNo(Integer scriptNo) {
        this.scriptNo = scriptNo;
    }

    public String getRegionalIdentifier() {
        return regionalIdentifier;
    }

    public void setRegionalIdentifier(String regionalIdentifier) {
        this.regionalIdentifier = StringUtils.trimToNull(regionalIdentifier);
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = StringUtils.trimToNull(unit);
    }

    public String getMethod() {
        return method;
    }

    public void setMethod(String method) {
        this.method = StringUtils.trimToNull(method);
    }

    public String getRoute() {
        return route;
    }

    public void setRoute(String route) {
        this.route = StringUtils.trimToNull(route);
    }

    public String getDrugForm() {
        return drugForm;
    }

    public void setDrugForm(String drugForm) {
        this.drugForm = StringUtils.trimToNull(drugForm);
    }

    public Date getCreateDate() {
        return createDate;
    }

    public void setCreateDate(Date createDate) {
        this.createDate = createDate;
    }

    public String getDosage() {
        return dosage;
    }

    public void setDosage(String dosage) {
        this.dosage = StringUtils.trimToNull(dosage);
    }

    public boolean isCustomInstructions() {
        return Boolean.TRUE.equals(customInstructions);
    }

    public void setCustomInstructions(boolean customInstructions) {
        this.customInstructions = customInstructions;
    }

    public String getUnitName() {
        return unitName;
    }

    public void setUnitName(String unitName) {
        this.unitName = StringUtils.trimToNull(unitName);
    }

    public Boolean getLongTerm() {
        return longTerm;
    }

    @Transient
    public boolean isLongTerm() {
        boolean trueFalse = Boolean.FALSE;
        if (longTerm != null) {
            trueFalse = longTerm;
        }
        return trueFalse;
    }

    public void setLongTerm(Boolean longTerm) {
        this.longTerm = longTerm;
    }

    public Boolean getShortTerm() {
        return Boolean.TRUE.equals(shortTerm);
    }

    public void setShortTerm(Boolean shortTerm) {
        this.shortTerm = shortTerm;
    }

    public Boolean isCustomNote() {
        return Boolean.TRUE.equals(customNote);
    }

    public void setCustomNote(Boolean c) {
        this.customNote = c;
    }

    public Boolean getPastMed() {
        return pastMed;
    }

    public void setPastMed(Boolean pastMed) {
        this.pastMed = pastMed;
    }

    @Transient
    public boolean isPastMed() {
        boolean trueFalse = Boolean.FALSE;
        if (this.pastMed != null) {
            trueFalse = this.pastMed;
        }
        return trueFalse;
    }

    public Boolean getPatientCompliance() {
        return patientCompliance;
    }

    public void setPatientCompliance(Boolean patientCompliance) {
        this.patientCompliance = patientCompliance;
    }

    public Integer getId() {
        return id;
    }

    public Date getWrittenDate() {
        return writtenDate;
    }

    public void setWrittenDate(Date writtenDate) {
        this.writtenDate = writtenDate;
    }

    public boolean isExternal() {// test if prescription is external
        if (outsideProviderName == null || outsideProviderName.trim().length() == 0 || outsideProviderOhip == null || outsideProviderOhip.trim().length() == 0)
            return false;
        else return true;
    }

    public String getOutsideProviderName() {
        return outsideProviderName;
    }

    public void setOutsideProviderName(String outsideProviderName) {
        this.outsideProviderName = StringUtils.trimToNull(outsideProviderName);
    }

    public String getOutsideProviderOhip() {
        return outsideProviderOhip;
    }

    public void setOutsideProviderOhip(String outsideProviderOhip) {
        this.outsideProviderOhip = StringUtils.trimToNull(outsideProviderOhip);
    }

    public boolean isCurrent() {
        if (cdsCurrentness != null) return !archived && "CURRENT".equals(cdsCurrentness);
        boolean b = false;

        try {
            GregorianCalendar cal = new GregorianCalendar(Locale.CANADA);
            cal.add(GregorianCalendar.DATE, -1);

            if (this.getEndDate().after(cal.getTime())) {
                b = true;
            }
        } catch (Exception e) {
            b = false;
        }

        return b;
    }

    public boolean isExpired() {
        if (endDate == null) return (false);

        Calendar cal = Calendar.getInstance();
        cal.setTime(endDate);
        cal.set(Calendar.HOUR_OF_DAY, 23);
        cal.set(Calendar.MINUTE, 59);
        cal.set(Calendar.SECOND, 59);

        return ((new Date()).after(cal.getTime()));
    }

    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;

        Drug drug = (Drug) o;

        if (id != null ? !id.equals(drug.id) : drug.id != null) return false;

        return true;
    }

    public int hashCode() {
        return (id != null ? id.hashCode() : 0);
    }

    /** Uses the base model diagnostic without formatting medication data. */
    @Override
    public String toString() {
        return super.toString();
    }

    /**
     * @return the archivedReason
     */
    public String getArchivedReason() {
        return archivedReason;
    }

    /**
     * @param archivedReason the archivedReason to set
     */
    public void setArchivedReason(String archivedReason) {
        this.archivedReason = StringUtils.trimToNull(archivedReason);
    }

    /**
     * @return the archivedDate
     */
    public Date getArchivedDate() {
        return archivedDate;
    }

    /**
     * @param archivedDate the archivedDate to set
     */
    public void setArchivedDate(Date archivedDate) {
        this.archivedDate = archivedDate;
    }

    // EXTRA METHODS

    public String getAuditString() {
        return getFullOutLine();
    }

    public String getFullOutLine() {
        return (getFullOutLine(getSpecial()));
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
        }
        // else {
        // logger.error("Drugs special field was null, this means nothing will print.", new IllegalStateException("Drugs special field was null."));
        // }

        return ret;
    }

    public long daysToExpire() {
        long days = UtilDateUtilities.getNumDays(new Date(), getEndDate());
        if (days < 0) {
            days = 0;
        }
        return days;
    }

    public Integer getPosition() {
        return position;
    }

    public void setPosition(Integer position) {
        this.position = position;
    }

    public boolean getStartDateUnknown() {
        return Boolean.TRUE.equals(startDateUnknown);
    }

    public void setStartDateUnknown(boolean startDateUnknown) {
        this.startDateUnknown = startDateUnknown;
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = StringUtils.trimToNull(comment);
    }

    /** Preserve XML text whitespace for imported provider-only Notes, without changing native edit defaults. */
    public void setImportedProviderNotes(String notes) {
        if (notes != null && notes.codePointCount(0, notes.length()) > 32768) {
            throw new IllegalArgumentException("Imported provider notes exceed target capacity");
        }
        this.comment = notes;
    }

    public Date getLastUpdateDate() {
        return (lastUpdateDate);
    }

    public void setLastUpdateDate(Date lastUpdateDate) {
        this.lastUpdateDate = lastUpdateDate;
    }

    public Boolean getDispenseInternal() {
        return dispenseInternal;
    }

    public void setDispenseInternal(Boolean dispenseInternal) {
        this.dispenseInternal = dispenseInternal;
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

    //Sorts Ids in descending order
    public static class ComparatorIdDesc implements Comparator<Drug> {
        public int compare(Drug d1, Drug d2) {
            if (d1 == null && d2 == null)
                return 0;

            if (d1 == null)
                return 1;

            if (d2 == null)
                return -1;

            return d2.getId().compareTo(d1.getId());

        }
    }

    public static final Comparator<Drug> START_DATE_COMPARATOR = new Comparator<Drug>() {
        public int compare(Drug d1, Drug d2) {
            if (d1.rxDate == null && d2.rxDate == null) {
                return d2.createDate.compareTo(d1.createDate);
            }
            if (d2.rxDate == null && d1.rxDate != null) {
                return d2.createDate.compareTo(d1.rxDate);
            }
            if (d1.rxDate == null && d2.rxDate != null) {
                return d2.rxDate.compareTo(d1.createDate);
            }

            return (d2.rxDate.compareTo(d1.rxDate));
        }
    };

}
