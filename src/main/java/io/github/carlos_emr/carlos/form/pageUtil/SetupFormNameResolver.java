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

package io.github.carlos_emr.carlos.form.pageUtil;

import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;

/**
 * Finds the form and the record that a request for {@code /form/SetupForm} or {@code /form/SubmitForm} names.
 *
 * <p>The name of a form is the ending of its table, its page and its definition file. Only the name that stands in
 * the address of a registered form is used, never the text of the request.</p>
 */
@Component
class SetupFormNameResolver {

    private static final Pattern FORM_NAME = Pattern.compile("\\w+");
    /** The address of the page as it is stored for a form. An imported clinic has it with its old ending. */
    private static final Pattern STORED_ADDRESS = Pattern.compile("(?:^|/)SetupForm(?:\\.do)?(?:[?&#]|$)");
    private static final Pattern STORED_NAME = Pattern.compile("(?:^|[?&])formName=(\\w+)(?:[&#]|$)");

    private final EncounterFormDao encounterFormDao;

    SetupFormNameResolver(EncounterFormDao encounterFormDao) {
        this.encounterFormDao = encounterFormDao;
    }

    /** @return the name as it is registered, or empty if no form of this kind has it */
    Optional<String> registeredName(String formName) {
        if (formName == null || !FORM_NAME.matcher(formName).matches()) {
            return Optional.empty();
        }
        return encounterFormDao.findByFormTable("form" + formName).stream()
                .map(EncounterForm::getFormValue).filter(Objects::nonNull)
                .filter(address -> STORED_ADDRESS.matcher(address).find())
                .map(STORED_NAME::matcher).filter(Matcher::find)
                .map(name -> name.group(1)).filter(formName::equals)
                .findFirst();
    }

    /**
     * The number of the record, {@code 0} for a new form. The two names of the parameter have to agree.
     *
     * @throws IllegalArgumentException if it is not a number, or if two different ones are sent
     */
    static String requireFormId(HttpServletRequest request) {
        String formId = null;
        for (String name : new String[]{"formId", "value(formId)"}) {
            String[] submitted = request.getParameterValues(name);
            if (submitted == null) continue;
            for (String value : submitted) {
                if (value == null || !value.matches("\\d{1,10}")) {
                    throw new IllegalArgumentException("Invalid form record");
                }
                String candidate = Integer.toString(Integer.parseInt(value));
                if (formId != null && !formId.equals(candidate)) {
                    throw new IllegalArgumentException("Conflicting form records");
                }
                formId = candidate;
            }
        }
        return formId == null ? "0" : formId;
    }
}
