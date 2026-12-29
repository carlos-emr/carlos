/* Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.report.data;

import static io.github.carlos_emr.carlos.report.data.QueryByExampleSqlValidator.unquoteIdentifier;

import com.google.common.base.Ascii;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeMap;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.select.AllColumns;
import net.sf.jsqlparser.statement.select.AllTableColumns;
import net.sf.jsqlparser.statement.select.FromItem;
import net.sf.jsqlparser.statement.select.Join;
import net.sf.jsqlparser.statement.select.ParenthesedFromItem;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.SelectItem;

/** Preserve the native report column order when an import adds private preservation columns. */
final class OscarReportProjection {
    // Every reportable live copy can gain preservation columns on a clinic fork. Keep both
    // profiles in Flyway order, checked against the packaged ON and BC import manifests.
    private static final Map<String, String> NATIVE = Map.ofEntries(
            Map.entry("consultationrequestextarchive", """
                id originalId requestId name value dateCreated consultationRequestArchiveId
                """),
            Map.entry("consultationrequestsarchive", """
                Id referalDate serviceId specId appointmentDate appointmentTime reason clinicalInfo currentMeds
                allergies providerNo demographicNo status statusText sendTo requestId concurrentProblems urgency
                appointmentInstructions patientWillBook followUpDate site_name signature_img letterheadName
                letterheadAddress letterheadPhone letterheadFax lastUpdateDate fdid source
                """),
            Map.entry("cvcimmunization", """
                id versionId snomedConceptId displayName picklistName generic prevalence parentConceptId ispa
                """),
            Map.entry("cvcmapping", "id oscarName cvcSnomedId preferCVC"),
            Map.entry("cvcmedication", """
                id versionId din dinDisplayName snomedCode snomedDisplay status isBrand manufacturerId
                manufacturerDisplay
                """),
            Map.entry("cvcmedicationgtin", "id cvcMedicationId gtin"),
            Map.entry("cvcmedicationlotnumber", "id cvcMedicationId lotNumber expiryDate"),
            Map.entry("dhirsubmissionlog", """
                id demographicNo preventionId submitterProviderNo status dateCreated transactionId bundleId
                response clientRequestId clientResponseId
                """),
            Map.entry("documentextrareviewer", "id documentNo reviewerProviderNo reviewDateTime"),
            Map.entry("eformdocs", "id fdid document_no doctype deleted attach_date provider_no lab_type"),
            Map.entry("erefer_attachment", """
                id demographic_no created archived
                """),
            Map.entry("erefer_attachment_data", "erefer_attachment_id lab_id lab_type"),
            Map.entry("formbcar2020", "id demographic_no provider_no formCreated formEdited"),
            Map.entry("formbcar2020data", "form_id provider_no page_no field val field_edited"),
            Map.entry("formbcar2020text", "form_id provider_no page_no field val field_edited"),
            Map.entry("formrourke2017", """
                ID demographic_no c_male c_female provider_no formCreated formEdited c_lastVisited
                c_birthRemarks c_riskFactors c_famHistory c_pName c_birthDate c_length c_headCirc
                c_birthWeight c_dischargeWeight c_fsa start_of_gestation c_APGAR1min c_APGAR5min p1_date1w
                p1_date2w p1_date1m p1_ht1w p1_wt1w p1_hc1w p1_ht2w p1_wt2w p1_hc2w p1_ht1m p1_wt1m p1_hc1m
                p1_pConcern1w p1_pConcern2w p1_pConcern1m p1_development1w p1_development2w p1_development1m
                p1_problems1w p1_problems2w p1_problems1m p1_signature2w p2_date2m p2_date4m p2_date6m p2_ht2m
                p2_wt2m p2_hc2m p2_ht4m p2_wt4m p2_hc4m p2_ht6m p2_wt6m p2_hc6m p2_pConcern2m p2_pConcern4m
                p2_pConcern6m p2_nutrition2m p2_nutrition4m p2_development2m p2_development4m p2_development6m
                p2_problems2m p2_problems4m p2_problems6m p2_signature2m p2_signature4m p3_date9m p3_date12m
                p3_date15m p3_ht9m p3_wt9m p3_hc9m p3_ht12m p3_wt12m p3_hc12m p3_ht15m p3_wt15m p3_hc15m
                p3_pConcern9m p3_pConcern12m p3_pConcern15m p3_nutrition12m p3_nutrition15m p3_development9m
                p3_development12m p3_development15m p3_problems9m p3_problems12m p3_problems15m p3_signature9m
                p3_signature12m p3_signature15m p4_date18m p4_date24m p4_date48m p4_ht18m p4_wt18m p4_hc18m
                p4_ht24m p4_wt24m p4_hc24m p4_ht48m p4_bmi24m p4_bmi48m p4_wt48m p4_pConcern18m p4_pConcern24m
                p4_pConcern48m p4_problems18m p4_problems24m p4_problems48m p4_signature18m p4_signature24m
                p4_signature48m p1_signature1w p1_signature1m p2_signature6m p1_pNutrition1w p1_pNutrition2w
                p1_pNutrition1m p1_education1w p1_education2w p1_education1m p1_pPhysical1w p1_pPhysical2w
                p1_pPhysical1m p1_immunization1w p1_immunization2w p1_immunization1m p2_nutrition6m
                p2_education2m p2_education4m p2_education6m p2_physical2m p2_physical4m p2_physical6m
                p2_immunization6m p3_nutrition9m p3_education9m p3_education12m p3_education15m p3_physical9m
                p3_physical12m p3_physical15m p4_nutrition18m p4_nutrition24m p4_nutrition48m p4_education18m
                p4_education24m p4_education48m p4_development18m p4_development24m p4_development48m
                p4_development36m p4_development60m p4_physical18m p4_physical24m p4_physical48m
                p4_nippisingattained
                """),
            Map.entry("iso36612", "id code province country"),
            Map.entry("preventionreport", """
                id providerNo reportName json updateDate createDate active archived uuid
                """),
            Map.entry("rbt_groups", "id tid group_name"));

