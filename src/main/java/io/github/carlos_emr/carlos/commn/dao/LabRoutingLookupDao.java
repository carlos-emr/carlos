/* Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors (modifications)
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import jakarta.persistence.Query;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Repository;

/**
 * Bound legacy lab matching queries; reads join the same transaction as lab/routing writes.
 * @since 2026-11-06
 */
@Repository
public class LabRoutingLookupDao extends AbstractDaoImpl<Demographic> {
    private static final Pattern HL7_DOB =
            Pattern.compile("(?<year>\\d{4})(?:-?(?<month>\\d{2})(?:-?(?<day>\\d{2}))?)?");
    private static final Set<String> PROVIDER_COLUMNS = Set.of(
            "ohip_no", "provider_no", "last_name", "first_name", "practitionerno", "hso_no");

    /** Creates the demographic-backed lab lookup DAO. */
    public LabRoutingLookupDao() { super(Demographic.class); }

    /**
     * Matched patient projection.
     * @param demographicNo int patient identifier
     * @param providerNo String primary provider identifier, trimmed and empty for SQL NULL
     */
    public record Patient(int demographicNo, String providerNo) { }
    /**
     * CML provider identifier projection.
     * @param providerNo String provider identifier, trimmed and empty for SQL NULL
     * @param ohipNo String billing identifier, trimmed and empty for SQL NULL
     */
    public record ProviderIdentifier(String providerNo, String ohipNo) { }

