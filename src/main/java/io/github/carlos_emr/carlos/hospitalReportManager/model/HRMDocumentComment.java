/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * Clean-Room v2 ABI placeholder/stub (zero legacy implementation).
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
 
package io.github.carlos_emr.carlos.hospitalReportManager.model;

import java.util.Date;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;

@Entity
public class HRMDocumentComment extends AbstractModel<Integer> {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    private String providerNo;
    private Integer hrmDocumentId;
    private String comment;
    private Date commentTime;
    private Boolean deleted = false;

    @Override
    public Integer getId() { return null; }

    public String getProviderNo() { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public void setProviderNo(String providerNo) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public Integer getHrmDocumentId() { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public void setHrmDocumentId(Integer hrmDocumentId) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public String getComment() { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public void setComment(String comment) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public Date getCommentTime() { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public void setCommentTime(Date commentTime) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public void setDeleted(Boolean deleted) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public Boolean isDeleted() { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

}
