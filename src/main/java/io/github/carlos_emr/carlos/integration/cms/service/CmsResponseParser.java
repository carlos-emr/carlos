/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.cms.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsReply;
import io.github.carlos_emr.carlos.integration.cms.support.CmsLogRedaction;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Reads a CMS reply. {@code createHubTopic} answers with a JSON object holding {@code hub.topic},
 * {@code status}, {@code code}, {@code success} and {@code errorCodes}; a context event answers
 * with {@code hub.topic} and {@code timestamp}, or with no body at all; an error carries
 * {@code status}, {@code code}, {@code reason} and {@code errorCodes}. The guide also allows a
 * FHIR OperationOutcome, whose issue codes and first diagnostic are read in the same terms.
 *
 * <p>Only what CARLOS shows or records is kept: the topic, the status and code, a redacted reason
 * and the error codes that match the code pattern. Nothing else in the body is read.</p>
 *
 * @since 2026-12-08
 */
@Component
@Lazy
public class CmsResponseParser {

    /** An error code: capital letters, digits and underscores, at most 64. */
    public static final Pattern CODE = Pattern.compile("^[A-Z0-9_]{1,64}$");

    /** The longest reason kept. */
    static final int MAX_REASON = 500;

    /** The most error codes kept from one reply. */
    static final int MAX_CODES = 20;

    private static final int MAX_FIELD = 128;

    private static final ObjectMapper JSON = new ObjectMapper();

    /**
     * @param body String the reply body, or {@code null}
     * @return CmsReply what it said
     */
    public CmsReply parse(String body) {
        if (body == null || body.isBlank()) {
            return CmsReply.EMPTY;
        }
        JsonNode root;
        try {
            root = JSON.readTree(body);
        } catch (JsonProcessingException notJson) {
            return CmsReply.UNREADABLE;
        }
        if (root == null || !root.isObject()) {
            return CmsReply.UNREADABLE;
        }
        if ("OperationOutcome".equals(root.path("resourceType").asText(null))) {
            return operationOutcome(root);
        }
        Boolean success = root.path("success").isBoolean() ? root.get("success").booleanValue() : null;
        if (success == null && root.path("failure").isBoolean() && root.get("failure").booleanValue()) {
            success = Boolean.FALSE;
        }
        return new CmsReply(
                true,
                true,
                success,
                text(root.get("hub.topic"), 1024),
                CmsLogRedaction.identifier(text(root.get("status"), MAX_FIELD), MAX_FIELD),
                CmsLogRedaction.identifier(text(root.get("code"), MAX_FIELD), MAX_FIELD),
                CmsLogRedaction.message(text(root.get("reason"), 4 * MAX_REASON), MAX_REASON),
                codes(root.get("errorCodes")));
    }

    private static CmsReply operationOutcome(JsonNode root) {
        List<String> codes = new ArrayList<>();
        String reason = null;
        for (JsonNode issue : root.path("issue")) {
            for (JsonNode coding : issue.path("details").path("coding")) {
                addCode(codes, coding.path("code").asText(null));
            }
            if (reason == null) {
                reason = text(issue.get("diagnostics"), 4 * MAX_REASON);
                if (reason == null) {
                    reason = text(issue.path("details").get("text"), 4 * MAX_REASON);
                }
            }
        }
        return new CmsReply(true, true, Boolean.FALSE, null, null, null,
                CmsLogRedaction.message(reason, MAX_REASON), codes);
    }

    private static List<String> codes(JsonNode node) {
        List<String> codes = new ArrayList<>();
        if (node == null || !node.isArray()) {
            return codes;
        }
        for (JsonNode entry : node) {
            if (entry.isTextual()) {
                addCode(codes, entry.textValue());
            } else if (entry.isObject()) {
                addCode(codes, entry.path("code").asText(null));
            }
        }
        return codes;
    }

    private static void addCode(List<String> codes, String code) {
        if (code == null || codes.size() >= MAX_CODES) {
            return;
        }
        String trimmed = code.trim();
        if (CODE.matcher(trimmed).matches() && !codes.contains(trimmed)) {
            codes.add(trimmed);
        }
    }

    /** A scalar field as text, cut to a length before anything else is done with it. */
    private static String text(JsonNode node, int maxLength) {
        if (node == null || node.isNull() || node.isContainerNode()) {
            return null;
        }
        String text = node.asText();
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.length() > maxLength ? text.substring(0, maxLength) : text;
    }
}
