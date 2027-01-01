/*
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
package io.github.carlos_emr.carlos.admin.service;

import java.security.SecureRandom;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.admin.web.ProviderRecordForm;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderArchive;
import io.github.carlos_emr.carlos.managers.ProviderNumberValidator;
import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;
import io.github.carlos_emr.carlos.phone.PhoneFormValidator;
import io.github.carlos_emr.carlos.phone.PhoneFormValue;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import io.github.carlos_emr.carlos.phone.PhoneRoute;
import io.github.carlos_emr.carlos.utility.IsoDates;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Checks a provider form before anything of it is stored: whether the administrator may touch this provider and these sites, the
 * number, the date of birth and the phone numbers.
 */
@Service
public class ProviderRecordValidator {

    static final List<String> PHONES_IN_COMMENTS = List.of("xml_p_pager", "xml_p_cell", "xml_p_phone2", "xml_p_fax");

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_NUMBER_ATTEMPTS = 20;
    private static final String EARLIEST_BIRTH = "1900-01-01";
    private static final int MAX_PROVIDER_ACTIVITY_LENGTH = 3;
    private static final String BAD_NUMBER = "admin.provider.msgNumberInvalid";
    private static final String BAD_BIRTH = "admin.provider.msgDobInvalid";
    private static final String BAD_ACTIVITY = "admin.provider.msgActivityInvalid";

    private final UserAdminTargetValidator targets;
    private final ProviderNumberValidator numbers;
    private final ProviderDao providers;

    public ProviderRecordValidator(UserAdminTargetValidator targets, ProviderNumberValidator numbers, ProviderDao providers) {
        this.targets = targets;
        this.numbers = numbers;
        this.providers = providers;
    }

    /** @throws SecurityException if the form names a site that is not one of the administrator's */
    public CheckedProviderRecord checkNew(LoggedInInfo user, ProviderRecordForm form) {
        requireSites(user, form);
        String number = CarlosProperties.getInstance().isProviderNoAuto() ? freeNumber()
                : numbers.isValid(form.provider_no()) ? form.provider_no() : null;
        return number == null ? CheckedProviderRecord.refused(BAD_NUMBER) : check(form, new Provider(number), false);
    }

    /** @throws SecurityException if the administrator may not change this provider, or the form names a site that is not theirs */
    public CheckedProviderRecord checkChange(LoggedInInfo user, ProviderRecordForm form) {
        String number = form.provider_no();
        if (!targets.mayAdministerProvider(user, number)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
        requireSites(user, form);
        Provider stored = numbers.isValidExisting(number) ? providers.getProvider(number) : null;
        // The database takes "007a" for "007A". Only the number as it is stored names the provider.
        return stored == null || !number.equals(stored.getProviderNo()) ? CheckedProviderRecord.refused(BAD_NUMBER)
                : check(form, stored, true);
    }

    private void requireSites(LoggedInInfo user, ProviderRecordForm form) {
        if (!targets.mayAssignSites(user, form.workingSites())) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
    }

    private String freeNumber() {
        for (int attempt = 0; attempt < MAX_NUMBER_ATTEMPTS; attempt++) {
            String candidate = Integer.toString(RANDOM.nextInt(100000, 1000000));
            if (numbers.isValid(candidate) && !providers.providerExists(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static CheckedProviderRecord check(ProviderRecordForm form, Provider provider, boolean stored) {
        if (form.provider_activity() != null && form.provider_activity().length() > MAX_PROVIDER_ACTIVITY_LENGTH) {
            return CheckedProviderRecord.refused(BAD_ACTIVITY);
        }
        String entered = StringUtils.trimToNull(form.dob());
        Date dateOfBirth = null;
        if (entered != null) {
            // Nobody changed what is stored. There are dates of the first century (0001-01-01 stands for "no date"), and
            // reading the text of one again would move it by the days between the two calendars.
            boolean unchanged = entered.equals(MyDateFormat.getMyStandardDate(provider.getDob()));
            dateOfBirth = unchanged ? provider.getDob() : dateOfBirth(entered);
            if (dateOfBirth == null) {
                return CheckedProviderRecord.refused(BAD_BIRTH);
            }
        }
        String comments = provider.getComments();
        PhoneFormResult phones = checkPhones(form, provider);
        if (phones.refused()) {
            return CheckedProviderRecord.refused(phones);
        }
        Map<String, String> elements = form.commentElements();
        boolean corrected = phones.serverFixes().stream().anyMatch(fix -> fix.field().equals("comments"));
        return new CheckedProviderRecord(null, phones, provider, stored ? historyOf(provider) : null, dateOfBirth,
                SxmlMisc.checkedProviderXml(elements, comments, phones.toStore(), false),
                corrected ? SxmlMisc.checkedProviderXml(elements, comments, phones.toStore(), true) : null);
    }

    /** The date, or {@code null} for what is none. A date field makes the year 0081 of 81 and takes it for a valid date. */
    private static Date dateOfBirth(String entered) {
        try {
            Date date = IsoDates.parseStrictDate(entered);
            return entered.compareTo(EARLIEST_BIRTH) < 0 ? null : date;
        } catch (ParseException notADate) {
            return null;
        }
    }

    private static PhoneFormResult checkPhones(ProviderRecordForm form, Provider provider) {
        String comments = provider.getComments();
        Map<String, String> elements = form.commentElements();
        List<PhoneFormValue> fields = new ArrayList<>();
        fields.add(value("phone", "phone", provider.getPhone(), form.phone()));
        fields.add(value("workphone", "work_phone", provider.getWorkPhone(), form.workphone()));
        for (String name : PHONES_IN_COMMENTS) {
            fields.add(value(name, name, SxmlMisc.getXmlContent(comments, name), elements.get(name)));
        }
        PhoneFormResult checked = PhoneFormValidator.check(fields, PhoneRoute.FORM, null);
        Map<String, String> unwritable = new LinkedHashMap<>();
        for (String name : PHONES_IN_COMMENTS) {
            if (checked.toStore().containsKey(name) && !SxmlMisc.canReplaceXmlText(comments, name)) {
                unwritable.put(name, "phone.error.providerXmlConflict");
            }
        }
        return unwritable.isEmpty() ? checked : new PhoneFormResult(Map.of(), unwritable, Map.of(), null, List.of());
    }

    private static PhoneFormValue value(String name, String field, String shown, String entered) {
        return new PhoneFormValue(PhoneFields.find("provider", field).orElseThrow(), name, entered != null, shown, entered, null,
                null, null, null, false);
    }

    /** The whole row as it was, with the phone numbers in the form in which people read them. */
    // FindSecBugs BEAN_PROPERTY_INJECTION: copies fixed JavaBean fields between trusted persisted Provider and ProviderArchive entities, never from HTTP request parameters.
    @SuppressFBWarnings(
            value = "BEAN_PROPERTY_INJECTION",
            justification = "Copies fixed JavaBean fields between trusted persisted Provider and ProviderArchive entities, never from HTTP request parameters")
    private static ProviderArchive historyOf(Provider provider) {
        ProviderArchive row = new ProviderArchive();
        BeanUtils.copyProperties(provider, row);
        row.setId(null);
        provider.copyPhoneHistory(row);
        String comments = provider.getComments();
        for (String name : PHONES_IN_COMMENTS) {
            String stored = SxmlMisc.getXmlContent(comments, "<" + name + ">", "</" + name + ">");
            if (PhoneNumber.isStoredShape(stored)) {
                comments = SxmlMisc.replaceXmlText(comments, name, PhoneColumn.historyValue(stored));
            }
        }
        row.setComments(comments);
        return row;
    }
}
