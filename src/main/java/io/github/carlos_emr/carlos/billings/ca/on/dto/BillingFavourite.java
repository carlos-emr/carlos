/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * Modifications by CARLOS Contributors, 2026.
 * The stored text of a favourite comes from BillingOnLookupService.java.
 */
package io.github.carlos_emr.carlos.billings.ca.on.dto;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * What the billing form fills in when the user chooses a favourite: service codes and diagnoses.
 *
 * <p>The table holds a favourite as one text, and the script of the billing form reads the same text: the code, the units
 * and the share of each service, then the diagnoses, with a "|" after each value, such as {@code A001A|2|0.85|250|}.
 *
 * @since 2026-12-29
 */
public record BillingFavourite(List<ServiceLine> services, List<String> diagnoses) {

    public static final int CODE_LENGTH = 5;
    public static final int DIAGNOSIS_LENGTH = 3;

    /**
     * @param at the share of the fee that is billed, 1 for the whole fee
     */
    public record ServiceLine(String code, String units, String at) {
    }

    /** Reads the stored text. Values that are neither a code nor a diagnosis are skipped. */
    public static BillingFavourite parse(String stored) {
        List<ServiceLine> services = new ArrayList<>();
        List<String> diagnoses = new ArrayList<>();
        Iterator<String> values = List.of(stored.split("\\|")).iterator();
        while (values.hasNext()) {
            String value = values.next();
            if (value.length() == CODE_LENGTH) {
                services.add(new ServiceLine(value, nextOrEmpty(values), nextOrEmpty(values)));
            } else if (value.length() == DIAGNOSIS_LENGTH) {
                diagnoses.add(value);
            }
        }
        return new BillingFavourite(services, diagnoses);
    }

    public String toStoredText() {
        StringBuilder text = new StringBuilder();
        for (ServiceLine service : services) {
            text.append(service.code()).append('|').append(service.units()).append('|').append(service.at()).append('|');
        }
        diagnoses.forEach(diagnosis -> text.append(diagnosis).append('|'));
        return text.toString();
    }

    private static String nextOrEmpty(Iterator<String> values) {
        return values.hasNext() ? values.next() : "";
    }
}
