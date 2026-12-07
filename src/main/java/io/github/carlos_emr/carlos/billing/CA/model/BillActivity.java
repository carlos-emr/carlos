/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.billing.CA.model;

import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.regex.Pattern;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;

@Entity
@Table(name = "billactivity")
public class BillActivity extends AbstractModel<Integer> {
    private static final Pattern TELEPLAN_PRACTITIONER = Pattern.compile("(?!00000)[0-9]{5}");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    private String monthCode;

    @Column(name = "batchcount")
    private int batchCount;

    @Column(name = "htmlfilename")
    private String htmlFilename;

    @Column(name = "ohipfilename")
    private String ohipFilename;

    @Column(name = "providerohipno")
    private String providerOhipNo;

    @Column(name = "teleplan_msp_practitioners", columnDefinition = "MEDIUMTEXT")
    private String teleplanMspPractitioners;

    @Column(name = "teleplan_html_practitioners", columnDefinition = "MEDIUMTEXT")
    private String teleplanHtmlPractitioners;

    @Column(name = "groupno")
    private String groupNo;

    @Column(name = "creator")
    private String creator;

    @Column(name = "htmlcontext")
    private String htmlContext;

    @Column(name = "ohipcontext")
    private String ohipContext;

    @Column(name = "claimrecord")
    private String claimRecord;

    @Column(name = "updatedatetime")
    @Temporal(TemporalType.TIMESTAMP)
    private Date updateDateTime;

    private String status;

    private String total;

    @Column(name = "sentdate")
    @Temporal(TemporalType.TIMESTAMP)
    private Date sentDate;


    @Override
    public Integer getId() {
        return id;
    }

    public String getMonthCode() {
        return monthCode;
    }

    public void setMonthCode(String monthCode) {
        this.monthCode = monthCode;
    }

    public int getBatchCount() {
        return batchCount;
    }

    public void setBatchCount(int batchCount) {
        this.batchCount = batchCount;
    }

    public String getHtmlFilename() {
        return htmlFilename;
    }

    public void setHtmlFilename(String htmlFilename) {
        this.htmlFilename = htmlFilename;
    }

    public String getOhipFilename() {
        return ohipFilename;
    }

    public void setOhipFilename(String ohipFilename) {
        this.ohipFilename = ohipFilename;
    }

    public String getProviderOhipNo() {
        return providerOhipNo;
    }

    public void setProviderOhipNo(String providerOhipNo) {
        this.providerOhipNo = providerOhipNo;
    }

    /**
     * Returns the practitioner numbers whose claims the batch's MSP claim file holds.
     *
     * <p>An empty list means the file is unverified (recorded before this column existed, or
     * recorded from an absent or invalid practitioner), never "no practitioners": access checks
     * treat it as clinic-wide, so only an unrestricted reader may download the file.</p>
     *
     * @return {@code List<String>} the sorted five-digit practitioner numbers, or an empty list when unverified
     */
    public List<String> getTeleplanMspPractitioners() {
        return readPractitioners(teleplanMspPractitioners);
    }

    /**
     * Returns the practitioner numbers the batch's HTML report shows: its claim lines' and its
     * provider section's. An empty list means unverified, as for {@link #getTeleplanMspPractitioners()}.
     *
     * @return {@code List<String>} the sorted five-digit practitioner numbers, or an empty list when unverified
     */
    public List<String> getTeleplanHtmlPractitioners() {
        return readPractitioners(teleplanHtmlPractitioners);
    }

    private static List<String> readPractitioners(String recorded) {
        if (recorded == null || recorded.isEmpty()) {
            return List.of();
        }
        List<String> practitioners = List.of(recorded.split(",", -1));
        return practitioners.stream().allMatch(TELEPLAN_PRACTITIONER.asMatchPredicate()) ? practitioners : List.of();
    }

    /**
     * Records the practitioners of the MSP claim file. Recording fails closed: when the collection
     * is null or empty, or any entry is not a five-digit practitioner number (blank, or the
     * {@code 00000} placeholder), the file is recorded as unverified.
     *
     * @param practitioners {@code Collection<String>} the claim lines' practitioner numbers; surrounding spaces are ignored
     */
    public void recordTeleplanMspPractitioners(Collection<String> practitioners) {
        teleplanMspPractitioners = encodePractitioners(practitioners);
    }

    /**
     * Records the practitioners the HTML report shows, failing closed exactly as
     * {@link #recordTeleplanMspPractitioners(Collection)} does.
     *
     * @param practitioners {@code Collection<String>} the report's practitioner numbers; surrounding spaces are ignored
     */
    public void recordTeleplanHtmlPractitioners(Collection<String> practitioners) {
        teleplanHtmlPractitioners = encodePractitioners(practitioners);
    }

    /** An absent or unverifiable practitioner makes the entire file clinic-wide. */
    private static String encodePractitioners(Collection<String> practitioners) {
        if (practitioners == null || practitioners.isEmpty()) {
            return null;
        }
        List<String> normalized = practitioners.stream().map(value -> value == null ? "" : value.trim()).distinct().sorted().toList();
        return normalized.stream().allMatch(TELEPLAN_PRACTITIONER.asMatchPredicate()) ? String.join(",", normalized) : null;
    }

    public String getGroupNo() {
        return groupNo;
    }

    public void setGroupNo(String groupNo) {
        this.groupNo = groupNo;
    }

    public String getCreator() {
        return creator;
    }

    public void setCreator(String creator) {
        this.creator = creator;
    }

    public String getHtmlContext() {
        return htmlContext;
    }

    public void setHtmlContext(String htmlContext) {
        this.htmlContext = htmlContext;
    }

    public String getOhipContext() {
        return ohipContext;
    }

    public void setOhipContext(String ohipContext) {
        this.ohipContext = ohipContext;
    }

    public String getClaimRecord() {
        return claimRecord;
    }

    public void setClaimRecord(String claimRecord) {
        this.claimRecord = claimRecord;
    }

    public Date getUpdateDateTime() {
        return updateDateTime;
    }

    public void setUpdateDateTime(Date updateDateTime) {
        this.updateDateTime = updateDateTime;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getTotal() {
        return total;
    }

    public void setTotal(String total) {
        this.total = total;
    }

    public Date getSentDate() {
        return sentDate;
    }

    public void setSentDate(Date sentDate) {
        this.sentDate = sentDate;
    }


    public static final Comparator<BillActivity> UpdateDateTimeComparator = new Comparator<BillActivity>() {
        public int compare(BillActivity o1, BillActivity o2) {
            return o2.getUpdateDateTime().compareTo(o1.getUpdateDateTime());
        }
    };

}
