/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.encounter.display.EchartHeaderViewModel;
import io.github.carlos_emr.carlos.encounter.display.EchartHeaderViewModel.Phone;
import io.github.carlos_emr.carlos.encounter.display.EchartHeaderViewModel.PhoneKind;
import io.github.carlos_emr.carlos.encounter.display.EchartHeaderViewModelAssembler;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The values of the patient details a ChartSpace layout places in its header (#4349): what OSCAR
 * 19's eChart header shows, and more of the patient's record (address, city, roster status...).
 *
 * <p>Only the items the layout places are built, so the page carries no more of the record than it
 * shows. The caller has already checked the provider may read this patient ({@code _demographic r},
 * through {@code DemographicManager}). Values are plain text the page writes as text; a link is a
 * {@code tel:} or {@code mailto:} URI, given only where the legacy header gives one: a phone when the
 * provider's "phone numbers as links" setting is on, an email when the patient consented to email.</p>
 *
 * <p>Unlike the legacy header, the provider's eChart settings that hide the HIN, date of birth or
 * email do not apply here: in ChartSpace a provider shows those by placing the item, and leaves
 * them out by not placing it. The phone item keeps the legacy header's choice of numbers.</p>
 *
 * @since 2026-12-08
 */
@Service
public class ChartSpaceHeaderViewModelAssembler {

    /**
     * One detail's value.
     *
     * @param text the value as recorded, never markup
     * @param href a {@code tel:} or {@code mailto:} link, or empty
     */
    public record Value(String text, String href) {
        public Value {
            text = text == null ? "" : text;
            href = href == null ? "" : href;
        }
    }

    private final EchartHeaderViewModelAssembler legacyHeader;

    @Autowired
    public ChartSpaceHeaderViewModelAssembler(EchartHeaderViewModelAssembler legacyHeader) {
        this.legacyHeader = legacyHeader;
    }

    /**
     * @param viewerProviderNo the logged-in provider
     * @param patient          the patient, loaded with its extensions, MRP and next appointment
     *                         ({@code DemographicManager#getDemographicWithExt})
     * @param preferences      the provider's eChart settings (phone choice and phone links)
     * @param locale           the display locale, for the age
     * @param header           the layout's header rows
     * @return the value of each patient detail the header places, by item id, in header order; a
     *         detail the record does not have is left out, and the page shows nothing for it
     */
    public Map<String, Value> assemble(String viewerProviderNo, Demographic patient, EchartDisplayPreferences preferences,
                                       Locale locale, List<List<String>> header) {
        List<ChartSpaceHeaderItem> placed = header.stream().flatMap(Collection::stream).distinct()
                .map(ChartSpaceHeaderItem::fromId).flatMap(java.util.Optional::stream)
                .filter(item -> item.kind() == ChartSpaceHeaderItem.Kind.PATIENT).toList();
        Map<String, Value> values = new LinkedHashMap<>();
        if (placed.isEmpty()) {
            return values;
        }
        EchartHeaderViewModel legacy = legacyHeader.assemble(viewerProviderNo, patient, preferences, locale);
        boolean telLinks = preferences.phoneTelLinks();
        for (ChartSpaceHeaderItem item : placed) {
            Value value = switch (item) {
                case NAME -> text(patient.getFullName());
                case AGE -> text(age(patient, locale));
                case DATE_OF_BIRTH -> text(patient.getBirthDayAsString());
                case SEX -> text(patient.getSex());
                case GENDER -> text(patient.getGender());
                case PRONOUN -> text(patient.getPronoun());
                case HIN -> text(StringUtils.normalizeSpace(StringUtils.trimToEmpty(patient.getHin()) + " "
                        + (StringUtils.isBlank(patient.getHin()) ? "" : StringUtils.trimToEmpty(patient.getVer()))));
                case PHONE -> phones(legacy.phones(), telLinks);
                case CELL_PHONE -> phone(PhoneKind.CELL, patient.getCellPhone(), telLinks);
                case HOME_PHONE -> phone(PhoneKind.HOME, patient.getPhone(), telLinks);
                case WORK_PHONE -> phone(PhoneKind.WORK, patient.getPhone2(), telLinks);
                case EMAIL -> email(patient);
                case ADDRESS -> text(patient.getAddress());
                case CITY -> text(patient.getCity());
                case PROVINCE -> text(patient.getProvince());
                case POSTAL -> text(patient.getPostal());
                case MRP -> text(legacy.mrpName());
                case NEXT_APPOINTMENT -> text(legacy.nextAppointment());
                case ROSTER_STATUS -> text(patient.getRosterStatus());
                case PATIENT_STATUS -> text(patient.getPatientStatus());
                case CHART_NO -> text(patient.getChartNo());
                case LANGUAGE -> text(patient.getOfficialLanguage());
                default -> null;
            };
            if (value != null && !value.text().isEmpty()) {
                values.put(item.id(), value);
            }
        }
        return values;
    }

    /**
     * The patient's age, as the ChartSpace page has always shown it. {@code getAgeAsOf} takes an empty
     * year of birth as 1900, which would show an age of about 126 years, so an age is only given when
     * a year of birth is recorded.
     */
    static String age(Demographic patient, Locale locale) {
        String yearOfBirth = patient.getYearOfBirth();
        return yearOfBirth == null || yearOfBirth.isBlank() ? "" : patient.getAgeAsOf(new Date(), locale);
    }

    private static Value text(String text) {
        return new Value(StringUtils.normalizeSpace(StringUtils.trimToEmpty(text)), "");
    }

    private static Value phone(PhoneKind kind, String number, boolean telLinks) {
        String recorded = StringUtils.trimToEmpty(number);
        if (recorded.isEmpty()) {
            return null;
        }
        return new Value(recorded, telLinks ? new Phone(kind, recorded, null, "").telHref() : "");
    }

    /** The legacy header's numbers, in its order; a link only for a single number. */
    private static Value phones(List<Phone> phones, boolean telLinks) {
        if (phones.isEmpty()) {
            return null;
        }
        String text = phones.stream().map(Phone::number).collect(Collectors.joining(" · "));
        return new Value(text, telLinks && phones.size() == 1 ? phones.get(0).telHref() : "");
    }

    /** The email, as a link only when the patient consented to email for their care, as on the legacy header. */
    private static Value email(Demographic patient) {
        String email = StringUtils.trimToEmpty(patient.getEmail());
        if (email.isEmpty()) {
            return null;
        }
        boolean consented = Boolean.TRUE.equals(patient.getConsentToUseEmailForCare());
        return new Value(email, consented ? EchartHeaderViewModel.mailto(email) : "");
    }

    /** The values as the page reads them: one JSON object of item id to {text, href}. */
    static Map<String, Map<String, String>> asJson(Map<String, Value> values) {
        return values.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
                entry -> Map.of("text", entry.getValue().text(), "href", entry.getValue().href()),
                (a, b) -> a, LinkedHashMap::new));
    }
}
