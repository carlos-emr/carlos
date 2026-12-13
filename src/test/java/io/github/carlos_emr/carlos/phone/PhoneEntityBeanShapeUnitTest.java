/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.phone.PhoneField.Store;
import java.beans.IntrospectionException;
import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Mapping the contact columns through the stored form converter changes no entity's bean shape:
 * JSP EL, Struts parameter binding, {@code BeanUtils.copyProperties} and Jackson see exactly the
 * properties they saw before (spec "Where stored becomes shown": the new {@code xAsNumber()} is not a
 * bean property, so no JSON gains a field). The expected lists were recorded from the untouched
 * branch (release/2026.08 at 3df2b7f40) with the same introspection this test does.
 */
@Tag("unit")
@DisplayName("Phone entity bean shape")
class PhoneEntityBeanShapeUnitTest {

    /** Introspector property names, then Jackson JSON field names, per entity class. */
    private static final Map<String, List<List<String>>> SHAPES = shapes(
        shape("io.github.carlos_emr.carlos.commn.model.Demographic",
                // bean properties (java.beans.Introspector)
                List.of(
                "active", "activeCount", "address", "age", "ageInYears", "alias", "anonymous", "birthDay",
                "birthDayAsString", "cellPhone", "chartNo", "children", "citizenship", "city", "class",
                "consentToUseEmailForCare", "countryOfOrigin", "currentRecord", "dateJoined", "dateOfBirth",
                "demographicNo", "displayName", "effDate", "email", "endDate", "extras", "familyDoctor",
                "familyDoctorFirstName", "familyDoctorLastName", "familyDoctorName", "familyDoctorNumber",
                "familyPhysician", "familyPhysicianFirstName", "familyPhysicianFullName",
                "familyPhysicianLastName", "familyPhysicianNumber", "firstName", "formattedDateJoined",
                "formattedDob", "formattedEffDate", "formattedEndDate", "formattedLinks", "formattedName",
                "formattedRenewDate", "fullName", "gender", "genderId", "hcRenewDate", "hcType",
                "headRecord", "hin", "hsAlertCount", "id", "label", "lastName", "lastUpdateDate",
                "lastUpdateUser", "links", "middleNames", "monthOfBirth", "mrp", "newsletter",
                "nextAppointment", "numLinks", "officialLanguage", "patientStatus", "patientStatusDate",
                "patientType", "pcnIndicator", "persistent", "phone", "phone2", "phoneComment",
                "possessivePronoun", "postal", "prefName", "previousAddress", "pronoun", "pronounId",
                "provider", "providerNo", "province", "residentialAddress", "residentialCity",
                "residentialPostal", "residentialProvince", "rosterDate", "rosterEnrolledTo", "rosterStatus",
                "rosterStatusDisplay", "rosterTerminationDate", "rosterTerminationReason", "sex", "sexDesc",
                "sin", "sourceOfIncome", "spokenLanguage", "standardIdentificationHtml", "subRecord",
                "subjectPronoun", "title", "ver", "yearOfBirth"),
                // JSON fields (Jackson, a filled instance)
                List.of(
                "active", "activeCount", "address", "age", "ageInYears", "alias", "anonymous", "birthDay",
                "birthDayAsString", "cellPhone", "chartNo", "children", "citizenship", "city",
                "consentToUseEmailForCare", "countryOfOrigin", "currentRecord", "dateJoined", "dateOfBirth",
                "demographicNo", "displayName", "effDate", "email", "endDate", "extras", "familyDoctor",
                "familyDoctorFirstName", "familyDoctorLastName", "familyDoctorName", "familyDoctorNumber",
                "familyPhysician", "familyPhysicianFirstName", "familyPhysicianFullName",
                "familyPhysicianLastName", "familyPhysicianNumber", "firstName", "formattedDateJoined",
                "formattedDob", "formattedEffDate", "formattedEndDate", "formattedLinks", "formattedName",
                "formattedRenewDate", "fullName", "gender", "genderId", "hcRenewDate", "hcType",
                "headRecord", "hin", "hsAlertCount", "id", "label", "lastName", "lastUpdateDate",
                "lastUpdateUser", "links", "middleNames", "monthOfBirth", "mrp", "newsletter",
                "nextAppointment", "numLinks", "officialLanguage", "patientStatus", "patientStatusDate",
                "patientType", "pcnIndicator", "persistent", "phone", "phone2", "phoneComment",
                "possessivePronoun", "postal", "prefName", "previousAddress", "pronoun", "pronounId",
                "provider", "providerNo", "province", "residentialAddress", "residentialCity",
                "residentialPostal", "residentialProvince", "rosterDate", "rosterEnrolledTo", "rosterStatus",
                "rosterStatusDisplay", "rosterTerminationDate", "rosterTerminationReason", "sex", "sexDesc",
                "sin", "sourceOfIncome", "spokenLanguage", "standardIdentificationHtml", "subRecord",
                "subjectPronoun", "title", "ver", "yearOfBirth")),
        shape("io.github.carlos_emr.carlos.commn.model.Provider",
                // bean properties (java.beans.Introspector)
                List.of(
                "address", "billingNo", "class", "comments", "dob", "email", "firstName", "formattedName",
                "fullName", "hsoNo", "id", "lastName", "lastUpdateDate", "lastUpdateUser", "ohipNo",
                "persistent", "phone", "practitionerNo", "practitionerNoType", "providerActivity",
                "providerNo", "providerType", "rmaNo", "sex", "signedConfidentiality", "specialty", "status",
                "supervisor", "team", "title", "workPhone"),
                // JSON fields (Jackson, a filled instance)
                List.of(
                "address", "billingNo", "comments", "dob", "email", "firstName", "formattedName", "fullName",
                "hsoNo", "id", "lastName", "lastUpdateDate", "lastUpdateUser", "ohipNo", "persistent",
                "phone", "practitionerNo", "practitionerNoType", "providerActivity", "providerNo",
                "providerType", "rmaNo", "sex", "signedConfidentiality", "specialty", "status", "supervisor",
                "team", "title", "workPhone")),
        shape("io.github.carlos_emr.carlos.commn.model.ProviderData",
                // bean properties (java.beans.Introspector)
                List.of(
                "address", "billingNo", "class", "comments", "dob", "email", "firstName", "hsoNo", "id",
                "init", "jobTitle", "lastName", "lastUpdateDate", "lastUpdateUser", "ohipNo", "persistent",
                "phone", "practitionerNo", "practitionerNoType", "providerActivity", "providerType", "rmaNo",
                "sex", "signedConfidentiality", "specialty", "status", "supervisor", "team", "title",
                "workPhone"),
                // JSON fields (Jackson, a filled instance)
                List.of(
                "address", "billingNo", "comments", "dob", "email", "firstName", "hsoNo", "id", "init",
                "jobTitle", "lastName", "lastUpdateDate", "lastUpdateUser", "ohipNo", "persistent", "phone",
                "practitionerNo", "practitionerNoType", "providerActivity", "providerType", "rmaNo", "sex",
                "signedConfidentiality", "specialty", "status", "supervisor", "team", "title", "workPhone")),
        shape("io.github.carlos_emr.carlos.model.security.SecProvider",
                // bean properties (java.beans.Introspector)
                List.of(
                "address", "billingNo", "class", "comments", "dob", "email", "firstName", "formattedName",
                "fullName", "hsoNo", "init", "jobTitle", "lastName", "ohipNo", "phone", "providerActivity",
                "providerNo", "providerType", "rmaNo", "sex", "specialty", "status", "team", "title",
                "workPhone"),
                // JSON fields (Jackson, a filled instance)
                List.of(
                "address", "billingNo", "comments", "dob", "email", "firstName", "formattedName", "fullName",
                "hsoNo", "init", "jobTitle", "lastName", "ohipNo", "phone", "providerActivity", "providerNo",
                "providerType", "rmaNo", "sex", "specialty", "status", "team", "title", "workPhone")),
        shape("io.github.carlos_emr.carlos.commn.model.Clinic",
                // bean properties (java.beans.Introspector)
                List.of(
                "address", "address2", "city", "class", "clinicAddress", "clinicCity", "clinicDelimFax",
                "clinicDelimPhone", "clinicFax", "clinicLocationCode", "clinicName", "clinicPhone",
                "clinicPostal", "clinicProvince", "contactRelationship", "contactType", "fax", "firstName",
                "id", "lastName", "locationCode", "organizationName", "persistent", "phone", "postal",
                "providerCpso", "province", "status", "workPhone"),
                // JSON fields (Jackson, a filled instance)
                List.of(
                "address", "address2", "city", "clinicAddress", "clinicCity", "clinicDelimFax",
                "clinicDelimPhone", "clinicFax", "clinicLocationCode", "clinicName", "clinicPhone",
                "clinicPostal", "clinicProvince", "contactRelationship", "contactType", "fax", "firstName",
                "id", "lastName", "locationCode", "organizationName", "persistent", "phone", "postal",
                "providerCpso", "province", "status", "workPhone")),
        shape("io.github.carlos_emr.carlos.commn.model.Site",
                // bean properties (java.beans.Introspector)
                List.of(
                "address", "bgColor", "city", "class", "cssBgColor", "fax", "id", "name", "persistent",
                "phone", "postal", "providerIdFrom", "providerIdTo", "providers", "province", "shortName",
                "siteId", "siteLogoDesc", "siteLogoId", "siteUrl", "status"),
                // JSON fields (Jackson, a filled instance)
                List.of(
                "address", "bgColor", "city", "cssBgColor", "fax", "id", "name", "persistent", "phone",
                "postal", "providerIdFrom", "providerIdTo", "providers", "province", "shortName", "siteId",
                "siteLogoDesc", "siteLogoId", "siteUrl", "status")),
        shape("io.github.carlos_emr.carlos.commn.model.Contact",
                // bean properties (java.beans.Introspector)
                List.of(
                "address", "address2", "cellPhone", "city", "class", "contactRelationship", "contactType",
                "country", "deleted", "email", "fax", "firstName", "formattedName", "id", "lastName",
                "locationCode", "note", "organizationName", "persistent", "phone", "postal", "providerCpso",
                "province", "residencePhone", "updateDate", "workPhone", "workPhoneExtension"),
                // JSON fields (Jackson, a filled instance)
                List.of(
                "address", "address2", "cellPhone", "city", "contactRelationship", "contactType", "country",
                "deleted", "email", "fax", "firstName", "formattedName", "id", "lastName", "locationCode",
                "note", "organizationName", "persistent", "phone", "postal", "providerCpso", "province",
                "residencePhone", "updateDate", "workPhone", "workPhoneExtension")),
        shape("io.github.carlos_emr.carlos.commn.model.ProfessionalContact",
                // bean properties (java.beans.Introspector)
                List.of(
                "address", "address2", "cellPhone", "city", "class", "contactRelationship", "contactType",
                "country", "cpso", "deleted", "email", "fax", "firstName", "formattedName", "id", "lastName",
                "locationCode", "note", "organizationName", "persistent", "phone", "postal", "providerCpso",
                "province", "residencePhone", "specialty", "systemId", "updateDate", "workPhone",
                "workPhoneExtension"),
                // JSON fields (Jackson, a filled instance)
                List.of(
                "address", "address2", "cellPhone", "city", "contactRelationship", "contactType", "country",
                "cpso", "deleted", "email", "fax", "firstName", "formattedName", "id", "lastName",
                "locationCode", "note", "organizationName", "persistent", "phone", "postal", "providerCpso",
                "province", "residencePhone", "specialty", "systemId", "updateDate", "workPhone",
                "workPhoneExtension")),
        shape("io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist",
                // bean properties (java.beans.Introspector)
                List.of(
                "address", "address2", "addressArray", "annotation", "cellPhoneNumber", "city", "class",
                "contactRelationship", "contactType", "deleted", "departmentId", "eformId", "emailAddress",
                "fax", "faxNumber", "firstName", "formattedName", "formattedTitle", "hideFromView", "id",
                "institutionId", "lastName", "lastUpdated", "locationCode", "organizationName",
                "pagerNumber", "persistent", "phone", "phoneNumber", "postal", "privatePhoneNumber",
                "professionalLetters", "providerCpso", "province", "referralNo", "salutation",
                "specialtyType", "streetAddress", "streetAddressFromForm", "webSite", "workPhone"),
                // JSON fields (Jackson, a filled instance)
                List.of(
                "address", "address2", "addressArray", "annotation", "cellPhoneNumber", "city",
                "contactRelationship", "contactType", "deleted", "departmentId", "eformId", "emailAddress",
                "fax", "faxNumber", "firstName", "formattedName", "formattedTitle", "hideFromView", "id",
                "institutionId", "lastName", "lastUpdated", "locationCode", "organizationName",
                "pagerNumber", "persistent", "phone", "phoneNumber", "postal", "privatePhoneNumber",
                "professionalLetters", "providerCpso", "province", "referralNo", "salutation",
                "specialtyType", "streetAddress", "webSite", "workPhone")),
        shape("io.github.carlos_emr.carlos.commn.model.PharmacyInfo",
                // bean properties (java.beans.Introspector)
                List.of(
                "addDate", "address", "city", "class", "demoAddDate", "email", "fax", "id", "name", "notes",
                "persistent", "phone1", "phone2", "postalCode", "preferredOrder", "province",
                "serviceLocationIdentifier", "status", "uid"),
                // JSON fields (Jackson, a filled instance)
                List.of(
                "addDate", "address", "city", "demoAddDate", "email", "fax", "id", "name", "notes",
                "persistent", "phone1", "phone2", "postalCode", "preferredOrder", "province",
                "serviceLocationIdentifier", "status", "uid")),
        shape("io.github.carlos_emr.carlos.commn.model.Billingreferral",
                // bean properties (java.beans.Introspector)
                List.of(
                "address1", "address2", "billingreferralNo", "city", "class", "country", "fax", "firstName",
                "formattedName", "id", "lastName", "persistent", "phone", "postal", "province", "referralNo",
                "specialty"),
                // JSON fields (Jackson, a filled instance)
                List.of(
                "address1", "address2", "billingreferralNo", "city", "country", "fax", "firstName",
                "formattedName", "id", "lastName", "persistent", "phone", "postal", "province", "referralNo",
                "specialty")),
        shape("io.github.carlos_emr.carlos.billing.CA.ON.model.Billing3rdPartyAddress",
                // bean properties (java.beans.Introspector)
                List.of(
                "address", "attention", "city", "class", "companyName", "fax", "id", "persistent",
                "postalCode", "province", "telephone"),
                // JSON fields (Jackson, a filled instance)
                List.of(
                "address", "attention", "city", "companyName", "fax", "id", "persistent", "postalCode",
                "province", "telephone")),
        shape("io.github.carlos_emr.carlos.commn.model.Institution",
                // bean properties (java.beans.Introspector)
                List.of(
                "address", "annotation", "city", "class", "country", "email", "fax", "id", "name",
                "persistent", "phone", "postal", "province", "website"),
                // JSON fields (Jackson, a filled instance)
                List.of(
                "address", "annotation", "city", "country", "email", "fax", "id", "name", "persistent",
                "phone", "postal", "province", "website")),
        shape("io.github.carlos_emr.carlos.commn.model.Facility",
                // bean properties (java.beans.Introspector)
                List.of(
                "assignNewVacancyTicklerDemographic", "assignNewVacancyTicklerProvider",
                "assignRejectedVacancyApplicant", "class", "contactEmail", "contactName", "contactPhone",
                "description", "disabled", "displayAllVacancies", "enableAnonymous",
                "enableDigitalSignatures", "enableEncounterTime", "enableEncounterTransportationTime",
                "enableGroupNotes", "enableHealthNumberRegistry", "enablePhoneEncounter", "hic", "id",
                "lastUpdated", "name", "nameJs", "orgId", "persistent", "registrationIntake",
                "rxInteractionWarningLevel", "sectorId", "vacancyWithdrawnTicklerDemographic",
                "vacancyWithdrawnTicklerProvider"),
                // JSON fields (Jackson, a filled instance)
                List.of(
                "assignNewVacancyTicklerDemographic", "assignNewVacancyTicklerProvider",
                "assignRejectedVacancyApplicant", "contactEmail", "contactName", "contactPhone",
                "description", "disabled", "displayAllVacancies", "enableAnonymous",
                "enableDigitalSignatures", "enableEncounterTime", "enableEncounterTransportationTime",
                "enableGroupNotes", "enableHealthNumberRegistry", "enablePhoneEncounter", "hic", "id",
                "lastUpdated", "name", "nameJs", "orgId", "persistent", "registrationIntake",
                "rxInteractionWarningLevel", "sectorId", "vacancyWithdrawnTicklerDemographic",
                "vacancyWithdrawnTicklerProvider")),
        shape("io.github.carlos_emr.carlos.PMmodule.model.Program",
                // bean properties (java.beans.Introspector)
                List.of(
                "abstinenceSupport", "active", "address", "ageMax", "ageMin", "alcohol",
                "allowBatchAdmission", "allowBatchDischarge", "capacity_actual", "capacity_funding",
                "capacity_space", "class", "community", "dateCreated", "defaultServiceRestrictionDays",
                "description", "email", "emailNotificationAddressesCsv", "emergencyNumber",
                "enableEncounterTime", "enableEncounterTransportationTime", "exclusiveView", "external",
                "facilityDesc", "facilityId", "fax", "firstNation", "full", "functionalCentreId",
                "genderDesc", "hashCode", "hic", "holdingTank", "housing", "id", "intakeProgram",
                "lastReferralNotification", "lastUpdateDate", "lastUpdateUser", "location", "manOrWoman",
                "matches", "maxAllowed", "maximumServiceRestrictionDays", "mentalHealth", "name", "nameJs",
                "noOfVacancy", "numOfIntakes", "numOfMembers", "orgCd", "persistent", "phone",
                "physicalHealth", "programStatus", "queueSize", "service", "shelter", "shelterId",
                "siteSpecificField", "transgender", "type", "url", "userDefined", "vacancyId", "vacancyName",
                "vacancyTemplateName"),
                // JSON fields (Jackson, a filled instance)
                List.of(
                "abstinenceSupport", "active", "address", "ageMax", "ageMin", "alcohol",
                "allowBatchAdmission", "allowBatchDischarge", "capacity_actual", "capacity_funding",
                "capacity_space", "community", "dateCreated", "defaultServiceRestrictionDays", "description",
                "email", "emailNotificationAddressesCsv", "emergencyNumber", "enableEncounterTime",
                "enableEncounterTransportationTime", "exclusiveView", "external", "facilityDesc",
                "facilityId", "fax", "firstNation", "full", "functionalCentreId", "genderDesc", "hashCode",
                "hic", "holdingTank", "housing", "id", "intakeProgram", "lastReferralNotification",
                "lastUpdateDate", "lastUpdateUser", "location", "manOrWoman", "matches", "maxAllowed",
                "maximumServiceRestrictionDays", "mentalHealth", "name", "nameJs", "noOfVacancy",
                "numOfIntakes", "numOfMembers", "orgCd", "persistent", "phone", "physicalHealth",
                "programStatus", "queueSize", "service", "shelter", "shelterId", "siteSpecificField",
                "transgender", "type", "url", "userDefined", "vacancyId", "vacancyName", "vacancyTemplateName")));

