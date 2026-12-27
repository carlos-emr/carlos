/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;

/** Writes what a script of the form page receives. Nothing here is ever stored by the browser or a proxy. */
final class JsonReply {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String DENIED = "You do not have access to this form or patient.";

    private JsonReply() { }

    static void send(HttpServletResponse response, JsonNode body) throws IOException {
        send(response, HttpServletResponse.SC_OK, "application/json", body);
    }

    static void refuse(HttpServletResponse response, FormRefusal refusal) throws IOException {
        send(response, refusal.code().status(), "application/json", error(code(refusal.code()), refusal.getMessage(), refusal.issues()));
    }

    static void refuse(HttpServletResponse response, RequestRefused refusal) throws IOException {
        send(response, refusal.status(), "application/json", error("invalid", refusal.getMessage(), List.of()));
    }

    /** The reason stays on the server: which privilege is missing is of no use to the clinician. */
    static void deny(HttpServletResponse response) throws IOException {
        send(response, HttpServletResponse.SC_FORBIDDEN, "application/json", error("denied", DENIED, List.of()));
    }

    static void fail(HttpServletResponse response) throws IOException {
        send(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "application/json",
                error("failed", "CARLOS could not complete this request.", List.of()));
    }

    /** Status, headers and body for a request with a method that the route does not have. */
    static void allowOnly(HttpServletResponse response, String methods) throws IOException {
        response.setHeader("Allow", methods);
        send(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED, "application/json",
                error("invalid", "This address does not accept the request method.", List.of()));
    }

    static void send(HttpServletResponse response, int status, String contentType, JsonNode body) throws IOException {
        byte[] bytes = MAPPER.writeValueAsBytes(body);
        noStore(response);
        response.setStatus(status);
        response.setContentType(contentType + ";charset=UTF-8");
        response.setContentLength(bytes.length);
        response.getOutputStream().write(bytes);
    }

    static void noStore(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
    }

    static String code(FormRefusal.Code code) {
        return code == FormRefusal.Code.NOT_FOUND ? "notFound" : code.name().toLowerCase(java.util.Locale.ROOT);
    }

    private static ObjectNode error(String code, String message, List<FormRefusal.Issue> issues) {
        ObjectNode body = JsonNodeFactory.instance.objectNode();
        ObjectNode error = body.putObject("error").put("code", code).put("message", message);
        ArrayNode items = error.putArray("items");
        ArrayNode confirm = error.putArray("confirm");
        for (FormRefusal.Issue issue : issues) {
            if (issue.confirmable()) {
                confirm.addObject().put("id", issue.check()).put("message", issue.message());
                continue;
            }
            ObjectNode item = items.addObject().put("item", issue.item());
            if (issue.row() != null) item.put("row", issue.row());
            item.put("message", issue.message());
        }
        return body;
    }
}
