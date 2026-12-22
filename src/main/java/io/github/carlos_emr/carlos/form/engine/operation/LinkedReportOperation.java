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

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.LabRequestReportLinkDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.LabRequestReportLink;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.lab.ca.all.util.ObservationTime;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Laboratory reports of the patient, newest first, and which of them are linked to the open record. */
@Component
class LinkedReportOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.READ, "document.linked@1").needs("_lab", "r")
            .fixed(ValueType.TEXT, "kind").option(ValueType.BOOLEAN, "linkedOnly").option(ValueType.DECIMAL, "limit")
            .gives(ValueType.TEXT, "id", "name", "status").gives(ValueType.DATE, "date").gives(ValueType.BOOLEAN, "linked").rows();
    /** How CARLOS names the store of electronic reports in a link. */
    static final String REPORTS = "hl7TextMessage";

    private final Hl7TextInfoDao reports;
    private final LabRequestReportLinkDao links;
    private final RecordDirectory records;

    LinkedReportOperation(SecurityInfoManager security, Hl7TextInfoDao reports, LabRequestReportLinkDao links, RecordDirectory records) {
        super(CONTRACT, security);
        this.reports = reports;
        this.links = links;
        this.records = records;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        input.word("kind", null, "labReport");
        int limit = input.whole("limit", 1, 200, 50);
        var record = context.record();
        var linked = record == null ? Set.<Integer>of()
                : links.findByRequestTableAndRequestId(table(records, record), record.id()).stream()
                        .filter(link -> REPORTS.equals(link.getReportTable())).map(LabRequestReportLink::getReportId).collect(Collectors.toSet());
        if (input.flag("linkedOnly", false) && linked.isEmpty()) return List.of();
        return reports.findByDemographicId(context.demographicNo()).stream().map(found -> (Hl7TextInfo) found[0])
                .filter(report -> !input.flag("linkedOnly", false) || linked.contains(report.getLabNumber()))
                .sorted(Comparator.comparing(Hl7TextInfo::getLabNumber, Comparator.reverseOrder())).limit(limit)
                .map(report -> new Row().text("id", Integer.toString(report.getLabNumber())).text("name", report.getDiscipline())
                        .text("status", report.getReportStatus()).date("date", ObservationTime.parse(report.getObrDate()))
                        .put("linked", linked.contains(report.getLabNumber())).map()).toList();
    }

    /** The name under which the rest of CARLOS knows a record: the relation of an earlier form, else the form itself. */
    static String table(RecordDirectory records, RecordRef record) {
        return records.source(record.source()).map(source -> source.relations().get("record").table()).orElse(record.source());
    }
}
