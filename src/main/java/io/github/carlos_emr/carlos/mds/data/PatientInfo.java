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
package io.github.carlos_emr.carlos.mds.data;

public class PatientInfo implements Comparable<PatientInfo> {
    public PatientInfo(int id, String firstName, String lastName) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public int compareTo(PatientInfo other) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int getDocCount() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getFirstName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int getHrmCount() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int getId() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public int getLabCount() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getLastName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
