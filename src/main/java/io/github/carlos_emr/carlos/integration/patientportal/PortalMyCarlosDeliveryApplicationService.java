/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.email.core.EmailComposeWorkingDirectory;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Current;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.DeviceKeys;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.DocumentIdCalculator;
import io.github.carlos_emr.carlos.utility.DocumentManifest;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFSigningConfig;
import io.github.carlos_emr.carlos.utility.PDFSigningUtil;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceException;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;

/** Staff application path for one eDoc and one locally accepted device per synthetic milestone send. */
@Service
public final class PortalMyCarlosDeliveryApplicationService {
    public static final String OBJECT = "_mycarlos_delivery";
    public static final String ENABLED = "patient_portal.mycarlos.sender.enabled";
    private static final Logger logger = MiscUtils.getLogger();
    private final PortalMyCarlosDeviceApprovalTransactions transactions;
    private final EntityManagerFactory factory;
    private final SecurityInfoManager security;
    private final PropertyDao properties;
    private final ClinicDAO clinics;
    private final CtlDocumentDao ownership;
    private final DocumentDao documents;
    private final DocumentAttachmentManager renderer;
    private final DemographicManager demographics;
    private final Clock clock = Clock.systemUTC();

    public PortalMyCarlosDeliveryApplicationService(PortalMyCarlosDeviceApprovalTransactions transactions,
            EntityManagerFactory factory, SecurityInfoManager security, PropertyDao properties, ClinicDAO clinics,
            CtlDocumentDao ownership, @Qualifier("documentDao") DocumentDao documents,
            DocumentAttachmentManager renderer, DemographicManager demographics) {
        this.transactions = Objects.requireNonNull(transactions);
        this.factory = Objects.requireNonNull(factory);
        this.security = Objects.requireNonNull(security);
        this.properties = Objects.requireNonNull(properties);
        this.clinics = Objects.requireNonNull(clinics);
        this.ownership = Objects.requireNonNull(ownership);
        this.documents = Objects.requireNonNull(documents);
        this.renderer = Objects.requireNonNull(renderer);
        this.demographics = Objects.requireNonNull(demographics);
    }

