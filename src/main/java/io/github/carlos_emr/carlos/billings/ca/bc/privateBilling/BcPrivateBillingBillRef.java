/**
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.privateBilling;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Validated request reference selecting one patient/recipient private billing statement for preview.
 *
 * @param demographicNumber positive patient demographic number
 * @param recipientId optional third-party recipient identifier string ({@code ""} for patient billing)
 * @since 2026-12-19
 */
public record BcPrivateBillingBillRef(int demographicNumber, String recipientId) {

    private static final ObjectMapper JSON = new ObjectMapper();

    /**
     * Reads the selection of the statement pages, a list such as {@code [{"demographicNumber":101,"recipientId":"7"}]}.
     *
     * @throws IllegalArgumentException when the text is no such list, is empty, or one of its entries cannot be read
     */
    static List<BcPrivateBillingBillRef> parse(String selection) {
        JsonNode entries;
        try {
            entries = JSON.readTree(selection);
        } catch (JsonProcessingException unreadable) {
            throw new IllegalArgumentException("The selection is not readable", unreadable);
        }
        if (!entries.isArray() || entries.isEmpty()) {
            throw new IllegalArgumentException("Nothing is selected");
        }
        List<BcPrivateBillingBillRef> selected = new ArrayList<>();
        for (JsonNode entry : entries) {
            String recipient = entry.path("recipientId").asText("").trim();
            selected.add(new BcPrivateBillingBillRef(number(entry.path("demographicNumber").asText("").trim()),
                    recipient.isEmpty() ? "" : String.valueOf(number(recipient))));
        }
        return List.copyOf(selected);
    }

    private static int number(String text) {
        int number = text.matches("\\d{1,10}") ? Integer.parseInt(text) : 0;
        if (number == 0) {
            throw new IllegalArgumentException("A number of the selection is not readable");
        }
        return number;
    }

    /** The selection as {@link #parse} reads it; the preview sends it again when its options change. */
    static String format(List<BcPrivateBillingBillRef> selected) {
        var entries = JSON.createArrayNode();
        selected.forEach(one -> entries.addObject().put("demographicNumber", one.demographicNumber())
                .put("recipientId", one.recipientId()));
        return entries.toString();
    }

    /** The one who pays instead of the patient. */
    Optional<Integer> recipient() {
        return recipientId.isEmpty() ? Optional.empty() : Optional.of(Integer.valueOf(recipientId));
    }
}
