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
package io.github.carlos_emr.carlos.integration.patientportal;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.DeviceKeys;
import io.github.carlos_emr.carlos.utility.PDFSigningConfig;
import io.github.carlos_emr.carlos.utility.PDFSigningUtil;
import jakarta.persistence.EntityManagerFactory;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * "Ask the patient to send something": staff name what they need and why, and every myCarlos app
 * the patient has connected shows the request ({@code mycarlos-send/1}).
 *
 * <p>The request is signed with the clinic signing key and sealed to each of the patient's accepted
 * devices here. The portal carries the sealed copies and never sees the provider's name or the
 * words. CARLOS keeps its own record of what was asked.
 *
 * <p>Limits, all decided by the clinic's own record: at most {@value #MAX_OPEN_PER_PATIENT} open
 * requests for a patient, and one per requesting provider; a request asks for at most ten files and
 * lasts at most 30 days.
 *
 * <p>The order is: record the request as open, then tell the portal. When the portal definitely
 * refuses, the record is closed again, since the patient never saw it. When the answer is lost
 * (a timeout), the record stays open: the patient may have received it.
 *
 * <p>The caller has already decided that this staff member may ask this patient
 * ({@code _portal.upload_request}, write). Nothing here logs the words or puts them in an exception.
 *
 * @since 2026-12-15
 */
@Service
public class PortalUploadRequestService {
    static final int MAX_OPEN_PER_PATIENT = 3;
    public static final int DEFAULT_DAYS = 7;
    public static final int MAX_DAYS = 30;
    public static final int DEFAULT_FILES = PortalMyCarlosSendContract.REQUEST_MAX_FILES_DEFAULT;
    private static final long DAY_SECONDS = 86_400;
    private static final int DEVICE_PAGE = 50;
    private static final int MAX_DEVICE_PAGES = 20;

    /** Why a request was not made, as a fixed word the screen turns into a sentence. */
    public static final class Refusal extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final String reason;

        Refusal(String reason) {
            super("upload request was not made: " + reason);
            this.reason = reason;
        }

