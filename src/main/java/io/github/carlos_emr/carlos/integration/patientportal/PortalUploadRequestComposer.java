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

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.Bytes;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.DeviceKeys;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bouncycastle.crypto.hpke.HPKE;

/**
 * Builds one upload request ("the clinic asks the patient to send something") as the
 * {@code mycarlos-send/1} contract defines it: the clinic-signed object, and one copy of it sealed
 * to each of the patient's accepted devices.
 *
 * <p>The portal gets only the opaque reference, the limits and the sealed copies; the provider's
 * name and the words go to the devices and are never readable by it. Every copy carries the same
 * signed request and the same {@code request_ref}.
 *
 * <p>Pure: the caller decides who may ask, for which patient, and stores and sends the result. The
 * request is checked with the app's own rules before it is signed, so CARLOS never signs a request
 * the app would refuse; {@link Refused} carries the contract's reason (for example
 * {@code need_too_long}) so the screen can say which field to fix. No reason, exception or
 * {@code toString} here carries the words.
 *
 * @since 2026-12-15
 */
final class PortalUploadRequestComposer {
    /** The most devices one request is sealed to; a patient has a handful. */
    static final int MAX_DEVICES = 16;

    private static final SecureRandom RANDOM = new SecureRandom();

    private PortalUploadRequestComposer() {}

    /** What staff ask for. {@code provider} is the requesting provider's display name. */
    record Ask(String provider, String need, String why, int maxFiles, long maxBytes, long createdAt,
            long expiresAt) {
        @Override
        public String toString() {
            return "UploadRequestAsk[REDACTED]";
        }
    }

    /** One device's copy: the device's key id and {@code enc} (32 bytes) followed by the ciphertext. */
    record Copy(String deviceKeyId, Bytes sealed) {
        @Override
        public String toString() {
            return "UploadRequestCopy[REDACTED]";
        }
    }

    /** A composed request: what CARLOS keeps, and what goes to the portal. */
    record Composed(String requestRef, String recipientId, String signerKid, String signed, long createdAt,
            long expiresAt, int maxFiles, long maxBytes, List<Copy> copies) {
        @Override
        public String toString() {
            return "UploadRequest[REDACTED]";
        }
    }

    /** The request breaks one of the contract's rules; {@link #reason()} is the contract's word for it. */
    static final class Refused extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        private final String reason;

        Refused(String reason) {
            super("upload request is not allowed by the contract");
            this.reason = reason;
        }

        String reason() {
            return reason;
        }
    }

    /** A new reference: 22 characters of base64url, 128 random bits, never derived from a chart. */
    static String newRequestRef() {
        byte[] random = new byte[16];
        RANDOM.nextBytes(random);
        return PortalMyCarlosSendJson.base64Url(random);
    }

    /**
     * @param requestRef the request's reference, from {@link #newRequestRef()}
     * @param clinicId the clinic's portal id
     * @param recipientId the patient's binding
     * @param devices the patient's accepted devices, at least one
     * @param ask what is asked for
     * @param signer the clinic signing key
     * @throws Refused when the request breaks a contract rule
     * @throws IllegalArgumentException when there is no device, too many, or one twice
     * @throws IllegalStateException when the signing key is unavailable or a copy cannot be sealed
     */
    static Composed compose(String requestRef, String clinicId, String recipientId,
            List<DeviceKeys> devices, Ask ask, PortalMyCarlosSendCompactComposer signer) {
        if (devices == null || devices.isEmpty() || devices.size() > MAX_DEVICES || ask == null || signer == null) {
            throw new IllegalArgumentException("upload request has no usable device list");
        }
        Set<String> seen = new HashSet<>();
        for (DeviceKeys device : devices) {
            if (device == null || !seen.add(device.kid())) {
                throw new IllegalArgumentException("upload request has no usable device list");
            }
        }
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("clinic_id", clinicId);
        request.put("created_at", ask.createdAt());
        request.put("expires_at", ask.expiresAt());
        request.put("kid", signer.kid());
        request.put("max_bytes", ask.maxBytes());
        request.put("max_files", (long) ask.maxFiles());
        request.put("need", ask.need());
        request.put("provider", ask.provider());
        request.put("recipient_id", recipientId);
        request.put("request_ref", requestRef);
        request.put("typ", PortalMyCarlosSendContract.REQUEST_TYPE);
        request.put("v", PortalMyCarlosSendContract.VERSION);
        request.put("why", ask.why());
        // The app's own check, with the clock at the moment of asking: created now, not expired.
        String reason = PortalMyCarlosSendContract.checkRequest(request, ask.createdAt(), clinicId, recipientId,
                PortalMyCarlosSendContract.PHASE1_MESSAGE_MAX_BYTES);
        if (reason != null) {
            throw new Refused(reason);
        }
        String signed = signer.compact(PortalMyCarlosSendContract.SignedObject.REQUEST, request);
        byte[] plaintext = signed.getBytes(StandardCharsets.US_ASCII);
        List<Copy> copies = new ArrayList<>();
        try {
            for (DeviceKeys device : devices) {
                copies.add(new Copy(device.kid(), new Bytes(seal(plaintext, requestRef, recipientId, device))));
            }
        } finally {
            Arrays.fill(plaintext, (byte) 0);
        }
        return new Composed(requestRef, recipientId, signer.kid(), signed, ask.createdAt(), ask.expiresAt(),
                ask.maxFiles(), ask.maxBytes(), List.copyOf(copies));
    }

    /** HPKE base mode to the device's X25519 key, with the request's own info and AAD. */
    private static byte[] seal(byte[] plaintext, String requestRef, String recipientId,
            DeviceKeys device) {
        try {
            HPKE hpke = PortalMyCarlosDeliveryComposer.hpke();
            var context = hpke.setupBaseS(hpke.deserializePublicKey(device.x25519().copy()),
                    PortalMyCarlosSendContract.REQUEST_SEAL_INFO);
            byte[] ciphertext = context.seal(
                    PortalMyCarlosSendContract.requestSealAad(requestRef, recipientId, device.kid()), plaintext);
            return ByteBuffer.allocate(32 + ciphertext.length).put(context.getEncapsulation()).put(ciphertext)
                    .array();
        } catch (Exception failure) {
            // Provider diagnostics could name key bytes; nothing crosses this boundary.
            throw new IllegalStateException("upload request copy could not be sealed");
        }
    }
}