    /**
     * Matches a provider using an allowlisted column; other columns fall back to ohip_no.
     * Ontario identifiers are trimmed and OHIP identifiers padded to six digits; other
     * provinces retain legacy LIKE matching.
     * @param column String provider column name, null or unrecognized means ohip_no
     * @param identifier String identifier or non-Ontario LIKE pattern
     * @param ontario boolean whether Ontario exact matching applies
     * @param limit Integer optional positive maximum row count
     * @param orderByLength boolean whether to order by given-name length
     * @return List&lt;String&gt; trimmed matching provider identifiers
     * @throws NullPointerException if identifier is null for Ontario matching
     */
    // The column must match PROVIDER_COLUMNS exactly; all identifier values are bound parameters.
    @SuppressWarnings("java:S2077")
    // FindSecBugs IMPROPER_UNICODE: The folded column is checked against a finite ASCII allowlist before SQL composition; identifier values remain bound parameters.
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "the folded column must match the finite ASCII PROVIDER_COLUMNS allowlist; identifiers are bound parameters, not folded trust decisions")
    public List<String> findProviders(String column, String identifier, boolean ontario,
                                      Integer limit, boolean orderByLength) {
        String selected = column == null ? "ohip_no" : column.trim().toLowerCase(Locale.ROOT);
        if (!PROVIDER_COLUMNS.contains(selected)) selected = "ohip_no";
        String value = identifier;
        if (ontario) {
            value = value.trim();
            if (selected.equals("ohip_no")) value = StringUtils.leftPad(value, 6, '0');
        }
        Query query = entityManager.createNativeQuery("SELECT provider_no FROM provider WHERE " + selected
                + (ontario ? " = ?1" : " LIKE ?1")
                + (orderByLength ? " ORDER BY LENGTH(first_name)" : ""));
        query.setParameter(1, value);
        if (limit != null && limit > 0) query.setMaxResults(limit);
        List<?> rows = query.getResultList();
        return rows.stream().map(row -> StringUtils.trimToEmpty((String) row)).toList();
    }

    /**
     * Finds the providers who hold a licence number of a college. Each college numbers its own members, so the
     * number alone does not say who is meant.
     * @param licenceNumber String licence number, never null
     * @param licenceTypes Set&lt;String&gt; licence types of a provider record that count, in upper case; an empty
     *                     string stands for a record that states none
     * @return List&lt;String&gt; matching provider numbers
     */
    public List<String> findProvidersByLicence(String licenceNumber, Set<String> licenceTypes) {
        return entityManager.createQuery("SELECT p.providerNo FROM Provider p WHERE p.practitionerNo = ?1"
                        + " AND UPPER(TRIM(COALESCE(p.practitionerNoType, ''))) IN ?2 ORDER BY p.providerNo", String.class)
                .setParameter(1, licenceNumber).setParameter(2, licenceTypes).getResultList();
    }

    /** @return List&lt;ProviderIdentifier&gt; provider/OHIP pairs with nonempty OHIP identifiers */
    public List<ProviderIdentifier> findCmlProviderIdentifiers() {
        List<?> rows = entityManager.createNativeQuery(
                "SELECT provider_no, ohip_no FROM provider WHERE ohip_no != ''").getResultList();
        return rows.stream().map(value -> {
            Object[] row = (Object[]) value;
            return new ProviderIdentifier(StringUtils.trimToEmpty((String) row[0]),
                    StringUtils.trimToEmpty((String) row[1]));
        }).toList();
    }

    /**
     * Lists possible charts, including merged charts, before OLIS compares the complete card and issuer.
     * Ontario numbers may be stored with a version suffix and with spaces or hyphens between groups.
     * Keep the indexed HIN column unmodified and allow patterns only for ten validated digits.
     *
     * @param number nonempty canonical health number
     * @return candidate charts, which may include longer numbers sharing the same prefix
     */
    public List<Demographic> findOlisCandidates(String number) {
        if (!number.matches("\\d{10}")) {
            // In particular, all twelve digits on a Newfoundland and Labrador card identify the patient.
            return entityManager.createQuery("FROM Demographic d WHERE d.hin = ?1", Demographic.class)
                    .setParameter(1, number).getResultList();
        }
        String grouped = number.substring(0, 4) + "_" + number.substring(4, 7) + "_" + number.substring(7);
        return entityManager.createQuery("FROM Demographic d WHERE d.hin LIKE ?1 OR d.hin LIKE ?2", Demographic.class)
                .setParameter(1, number + "%").setParameter(2, grouped + "%").getResultList();
    }

    /**
     * Matches HL7 patients with legacy HIN, name-prefix, DOB and sex rules. A 12-character
     * HIN loses its final two characters only when its first ten characters are numeric.
     * Missing HIN requires full names, a complete DOB and sex; non-F/M stored sex remains a wildcard.
     * With a HIN, a DOB of only a year or a year and month is compared by the parts it has. A DOB that
     * is not a date matches nobody, so the report waits for a person to file it.
     * @param lastName String nonnull surname
     * @param firstName String nonnull given name
     * @param sex String incoming sex code
     * @param dob String DOB as YYYY[-MM[-DD]] or YYYY[MM[DD]], blank or UNKNOWN means unspecified
     * @param hin String health number, null/blank/UNKNOWN means missing
     * @param ignoreNames boolean whether HIN matching omits name-prefix checks
     * @return List&lt;Patient&gt; candidate patients, empty when required no-HIN fields are absent
     *         or the DOB cannot be read
     * @throws NullPointerException if either name is null
     */
    // FindSecBugs IMPROPER_UNICODE: UNKNOWN is a legacy missing-value marker, not an identity or authorization comparison; changing this fold would change established lab routing semantics.
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive UNKNOWN checks preserve legacy missing-value semantics; they do not compare identities or authorize access, and every lookup value is bound")
    public List<Patient> findHl7Patients(String lastName, String firstName, String sex, String dob,
                                       String hin, boolean ignoreNames) {
        // Legacy HL7 matching rejects null names before it can broaden a name-prefix query.
        java.util.Objects.requireNonNull(lastName, "HL7 patient surname");
        java.util.Objects.requireNonNull(firstName, "HL7 patient given name");
        String health = hl7HealthNumber(hin);
        String year = "%", month = "%", day = "%";
        boolean wholeDob = false;
        if (!StringUtils.isBlank(dob) && !dob.equalsIgnoreCase("UNKNOWN")) {
            var parts = HL7_DOB.matcher(dob.trim());
            // The parts become LIKE patterns, so anything but digits could match every patient.
            if (!parts.matches()) return List.of();
            year = parts.group("year");
            if (parts.group("month") != null) month = parts.group("month");
            if (parts.group("day") != null) day = parts.group("day");
            wholeDob = parts.group("day") != null;
        }
        StringBuilder sql = new StringBuilder("SELECT demographic_no, provider_no FROM demographic WHERE ");
        List<String> params = new ArrayList<>();
        if (health == null || health.trim().isEmpty()) {
            if (!wholeDob || StringUtils.isBlank(lastName) || StringUtils.isBlank(firstName)
                    || StringUtils.isBlank(sex) || "UNKNOWN".equalsIgnoreCase(sex)) return List.of();
            sql.append("year_of_birth LIKE ?1 AND month_of_birth LIKE ?2 AND date_of_birth LIKE ?3"
                    + " AND (sex LIKE ?4 OR sex NOT IN ('F','M')) AND last_name = ?5 AND first_name = ?6");
            params.addAll(List.of(year, month, day, sex + "%", lastName, firstName));
        } else {
            sql.append("hin=?1"); params.add(health);
            if (!ignoreNames) {
                sql.append(" AND last_name LIKE ?2 AND first_name LIKE ?3");
                params.add(prefix(lastName)); params.add(prefix(firstName));
            }
            int i = params.size() + 1;
            sql.append(" AND year_of_birth LIKE ?").append(i++)
                    .append(" AND month_of_birth LIKE ?").append(i++)
                    .append(" AND date_of_birth LIKE ?").append(i++)
                    .append(" AND (sex LIKE ?").append(i).append(" OR sex NOT IN ('F','M'))");
            params.addAll(List.of(year, month, day, sex + "%"));
        }
        return patients(sql.toString(), params);
    }

    /**
     * The health number {@link #findHl7Patients} compares with {@code demographic.hin}: empty for
     * the {@code UNKNOWN} sentinel, and a 12-character number whose first ten characters are
     * digits without its last two (the version code, which is ignored). The CDS export finds a
     * chart's own part of a stored message that names several patients by the same rule
     * ({@code CdsExportNativeLaboratoryParser}).
     *
     * @param hin the health number as the message sent it, possibly null
     * @return the number compared, null or empty when there is none
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of the internal UNKNOWN sentinel; it only removes a placeholder and never grants a patient match by itself.
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of the internal UNKNOWN sentinel; it only removes a placeholder and never grants a patient match by itself")
    public static String hl7HealthNumber(String hin) {
        String health = hin;
        if ("UNKNOWN".equalsIgnoreCase(health)) health = "";
        if (health != null && health.length() == 12 && StringUtils.isNumeric(health.substring(0, 10))) {
            health = health.substring(0, 10);
        }
        return health;
    }

    /**
     * Matches legacy CML patients by HIN, DOB components, optional name prefixes and sex.
     * Unlike HL7 matching, stored non-F/M sex does not bypass the incoming sex predicate.
     * @param hin String health number
     * @param year String birth-year LIKE pattern
     * @param month String birth-month LIKE pattern
     * @param day String birth-day LIKE pattern
     * @param sex String incoming sex-code prefix
     * @param lastName String optional surname prefix source
     * @param firstName String optional given-name prefix source
     * @param ignoreNames boolean whether name predicates are omitted
     * @return List&lt;Patient&gt; matching patient projections, empty when the HIN is missing
     * @throws NullPointerException if a DOB component is null
     */
    public List<Patient> findCmlPatients(String hin, String year, String month, String day, String sex,
                                       String lastName, String firstName, boolean ignoreNames) {
        if (isMissingCmlHin(hin)) return List.of();
        StringBuilder sql = new StringBuilder("SELECT demographic_no, provider_no FROM demographic WHERE hin=?1");
        List<String> params = new ArrayList<>(); params.add(hin);
        if (!ignoreNames) {
            sql.append(" AND last_name LIKE ?2 AND first_name LIKE ?3");
            params.add(prefix(lastName)); params.add(prefix(firstName));
        }
        int i = params.size() + 1;
        sql.append(" AND year_of_birth LIKE ?").append(i++).append(" AND month_of_birth LIKE ?").append(i++)
                .append(" AND date_of_birth LIKE ?").append(i++).append(" AND sex LIKE ?").append(i);
        params.addAll(List.of(year, month, day, sex + "%"));
        return patients(sql.toString(), params);
    }

    /**
     * Missing identifiers must never select blank-HIN patients by initials alone.
     * @param hin incoming health number, possibly null
     * @return true for null, blank, or a case-insensitive UNKNOWN sentinel after trimming
     */
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "Conservatively rejects case variants of the missing-HIN sentinel; never grants a patient match")
    public static boolean isMissingCmlHin(String hin) {
        return hin == null || hin.isBlank() || "UNKNOWN".equalsIgnoreCase(hin.trim());
    }

    private List<Patient> patients(String sql, List<String> params) {
        Query query = entityManager.createNativeQuery(sql);
        for (int i = 0; i < params.size(); i++) query.setParameter(i + 1, params.get(i));
        List<?> rows = query.getResultList();
        return rows.stream().map(value -> {
            Object[] row = (Object[]) value;
            return new Patient(((Number) row[0]).intValue(), StringUtils.trimToEmpty((String) row[1]));
        }).toList();
    }

    private static String prefix(String value) {
        return value == null || value.isEmpty() ? "%" : value.substring(0, 1) + "%";
    }
}
