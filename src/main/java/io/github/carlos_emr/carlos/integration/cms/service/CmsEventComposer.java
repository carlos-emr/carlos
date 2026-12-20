/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.cms.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsRealIdentity;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsUserContext;
import io.github.carlos_emr.carlos.integration.cms.support.CmsEvents;
import io.github.carlos_emr.carlos.integration.cms.support.CmsIdentifierSystems;
import io.github.carlos_emr.carlos.integration.cms.support.CmsProfiles;
import io.github.carlos_emr.carlos.integration.cms.support.CmsResourceIds;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;

/**
 * Builds the body of each CMS context event: {@code timestamp} (UTC, to the millisecond),
 * {@code id}, and {@code event} holding {@code hub.topic}, {@code hub.event} and
 * {@code context}, each context entry a {@code key} and a FHIR R4 {@code resource}.
 *
 * <p>Every resource carries {@code meta.profile} in the form the guide gives, and an {@code id}
 * from {@link CmsResourceIds}. The whole message is built as a Jackson tree, without a HAPI
 * encoder: the resources are small and fixed, and the project allows a HAPI encoder in one class
 * only. Values are set as JSON strings, so nothing a record holds can change the structure.</p>
 *
 * <p>A {@code Parameters} resource carries only the parameter its event is about: the guide says
 * unchanged parameters "shall not be included".</p>
 *
 * @since 2026-12-08
 */
@Component
@Lazy
public class CmsEventComposer {

