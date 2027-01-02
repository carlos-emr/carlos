/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Objects;

import jakarta.validation.constraints.AssertTrue;

import org.springframework.web.bind.annotation.BindParam;

import io.github.carlos_emr.carlos.commn.model.Lab;

/**
 * What staff typed about a laboratory report, without its tests.
 *
 * @param billingNo  of the provider who ordered it, whose name is in the next two
 * @param cc         who else gets the report
 * @param lastname   of the patient, as everything after it
 * @param testCount  how many tests the page showed when the form was sent; {@code null} if the sender does not say
 */
public record ManualLabForm(String labname, String accession, @BindParam("lab_req_date") String requestedOn,
                            String billingNo, String pLastname, String pFirstname, String cc, String lastname,
                            String firstname, String sex, String dob, String hin, String phone,
                            @BindParam("test_num") String testCount) {

    private static final String DAY = "yyyy-MM-dd";
    private static final String DAY_AND_TIME = "yyyy-MM-dd HH:mm";

    // FormValidator checks @AssertTrue properties alphabetically, so labReqDateValid runs before patientDobValid.
    /** @return {@code true} when {@code lab_req_date} parses strictly as {@code yyyy-MM-dd HH:mm} */
    @AssertTrue(message = "oscarMDS.createLab.validation.labReqDate")
    public boolean isLabReqDateValid() {
        return readDate(DAY_AND_TIME, requestedOn) != null;
    }

    /** @return {@code true} when {@code dob} parses strictly as {@code yyyy-MM-dd} */
    @AssertTrue(message = "oscarMDS.createLab.validation.dob")
    public boolean isPatientDobValid() {
        return readDate(DAY, dob) != null;
    }

    /**
     * Checks the numbered test rows read separately from the request and their count against {@code test_num}.
     *
     * @param tests in the order of the page
     * @return the keys of the texts that tell the user what to repair in the test rows
     */
    List<String> testProblems(List<ManualLabTestInput> tests) {
        if (tests.isEmpty()) {
            return List.of("oscarMDS.createLab.validation.requireTest");
        }
        if (testCount != null && !testCount.equals(Integer.toString(tests.size()))) {
            return List.of(ManualLabTestInput.INVALID);
        }
        return tests.stream().map(ManualLabTestInput::problem).filter(Objects::nonNull).findFirst()
                .map(List::of).orElse(List.of());
    }

    /** @param tests in the order of the page; the form must be valid and {@link #testProblems} must be empty */
    Lab toLab(List<ManualLabTestInput> tests) {
        Lab lab = new Lab();
        lab.setLabName(labname);
        lab.setAccession(accession);
        lab.setLabReqDate(readDate(DAY_AND_TIME, requestedOn));
        lab.setLastName(lastname);
        lab.setFirstName(firstname);
        lab.setHin(hin);
        lab.setSex(sex);
        lab.setDob(readDate(DAY, dob));
        lab.setPhone(phone);
        lab.setBillingNo(billingNo);
        lab.setProviderLastName(pLastname);
        lab.setProviderFirstName(pFirstname);
        lab.setCc(cc);
        tests.forEach(test -> lab.getTests().add(test.toLabTest()));
        return lab;
    }

    /** @return the moment, or {@code null} for a text that names none */
    static Date readDateAndTime(String text) {
        return readDate(DAY_AND_TIME, text);
    }

    private static Date readDate(String pattern, String text) {
        if (text == null) {
            return null;
        }
        SimpleDateFormat format = new SimpleDateFormat(pattern);
        // Otherwise 30 February is stored as 2 March.
        format.setLenient(false);
        ParsePosition pos = new ParsePosition(0);
        Date parsed = format.parse(text, pos);
        // Require the full input to be consumed so trailing text is rejected.
        return (parsed != null && pos.getErrorIndex() < 0 && pos.getIndex() == text.length()) ? parsed : null;
    }
}