    public record Device(String deviceKeyId, String fingerprint, Instant acceptedAt) {
        public String getDeviceKeyId() { return deviceKeyId; }
        public String getFingerprint() { return fingerprint; }
        public Instant getAcceptedAt() { return acceptedAt; }
        @Override public String toString() { return "DeliveryDevice[REDACTED]"; }
    }
    public record Delivery(String deliveryId, String deviceKeyId, Instant queuedAt, String status) {
        public String getDeliveryId() { return deliveryId; }
        public String getDeviceKeyId() { return deviceKeyId; }
        public Instant getQueuedAt() { return queuedAt; }
        public String getStatus() { return status; }
        @Override public String toString() { return "StaffDelivery[REDACTED]"; }
    }
    /**
     * The patient's last "stop sending" or its undo, as the portal reported it: {@code by} is {@code patient}
     * (the portal) or {@code device} (the app). Null on a state when the patient never stopped sending.
     *
     * <p>{@code fromApp()} and {@code atDate()} are named as the Send page reads them
     * ({@code ${sending.fromApp}}, {@code ${sending.atDate}}): EL's record resolver looks a record's
     * properties up by method name and comes before the bean resolver. Under the EL specification it
     * refuses a name with no such method; Tomcat's falls through to bean getters instead, so getter
     * names alone would render only by that leniency.
     */
    public record Sending(boolean stopped, String by, Instant at) {
        public boolean isStopped() { return stopped; }
        public boolean fromApp() { return "device".equals(by); }
        public String atDate() { return at.atZone(ZoneId.systemDefault()).toLocalDate().toString(); }
    }
    /**
     * A send refused because the patient asked the clinic to stop sending to myCarlos. Only the patient's resume
     * lifts it; staff are told so rather than shown the general "unavailable" answer.
     */
    public static final class SendingStopped extends IllegalStateException {
        private static final long serialVersionUID = 1L;
        /**
         * The refusal, with a fixed message that names no patient: the send action maps this type to its own 409
         * answer, so the message is for the server log only.
         */
        public SendingStopped() { super("the patient asked the clinic to stop sending to myCarlos"); }
    }
    public record State(String title, List<Device> devices, List<Delivery> deliveries, String nextCursor, String syncStatus,
            String serviceDate, Sending sending) {
        /**
         * A state with no stop or resume to show ({@code sending} null): the patient never stopped sending, or the
         * caller does not report it. Kept for the callers that built a state before stop sending existed.
         */
        public State(String title, List<Device> devices, List<Delivery> deliveries, String nextCursor, String syncStatus,
                String serviceDate) {
            this(title, devices, deliveries, nextCursor, syncStatus, serviceDate, null);
        }
        public State(String title, List<Device> devices, List<Delivery> deliveries, String nextCursor, String syncStatus) {
            this(title, devices, deliveries, nextCursor, syncStatus, null, null);
        }
        public State { devices = List.copyOf(devices);
            deliveries = List.copyOf(deliveries); }
        @Override public String toString() { return "StaffDeliveryState[REDACTED]"; }
    }
    private record Runtime(Current current, PortalMyCarlosDeliveryOutboxDao outbox, PortalMyCarlosAcceptedDeviceDao devices,
            PortalMyCarlosPatientBindingDao bindings, PortalMyCarlosDeliveryOutboxService sender,
            PortalMyCarlosDeliverySyncService sync) {}
    private record Target(PortalMyCarlosPatientBinding binding, PortalMyCarlosAcceptedDevice accepted,
                          PatientPortalClinicKeysPublishRequest.Key signer) {}

    public static boolean isEnabled() {
        String value = PatientPortalSettings.rawProperty(ENABLED);
        var sender = PortalMyCarlosReadiness.Level.SENDER;
        if (value == null || value.isBlank() || "false".equals(value)) return PortalMyCarlosReadiness.off(sender);
        if (!"true".equals(value)) throw new PatientPortalConfigurationException(ENABLED + " must be true or false");
        if (!PortalMyCarlosStaffApprovalService.isEnabled()) {
            // In clinic mode an approval gate that is off only because a readiness row failed is not a switched-off
            // sender. The sender's own check (its rows include the approval rows, so the first failure is the same)
            // records the failure staffState shows; logging "off" here made the audit flip between the two each view.
            if (PortalMyCarlosMode.mode() == PortalMyCarlosMode.Mode.CLINIC && PortalMyCarlosReadiness.approvalSwitchesOn()) {
                PortalMyCarlosReadiness.check(sender);
                return false;
            }
            return PortalMyCarlosReadiness.off(sender);
        }
        // Clinic mode: the sender also needs the sealing key material, job credentials and document-ID secret. A failing
        // row pauses sending exactly as switching the sender off does: queued rows stay staged and resume when it passes
        // (current() then throws a plain IllegalStateException, never the outbox's fencing Ineligible).
        if (PortalMyCarlosMode.mode() == PortalMyCarlosMode.Mode.CLINIC) return PortalMyCarlosReadiness.check(sender).ready();
        return PortalMyCarlosReadiness.demo(sender);
    }
    private Current current() {
        if (!isEnabled()) throw unavailable();
        String publicBase = PortalMyCarlosMode.canonicalPublicBase(PortalMyCarlosMode.mode(),
                PatientPortalSettings.rawProperty(PortalInviteSettings.PUBLIC_BASE_URL_KEY));
        return Current.fromValidated(PatientPortalSettings.fromCarlosProperties(), publicBase, true, true);
    }
    public void requireStaff(LoggedInInfo info, int patient) {
        if (patient <= 0 || info == null || info.getLoggedInSecurity() == null || info.getLoggedInSecurity().getSecurityNo() == null
                || info.getLoggedInSecurity().getSecurityNo() <= 0 || info.getLoggedInProviderNo() == null
                || !security.hasPrivilege(info, "_demographic", SecurityInfoManager.READ, Integer.toString(patient))
                || !security.isAllowedAccessToPatientRecord(info, patient)
                || !security.hasPrivilege(info, OBJECT, SecurityInfoManager.WRITE, Integer.toString(patient)))
            throw new SecurityException("missing required sec object (_mycarlos_delivery)");
    }

