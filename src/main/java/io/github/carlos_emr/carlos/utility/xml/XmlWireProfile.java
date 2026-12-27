/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility.xml;


/** Explicit, request-scoped exceptions to the published XML contract. Never guesses from a value. */
public enum XmlWireProfile {
    PUBLISHED("published"),
    MOXY_LEGACY("moxy-legacy"),
    MOXY_DATE_ONLY_BIRTHDAY("moxy-date-only-birthday"),
    GLASSFISH_NUMERIC_CHARACTERS("glassfish-numeric-characters"),
    GLASSFISH_LEGACY("glassfish-legacy");

    public static final String HEADER = "X-Carlos-XML-Profile";
    public static final ScopedValue<XmlWireProfile> SCOPE = ScopedValue.newInstance();
    private final String wireName;

    XmlWireProfile(String wireName) {
        this.wireName = wireName;
    }

    public boolean numericCharacters() {
        return this == GLASSFISH_NUMERIC_CHARACTERS || this == GLASSFISH_LEGACY;
    }

    public String wireName() {
        return wireName;
    }

    /** Unknown/empty names fail explicitly; no fallback can silently change character identity. */
    public static XmlWireProfile parse(String value) {
        for (XmlWireProfile profile : values()) {
            if (profile.wireName.equals(value)) return profile;
        }
        throw new IllegalArgumentException("Unsupported XML compatibility profile");
    }

    public static ScopedValue.Carrier bind(XmlWireProfile profile) {
        return ScopedValue.where(SCOPE, java.util.Objects.requireNonNull(profile));
    }

    /** Both servlet transports bind their profile for exactly one synchronous dispatch. */
    public static XmlWireProfile current() {
        return SCOPE.orElse(PUBLISHED);
    }
}