    // Keep lookups on the audited reporting account. Invisible fields do not
    // participate in a MariaDB wildcard, even when they have named grants.
    private static final String REPORT_COLUMNS = """
            SELECT COLUMN_NAME FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?
               AND (@@lower_case_table_names <> 0 OR BINARY TABLE_NAME = BINARY ?)
               AND EXTRA NOT LIKE '%INVISIBLE%'
               AND FIND_IN_SET('select', PRIVILEGES) > 0
             ORDER BY ORDINAL_POSITION
            """;

    private final Connection connection;
    private final Set<Table> cteReferences;
    private final Map<String, String[]> resolved = new HashMap<>();

    OscarReportProjection(Connection connection, Set<Table> cteReferences) {
        this.connection = connection;
        this.cteReferences = cteReferences;
    }

    private boolean needsProjection(Table table) {
        return NATIVE.containsKey(key(table)) && !cteReferences.contains(table);
    }

    /** Replace only parsed select-list stars, preserving literals, parameters and every other byte. */
    String expand(String sql, Set<PlainSelect> blocks) throws SQLException {
        var replacements = new TreeMap<Integer, String>(Comparator.reverseOrder());
        // The validator already bounded the submitted SQL. Give generated column lists
        // their own allowance so a supported wildcard still works at the input limit.
        int remainingGrowth = QueryByExampleSqlValidator.MAX_SQL_CHARACTERS;
        for (var block : blocks) {
            var sources = new Sources();
            sources.collect(block.getFromItem(), block.getJoins());
            if (sources.archived.isEmpty()) continue;
            for (var item : block.getSelectItems()) {
                if (!(item.getExpression() instanceof AllColumns star)) continue;
                String projection = columns(sources, star, item, sql);
                if (projection != null) {
                    remainingGrowth -= projection.length() - 1; // replacing the single '*'
                    if (remainingGrowth < 0) {
                        throw new QueryByExampleValidationException(
                                "Wildcard expansion exceeds the length limit. Select fewer columns or use fewer wildcards.");
                    }
                    replacements.put(starPosition(sql, item), projection);
                }
            }
        }
        var result = new StringBuilder(sql);
        replacements.forEach((index, columns) -> result.replace(index, index + 1, columns));
        return result.toString();
    }

    /** Parentheses group joins within a SELECT. A subquery has its own independently validated block. */
    private final class Sources {
        private final List<FromItem> items = new ArrayList<>();
        private final List<Table> archived = new ArrayList<>();
        private boolean coalesces;
        private boolean aliasedGroup;

        private void collect(FromItem first, List<Join> joins) {
            add(first);
            if (joins == null) return;
            for (var join : joins) {
                if (join.isNatural() || !join.getUsingColumns().isEmpty()) coalesces = true;
                add(join.getRightItem());
            }
        }

        private void add(FromItem source) {
            if (source == null) return;
            if (source instanceof ParenthesedFromItem group) {
                if (group.getAlias() != null) aliasedGroup = true;
                collect(group.getFromItem(), group.getJoins());
            } else {
                items.add(source);
                if (source instanceof Table table && needsProjection(table)) archived.add(table);
            }
        }
    }