    private Runtime runtime(PatientPortalService portal) {
        Current cfg = current();
        if (portal == null) throw unavailable();
        var signer = PortalJobAssertionSigner.from(PortalJobKey.fromCarlosProperties(PortalJob.DELIVERY_SYNC).orElseThrow(PortalMyCarlosDeliveryApplicationService::unavailable));
        var client = new PortalMyCarlosDeliveryClient(portal, signer);
        if (!client.configuredFor(cfg.clinic, cfg.internalOrigin)) throw unavailable();
        var cipher = PortalMyCarlosDeliveryKeyring.load(PatientPortalSettings.rawProperty(PortalMyCarlosDeliveryKeyring.PROPERTY));
        var outbox = new PortalMyCarlosDeliveryOutboxDao(factory);
        var devices = new PortalMyCarlosAcceptedDeviceDao(factory);
        var bindings = new PortalMyCarlosPatientBindingDao(factory);
        var sender = new PortalMyCarlosDeliveryOutboxService(transactions, bindings, devices, outbox, cipher, this::current,
                portal, client, security, clock);
        return new Runtime(cfg, outbox, devices, bindings, sender,
                new PortalMyCarlosDeliverySyncService(transactions, new PortalMyCarlosDeliveryEventDao(factory), outbox,
                        sender, devices, bindings, client, cipher, this::current, clock, properties));
    }

    private Document document(LoggedInInfo info, int patient, int documentId) {
        if (documentId <= 0 || !security.hasPrivilege(info, "_edoc", SecurityInfoManager.READ, Integer.toString(patient))
                || !security.hasPrivilege(info, "_newCasemgmt.documents", SecurityInfoManager.READ, null)
                || !ownership.findDocumentNosForDemographic(patient, List.of(documentId)).contains(documentId))
            throw new SecurityException("missing required sec object (_edoc)");
        Document document = documents.find(documentId);
        if (document == null || document.getStatus() == 'D') throw unavailable();
        return document;
    }
    private static String sourceId(int documentId) {
        return DocumentIdCalculator.fromCarlosProperties().orElseThrow(PortalMyCarlosDeliveryApplicationService::unavailable)
                .documentId("document", Integer.toString(documentId));
    }

    /**
     * The patient's last stop or resume, for the devices panel: no portal call and no document. Empty when the
     * patient never stopped sending, has no binding, or this provider may not read the patient's deliveries.
     */
    public java.util.Optional<Sending> sending(LoggedInInfo info, int patient) {
        if (patient <= 0 || info == null
                || !security.hasPrivilege(info, "_demographic", SecurityInfoManager.READ, Integer.toString(patient))
                || !security.isAllowedAccessToPatientRecord(info, patient)
                || !security.hasPrivilege(info, OBJECT, SecurityInfoManager.READ, Integer.toString(patient)))
            return java.util.Optional.empty();
        Current cfg = current();
        var outbox = new PortalMyCarlosDeliveryOutboxDao(factory);
        var bindings = new PortalMyCarlosPatientBindingDao(factory);
        return transactions.withApprovalState(() -> bindings.findByClinicPatientForUpdate(cfg.clinic, patient)
                .flatMap(binding -> outbox.sendingChoice(cfg.clinic, binding.recipientId()))
                .map(choice -> new Sending(choice.stopped(), choice.by(), Instant.ofEpochSecond(choice.at()))));
    }

