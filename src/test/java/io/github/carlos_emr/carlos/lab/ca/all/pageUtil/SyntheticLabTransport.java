/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import java.security.KeyPair;
import java.security.Signature;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/** Synthetic messages in the format expected by the signed lab receiver. */
final class SyntheticLabTransport {
    private SyntheticLabTransport() {}

    static SecretKey newMessageKey() throws Exception {
        KeyGenerator generator = KeyGenerator.getInstance("AES");
        generator.init(128);
        return generator.generateKey();
    }

    static byte[] encrypt(SecretKey messageKey, byte[] plaintext) throws Exception {
        Cipher cipher = Cipher.getInstance("AES"); // synthetic legacy transport fixture
        cipher.init(Cipher.ENCRYPT_MODE, messageKey);
        return cipher.doFinal(plaintext);
    }

    static String wrap(KeyPair receiverKeys, SecretKey messageKey) throws Exception {
        // Synthetic sender fixture: keep the receiver's existing legacy PKCS1 wire format.
        // This is test-only usage, not approval or dismissal of a code-scanning finding.
        Cipher cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        cipher.init(Cipher.ENCRYPT_MODE, receiverKeys.getPublic());
        return Base64.getEncoder().encodeToString(cipher.doFinal(messageKey.getEncoded()));
    }

    static String sign(KeyPair signer, byte[] plaintext) throws Exception {
        Signature signature = Signature.getInstance("MD5WithRSA"); // synthetic legacy transport fixture
        signature.initSign(signer.getPrivate());
        signature.update(plaintext);
        return Base64.getEncoder().encodeToString(signature.sign());
    }
}
