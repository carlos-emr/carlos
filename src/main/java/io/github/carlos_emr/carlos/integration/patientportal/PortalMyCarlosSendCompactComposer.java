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

import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Map;

/**
 * Signs one {@code mycarlos-send/1} object with the clinic signing key and gives its compact form,
 * {@code b64url(canonical payload).b64url(signature)}.
 *
 * <p>The signature is ES256 as 64 raw bytes (r then s), over {@code frame(domain, payload)}: the
 * domain is the object's own, so a signature made for a request is never one for a statement, an
 * acknowledgement or a delivery manifest, which the same key also signs. Before anything leaves,
 * the signature is verified here against the public key that will be published under the same
 * {@code kid}: a key store that answers with another key's signature is caught at the clinic, not
 * by every patient's app refusing the object.
 *
 * <p>Nothing here logs or puts a payload in an exception: a request carries staff-written words.
 *
 * @since 2026-12-15
 */
final class PortalMyCarlosSendCompactComposer {
    private final PatientPortalClinicKeysPublishRequest.Key identity;
    private final PortalMyCarlosDeliveryComposer.SignBytes signer;

    /**
     * @param identity the active clinic signing key as it is published to the portal
     * @param signer signs the exact bytes it is given with that key, as 64 raw bytes
     */
    PortalMyCarlosSendCompactComposer(PatientPortalClinicKeysPublishRequest.Key identity,
            PortalMyCarlosDeliveryComposer.SignBytes signer) {
        if (identity == null || signer == null || !"active".equals(identity.status())) {
            throw unavailable();
        }
        this.identity = identity;
        this.signer = signer;
    }

    /** The id of the signing key, which a signed object names in {@code kid} or {@code signer_kid}. */
    String kid() {
        return identity.kid();
    }

    /**
     * @param object which of the contract's objects this is; it fixes the signing domain
     * @param value the object's fields
     * @return the compact signed form, ASCII
     * @throws IllegalStateException when the key is unavailable or its signature does not verify
     */
    String compact(PortalMyCarlosSendContract.SignedObject object, Map<String, Object> value) {
        byte[] payload = PortalMyCarlosSendJson.canonical(value);
        byte[] input = object.signingInput(payload);
        try {
            byte[] signature = signer.sign(input.clone(), identity.kid());
            if (signature == null || signature.length != 64) {
                throw unavailable();
            }
            Signature check = Signature.getInstance("SHA256withECDSAinP1363Format");
            check.initVerify(publicKey());
            check.update(input);
            if (!check.verify(signature)) {
                throw unavailable();
            }
            return PortalMyCarlosSendJson.base64Url(payload) + "." + PortalMyCarlosSendJson.base64Url(signature);
        } catch (IllegalStateException failure) {
            throw failure;
        } catch (Exception failure) {
            // Key store and provider diagnostics do not cross this boundary.
            throw unavailable();
        }
    }

    private PublicKey publicKey() throws Exception {
        byte[] spki = Base64.getUrlDecoder().decode(identity.spki());
        return KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(spki));
    }

    private static IllegalStateException unavailable() {
        return new IllegalStateException("myCarlos clinic signing key is unavailable");
    }
}