    /** Read paths perform no upload or portal collection. */
    public State read(LoggedInInfo info, int patient, int documentId, long before, PatientPortalService portal) {
        requireStaff(info, patient);
        var document = document(info, patient, documentId);
        var runtime = runtime(portal);
        String source = sourceId(documentId);
        Sending[] sending = new Sending[1];
        List<Device> devices = transactions.withApprovalState(() -> {
            var binding = runtime.bindings().findByClinicPatientForUpdate(runtime.current().clinic, patient);
            if (binding.isEmpty()) return List.of();
            requireBinding(runtime.current(), binding.get(), patient);
            sending[0] = runtime.outbox().sendingChoice(runtime.current().clinic, binding.get().recipientId())
                    .map(choice -> new Sending(choice.stopped(), choice.by(), Instant.ofEpochSecond(choice.at()))).orElse(null);
            var rows = runtime.devices().historyForUpdate(binding.get().id(), 0, 51);
            if (rows.size() > 50) throw unavailable();
            return rows.stream().filter(row -> row.current() && !runtime.outbox().deviceFenced(runtime.current().clinic, row.kid()))
                    .map(row -> new Device(row.kid(), HexFormat.of().formatHex(PortalMyCarlosDeviceApprovalCodec.exact32(row.kid())), row.acceptedAt())).toList();
        });
        var references = transactions.withApprovalState(() -> runtime.outbox().historyReferences(runtime.current().clinic, patient, before, 21));
        List<Delivery> deliveries = new ArrayList<>();
        for (var reference : references.stream().limit(20).toList()) {
            var snapshot = transactions.withApprovalState(() -> runtime.sender().load(runtime.outbox().find(reference.id()).orElseThrow(PortalMyCarlosDeliveryApplicationService::unavailable)));
            if (!source.equals(snapshot.sourceDocumentId())) continue;
            String state = runtime.sender().status(info, patient, snapshot.deliveryId(), snapshot.device().kid()).name().toLowerCase(java.util.Locale.ROOT);
            deliveries.add(new Delivery(snapshot.deliveryId(), snapshot.device().kid(), Instant.ofEpochSecond(snapshot.createdAt()), state));
        }
        String next = references.size() > 20 ? Long.toString(references.get(19).id()) : null;
        return new State(document.getDocdesc(), devices, deliveries, next, null, serviceDate(document), sending[0]);
    }

