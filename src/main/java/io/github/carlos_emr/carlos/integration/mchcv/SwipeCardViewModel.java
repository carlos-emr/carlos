/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Derived from WEB-INF/jsp/demographic/demographicswipe.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.mchcv;

import java.util.Locale;

import org.apache.commons.lang3.StringUtils;

/**
 * Immutable display model for {@code WEB-INF/jsp/demographic/demographicswipe.jsp}.
 *
 * @param checked             boolean {@code true} when validation checked the card
 * @param hasEbsFault         boolean {@code true} when an EBS fault was returned
 * @param ebsFaultDescription String EBS fault description text
 * @param ebsFaultCode        String EBS fault code
 * @param localCardCheck      boolean {@code true} when only local format validation ran
 * @param valid               boolean {@code true} when local validation passed
 * @param responseDescription String validation response description
 * @param responseCode        String validation response code
 * @param responseAction      String validation response action
 * @param lastName            String uppercase last name
 * @param firstName           String uppercase first name
 * @param dobYear             String birth year (4 digits)
 * @param dobMonth            String birth month (2 digits)
 * @param dobDate             String birth day (2 digits)
 * @param gender              String sex/gender code
 * @param healthNumber        String health card number
 * @param cardVersion         String uppercase card version code
 * @param effYear             String effective year (4 digits)
 * @param effMonth            String effective month (2 digits)
 * @param effDate             String effective day (2 digits)
 * @param endYear             String expiry year (4 digits)
 * @param endMonth            String expiry month (2 digits)
 * @param endDate             String expiry day (2 digits)
 * @since 2027-01-01
 */
public record SwipeCardViewModel(
        boolean checked,
        boolean hasEbsFault,
        String ebsFaultDescription,
        String ebsFaultCode,
        boolean localCardCheck,
        boolean valid,
        String responseDescription,
        String responseCode,
        String responseAction,
        String lastName,
        String firstName,
        String dobYear,
        String dobMonth,
        String dobDate,
        String gender,
        String healthNumber,
        String cardVersion,
        String effYear,
        String effMonth,
        String effDate,
        String endYear,
        String endMonth,
        String endDate) {

    /**
     * Builds the view model from parsed magnetic stripe data and validator output.
     *
     * @param stripe         HCMagneticStripe parsed track data
     * @param result         HCValidationResult validator output
     * @param localCardCheck boolean {@code true} when {@link SimpleHCValidator} ran locally
     * @return SwipeCardViewModel ready for rendering
     */
    public static SwipeCardViewModel of(HCMagneticStripe stripe, HCValidationResult result, boolean localCardCheck) {
        String firstName = firstNonNull(result.getFirstName(), stripe.getFirstName());
        String lastName = firstNonNull(result.getLastName(), stripe.getLastName());
        String birthDate = StringUtils.defaultString(firstNonNull(result.getBirthDate(), stripe.getBirthDate()));
        String expiryDate = StringUtils.defaultString(firstNonNull(result.getExpiryDate(), stripe.getExpiryDate()));
        String issueDate = StringUtils.defaultString(firstNonNull(result.getIssueDate(), stripe.getIssueDate()));
        String gender = StringUtils.defaultString(firstNonNull(result.getGender(), stripe.getSex()));
        String version = stripe.getCardVersion() == null ? "" : stripe.getCardVersion().toUpperCase(Locale.ROOT);
        return new SwipeCardViewModel(
                result.isChecked(),
                result.getEbsFault() != null,
                StringUtils.defaultString(result.getEbsFaultDescription()),
                StringUtils.defaultString(result.getEbsFaultCode()),
                localCardCheck,
                result.isValid(),
                StringUtils.defaultString(result.getResponseDescription()),
                StringUtils.defaultString(result.getResponseCode()),
                StringUtils.defaultString(result.getResponseAction()),
                lastName == null ? "" : lastName.toUpperCase(Locale.ROOT),
                firstName == null ? "" : firstName.toUpperCase(Locale.ROOT),
                part(birthDate, 0, 4),
                part(birthDate, 4, 6),
                part(birthDate, 6, 8),
                gender,
                StringUtils.defaultString(stripe.getHealthNumber()),
                version,
                part(issueDate, 0, 4),
                part(issueDate, 4, 6),
                part(issueDate, 6, 8),
                part(expiryDate, 0, 4),
                part(expiryDate, 4, 6),
                part(expiryDate, 6, 8));
    }

    private static String firstNonNull(String primary, String fallback) {
        return primary != null ? primary : fallback;
    }

    private static String part(String date, int start, int end) {
        return date.length() >= end ? date.substring(start, end) : "";
    }
}
