/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.billings.ca.on.dto;

import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;

import java.util.Objects;

/**
 * An entry of the batch billing list as its box on the page names it. The entry is found by patient and fee code.
 *
 * @since 2026-12-29
 */
public record BatchBillingRow(String serviceCode, String dxCode, int demographicNo, String providerNo) {

    public BatchBillingRow {
        serviceCode = Objects.toString(serviceCode, "");
        dxCode = Objects.toString(dxCode, "");
        providerNo = Objects.toString(providerNo, "");
    }

    /**
     * Reads the value of a ticked box.
     *
     * @throws BillingValidationException when it is not one that {@link #value()} writes
     */
    public static BatchBillingRow parse(String value) {
        String[] fields = value.split(";", -1);
        if (fields.length == 4 && fields[2].matches("\\d{1,9}")) {
            return new BatchBillingRow(fields[0], fields[1], Integer.parseInt(fields[2]), fields[3]);
        }
        throw new BillingValidationException("A selected row of the batch cannot be read.");
    }

    /** The value of its box. */
    public String value() {
        return serviceCode + ";" + dxCode + ";" + demographicNo + ";" + providerNo;
    }
}
