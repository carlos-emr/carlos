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
/*
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.admin.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.ProviderException;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Optional;

import org.apache.commons.codec.binary.Base64;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.OscarKeyDao;
import io.github.carlos_emr.carlos.commn.dao.PublicKeyDao;
import io.github.carlos_emr.carlos.commn.model.OscarKey;
import io.github.carlos_emr.carlos.commn.model.PublicKey;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * The key pairs with which the programs of the labs encrypt and sign what they upload: one of CARLOS itself
 * and one for each program. A stored key pair keeps its name for good. It is never overwritten, and no page deletes it.
 *
 * @since 2026-12-31
 */
@Service
public class LabKeyPairService {

    /** The name of the key pair of CARLOS itself. */
    public static final String CARLOS = "oscar";

    private static final Logger LOGGER = MiscUtils.getLogger();
    /** The minimum of NIST SP 800-131A. */
    private static final int KEY_BITS = 2048;
    private static final byte[] SERVER_KEY_CHECK = "CARLOS lab server key check".getBytes(StandardCharsets.US_ASCII);

    private final OscarKeyDao carlosKeys;
    private final PublicKeyDao clientKeys;

    public LabKeyPairService(OscarKeyDao carlosKeys, PublicKeyDao clientKeys) {
        this.carlosKeys = carlosKeys;
        this.clientKeys = clientKeys;
    }

    /** What became of a new key pair for a program of a lab. */
    public enum ClientKeyStatus {
        /** The key pair is stored, and both keys the program needs are in the result. */
        CREATED,
        /** A program of this name has a key pair already. Nothing was stored. */
        NAME_TAKEN,
        /** The key pair of CARLOS has not been created yet. Nothing was stored. */
        CARLOS_KEY_MISSING,
        /** The stored key pair of CARLOS does not work; the log says why. Nothing was stored. */
        CARLOS_KEY_UNUSABLE
    }

    /**
     * The result of {@link #createClientKeys(String, String)}. The keys are Base64 text.
     *
     * @param clientPrivateKey the private key of the program, or null
     * @param carlosPublicKey  the public key of CARLOS, with which the program encrypts its uploads, or null
     */
    public record ClientKeys(ClientKeyStatus status, String clientPrivateKey, String carlosPublicKey) {

        /**
         * Keys go with {@code CREATED} and only with it: without them the page would write "null" into the file.
         *
         * @throws IllegalArgumentException if the status is missing or does not match the keys
         */
        public ClientKeys {
            if (status == null) {
                throw new IllegalArgumentException("A client key result needs a status");
            }
            boolean created = status == ClientKeyStatus.CREATED;
            if (created != (clientPrivateKey != null) || created != (carlosPublicKey != null)) {
                throw new IllegalArgumentException("Only a CREATED result carries keys, and it carries both");
            }
        }

        private static ClientKeys refused(ClientKeyStatus reason) {
            return new ClientKeys(reason, null, null);
        }

        /** Leaves the private key out, so that no log shows it. */
        @Override
        public String toString() {
            return "ClientKeys[status=" + status + "]";
        }
    }

    /**
     * Creates the key pair of CARLOS itself.
     *
     * @param user who creates it, for the audit log
     * @return false if there is one already; nothing is stored then
     */
    @Transactional
    public boolean createCarlosKeys(LoggedInInfo user) {
        if (carlosKeys.find(CARLOS) != null) {
            return false;
        }
        KeyPair pair = newKeyPair();
        OscarKey key = new OscarKey();
        key.setName(CARLOS);
        key.setPublicKey(Base64.encodeBase64String(pair.getPublic().getEncoded()));
        key.setPrivateKey(Base64.encodeBase64String(pair.getPrivate().getEncoded()));
        carlosKeys.persist(key);
        audit(user, "service=" + CARLOS);
        return true;
    }

