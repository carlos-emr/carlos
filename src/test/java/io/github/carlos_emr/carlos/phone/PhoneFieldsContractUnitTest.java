/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.phone.PhoneField.Category;
import io.github.carlos_emr.carlos.phone.PhoneField.Store;
import jakarta.persistence.Entity;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The field list against the physical schema contracts and the spec's scope table.
 *
 * <p>The name scan is deliberately wide: every column whose name looks like a phone must have
 * been looked at and given a category, so a new phone column cannot arrive unclassified. Its
 * false positives ({@code formSF36.Q6Moderately}, {@code site.siteLogoId}) are listed as
 * {@link Category#NOT_A_PHONE}; the stores a name scan cannot see (key/value rows, the XML
 * inside {@code provider.comments}) are listed by hand.
 */
@Tag("unit")
@DisplayName("Phone field list")
class PhoneFieldsContractUnitTest {

    private static final Pattern PHONE_LIKE = Pattern.compile("(?i)phone|fax|tel|cell|pager|mobile|number|area");

    private static final String PATIENT_NOTES = "demographicExt.value[phoneComment]";

    /**
     * The spec's "Scope: which fields" table, row by row and in its order: where, kind, store,
     * notes target ({@code -} for none), label and entity classes. 46 fields in 14 tables;
     * {@code phone_preference} is a setting and is not among them.
     */
    private static final List<String> SCOPE_TABLE = List.of(
            "demographic.phone | PATIENT_PHONE | COLUMN | " + PATIENT_NOTES + " | Home phone | Demographic",
            "demographic.phone2 | PATIENT_PHONE | COLUMN | " + PATIENT_NOTES + " | Work phone | Demographic",
            "demographicExt.value[demo_cell] | PATIENT_PHONE | KEY_VALUE | " + PATIENT_NOTES
                    + " | Cell phone | DemographicExt",
            "demographicExt.value[hPhoneExt] | EXTENSION | KEY_VALUE | " + PATIENT_NOTES
                    + " | Home phone extension | DemographicExt",
            "demographicExt.value[wPhoneExt] | EXTENSION | KEY_VALUE | " + PATIENT_NOTES
                    + " | Work phone extension | DemographicExt",
            "provider.phone | PHONE | COLUMN | - | Phone | Provider, ProviderData, SecProvider",
            "provider.work_phone | PHONE | COLUMN | - | Work phone | Provider, ProviderData, SecProvider",
            "provider.comments<xml_p_pager> | PHONE | XML_TAG | - | Pager | Provider, ProviderData, SecProvider",
            "provider.comments<xml_p_cell> | PHONE | XML_TAG | - | Cell phone | Provider, ProviderData, SecProvider",
            "provider.comments<xml_p_phone2> | PHONE | XML_TAG | - | Other phone | Provider, ProviderData, SecProvider",
            "provider.comments<xml_p_fax> | FAX | XML_TAG | - | Fax | Provider, ProviderData, SecProvider",
            "property.value[rxPhone] | PHONE | KEY_VALUE | - | Prescription phone | Property, UserProperty",
            "property.value[faxnumber] | FAX | KEY_VALUE | - | Prescription fax | Property, UserProperty",
            "property.value[appointmentCardPhone] | PHONE | KEY_VALUE | - | Appointment card phone | Property, UserProperty",
            "property.value[appointmentCardFax] | FAX | KEY_VALUE | - | Appointment card fax | Property, UserProperty",
            "property.value[pref.fax] | FAX | KEY_VALUE | - | Fax | Property, UserProperty",
            "property.value[APPT_CARD_PHONE] | PHONE | KEY_VALUE | - | Appointment card phone | Property, UserProperty",
            "property.value[APPT_CARD_FAX] | FAX | KEY_VALUE | - | Appointment card fax | Property, UserProperty",
            "clinic.clinic_phone | PHONE | COLUMN | - | Phone | Clinic",
            "clinic.clinic_fax | FAX | COLUMN | - | Fax | Clinic",
            "clinic.clinic_delim_phone | PHONE | DELIMITED_LIST | - | Other phones | Clinic",
            "clinic.clinic_delim_fax | FAX | DELIMITED_LIST | - | Other faxes | Clinic",
            "site.phone | PHONE | COLUMN | - | Phone | Site",
            "site.fax | FAX | COLUMN | - | Fax | Site",
            "Contact.residencePhone | PHONE | COLUMN | Contact.note | Residence phone | Contact, ProfessionalContact",
            "Contact.cellPhone | PHONE | COLUMN | Contact.note | Cell phone | Contact, ProfessionalContact",
            "Contact.workPhone | PHONE | COLUMN | Contact.note | Work phone | Contact, ProfessionalContact",
            "Contact.fax | FAX | COLUMN | Contact.note | Fax | Contact, ProfessionalContact",
            "Contact.workPhoneExtension | EXTENSION | COLUMN | Contact.note | Work phone extension"
                    + " | Contact, ProfessionalContact",
            "professionalSpecialists.phone | PHONE | COLUMN | professionalSpecialists.annotation | Phone"
                    + " | ProfessionalSpecialist",
            "professionalSpecialists.fax | FAX | COLUMN | professionalSpecialists.annotation | Fax"
                    + " | ProfessionalSpecialist",
            "professionalSpecialists.privatePhoneNumber | PHONE | COLUMN | professionalSpecialists.annotation"
                    + " | Private phone | ProfessionalSpecialist",
            "professionalSpecialists.cellPhoneNumber | PHONE | COLUMN | professionalSpecialists.annotation"
                    + " | Cell phone | ProfessionalSpecialist",
            "professionalSpecialists.pagerNumber | PHONE | COLUMN | professionalSpecialists.annotation"
                    + " | Pager | ProfessionalSpecialist",
            "pharmacyInfo.phone1 | PHONE | COLUMN | pharmacyInfo.notes | Phone 1 | PharmacyInfo",
            "pharmacyInfo.phone2 | PHONE | COLUMN | pharmacyInfo.notes | Phone 2 | PharmacyInfo",
            "pharmacyInfo.fax | FAX | COLUMN | pharmacyInfo.notes | Fax | PharmacyInfo",
            "billingreferral.phone | PHONE | COLUMN | - | Phone | Billingreferral",
            "billingreferral.fax | FAX | COLUMN | - | Fax | Billingreferral",
            "billing_on_3rdPartyAddress.telephone | PHONE | COLUMN | - | Phone | Billing3rdPartyAddress",
            "billing_on_3rdPartyAddress.fax | FAX | COLUMN | - | Fax | Billing3rdPartyAddress",
            "Institution.phone | PHONE | COLUMN | Institution.annotation | Phone | Institution",
            "Institution.fax | FAX | COLUMN | Institution.annotation | Fax | Institution");

