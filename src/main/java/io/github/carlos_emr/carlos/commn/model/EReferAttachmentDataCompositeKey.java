/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * Clean-Room v2 minimal Tier B ABI stub (zero legacy implementation).
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.commn.model;

import java.io.Serializable;

public class EReferAttachmentDataCompositeKey implements Serializable {
    private EReferAttachment eReferAttachment;
    private Integer labId;
    private String labType;

    public EReferAttachmentDataCompositeKey() {
    }

    @Override
    public boolean equals(Object o) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public int hashCode() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
