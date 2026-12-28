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
package io.github.carlos_emr.carlos.integration.ereferral;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4RestResourceMapper;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.retry.EReferralOutboundRetryDeliveryHandler;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralOutboundTransport;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralRevocationService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralWorkflowService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuditLogDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuditLog;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import jakarta.persistence.PersistenceException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.hl7.fhir.r4.model.Appointment;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.MessageHeader;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.Task;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.ImportResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/** Exercises the production workflow bean and transaction boundaries against an isolated H2 database. */
@Tag("integration")
@Tag("dao")
class EReferralWorkflowIntegrationTest {

    @EnableTransactionManagement(proxyTargetClass = true)
    @ImportResource("classpath:applicationContextEReferral.xml")
    static class WorkflowContext {
    }

    @Test
    void shouldDistinguishRejectedTaskFromRevokedOrder_whenSearchingForItsOrderAndAppointment() throws Exception {
        withReferralStore(requests -> {
            var request = referral("FAKE-workflow", 1001);
            request.setStatus("rejected");
            request.setTaskStatus("rejected");
            requests.persist(request);

            assertThat(request.isRevoked()).isFalse();
            assertThat(FhirR4RestResourceMapper.toFhirTask(request).getStatus()).isEqualTo(Task.TaskStatus.REJECTED);
            assertThat(FhirR4RestResourceMapper.toFhirServiceRequest(request).getStatus())
                    .isEqualTo(ServiceRequest.ServiceRequestStatus.ACTIVE);
            assertThat(FhirR4RestResourceMapper.toFhirAppointment(
                    new io.github.carlos_emr.carlos.integration.ereferral.service.EReferralAppointments.Entry("appointment", "cancelled", null, null, null, null, null, null, null),
                    request).getStatus())
                    .isEqualTo(Appointment.AppointmentStatus.CANCELLED);
            assertStatusSearchMatchesRead(requests, request);
            assertThat(requests.countActive(
                    new io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria(1001, io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4ReferralStatuses.storedForServiceRequest(java.util.Set.of("active"), false), io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4ReferralStatuses.storedForServiceRequest(java.util.Set.of("active"), true), null, null, null))).isOne();
            request.setRevoked(true);
            assertThat(requests.countActive(
                    new io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria(1001, io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4ReferralStatuses.storedForServiceRequest(java.util.Set.of("revoked"), false), io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4ReferralStatuses.storedForServiceRequest(java.util.Set.of("revoked"), true), null, null, null))).isZero();
        });
    }

    @Test
    void shouldOnlyMatchExactPlacerAcrossCharts_whenAnotherOrdersLogicalIdCollides() throws Exception {
        withReferralStore(requests -> {
            var match = referral("FAKE-order", 1001);
            match.setPlacerIdentifier("RX-1");
            requests.persist(match);
            var collision = referral("RX-1", 2002);
            collision.setPlacerIdentifier("OTHER");
            requests.persist(collision);

            assertThat(requests.countActive(
                    new io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria(null, null, null, null, null, java.util.Set.of("RX-1")))).isOne();
            assertThat(requests.searchActive(
                    new io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria(null, null, null, null, null, java.util.Set.of("RX-1")),
                    0, 1))
                    .extracting(EReferralRequest::getDemographicNo).containsExactly(1001);
            assertThat(requests.searchActive(
                    new io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria(null, null, null, null, null, java.util.Set.of("RX-1")),
                    1, 1)).isEmpty();
            assertThat(requests.searchActive(
                    new io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria(null, null, null, null, null, java.util.Set.of("FAKE-order")),
                    0, 1)).isEmpty();
            assertThat(requests.searchActive(
                    new io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria(2002, null, null, null, null, java.util.Set.of("RX-1")),
                    0, 1))
                    .extracting(EReferralRequest::getDemographicNo).containsExactly(2002);
        });
    }

    private static EReferralRequest referral(String id, int patient) {
        var request = new EReferralRequest();
        request.setFhirServiceRequestId(id);
        request.setDemographicNo(patient);
        request.setProviderNo("999998");
        request.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
        request.setStatus("active");
        request.setCreatedAt(LocalDateTime.now(ZoneOffset.UTC));
        request.setLastUpdateDate(request.getCreatedAt());
        return request;
    }

    private static void withReferralStore(Consumer<EReferralRequestDao> test) throws Exception {
        var ds = new DriverManagerDataSource(
                "jdbc:h2:mem:referral_" + UUID.randomUUID() + ";MODE=MySQL", "sa", "");
        var cfg = new Configuration().addAnnotatedClass(EReferralRequest.class)
                .setProperty("hibernate.hbm2ddl.auto", "create-drop");
        cfg.getProperties().put("hibernate.connection.datasource", ds);
        try (var keeper = ds.getConnection(); var factory = cfg.buildSessionFactory()) {
            factory.inTransaction(session -> {
                var requests = new EReferralRequestDao();
                ReflectionTestUtils.setField(requests, "entityManager", session);
                test.accept(requests);
            });
        }
    }