    @Test
    @DisplayName("every column whose name looks like a phone is classified, in both contracts")
    void shouldClassifyEveryPhoneLikeColumn_inBothSchemaContracts() throws IOException {
        Set<String> missing = new TreeSet<>();
        int seen = 0;
        for (Map.Entry<String, Map<String, Map<String, String>>> contract : PhonePolicySupport.contracts().entrySet()) {
            for (Map.Entry<String, Map<String, String>> table : contract.getValue().entrySet()) {
                for (String column : table.getValue().keySet()) {
                    if (PHONE_LIKE.matcher(column).find()) {
                        seen++;
                        if (!listsColumn(table.getKey(), column)) {
                            missing.add(table.getKey() + "." + column + " (" + contract.getKey() + ")");
                        }
                    }
                }
            }
        }
        // A scan that matched nothing would prove nothing.
        assertThat(seen).as("phone-like columns found in the contracts").isGreaterThan(100);
        assertThat(missing)
                .as("columns whose name looks like a phone but that PhoneFields does not classify;"
                        + " add each to PhoneFields with its category")
                .isEmpty();
    }

    @Test
    @DisplayName("the contact fields are exactly the spec's scope table")
    void shouldListExactlyTheSpecsContactFields_forTypeContract() {
        List<String> actual = new ArrayList<>();
        for (PhoneField field : PhoneFields.contact()) {
            actual.add(row(field));
        }
        assertThat(actual).containsExactlyElementsOf(SCOPE_TABLE);
        assertThat(actual).hasSize(43);
        assertThat(PhoneFields.contact().stream().map(PhoneField::table).distinct()).hasSize(12);
        assertThat(PhoneFields.contact()).allSatisfy(f -> assertThat(f.category()).isEqualTo(Category.CONTACT));
    }

