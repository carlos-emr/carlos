/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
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
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.email.helpers;

import java.util.List;
import java.util.Properties;

import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailConfig;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.EmailSendingException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import com.fasterxml.jackson.databind.JsonNode;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class LocalSMTPEmailSender extends SMTPEmailSender {

    public LocalSMTPEmailSender(LoggedInInfo loggedInInfo, EmailConfig emailConfig,
                                String[] recipients, String subject, String body,
                                List<EmailAttachment> attachments, SecurityInfoManager securityInfoManager) {
        super(loggedInInfo, emailConfig, recipients, subject, body, attachments, securityInfoManager);
    }

    @Override
    protected JavaMailSender createTLSMailSender(EmailConfig emailConfig) throws EmailSendingException {
        JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
        JsonNode jsonNode = EmailTransportConfiguration.parse(emailConfig);
        String host = EmailTransportConfiguration.requiredText(jsonNode, "host");
        int port = EmailTransportConfiguration.port(jsonNode);

        // SECURITY: Only allow localhost variations
        if (!isLocalhost(host)) {
            throw new EmailSendingException("local provider can only use localhost, got: " + host);
        }

        mailSender.setHost(host);
        mailSender.setPort(port);

        // LOCAL provider - no authentication needed
        // Username/password can be optional or ignored
        if (jsonNode.has("username")) {
            mailSender.setUsername(jsonNode.get("username").asText());
        }
        if (jsonNode.has("password")) {
            mailSender.setPassword(EmailTransportConfiguration.credential(jsonNode, "password"));
        }

        Properties properties = new Properties();
        properties.put("mail.transport.protocol", "smtp");
        properties.put("mail.smtp.auth", "false");
        properties.put("mail.smtp.starttls.enable", "false");
        properties.put("mail.smtp.starttls.required", "false");
        properties.put("mail.debug", "false");

        mailSender.setJavaMailProperties(properties);
        return mailSender;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private boolean isLocalhost(String host) {
        return "localhost".equalsIgnoreCase(host) ||
            "127.0.0.1".equals(host) ||
            "::1".equals(host);
    }
}