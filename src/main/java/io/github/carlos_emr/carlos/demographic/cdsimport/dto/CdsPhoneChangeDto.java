/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.dto;

/** Protected original and projected bytes in the sealed preparation. The writer resolves the row id. */
public record CdsPhoneChangeDto(String column, String before, String after, String kind, String fix,
                                boolean marked, boolean multiple, boolean conflictingExtension) {
    @Override
    public String toString() {
        return "CdsPhoneChangeDto[protected]";
    }
}
