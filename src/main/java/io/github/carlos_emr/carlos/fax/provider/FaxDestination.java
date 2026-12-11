/* Copyright (c) 2026 CARLOS Contributors. GPL version 2 or later. */
package io.github.carlos_emr.carlos.fax.provider;

import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import io.github.carlos_emr.carlos.phone.PhoneNumberParser;
import io.github.carlos_emr.carlos.phone.PhoneReadContext;
import io.github.carlos_emr.carlos.phone.PhoneRefusal;
import io.github.carlos_emr.carlos.phone.PhoneRoute;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;

/** Provider-aware validation before files are published or fax jobs are queued. */
public final class FaxDestination {
    private FaxDestination() {}

    /** Read a required, transient destination. The parser performs no archive or queue writes. */
    public static PhoneNumber readTyped(String text) {
        var reading = PhoneNumberParser.read(text, PhoneReadContext.of(PhoneFieldKind.FAX, PhoneRoute.FORM));
        if (!reading.number().isNumber()) {
            throw new FaxNumberRefusedException(reading.refusal() == null ? PhoneRefusal.NOT_A_NUMBER : reading.refusal(),
                    reading.digitCount());
        }
        return reading.number();
    }

    /** The canonical base for comparing typed or queued numbers without a fax extension. */
    public static String baseComparisonKey(String text) {
        String canonical = PhoneNumberParser.read(text, PhoneReadContext.of(PhoneFieldKind.FAX, PhoneRoute.FORM))
                .number().e164();
        if (!canonical.isEmpty() || text == null) return canonical;
        // Historical middleware jobs accepted shorter digits and punctuation-only spellings.
        return text.strip().matches("[+0-9() .-]+") ? text.replaceAll("[^0-9]", "") : "";
    }

    /** Apply the selected provider's queue rules to dial digits, excluding the extension. */
    public static String forQueue(PhoneNumber number, FaxConfig.ProviderType providerType) throws FaxProviderException {
        String dial = number.dialDigits();
        // SRFax stores international numbers compactly and expands them on transmission. Its
        // 15-digit limit applies to the E.164 base, before the 011 access prefix is added.
        if (providerType == FaxConfig.ProviderType.SRFAX && dial.startsWith("011")) {
            return forQueue(number.e164(), providerType);
        }
        return forQueue(dial, providerType);
    }

    /**
     * Selects a compatible sender explicitly instead of depending on browser selection of
     * the first option, which might be disabled.
     * @param accounts accounts in display order
     * @param usableNumbers sender numbers already validated for this destination
     * @param preferredNumber provider's preferred sender, possibly null or unavailable
     * @return preferred usable number, otherwise the first usable number, or null
     */
    public static String selectSenderNumber(java.util.List<FaxConfig> accounts,
                                            java.util.Set<String> usableNumbers, String preferredNumber) {
        if (preferredNumber != null && usableNumbers.contains(preferredNumber)) return preferredNumber;
        String preferredBase = baseComparisonKey(preferredNumber);
        if (!preferredBase.isEmpty()) {
            for (FaxConfig account : accounts) {
                String number = account.getFaxNumber();
                if (number != null && usableNumbers.contains(number)
                        && preferredBase.equals(baseComparisonKey(number))) return number;
            }
        }
        for (FaxConfig account : accounts) {
            String number = account.getFaxNumber();
            if (number != null && usableNumbers.contains(number)) return number;
        }
        return null;
    }

    /**
     * Returns a compact queue value without losing the international dialing signal.
     * SRFax validation delegates to its transmission normalizer, but expansion to 011 is
     * deferred until transmission so a long international number is not normalized twice.
     * @param rawNumber destination supplied by the user
     * @param providerType selected active account's provider type; null means legacy middleware
     * @return digits, prefixed with '+' for an explicitly international SRFax destination
     * @throws FaxProviderException if the destination fails the selected provider's rules
     */
    public static String forQueue(String rawNumber, FaxConfig.ProviderType providerType) throws FaxProviderException {
        String raw = rawNumber == null ? "" : rawNumber.trim();
        String digits = raw.replaceAll("\\D", "");
        if (providerType == FaxConfig.ProviderType.SRFAX) {
            String dialable = SRFaxProviderClient.normalizeDestinationNumber(raw);
            // Canonical queue values also deduplicate 10-digit/+1 NANP numbers and
            // equivalent +CC/011CC international recipients before any job is persisted.
            return dialable.startsWith("011") ? "+" + dialable.substring(3) : dialable;
        }
        if (digits.length() < 7 || digits.length() > 11) {
            throw new FaxProviderException("The legacy destination must contain seven to eleven digits.");
        }
        return digits;
    }
}
