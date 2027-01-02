/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.Locale;

import jakarta.annotation.PostConstruct;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Fails Spring startup when an Ontario deployment disables the Ontario billing
 * claim tables via {@code isNewONbilling}.
 *
 * <p>Legacy Ontario {@code billing}-table mode ({@code isNewONbilling=false})
 * has been retired. Ontario instances must either omit {@code isNewONbilling}
 * or explicitly configure {@code isNewONbilling=true} in
 * {@code carlos.properties}. Non-Ontario regions are ignored.</p>
 *
 * @since 2027-01-02
 */
@Component
public class OntarioBillingModeStartupValidator {

    private static final Logger logger = MiscUtils.getLogger();

    private static final String BILL_REGION_PROPERTY = "billregion";
    private static final String NEW_ON_BILLING_PROPERTY = "isNewONbilling";
    private static final String FAILURE_MESSAGE =
            "Legacy Ontario billing-table mode (isNewONbilling=false) has been retired. "
                    + "Remove isNewONbilling or set isNewONbilling=true in carlos.properties before starting CARLOS.";

    /**
     * Validates the configured Ontario billing mode against {@link CarlosProperties#getInstance()}.
     *
     * @throws IllegalStateException when {@code billregion} is {@code ON} and {@code isNewONbilling} is set to a value other than {@code true}
     */
    @PostConstruct
    public void validate() {
        validate(CarlosProperties.getInstance());
    }

    /**
     * Validates the configured Ontario billing mode using the supplied properties source.
     *
     * @param properties CarlosProperties configuration instance to inspect
     * @throws IllegalStateException when {@code billregion} is {@code ON} and {@code isNewONbilling} is set to a value other than {@code true}
     */
    void validate(CarlosProperties properties) {
        String billRegion = properties.getProperty(BILL_REGION_PROPERTY);
        if (billRegion == null || !"ON".equals(billRegion.trim().toUpperCase(Locale.ROOT))) {
            return;
        }
        String raw = properties.getProperty(NEW_ON_BILLING_PROPERTY);
        if (raw == null || "true".equals(raw.trim())) {
            return;
        }
        logger.error(FAILURE_MESSAGE);
        throw new IllegalStateException(FAILURE_MESSAGE);
    }
}
