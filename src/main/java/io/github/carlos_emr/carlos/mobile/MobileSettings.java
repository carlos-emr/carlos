/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.CarlosProperties;
import org.apache.logging.log4j.LogManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import java.net.URI;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.List;
import java.util.Properties;

import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsCalendarZone;
import java.util.Locale;

/** External addresses come only from the clinic configuration, never from forwarded headers. */
@Component
public class MobileSettings {
    private static final String DOCUMENT_ROOT = "BASE_DOCUMENT_DIR";
    private static final String DISABLED = "false";
    static final List<String> SCOPES = List.of("profile.read", "schedule.read", "patient.basic.read",
            "appointment.history.read");
    static final String CLIENT = "carlos-mobileapp";
    private final Properties properties;
    private volatile boolean initialized;

    /** Reads the clinic configuration. Activation also requires successful startup reconciliation. */
    @Autowired
    public MobileSettings() {
        this(CarlosProperties.getInstance());
    }

    MobileSettings(Properties properties) {
        this.properties = properties;
    }

    record Config(String issuer, String redirect, ZoneId zone, boolean issuance, boolean clinical) {
        void requireContext(String contextPath) {
            if (!URI.create(issuer).getPath().equals(contextPath)) throw new MobileError(503, "issuer_context_mismatch");
        }

        String audience() {
            return issuer + "/mobile/v1";
        }
    }

    boolean enabled() {
        return flag("enabled");
    }

    /** A malformed setting suspends the API. Account changes must still withdraw any live devices. */
    boolean withdrawalRequired() {
        return !DISABLED.equals(switchValue("enabled"));
    }

    Path marker() {
        return PathValidationUtils.resolveConfiguredDirectory(properties.getProperty(DOCUMENT_ROOT),
                DOCUMENT_ROOT).toPath().resolve(".carlos-mobile-active");
    }

    /** Independent activation witness. A read-only document mount must not mask a failed withdrawal. */
    Path witness() {
        String base = System.getProperty("catalina.base");
        Path directory = base == null ? marker().getParent()
                : PathValidationUtils.resolveConfiguredDirectory(base, "catalina.base").toPath().resolve("work");
        // Lexical normalization does not require the document volume to be online.
        String documents = Path.of(properties.getProperty(DOCUMENT_ROOT, "")).toAbsolutePath().normalize().toString();
        return directory.resolve(".carlos-mobile-active-" + MobileProof.digest(documents));
    }

    void suspend() {
        initialized = false;
    }

    void initialized() {
        initialized = true;
    }

    Config read() {
        if (!enabled()) throw new MobileError(404, "not_found");
        if (!initialized) throw new MobileError(503, "activation_incomplete");
        return configuration();
    }

    Config configuration() {
        if (!enabled()) throw new MobileError(404, "not_found");
        try {
            String issuer = https("issuer");
            String redirect = https("redirect");
            String zone = properties.getProperty("mobile.zone");
            if (issuer.endsWith("/") || zone == null || !ZoneId.getAvailableZoneIds().contains(zone)) {
                throw new IllegalArgumentException();
            }
            ZoneId selected = ZoneId.of(zone);
            boolean clinical = flag("clinical");
            if (clinical) requireClinicZone(selected);
            return new Config(issuer, redirect, selected, flag("issuance"), clinical);
        } catch (IllegalArgumentException e) {
            LogManager.getLogger(MobileSettings.class).error("Check mobile issuer, redirect, zone and switches");
            throw new MobileError(503, "configuration_unavailable");
        }
    }

    private static void requireClinicZone(ZoneId selected) {
        try {
            if (selected.getRules().equals(CdsCalendarZone.requireCurrentCalendarRules().getRules())) return;
        } catch (io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsImportException invalid) {
            LogManager.getLogger(MobileSettings.class).error("Unsupported runtime clinic calendar");
        }
        LogManager.getLogger(MobileSettings.class).error("Align mobile.zone with the CARLOS runtime calendar");
        throw new MobileError(503, "clinic_zone_mismatch");
    }

    boolean mappingConfigured() {
        return "program".equals(properties.getProperty("mobile.facilityMapping")) && MobileVisits.validMapping(statuses());
    }

    String statuses() {
        return properties.getProperty("mobile.statuses", "");
    }

    boolean chartNumberApproved() {
        return "true".equals(properties.getProperty("mobile.chartNumber"));
    }

    private boolean flag(String name) {
        return switch (switchValue(name)) {
            case "true" -> true;
            case DISABLED -> false;
            default -> {
                LogManager.getLogger(MobileSettings.class).error("Invalid mobile.{} switch. Expected true or false", name);
                throw new MobileError(503, "configuration_unavailable");
            }
        };
    }

    private String switchValue(String name) {
        return properties.getProperty("mobile." + name, DISABLED).strip().toLowerCase(Locale.ROOT);
    }

    private String https(String name) {
        String value = properties.getProperty("mobile." + name, "");
        URI uri = URI.create(value);
        if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null
                || uri.getPort() > 65535 || uri.getPort() == 0 || !uri.normalize().equals(uri)
                || uri.getRawQuery() != null || uri.getRawFragment() != null
                || !uri.getRawPath().matches("[a-zA-Z0-9._~/-]*") || value.length() > 512) {
            throw new IllegalArgumentException();
        }
        return value;
    }
}