    @ParameterizedTest
    @CsvSource({
            "true,  active, , , active",
            "false, data-correction-pending, , , active",
            "false, data-correction-pending, on-hold, , on-hold",
            "false, active, accepted, on-hold, on-hold",
            "false, unknown, requested, , unknown",
            "false, on-hold, received, , on-hold",
            "false, on-hold, accepted, active, active"
    })
    void shouldRollBackFailedInsertAndAllowExactlyOneRetry(
            boolean convert, String initial, String taskStatus, String update, String expected) throws Exception {
        var ds = new DriverManagerDataSource(
                "jdbc:h2:mem:workflow_" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "");
        try (var keeper = ds.getConnection(); var context = new AnnotationConfigApplicationContext()) {
            var cfg = new Configuration()
                    .addAnnotatedClass(EReferralConfig.class)
                    .addAnnotatedClass(EReferralRequest.class)
                    .addAnnotatedClass(EReferralMessageLog.class)
                    .addAnnotatedClass(SmartAuditLog.class)
                    .setProperty("hibernate.hbm2ddl.auto", "create-drop");
            cfg.getProperties().put("hibernate.connection.datasource", ds);
            context.register(WorkflowContext.class);
            context.registerBean("entityManagerFactory", SessionFactory.class, () -> cfg.buildSessionFactory());
            context.registerBean("transactionManager", JpaTransactionManager.class,
                    () -> new JpaTransactionManager(context.getBean(SessionFactory.class)));
            context.registerBean("smartClock", Clock.class, Clock::systemUTC);
            context.registerBean("smartAuditLogDao", SmartAuditLogDao.class);
            context.registerBean("smartAuditService", SmartAuditService.class);
            // Keep the unrelated retry scheduler stopped while inspecting committed rows.
            context.registerBean("smartFeatureAvailability", SmartFeatureAvailability.class,
                    () -> new SmartFeatureAvailability(() -> "BC"));
            context.refresh();

            EReferralConfig config = new EReferralConfig();
            config.setEnabled(true);
            config.setDirectMessagingEnabled(true);
            config.setFhirBaseUrl("https://emr.example.test/fhir/r4");
            config.setPccgEndpointUrl((convert ? "HTTPS" : "hTtPs") + "://partner.example.test/Fhir");
            config.setLastUpdateDate(Clock.systemUTC().instant());
            context.getBean(EReferralConfigDao.class).saveOrUpdate(config);
            var request = new EReferralRequest();
            request.setFhirServiceRequestId("FAKE-workflow");
            request.setDemographicNo(1001);
            request.setProviderNo("999998");
            request.setWorkflowKind(convert ? EReferralRequest.WORKFLOW_ECONSULT : EReferralRequest.WORKFLOW_EREFERRAL);
            request.setStatus(initial);
            request.setTaskStatus(taskStatus);
            if (!convert) {
                request.beginCorrectionReview();
                var inbound = new ServiceRequest();
                inbound.setId("FAKE-workflow");
                inbound.setStatus(ServiceRequest.ServiceRequestStatus.ACTIVE);
                inbound.setIntent(ServiceRequest.ServiceRequestIntent.ORDER);
                inbound.getSubject().setDisplay("FAKE-patient-name").getIdentifier()
                        .setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue("9991112222");
                inbound.addNote().setText("FAKE-inbound-only");
                request.setPayloadJson(EReferralMessageBundleBuilder.encode(
                        EReferralMessageBundleBuilder.buildServiceRequestBundle(
                                EReferralEventCode.NOTIFY_DATA_CORRECTION, "mh-incoming-correction",
                                config.getPccgEndpointUrl(), config.getFhirBaseUrl(), inbound, null, null)));
                if (update != null) {
                    request.applyRelatedStatus(update);
                    request.beginCorrectionReview();
                }
            }
            request.setCreatedAt(LocalDateTime.now(ZoneOffset.UTC));
            request.setLastUpdateDate(request.getCreatedAt());
            var requests = context.getBean(EReferralRequestDao.class);
            requests.persist(request);
            assertStatusSearchMatchesRead(requests, request);
            var workflow = context.getBean(EReferralWorkflowService.class);
            String reviewedVersion = EReferralWorkflowService.pendingReview(request)
                    .map(EReferralWorkflowService.CorrectionReview::version).orElse(null);
            BooleanSupplier transition = convert
                    ? () -> workflow.convertToReferral(request, "999998")
                    : () -> workflow.reconcileCorrection(request, "999998", reviewedVersion);

            var jdbc = new JdbcTemplate(ds);
            if (!convert) {
                assertThat(reviewedVersion).hasSize(64);
                assertThat(workflow.reconcileCorrection(request, "999998", null)).isFalse();
                // A second correction arrives between opening the detail page and taking the row lock.
                String replacement = request.getPayloadJson().replace("mh-incoming-correction", "mh-next-correction");
                assertThat(replacement).isNotEqualTo(request.getPayloadJson());
                jdbc.update("UPDATE ereferral_request SET payload_json = ?", replacement);
                assertThat(transition.getAsBoolean()).isFalse();
                assertThat(requests.findByFhirServiceRequestId("FAKE-workflow").orElseThrow().awaitsCorrection()).isTrue();
                assertThat(jdbc.queryForList("SELECT id FROM ereferral_message_log")).isEmpty();
                assertThat(jdbc.queryForList("SELECT id FROM fhir_smart_audit_log")).isEmpty();
                jdbc.update("UPDATE ereferral_request SET payload_json = ?", request.getPayloadJson());
            }
            // Force the message insert to fail, then force the later audit insert to fail.
            for (String table : new String[]{"ereferral_message_log", "fhir_smart_audit_log"}) {
                jdbc.execute("ALTER TABLE " + table + " ADD CONSTRAINT reject_insert CHECK (1 = 0)");
                assertThatThrownBy(transition::getAsBoolean).isInstanceOf(PersistenceException.class);
                jdbc.execute("ALTER TABLE " + table + " DROP CONSTRAINT reject_insert");
                var unchanged = requests.findByFhirServiceRequestId("FAKE-workflow").orElseThrow();
                assertThat(unchanged.getWorkflowKind()).isEqualTo(request.getWorkflowKind());
                assertThat(unchanged.getStatus()).isEqualTo(request.getStatus());
                assertThat(unchanged.isInPersonVisitRequired()).isFalse();
                assertThat(unchanged.workflowStatus()).isEqualTo(expected);
                assertThat(jdbc.queryForList("SELECT id FROM ereferral_message_log")).isEmpty();
                assertThat(jdbc.queryForList("SELECT id FROM fhir_smart_audit_log")).isEmpty();
            }

            if (!convert) {
                // Legacy Ontario stored the replacement before retiring the prior notification.
                jdbc.update("INSERT INTO ereferral_message_log (message_header_id, client_id, source_endpoint, event_code, direction, "
                        + "service_request_ref, correlation_id, outcome, retry_count, dead_lettered, created_at, lastUpdateDate) "
                        + "VALUES ('mh-rec-legacy', '', '', 'notify-update-service-request', 'OUTBOUND', 'FAKE-workflow', "
                        + "'FAKE-legacy', 'DEAD_LETTER', 1, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
            }
            assertThat(transition.getAsBoolean()).isTrue();
            assertThat(transition.getAsBoolean()).isFalse();
            var changed = requests.findByFhirServiceRequestId("FAKE-workflow").orElseThrow();
            assertThat(changed.getWorkflowKind()).isEqualTo(EReferralRequest.WORKFLOW_EREFERRAL);
            assertThat(changed.getStatus()).isEqualTo(expected);
            assertStatusSearchMatchesRead(requests, changed);
            assertThat(jdbc.queryForMap("SELECT status_after_correction FROM ereferral_request"))
                    .containsEntry("status_after_correction", null);
            assertThat(changed.isInPersonVisitRequired()).isEqualTo(convert);
            var message = jdbc.queryForMap("SELECT * FROM ereferral_message_log WHERE outcome = 'RETRY_PENDING'");
            assertThat(message).containsEntry("service_request_ref", "FAKE-workflow")
                    .containsEntry("outcome", EReferralMessageLog.OUTCOME_RETRY_PENDING)
                    .containsEntry("event_code", convert ? "notify-update-process-request" : "notify-update-service-request");
            if (!convert) {
                assertThat(jdbc.queryForMap("SELECT outcome, error_category FROM ereferral_message_log "
                        + "WHERE message_header_id = 'mh-rec-legacy'"))
                        .containsEntry("outcome", "CANCELLED")
                        .containsEntry("error_category", "RECONCILIATION_SUPERSEDED");
                var staged = context.getBean(EReferralMessageLogDao.class)
                        .findOutbound((String) message.get("message_header_id")).orElseThrow();
                assertReconciliationDelivery(context, config, staged, expected);
            }
            var audit = jdbc.queryForMap("SELECT * FROM fhir_smart_audit_log");
            assertThat(audit).containsEntry("outcome", "SUCCESS")
                    .containsEntry("operation", convert ? "ECONSULT_CONVERTED_TO_EREFERRAL" : "EREFERRAL_DATA_CORRECTION_RECONCILED")
                    .containsEntry("correlation_id", message.get("correlation_id"));
        }
    }

    private static void assertReconciliationDelivery(AnnotationConfigApplicationContext context,
            EReferralConfig config, EReferralMessageLog staged, String expectedStatus) {
        var transport = mock(EReferralOutboundTransport.class);
        var payload = ArgumentCaptor.forClass(Bundle.class);
        when(transport.redeliverViaDirectPartnerWithoutLogging(eq(config.getPccgEndpointUrl()),
                any(), payload.capture(), eq(staged.getCorrelationId())))
                .thenReturn(new EReferralOutboundTransport.DeliveryResult(
                        true, 200, staged.getMessageHeaderId(), staged.getCorrelationId(), null, null, false));
        var configs = context.getBean(EReferralConfigDao.class);
        var requests = context.getBean(EReferralRequestDao.class);
        var communications = mock(EReferralCommunicationDao.class);
        var messaging = new EReferralDirectMessagingService(context.getBean(SmartFeatureAvailability.class),
                configs, requests, context.getBean(EReferralMessageLogDao.class), communications,
                mock(EReferralQuestionnaireResponseDao.class), mock(EReferralRevocationService.class),
                null, null, null, null, null, Clock.systemUTC());
        var demographics = mock(DemographicDao.class);
        var chart = new Demographic();
        chart.setDemographicNo(1001);
        chart.setHcType("ON");
        chart.setHin("9991112222");
        when(demographics.getDemographicById(1001)).thenReturn(chart);
        messaging.setDemographicDao(demographics);
        messaging.setDemographicMergedDao(mock(DemographicMergedDao.class));
        var handler = new EReferralOutboundRetryDeliveryHandler(transport, configs, requests, communications, messaging);
        assertThat(handler.attemptRedelivery(staged).delivered()).isTrue();
        Bundle sent = payload.getValue();
        MessageHeader header = (MessageHeader) sent.getEntryFirstRep().getResource();
        assertThat(header.getIdElement().getIdPart()).isEqualTo(staged.getMessageHeaderId());
        assertThat(header.getEventCoding().getCode()).isEqualTo(staged.getEventCode());
        assertThat(header.getSource().getEndpoint()).isEqualTo(config.getFhirBaseUrl());
        assertThat(header.getDestinationFirstRep().getEndpoint()).isEqualTo(config.getPccgEndpointUrl());
        ServiceRequest referral = (ServiceRequest) sent.getEntry().get(1).getResource();
        assertThat(referral.getIdElement().getIdPart()).isEqualTo("FAKE-workflow");
        assertThat(referral.getStatus().toCode()).isEqualTo(expectedStatus);
        assertThat(referral.hasSubject()).isTrue();
        assertThat(referral.getSubject().getType()).isEqualTo("Patient");
        assertThat(referral.getSubject().getIdentifier().getSystem()).isEqualTo(EReferralEventCode.ONTARIO_HCN_SYSTEM);
        assertThat(referral.getSubject().getIdentifier().getValue()).isEqualTo("9991112222");
        assertThat(EReferralMessageBundleBuilder.encode(sent))
                .doesNotContain("FAKE-inbound-only", "FAKE-patient-name", "Patient/1001");
    }

    private static void assertStatusSearchMatchesRead(EReferralRequestDao dao, EReferralRequest request) {
        String status = FhirR4RestResourceMapper.toFhirServiceRequest(request).getStatus().toCode();
        assertThat(dao.countActive(
                new io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria(1001, io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4ReferralStatuses.storedForServiceRequest(java.util.Set.of(status), false), io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4ReferralStatuses.storedForServiceRequest(java.util.Set.of(status), true), null, null, null))).isOne();
        assertThat(dao.searchActive(
                new io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria(1001, io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4ReferralStatuses.storedForServiceRequest(java.util.Set.of(status), false), io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4ReferralStatuses.storedForServiceRequest(java.util.Set.of(status), true), null, null, null),
                0, 1))
                .extracting(EReferralRequest::getFhirServiceRequestId).containsExactly("FAKE-workflow");
        assertThat(dao.searchActive(
                new io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria(1001, io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4ReferralStatuses.storedForServiceRequest(java.util.Set.of(status), false), io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4ReferralStatuses.storedForServiceRequest(java.util.Set.of(status), true), null, null, null),
                1, 1)).isEmpty();
        assertThat(dao.countActive(
                new io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria(1001, io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4ReferralStatuses.storedForServiceRequest(java.util.Set.of("on-hold".equals(status) ? "active" : "on-hold"), false), io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4ReferralStatuses.storedForServiceRequest(java.util.Set.of("on-hold".equals(status) ? "active" : "on-hold"), true), null, null, null)))
                .isZero();
    }
}
