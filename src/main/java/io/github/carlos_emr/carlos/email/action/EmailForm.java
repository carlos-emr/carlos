/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2023. Magenta Health. All Rights Reserved.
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
package io.github.carlos_emr.carlos.email.action;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.EmailLog.ChartDisplayOption;
import io.github.carlos_emr.carlos.commn.model.EmailLog.TransactionType;
import io.github.carlos_emr.carlos.email.core.EmailAttachmentStaging;
import io.github.carlos_emr.carlos.email.core.EmailData;

/**
 * An email as staff wrote it in the compose window.
 *
 * @param demographicId      the patient whom the window showed
 * @param emailAttachmentKey the key of the files that were prepared for the window
 * @param patientChartOption whether the email becomes a note in the chart, a value of {@link ChartDisplayOption}
 */
public record EmailForm(Integer demographicId, String emailAttachmentKey, Integer senderConfigId,
        List<String> receiverEmailAddress, String subjectEmail, String bodyEmail,
        boolean isEmailEncrypted, String encryptedMessage, String emailPDFPassword, String emailPDFPasswordClue,
        boolean emailPasswordProposed, boolean isEmailAttachmentEncrypted, String patientChartOption,
        String internalComment, String additionalURLParams, boolean openEFormAfterEmail,
        boolean unconfirmedEmailCopy) {

    public EmailForm {
        receiverEmailAddress = receiverEmailAddress == null ? List.of() : receiverEmailAddress;
    }

    ChartDisplayOption chartDisplayOption() {
        return ChartDisplayOption.WITHOUT_NOTE.getValue().equals(patientChartOption)
                ? ChartDisplayOption.WITHOUT_NOTE : ChartDisplayOption.WITH_FULL_NOTE;
    }

    /** The email with the files that were prepared for this window. */
    EmailData toEmail(EmailAttachmentStaging.Prepared prepared, String providerNo) {
        EmailData email = new EmailData();
        email.setDemographicNo(prepared.demographicNo());
        email.setProviderNo(providerNo);
        email.setTransactionType(prepared.formDataId() == null ? TransactionType.DIRECT : TransactionType.EFORM);
        email.setSenderConfigId(senderConfigId);
        email.setRecipients(receiverEmailAddress.toArray(String[]::new));
        email.setSubject(subjectEmail);
        email.setBody(bodyEmail);
        email.setIsEncrypted(isEmailEncrypted);
        email.setEncryptedMessage(encryptedMessage);
        email.setPassword(emailPDFPassword);
        email.setPasswordClue(emailPDFPasswordClue);
        email.setIsAttachmentEncrypted(isEmailAttachmentEncrypted);
        email.setChartDisplayOption(chartDisplayOption());
        email.setInternalComment(internalComment);
        email.setAdditionalParams(additionalURLParams);
        // Encryption points the attachments of an email at other files. A second attempt needs the first ones.
        email.setAttachments(EmailAttachmentStaging.copiesOf(prepared.attachments()));
        return email;
    }
}
