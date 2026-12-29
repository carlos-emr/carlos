/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.form.model.clinical;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Column;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import java.util.Date;

/**
 * Header for clinical form tables whose primary key, patient key, and provider key are all
 * {@code bigint(11)} ({@code formDischargeSummary}): lowercase {@code id},
 * {@code demographic_no}, {@code provider_no}, {@code formCreated}, and {@code formEdited}.
 *
 * @since 2026-12-26
 */
@MappedSuperclass
public abstract class BigIntClinicalForm extends AbstractModel<Long> implements ClinicalFormEntity {
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "demographic_no", nullable = false)
    private Long demographicNo;

    @Column(name = "provider_no", nullable = false)
    private Long providerNo;

    @Temporal(TemporalType.DATE)
    @Column(name = "formCreated")
    private Date formCreated;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "formEdited", nullable = false, columnDefinition = "timestamp")
    private Date formEdited;

    @Override
    public Long getId() {
        return id;
    }

    @Override
    public Integer versionId() {
        return id == null ? null : Math.toIntExact(id);
    }

    public Long getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(Long demographicNo) {
        this.demographicNo = demographicNo;
    }

    @Override
    public Integer demographicNoValue() {
        return demographicNo == null ? null : Math.toIntExact(demographicNo);
    }

    public Long getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(Long providerNo) {
        this.providerNo = providerNo;
    }

    @Override
    public Integer providerNoValue() {
        return providerNo == null ? null : Math.toIntExact(providerNo);
    }

    @Override
    public boolean hasProviderColumn() {
        return true;
    }

    @Override
    public boolean hasBigIntDemographicNo() {
        return true;
    }

    @Override
    public boolean hasBigIntId() {
        return true;
    }

    @Override
    public String idColumnName() {
        return "id";
    }

    @Override
    public Date getFormCreated() {
        return formCreated;
    }

    public void setFormCreated(Date formCreated) {
        this.formCreated = formCreated;
    }

    @Override
    public Date getFormEdited() {
        return formEdited;
    }

    public void setFormEdited(Date formEdited) {
        this.formEdited = formEdited;
    }

    @Override
    public void bindHeader(int demographicNo, Integer providerNo, Date formCreated, Date formEdited) {
        this.demographicNo = Long.valueOf(demographicNo);
        this.providerNo = providerNo == null ? 0L : Long.valueOf(providerNo);
        this.formCreated = formCreated;
        this.formEdited = formEdited;
    }
}