    /**
     * Creates the key pair of a program, but only when the key pair of CARLOS exists and works. The program needs both
     * its own private key and the public key of CARLOS, and its name could not be used a second time (#6009).
     *
     * @param user who creates it, for the audit log
     * @param name the name of the program, never {@link #CARLOS}
     * @param type the lab type the program uploads
     * @throws IllegalArgumentException if the name is the one of the key pair of CARLOS
     */
    @Transactional
    public ClientKeys createClientKeys(LoggedInInfo user, String name, String type) {
        if (CARLOS.equals(name)) {
            throw new IllegalArgumentException("The '" + CARLOS + "' service name is the CARLOS key pair, not a client service");
        }
        if (clientKeys.find(name) != null) {
            return ClientKeys.refused(ClientKeyStatus.NAME_TAKEN);
        }
        OscarKey carlosKey = carlosKeys.find(CARLOS);
        if (carlosKey == null) {
            return ClientKeys.refused(ClientKeyStatus.CARLOS_KEY_MISSING);
        }
        String storedPublicKey = carlosKey.getPublicKey();
        if (storedPublicKey == null || storedPublicKey.isBlank()) {
            LOGGER.error("The CARLOS key pair is stored without a public key");
            return ClientKeys.refused(ClientKeyStatus.CARLOS_KEY_UNUSABLE);
        }
        String carlosPublicKey = verifiedPublicKey(storedPublicKey, carlosKey.getPrivateKey());
        if (carlosPublicKey == null) {
            LOGGER.error("The stored CARLOS key pair is damaged");
            return ClientKeys.refused(ClientKeyStatus.CARLOS_KEY_UNUSABLE);
        }

        KeyPair pair = newKeyPair();
        PublicKey key = new PublicKey();
        key.setService(name);
        key.setType(type);
        key.setBase64EncodedPublicKey(Base64.encodeBase64String(pair.getPublic().getEncoded()));
        key.setBase64EncodedPrivateKey(Base64.encodeBase64String(pair.getPrivate().getEncoded()));
        clientKeys.persist(key);
        audit(user, "service=" + name + " type=" + type);
        return new ClientKeys(ClientKeyStatus.CREATED, key.getBase64EncodedPrivateKey(), carlosPublicKey);
    }

    /** @return the key pair of a program, or null if no program has this name */
    @Transactional(readOnly = true)
    public PublicKey findClientKeys(String name) {
        return clientKeys.find(name);
    }

    /**
     * Stores which professional specialist stands for a program, so that CARLOS knows where to send an answer.
     *
     * @param specialist the number of the specialist, or null for none
     * @return false if no program has this name; nothing is stored then
     */
    @Transactional
    public boolean matchSpecialist(String name, Integer specialist) {
        PublicKey key = clientKeys.find(name);
        if (key == null) {
            return false;
        }
        key.setMatchingProfessionalSpecialistId(specialist);
        clientKeys.merge(key);
        return true;
    }

    /**
     * What {@link #createClientKeys} answered when it made the pair, for a request that was sent twice: the browser may have
     * dropped the first answer, and the name cannot be used again.
     *
     * @return the stored pair, or empty if there is none or the key pair of CARLOS does not work
     */
    @Transactional(readOnly = true)
    public Optional<ClientKeys> storedClientKeys(String name) {
        PublicKey key = clientKeys.find(name);
        OscarKey carlosKey = carlosKeys.find(CARLOS);
        String carlosPublicKey = carlosKey == null ? null : verifiedPublicKey(carlosKey.getPublicKey(), carlosKey.getPrivateKey());
        return key == null || carlosPublicKey == null ? Optional.empty()
                : Optional.of(new ClientKeys(ClientKeyStatus.CREATED, key.getBase64EncodedPrivateKey(), carlosPublicKey));
    }

    /** In this transaction, so that no pair is stored without its row. Never with a key in it. */
    private static void audit(LoggedInInfo user, String pair) {
        LogAction.addLogStrict(user, LogConst.ADD, "LabKeyPair.add", null, null, pair);
    }

    private static KeyPair newKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(KEY_BITS);
            return generator.generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("This Java has no RSA keys", e);
        }
    }

    /**
     * Signs a fixed text with the stored private key and checks the signature with the stored public key.
     *
     * @return the public key without stray characters, or null when the two halves are not one working pair
     */
    private static String verifiedPublicKey(String publicKey, String privateKey) {
        if (publicKey == null || privateKey == null || privateKey.isBlank()) {
            return null;
        }
        try {
            KeyFactory rsa = KeyFactory.getInstance("RSA");
            var publicRsa = rsa.generatePublic(new X509EncodedKeySpec(Base64.decodeBase64(publicKey)));
            var privateRsa = rsa.generatePrivate(new PKCS8EncodedKeySpec(Base64.decodeBase64(privateKey)));
            Signature proof = Signature.getInstance("SHA256withRSA");
            proof.initSign(privateRsa);
            proof.update(SERVER_KEY_CHECK);
            byte[] signed = proof.sign();
            proof.initVerify(publicRsa);
            proof.update(SERVER_KEY_CHECK);
            return proof.verify(signed) ? Base64.encodeBase64String(publicRsa.getEncoded()) : null;
        } catch (GeneralSecurityException | IllegalArgumentException | ProviderException e) {
            // Provider details may include input data. The caller logs only the generic failure.
            return null;
        }
    }
}
