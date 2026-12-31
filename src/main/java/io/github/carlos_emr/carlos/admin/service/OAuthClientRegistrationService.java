/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.service;

import java.security.SecureRandom;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceClientDao;
import io.github.carlos_emr.carlos.commn.model.ServiceClient;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Registers the programs that may ask for access to the REST services.
 *
 * @since 2026-12-31
 */
@Service
public class OAuthClientRegistrationService {

    private static final String KEY_CHARACTERS = "0123456789abcdefghijklmnopqrstuvwxyz";
    private static final int KEY_LENGTH = 16;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ServiceClientDao clients;
    private final SecRoleDao administration;

    public OAuthClientRegistrationService(ServiceClientDao clients, SecRoleDao administration) {
        this.clients = clients;
        this.administration = administration;
    }

    /**
     * Registers a client with a new key and a new secret. Two administrators at the same moment wait for each other, so that
     * a name stays unique; the lock comes before the name is looked up.
     *
     * @param user who registers it, for the audit log
     * @param lifetime how long its tokens are valid, in seconds
     * @return false if another client has this name; nothing is stored then
     */
    @Transactional
    public boolean register(LoggedInInfo user, String name, String uri, int lifetime) {
        administration.lockRoleAdministration();
        if (clients.findByName(name) != null) {
            return false;
        }
        ServiceClient client = new ServiceClient();
        client.setName(name);
        client.setKey(randomKey());
        client.setSecret(randomKey());
        client.setUri(uri);
        client.setLifetime(lifetime);
        clients.persist(client);
        LogAction.addLogStrict(user, LogConst.ADD, "OAuthClient.add", "clientId=" + client.getId(), null, "name=" + name);
        return true;
    }

    private static String randomKey() {
        StringBuilder key = new StringBuilder(KEY_LENGTH);
        for (int i = 0; i < KEY_LENGTH; i++) {
            key.append(KEY_CHARACTERS.charAt(RANDOM.nextInt(KEY_CHARACTERS.length())));
        }
        return key.toString();
    }
}
