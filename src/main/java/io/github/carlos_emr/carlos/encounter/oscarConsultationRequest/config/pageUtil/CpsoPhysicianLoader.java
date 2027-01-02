/*
 * Copyright (c) 2026. CARLOS EMR Project.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or modify it under the terms of
 * the GNU General Public License as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Component;

/**
 * Asks the public register of the College of Physicians and Surgeons of Ontario for physicians by name.
 *
 * @since 2026-03-15
 */
@Component
public class CpsoPhysicianLoader {

    private static final URI REGISTER = URI.create("https://register.cpso.on.ca/Get-Search-Results/");
    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 10000;
    private static final int MAX_RESPONSE_BYTES = 512 * 1024;

    private static final ObjectMapper JSON = new ObjectMapper();

    private final URI register;

    public CpsoPhysicianLoader() {
        this(REGISTER);
    }

    /** @param register the address of the search, for a test that has a server of its own */
    CpsoPhysicianLoader(URI register) {
        this.register = register;
    }

    /**
     * Searches by the beginning of one or both names.
     *
     * @return the answer of the register, read as JSON; {@code null} if it is too long to be one
     * @throws IOException if the register cannot be reached, answers with another status than 200 or not with JSON
     */
    JsonNode findByName(String lastName, String firstName) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) register.toURL().openConnection();
        try {
            // A redirect could lead to an address inside the clinic.
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            connection.setRequestProperty("User-Agent", "CARLOS-EMR/1.0");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setDoOutput(true);
            String form = "doctorType=Any" + field("lastName", lastName) + field("firstName", firstName);
            try (OutputStream body = connection.getOutputStream()) {
                body.write(form.getBytes(StandardCharsets.UTF_8));
            }
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                throw new IOException("CPSO register answered with HTTP status " + status);
            }
            try (InputStream answer = connection.getInputStream()) {
                byte[] bytes = answer.readNBytes(MAX_RESPONSE_BYTES + 1);
                return bytes.length > MAX_RESPONSE_BYTES ? null : read(bytes);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static JsonNode read(byte[] answer) throws JsonProcessingException {
        return JSON.readTree(new String(answer, StandardCharsets.UTF_8).trim());
    }

    private static String field(String name, String value) {
        return value.isBlank() ? "" : "&" + name + "=" + URLEncoder.encode(value.trim(), StandardCharsets.UTF_8);
    }
}
