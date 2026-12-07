/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.text.StringEscapeUtils;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.SpreadsheetCsv;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Computes the date of the third next available appointment across selected providers starting
 * from {@code date_from}, terminating deterministically, HTML-encoding outputs, and neutralizing
 * CSV spreadsheet formulas (source #6628).
 *
 * @since 2005-01-01
 */
public class ThirdApptTimeReporter implements Reporter {

    private static final int MINUTES_PER_DAY = 24 * 60;
    private static final int THIRD_APPOINTMENT_TARGET = 3;

    /**
     * Creates a new instance of ThirdApptTimeReporter
     */
    public ThirdApptTimeReporter() {
    }

    @Override
    public boolean generateReport(HttpServletRequest request) {
        String templateId = request.getParameter("templateId");
        ReportObject curReport = (new ReportManager()).getReportTemplateNoParam(templateId);
        String dateFrom = request.getParameter("date_from");

        String tmp = request.getParameter("scheduleSymbols:list");
        String[] schedSymbols = null;
        if (tmp != null && !tmp.isBlank()) {
            schedSymbols = tmp.split(",");
        }

        tmp = request.getParameter("provider_no:list");
        String[] providers = null;
        if (tmp != null && !tmp.isBlank()) {
            providers = tmp.split(",");
        }

        Date startDate = ConversionUtils.fromDateString(dateFrom);
        if (dateFrom == null || startDate == null || providers == null || schedSymbols == null) {
            request.setAttribute("errormsg", "date_from and providers must be set and at least one schedule symbol must be set");
            request.setAttribute("templateid", templateId);
            return false;
        }

        int apptLength;
        try {
            String rawLength = request.getParameter("apptLength");
            if (rawLength == null || rawLength.isBlank()) {
                throw new NumberFormatException("Missing apptLength");
            }
            apptLength = Integer.parseInt(rawLength.trim());
        } catch (NumberFormatException _) {
            request.setAttribute("errormsg", "apptLength must be a positive integer");
            request.setAttribute("templateid", templateId);
            return false;
        }
        if (apptLength <= 0) {
            request.setAttribute("errormsg", "apptLength must be a positive integer");
            request.setAttribute("templateid", templateId);
            return false;
        }

        int numDays = -1;
        Date thirdDate = null;

        try {
            ScheduleTemplateDao dao = SpringUtils.getBean(ScheduleTemplateDao.class);
            OscarAppointmentDao apptDao = SpringUtils.getBean(OscarAppointmentDao.class);
            List<Object[]> res = dao.findSchedules(startDate, Arrays.asList(providers));

            int numAppts = 0;
            for (int i = 0; i < res.size() && numAppts < THIRD_APPOINTMENT_TARGET; i++) {
                ScheduleTemplate st = (ScheduleTemplate) res.get(i)[0];
                ScheduleDate sd = (ScheduleDate) res.get(i)[1];
                if (st == null || sd == null || sd.getDate() == null) {
                    continue;
                }

                String timecodes = st.getTimecode();
                if (timecodes == null || timecodes.isEmpty()) {
                    continue;
                }
                int duration = MINUTES_PER_DAY / timecodes.length();
                if (duration <= 0) {
                    continue;
                }

                String scheduleProviderNo = sd.getProviderNo() != null
                        ? sd.getProviderNo()
                        : (st.getId() != null ? st.getId().getProviderNo() : null);
                List<Appointment> appts = scheduleProviderNo == null
                        ? Collections.emptyList()
                        : apptDao.findByProviderAndDayandNotStatus(scheduleProviderNo, sd.getDate(), "C");
                List<Appointment> sortedAppts = new java.util.ArrayList<>(appts == null ? List.of() : appts);
                sortedAppts.sort(Comparator.comparing(Appointment::getStartTime,
                        Comparator.nullsLast(Comparator.naturalOrder())));

                int latestApptMin = -1;
                int unbooked = 0;
                int apptIndex = 0;

                for (int codePos = 0, iTotalMin = 0;
                        codePos < timecodes.length() && iTotalMin < MINUTES_PER_DAY;
                        codePos++, iTotalMin += duration) {
                    String code = timecodes.substring(codePos, codePos + 1);

                    while (apptIndex < sortedAppts.size()) {
                        Appointment appt = sortedAppts.get(apptIndex);
                        int startMin = parseMinutesOfDay(appt.getStartTime());
                        if (startMin < 0 || startMin < iTotalMin) {
                            int endMin = parseMinutesOfDay(appt.getEndTime());
                            if (endMin > latestApptMin) {
                                latestApptMin = endMin;
                            }
                            apptIndex++;
                        } else if (startMin == iTotalMin) {
                            int endMin = parseMinutesOfDay(appt.getEndTime());
                            if (endMin > latestApptMin) {
                                latestApptMin = endMin;
                            }
                            apptIndex++;
                        } else {
                            break;
                        }
                    }

                    boolean codeMatch = false;
                    for (String schedSymbol : schedSymbols) {
                        if (code.equals(schedSymbol)) {
                            codeMatch = true;
                            if (iTotalMin > latestApptMin) {
                                unbooked += duration;
                                if (unbooked >= apptLength) {
                                    unbooked = 0;
                                    ++numAppts;
                                    if (numAppts == THIRD_APPOINTMENT_TARGET) {
                                        thirdDate = sd.getDate();
                                        break;
                                    }
                                }
                            } else {
                                unbooked = 0;
                            }
                            break;
                        }
                    }

                    if (numAppts >= THIRD_APPOINTMENT_TARGET) {
                        break;
                    }
                    if (!codeMatch) {
                        unbooked = 0;
                    }
                }
            }

            if (numAppts >= THIRD_APPOINTMENT_TARGET && thirdDate != null) {
                long msInDay = 1000L * 60 * 60 * 24;
                numDays = (int) (Math.abs(thirdDate.getTime() - startDate.getTime()) / msInDay);
            }
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
        }

        String thirdDateStr = thirdDate == null ? "" : ConversionUtils.toDateString(thirdDate);
        String rsHtml = makeHTML(numDays, dateFrom, thirdDateStr);
        String csv = makeCSV(numDays, dateFrom, thirdDateStr);
        request.setAttribute("reportobject", curReport);
        request.setAttribute("resultsethtml", rsHtml);
        request.setAttribute("csv", csv);
        request.setAttribute("sql", " -- MIGRATED TO JPA -- ");
        return true;
    }

    private static int parseMinutesOfDay(Date time) {
        if (time == null) {
            return -1;
        }
        String formatted = ConversionUtils.toTimeString(time);
        if (formatted == null || formatted.length() < 5) {
            return -1;
        }
        try {
            int hours = Integer.parseInt(formatted.substring(0, 2));
            int mins = Integer.parseInt(formatted.substring(3, 5));
            return hours * 60 + mins;
        } catch (NumberFormatException _) {
            return -1;
        }
    }

    private String makeHTML(int numDays, String requestDate, String thirdDate) {
        StringBuilder html = new StringBuilder("<table class=\"reportTable\">\n");
        if (numDays == -1) {
            html.append("<tr class=\"reportRow1\"><td>There are no 3rd appointments available</td>\n</tr>\n</table>\n");
        } else {
            html.append("<th class=\"reportHeader\">Request Date</th><th class=\"reportHeader\">3rd Appointment Date</th><th class=\"reportHeader\">Days Waiting</th>")
                    .append("<tr class=\"reportRow1\"><td>").append(SafeEncode.forHtmlContent(requestDate))
                    .append("</td>\n<td>").append(SafeEncode.forHtmlContent(thirdDate))
                    .append("</td>\n<td>").append(numDays)
                    .append("</td>\n</tr>\n</table>\n");
        }
        return html.toString();
    }

    private String makeCSV(int numDays, String requestDate, String thirdDate) {
        if (numDays == -1) {
            return "";
        }
        return "Request Date," + escapeCsvCell(requestDate)
                + ",3rd Appointment Date," + escapeCsvCell(thirdDate)
                + ",Days Waiting," + numDays;
    }

    private static String escapeCsvCell(String value) {
        String safe = SpreadsheetCsv.sanitizeCell(value);
        if (safe.startsWith("\t")) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return StringEscapeUtils.escapeCsv(safe);
    }
}