    @Test
    @DisplayName("a record column CARLOS fills from a contact field is at least 40 wide, or still pending")
    void shouldRequireWidth40_forRecordColumnsFilledFromAContactField() throws IOException {
        List<String> pending = PhonePolicySupport.section(PhonePolicySupport.MAPPING_PENDING, "widths");
        assertThat(new HashSet<>(pending)).as("no duplicate lines in [widths]").hasSameSizeAs(pending);
        Set<String> narrow = new TreeSet<>();
        Set<String> checked = new HashSet<>();
        for (PhoneField field : PhoneFields.all()) {
            if (field.category() != Category.RECORD || !field.filledFromContact()) {
                continue;
            }
            String where = field.table() + "." + field.column();
            checked.add(where);
            for (String province : PhonePolicySupport.PROVINCES) {
                var type = PhonePolicySupport.columnType(province, field.table(), field.column());
                if (type.isPresent() && PhonePolicySupport.width(type.get()) < 40) {
                    narrow.add(where);
                }
            }
        }
        Set<String> unlisted = new TreeSet<>(narrow);
        pending.forEach(unlisted::remove);
        assertThat(unlisted)
                .as("record columns filled from a contact field that are narrower than 40 and not in"
                        + " [widths] of %s", PhonePolicySupport.MAPPING_PENDING)
                .isEmpty();
        Set<String> stale = new TreeSet<>();
        for (String line : pending) {
            if (!checked.contains(line) || !narrow.contains(line)) {
                stale.add(line);
            }
        }
        assertThat(stale)
                .as("[widths] lines that are wide enough now, or name no record column filled from a"
                        + " contact field; remove them (the section only shrinks)")
                .isEmpty();
    }

    @Test
    @DisplayName("every listed column exists in at least one contract")
    void shouldNameOnlyExistingColumns_inASchemaContract() throws IOException {
        Set<String> unknown = new TreeSet<>();
        for (PhoneField field : PhoneFields.all()) {
            boolean found = false;
            for (String province : PhonePolicySupport.PROVINCES) {
                found |= PhonePolicySupport.columnType(province, field.table(), field.column()).isPresent();
            }
            if (!found) {
                unknown.add(field.table() + "." + field.column());
            }
        }
        assertThat(unknown).as("PhoneFields entries whose column is in neither contract").isEmpty();
    }

    @Test
    @DisplayName("each field is listed once and its entity classes are JPA entities")
    void shouldNameEachFieldOnce_withLoadableEntityClasses() {
        Set<String> seen = new HashSet<>();
        for (PhoneField field : PhoneFields.all()) {
            assertThat(seen.add(where(field))).as("listed once: %s", where(field)).isTrue();
            for (String name : field.entityClasses()) {
                assertThat(PhonePolicySupport.entityClass(name).isAnnotationPresent(Entity.class))
                        .as("%s is an @Entity", name).isTrue();
            }
        }
    }

    @Test
    @DisplayName("the Java length constants equal the widened columns they guard, in both contracts")
    void shouldMatchPhoneLengthConstants_toTheContractWidths() throws IOException {
        Map<String, Integer> constants = Map.of(
                "demographic.phone", io.github.carlos_emr.carlos.commn.model.Demographic.PHONE_MAX_LENGTH,
                "demographic.phone2", io.github.carlos_emr.carlos.commn.model.Demographic.PHONE_MAX_LENGTH,
                "pharmacyInfo.phone1", io.github.carlos_emr.carlos.commn.model.PharmacyInfo.PHONE_MAX_LENGTH,
                "pharmacyInfo.phone2", io.github.carlos_emr.carlos.commn.model.PharmacyInfo.PHONE_MAX_LENGTH,
                "pharmacyInfo.fax", io.github.carlos_emr.carlos.commn.model.PharmacyInfo.PHONE_MAX_LENGTH);
        for (String province : PhonePolicySupport.PROVINCES) {
            for (Map.Entry<String, Integer> constant : constants.entrySet()) {
                String[] column = constant.getKey().split("\\.");
                assertThat(PhonePolicySupport.columnType(province, column[0], column[1]))
                        .as("%s in %s", constant.getKey(), province).get()
                        .extracting(PhonePolicySupport::width).isEqualTo(constant.getValue());
            }
        }
    }

    @Test
    @DisplayName("find and isContactKey answer for columns, keys and XML tags")
    void shouldFindFields_byColumnKeyOrTag() {
        assertThat(PhoneFields.find("demographic", "phone2")).get()
                .extracting(PhoneField::kind).isEqualTo(PhoneFieldKind.PATIENT_PHONE);
        assertThat(PhoneFields.find("demographicExt", "demo_cell")).get()
                .extracting(PhoneField::store).isEqualTo(Store.KEY_VALUE);
        assertThat(PhoneFields.find("provider", "xml_p_fax")).get()
                .extracting(PhoneField::kind).isEqualTo(PhoneFieldKind.FAX);
        assertThat(PhoneFields.find("formSF36", "Q6Moderately")).get()
                .extracting(PhoneField::category).isEqualTo(Category.NOT_A_PHONE);
        assertThat(PhoneFields.find("formRourke2009", "p4_retellsStoryNo")).get()
                .extracting(PhoneField::category).isEqualTo(Category.NOT_A_PHONE);
        assertThat(PhoneFields.find("demographic", "last_name")).isEmpty();
        assertThat(PhoneFields.find("demographicExt", "phone_preference")).get()
                .extracting(PhoneField::category).isEqualTo(Category.SETTING);
        assertThat(PhoneFields.find("fax_config", "faxNumber")).get()
                .extracting(PhoneField::category).isEqualTo(Category.PROTOCOL);

        assertThat(PhoneFields.isContactKey("demographicExt", "demo_cell")).isTrue();
        assertThat(PhoneFields.isContactKey("demographicExt", "hPhoneExt")).isTrue();
        assertThat(PhoneFields.isContactKey("demographicExt", "phone_preference")).isFalse();
        assertThat(PhoneFields.isContactKey("demographicExt", "phoneComment")).isFalse();
        assertThat(PhoneFields.isContactKey("property", "pref.fax")).isTrue();
        assertThat(PhoneFields.isContactKey("property", "invoice_payee_info")).isFalse();
        assertThat(PhoneFields.isContactKey("property", null)).isFalse();
        assertThat(PhoneFields.isContactKey("demographic", "phone")).isFalse();
    }