    @Test
    @DisplayName("every mapped entity keeps the same bean properties and JSON fields")
    void shouldKeepTheSameJsonFields_forEveryMappedEntity() throws Exception {
        assertThat(SHAPES.keySet()).as("entity classes with a COLUMN contact field")
                .containsExactlyInAnyOrderElementsOf(mappedEntities());
        ObjectMapper mapper = new ObjectMapper().disable(SerializationFeature.FAIL_ON_EMPTY_BEANS);
        for (Map.Entry<String, List<List<String>>> entry : SHAPES.entrySet()) {
            Class<?> type = Class.forName(entry.getKey());
            Set<String> bean = beanProperties(type);
            assertThat(bean).as("bean properties of %s", type.getSimpleName())
                    .containsExactlyInAnyOrderElementsOf(entry.getValue().get(0));
            assertThat(bean).as("no AsNumber bean property on %s", type.getSimpleName())
                    .noneMatch(p -> p.endsWith("AsNumber"));
            JsonNode json = mapper.valueToTree(filled(type));
            Set<String> fields = new TreeSet<>();
            json.fieldNames().forEachRemaining(fields::add);
            assertThat(fields).as("JSON fields of %s", type.getSimpleName())
                    .containsExactlyInAnyOrderElementsOf(entry.getValue().get(1));
        }
    }

