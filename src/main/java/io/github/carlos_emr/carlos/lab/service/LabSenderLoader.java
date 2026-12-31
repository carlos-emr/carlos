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

import io.github.carlos_emr.carlos.commn.dao.OscarKeyDao;
import io.github.carlos_emr.carlos.commn.dao.PublicKeyDao;
import io.github.carlos_emr.carlos.commn.model.OscarKey;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import org.apache.commons.codec.binary.Base64;
import org.springframework.stereotype.Component;

/** Reads which laboratory interfaces may send reports, and the keys for that. */
@Component
public class LabSenderLoader {

    private final PublicKeyDao senders;
    private final OscarKeyDao own;

    public LabSenderLoader(PublicKeyDao senders, OscarKeyDao own) {
        this.senders = senders;
        this.own = own;
    }

    /**
     * An interface that an administrator has registered.
     *
     * @param publicKey the key that its signatures are checked with
     * @param type the format of its reports; without one the default handler reads them
     */
    public record Sender(PublicKey publicKey, String type) {
    }

    public Sender load(String service) throws GeneralSecurityException {
        if (service == null || service.isBlank()) {
            throw new IllegalArgumentException("Missing lab service");
        }
        var registration = senders.find(service);
        if (registration == null) {
            throw new IllegalStateException("No usable lab sender registration");
        }
        PublicKey key = KeyFactory.getInstance("RSA").generatePublic(
                new X509EncodedKeySpec(Base64.decodeBase64(registration.getBase64EncodedPublicKey())));
        return new Sender(key, registration.getType());
    }

    /** The key of this server, with which the interfaces encrypt the keys of their messages. */
    public PrivateKey receiverKey() throws GeneralSecurityException {
        OscarKey key = own.find("oscar");
        if (key == null) {
            throw new IllegalStateException("This server has no key for lab messages");
        }
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.decodeBase64(key.getPrivateKey())));
    }
}
