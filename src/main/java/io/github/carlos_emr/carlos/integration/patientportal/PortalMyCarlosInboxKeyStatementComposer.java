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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes the clinic's signed statements about its inbox key: the key patients' apps seal to when
 * they send the clinic something ({@code mycarlos-send/1}).
 *
 * <p>An app never takes the inbox key on the portal's word. It seals only to a key named by a
 * statement that the clinic signing key signed, that is {@code active} and that is inside its
 * validity. So a statement is short-lived (at most 30 days) and is written again at every
 * publication: letting it run out is how a key stops being used by an app that never saw its
 * revocation. A revoked key gets a statement saying so, at a serial above its last active one.
 *
 * <p><strong>Only the active statement is published today.</strong> The portal holds one
 * statement per clinic, so {@link PortalMyCarlosInboxKeyPublicationService} sends the active
 * key's and nothing else; {@link #statements} composes the revocations too, ready for a portal
 * that can carry them, and has no caller in production yet. Until then a key stops being used
 * by rotation alone: apps take the new active statement at their next fetch, and an app that
 * never fetches stops sealing to the old key when its statement runs out, at most 30 days on.
 *
 * <p>Pure. Each statement is checked with the app's own rules before it is signed.
 *
 * @since 2026-12-15
 */
final class PortalMyCarlosInboxKeyStatementComposer {
    /** Start the validity this far back, so an app whose clock runs a little behind still accepts it. */
    static final long BACKDATE_SECONDS = PortalMyCarlosSendContract.CREATED_SKEW_SECONDS;

    private PortalMyCarlosInboxKeyStatementComposer() {}

    /**
     * Every statement a keyring calls for: the active key's first, then one per revoked key.
     * A retired key (rotated out, never revoked) gets none: its last statement runs out by itself.
     * Not published as a list yet (see the class comment); the publication job sends the first.
     *
     * @param clinicId the clinic's portal id
     * @param keyring the clinic's inbox keys
     * @param now Unix seconds
     * @param signer the clinic signing key
     * @return the compact signed statements, the active key's first
     * @throws IllegalStateException when a statement would not pass the app's check or cannot be signed
     */
    static List<String> statements(String clinicId, PortalMyCarlosInboxKeyring keyring, long now,
            PortalMyCarlosSendCompactComposer signer) {
        List<String> out = new ArrayList<>();
        out.add(statement(clinicId, keyring.active(), "active", now, signer));
        for (PortalMyCarlosInboxKeyring.Entry revoked : keyring.revoked()) {
            out.add(statement(clinicId, revoked, PortalMyCarlosSendContract.REVOKED, now, signer));
        }
        return List.copyOf(out);
    }

    static String statement(String clinicId, PortalMyCarlosInboxKeyring.Entry key, String status, long now,
            PortalMyCarlosSendCompactComposer signer) {
        long notBefore = Math.max(0, now - BACKDATE_SECONDS);
        Map<String, Object> statement = new LinkedHashMap<>();
        statement.put("clinic_id", clinicId);
        statement.put("kid", key.kid());
        statement.put("not_after", notBefore + PortalMyCarlosSendContract.INBOX_KEY_VALIDITY_MAX_SECONDS);
        statement.put("not_before", notBefore);
        statement.put("public_key", PortalMyCarlosSendJson.base64Url(key.publicKey().copy()));
        statement.put("serial", key.serial());
        statement.put("signer_kid", signer.kid());
        statement.put("status", status);
        statement.put("typ", PortalMyCarlosSendContract.INBOX_KEY_TYPE);
        statement.put("v", PortalMyCarlosSendContract.VERSION);
        // The app's own check, for an app that has seen nothing yet. A revocation must be refused
        // for exactly one reason: that it is one.
        String answer = PortalMyCarlosSendContract.checkInboxKey(statement, now, clinicId, null);
        String revoked = PortalMyCarlosSendContract.REVOKED;
        String expected = revoked.equals(status) ? revoked : null;
        if (!java.util.Objects.equals(answer, expected)) {
            throw new IllegalStateException("myCarlos inbox key statement is not valid: " + answer);
        }
        return signer.compact(PortalMyCarlosSendContract.SignedObject.INBOX_KEY, statement);
    }
}