    public State send(LoggedInInfo info, int patient, int documentId, String deliveryId, String deviceKid,
            PatientPortalService portal) throws IOException {
        requireStaff(info, patient);
        PortalMyCarlosDeliveryCodec.uuid(deliveryId, true);
        PortalMyCarlosDeviceApprovalCodec.exact32(deviceKid);
        var document = document(info, patient, documentId);
        var runtime = runtime(portal);
        String source = sourceId(documentId);
        latestStop(runtime.sync());
        refuseIfStopped(transactions, runtime.bindings(), runtime.outbox(), runtime.current().clinic, patient);
        var existing = transactions.withApprovalState(() -> runtime.outbox().findForDelivery(runtime.current().clinic, deliveryId));
        long rowId;
        if (!existing.isEmpty()) {
            if (existing.size() != 1) throw unavailable();
            var row = existing.getFirst();
            var saved = runtime.sender().load(row);
            if (row.demographicNo() != patient || !deviceKid.equals(row.deviceKid()) || !source.equals(saved.sourceDocumentId())) throw unavailable();
            rowId = row.id(); // Retry the exact already staged bytes, including after a lost result.
        } else {
            Target target = transactions.withSigningInventory(inventory -> {
                var binding = runtime.bindings().findByClinicPatientForUpdate(runtime.current().clinic, patient).orElseThrow(PortalMyCarlosDeliveryApplicationService::unavailable);
                requireBinding(runtime.current(), binding, patient);
                var device = runtime.devices().findByKidForUpdate(deviceKid).orElseThrow(PortalMyCarlosDeliveryApplicationService::unavailable);
                if (!device.current() || device.bindingId() != binding.id() || runtime.outbox().deviceFenced(runtime.current().clinic, deviceKid)) throw unavailable();
                var identity = PortalMyCarlosSigningIdentity.currentPublicKey();
                var catalogue = inventory.orElseThrow(PortalMyCarlosDeliveryApplicationService::unavailable);
                if (!catalogue.clinicId().equals(runtime.current().clinic) || catalogue.publication().keys().stream().noneMatch(
                        key -> key.kid().equals(identity.kid()) && key.spki().equals(identity.spki()) && "active".equals(key.status()))) throw unavailable();
                return new Target(binding, device, identity);
            });
            long created = clock.instant().getEpochSecond();
            if (created < 0 || created > Long.MAX_VALUE - PortalMyCarlosDeliveryCodec.MAX_LIFETIME) throw unavailable();
            DocumentManifest manifest = manifest(info, patient, document, source, target.binding().recipientId(), runtime.current().clinic, created);
            // Validate all frozen wire metadata before rendering or signing the original.
            var details = deliveryDocument(manifest);
            var signing = PDFSigningConfig.fromCarlosProperties();
            try (var working = EmailComposeWorkingDirectory.create()) {
                // Reuse the existing permission-aware renderer and private temp custody, with no email log or SMTP work.
                var rendered = working.adoptGeneratedPdf(renderer.renderDocument(info, DocumentType.DOC, documentId));
                byte[] original = PortalMyCarlosSignedOriginal.sign(rendered, manifest, signing, target.signer(), working);
                var keys = new DeviceKeys(target.accepted().kid(), target.accepted().x25519(), target.accepted().ed25519());
                var copy = PortalMyCarlosDeliveryComposer.composeWithSigner(deliveryId, target.binding().recipientId(), keys, details,
                        original, created, created + PortalMyCarlosDeliveryCodec.MAX_LIFETIME, target.signer(),
                        (payload, kid) -> PDFSigningUtil.signMyCarlosPayload(payload, kid, signing));
                var snapshot = new PortalMyCarlosDeliverySnapshot(runtime.current().clinic, patient, target.binding().recipientId(),
                        runtime.current().publicBase, portal.myCarlosDeliveryTarget(patient).toASCIIString(), hex(runtime.current().hash()),
                        target.accepted().id(), target.accepted().version(), hex(target.accepted().acceptanceHash()), deliveryId,
                        keys, target.signer().kid(), copy.documentSha256(), copy.ciphertextSha256(), created,
                        copy.expiresAt(), copy.bodySha256(), copy.uploadBody(), source);
                try { rowId = runtime.sender().stage(info, copy, snapshot); }
                catch (PortalMyCarlosDeliveryOutboxService.ImmutableConflict race) {
                    var winner = transactions.withApprovalState(() -> runtime.outbox().find(runtime.current().clinic, deliveryId, deviceKid).orElseThrow(() -> race));
                    var saved = runtime.sender().load(winner);
                    if (winner.demographicNo() != patient || !source.equals(saved.sourceDocumentId())) throw race;
                    rowId = winner.id();
                }
            } catch (io.github.carlos_emr.carlos.utility.PDFGenerationException failure) {
                throw new IOException("myCarlos document could not be rendered");
            }
        }
        sendAudited(info, patient, deliveryId, existing.isEmpty() ? "new" : "retry", runtime.sender()::send, rowId);
        return read(info, patient, documentId, 0, portal);
    }

