/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.report.reportByTemplate;

import java.util.Date;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.text.StringEscapeUtils;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.SpreadsheetCsv;

/**
 * Generates the INR lab measurement report with OWASP HTML encoding and spreadsheet-safe
 * CSV formula neutralization (source #6628).
 *
 * @since 2005-01-01
 */
public class INRReporter implements Reporter {

    private final ReportManager reportManager;
    private final DxresearchDAO dxresearchDao;

    /**
     * Creates a new instance of INRReporter.
     *
     * @param reportManager ReportManager used to load template metadata
     * @param dxresearchDao DxresearchDAO used to query INR report rows
     */
    public INRReporter(ReportManager reportManager, DxresearchDAO dxresearchDao) {
        this.reportManager = reportManager;
        this.dxresearchDao = dxresearchDao;
    }

    @Override
    public boolean generateReport(HttpServletRequest request) {
        String templateId = request.getParameter("templateId");
        ReportObject curReport = reportManager.getReportTemplateNoParam(templateId);
        String fromDate = request.getParameter("from_date");
        String toDate = request.getParameter("to_date");
        StringBuilder csvBody = new StringBuilder();
        StringBuilder csvHeader = new StringBuilder();
        StringBuilder csv = new StringBuilder();
        StringBuilder rsHtml = new StringBuilder();
        StringBuilder header = new StringBuilder();
        StringBuilder body = new StringBuilder();
        int numHeaders = 1;
        int curHeader = 0;

        Date start = ConversionUtils.fromDateString(fromDate);
        Date end = ConversionUtils.fromDateString(toDate);
        if (fromDate == null || toDate == null || start == null || end == null) {
            rsHtml.append("from_date and to_date must be set in template");
            request.setAttribute("errormsg", rsHtml.toString());
            request.setAttribute("templateid", templateId);
            return false;
        }

        String cssRow1 = "reportRow1";
        String cssRow2 = "reportRow2";
        String cssCurrent = "";
        boolean firstRow = true;
        try {
            long demographicNo = -1;
            rsHtml.append("<table class=\"reportTable\">\n");
            header.append("<th class=\"reportHeader\">Last Name</th><th class=\"reportHeader\">First Name</th><th class=\"reportHeader\">DOB</th><th class=\"reportHeader\">MRP</th><th class=\"reportHeader\">INR</th><th class=\"reportHeader\">Observation Date</th><th class=\"reportHeader\">DX Code</th>");
            csvHeader.append("Last Name,First Name,DOB,MRP,INR,Observation Date,Dx Code");
            for (Object[] o : dxresearchDao.getDataForInrReport(start, end)) {
                Demographic d = (Demographic) o[0];
                Measurement m = (Measurement) o[1];
                Dxresearch dx = (Dxresearch) o[2];

                String inrValue = m.getDataField();
                String observedDate = ConversionUtils.toDateString(m.getDateObserved());
                String dxCode = dx.getDxresearchCode();

                if (demographicNo == d.getDemographicNo().longValue()) {
                    ++curHeader;
                    if (curHeader > numHeaders) {
                        numHeaders = curHeader;
                        header.append("<th class=\"reportHeader\">INR</th><th class=\"reportHeader\">Observation Date</th><th class=\"reportHeader\">Dx Code</th>");
                        csvHeader.append(",INR,Observation Date,Dx Code");
                    }
                    body.append("<td>").append(SafeEncode.forHtmlContent(inrValue))
                            .append("</td><td>").append(SafeEncode.forHtmlContent(observedDate))
                            .append("</td><td>").append(SafeEncode.forHtmlContent(dxCode))
                            .append("</td>");
                    csvBody.append(',').append(escapeCsvCell(inrValue))
                            .append(',').append(escapeCsvCell(observedDate))
                            .append(',').append(escapeCsvCell(dxCode));
                } else {
                    if (firstRow) {
                        firstRow = false;
                    } else {
                        while (curHeader++ < numHeaders) {
                            body.append("<td>&nbsp;</td><td>&nbsp;</td><td>&nbsp;</td>");
                            csvBody.append(",,,");
                        }
                        body.append("</tr>");
                        csvBody.append("\n");
                    }

                    curHeader = 1;
                    demographicNo = d.getDemographicNo().longValue();
                    cssCurrent = cssCurrent.equals(cssRow2) ? cssRow1 : cssRow2;
                    String lastName = d.getLastName();
                    String firstName = d.getFirstName();
                    String dob = d.getBirthDayAsString();
                    String providerNo = d.getProviderNo();

                    body.append("<tr class=\"").append(cssCurrent).append("\">");
                    body.append("<td>").append(SafeEncode.forHtmlContent(lastName))
                            .append("</td><td>").append(SafeEncode.forHtmlContent(firstName))
                            .append("</td><td>").append(SafeEncode.forHtmlContent(dob))
                            .append("</td><td>").append(SafeEncode.forHtmlContent(providerNo))
                            .append("</td><td>").append(SafeEncode.forHtmlContent(inrValue))
                            .append("</td><td>").append(SafeEncode.forHtmlContent(observedDate))
                            .append("</td><td>").append(SafeEncode.forHtmlContent(dxCode))
                            .append("</td>");
                    csvBody.append(escapeCsvCell(lastName)).append(',')
                            .append(escapeCsvCell(firstName)).append(',')
                            .append(escapeCsvCell(dob)).append(',')
                            .append(escapeCsvCell(providerNo)).append(',')
                            .append(escapeCsvCell(inrValue)).append(',')
                            .append(escapeCsvCell(observedDate)).append(',')
                            .append(escapeCsvCell(dxCode));
                }
            }
            if (firstRow) {
                rsHtml.append("</table><center><font color=\"red\">No Results</font></center>");
            } else {
                while (curHeader++ < numHeaders) {
                    MiscUtils.getLogger().debug("Adding " + curHeader + " header");
                    body.append("<td>&nbsp;</td><td>&nbsp;</td><td>&nbsp;</td>");
                    csvBody.append(",,,");
                }
                rsHtml.append(header);
                rsHtml.append(body);
                rsHtml.append("</tr></table>");

                csvHeader.append("\n");
                csvBody.append("\n");
                csv.append(csvHeader);
                csv.append(csvBody);
            }
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
        }

        request.setAttribute("csv", csv.toString());
        request.setAttribute("sql", " -- MIGRATED TO JPA -- ");
        request.setAttribute("reportobject", curReport);
        request.setAttribute("resultsethtml", rsHtml.toString());

        return true;
    }

    private static String escapeCsvCell(String value) {
        String safe = SpreadsheetCsv.sanitizeCell(value);
        if (safe.startsWith("\t")) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return StringEscapeUtils.escapeCsv(safe);
    }
}
