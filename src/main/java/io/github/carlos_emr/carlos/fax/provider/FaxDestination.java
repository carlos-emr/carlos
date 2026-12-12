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

    /**
     * A stored value has already been reviewed or retained. Never apply interactive
     * typo repairs to it again. Older databases may still hold a formatted number.
     */
    public static PhoneNumber storedContact(String text) {
        var stored = PhoneNumber.fromStored(text);
        if (!stored.isUnreadable()) return stored;
        var parsed = PhoneNumberParser.read(text, PhoneReadContext.of(PhoneFieldKind.FAX, PhoneRoute.SETTER)).number();
        return parsed.isNumber() ? parsed : stored;
    }

    /** Keep explicit international intent when comparing a contact with a log destination. */
    public static String baseComparisonKey(String text) {
        var phone = storedContact(text);
        if (phone.isNumber()) return phone.e164();
        if (text == null || text.contains("+")) return "";
        String digits = phone.digits();
        if (digits.startsWith("011") || digits.startsWith("00")) return "";
        // Unconverted contacts can still contain a label or a note.
        return digits.length() == 10 ? "+1" + digits
                : digits.length() == 11 && digits.startsWith("1") ? "+" + digits : "";
    }

    /**
     * Configured and posted account identifiers are domestic protocol fields. An
     * existing ten-digit line beginning 011 must never become a foreign contact.
     */
    public static String accountNumber(String text) {
        if (text == null) return null;
        if (text.matches("[0-9]{10}")) return text;
        var phone = storedContact(text);
        if (phone.isNumber()) return phone.areaCode().isEmpty() ? null : phone.dialDigits();
        // A legacy provider may return an eleven-digit caller ID for a grandfathered line.
        if (!text.matches("[+0-9() .-]+")) return null;
        String digits = phone.digits();
        return digits.length() == 11 && digits.startsWith("1") ? digits.substring(1) : null;
    }

    /** Preserve exact identifiers for posted accounts, including legacy configured rows. */
    public static boolean sameAccount(String configured, String posted) {
        String line = accountNumber(configured);
        return line != null && line.equals(accountNumber(posted));
    }

    /** Parse compact queued destinations without changing the international signal. */
    public static PhoneNumber fromQueue(String raw) {
        return storedContact(raw);
    }

    /** Derive the provider's stored destination. The extension stays on the cover only. */
    public static String forQueue(PhoneNumber number, FaxConfig.ProviderType providerType) throws FaxProviderException {
        if (number == null) throw new FaxProviderException("Missing fax destination.");
        if (number.isUnreadable()) number = storedContact(number.stored());
        if (providerType == FaxConfig.ProviderType.SRFAX) {
            String dial = SRFaxProviderClient.dialDestination(number);
            // Use the compact international form in storage, including when the
            // expanded wire value would exceed the destination column width.
            return dial.startsWith("011") ? "+" + dial.substring(3) : dial;
        }
        return middlewareQueue(number.isNumber() ? number.dialDigits() : number.digits());
    }

    /** Preserve a queued domestic 1 on send and retry, including Canada's seven-digit 310 numbers. */
    static String middlewareDestination(String queued, PhoneNumber number) throws FaxProviderException {
        String dial = forQueue(number, FaxConfig.ProviderType.MIDDLEWARE);
        if (("1" + dial).equals(queued) && "1".equals(number.countryCode())) return queued;
        return dial;
    }

    /**
     * Select a sender suggested by a contact, never by comparing an international
     * access prefix with the literal characters of a legacy configured line.
     */
    public static String selectContactSender(java.util.List<FaxConfig> accounts,
                                              java.util.Set<String> usableNumbers, String preferredNumber) {
        String base = baseComparisonKey(preferredNumber);
        String fallback = null;
        for (FaxConfig account : accounts) {
            String number = account.getFaxNumber();
            if (number == null || !usableNumbers.contains(number)) continue;
            if (fallback == null) fallback = number;
            String line = accountNumber(number);
            if (line != null && base.equals("+1" + line)) return number;
        }
        return fallback;
    }

    /** A removed explicit account must remain unavailable until the user chooses another. */
    public static String coverSender(java.util.List<FaxConfig> accounts, String posted, String letterhead) {
        if (accounts == null) return null;
        if (posted != null && !posted.isBlank()) {
            for (FaxConfig account : accounts) {
                if (sameAccount(account.getFaxNumber(), posted)) return account.getFaxNumber();
            }
            return null;
        }
        var offered = accounts.stream().map(FaxConfig::getFaxNumber).collect(java.util.stream.Collectors.toSet());
        return selectContactSender(accounts, offered, letterhead);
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
        return selectContactSender(accounts, usableNumbers, preferredNumber);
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
        var number = storedContact(rawNumber);
        // The old middleware string API also accepted a leading '+' on local
        // seven-digit strings. Only retain that behavior for non-numbers.
        if (providerType != FaxConfig.ProviderType.SRFAX && number.isNumber()
                && number.e164().length() == 8 && number.extension().isEmpty()
                && !PhoneNumberParser.read(rawNumber, PhoneReadContext.of(PhoneFieldKind.FAX, PhoneRoute.FORM))
                        .number().isNumber()) {
            return middlewareQueue(number.digits());
        }
        return providerType == FaxConfig.ProviderType.SRFAX
                ? forQueue(number, providerType) : middlewareDestination(rawNumber, number);
    }

    private static String middlewareQueue(String digits) throws FaxProviderException {
        if (digits.length() < 7 || digits.length() > 11) {
            throw new FaxProviderException("The legacy destination must contain seven to eleven digits.");
        }
        return digits;
    }
}
