/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * Modifications by CARLOS Contributors, 2026. Derived from MsgCreateMessageForm.java and MsgCreateMessageController.java.
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.util.List;
import java.util.Objects;

import io.github.carlos_emr.carlos.messenger.data.ContactIdentifier;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * A message as the compose page sends it.
 *
 * @param provider the ticked recipients, as provider numbers or composite ids of {@link ContactIdentifier}
 * @param message the text, in Markdown
 * @param demographic_no the patient the message is about; empty or {@code null} as a text for none
 * @param attachmentKey the key of this compose window, see {@link MsgAttachmentStaging}
 * @param archiveAfterSend {@code 1} from the button "Send and Archive"
 * @param archiveMessageId the message that is answered or passed on
 */
public record MessageComposeForm(List<String> provider, String message, String subject, String demographic_no,
        String attachmentKey, String archiveAfterSend, List<String> archiveMessageId) {

    public MessageComposeForm {
        provider = provider == null ? List.of() : provider;
    }

    /** The recipients that can be read, each once, for ticking them again. */
    List<ContactIdentifier> readableRecipients() {
        return recipientIds().stream().map(ContactIdentifier::read).filter(Objects::nonNull).toList();
    }

    /** The sent recipients without empty ones, each once. */
    List<String> recipientIds() {
        return provider.stream().filter(id -> id != null && !id.isBlank()).map(String::trim).distinct().toList();
    }

    /** The number of the patient, or 0 for none and for a number that cannot be read. */
    int patientNo() {
        return ConversionUtils.fromIntString(patient());
    }

    /** The patient as it was sent, or {@code null} for none. */
    String patient() {
        return demographic_no == null || demographic_no.isBlank() || "null".equals(demographic_no) ? null : demographic_no;
    }

    boolean isArchiveRequested() {
        return "1".equals(archiveAfterSend);
    }

    /** The message that is answered or passed on, or {@code null} if there is none or if several values contradict each other. */
    Integer answeredMessage() {
        if (archiveMessageId == null || archiveMessageId.isEmpty()
                || !archiveMessageId.stream().allMatch(id -> id != null && id.matches("[0-9]{1,10}"))) {
            return null;
        }
        List<Long> named = archiveMessageId.stream().map(Long::valueOf).distinct().toList();
        long messageId = named.getFirst();
        return named.size() == 1 && messageId > 0 && messageId <= Integer.MAX_VALUE ? (int) messageId : null;
    }
}
