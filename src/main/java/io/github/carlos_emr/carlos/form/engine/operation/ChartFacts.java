/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import com.google.common.base.Supplier;
import com.google.common.base.Suppliers;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.model.ProviderExt;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderExtDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * Facts of the open chart, the user, the most responsible provider and the site. Text is stored text without surrounding
 * blanks; blank, unknown and unreadable values are missing. Each source is read at most once per call, and only when a
 * requested fact needs it.
 */
@Component
public class ChartFacts implements FactSource {
    private static final Set<String> HEALTH_CARD_PROVINCES =
            Set.of("AB", "BC", "MB", "NB", "NL", "NS", "NT", "NU", "ON", "PE", "QC", "SK", "YT");
    private static final Pattern BIRTH_PART = Pattern.compile("[0-9]{1,2}");

    private record Fact(ValueType type, Function<Reading, Object> value) { }

    private static final Map<String, Fact> FACTS = new HashMap<>();
    private static final Map<String, BiFunction<Reading, String, Object>> FAMILIES = Map.of(
            "patient.extension", (reading, key) -> reading.extensions.get().get(key),
            "site.setting", Reading::site,
            "site.settingList", Reading::siteList,
            "user.setting", Reading::preference);
    private static final Set<String> NUMBERS = Set.of("patient.hin", "patient.hinVersion", "patient.chartNo", "patient.email", "patient.phone", "patient.phoneExtension",
            "patient.phoneWork", "patient.phoneWorkExtension", "patient.phoneCell", "patient.familyDoctor.number", "patient.familyPhysician.number",
            "provider.number", "provider.ohipNumber", "provider.practitionerNumber", "provider.billingNumber", "provider.specialtyCode", "provider.phone", "provider.fax",
            "mrp.number", "mrp.ohipNumber", "mrp.practitionerNumber", "mrp.billingNumber", "mrp.specialtyCode", "mrp.phone", "mrp.fax",
            "clinic.phone", "clinic.fax", "clinic.code", "clinic.phones", "clinic.faxes", "appointment.number");

    static {
        fact("today", ValueType.DATE, reading -> reading.context.today());
        text("now.time", reading -> LocalTime.now(reading.context.zone()).format(DateTimeFormatter.ofPattern("HH:mm")));
        patient();
        person("provider", reading -> reading.user);
        person("mrp", reading -> reading.mrp);
        clinic();
        appointment("appointment.number", ValueType.TEXT, visit -> visit.getId().toString());
        appointment("appointment.date", ValueType.DATE, visit -> Row.day(visit.getAppointmentDate()));
        appointment("appointment.reason", ValueType.TEXT, Appointment::getReason);
        appointment("appointment.location", ValueType.TEXT, Appointment::getLocation);
        text("site.province", _ -> province(CarlosProperties.getInstance()));
    }

    private final SecurityInfoManager security;
    private final DemographicManager charts;
    private final DemographicExtDao extensions;
    private final ProviderDao providers;
    private final ProviderExtDao signatures;
    private final UserPropertyDAO preferences;
    private final ClinicDAO clinics;
    private final AppointmentManager appointments;
    private final SiteSettings settings;

    public ChartFacts(SecurityInfoManager security, DemographicManager charts, DemographicExtDao extensions, ProviderDao providers,
                      ProviderExtDao signatures, UserPropertyDAO preferences, ClinicDAO clinics, AppointmentManager appointments,
                      SiteSettings settings) {
        this.security = security;
        this.charts = charts;
        this.extensions = extensions;
        this.providers = providers;
        this.signatures = signatures;
        this.preferences = preferences;
        this.clinics = clinics;
        this.appointments = appointments;
        this.settings = settings;
    }

    @Override
    public ValueType type(String name) {
        return declared(name);
    }

    /** Type of a fact, or null when it does not exist or its setting is not readable. */
    static ValueType declared(String name) {
        var fact = FACTS.get(name);
        if (fact != null) return fact.type();
        var family = family(name);
        if (family == null || FactSource.isSetting(name) && !SiteSettings.isReadable(name.substring(family.length() + 1))) return null;
        return "site.settingList".equals(family) ? ValueType.TEXTS : ValueType.TEXT;
    }