    static Stream<Arguments> columns() {
        List<Arguments> columns = new ArrayList<>();
        for (PhoneField field : PhoneFields.contact()) {
            if (field.store() != Store.COLUMN) {
                continue;
            }
            for (String entity : field.entityClasses()) {
                columns.add(Arguments.of(entity, field.column(), field.kind()));
            }
        }
        return columns.stream();
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("columns")
    @DisplayName("Jackson reading a typed number into the entity leaves the stored form in the field")
    void shouldStoreTheStoredForm_whenJacksonReadsATypedNumber(String entity, String column, PhoneFieldKind kind)
            throws Exception {
        Class<?> type = Class.forName(entity);
        Field field = PhonePolicySupport.locate(type, column).orElseThrow().field();
        assertThat(field).as("%s.%s mapped by field", type.getSimpleName(), column).isNotNull();
        boolean extension = kind == PhoneFieldKind.EXTENSION;
        String typed = extension ? "x22" : "(604) 555-1234";
        Map<String, String> body = Map.of(field.getName(), typed);

        Object read = new ObjectMapper().readValue(new ObjectMapper().writeValueAsString(body), type);

        field.setAccessible(true);
        assertThat(field.get(read)).isEqualTo(extension ? "22" : "+16045551234");
    }

    /** The entity classes that map a COLUMN contact field, as PhoneFields names them. */
    private static Set<String> mappedEntities() {
        Set<String> classes = new LinkedHashSet<>();
        for (PhoneField field : PhoneFields.contact()) {
            if (field.store() == Store.COLUMN) {
                classes.addAll(field.entityClasses());
            }
        }
        return classes;
    }

    private static Set<String> beanProperties(Class<?> type) throws IntrospectionException {
        Set<String> names = new TreeSet<>();
        for (PropertyDescriptor descriptor : Introspector.getBeanInfo(type).getPropertyDescriptors()) {
            names.add(descriptor.getName());
        }
        return names;
    }

    /**
     * A new instance with every contact column set through its setter, and the few fields a getter
     * dereferences without a null check (the same ones the untouched lists were recorded with).
     */
    private static Object filled(Class<?> type) throws Exception {
        Object instance = type.getDeclaredConstructor().newInstance();
        if (instance instanceof Demographic demographic) {
            demographic.setLastName("FAKE-Last");
            demographic.setFirstName("FAKE-First");
        }
        if (instance instanceof Program program) {
            program.setNumOfMembers(0);
            program.setMaxAllowed(10);
        }
        for (PhoneField field : PhoneFields.contact()) {
            if (field.store() != Store.COLUMN || !field.entityClasses().contains(type.getName())) {
                continue;
            }
            Field mapped = PhonePolicySupport.locate(type, field.column()).orElseThrow().field();
            String name = mapped.getName();
            Method setter = type.getMethod("set" + Character.toUpperCase(name.charAt(0)) + name.substring(1),
                    String.class);
            setter.invoke(instance, field.kind() == PhoneFieldKind.EXTENSION ? "22" : "(604) 555-0123");
        }
        return instance;
    }

    private static Map.Entry<String, List<List<String>>> shape(String type, List<String> bean, List<String> json) {
        return Map.entry(type, List.of(bean, json));
    }

    @SafeVarargs
    private static Map<String, List<List<String>>> shapes(Map.Entry<String, List<List<String>>>... entries) {
        Map<String, List<List<String>>> map = new LinkedHashMap<>();
        for (Map.Entry<String, List<List<String>>> entry : entries) {
            map.put(entry.getKey(), entry.getValue());
        }
        return map;
    }
}
