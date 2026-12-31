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


package io.github.carlos_emr.carlos.commn.model;

import java.io.Serializable;
import java.util.Date;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;

/**
 * One dated row of the {@code billingservice} fee schedule: a service code's fee, percentage
 * and flags from {@link #getBillingserviceDate()} until {@link #getTerminationDate()}.
 *
 * <p><b>Percentage limits are not mapped here (issue #5307).</b> This entity used to carry an
 * EAGER {@code billingPercLimit} collection. Its {@code mappedBy = "service_code"} named a
 * plain string column, so Hibernate joined {@code billingperclimit.service_code} to this
 * row's numeric {@code billingservice_no}. The collection was never the code's limits, and
 * every list of fee rows paid one extra {@code billingperclimit} query per row. Limits
 * belong to a service code, not to one dated fee row, and
 * {@code ServiceCodePersister} writes them through {@code BillingPercLimitDao}. Read them
 * there too, by code and date, as {@code BillingOnClaimLoader} does.</p>
 */
@Entity
@Table(name = "billingservice")
public class BillingService extends AbstractModel<Integer> implements Serializable {

    @Id()
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "billingservice_no")
    private Integer billingserviceNo;

    @Column(name = "service_compositecode")
    private String serviceCompositecode;
    @Column(name = "service_code")
    private String serviceCode;
    // @Column(name = "description")
    private String description;
    @Column(name = "`value`")
    private String value;
    // @Column(name = "percentage")
    private String percentage;
    @Column(name = "billingservice_date")
    @Temporal(value = jakarta.persistence.TemporalType.DATE)
    private Date billingserviceDate;
    // @Column(name = "specialty")
    private String specialty;
    // @Column(name = "region")
    private String region;
    // @Column(name = "anaesthesia")
    private String anaesthesia;
    @Column(name = "termination_date")
    @Temporal(value = jakarta.persistence.TemporalType.DATE)
    private Date terminationDate;

    @Column(name = "displaystyle")
    private Integer displayStyle;

    private Boolean gstFlag;
    private Boolean sliFlag;

    @Override
    public Integer getId() {
        // TODO Auto-generated method stub
        return billingserviceNo;
    }

    /**
     * @return the billingserviceNo
     */
    public int getBillingserviceNo() {
        return billingserviceNo;
    }

    /**
     * @param billingserviceNo the billingserviceNo to set
     */
    public void setBillingserviceNo(int billingserviceNo) {
        this.billingserviceNo = billingserviceNo;
    }

    /**
     * @return the serviceCompositecode
     */
    public String getServiceCompositecode() {
        return serviceCompositecode;
    }

    /**
     * @param serviceCompositecode the serviceCompositecode to set
     */
    public void setServiceCompositecode(String serviceCompositecode) {
        this.serviceCompositecode = serviceCompositecode;
    }

    /**
     * @return the service_code
     */
    public String getServiceCode() {
        return serviceCode;
    }

    /**
     * @param service_code the service_code to set
     */
    public void setServiceCode(String service_code) {
        this.serviceCode = service_code;
    }

    /**
     * @return the description
     */
    public String getDescription() {
        return description;
    }

    /**
     * @param description the description to set
     */
    public void setDescription(String description) {
        this.description = description;
    }

    /**
     * @return the value
     */
    public String getValue() {
        return value;
    }

    /**
     * @param value the value to set
     */
    public void setValue(String value) {
        this.value = value;
    }

    /**
     * @return the percentage
     */
    public String getPercentage() {
        return percentage;
    }

    /**
     * @param percentage the percentage to set
     */
    public void setPercentage(String percentage) {
        this.percentage = percentage;
    }

    /**
     * @return the billingserviceDate
     */
    public Date getBillingserviceDate() {
        return billingserviceDate;
    }

    /**
     * @param billingserviceDate the billingserviceDate to set
     */
    public void setBillingserviceDate(Date billingserviceDate) {
        this.billingserviceDate = billingserviceDate;
    }

    /**
     * @return the specialty
     */
    public String getSpecialty() {
        return specialty;
    }

    /**
     * @param specialty the specialty to set
     */
    public void setSpecialty(String specialty) {
        this.specialty = specialty;
    }

    /**
     * @return the region
     */
    public String getRegion() {
        return region;
    }

    /**
     * @param region the region to set
     */
    public void setRegion(String region) {
        this.region = region;
    }

    /**
     * @return the anaesthesia
     */
    public String getAnaesthesia() {
        return anaesthesia;
    }

    /**
     * @param anaesthesia the anaesthesia to set
     */
    public void setAnaesthesia(String anaesthesia) {
        this.anaesthesia = anaesthesia;
    }

    /**
     * @return the terminationDate
     */
    public Date getTerminationDate() {
        return terminationDate;
    }

    /**
     * @param terminationDate the terminationDate to set
     */
    public void setTerminationDate(Date terminationDate) {
        this.terminationDate = terminationDate;
    }

    /**
     * @return the gstFlag
     */
    public Boolean getGstFlag() {
        return gstFlag;
    }

    /**
     * @param gstFlag the gstFlag to set
     */
    public void setGstFlag(Boolean gstFlag) {
        this.gstFlag = gstFlag;
    }

    public Integer getDisplayStyle() {
        return displayStyle;
    }

    public void setDisplayStyle(Integer displayStyle) {
        this.displayStyle = displayStyle;
    }

    public Boolean getSliFlag() {
        return sliFlag;
    }

    public void setSliFlag(Boolean sliFlag) {
        this.sliFlag = sliFlag;
    }

    /**
     * Returns a detached copy of {@code source} with independent {@link Date} fields, or
     * {@code null} when {@code source} is {@code null}.
     *
     * @param source BillingService entity to copy, may be {@code null}
     * @return BillingService detached copy, or {@code null}
     */
    public static BillingService copyOf(BillingService source) {
        if (source == null) {
            return null;
        }
        BillingService copy = new BillingService();
        copy.billingserviceNo = source.billingserviceNo;
        copy.serviceCompositecode = source.serviceCompositecode;
        copy.serviceCode = source.serviceCode;
        copy.description = source.description;
        copy.value = source.value;
        copy.percentage = source.percentage;
        copy.billingserviceDate = source.billingserviceDate == null ? null : new Date(source.billingserviceDate.getTime());
        copy.specialty = source.specialty;
        copy.region = source.region;
        copy.anaesthesia = source.anaesthesia;
        copy.terminationDate = source.terminationDate == null ? null : new Date(source.terminationDate.getTime());
        copy.displayStyle = source.displayStyle;
        copy.gstFlag = source.gstFlag;
        copy.sliFlag = source.sliFlag;
        return copy;
    }

    /**
     * The next fee of the same code: a row of its own, which is not stored yet.
     *
     * @param price what the code costs from then on
     * @param from  the first day of the new fee
     */
    public BillingService nextFee(String price, Date from) {
        BillingService next = copyOf(this);
        next.billingserviceNo = null;
        next.value = price;
        next.billingserviceDate = new Date(from.getTime());
        return next;
    }

}
