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
 * Standard five-column header shared by single-table clinical forms: {@code ID},
 * {@code demographic_no}, {@code provider_no}, {@code formCreated}, and {@code formEdited}.
 *
 * @since 2026-12-26
 */
@MappedSuperclass
public abstract class StandardClinicalForm extends AbstractModel<Integer> implements ClinicalFormEntity {
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ID")
    private Integer id;

    @Column(name = "demographic_no")
    private Integer demographicNo;

    @Column(name = "provider_no")
    private Integer providerNo;

    @Temporal(TemporalType.DATE)
    @Column(name = "formCreated")
    private Date formCreated;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "formEdited", nullable = false, columnDefinition = "timestamp")
    private Date formEdited;

    @Override
    public Integer getId() {
        return id;
    }

    @Override
    public Integer versionId() {
        return id;
    }

    public Integer getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(Integer demographicNo) {
        this.demographicNo = demographicNo;
    }

    @Override
    public Integer demographicNoValue() {
        return demographicNo;
    }

    public Integer getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(Integer providerNo) {
        this.providerNo = providerNo;
    }

    @Override
    public Integer providerNoValue() {
        return providerNo;
    }

    @Override
    public boolean hasProviderColumn() {
        return true;
    }

    @Override
    public boolean hasBigIntDemographicNo() {
        return false;
    }

    @Override
    public String idColumnName() {
        return "ID";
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
        this.demographicNo = demographicNo;
        this.providerNo = providerNo;
        this.formCreated = formCreated;
        this.formEdited = formEdited;
    }
}
