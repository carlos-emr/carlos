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
 * Modifications by CARLOS Contributors, 2026. Derived from MsgCreateMessageController.java.
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

/**
 * What the page after sending warns of: the message has gone out, but something that belongs to it was not done. A new
 * warning goes to the end, because {@link SentMessageReceipt} keeps the warnings by their place.
 */
enum AfterSendWarning {

    NOT_LINKED_TO_PATIENT("patientLinkAfterSendFailed"),
    /** The items of a chart that were saved for the answered message are still there for the next answer. */
    ATTACHMENTS_NOT_RELEASED("attachmentsAfterSendFailed"),
    /** The answered message is still in the inbox. */
    NOT_ARCHIVED("archiveAfterSendFailed"),
    /** One of the ticked recipients is no longer an active provider. */
    RECIPIENTS_MISSED("recipientsNotReached");

    private final String attribute;

    AfterSendWarning(String attribute) {
        this.attribute = attribute;
    }

    /** The name under which the page reads it. */
    String attribute() {
        return attribute;
    }
}
