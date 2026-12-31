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

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the session keeps of a message that was sent, so that the same form sent again (a double click, a page loaded again)
 * gets the same answer. It holds a digest and not the message.
 *
 * @param digest see {@link #digestOf}
 * @param afterwards what was asked for after sending, see {@link #requestAfterSending}; {@code null} if it was not recorded
 * @param recipients the names of those who got the message
 */
record SentMessageReceipt(String digest, String afterwards, Set<AfterSendWarning> warnings, String recipients) {

    /** Stands before the digest since the receipt says what was asked for afterwards. */
    private static final String VERSION = "v2.";

    /** One digit for each warning. A receipt written before the fourth warning existed has three. */
    private static final Pattern WARNINGS = Pattern.compile("([01]{3," + AfterSendWarning.values().length + "}):");

    static SentMessageReceipt of(MessageComposeForm form, Set<AfterSendWarning> warnings, String recipients) {
        return new SentMessageReceipt(digestOf(form), requestAfterSending(form), warnings, recipients);
    }

    /**
     * Reads what {@link #write} has written, also in an earlier version: a session can be older than the running CARLOS.
     *
     * @return {@code null} if the text is no receipt
     */
    static SentMessageReceipt read(String text) {
        String[] parts = text == null ? new String[0] : text.split(":", 3);
        if (parts.length < 3) {
            return null;
        }
        int end = parts[1].startsWith(VERSION) ? parts[1].indexOf('.', VERSION.length()) : -1;
        if (end < 0) {
            return new SentMessageReceipt(parts[1], null, EnumSet.noneOf(AfterSendWarning.class), parts[2]);
        }
        String digest = parts[1].substring(VERSION.length(), end);
        String afterwards = parts[1].substring(end + 1);
        Matcher digits = WARNINGS.matcher(parts[2]);
        return digits.lookingAt()
                ? new SentMessageReceipt(digest, afterwards, warnings(digits.group(1)), parts[2].substring(digits.end()))
                : new SentMessageReceipt(digest, afterwards, EnumSet.noneOf(AfterSendWarning.class), parts[2]);
    }

    private static Set<AfterSendWarning> warnings(String digits) {
        Set<AfterSendWarning> raised = EnumSet.noneOf(AfterSendWarning.class);
        for (AfterSendWarning warning : AfterSendWarning.values()) {
            if (warning.ordinal() < digits.length() && digits.charAt(warning.ordinal()) == '1') {
                raised.add(warning);
            }
        }
        return raised;
    }

    /** The receipt as a text: number of the message, digest with what was asked for, digits of the warnings, recipients. */
    String write(int messageId) {
        StringBuilder digits = new StringBuilder();
        for (AfterSendWarning warning : AfterSendWarning.values()) {
            digits.append(warnings.contains(warning) ? '1' : '0');
        }
        return messageId + ":" + VERSION + digest + "." + afterwards + ":" + digits + ":" + recipients;
    }

    /** Whether the form holds the message that was sent. */
    boolean isFor(MessageComposeForm form) {
        return MessageDigest.isEqual(digestOf(form).getBytes(StandardCharsets.UTF_8), digest.getBytes(StandardCharsets.UTF_8));
    }

    /** Whether the form asks for the same archiving as the one that was sent. */
    boolean asksForTheSameAfterwards(MessageComposeForm form) {
        return requestAfterSending(form).equals(afterwards);
    }

    private static String requestAfterSending(MessageComposeForm form) {
        return form.isArchiveRequested() ? "archive-" + form.answeredMessage() : "send";
    }

    /** Two forms have the same digest if recipients (in any order), subject, text and patient are the same. */
    static String digestOf(MessageComposeForm form) {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("Every Java has SHA-256", impossible);
        }
        String recipients = String.join(",", form.recipientIds().stream().sorted().toList());
        for (String part : new String[]{recipients, form.subject(), form.message(), form.demographic_no()}) {
            byte[] bytes = (part == null ? "" : part).getBytes(StandardCharsets.UTF_8);
            // With its length, so that text moved from one field to the next makes another message.
            digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
            digest.update(bytes);
        }
        return HexFormat.of().formatHex(digest.digest());
    }
}