    /** The language code system of {@code appLanguage}. */
    static final String LANGUAGE_SYSTEM = "urn:ietf:bcp:47";

    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);

    private static final ObjectMapper JSON = new ObjectMapper();

    /**
     * {@code OH.userLogin}: the organisation, the practitioner, the location when there is one,
     * and the language.
     *
     * @param eventId   String the event id
     * @param timestamp Instant when the event occurred
     * @param hubTopic  String the topic
     * @param user      CmsUserContext who the user is; nothing may be missing
     * @return String the body
     */
    public String userLogin(String eventId, Instant timestamp, String hubTopic, CmsUserContext user) {
        Objects.requireNonNull(user, "user");
        if (!user.missingItems().isEmpty()) {
            throw new IllegalArgumentException("OH.userLogin is missing " + user.missingItems());
        }
        ObjectNode message = message(eventId, timestamp, hubTopic, CmsEvents.USER_LOGIN);
        ArrayNode context = (ArrayNode) message.get("event").get("context");
        context.add(entry(CmsEvents.KEY_ORGANIZATION, organization(user)));
        context.add(entry(CmsEvents.KEY_PRACTITIONER, practitioner(user)));
        if (user.location() != null) {
            context.add(entry(CmsEvents.KEY_LOCATION, location(user.location())));
        }
        context.add(entry(CmsEvents.KEY_PARAMETERS, appLanguage(eventId, user.appLanguage())));
        return write(message);
    }

    /**
     * {@code OH.languageChange}: the language only.
     *
     * @param eventId     String the event id
     * @param timestamp   Instant when the event occurred
     * @param hubTopic    String the topic
     * @param appLanguage String {@code en} or {@code fr}
     * @return String the body
     */
    public String languageChange(String eventId, Instant timestamp, String hubTopic, String appLanguage) {
        ObjectNode message = message(eventId, timestamp, hubTopic, CmsEvents.LANGUAGE_CHANGE);
        ((ArrayNode) message.get("event").get("context"))
                .add(entry(CmsEvents.KEY_PARAMETERS, appLanguage(eventId, appLanguage)));
        return write(message);
    }

    /**
     * {@code Patient-open} or {@code Patient-close}: the patient.
     *
     * @param eventId   String the event id
     * @param timestamp Instant when the event occurred
     * @param hubTopic  String the topic
     * @param event     String {@link CmsEvents#PATIENT_OPEN} or {@link CmsEvents#PATIENT_CLOSE}
     * @param patient   CmsPatientContext the patient; nothing may be missing
     * @return String the body
     */
    public String patient(String eventId, Instant timestamp, String hubTopic, String event,
                          CmsPatientContext patient) {
        if (!CmsEvents.PATIENT_OPEN.equals(event) && !CmsEvents.PATIENT_CLOSE.equals(event)) {
            throw new IllegalArgumentException("not a patient event: " + event);
        }
        Objects.requireNonNull(patient, "patient");
        if (!patient.missingItems().isEmpty()) {
            throw new IllegalArgumentException(event + " is missing " + patient.missingItems());
        }
        ObjectNode message = message(eventId, timestamp, hubTopic, event);
        ((ArrayNode) message.get("event").get("context")).add(entry(CmsEvents.KEY_PATIENT, patientResource(patient)));
        return write(message);
    }

    /**
     * {@code OH.consentTargetChange}: the consent target only, a comma-separated list.
     *
     * @param eventId        String the event id
     * @param timestamp      Instant when the event occurred
     * @param hubTopic       String the topic
     * @param consentTargets String the list, as the administrator's setting holds it
     * @return String the body
     */
    public String consentTargetChange(String eventId, Instant timestamp, String hubTopic, String consentTargets) {
        if (consentTargets == null || consentTargets.isBlank()) {
            throw new IllegalArgumentException("a consent target is required");
        }
        ObjectNode message = message(eventId, timestamp, hubTopic, CmsEvents.CONSENT_TARGET_CHANGE);
        ObjectNode parameters = parameters(eventId);
        ObjectNode parameter = parameters.putArray("parameter").addObject();
        parameter.put("name", CmsEvents.PARAMETER_CONSENT_TARGET);
        parameter.put("valueString", consentTargets.trim());
        ((ArrayNode) message.get("event").get("context")).add(entry(CmsEvents.KEY_PARAMETERS, parameters));
        return write(message);
    }

    /**
     * @param timestamp Instant a time
     * @return String the time as CMS expects it: UTC, with milliseconds
     */
    static String timestamp(Instant timestamp) {
        return TIMESTAMP.format(timestamp);
    }

    private static ObjectNode message(String eventId, Instant timestamp, String hubTopic, String event) {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(timestamp, "timestamp");
        if (hubTopic == null || hubTopic.isBlank()) {
            throw new IllegalArgumentException("an event needs its topic");
        }
        ObjectNode message = JSON.createObjectNode();
        message.put("timestamp", timestamp(timestamp));
        message.put("id", eventId);
        ObjectNode body = message.putObject("event");
        body.put("hub.topic", hubTopic);
        body.put("hub.event", event);
        body.putArray("context");
        return message;
    }

    private static ObjectNode entry(String key, ObjectNode resource) {
        ObjectNode entry = JSON.createObjectNode();
        entry.put("key", key);
        entry.set("resource", resource);
        return entry;
    }

    private static ObjectNode resource(String type, String id) {
        ObjectNode resource = JSON.createObjectNode();
        resource.put("resourceType", type);
        resource.put("id", id);
        resource.putObject("meta").putArray("profile").add(CmsProfiles.of(type));
        return resource;
    }

    private static ObjectNode organization(CmsUserContext user) {
        ObjectNode organization = resource("Organization", CmsResourceIds.of("organization", user.organizationUpi()));
        ObjectNode identifier = organization.putArray("identifier").addObject();
        identifier.put("system", CmsIdentifierSystems.ORGANIZATION_UPI);
        identifier.put("value", user.organizationUpi());
        if (user.organizationName() != null) {
            organization.put("name", user.organizationName());
        }
        return organization;
    }

    private static ObjectNode practitioner(CmsUserContext user) {
        ObjectNode practitioner = resource("Practitioner", CmsResourceIds.of("practitioner", user.providerNo()));
        CmsRealIdentity identity = user.practitionerIdentity();
        if (identity.hasIdentifier()) {
            ObjectNode identifier = practitioner.putArray("identifier").addObject();
            ObjectNode coding = identifier.putObject("type").putArray("coding").addObject();
            coding.put("system", CmsIdentifierSystems.IDENTIFIER_TYPE_SYSTEM);
            coding.put("code", identity.typeCode());
            identifier.put("system", identity.system());
            identifier.put("value", identity.value());
        }
        practitioner.putArray("name").add(name(user.practitionerFamilyName(), user.practitionerGivenNames()));
        return practitioner;
    }

    private static ObjectNode location(CmsUserContext.Location site) {
        ObjectNode location = resource("Location", CmsResourceIds.of("location", site.siteKey()));
        location.put("name", site.name());
        ObjectNode address = location.putObject("address");
        address.put("use", "work");
        address.put("type", "physical");
        if (site.line() != null && !site.line().isBlank()) {
            address.putArray("line").add(site.line().trim());
        }
        putIfPresent(address, "city", site.city());
        putIfPresent(address, "state", site.province());
        putIfPresent(address, "postalCode", site.postalCode());
        address.put("country", "CAN");
        return location;
    }

    private static ObjectNode patientResource(CmsPatientContext patient) {
        ObjectNode resource = resource("Patient", patient.resourceId());
        ObjectNode identifier = resource.putArray("identifier").addObject();
        identifier.put("system", CmsIdentifierSystems.PATIENT_HCN);
        identifier.put("value", patient.healthCardNumber());
        resource.putArray("name").add(name(patient.familyName(), patient.givenNames()));
        resource.put("gender", patient.gender());
        resource.put("birthDate", patient.birthDate().toString());
        return resource;
    }

    private static ObjectNode parameters(String eventId) {
        return resource("Parameters", CmsResourceIds.of("parameters", eventId));
    }

    private static ObjectNode appLanguage(String eventId, String language) {
        if (!CmsUserContext.ENGLISH.equals(language) && !CmsUserContext.FRENCH.equals(language)) {
            throw new IllegalArgumentException("the viewlets accept en or fr only");
        }
        ObjectNode parameters = parameters(eventId);
        ObjectNode parameter = parameters.putArray("parameter").addObject();
        parameter.put("name", CmsEvents.PARAMETER_APP_LANGUAGE);
        ObjectNode coding = parameter.putObject("valueCoding");
        coding.put("system", LANGUAGE_SYSTEM);
        coding.put("code", language);
        return parameters;
    }

    private static ObjectNode name(String family, List<String> given) {
        ObjectNode name = JSON.createObjectNode();
        name.put("use", "official");
        name.put("family", family);
        ArrayNode givenNames = name.putArray("given");
        given.forEach(givenNames::add);
        return name;
    }

    private static void putIfPresent(ObjectNode node, String field, String value) {
        if (value != null && !value.isBlank()) {
            node.put(field, value.trim());
        }
    }

    private static String write(ObjectNode message) {
        try {
            return JSON.writeValueAsString(message);
        } catch (JsonProcessingException impossible) {
            throw new IllegalStateException("could not serialise a CMS event", impossible);
        }
    }
}
