/**
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.commn.model;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import io.github.carlos_emr.carlos.commn.model.converter.EmailConfigProviderConverter;
import io.github.carlos_emr.carlos.commn.model.converter.EmailConfigTypeConverter;
import jakarta.persistence.*;
import java.util.List;

@Entity
@org.hibernate.annotations.DynamicUpdate // Keep legacy fallback values out of unrelated writes.
@Table(name = "emailConfig")
public class EmailConfig extends AbstractModel<Integer> {

    public enum EmailType {
        SMTP,
        API
    }

    public enum EmailProvider {
        GMAIL,
        OUTLOOK,
        SENDGRID,
        LOCAL
    }

    /** The configuration details that let their reader sign in as this account. */
    private static final List<String> CREDENTIALS = List.of("password", "api_key"); // NOSONAR java:S2068 - names of settings, no values

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Convert(converter = EmailConfigTypeConverter.class)
    private EmailType emailType;

    @Convert(converter = EmailConfigProviderConverter.class)
    private EmailProvider emailProvider;

    private boolean active;

    private String senderFirstName;

    private String senderLastName;

    private String senderEmail;

    @Column(name = "configDetails", columnDefinition = "TEXT")
    private String configDetailsJson;

    @OneToMany(mappedBy = "emailConfig", fetch = FetchType.LAZY, cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    private List<EmailLog> emailLogs;

    public EmailConfig() {
    }

    public EmailConfig(EmailType emailType, EmailProvider emailProvider, String senderEmail) {
        this.emailType = emailType;
        this.emailProvider = emailProvider;
        this.senderEmail = senderEmail;
    }

    @Override
    public Integer getId() {
        return id;
    }

    public EmailType getEmailType() {
        return emailType;
    }

    public void setEmailType(EmailType emailType) {
        this.emailType = emailType;
    }

    public EmailProvider getEmailProvider() {
        return emailProvider;
    }

    public void setEmailProvider(EmailProvider emailProvider) {
        this.emailProvider = emailProvider;
    }

    public boolean getActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public String getSenderFirstName() {
        return senderFirstName;
    }

    public void setSenderFirstName(String senderFirstName) {
        this.senderFirstName = senderFirstName;
    }

    public String getSenderLastName() {
        return senderLastName;
    }

    public void setSenderLastName(String senderLastName) {
        this.senderLastName = senderLastName;
    }

    public String getSenderFullName() {
        return senderFirstName + " " + senderLastName;
    }

    public String getSenderEmail() {
        return senderEmail;
    }

    public void setSenderEmail(String senderEmail) {
        this.senderEmail = senderEmail;
    }

    public String getConfigDetailsJson() {
        return configDetailsJson;
    }

    public void setConfigDetailsJson(String configDetailsJson) {
        this.configDetailsJson = configDetailsJson;
    }

    /**
     * Encrypts the credentials in the configuration details that an administrator entered in plain
     * text. Details without one, and details that are not a JSON object, stay as they were entered.
     */
    public void encryptCredentials() {
        if (configDetailsJson == null || configDetailsJson.isBlank()) {
            return;
        }
        ObjectMapper mapper = new ObjectMapper();
        try {
            if (!(mapper.readTree(configDetailsJson) instanceof ObjectNode details)) {
                return;
            }
            boolean changed = false;
            for (String name : CREDENTIALS) {
                JsonNode credential = details.get(name);
                if (credential != null && credential.isTextual() && !credential.textValue().isBlank()
                        && !EncryptionUtils.isEncrypted(credential.textValue())) {
                    details.put(name, EncryptionUtils.encrypt(credential.textValue()));
                    changed = true;
                }
            }
            if (changed) {
                configDetailsJson = mapper.writeValueAsString(details);
            }
        } catch (JsonProcessingException notJson) {
            // Sending an email with this account reports it.
        } catch (Exception e) {
            throw new IllegalStateException("Failed to encrypt the credentials of an email account", e);
        }
    }

    public List<EmailLog> getEmailLogs() {
        return emailLogs;
    }

    public void setEmailLogs(List<EmailLog> emailLogs) {
        this.emailLogs = emailLogs;
    }
}
