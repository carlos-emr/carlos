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

import java.util.Arrays;
import java.util.Calendar;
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

/**
 * Computes the date of the third next available appointment across selected providers starting
 * from {@code date_from}, terminating deterministically, HTML-encoding outputs, and neutralizing
 * CSV spreadsheet formulas (source #6628).
 *
 * @since 2005-01-01
 */
public class ThirdApptTimeReporter implements Reporter {

    private static final int MINUTES_PER_DAY = 24 * 60;
    private static final int SECONDS_PER_MINUTE = 60;
    private static final int THIRD_APPOINTMENT_TARGET = 3;

    private final ReportManager reportManager;
    private final ScheduleTemplateDao scheduleTemplateDao;
    private final OscarAppointmentDao appointmentDao;

    /**
     * Creates a new instance of ThirdApptTimeReporter.
     *
     * @param reportManager ReportManager used to load template metadata
     * @param scheduleTemplateDao ScheduleTemplateDao used to load provider schedules
     * @param appointmentDao OscarAppointmentDao used to load booked appointments
     */
    public ThirdApptTimeReporter(ReportManager reportManager,
                                 ScheduleTemplateDao scheduleTemplateDao,
                                 OscarAppointmentDao appointmentDao) {
        this.reportManager = reportManager;
        this.scheduleTemplateDao = scheduleTemplateDao;
        this.appointmentDao = appointmentDao;
    }

    @Override
    public boolean generateReport(HttpServletRequest request) {
        String templateId = request.getParameter("templateId");
        ReportObject curReport = reportManager.getReportTemplateNoParam(templateId);
        String dateFrom = request.getParameter("date_from");

        String[] schedSymbols = typedList(request.getParameter("scheduleSymbols:list"));
        String[] providers = typedList(request.getParameter("provider_no:list"));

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
            List<Object[]> res = scheduleTemplateDao.findSchedules(startDate, Arrays.asList(providers));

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
                        : appointmentDao.findByProviderAndDayandNotStatus(scheduleProviderNo, sd.getDate(), "C");
                List<Appointment> sortedAppts = new java.util.ArrayList<>(appts == null ? List.of() : appts);
                sortedAppts.sort(Comparator.comparing(Appointment::getStartTime,
                        Comparator.nullsLast(Comparator.naturalOrder())));

                int latestApptEnd = -1;
                int unbooked = 0;
                int apptIndex = 0;

                for (int codePos = 0, iTotalMin = 0;
                        codePos < timecodes.length() && iTotalMin < MINUTES_PER_DAY;
                        codePos++, iTotalMin += duration) {
                    String code = timecodes.substring(codePos, codePos + 1);

                    int slotStart = iTotalMin * SECONDS_PER_MINUTE;
                    int slotEnd = (iTotalMin + duration) * SECONDS_PER_MINUTE;
                    while (apptIndex < sortedAppts.size()) {
                        Appointment appt = sortedAppts.get(apptIndex);
                        if (secondsOfDay(appt.getStartTime()) >= slotEnd) {
                            break;
                        }
                        latestApptEnd = Math.max(latestApptEnd, secondsOfDay(appt.getEndTime()));
                        apptIndex++;
                    }

                    boolean codeMatch = false;
                    for (String schedSymbol : schedSymbols) {
                        if (code.equals(schedSymbol)) {
                            codeMatch = true;
                            if (slotStart >= latestApptEnd) {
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
            MiscUtils.getLogger().error("Could not load third-appointment availability", e);
            request.setAttribute("errormsg", "Could not load appointment availability. Please try again.");
            request.setAttribute("templateid", templateId);
            return false;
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

    private static int secondsOfDay(Date time) {
        if (time == null) {
            return -1;
        }
        Calendar localTime = Calendar.getInstance();
        localTime.setTime(time);
        int minutes = localTime.get(Calendar.HOUR_OF_DAY) * 60 + localTime.get(Calendar.MINUTE);
        return minutes * SECONDS_PER_MINUTE + localTime.get(Calendar.SECOND);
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

    /**
     * The values of a typed list field, read as the generic report reads one (#6942): each without
     * the spaces around it, empty items left out. "A, B" had looked for the symbol " B" and
     * "101, 102" for the provider " 102", so their slots silently dropped out of the count.
     *
     * @param text the field's text, or {@code null} when the request has no such field
     * @return the values, or {@code null} when the field holds none
     */
    private static String[] typedList(String text) {
        if (text == null) {
            return null;
        }
        String[] values = ReportObjectGeneric.listValues(text);
        return values.length == 0 ? null : values;
    }
}
