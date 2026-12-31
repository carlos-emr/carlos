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
 * Modifications by CARLOS Contributors, 2026: rewritten from TeleplanUserPassDAO.java and
 * ManageTeleplan2Action.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.util.List;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * What the clinic has stored for its connection to Teleplan: the user name, the password, which is encrypted, and the
 * sequence number of the last claim that was sent.
 */
@Service
public class TeleplanAccountService {

    private static final Logger logger = MiscUtils.getLogger();

    private static final String USER_NAME = "teleplan_username";
    private static final String PASSWORD = "teleplan_password";
    private static final String SEQUENCE = "teleplan_sequence";

    private final PropertyDao properties;

    public TeleplanAccountService(PropertyDao properties) {
        this.properties = properties;
    }

    /** Both are {@code null} as long as nothing is stored. */
    public record LogOn(String userName, String password) {
        @Override
        public String toString() {
            return "LogOn[userName=" + userName + "]";
        }
    }

    /** What the page of the connection may show. */
    public record Overview(boolean userNameStored, String lastSequenceNumber) {
    }

    @Transactional(readOnly = true)
    public Overview overview() {
        String sequence = last(properties.findByName(SEQUENCE));
        return new Overview(!properties.findByName(USER_NAME).isEmpty(), sequence == null ? "0" : sequence);
    }

    /** A password that is still stored as it was typed, as older versions did, is encrypted on the way. */
    @Transactional
    public LogOn logOn() {
        String userName = last(properties.findByName(USER_NAME));
        String password = last(properties.findByName(PASSWORD));
        try {
            if (EncryptionUtils.isEncrypted(password)) {
                return new LogOn(userName, EncryptionUtils.decrypt(password));
            }
            save(PASSWORD, EncryptionUtils.encrypt(password));
        } catch (Exception e) {
            logger.error("The stored Teleplan password cannot be decrypted or encrypted: {}", LogSafe.exceptionTrace(e));
        }
        return new LogOn(userName, password);
    }

    @Transactional
    public void saveLogOn(String userName, String password) {
        save(USER_NAME, userName);
        savePassword(password);
    }

    /** @throws IllegalStateException when the password cannot be encrypted; it is not stored then */
    @Transactional
    public void savePassword(String password) {
        String encrypted;
        try {
            encrypted = EncryptionUtils.encrypt(password);
        } catch (Exception e) {
            throw new IllegalStateException("The Teleplan password cannot be encrypted", e);
        }
        save(PASSWORD, encrypted);
    }

    @Transactional
    public void saveSequenceNumber(int number) {
        save(SEQUENCE, String.valueOf(number));
    }

    private void save(String name, String value) {
        List<Property> stored = properties.findByNameForUpdate(name);
        if (stored.isEmpty()) {
            Property first = new Property();
            first.setName(name);
            first.setValue(value);
            properties.persist(first);
        }
        for (Property property : stored) {
            property.setValue(value);
            properties.merge(property);
        }
    }

    private static String last(List<Property> stored) {
        return stored.isEmpty() ? null : stored.getLast().getValue();
    }
}
