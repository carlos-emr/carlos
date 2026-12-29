/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.integration.mchcv;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class HCMagneticStripe {

    private String healthNumber;
    private String firstName;
    private String lastName;
    private String expiryDate;
    private String sex;
    private String birthDate;
    private String cardVersion;
    private String issueDate;

    /**
     * Parses the first track using the reader's existing fixed field offsets.
     *
     * @param stripe raw card tracks, separated by semicolons when present
     * @throws IllegalArgumentException when the first track cannot be parsed
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public HCMagneticStripe(String stripe) {

        if ((stripe == null) || (stripe.isEmpty())) {
            throw new IllegalArgumentException("Card number is null");
        }

        String[] tmp = stripe.split(";", -1);
        stripe = tmp[0];

        if (stripe.length() < 78 || stripe.length() > 79) {
            throw new IllegalArgumentException("Card number must contain 78 or 79 characters");
        }

        healthNumber = stripe.substring(8, 18);
        String[] names = stripe.substring(19, 45).split("/");
        if (names.length < 2) {
            throw new IllegalArgumentException("Card name must contain a surname/given-name separator");
        }
        lastName = names[0].trim();
        firstName = names[1].trim();

        birthDate = stripe.substring(54, 62);

        expiryDate = stripe.substring(46, 50);
        expiryDate = "20" + expiryDate;

        expiryDate = expiryDate + birthDate.substring(6, 8);

        sex = stripe.substring(53, 54);
        if (sex.equalsIgnoreCase("2")) {
            sex = "F";
        } else {
            sex = "M";
        }

        cardVersion = stripe.substring(62, 64).trim();

        issueDate = stripe.substring(69, 75);
        issueDate = "20" + issueDate;

    }

    public String getHealthNumber() {
        return healthNumber;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public String getExpiryDate() {
        return expiryDate;
    }

    public String getSex() {
        return sex;
    }

    public String getBirthDate() {
        return birthDate;
    }

    public String getCardVersion() {
        return cardVersion;
    }

    public String getIssueDate() {
        return issueDate;
    }
}