    /**
     * Reads the portal's delivery feed once before a send, so a patient's "stop sending" made since the last
     * collection is applied (and that patient's copies fenced) before anything is staged or uploaded. Best effort:
     * the portal enforces the stop itself (409 {@code sending_stopped}), so a feed that is busy, quarantined or
     * unreachable, or a collection the database refuses, leaves the send to that refusal rather than failing it
     * here. That includes every {@link IllegalStateException} from {@code poll()}: a disabled or changed
     * configuration, a lost writer lease, a binding that needs reconciliation, and also a sync service wired
     * without its own transaction boundary, which is a programming error but leaves the portal's refusal in place
     * all the same. Other failures (a security refusal, any other runtime error) still end the send.
     */
    static void latestStop(PortalMyCarlosDeliverySyncService sync) {
        try { sync.poll(); }
        catch (PatientPortalException | IllegalStateException unavailableFeed) {
            logger.info("myCarlos delivery feed not read before a send; the portal still enforces a stop");
        }
        // The collection rolled back. Only the class is logged: a database message can carry row values.
        catch (PersistenceException | DataAccessException | TransactionException failedCollection) {
            logger.warn("myCarlos delivery feed not stored before a send ({}); the portal still enforces a stop",
                    failedCollection.getClass().getSimpleName());
        }
    }

    /**
     * Refuses a staff send, a new copy or a retry alike, when the patient asked the clinic to stop sending to
     * myCarlos and has not resumed. Runs after {@link #latestStop} and before anything is staged, read for a retry
     * or uploaded, so the refusal is {@link SendingStopped} (staff are told only the patient can lift it), not the
     * outbox's general "unavailable". A patient with no binding has no stop to honour here; the send then fails
     * later for the missing binding.
     */
    static void refuseIfStopped(PortalMyCarlosDeviceApprovalTransactions transactions, PortalMyCarlosPatientBindingDao bindings,
            PortalMyCarlosDeliveryOutboxDao outbox, String clinic, int patient) {
        boolean stopped = transactions.withApprovalState(() -> bindings.findByClinicPatientForUpdate(clinic, patient)
                .map(binding -> outbox.sendingStopped(clinic, binding.recipientId())).orElse(false));
        if (stopped) throw new SendingStopped();
    }

    /**
     * A send is a disclosure of the patient's document outside CARLOS, so its audit entry is written BEFORE the
     * saved copy can leave: no upload attempt without a log entry. "how" is "new" for a copy staged by this request
     * and "retry" for a lost reply's saved copy.
     *
     * <p>A copy the portal refused because the patient stopped sending ({@code STOPPED}: the stop came after the
     * feed read before this send) is {@link SendingStopped}, the same answer as a stop CARLOS already knew of, so
     * staff are told only the patient can lift it and the page stops offering Send. The copy is fenced; the stop
     * itself is still recorded only by the feed's event.
     */
    static PortalMyCarlosDeliveryOutboxService.SendResult sendAudited(LoggedInInfo info, int patient, String deliveryId,
            String how, java.util.function.LongFunction<PortalMyCarlosDeliveryOutboxService.SendResult> sender, long rowId) {
        PortalMyCarlosAuditTrail.delivery(info, PortalMyCarlosAuditTrail.DELIVERY_SEND, patient, deliveryId, how);
        var result = sender.apply(rowId);
        if (result == PortalMyCarlosDeliveryOutboxService.SendResult.STOPPED) throw new SendingStopped();
        return result;
    }

    /**
     * A retry of a saved copy by Check status: logged after the attempt, and only when a copy was really claimed (a
     * row another worker holds or that is already past sending is not a disclosure by this staff member).
     */
    static PortalMyCarlosDeliveryOutboxService.SendResult retryAudited(LoggedInInfo info, int patient, String deliveryId,
            java.util.function.LongFunction<PortalMyCarlosDeliveryOutboxService.SendResult> sender, long rowId) {
        var result = sender.apply(rowId);
        if (result != PortalMyCarlosDeliveryOutboxService.SendResult.NOT_CLAIMED) {
            PortalMyCarlosAuditTrail.delivery(info, PortalMyCarlosAuditTrail.DELIVERY_RETRY, patient, deliveryId, result.name());
        }
        return result;
    }

