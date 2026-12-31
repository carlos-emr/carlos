/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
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
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.admin.service.LabKeyPairService;
import io.github.carlos_emr.carlos.admin.service.LabKeyPairService.ClientKeys;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.PublicKey;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Administration &gt; Key Pair Generator: the key pairs of the programs that upload labs.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
public class LabKeyController {

    private static final String CREATE_PAGE = "admin/keygen/createKey";
    private static final Pattern NAME = Pattern.compile("[a-zA-Z0-9._-]+");
    /** The entry of the list of lab types that asks for a type of its own. */
    private static final String OTHER = "OTHER";

    private final LabKeyPairService keys;
    private final KeyManagerViewModelAssembler pages;

    public LabKeyController(LabKeyPairService keys, KeyManagerViewModelAssembler pages) {
        this.keys = keys;
        this.pages = pages;
    }

    @GetMapping("/admin/ViewKeygenKeyManager")
    public String show(Model model) {
        model.addAttribute("page", pages.assemble());
        return "admin/keygen/keyManager";
    }

    /**
     * The key pair of one program, for the page and for whoever sets up a program that uploads labs: the guide of the
     * Excelleris client ({@code docs/excelleris-pull.md}) names this address and the private key in its answer.
     */
    @GetOrPostMapping("/admin/keygen/getPublicKey")
    public void showKey(@RequestParam(name = "id", defaultValue = "") String name, LoggedInInfo user,
                        HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        response.setHeader("Pragma", "no-cache");
        if (name.isBlank()) {
            JsonResponseWriter.write(response, HttpServletResponse.SC_BAD_REQUEST, new KeyRefusal(false, "Public key id is required."));
            return;
        }
        PublicKey key = keys.findClientKeys(name);
        if (key == null) {
            JsonResponseWriter.write(response, HttpServletResponse.SC_NOT_FOUND, new KeyRefusal(false, "Public key was not found."));
            return;
        }
        LogAction.addLog(user, LogConst.READ, "PublicKey", name, "", "private key accessed via API");
        JsonResponseWriter.write(response, new KeyDetails(true, key.getService(), key.getType(),
                key.getBase64EncodedPrivateKey(), key.getMatchingProfessionalSpecialistId()));
    }

    private record KeyDetails(boolean success, String service, String type, String base64EncodedPrivateKey,
                              Integer matchingProfessionalSpecialistId) {
    }

    private record KeyRefusal(boolean success, String error) {
    }

    /** Stores to whom CARLOS can send an answer; without a specialist there is nobody. */
    @PostMapping("/admin/ViewKeygenUpdateMatchingProfessionalSpecialist")
    public void matchSpecialist(@RequestParam("serviceName") String name,
                                @RequestParam(name = "professionalSpecialistId", required = false) Integer specialist,
                                HttpServletResponse response) {
        if (!keys.matchSpecialist(name, specialist)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    @GetMapping(value = "/admin/ViewKeygenCreateKey", params = "!name")
    public String showCreateKey() {
        return CREATE_PAGE;
    }

    /** Answers with the file for the program of the lab, or with the page and the reason why there is none. */
    @PostMapping("/admin/KeygenCreateKey")
    public String createKey(@RequestParam("name") String name, @RequestParam("type") String type,
                            @RequestParam(name = "otherType", defaultValue = "") String otherType,
                            HttpServletResponse response, Model model) throws IOException {
        if (!NAME.matcher(name).matches()) {
            return refuse(model, "Service name contains invalid characters. Only letters, numbers, periods, hyphens and"
                    + " underscores are allowed.");
        }
        if (LabKeyPairService.CARLOS.equals(name)) {
            if (!keys.createCarlosKeys()) {
                return refuse(model, "The oscar key pair has already been created");
            }
            model.addAttribute("message", "CARLOS key pair created successfully");
            return CREATE_PAGE;
        }
        boolean other = OTHER.equals(type);
        if (other && otherType.isBlank()) {
            return refuse(model, "Please specify the other message type");
        }
        ClientKeys created = keys.createClientKeys(name, other ? otherType : type);
        return switch (created.status()) {
            case NAME_TAKEN -> refuse(model, "Key pair has already been created for the service '" + name + "'");
            case CARLOS_KEY_MISSING -> refuse(model, "The CARLOS key pair has not been created yet. Create it first with"
                    + " the service name 'oscar', then create the key pair for '" + name + "' again");
            case CARLOS_KEY_UNUSABLE -> refuse(model, "Could not create key pair. The server log records the cause");
            case CREATED -> {
                send(keyFile(name, created.clientPrivateKey(), created.carlosPublicKey()), response);
                yield null;
            }
        };
    }

    private static String refuse(Model model, String reason) {
        model.addAttribute("message", "Failed: " + reason);
        model.addAttribute("failed", true);
        return CREATE_PAGE;
    }

    /** The titles of the sections are the format that the programs of the labs read. */
    private static String keyFile(String name, String clientKey, String carlosKey) {
        return "-------- Service Name --------\n" + name + "\n------------------------------\n"
                + "----- Client Private Key -----\n" + clientKey + "\n------------------------------\n"
                + "------ Oscar Public Key ------\n" + carlosKey + "\n------------------------------";
    }

    private static void send(String file, HttpServletResponse response) throws IOException {
        byte[] content = file.getBytes(StandardCharsets.US_ASCII);
        response.setContentType("text/plain");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Content-Disposition", "attachment; filename=keyPair.key");
        response.setContentLength(content.length);
        response.getOutputStream().write(content);
    }
}
