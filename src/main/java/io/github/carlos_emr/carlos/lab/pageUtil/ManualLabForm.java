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

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;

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

    /** @return the keys of the texts that tell the user what to repair */
    List<String> problems(List<ManualLabTestInput> tests) {
        List<String> problems = new ArrayList<>();
        if (readDate(DAY_AND_TIME, requestedOn) == null) {
            problems.add("oscarMDS.createLab.validation.labReqDate");
        }
        if (readDate(DAY, dob) == null) {
            problems.add("oscarMDS.createLab.validation.dob");
        }
        if (tests.isEmpty()) {
            problems.add("oscarMDS.createLab.validation.requireTest");
        } else if (testCount != null && !testCount.equals(Integer.toString(tests.size()))) {
            problems.add(ManualLabTestInput.INVALID);
        } else {
            tests.stream().map(ManualLabTestInput::problem).filter(Objects::nonNull).findFirst()
                    .ifPresent(problems::add);
        }
        return problems;
    }

    /** @param tests in the order of the page; neither they nor the form may have {@link #problems} */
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
        SimpleDateFormat format = new SimpleDateFormat(pattern);
        // Otherwise 30 February is stored as 2 March.
        format.setLenient(false);
        try {
            return text == null ? null : format.parse(text);
        } catch (ParseException unreadable) {
            return null;
        }
    }
}
