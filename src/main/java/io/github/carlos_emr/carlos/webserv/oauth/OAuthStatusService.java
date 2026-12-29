/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 */

/*
 * Written by Brandon Aubie <brandon@aubie.ca>
 */

/**
 * File: OAuthStatusService.java
 *
 * Purpose:
 *   Exposes a lightweight status/health endpoint for OAuth-authenticated requests.
 *   Allows admins or developers to verify that OAuth tokens are functioning and
 *   that granted scopes/roles are resolved correctly.
 *
 * Responsibilities:
 *   • Provide a JSON response with the authenticated provider’s details and
 *     granted roles/scopes for the active oauth_token.
 *   • Rehydrate persisted scopes from ServiceAccessToken records.
 *   • Act as a debug/diagnostic endpoint without exposing sensitive secrets.
 *
 * Context / Why Added:
 *   Useful for validating OAuth 1.0a integration during development, testing,
 *   or administration. Complements the main token and authorization endpoints.
 *
 * Notes:
 *   • Requires a valid OAuth token; relies on OAuthInterceptor to attach
 *     LoggedInInfo before invocation.
 *   • Never exposes secrets (consumerSecret, tokenSecret) in output.
 *   • Exceptions are logged server-side but return a safe generic error to clients.
 */


package io.github.carlos_emr.carlos.webserv.oauth;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.commn.dao.ServiceAccessTokenDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ServiceAccessToken;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;

@RequestMapping("/oauth")
public class OAuthStatusService extends AbstractServiceImpl {

    private static final Logger logger = MiscUtils.getLogger();

    @Autowired
    private ServiceAccessTokenDao serviceAccessTokenDao;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * Returns JSON containing the authenticated provider's number, name and type
     * and the list of scopes/roles they granted when authorizing this token.
     */
    @GetMapping(value = "/info", produces = MediaType.APPLICATION_JSON_VALUE)
    public String oauthInfo(@RequestHeader HttpHeaders headers) {
        try {
            // 1) grab the LoggedInInfo (set earlier by your interceptor)
            LoggedInInfo loggedInInfo = getLoggedInInfo();
            Provider provider = loggedInInfo.getLoggedInProvider();

            // 2) extract the raw oauth_token from the Authorization header
            //    e.g. "OAuth oauth_consumer_key=…, oauth_token=XYZ, …"
            String authz = headers == null ? null : headers.getFirst("Authorization");
            String token = extractOAuthParam(authz, "oauth_token");

            // 3) lookup the persisted ServiceAccessToken so we can rehydrate scopes
            List<String> roles = Collections.emptyList();
            if (token != null) {
                ServiceAccessToken sat = serviceAccessTokenDao.findByTokenId(token);
                if (sat != null && sat.getScopes() != null) {
                    // scopes were stored as space-separated
                    roles = Arrays.asList(sat.getScopes().split("\\s+"));
                }
            }

            // 4) name the provider by number, name and type only: every valid token may call this
            //    route, whatever its scopes, so nothing else of the record may be sent. Clients
            //    read the "providers" key, so it keeps its name.

            ObjectNode obj = objectMapper.createObjectNode();
            ObjectNode shown = obj.putObject("providers");
            shown.put("providerNo", provider.getProviderNo());
            shown.put("firstName", provider.getFirstName());
            shown.put("lastName", provider.getLastName());
            shown.put("fullName", provider.getFullName());
            shown.put("formattedName", provider.getFormattedName());
            shown.put("providerType", provider.getProviderType());
            obj.put("login", provider.getProviderNo());
            obj.set("roles", objectMapper.valueToTree(roles));

            return obj.toString();

        } catch (Exception e) {
            // Log the exception details on the server
            logger.error("Error building OAuth status response", e);
            // Return a generic error message in the JSON response
            return "{\"error\":\"An internal error occurred. Please try again later.\"}";
        }
    }

    /**
     * Utility: pull a given oauth_XXX parameter from an
     * OAuth Authorization header string.
     */
    private String extractOAuthParam(String authz, String name) {
        if (authz == null || !authz.startsWith("OAuth ")) {
            return null;
        }
        // strip "OAuth "
        String[] parts = authz.substring(6).split(",");
        for (String kv : parts) {
            kv = kv.trim();
            if (kv.startsWith(name + "=")) {
                String val = kv.split("=", 2)[1];
                // remove any surrounding quotes
                if (val.startsWith("\"") && val.endsWith("\"")) {
                    val = val.substring(1, val.length() - 1);
                }
                return val;
            }
        }
        return null;
    }
}
