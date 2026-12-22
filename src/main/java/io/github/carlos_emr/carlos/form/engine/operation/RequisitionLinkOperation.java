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

import io.github.carlos_emr.carlos.commn.dao.LabRequestReportLinkDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.lab.LabRequestReportLink;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

/** Links the saved request to the laboratory report that answers it. A report answers one request. */
@Component
class RequisitionLinkOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.WRITE, "requisition.link@1").needs("_lab", "w")
            .required(ValueType.TEXT, "report").required(ValueType.DATE, "requested").gives(ValueType.TEXT, "id").changes("document.linked@1").single();

    private final PatientLabRoutingDao routing;
    private final LabRequestReportLinkDao links;
    private final RecordDirectory records;

    RequisitionLinkOperation(SecurityInfoManager security, PatientLabRoutingDao routing, LabRequestReportLinkDao links, RecordDirectory records) {
        super(CONTRACT, security);
        this.routing = routing;
        this.links = links;
        this.records = records;
    }

    @Override
    public boolean needsRecord() {
        return true;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        var record = Objects.requireNonNull(context.record(), "saved record");
        var text = input.needed("report");
        int report = text.matches("[1-9]\\d{0,8}") ? Integer.parseInt(text) : 0;
        if (!routing.findLabNosForDemographic(context.demographicNo(), PatientLabRoutingDao.HL7, List.of(report)).contains(report)) {
            throw new OperationFailure("This laboratory report is not in the chart of the patient.");
        }
        var table = LinkedReportOperation.table(records, record);
        for (var link : links.findByReportTableAndReportId(LinkedReportOperation.REPORTS, report)) {
            // An unlinked report can still have a row, without a request.
            if (link.getRequestId() == null || link.getRequestId() == 0) continue;
            if (table.equals(link.getRequestTable()) && link.getRequestId() == record.id()) return List.of(new Row().text("id", text).map());
            throw new OperationFailure("This laboratory report is already linked to another request.");
        }
        var requested = input.neededDate("requested").toString();
        var known = LabRequestReportLink.getIdByReport(LinkedReportOperation.REPORTS, (long) report);
        if (known == null) LabRequestReportLink.save(table, (long) record.id(), requested, LinkedReportOperation.REPORTS, (long) report);
        else LabRequestReportLink.update(known, table, (long) record.id(), requested);
        audit(context, "link", "labRequestReportLink", report);
        return List.of(new Row().text("id", text).map());
    }
}
