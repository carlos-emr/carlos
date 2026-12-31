/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.lab.service;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.spec.SecretKeySpec;
import org.apache.commons.codec.binary.Base64;
import org.apache.logging.log4j.Logger;

/**
 * The encryption and the signature of the messages that laboratory interfaces send. The senders determine both, so nothing here can
 * change before they do; a new format is planned in issue #3413.
 */
final class SignedLabMessage {

    private static final Logger LOG = MiscUtils.getLogger();

    private SignedLabMessage() {
    }

    /**
     * @param key the AES key of the message, encrypted with the public key of this server
     * @return the message, which is decrypted while it is read
     */
    // ECB_MODE / CIPHER_INTEGRITY: the payload cipher below is the one the external lab
    // senders encrypt with, and this receiver only decrypts. Substituting an authenticated
    // mode here unilaterally would reject every message those senders produce, so the
    // migration to a versioned AES-GCM format is coordinated in issue #3413 (which names a
    // local replacement as an explicit non-goal). The finding is accepted and tracked there,
    // not dismissed: remove this suppression together with the legacy format.
    @SuppressWarnings("java:S5542") // the format in which outside lab senders encrypt; a new one is planned in issue #3413
    @SuppressFBWarnings(value = {"ECB_MODE", "CIPHER_INTEGRITY"}, justification = "legacy lab upload transport format dictated by external senders; decrypt-only receiver, authenticated-encryption migration tracked in issue #3413")
    static InputStream decrypt(InputStream encrypted, String key, PrivateKey receiverKey) throws GeneralSecurityException {
        // NOTE: PKCS1Padding (PKCS#1 v1.5) is theoretically vulnerable to Bleichenbacher
        // padding oracle attacks. OAEP padding (RSA/ECB/OAEPWithSHA-256AndMGF1Padding)
        // would be more secure, but this protocol is dictated by the external lab system
        // sender which encrypts with PKCS#1 v1.5. Changing the padding here would break
        // decryption of incoming lab uploads. This is decrypt-only (not encrypt), which
        // limits the attack surface. If the external protocol is ever updated, migrate to OAEP.
        Cipher keyCipher = Cipher.getInstance("RSA/ECB/PKCS1Padding"); // NOPMD HardCodedCryptoKey — JCA name, not key material // nosemgrep: java.lang.security.audit.crypto.ecb-cipher.ecb-cipher -- "ECB" is JCA convention for RSA single-block, not AES-ECB mode; PKCS#1v1.5 constraint documented above
        keyCipher.init(Cipher.DECRYPT_MODE, receiverKey);
        byte[] messageKey = keyCipher.doFinal(Base64.decodeBase64(key));

        Cipher messageCipher = Cipher.getInstance("AES");
        messageCipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(messageKey, "AES"));
        return new BufferedInputStream(new CipherInputStream(encrypted, messageCipher));
    }

    /** @return {@code false} also if the signature or the file cannot be read, because then nobody knows who has sent it */
    @SuppressWarnings("java:S4790") // outside lab senders sign with MD5WithRSA; a new format is planned in issue #3413
    static boolean isSignedBy(PublicKey sender, String signature, File message) {
        try (InputStream content = new FileInputStream(message)) {
            // MD5WithRSA is required by the external lab upload protocol for signature
            // verification. Do not change without coordinating with all lab data senders.
            Signature check = Signature.getInstance("MD5WithRSA"); // nosemgrep: java.lang.security.audit.crypto.weak-hash -- external lab protocol requirement
            check.initVerify(sender);
            byte[] part = new byte[1024];
            int read;
            while ((read = content.read(part)) >= 0) {
                check.update(part, 0, read);
            }
            return check.verify(Base64.decodeBase64(signature));
        } catch (IOException | GeneralSecurityException | RuntimeException failure) {
            LOG.error("Error validating signature: {}", LogSafe.exceptionTrace(failure));
            return false;
        }
    }
}
