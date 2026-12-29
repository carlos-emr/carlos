/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.cleanroom.track2;

import static org.assertj.core.api.Assertions.assertThat;

import ca.uhn.fhir.context.FhirContext;
import io.github.carlos_emr.carlos.commn.model.enumerator.ConsultationRequestExtKey;
import io.github.carlos_emr.carlos.integration.fhir.utils.FhirJsonCompatibility;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.MessageHeader;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pure black-box characterization tests for Track 2 Batch 11b verifying FHIR R4 messaging
 * bundle construction, SDC QuestionnaireResponse serialization, and OSCAR 19 consultation
 * extension key contracts.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@DisplayName("Track 2 Batch 11b — Ontario eReferral Direct Messaging & SDC Prerequisites")
class Batch11bCharacterizationTest {

    @Test
    void shouldPreserveCanonicalConsultationRequestExtKeys_forHistoricalCompatibility() {
        assertThat(ConsultationRequestExtKey.EREFERRAL_REF.getKey()).isEqualTo("ereferral_ref");
        assertThat(ConsultationRequestExtKey.EREFERRAL_SERVICE.getKey()).isEqualTo("ereferral_service");
        assertThat(ConsultationRequestExtKey.EREFERRAL_DOCTOR.getKey()).isEqualTo("ereferral_doctor");
    }

    @Test
    void shouldRoundTripFhirR4MessageBundleAndQuestionnaireResponse_viaHapiFhirR4() {
        FhirContext r4 = FhirContext.forR4();
        Bundle bundle = new Bundle();
        bundle.setType(Bundle.BundleType.MESSAGE);

        MessageHeader header = new MessageHeader();
        header.setEvent(new Coding(
                "http://ehealthontario.ca/fhir/CodeSystem/message-event-code",
                "add-service-request",
                "Add Service Request"));
        bundle.addEntry().setFullUrl("urn:uuid:fake-mh-1").setResource(header);

        ServiceRequest sr = new ServiceRequest();
        sr.setStatus(ServiceRequest.ServiceRequestStatus.ACTIVE);
        sr.setIntent(ServiceRequest.ServiceRequestIntent.ORDER);
        bundle.addEntry().setFullUrl("urn:uuid:fake-sr-1").setResource(sr);

        QuestionnaireResponse qr = new QuestionnaireResponse();
        qr.setStatus(QuestionnaireResponse.QuestionnaireResponseStatus.COMPLETED);
        qr.addItem().setLinkId("fake-q1").setText("FAKE Clinical Reason")
                .addAnswer().setValue(new org.hl7.fhir.r4.model.StringType("FAKE Referral Note"));
        bundle.addEntry().setFullUrl("urn:uuid:fake-qr-1").setResource(qr);

        String json = FhirJsonCompatibility.encode(r4, bundle);
        Bundle reparsed = r4.newJsonParser().parseResource(Bundle.class, json);
        assertThat(reparsed.getType()).isEqualTo(Bundle.BundleType.MESSAGE);
        assertThat(reparsed.getEntry()).hasSize(3);
    }
}