    /** Explicit staff check: retry pending exact bodies, then collect and verify delivery evidence. */
    public State refresh(LoggedInInfo info, int patient, int documentId, PatientPortalService portal) {
        requireStaff(info, patient);
        document(info, patient, documentId);
        var runtime = runtime(portal);
        String source = sourceId(documentId);
        var references = transactions.withApprovalState(() -> runtime.outbox().historyReferences(runtime.current().clinic, patient, 0, 20));
        for (var reference : references) {
            var saved = transactions.withApprovalState(() -> runtime.sender().load(runtime.outbox().find(reference.id()).orElseThrow(PortalMyCarlosDeliveryApplicationService::unavailable)));
            if (source.equals(saved.sourceDocumentId())) retryAudited(info, patient, saved.deliveryId(), runtime.sender()::send, reference.id());
        }
        String sync = runtime.sync().poll().name().toLowerCase(java.util.Locale.ROOT);
        var state = read(info, patient, documentId, 0, portal);
        return new State(state.title(), state.devices(), state.deliveries(), state.nextCursor(), sync, state.serviceDate(), state.sending());
    }

    /** PDF null and delivery empty string are the explicit v1 representations of an unknown date. */
    static PortalMyCarlosDeliveryComposer.Document deliveryDocument(DocumentManifest manifest) {
        return new PortalMyCarlosDeliveryComposer.Document(manifest.clinicId(), manifest.clinicName(), manifest.providerName(),
                manifest.patientName(), manifest.patientBirthDate(), manifest.documentTitle(), manifest.documentType(),
                manifest.serviceDate() == null ? "" : manifest.serviceDate());
    }

    private static String serviceDate(Document document) {
        if (document.getObservationdate() == null) return null;
        return document.getObservationdate() instanceof java.sql.Date sqlDate ? sqlDate.toLocalDate().toString()
                : Instant.ofEpochMilli(document.getObservationdate().getTime()).atZone(ZoneId.systemDefault()).toLocalDate().toString();
    }

    DocumentManifest manifest(LoggedInInfo info, int patient, Document document, String source,
            String recipient, String clinicId, long created) {
        String date = serviceDate(document);
        var chart = demographics.getDemographic(info, patient);
        var clinic = clinics.getClinic();
        if (chart == null || clinic == null || info.getLoggedInProvider() == null) throw unavailable();
        String name = required(chart.getLastName()) + ", " + required(chart.getFirstName());
        String birth;
        try { birth = LocalDate.of(Integer.parseInt(chart.getYearOfBirth()), Integer.parseInt(chart.getMonthOfBirth()), Integer.parseInt(chart.getDateOfBirth())).toString(); }
        catch (RuntimeException invalidChartDate) { throw unavailable(); }
        return new DocumentManifest(source, 1, created, clinicId, required(clinic.getClinicName()),
                required(info.getLoggedInProvider().getFormattedName()), recipient, name, birth,
                required(document.getDocdesc()), "document", date);
    }
    private static void requireBinding(Current cfg, PortalMyCarlosPatientBinding b, int patient) {
        if (!b.clinicId().equals(cfg.clinic) || b.demographicNo() != patient || !b.publicBase().equals(cfg.publicBase)
                || !b.internalOrigin().equals(cfg.internalOrigin) || !b.configHash().equals(cfg.hash())) throw unavailable();
    }
    private static String required(String value) { if (value == null || value.isBlank()) throw unavailable();
        return value; }
    private static String hex(PortalMyCarlosDeviceApprovalTypes.Bytes bytes) { return HexFormat.of().formatHex(bytes.copy()); }
    private static IllegalStateException unavailable() { return new IllegalStateException("myCarlos delivery is unavailable or changed"); }
}
