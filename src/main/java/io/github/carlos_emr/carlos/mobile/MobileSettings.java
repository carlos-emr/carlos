/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsCalendarZone;
import org.apache.logging.log4j.LogManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/** Disabled by default. Reads explicit HTTPS clinic settings and validates startup activation. */
@Component
public class MobileSettings {
    static final String DEFAULT_CLIENT = "carlos-mobileapp";
    static final String CLIENT = DEFAULT_CLIENT;
    static final List<String> SCOPES = List.of("profile.read", "schedule.read", "patient.basic.read", "appointment.history.read");
    private static final String DISABLED = "false";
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

    record Config(String clientId, String issuer, String redirect, ZoneId zone, boolean issuance, boolean clinical) {
        Config(String issuer, String redirect, ZoneId zone, boolean issuance, boolean clinical) {
            this(DEFAULT_CLIENT, issuer, redirect, zone, issuance, clinical);
        }

        void requireContext(String contextPath) {
            if (!URI.create(issuer).getPath().equals(contextPath)) throw new MobileError(503, "issuer_context_mismatch");
        }

        String audience() {
            return issuer + "/mobile/v1";
        }

        /** Deterministic digest of the immutable registration contract for drift detection. */
        String configDigest() {
            return MobileProof.digest(clientId + "|" + issuer + "|" + redirect + "|" + audience()
                    + "|" + String.join(" ", SCOPES));
        }
    }

    String clientId() {
        String value = properties.getProperty("mobile.clientId", DEFAULT_CLIENT).strip();
        if (!value.matches("[A-Za-z0-9._-]{1,64}")) {
            LogManager.getLogger(MobileSettings.class).error("Invalid mobile.clientId setting");
            throw new MobileError(503, "configuration_unavailable");
        }
        return value;
    }

    boolean enabled() {
        return flag("enabled");
    }

    /** A malformed setting suspends the API. Account changes must still withdraw any live devices. */
    boolean withdrawalRequired() {
        return !DISABLED.equals(switchValue("enabled"));
    }

    /** Active key version identifier stamped into encrypted mobile references and cursors. */
    String referenceKeyId() {
        String kid = properties.getProperty("mobile.referenceKeyId", "k1").strip();
        return kid.matches("[A-Za-z0-9_-]{1,16}") ? kid : "k1";
    }

    void suspend() {
        initialized = false;
    }

    void initialized() {
        initialized = true;
    }

    boolean isInitialized() {
        return initialized;
    }

    Config read() {
        if (!enabled()) throw new MobileError(404, "not_found");
        if (!initialized) throw new MobileError(503, "activation_incomplete");
        return configuration();
    }

    Config configuration() {
        if (!enabled()) throw new MobileError(404, "not_found");
        try {
            String client = clientId();
            String issuer = https("issuer");
            String redirect = https("redirect");
            String zone = properties.getProperty("mobile.zone");
            if (issuer.endsWith("/") || zone == null || !ZoneId.getAvailableZoneIds().contains(zone)) {
                throw new IllegalArgumentException();
            }
            ZoneId selected = ZoneId.of(zone);
            boolean clinical = flag("clinical");
            if (clinical) requireClinicZone(selected);
            // Refuse a malformed chart number switch here, before any patient card is read.
            flag("chartNumber");
            return new Config(client, issuer, redirect, selected, flag("issuance"), clinical);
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

    /** Parsed like the other switches: absent means off, and a malformed value suspends mobile. */
    boolean chartNumberApproved() {
        return flag("chartNumber");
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
