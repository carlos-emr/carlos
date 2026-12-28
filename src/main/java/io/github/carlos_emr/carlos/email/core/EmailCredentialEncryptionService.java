/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.email.core;

import io.github.carlos_emr.carlos.commn.dao.EmailConfigDao;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * Encrypts the passwords and API keys of the email accounts when CARLOS starts. Administrators enter
 * the accounts in the database, in plain text, and an account that is not used any more would keep
 * its password readable there and in every backup.
 */
@Service
public class EmailCredentialEncryptionService {
    private static final Logger LOGGER = MiscUtils.getLogger();

    private final EmailConfigDao emailConfigDao;

    public EmailCredentialEncryptionService(EmailConfigDao emailConfigDao) {
        this.emailConfigDao = emailConfigDao;
    }

    @EventListener
    public void onStart(ContextRefreshedEvent event) {
        if (event.getApplicationContext().getParent() != null) {
            return;
        }
        try {
            for (Integer id : emailConfigDao.findAllIds()) {
                emailConfigDao.encryptCredentials(id);
            }
        } catch (RuntimeException e) {
            // Email works without this step, and so must CARLOS.
            LOGGER.error("The credentials of the email accounts could not be encrypted: {}", LogSafe.exceptionTrace(e));
        }
    }
}