    @Override
    public boolean isNumber(String name) {
        return declaredNumber(name);
    }

    /** Extensions and settings hold whatever a site has put there, also numbers. */
    static boolean declaredNumber(String name) {
        return NUMBERS.contains(name) || !FACTS.containsKey(name) && family(name) != null;
    }

    /** All facts. The name of a family ends with {@code <key>}. */
    static Set<String> names() {
        return Stream.concat(FACTS.keySet().stream(), FAMILIES.keySet().stream().map(family -> family + ".<key>")).collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public Map<String, Object> read(OperationContext context, Set<String> names) {
        var reading = new Reading(context);
        var values = new HashMap<String, Object>();
        for (var name : names) {
            if (type(name) == null) throw new IllegalArgumentException("Unknown fact " + name);
            var fact = FACTS.get(name);
            var family = fact == null ? family(name) : null;
            var value = fact != null ? fact.value().apply(reading) : FAMILIES.get(family).apply(reading, name.substring(family.length() + 1));
            if (value instanceof String text) value = Row.blankToNull(text);
            if (value != null) values.put(name, value);
        }
        return values;
    }

    private static String family(String name) {
        return FAMILIES.keySet().stream().filter(prefix -> name.startsWith(prefix + ".") && name.length() > prefix.length() + 1)
                .findFirst().orElse(null);
    }

    private static void fact(String name, ValueType type, Function<Reading, Object> value) {
        FACTS.put(name, new Fact(type, value));
    }

    private static void text(String name, Function<Reading, Object> value) {
        fact(name, ValueType.TEXT, value);
    }

    private static void patient(String name, Function<Demographic, String> value) {
        text("patient." + name, reading -> value.apply(reading.chart.get()));
    }

    private static void extension(String name, String key) {
        text("patient." + name, reading -> reading.extensions.get().get(key));
    }

    private static void patient() {
        patient("lastName", Demographic::getLastName);
        patient("firstName", Demographic::getFirstName);
        patient("middleNames", Demographic::getMiddleNames);
        patient("preferredName", Demographic::getPrefName);
        patient("aliases", Demographic::getAlias);
        patient("pronoun", Demographic::getPronoun);
        patient("title", Demographic::getTitle);
        patient("fullName", chart -> named(chart.getLastName(), chart.getFirstName()));
        patient("formattedName", Demographic::getFormattedName);
        fact("patient.birthDate", ValueType.DATE, reading -> birthDate(reading.chart.get()));
        patient("birthYear", Demographic::getYearOfBirth);
        patient("birthMonth", chart -> twoDigits(chart.getMonthOfBirth()));
        patient("birthDay", chart -> twoDigits(chart.getDateOfBirth()));
        text("patient.ageText", ChartFacts::ageText);
        patient("sex", Demographic::getSex);
        patient("gender", Demographic::getGender);
        patient("hin", Demographic::getHin);
        patient("hinVersion", Demographic::getVer);
        patient("hinType", Demographic::getHcType);
        patient("hinProvince", chart -> chart.getHcType() != null && HEALTH_CARD_PROVINCES.contains(chart.getHcType().strip())
                ? chart.getHcType() : null);
        patient("chartNo", Demographic::getChartNo);
        patient("rosterStatus", Demographic::getRosterStatus);
        patient("patientStatus", Demographic::getPatientStatus);
        patient("language", Demographic::getOfficialLanguage);
        patient("spokenLanguage", Demographic::getSpokenLanguage);
        patient("address", Demographic::getAddress);
        patient("city", Demographic::getCity);
        patient("province", Demographic::getProvince);
        patient("postal", Demographic::getPostal);
        patient("email", Demographic::getEmail);
        patient("phone", Demographic::getPhone);
        patient("phoneWork", Demographic::getPhone2);
        extension("phoneExtension", "hPhoneExt");
        extension("phoneWorkExtension", "wPhoneExt");
        extension("phoneCell", "demo_cell");
        // Two different people: the referring doctor (rd) and the enrolled family physician (fd) of the chart.
        patient("familyDoctor.name", Demographic::getFamilyDoctorName);
        patient("familyDoctor.lastName", Demographic::getFamilyDoctorLastName);
        patient("familyDoctor.firstName", Demographic::getFamilyDoctorFirstName);
        patient("familyDoctor.number", Demographic::getFamilyDoctorNumber);
        patient("familyPhysician.name", Demographic::getFamilyPhysicianFullName);
        patient("familyPhysician.lastName", Demographic::getFamilyPhysicianLastName);
        patient("familyPhysician.firstName", Demographic::getFamilyPhysicianFirstName);
        patient("familyPhysician.number", Demographic::getFamilyPhysicianNumber);
    }

    private static void person(String role, Function<Reading, Supplier<Person>> person) {
        Map<String, Function<Person, String>> values = Map.ofEntries(
                Map.entry("lastName", who -> who.provider().getLastName()),
                Map.entry("firstName", who -> who.provider().getFirstName()),
                Map.entry("formattedName", who -> named(who.provider().getLastName(), who.provider().getFirstName())),
                Map.entry("number", who -> who.provider().getProviderNo()),
                Map.entry("ohipNumber", who -> who.provider().getOhipNo()),
                Map.entry("practitionerNumber", who -> who.provider().getPractitionerNo()),
                Map.entry("specialty", who -> who.provider().getSpecialty()),
                Map.entry("specialtyCode", who -> SxmlMisc.getXmlContent(who.provider().getComments(), "xml_p_specialty_code")),
                Map.entry("billingNumber", who -> who.provider().getBillingNo()),
                Map.entry("title", who -> who.provider().getTitle()),
                Map.entry("phone", who -> first(who.preferences().get().get("rxPhone"), who.provider().getWorkPhone())),
                Map.entry("fax", who -> first(who.preferences().get().get("faxnumber"),
                        SxmlMisc.getXmlContent(who.provider().getComments(), "xml_p_fax"))),
                Map.entry("signature", who -> who.signature().get()));
        values.forEach((name, value) -> text(role + "." + name, reading -> {
            var who = person.apply(reading).get();
            return who == null ? null : value.apply(who);
        }));
    }

    private static void clinic() {
        Map<String, Function<Clinic, String>> values = Map.of("name", Clinic::getClinicName, "address", Clinic::getClinicAddress,
                "city", Clinic::getClinicCity, "province", Clinic::getClinicProvince, "postal", Clinic::getClinicPostal,
                "phone", Clinic::getClinicPhone, "fax", Clinic::getClinicFax, "code", Clinic::getClinicLocationCode);
        values.forEach((name, value) -> text("clinic." + name, reading -> reading.clinic.get() == null ? null : value.apply(reading.clinic.get())));
        fact("clinic.phones", ValueType.TEXTS, reading -> reading.clinic.get() == null ? null : listed(reading.clinic.get().getClinicDelimPhone()));
        fact("clinic.faxes", ValueType.TEXTS, reading -> reading.clinic.get() == null ? null : listed(reading.clinic.get().getClinicDelimFax()));
    }

    private static void appointment(String name, ValueType type, Function<Appointment, Object> value) {
        fact(name, type, reading -> reading.appointment.get() == null ? null : value.apply(reading.appointment.get()));
    }

    /** Entries of a list that the clinic settings page separates with a vertical line, or null when there is none. */
    private static List<String> listed(String text) {
        var entries = text == null ? List.<String>of() : Arrays.stream(text.split("\\|")).map(String::strip).filter(part -> !part.isEmpty()).toList();
        return entries.isEmpty() ? null : entries;
    }

    private static String first(String preferred, String otherwise) {
        return Row.blankToNull(preferred) == null ? otherwise : preferred;
    }

    /** {@code Last, First}, or the one part that is known. */
    static String named(String last, String first) {
        var family = Row.blankToNull(last);
        var given = Row.blankToNull(first);
        return family == null ? given : given == null ? family : family + ", " + given;
    }

    private static String twoDigits(String part) {
        var text = Row.blankToNull(part);
        return text != null && BIRTH_PART.matcher(text).matches() ? "0".repeat(2 - text.length()) + text : text;
    }

    /** The stored birth date when it is a complete calendar date. Placeholder years are not dates. */
    static LocalDate birthDate(Demographic chart) {
        try {
            var date = LocalDate.of(Integer.parseInt(chart.getYearOfBirth().strip()), Integer.parseInt(chart.getMonthOfBirth().strip()),
                    Integer.parseInt(chart.getDateOfBirth().strip()));
            return date.getYear() < 1000 || date.getYear() > 9999 ? null : date;
        } catch (NullPointerException | NumberFormatException | DateTimeException _) {
            return null;
        }
    }

    /** Age in the words that the chart uses, in the language of the user. Missing when the birth date is incomplete or in the future. */
    private static String ageText(Reading reading) {
        var born = birthDate(reading.chart.get());
        if (born == null || born.isAfter(reading.context.today())) return null;
        return UtilDateUtilities.calcAgeAtDate(Row.stored(born), Row.stored(reading.context.today()), reading.context.user().getLocale());
    }

    static String province(CarlosProperties site) {
        var region = Row.blankToNull(site.getProperty("billregion"));
        return region == null ? null : region.toUpperCase(java.util.Locale.ROOT);
    }

    private record Person(Provider provider, Supplier<Map<String, String>> preferences, Supplier<String> signature) { }

    /** Sources of one call. */
    private final class Reading {
        private final OperationContext context;
        private final Supplier<Demographic> chart = Suppliers.memoize(this::chart);
        private final Supplier<Map<String, String>> extensions = Suppliers.memoize(this::extensions);
        private final Supplier<Person> user;
        private final Supplier<Person> mrp = Suppliers.memoize(() -> person(chart.get().getProviderNo()));
        private final Supplier<Clinic> clinic = Suppliers.memoize(clinics::getClinic);
        private final Supplier<Appointment> appointment = Suppliers.memoize(this::appointment);

        private Reading(OperationContext context) {
            this.context = context;
            user = Suppliers.memoize(() -> person(context.user().getLoggedInProviderNo()));
        }

        private String site(String key) {
            return settings.site(key);
        }

        private String preference(String key) {
            return settings.user(context.user().getLoggedInProviderNo(), key);
        }

        private List<String> siteList(String key) {
            var entries = settings.list(key);
            return entries.isEmpty() ? null : entries;
        }

        private Demographic chart() {
            PatientRecordAccess.require(security, context.user(), Integer.toString(context.demographicNo()), "_demographic", "r");
            var found = charts.getDemographic(context.user(), context.demographicNo());
            if (found == null || !Integer.valueOf(context.demographicNo()).equals(found.getDemographicNo())) {
                throw new IllegalStateException("Chart is not available");
            }
            return found;
        }

        private Map<String, String> extensions() {
            return ChartFacts.this.extensions.getAllValuesForDemo(chart.get().getDemographicNo());
        }

        private Person person(String number) {
            var provider = Row.blankToNull(number) == null ? null : providers.getProvider(number.strip());
            return provider == null ? null : new Person(provider,
                    Suppliers.memoize(() -> preferences.getProviderPropertiesByNames(provider.getProviderNo(), List.of("rxPhone", "faxnumber"))),
                    Suppliers.memoize(() -> signature(signatures.find(provider.getProviderNo()))));
        }

        private static String signature(ProviderExt stored) {
            return stored == null ? null : stored.getSignature();
        }

        /** The visit that the form was opened from, if it belongs to this patient and the user may see appointments. */
        private Appointment appointment() {
            if (context.appointmentNo() == null || context.appointmentNo() <= 0
                    || !security.hasPrivilege(context.user(), "_appointment", "r", context.demographicNo())) return null;
            var visit = appointments.getAppointment(context.user(), context.appointmentNo());
            return visit != null && visit.getDemographicNo() == context.demographicNo() ? visit : null;
        }
    }
}
