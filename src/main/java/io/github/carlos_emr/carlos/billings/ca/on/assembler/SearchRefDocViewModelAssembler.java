/**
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.SearchRefDocViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.web.ReferralDoctorSearchForm;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Prepares the window with the referral doctors. A click on a doctor fills the fields of the calling page.
 *
 * @since 2026-04-13
 */
@Service
public class SearchRefDocViewModelAssembler {

    /** A field of the calling page. Its name may have dots, for example {@code pref.default_dx_code}. */
    private static final Pattern PATH_PATTERN = Pattern.compile(
            "^document\\.forms\\[(\\d+)\\]\\.elements\\['([a-zA-Z0-9_.]+)'\\]\\.value$");

    private final ProfessionalSpecialistDao professionalSpecialistDao;

    public SearchRefDocViewModelAssembler(ProfessionalSpecialistDao professionalSpecialistDao) {
        this.professionalSpecialistDao = professionalSpecialistDao;
    }

    public SearchRefDocViewModel assemble(ReferralDoctorSearchForm form) {
        SearchRefDocViewModel.JsPath second = extractJsPath(form.param2(), "param2");
        List<SearchRefDocViewModel.SpecialistEntry> specialists = new ArrayList<>();
        for (ProfessionalSpecialist sp : find(form.keyword(), form.searchMode())) {
            String referralNo = nullToEmpty(sp.getReferralNo());
            String surname = nullToEmpty(sp.getLastName());
            String givenName = nullToEmpty(sp.getFirstName());
            String specialty = nullToEmpty(sp.getSpecialtyType());
            String phone = nullToEmpty(sp.getPhoneNumber());
            String fax = nullToEmpty(sp.getFaxNumber());
            String toNameField = "Dr. " + givenName + " " + surname;
            String address = nullToEmpty(sp.getStreetAddress());

            String onClick;
            if (second.isPresent()) {
                onClick = "typeInData2(" + jsLit(referralNo) + "," + jsLit(surname + "," + givenName) + ")";
            } else {
                onClick = "typeInData3("
                        + jsLit(referralNo) + ", "
                        + jsLit(toNameField) + ", "
                        + jsLit(address) + ", "
                        + jsLit(phone) + ", "
                        + jsLit(fax) + ")";
            }

            specialists.add(new SearchRefDocViewModel.SpecialistEntry(
                    referralNo, surname, givenName, specialty, phone, fax, address, onClick));
        }

        return SearchRefDocViewModel.builder()
                .keyword(nullToEmpty(form.keyword()))
                .fld1(extractJsPath(form.param(), "param"))
                .fld2(second)
                .fld3(extractJsPath(form.toname(), "toname"))
                .fld4(extractJsPath(form.toaddress1(), "toaddress1"))
                .fld5(extractJsPath(form.tophone(), "tophone"))
                .fld6(extractJsPath(form.tofax(), "tofax"))
                .specialists(specialists)
                .build();
    }

    private List<ProfessionalSpecialist> find(String keyword, String searchMode) {
        if (keyword == null) {
            return professionalSpecialistDao.findAll();
        }
        List<ProfessionalSpecialist> found = switch (StringUtils.defaultString(searchMode, "search_name")) {
            case "search_name" -> findByName(keyword);
            case "specialty" -> professionalSpecialistDao.findBySpecialty(keyword);
            case "referral_no" -> professionalSpecialistDao.findByReferralNo(keyword);
            default -> List.of();
        };
        return found == null ? List.of() : found;
    }

    /** The last name, or the last name, a comma and the first name. */
    private List<ProfessionalSpecialist> findByName(String keyword) {
        String[] names = keyword.split(",\\p{Space}*", 2);
        return names.length > 1 ? professionalSpecialistDao.findByFullName(names[0], names[1])
                : professionalSpecialistDao.findByLastName(names[0]);
    }

    /** Builds a JS string literal; the JSP HTML-attribute-encodes the complete handler once. */
    private static String jsLit(String s) {
        return "'" + SafeEncode.forJavaScript(s) + "'";
    }

    /** The place of the field, or an empty one if the value names no field. */
    private static SearchRefDocViewModel.JsPath extractJsPath(String value, String parameter) {
        if (StringUtils.isEmpty(value)) {
            return new SearchRefDocViewModel.JsPath(null, null);
        }
        Matcher m = PATH_PATTERN.matcher(value);
        if (m.matches()) {
            return new SearchRefDocViewModel.JsPath(m.group(1), m.group(2));
        }
        MiscUtils.getLogger().warn("searchRefDoc: parameter {} names no field of a form: {}", () -> parameter,
                () -> LogSafe.sanitize(StringUtils.truncate(value, 120)));
        return new SearchRefDocViewModel.JsPath(null, null);
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
