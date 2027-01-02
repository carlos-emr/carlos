/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.form.web;

import java.util.List;

/**
 * Immutable view model for the {@code RhInjectionDisplay.jsp} fragment.
 *
 * @param unreadable whether reading recorded preventions failed
 * @param injections recorded RH injections belonging strictly to the requested patient
 * @since 2027-01-02
 */
public record RhInjectionDisplayViewModel(boolean unreadable, List<InjectionItem> injections) {

    public RhInjectionDisplayViewModel {
        injections = injections == null ? List.of() : List.copyOf(injections);
    }

    /**
     * Single recorded RH injection shown in the injection panel.
     *
     * @param displayIndex   one-based display ordinal
     * @param preventionId   prevention record identifier
     * @param preventionDate formatted prevention date text
     * @param weeks          completed gestational weeks or {@code "Unknown"}
     * @param statusCode     stored refusal code ({@code "0"}, {@code "1"}, {@code "2"}, {@code "3"}, or other)
     * @param providerName   administering provider display name
     * @param location       clinic or hospital location
     * @param lot            lot number
     * @param product        product identifier
     * @param dosage         recorded dosage
     * @param reason         recorded reason for injection
     */
    public record InjectionItem(
            int displayIndex,
            String preventionId,
            String preventionDate,
            String weeks,
            String statusCode,
            String providerName,
            String location,
            String lot,
            String product,
            String dosage,
            String reason) {

        public InjectionItem {
            preventionId = preventionId == null ? "" : preventionId;
            preventionDate = preventionDate == null ? "" : preventionDate;
            weeks = weeks == null ? "" : weeks;
            statusCode = statusCode == null ? "" : statusCode;
            providerName = providerName == null ? "" : providerName;
            location = location == null ? "" : location;
            lot = lot == null ? "" : lot;
            product = product == null ? "" : product;
            dosage = dosage == null ? "" : dosage;
            reason = reason == null ? "" : reason;
        }
    }
}