        /**
         * One of: {@code disabled}, {@code not_connected} (no myCarlos app connected),
         * {@code patient_limit}, {@code provider_limit}, {@code signing_unavailable},
         * {@code devices_changed}, {@code too_many_devices}, {@code portal_refused}, {@code outcome_unknown}, or a contract
         * rule such as {@code need_too_long}, {@code why_empty} or {@code need_forbidden_character}.
         */
        public String reason() {
            return reason;
        }
    }

    /** What staff ask for. The names are display text; the numbers are CARLOS provider numbers. */
    public record Ask(int demographicNo, String requestingProviderNo, String requestingProviderName,
            String createdByProviderNo, String need, String why, int maxFiles, int days) {
        @Override
        public String toString() {
            return "UploadRequestAsk[REDACTED]";
        }
    }

    /** One request as the clinic's record shows it. */
    public record Listed(String requestRef, String providerNo, String need, String why, int maxFiles,
            long createdAt, long expiresAt, String state) {
        @Override
        public String toString() {
            return "UploadRequestListed[REDACTED]";
        }
    }

    private final PortalMyCarlosDeviceApprovalTransactions transactions;
    private final PortalMyCarlosPatientBindingDao bindings;
    private final PortalMyCarlosAcceptedDeviceDao devices;
    private final PortalUploadRequestDao requests;
    private final BooleanSupplier enabled;
    private final Supplier<String> clinicId;
    private final Supplier<PortalMyCarlosSendCompactComposer> signer;
    private final Supplier<String> newRequestRef;
    private final Clock clock;

    @Autowired
    public PortalUploadRequestService(PortalMyCarlosDeviceApprovalTransactions transactions,
            EntityManagerFactory factory) {
        this(transactions, new PortalMyCarlosPatientBindingDao(factory), new PortalMyCarlosAcceptedDeviceDao(factory),
                new PortalUploadRequestDao(factory), PortalMyCarlosSendSettings::isEnabled,
                () -> PatientPortalSettings.fromCarlosProperties().clinicId(),
                PortalUploadRequestService::clinicSigner, PortalUploadRequestComposer::newRequestRef,
                Clock.systemUTC());
    }

    PortalUploadRequestService(PortalMyCarlosDeviceApprovalTransactions transactions,
            PortalMyCarlosPatientBindingDao bindings, PortalMyCarlosAcceptedDeviceDao devices,
            PortalUploadRequestDao requests, BooleanSupplier enabled, Supplier<String> clinicId,
            Supplier<PortalMyCarlosSendCompactComposer> signer, Supplier<String> newRequestRef, Clock clock) {
        this.transactions = Objects.requireNonNull(transactions);
        this.bindings = Objects.requireNonNull(bindings);
        this.devices = Objects.requireNonNull(devices);
        this.requests = Objects.requireNonNull(requests);
        this.enabled = Objects.requireNonNull(enabled);
        this.clinicId = Objects.requireNonNull(clinicId);
        this.signer = Objects.requireNonNull(signer);
        this.newRequestRef = Objects.requireNonNull(newRequestRef);
        this.clock = Objects.requireNonNull(clock);
    }

    /** True when the clinic has turned the feature on. */
    public boolean isEnabled() {
        return enabled.getAsBoolean();
    }

    /**
     * Makes one request and sends it to the patient's apps.
     *
     * @param ask what is asked for; {@code maxFiles} 1 to 10, {@code days} 1 to 30
     * @param portal the portal client
     * @param staff the acting staff member's portal identity, holding the upload request permission
     * @return the request as recorded
     * @throws Refusal when the request was not made, or may not have reached the patient
     */
    public Listed ask(Ask ask, PatientPortalService portal, PatientPortalStaffContext staff) {
        Objects.requireNonNull(ask);
        Objects.requireNonNull(portal);
        Objects.requireNonNull(staff);
        if (!enabled.getAsBoolean()) {
            throw new Refusal("disabled");
        }
        if (ask.demographicNo() <= 0 || isBlank(ask.requestingProviderNo()) || isBlank(ask.createdByProviderNo())) {
            throw new IllegalArgumentException("an upload request needs a patient and a provider");
        }
        if (ask.days() < 1 || ask.days() > MAX_DAYS) {
            throw new Refusal("lifetime_too_long");
        }
        String clinic = clinicId.get();
        long now = clock.instant().getEpochSecond();
        PortalMyCarlosSendCompactComposer signing;
        try {
            signing = signer.get();
        } catch (RuntimeException unavailable) {
            // Key store diagnostics stay out of what the screen can show.
            throw new Refusal("signing_unavailable");
        }
        var composerAsk = new PortalUploadRequestComposer.Ask(ask.requestingProviderName(), ask.need(), ask.why(),
                ask.maxFiles(), PortalMyCarlosSendContract.PHASE1_MESSAGE_MAX_BYTES, now, now + ask.days() * DAY_SECONDS);

        record Recorded(PortalUploadRequestComposer.Composed composed, PortalUploadRequestDao.Row row) {}
        Recorded recorded = transactions.withApprovalState(() -> {
            var binding = bindings.findByClinicPatientForUpdate(clinic, ask.demographicNo())
                    .orElseThrow(() -> new Refusal("not_connected"));
            List<DeviceKeys> current = new ArrayList<>();
            // The history holds removed devices too, so read all of it: a patient who has replaced
            // many phones still has the current one at the end.
            long after = 0;
            for (int page = 0; page < MAX_DEVICE_PAGES; page++) {
                List<PortalMyCarlosAcceptedDevice> history = devices.historyForUpdate(binding.id(), after, DEVICE_PAGE);
                for (PortalMyCarlosAcceptedDevice device : history) {
                    after = device.id();
                    if (device.current()) {
                        current.add(new DeviceKeys(device.kid(), device.x25519(), device.ed25519()));
                    }
                }
                if (history.size() < DEVICE_PAGE) {
                    break;
                }
            }
            if (current.size() > PortalUploadRequestComposer.MAX_DEVICES) {
                // Sealing to only some devices would leave the patient's other apps silent.
                throw new Refusal("too_many_devices");
            }
            if (current.isEmpty()) {
                throw new Refusal("not_connected");
            }
            // Two staff asking at once cannot both pass the limits: this transaction already
            // holds the patient's binding row, so the second waits and then reads the first's row.
            List<PortalUploadRequestDao.Row> open = requests.openForPatientForUpdate(clinic, ask.demographicNo(), now);
            if (open.stream().anyMatch(row -> row.providerNo().equals(ask.requestingProviderNo()))) {
                throw new Refusal("provider_limit");
            }
            if (open.size() >= MAX_OPEN_PER_PATIENT) {
                throw new Refusal("patient_limit");
            }
            PortalUploadRequestComposer.Composed composed;
            try {
                composed = PortalUploadRequestComposer.compose(newRequestRef.get(), clinic, binding.recipientId(),
                        current, composerAsk, signing);
            } catch (PortalUploadRequestComposer.Refused rule) {
                throw new Refusal(rule.reason());
            } catch (IllegalStateException unavailable) {
                throw new Refusal("signing_unavailable");
            }
            var row = requests.insert(new PortalUploadRequestDao.Row(0, clinic, composed.requestRef(),
                    ask.demographicNo(), composed.recipientId(), ask.requestingProviderNo(), ask.need(), ask.why(),
                    composed.maxFiles(), composed.maxBytes(), composed.createdAt(), composed.expiresAt(),
                    composed.signerKid(), composed.signed(), sha256(composed.signed()), PortalUploadRequestDao.OPEN,
                    null, ask.createdByProviderNo(), now, 0));
            return new Recorded(composed, row);
        });

        try {
            portal.createUploadRequest(ask.demographicNo(), recorded.composed(), staff);
        } catch (PatientPortalException failure) {
            if (failure.isRequestNotSent() || definiteRefusal(failure)) {
                // The patient never saw it: close the record so it does not count against the limits.
                transactions.withApprovalState(() -> requests.closeOpen(recorded.row(), PortalUploadRequestDao.WITHDRAWN,
                        clock.instant().getEpochSecond()));
                String detail = failure.detail();
                if ("device_not_accepted".equals(detail)) {
                    throw new Refusal("devices_changed");
                }
                if (PatientPortalException.MODULE_DISABLED_DETAIL.equals(detail)) {
                    throw new Refusal("disabled");
                }
                if (PatientPortalException.ACCOUNT_NOT_FOUND_DETAIL.equals(detail)) {
                    throw new Refusal("not_connected");
                }
                throw new Refusal("portal_refused");
            }
            throw new Refusal("outcome_unknown");
        }
        return listed(recorded.row());
    }

    /** The patient's latest requests, newest first, with a past-due open request shown as expired. */
    public List<Listed> latest(int demographicNo, int limit) {
        if (!enabled.getAsBoolean()) {
            return List.of();
        }
        String clinic = clinicId.get();
        long now = clock.instant().getEpochSecond();
        return transactions.withApprovalState(() -> requests.latestForPatient(clinic, demographicNo, limit)).stream()
                .map(row -> PortalUploadRequestDao.OPEN.equals(row.state()) && !row.openAt(now)
                        ? new Listed(row.requestRef(), row.providerNo(), row.need(), row.why(), row.maxFiles(),
                                row.createdAt(), row.expiresAt(), "expired")
                        : listed(row))
                .toList();
    }

    private static Listed listed(PortalUploadRequestDao.Row row) {
        return new Listed(row.requestRef(), row.providerNo(), row.need(), row.why(), row.maxFiles(), row.createdAt(),
                row.expiresAt(), row.state());
    }

    /** A 4xx the portal answered itself: the request was read and not stored. */
    private static boolean definiteRefusal(PatientPortalException failure) {
        int status = failure.statusCode();
        return status == 404 || status == 409 || status == 422 || status == 403;
    }

    private static PortalMyCarlosSendCompactComposer clinicSigner() {
        PDFSigningConfig signing = PDFSigningConfig.fromCarlosProperties();
        return new PortalMyCarlosSendCompactComposer(PortalMyCarlosSigningIdentity.currentPublicKey(),
                (payload, kid) -> PDFSigningUtil.signMyCarlosPayload(payload, kid, signing));
    }

    private static byte[] sha256(String signed) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(signed.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
