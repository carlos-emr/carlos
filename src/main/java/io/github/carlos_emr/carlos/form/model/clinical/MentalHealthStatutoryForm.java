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
 * Header shared by the Ontario Mental Health Act statutory forms ({@code formMentalHealthForm1},
 * {@code formMentalHealthForm14}, {@code formMentalHealthForm42}): lowercase {@code id}
 * ({@code int(11)}), {@code bigint(11)} {@code demographic_no}, {@code formCreated}, and
 * {@code formEdited} with no {@code provider_no} column.
 *
 * @since 2026-12-26
 */
@MappedSuperclass
public abstract class MentalHealthStatutoryForm extends AbstractModel<Integer> implements ClinicalFormEntity {
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "demographic_no", nullable = false)
    private Long demographicNo;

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

    @Override
    public Integer providerNoValue() {
        return null;
    }

    @Override
    public boolean hasProviderColumn() {
        return false;
    }

    @Override
    public boolean hasBigIntDemographicNo() {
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
        this.formCreated = formCreated;
        this.formEdited = formEdited;
    }
}
