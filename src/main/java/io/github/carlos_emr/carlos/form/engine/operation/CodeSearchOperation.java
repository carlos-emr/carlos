/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.WcbNoiCodeDao;
import io.github.carlos_emr.carlos.billing.CA.dao.WcbBpCodeDao;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.model.DiagnosticCode;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * Finds a code of one of the code systems that CARLOS has loaded, by code or by words. With {@code exact} only the code
 * itself counts, which tells the description of a stored code.
 */
@Component
class CodeSearchOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.LOOKUP, "code.search@1").needsOpenForm("r")
            .fixed(ValueType.TEXT, "system").optional(ValueType.TEXT, "query").option(ValueType.BOOLEAN, "exact").option(ValueType.DECIMAL, "limit")
            .givesNumber(ValueType.TEXT, "code").gives(ValueType.TEXT, "description", "group", "note").gives(ValueType.BOOLEAN, "inactive", "more").rows();
    private static final int SHORTEST_QUERY = 2;

    /** Where to search. The text never holds a wildcard. */
    private record Source(Search words, Search code) { }

    private interface Search {
        Stream<Row> find(String text, OperationContext context);
    }

    private final Map<String, Source> sources;
    private final BillingBCDao sides;

    CodeSearchOperation(SecurityInfoManager security, Icd9Dao icd9, DiagnosticCodeDao diagnoses, BillingServiceDao fees,
                        WcbBpCodeDao bodyParts, WcbNoiCodeDao injuries, BillingBCDao sides) {
        super(CONTRACT, security);
        this.sides = sides;
        // The patterns of these three queries come from the caller.
        Search parts = (pattern, _) -> bodyParts.findByCodeOrAnyLevel(pattern).stream()
                .map(one -> row(one.getCode(), one.getLevel3()).text("group", group(one.getLevel1(), one.getLevel2())).text("note", one.getUsagenote()));
        Search kinds = (pattern, _) -> injuries.findByCodeOrLevel(pattern).stream()
                .map(one -> row(one.getCode(), one.getLevel3()).text("group", group(one.getLevel1(), one.getLevel2())).text("note", text(one.getUsagenote())));
        Search fee = (pattern, context) -> fees.search(pattern, region(), Row.stored(context.today())).stream().map(one -> row(one.getServiceCode(), one.getDescription()));
        sources = Map.of(
                "icd9", new Source((text, _) -> icd9.searchCode(text).stream().map(one -> row(one.getIcd9(), one.getDescription())),
                        (text, _) -> icd9.getIcd9Code(text).stream().map(one -> row(one.getIcd9(), one.getDescription()))),
                // The query also finds inactive codes by their words. They are not offered, but a stored one keeps its description.
                "diagnosis", new Source((text, _) -> diagnoses.search(text).stream().filter(one -> region().equalsIgnoreCase(one.getRegion()) && isActive(one))
                        .map(CodeSearchOperation::row), (text, _) -> diagnoses.findByDiagnosticCodeAndRegion(text, region()).stream().map(CodeSearchOperation::row)),
                "fee", new Source((text, context) -> Stream.concat(fee.find(text + "%", context), fee.find("%" + text + "%", context)), fee),
                "bodyPart", new Source(anywhere(parts), parts), "natureOfInjury", new Source(anywhere(kinds), kinds));
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        int limit = input.whole("limit", 1, 500, 100);
        var system = input.needed("system");
        var query = Objects.requireNonNullElse(input.text("query"), "");
        if ("injurySide".equals(system)) {
            return sides.findInjuryLocations().stream().map(side -> row(String.valueOf(side[0]), String.valueOf(side[1])).map())
                    .filter(side -> query.isEmpty() || query.equalsIgnoreCase((String) side.get("code"))).toList();
        }
        var source = sources.get(system);
        if (source == null) throw new IllegalArgumentException("Unknown code system");
        boolean exact = input.flag("exact", false);
        var text = query.replaceAll("[%_\\\\]", " ").strip();
        if (text.length() < (exact ? 1 : SHORTEST_QUERY)) return List.of();
        var rows = (exact ? source.code() : source.words()).find(text, context).map(Row::map)
                .filter(row -> row.containsKey("code") && (!exact || isCode(text, row))).distinct()
                // An exact code first, then the order of the code system.
                .sorted(Comparator.comparing(row -> !isCode(text, row))).toList();
        return rows.size() <= limit ? rows : rows.subList(0, limit).stream().map(CodeSearchOperation::cut).toList();
    }

    private static Search anywhere(Search search) {
        return (text, context) -> search.find("%" + text + "%", context);
    }

    private static String region() {
        return Objects.requireNonNullElse(ChartFacts.province(CarlosProperties.getInstance()), "");
    }

    private static boolean isCode(String text, Map<String, Object> row) {
        return text.equalsIgnoreCase((String) row.get("code"));
    }

    private static Map<String, Object> cut(Map<String, Object> row) {
        var copy = new LinkedHashMap<>(row);
        copy.put("more", true);
        return copy;
    }

    private static boolean isActive(DiagnosticCode code) {
        return "A".equalsIgnoreCase(Row.blankToNull(code.getStatus()));
    }

    private static Row row(DiagnosticCode code) {
        return row(code.getDiagnosticCode(), code.getDescription()).put("inactive", isActive(code) ? null : true);
    }

    private static Row row(String code, String description) {
        return new Row().text("code", code).text("description", description);
    }

    private static String group(String... levels) {
        return String.join(" / ", Stream.of(levels).map(Row::blankToNull).filter(Objects::nonNull).toList());
    }

    private static String text(byte[] note) {
        return note == null ? null : new String(note, StandardCharsets.UTF_8);
    }
}
