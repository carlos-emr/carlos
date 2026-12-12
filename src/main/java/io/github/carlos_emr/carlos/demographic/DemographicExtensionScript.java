/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.apache.commons.codec.digest.DigestUtils;

import io.github.carlos_emr.CarlosProperties;

/**
 * The optional clinic-authored demographic hook. Only server configuration supplies
 * source. A clinic change between rendering and fetching fails the browser's SRI check.
 *
 * @param source JavaScript configured for registration and edit
 */
public record DemographicExtensionScript(String source) {
    /**
     * @param properties current clinic configuration
     * @return configured script, accepting the single script wrapper used on registration
     */
    public static DemographicExtensionScript from(CarlosProperties properties) {
        String value = properties.getProperty("demographicExtJScript", "");
        return new DemographicExtensionScript(value == null ? "" : value.strip()
                .replaceFirst("(?is)^<script(?:\\s[^>]*)?>(.*)</script>$", "$1"));
    }

    /** @return bytes served by the authenticated extension endpoint */
    public byte[] bytes() {
        return source.getBytes(StandardCharsets.UTF_8);
    }

    /** @return SHA-384 SRI value, or an empty string when the extension is disabled */
    public String integrity() {
        return source.isBlank() ? "" : "sha384-" + Base64.getEncoder().encodeToString(DigestUtils.sha384(bytes()));
    }
}
