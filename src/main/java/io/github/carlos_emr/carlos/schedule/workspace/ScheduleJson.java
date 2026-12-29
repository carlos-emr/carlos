/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.io.IOException;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.http.HttpServletResponse;

/**
 * The Schedule Workspace's JSON answers: a body serialized by Jackson, never cached, never sniffed.
 * An error answer carries only a fixed error token (and the confirmations a move still needs), never
 * a submitted value or a server message.
 *
 * @since 2026-12-21
 */
final class ScheduleJson {

    private static final ObjectMapper JSON = new ObjectMapper();

    private ScheduleJson() {
    }

    /**
     * Writes a JSON answer.
     *
     * @param response the response
     * @param status   the HTTP status
     * @param body     the value to serialize
     * @throws IOException if the response cannot be written
     */
    static void write(HttpServletResponse response, int status, Object body) throws IOException {
        byte[] bytes = JSON.writeValueAsBytes(body);
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.getOutputStream().write(bytes); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- application/json serialized by Jackson from server-built records; nothing submitted is echoed raw
    }

    /**
     * Writes an error answer.
     *
     * @param response the response
     * @param status   the HTTP status
     * @param error    the error token
     * @throws IOException if the response cannot be written
     */
    static void error(HttpServletResponse response, int status, String error) throws IOException {
        write(response, status, new ErrorDto(error, null));
    }

    /**
     * An error answer.
     *
     * @param error   a fixed token naming what failed
     * @param confirm for a move that needs confirming, what the user must confirm
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ErrorDto(String error, List<String> confirm) {
    }
}
