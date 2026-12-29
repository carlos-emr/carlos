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
package io.github.carlos_emr.carlos.integration.oneid.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdCryptoContext;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdStrictJsonReader;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The format of {@code oneid_browser_grant.encrypted_launch_context}, in both directions: the
 * launch parameters of one sign-in as JSON, sealed with the {@code {ONEID1}} cipher and bound to
 * the grant's handle hash, so the value opens only for the grant it was written for.
 *
 * <p>Written where a grant is created, and only when the gateway is enabled; read by
 * {@link OneIdLaunchContextResolver}. The column is cleared whenever the grant's access token is
 * (see {@link OneIdBrowserGrant#setEncryptedAccessToken}), so launch parameters never outlive
 * the token they came with.</p>
 *
 * @since 2026-12-08
 */
public final class OneIdSealedLaunchContext {

    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String TABLE = "oneid_browser_grant";
    private static final String COLUMN = "encrypted_launch_context";
    private static final String PURPOSE = "grant_launch_context";
    private static final String TOOLBAR = "toolbar";
    private static final String AUTHZID = "authzid";
    private static final String RID = "rid";

    /** Longest JSON text stored; the strict reader that opens it accepts no more than 64 KiB. */
    static final int MAX_JSON_CHARS = 60 * 1024;

    private OneIdSealedLaunchContext() {
    }

    /**
     * Seals launch parameters for a grant.
     *
     * @param cipher            OneIdEnvelopeCipher the {@code {ONEID1}} cipher; may be {@code null}
     * @param deploymentId      String the deployment id
     * @param grantHandleSha256 String the grant's handle hash, which the sealed value is bound to
     * @param parameters        OneIdLaunchParameters what the sign-in returned; may be {@code null}
     * @return String the sealed value, or {@code null} when there is no cipher, nothing to store,
     *         or more than the format can hold
     */
    public static String seal(
            OneIdEnvelopeCipher cipher,
            String deploymentId,
            String grantHandleSha256,
            OneIdLaunchParameters parameters) {
        if (cipher == null || parameters == null || parameters.isEmpty()) {
            return null;
        }
        ObjectNode root = MAPPER.createObjectNode();
        ObjectNode toolbar = root.putObject(TOOLBAR);
        parameters.toolbarValues().forEach(toolbar::put);
        if (parameters.authzid() != null) {
            root.put(AUTHZID, parameters.authzid());
        }
        ArrayNode rid = root.putArray(RID);
        parameters.rid().forEach(rid::add);
        String json = root.toString();
        if (json.length() > MAX_JSON_CHARS) {
            // The capture limits keep the text well under this. A value that could not be read
            // back is not stored, and a sign-in does not fail over it: the provincial service
            // that needs a parameter reports it missing.
            logger.warn("ONE ID launch parameters not stored: TOO_LARGE");
            return null;
        }
        return cipher.seal(context(deploymentId, grantHandleSha256), json);
    }

    /**
     * Opens a grant's sealed launch parameters.
     *
     * @param cipher OneIdEnvelopeCipher the {@code {ONEID1}} cipher
     * @param grant  OneIdBrowserGrant the grant
     * @return OneIdLaunchParameters the stored parameters; {@link OneIdLaunchParameters#EMPTY}
     *         when the grant stored none
     * @throws IllegalStateException when the stored value cannot be opened or is not in this format
     */
    public static OneIdLaunchParameters open(OneIdEnvelopeCipher cipher, OneIdBrowserGrant grant) {
        String sealed = grant.getEncryptedLaunchContext();
        if (sealed == null || sealed.isBlank()) {
            return OneIdLaunchParameters.EMPTY;
        }
        if (cipher == null) {
            throw new IllegalStateException("No cipher to open the grant's launch context");
        }
        try {
            String json = cipher.open(
                    context(OneIdExactBytes.fromUtf8Bytes(grant.getDeploymentId()), grant.getGrantHandleSha256()),
                    sealed);
            JsonNode root = OneIdStrictJsonReader.parseStrictObject(json);
            Map<String, String> toolbar = new LinkedHashMap<>();
            JsonNode toolbarNode = root.get(TOOLBAR);
            if (toolbarNode != null && toolbarNode.isObject()) {
                Iterator<Map.Entry<String, JsonNode>> members = toolbarNode.fields();
                while (members.hasNext()) {
                    Map.Entry<String, JsonNode> member = members.next();
                    toolbar.put(member.getKey(), requireText(member.getValue()));
                }
            }
            JsonNode authzidNode = root.get(AUTHZID);
            String authzid = authzidNode == null || authzidNode.isNull() ? null : requireText(authzidNode);
            List<String> rid = new ArrayList<>();
            JsonNode ridNode = root.get(RID);
            if (ridNode != null && ridNode.isArray()) {
                for (JsonNode value : ridNode) {
                    rid.add(requireText(value));
                }
            }
            return new OneIdLaunchParameters(toolbar, authzid, rid);
        } catch (IllegalStateException e) {
            throw e;
        } catch (RuntimeException e) {
            // The cause is kept for the caller's log; it carries no stored value.
            throw new IllegalStateException("The grant's launch context could not be opened", e);
        }
    }

    private static String requireText(JsonNode node) {
        if (!node.isTextual()) {
            throw new IllegalStateException("The grant's launch context is not in the expected format");
        }
        return node.asText();
    }

    private static OneIdCryptoContext context(String deploymentId, String grantHandleSha256) {
        // Component order as for the grant's other sealed columns (access token, entitlements).
        return new OneIdCryptoContext(deploymentId, TABLE, COLUMN, grantHandleSha256, PURPOSE);
    }
}
