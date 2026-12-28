/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.EmailConfig;

import java.util.List;

/**
 * Data Access Object for managing EmailConfig entities in the OpenO EMR system.
 *
 * <p>This DAO provides methods to retrieve and manage email configuration settings
 * used for sending email notifications and communications within the healthcare system.
 * Email configurations support multiple providers (Gmail, Outlook, SendGrid, Local) and
 * types (SMTP, API) to accommodate various healthcare facility requirements.</p>
 *
 * <p>The DAO focuses on active email configurations to ensure the system uses only
 * currently valid and operational email settings for patient communications, appointment
 * reminders, and other healthcare-related notifications.</p>
 *
 * @see EmailConfig
 * @see io.github.carlos_emr.carlos.commn.model.EmailLog
 * @since 2026-01-24
 */
public interface EmailConfigDao extends AbstractDao<EmailConfig> {
    /**
     * Finds an active email configuration matching the properties of the provided EmailConfig object.
     *
     * <p>This method searches for an active configuration that matches the attributes of the
     * given EmailConfig entity. It is typically used to verify if a configuration with specific
     * properties already exists in the system before creating a new one.</p>
     *
     * @param emailConfig EmailConfig the email configuration object containing the search criteria
     * @return EmailConfig the matching active email configuration, or null if no match is found
     */
    public EmailConfig findActiveEmailConfig(EmailConfig emailConfig);

    /**
     * Finds an active email configuration by sender email address.
     *
     * <p>This method retrieves the active email configuration associated with a specific
     * sender email address. This is useful for determining which email settings to use
     * when sending notifications from a particular email account or healthcare provider.</p>
     *
     * @param senderEmail String the sender email address to search for
     * @return EmailConfig the active email configuration for the specified sender email, or null if not found
     */
    public EmailConfig findActiveEmailConfig(String senderEmail);

    /**
     * Finds an active email configuration by its database ID.
     *
     * <p>Retrieves the email configuration matching the specified primary key, only if it is
     * currently active. This method is used when the caller already knows the specific
     * configuration ID (e.g., from a user-selected dropdown) and needs to verify it is
     * still active before sending.</p>
     *
     * @param id int the primary key of the email configuration
     * @return EmailConfig the matching active email configuration, or null if no active config exists with this ID
     * @since 2026-02-25
     */
    public EmailConfig findActiveEmailConfigById(int id);

    /**
     * Retrieves all active email configurations in the system.
     *
     * <p>This method returns a list of all currently active email configurations available
     * for use in the healthcare system. Active configurations are those marked with the
     * active flag set to true and can be used for sending emails. This is typically used
     * for administrative interfaces or when selecting an email configuration for sending
     * notifications.</p>
     *
     * @return List&lt;EmailConfig&gt; list of all active email configurations, or an empty list if none exist
     */
    @SuppressWarnings("unchecked")
    public List<EmailConfig> fillAllActiveEmailConfigs();

    /**
     * Stores the credentials of an email account encrypted if they are still in plain text, as an
     * administrator enters them. An unknown id does nothing.
     *
     * @param id the account
     * @see EmailConfig#encryptCredentials()
     */
    public void encryptCredentials(int id);

    /** @return the ids of all email accounts, inactive ones included */
    public List<Integer> findAllIds();
}
