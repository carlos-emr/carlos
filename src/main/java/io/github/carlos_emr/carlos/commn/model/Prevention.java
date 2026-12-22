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
 */

package io.github.carlos_emr.carlos.commn.model;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import jakarta.persistence.Transient;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.integration.fhir.interfaces.ImmunizationInterface;

@Entity
@Table(name = "preventions")
public class Prevention extends AbstractModel<Integer> implements Serializable, ImmunizationInterface, DemographicData {

    /*
     * An immunization's expiry date is kept as yyyy-MM-dd text in its extension rows and read in
     * the clinic's zone (the JVM default). These formatters are immutable and safe to share between
     * concurrent requests; the shared SimpleDateFormat they replaced crossed one request's expiry
     * date into another's (issue #5301).
     */
    private static final DateTimeFormatter EXPIRY_DATE_FORMAT = DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.ROOT);
    // The text field also takes hand-typed dates such as 2026-5-1, which the legacy parser accepted.
    private static final DateTimeFormatter EXPIRY_DATE_PARSER = DateTimeFormatter.ofPattern("uuuu-M-d", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);
    private static final Pattern EXPIRY_DATE_TEXT = Pattern.compile("\\d{4}-\\d{1,2}-\\d{1,2}");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id = null;

    @Column(name = "demographic_no")
    private Integer demographicId = null;

    @Column(name = "creation_date")
    @Temporal(TemporalType.TIMESTAMP)
    private Date creationDate = new Date();

    @Column(name = "prevention_date")
    @Temporal(TemporalType.TIMESTAMP)
    private Date preventionDate = null;

    @Column(name = "provider_no")
    private String providerNo = null;

    @Column(name = "prevention_type")
    private String preventionType = null;

    private char deleted = '0';
    /** Both columns can hold NULL, which a primitive type cannot load. */
    private Character refused = '0';
    private Character never = '0';

    @Column(name = "next_date")
    @Temporal(TemporalType.DATE)
    private Date nextDate = null;

    @Column(name = "creator")
    private String creatorProviderNo = null;

    private Date lastUpdateDate = null;

    // This is a bi-directional relationship
    @OneToMany(mappedBy = "prevention", fetch = FetchType.EAGER)
    private List<PreventionExt> preventionExts;

    @Transient
    private HashMap<String, String> preventionExtendedProperties;

    public Prevention() {
        this.preventionExts = new ArrayList<PreventionExt>();
    }

    private String snomedId = null;

    public void setDemographicId(Integer demographicId) {
        this.demographicId = demographicId;
    }

    public Integer getDemographicId() {
        return this.demographicId;
    }

    public int getDemographicNo() {
        return this.demographicId;
    }

    public Date getPreventionDate() {
        return preventionDate;
    }

    public void setPreventionDate(Date preventionDate) {
        this.preventionDate = preventionDate;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public String getPreventionType() {
        return preventionType;
    }

    public void setPreventionType(String preventionType) {
        this.preventionType = preventionType;
    }

    public boolean isDeleted() {
        return deleted == '1';
    }

    public void setDeleted(boolean deleted) {
        this.deleted = deleted ? '1' : '0';
    }

    public boolean isRefused() {
        return holds(refused, '1');
    }

    public boolean isIneligible() {
        return holds(refused, '2');
    }

    public boolean isCompletedExternally() {
        return holds(refused, '3');
    }

    private static boolean holds(Character stored, char code) {
        return stored != null && stored == code;
    }

    public void setRefused(boolean refused) {
        this.refused = refused ? '1' : '0';
    }

    public void setIneligible(boolean ineligible) {
        this.refused = ineligible ? '2' : '0';
    }

    public void setCompletedExternally(boolean completedExternally) {
        this.refused = completedExternally ? '3' : '0';
    }

    public Date getNextDate() {
        return nextDate;
    }

    public void setNextDate(Date nextDate) {
        this.nextDate = nextDate;
    }

    public boolean isNever() {
        return holds(never, '1');
    }

    public void setNever(boolean never) {
        this.never = never ? '1' : '0';
    }

    public String getCreatorProviderNo() {
        return creatorProviderNo;
    }

    public void setCreatorProviderNo(String creatorProviderNo) {
        this.creatorProviderNo = creatorProviderNo;
    }

    public Date getLastUpdateDate() {
        return lastUpdateDate;
    }

    public void setLastUpdateDate(Date lastUpdateDate) {
        this.lastUpdateDate = lastUpdateDate;
    }

    public String getSnomedId() {
        return snomedId;
    }

    public void setSnomedId(String snomedId) {
        this.snomedId = snomedId;
    }

    @Override
    public Integer getId() {
        return id;
    }

    public Date getCreationDate() {
        return creationDate;
    }

    @PreUpdate
    @PrePersist
    protected void autoSetUpdateTime() {
        lastUpdateDate = new Date();
    }

    public String getDeletedRawValue() {
        return String.valueOf(deleted);
    }

    /**
     * Returns the raw integer value of the {@code refused} field.
     * <p>
     * Standard semantics: {@code 0}=active/completed, {@code 1}=refused,
     * {@code 2}=ineligible, {@code 3}=completed externally.
     * <p>
     * For the "Smoking" prevention type, this field is repurposed to encode
     * smoking history status: {@code 0}=Yes (current smoker), {@code 1}=No (non-smoker),
     * {@code 2}=Previous (ex-smoker).
     *
     * @return int raw refused status value (0, 1, 2, or 3), or {@code -1} if the stored
     *         value is outside the expected range
     * @since 2026-03-14
     */
    public int getRefusedRawValue() {
        if (refused != null && refused >= '0' && refused <= '3') {
            return refused - '0';
        }
        return -1;
    }

    /**
     * Returns the {@code refused} field as it is stored, so that a screen can name a value that
     * {@link #getRefusedRawValue()} does not know.
     *
     * @return String the stored character, or an empty text when nothing is stored
     */
    public String getRefusedStoredValue() {
        return text(refused);
    }

    /**
     * Returns the {@code never} field as it is stored: {@code 1} when no reminder is wanted, otherwise {@code 0}.
     *
     * @return String the stored character, which can also be another one, or an empty text when nothing is stored
     */
    public String getNeverStoredValue() {
        return text(never);
    }

    /** An empty column is loaded as a blank, or as the character 0. */
    private static String text(Character stored) {
        return stored == null || stored == '\0' ? "" : stored.toString();
    }

    public List<PreventionExt> getPreventionExts() {
        return this.preventionExts;
    }

    /** The importer's explicit precision marker distinguishes imported history from native rows. */
    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isCdsImported() {
        return preventionExts != null && preventionExts.stream()
                .anyMatch(property -> "cdsDatePrecision".equals(property.getkeyval()));
    }

    public void setPreventionExts(List<PreventionExt> preventionExts) {
        this.preventionExts = preventionExts;
    }

    public PreventionExt addPreventionExt(PreventionExt preventionExt) {
        getPreventionExts().add(preventionExt);
        preventionExt.setPrevention(this);

        return preventionExt;
    }

    public void addPreventionExt(ImmunizationProperty key, String value) {
        PreventionExt preventionExt = new PreventionExt();
        preventionExt.setKeyval(key.name());
        preventionExt.setVal(value);

        addPreventionExt(preventionExt);
    }

    public PreventionExt removePreventionExt(PreventionExt preventionExt) {
        getPreventionExts().remove(preventionExt);
        preventionExt.setPrevention(null);

        return preventionExt;
    }

    public HashMap<String, String> getPreventionExtendedProperties() {
        if (this.preventionExtendedProperties == null) {
            this.preventionExtendedProperties = new HashMap<String, String>();
        }
        return this.preventionExtendedProperties;
    }

    /**
     * There is no listener for this method.
     * This method needs to be invoked "manually" after this entity is instantiated and loaded
     * ie: Prevention.setPreventionExtendedProperties()
     */
    public void setPreventionExtendedProperties() {
        if (this.getPreventionExts() != null) {
            for (PreventionExt property : preventionExts) {
                setPreventionExtendedProperty(property);
            }
        }
    }

    public void setPreventionExtendedProperty(PreventionExt property) {
        getPreventionExtendedProperties().put(property.getkeyval(), property.getVal());
    }

    public String getImmunizationProperty(ImmunizationProperty immunizationProperty) {
        return getPreventionExtendedProperties().get(immunizationProperty.name());
    }

    @Override
    public String getLotNo() {
        return getImmunizationProperty(ImmunizationProperty.lot);
    }


    @Override
    public void setLotNo(String lotNo) {
        addPreventionExt(ImmunizationProperty.lot, lotNo);
    }


    @Override
    public String getRoute() {
        return getImmunizationProperty(ImmunizationProperty.route);
    }


    @Override
    public void setRoute(String route) {
        addPreventionExt(ImmunizationProperty.route, route);
    }


    @Override
    public String getDose() {
        return getImmunizationProperty(ImmunizationProperty.dose);
    }


    @Override
    public void setDose(String dose) {
        addPreventionExt(ImmunizationProperty.dose, dose);
    }


    @Override
    public String getComment() {
        return getImmunizationProperty(ImmunizationProperty.comments);
    }


    @Override
    public void setComment(String comment) {
        addPreventionExt(ImmunizationProperty.comments, comment);
    }

    @Override
    public void setImmunizationRefused(boolean refused) {
        this.setRefused(refused);
    }

    @Override
    public boolean getImmunizationRefused() {
        return this.isRefused();
    }


    @Override
    public String getImmunizationRefusedReason() {
        return getImmunizationProperty(ImmunizationProperty.neverReason);
    }


    @Override
    public void setImmunizationRefusedReason(String reason) {
        addPreventionExt(ImmunizationProperty.neverReason, reason);
    }


    @Override
    public String getManufacture() {
        return getImmunizationProperty(ImmunizationProperty.manufacture);
    }


    @Override
    public void setManufacture(String manufacture) {
        addPreventionExt(ImmunizationProperty.manufacture, manufacture);
    }


    @Override
    public String getName() {
        return getImmunizationProperty(ImmunizationProperty.name);
    }


    @Override
    public void setName(String name) {
        addPreventionExt(ImmunizationProperty.name, name);
    }


    @Override
    public String getImmunizationType() {
        return this.preventionType;
    }


    @Override
    public void setImmunizationType(String immunizationType) {
        this.setPreventionType(immunizationType);
    }


    @Override
    public java.util.Date getImmunizationDate() {
        return this.getPreventionDate();
    }


    @Override
    public void setImmunizationDate(java.util.Date immunizationDate) {
        this.setPreventionDate(immunizationDate);
    }

    @Override
    public String getSite() {
        return getImmunizationProperty(ImmunizationProperty.location);
    }

    @Override
    public void setSite(String site) {
        addPreventionExt(ImmunizationProperty.location, site);
    }


    @Override
    public String getVaccineCode2() {
        String brandSnomedId = getImmunizationProperty(ImmunizationProperty.brandSnomedId);
        if (!StringUtils.isEmpty(brandSnomedId)) {
            return brandSnomedId;
        }
        return null;
    }

    @Override
    public void setVaccineCode2(String vaccineCode) {
        addPreventionExt(ImmunizationProperty.brandSnomedId, vaccineCode);
    }

    @Override
    public String getVaccineCode() {

        return getSnomedId();
    }

    @Override
    public void setVaccineCode(String vaccineCode) {
        setSnomedId(vaccineCode);
    }

    @Override
    public boolean isPrimarySource() {
        return !isCompletedExternally();
    }

    @Override
    public void setPrimarySource(boolean truefalse) {
        setCompletedExternally(!truefalse);
    }

    /**
     * Reads the stored expiry date as the clinic's midnight on that date.
     *
     * <p>Empty text, which {@link #setExpiryDate} stores for a cleared date, reads as no date.
     * Text that is not a {@code yyyy-MM-dd} calendar date also reads as no date, with a warning:
     * a date that does not exist, such as 30 February, is not read as a date in the following
     * month, and trailing text is not ignored, as the lenient legacy parser did.</p>
     *
     * @return Date the expiry date, or {@code null} when none is recorded or it is not a calendar date
     */
    @Override
    public java.util.Date getExpiryDate() {
        String datestring = getImmunizationProperty(ImmunizationProperty.expiryDate);
        if (datestring == null || datestring.isBlank()) {
            return null;
        }

        LocalDate expiry = parseExpiryDate(datestring.trim());
        if (expiry == null) {
            Logger logger = MiscUtils.getLogger();
            if (logger.isWarnEnabled()) {
                logger.warn("Immunization expiry date [{}] is not a yyyy-MM-dd calendar date; reading it as no date",
                        LogSafe.sanitize(datestring));
            }
            return null;
        }
        return Date.from(expiry.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    /**
     * Stores the clinic's calendar date of {@code expiryDate} as {@code yyyy-MM-dd} text, or empty
     * text when it is {@code null}.
     *
     * @param expiryDate Date the expiry date; may be {@code null}
     */
    @Override
    public void setExpiryDate(java.util.Date expiryDate) {
        String datestring = "";
        if (expiryDate != null) {
            // The epoch milliseconds rather than toInstant(), which a java.sql.Date refuses.
            datestring = EXPIRY_DATE_FORMAT.format(Instant.ofEpochMilli(expiryDate.getTime()).atZone(ZoneId.systemDefault()));
        }
        addPreventionExt(ImmunizationProperty.expiryDate, datestring);
    }

    /**
     * Parses trimmed expiry text strictly.
     *
     * @param text String the trimmed expiry text
     * @return LocalDate the calendar date, or {@code null} when the text is not a {@code yyyy-MM-dd} date
     */
    private static LocalDate parseExpiryDate(String text) {
        if (!EXPIRY_DATE_TEXT.matcher(text).matches()) {
            return null;
        }
        try {
            return LocalDate.parse(text, EXPIRY_DATE_PARSER);
        } catch (DateTimeParseException _) {
            // Well-formed but not on the calendar, such as 2026-02-30 or 2026-13-01.
            return null;
        }
    }

    /**
     * So far, only immunizations have the "dose" key.
     */
    @Override
    public boolean isImmunization() {
        return (getSnomedId() != null && !getSnomedId().isEmpty());
    }

    @Override
    public boolean isComplete() {
        // The Smoking assessment uses code 2 for a former smoker, not for ineligibility.
        return !lacksOutcome() && !isNever() && !isRefused() && !requiresEligibilityReview();
    }

    /** The import and older programs left the status of some records empty. It is then not known what became of them, and nobody may read them as given. */
    @Override
    public boolean lacksOutcome() {
        return text(refused).isBlank();
    }

    public boolean requiresEligibilityReview() {
        return isIneligible() && !"Smoking".equals(getPreventionType());
    }

    @Override
    public String getProviderName() {
        return getImmunizationProperty(ImmunizationProperty.providerName);
    }


    @Override
    public void setProviderName(String providerName) {
        addPreventionExt(ImmunizationProperty.providerName, providerName);
    }

    @Override
    public boolean isHistorical(int days) {
        Instant immunizationDate = getImmunizationDate().toInstant();
        Instant now = Instant.now();
        long daysBetween = ChronoUnit.DAYS.between(immunizationDate, now);
        return (daysBetween > days);
    }

    @Override
    public int getImmunizationId() {
        return getId();
    }
}