    @Test
    @DisplayName("the five notes fields that receive moved text are listed as free text")
    void shouldListTheNotesTargets_asFreeText() {
        Set<String> targets = new TreeSet<>();
        for (PhoneField field : PhoneFields.contact()) {
            if (field.notesTable() != null) {
                targets.add(field.notesTable() + "." + field.notesColumn()
                        + (field.notesKey() == null ? "" : "[" + field.notesKey() + "]"));
            }
        }
        assertThat(targets).containsExactly("Contact.note", "Institution.annotation", PATIENT_NOTES,
                "pharmacyInfo.notes", "professionalSpecialists.annotation");
        for (PhoneField field : PhoneFields.contact()) {
            if (field.notesTable() != null) {
                String key = field.notesKey() == null ? field.notesColumn() : field.notesKey();
                assertThat(PhoneFields.find(field.notesTable(), key)).get()
                        .extracting(PhoneField::category).isEqualTo(Category.FREE_TEXT);
            }
        }
    }

    @Test
    @DisplayName("every contact column and key/value store column is widened across V1.0.59.71 and V1.0.59.71.1")
    void shouldWidenEveryContactPhoneColumn_acrossPhoneSchemaMigrations() throws IOException {
        Pattern widenCall = Pattern.compile(
                "CALL\\s+carlos_widen_phone_711?\\s*\\(\\s*'([^']+)'\\s*,\\s*'([^']+)'\\s*,\\s*(\\d+)\\s*\\)");
        Map<String, Integer> widened = new HashMap<>();
        for (String file : List.of(
                "database/mysql/migration/common/V1.0.59.71__phone_number_columns_and_archive.sql",
                "database/mysql/migration/common/V1.0.59.71.1__complete_adopted_phone_columns.sql")) {
            Matcher matcher = widenCall.matcher(Files.readString(Path.of(file)));
            while (matcher.find()) {
                String key = matcher.group(1) + "." + matcher.group(2);
                widened.merge(key, Integer.parseInt(matcher.group(3)), Math::max);
            }
        }
        assertThat(widened).containsEntry("program.fax", 32);
        for (PhoneField field : PhoneFields.contact()) {
            if (field.store() != Store.COLUMN && field.store() != Store.KEY_VALUE) {
                continue;
            }
            int expectedMin = field.store() == Store.COLUMN && field.kind() == PhoneFieldKind.EXTENSION ? 10 : 32;
            String column = field.table() + "." + field.column();
            assertThat(widened.get(column))
                    .as("widening call for adopted contact column %s", column)
                    .isNotNull()
                    .isGreaterThanOrEqualTo(expectedMin);
        }
    }

    private static boolean listsColumn(String table, String column) {
        for (PhoneField field : PhoneFields.all()) {
            if (field.table().equals(table) && field.column().equals(column)
                    && (field.store() == Store.COLUMN || field.store() == Store.DELIMITED_LIST)) {
                return true;
            }
        }
        return false;
    }

    private static String where(PhoneField field) {
        return field.table() + "." + field.column()
                + (field.key() == null ? "" : "[" + field.key() + "]")
                + (field.xmlTag() == null ? "" : "<" + field.xmlTag() + ">");
    }

    private static String row(PhoneField field) {
        String notes = field.notesTable() == null ? "-"
                : field.notesTable() + "." + field.notesColumn()
                        + (field.notesKey() == null ? "" : "[" + field.notesKey() + "]");
        List<String> entities = new ArrayList<>();
        for (String name : field.entityClasses()) {
            entities.add(name.substring(name.lastIndexOf('.') + 1));
        }
        return String.join(" | ", where(field), String.valueOf(field.kind()), field.store().name(), notes,
                field.label(), String.join(", ", entities));
    }
}
