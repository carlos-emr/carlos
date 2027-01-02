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
 */
package io.github.carlos_emr.carlos.admin.web;

import java.io.IOException;
import java.util.Date;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.admin.service.OAuthClientRegistrationService;
import io.github.carlos_emr.carlos.admin.service.OAuthClientRevocationService;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ServiceAccessTokenDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceClientDao;
import io.github.carlos_emr.carlos.commn.model.ServiceAccessToken;
import io.github.carlos_emr.carlos.commn.model.ServiceClient;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Administration &gt; Integration &gt; REST Clients: the programs that may use the REST services and the access tokens
 * they hold. The script of the page reads and sends JSON.
 *
 * <p>No answer contains the secret of a client or a token.</p>
 *
 * @since 2026-05-19
 */
@Controller
public class ApiClientController {

    private static final Logger logger = MiscUtils.getLogger();

    private final ServiceClientDao clients;
    private final ServiceAccessTokenDao tokens;
    private final OAuthClientRegistrationService registration;
    private final OAuthClientRevocationService revocation;

    public ApiClientController(ServiceClientDao clients, ServiceAccessTokenDao tokens,
            OAuthClientRegistrationService registration, OAuthClientRevocationService revocation) {
        this.clients = clients;
        this.tokens = tokens;
        this.registration = registration;
        this.revocation = revocation;
    }

    @GetMapping("/admin/ViewApiClients")
    @RequiresPrivilege("_admin")
    public String show() {
        return "admin/api/clients";
    }

    @GetMapping("/admin/api/clientManageList")
    @RequiresPrivilege("_admin")
    public void listClients(HttpServletResponse response) throws IOException {
        JsonResponseWriter.write(response, clients.findAll().stream().map(ClientEntry::of).toList());
    }

    @GetMapping("/admin/api/clientManageListTokens")
    @RequiresPrivilege("_admin")
    public void listTokens(HttpServletResponse response) throws IOException {
        JsonResponseWriter.write(response, tokens.findAll().stream().map(TokenEntry::of).toList());
    }

    /** @param lifetime of the tokens in seconds; a text that is no number means 0 */
    @PostMapping("/admin/api/clientManageAdd")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public void add(@RequestParam(defaultValue = "") String name, @RequestParam(required = false) String uri,
            @RequestParam(defaultValue = "") String lifetime, LoggedInInfo user, HttpServletResponse response)
            throws IOException {
        String error = "";
        if (name.isEmpty()) {
            error = "Add Failure: Cannot add Client with empty value.";
        } else if (!registration.register(user, name, uri, seconds(lifetime))) {
            error = "Add Failure: Could not add entry to database.Name already being used.";
        }
        JsonResponseWriter.write(response, new Answer("add", name, null, error.isEmpty(), error));
    }

    /** Removes a client together with its tokens. */
    @PostMapping("/admin/api/clientManageDelete")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public void delete(@RequestParam int id, LoggedInInfo user, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        var deletion = revocation.deleteClient(id);
        if (deletion.deleted()) {
            audit(user, request, "OAuthClient.delete", "clientId=" + id + " accessTokens=" + deletion.accessTokensDeleted()
                    + " requestTokens=" + deletion.requestTokensDeleted());
        }
        JsonResponseWriter.write(response, new Answer("delete", null, String.valueOf(id), deletion.deleted(),
                deletion.deleted() ? "" : "Delete Failure: Client not found."));
    }

    /** Removes one access token; the client stays. */
    @PostMapping("/admin/api/clientManageRevokeToken")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public void revokeToken(@RequestParam int id, LoggedInInfo user, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        var revoked = revocation.revokeToken(id);
        revoked.ifPresent(token -> audit(user, request, "OAuthAccessToken.revoke", "tokenDbId=" + id
                + " clientId=" + token.clientId() + " providerNo=" + LogSafe.sanitize(token.providerNo())));
        JsonResponseWriter.write(response, new Answer("revokeToken", null, String.valueOf(id), revoked.isPresent(),
                revoked.isPresent() ? "" : "Revoke Failure: Access token not found."));
    }

    private static int seconds(String lifetime) {
        try {
            return Integer.parseInt(lifetime);
        } catch (NumberFormatException noNumber) {
            return 0;
        }
    }

    /** The access is gone when this runs, so a failure to write the audit row must not report the opposite. */
    private static void audit(LoggedInInfo user, HttpServletRequest request, String content, String detail) {
        try {
            LogAction.addLogSynchronous(Objects.toString(user.getLoggedInProviderNo(), ""), LogConst.DELETE, content, detail,
                    request.getRemoteAddr());
        } catch (RuntimeException failure) {
            logger.error("Audit log failed after {}: {}", content, LogSafe.exceptionTrace(failure));
        }
    }

    private record Answer(String method, @JsonInclude(JsonInclude.Include.NON_NULL) String name,
            @JsonInclude(JsonInclude.Include.NON_NULL) String id, boolean success, String error) {
    }

    private record ClientEntry(Integer id, String name, String key, String uri, Integer lifetime) {
        private static ClientEntry of(ServiceClient client) {
            return new ClientEntry(client.getId(), client.getName(), client.getKey(), client.getUri(), client.getLifetime());
        }
    }

    private record TokenEntry(Integer id, Integer clientId, String scopes, long lifetime, long issued, Date dateCreated,
            String providerNo) {
        private static TokenEntry of(ServiceAccessToken token) {
            return new TokenEntry(token.getId(), token.getClientId(), token.getScopes(), token.getLifetime(),
                    token.getIssued(), token.getDateCreated(), token.getProviderNo());
        }
    }
}