    private static String key(Table table) {
        return Ascii.toLowerCase(unquoteIdentifier(table.getName()));
    }

    private static String reference(FromItem source) {
        if (source.getAlias() != null) return unquoteIdentifier(source.getAlias().getName());
        return source instanceof Table table ? unquoteIdentifier(table.getName()) : "";
    }

    /** Include ordinary and derived tables when deciding which source owns a qualified star. */
    private static FromItem resolveSource(Sources sources, String name) {
        var matches = sources.items.stream().filter(source -> Ascii.equalsIgnoreCase(reference(source), name)).toList();
        if (matches.size() == 1) return matches.getFirst();
        return matches.stream().filter(source -> reference(source).equals(name)).findFirst().orElse(null);
    }

    private String columns(Sources sources, AllColumns star, SelectItem<?> item, String sql)
            throws SQLException {
        if (sources.aliasedGroup) {
            throw new QueryByExampleValidationException("Name the report columns for an aliased table group");
        }
        if (star instanceof AllTableColumns qualified) {
            var source = resolveSource(sources, unquoteIdentifier(qualified.getTable().getName()));
            for (var table : sources.archived) {
                if (table == source) {
                    // The original qualifier remains immediately before the first replacement.
                    int start = item.getASTNode().jjtGetFirstToken().absoluteBegin - 1;
                    String qualifier = sql.substring(start, starPosition(sql, item));
                    return String.join(", " + qualifier, names(table));
                }
            }
            return null;
        }
        var first = sources.archived.getFirst();
        String names = String.join(", ", names(first));
        if (sources.items.size() == 1) return names;
        return joinedColumns(sources,
                "Qualify the wildcard or name the columns for " + first.getName() + " (" + names + ")");
    }

    private String joinedColumns(Sources sources, String guidance) throws SQLException {
        // ON joins concatenate the physical tables in source order. USING and NATURAL
        // instead coalesce common columns, so expanding each source would change the result.
        if (sources.coalesces) {
            throw new QueryByExampleValidationException(guidance);
        }
        var projection = new StringJoiner(", ");
        var references = new HashSet<String>();
        for (var source : sources.items) {
            if (!(source instanceof Table table)) throw new QueryByExampleValidationException(guidance);
            String name = table.getAlias() == null ? table.getUnquotedName() : table.getAlias().getUnquotedName();
            if (!references.add(name)) throw new QueryByExampleValidationException(guidance);
            String qualifier = "`" + name.replace("`", "``") + "`.";
            String fields = needsProjection(table) ? String.join(", " + qualifier, names(table)) : "*";
            projection.add(qualifier + fields);
        }
        return projection.toString();
    }

    private String[] names(Table table) throws SQLException {
        String physical = table.getUnquotedName();
        String[] cached = resolved.get(physical);
        if (cached != null) return cached;
        String[] stock = NATIVE.get(key(table)).strip().split("\\s+");
        String[] fields = connection == null ? stock : liveColumns(physical, stock);
        resolved.put(physical, fields);
        return fields;
    }

    private String[] liveColumns(String table, String[] stock) throws SQLException {
        var fields = new ArrayList<String>();
        var missing = new HashSet<String>();
        for (String name : stock) missing.add(Ascii.toLowerCase(name));
        try (var statement = connection.prepareStatement(REPORT_COLUMNS)) {
            statement.setQueryTimeout(RptByExampleData.QUERY_TIMEOUT_SECONDS);
            statement.setString(1, table);
            statement.setString(2, table);
            try (var columns = statement.executeQuery()) {
                while (columns.next()) {
                    String name = columns.getString(1);
                    String lower = Ascii.toLowerCase(name);
                    if (lower.startsWith(ReportingGrantList.ARCHIVE_COLUMNS)) continue;
                    missing.remove(lower);
                    fields.add("`" + name.replace("`", "``") + "`");
                }
            }
        }
        if (!missing.isEmpty()) {
            throw new QueryByExampleValidationException(
                    "Incomplete reporting columns for " + table + ". Check the schema and reporting grants.");
        }
        return fields.toArray(String[]::new);
    }

    private static int starPosition(String sql, SelectItem<?> item) throws QueryByExampleValidationException {
        int index = item.getASTNode().jjtGetLastToken().absoluteBegin - 1;
        if (sql.charAt(index) != '*') {
            throw new QueryByExampleValidationException("Name the report columns explicitly for this projection");
        }
        return index;
    }
}
