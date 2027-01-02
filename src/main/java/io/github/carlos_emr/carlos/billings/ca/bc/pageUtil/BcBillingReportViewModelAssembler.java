/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * Modifications by CARLOS Contributors, 2026: derived from BC billingReportCenter.jsp,
 * billingReportControl.jsp, and billingReport_*.jspf.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingDetail;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcInvoiceStatusLabel;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillFluRow;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillObRow;
import io.github.carlos_emr.carlos.billings.ca.report.UnbilledReportStatusParameters;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.commn.dao.projection.ReporterRow;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * Assembles immutable view models for BC {@code billingReportCenter.jsp},
 * {@code billingReportControl.jsp}, and the five {@code billingReport_*.jspf} fragments.
 *
 * @since 2027-01-01
 */
@Service
public class BcBillingReportViewModelAssembler {

    private static final String DEFAULT_START_DATE = "1950-01-01";
    private static final String DEFAULT_TIME = "00:00:00";
    private static final int MAX_BILLOB_CODES = 10;

    private final ReportProviderDao reportProviderDao;
    private final BillingDao billingDao;
    private final BillingDetailDao billingDetailDao;
    private final OscarAppointmentDao appointmentDao;

    /**
     * Creates the BC billing report view-model assembler.
     *
     * @param reportProviderDao ReportProviderDao for the selectable provider list
     * @param billingDao        BillingDao for billed, unsettled, OB, and flu queries
     * @param billingDetailDao  BillingDetailDao for OB invoice service codes
     * @param appointmentDao    OscarAppointmentDao for unbilled appointment queries
     */
    public BcBillingReportViewModelAssembler(ReportProviderDao reportProviderDao, BillingDao billingDao,
            BillingDetailDao billingDetailDao, OscarAppointmentDao appointmentDao) {
        this.reportProviderDao = reportProviderDao;
        this.billingDao = billingDao;
        this.billingDetailDao = billingDetailDao;
        this.appointmentDao = appointmentDao;
    }

    /**
     * Builds the shared control/header model for both report center and report control views.
     *
     * @param request HttpServletRequest supplying filter parameters
     * @return BcBillingReportControlViewModel immutable control view model
     */
    public BcBillingReportControlViewModel assembleControl(HttpServletRequest request) {
        GregorianCalendar now = new GregorianCalendar();
        int curYear = now.get(Calendar.YEAR);
        int curMonth = now.get(Calendar.MONTH) + 1;
        int curDay = now.get(Calendar.DAY_OF_MONTH);

        String reportAction = StringUtils.defaultString(request.getParameter("reportAction"));
        String providerView = request.getParameter("providerview") == null
                ? "all" : request.getParameter("providerview");
        String xmlVdate = StringUtils.defaultString(request.getParameter("xml_vdate"));
        String xmlAppointmentDate = StringUtils.defaultString(request.getParameter("xml_appointment_date"));

        List<ReporterRow> rows = reportProviderDao.search_reportprovider("billingreport");
        List<BcBillingReportControlViewModel.ProviderOption> options = new ArrayList<>();
        if (rows != null) {
            for (ReporterRow row : rows) {
                options.add(new BcBillingReportControlViewModel.ProviderOption(
                        row.providerNo(), row.firstName(), row.lastName()));
            }
        }

        return new BcBillingReportControlViewModel(
                reportAction,
                providerView,
                xmlVdate,
                xmlAppointmentDate,
                curYear,
                curMonth,
                curDay,
                UnbilledReportStatusParameters.includeNoShow(request),
                UnbilledReportStatusParameters.includeCancelled(request),
                options);
    }

    /**
     * Builds the fragment view model for the selected report action only.
     *
     * @param request HttpServletRequest supplying context path and filter parameters
     * @param control BcBillingReportControlViewModel already assembled from the same request
     * @return BcBillingReportFragmentViewModel immutable fragment view model
     */
    public BcBillingReportFragmentViewModel assembleFragment(HttpServletRequest request,
            BcBillingReportControlViewModel control) {
        String dateBegin = StringUtils.trimToNull(control.xmlVdate());
        String dateEnd = StringUtils.trimToNull(control.xmlAppointmentDate());
        if (dateBegin == null) {
            dateBegin = DEFAULT_START_DATE;
        }
        if (dateEnd == null) {
            dateEnd = MyDateFormat.getMysqlStandardDate(control.curYear(), control.curMonth(), control.curDay());
        }
        Date start = ConversionUtils.fromDateString(dateBegin);
        Date end = ConversionUtils.fromDateString(dateEnd);
        String provider = request.getParameter("providerview");

        return switch (control.reportAction()) {
            case "billed" -> billedModel(provider, start, end);
            case "unbilled" -> unbilledModel(request.getContextPath(), control.providerView(), provider, start, end,
                    control.includeNoShow(), control.includeCancelled());
            case "unsettled" -> unsettledModel(provider, start, end);
            case "billob" -> billobModel(provider, start, end);
            case "flu" -> fluModel(provider, start, end);
            default -> BcBillingReportFragmentViewModel.emptyModel();
        };
    }

    private BcBillingReportFragmentViewModel billedModel(String provider, Date start, Date end) {
        List<Billing> bills = billingDao.search_bill_history_daterange(provider, start, end);
        List<BcBillingReportFragmentViewModel.BilledRow> rows = new ArrayList<>();
        if (bills != null) {
            boolean odd = false;
            for (Billing b : bills) {
                odd = !odd;
                String apptTime = ConversionUtils.toTimeString(b.getBillingTime());
                rows.add(new BcBillingReportFragmentViewModel.BilledRow(
                        ConversionUtils.toDateString(b.getBillingDate()),
                        apptTime == null ? DEFAULT_TIME : apptTime,
                        b.getDemographicName(),
                        BcInvoiceStatusLabel.messageKey(b),
                        b.getStatus(),
                        doctorMatchNote(b.getApptProviderNo(), b.getProviderNo()),
                        b.getId(),
                        odd));
            }
        }
        return new BcBillingReportFragmentViewModel(
                rows, List.of(), List.of(), List.of(), "0.00", List.of(), 0, 0, "0.00", "0.00");
    }

    private BcBillingReportFragmentViewModel unbilledModel(String contextPath, String providerView, String provider,
            Date start, Date end, boolean includeNoShow, boolean includeCancelled) {
        List<Appointment> appointments = appointmentDao.findUnbilledAppointments(
                provider, start, end, includeNoShow, includeCancelled);
        String defaultBillForm = CarlosProperties.getInstance().getProperty("default_view", "");
        String safeContext = contextPath == null ? "" : contextPath;
        List<BcBillingReportFragmentViewModel.UnbilledRow> rows = new ArrayList<>();
        if (appointments != null) {
            boolean odd = false;
            for (Appointment a : appointments) {
                odd = !odd;
                String apptNo = String.valueOf(a.getId());
                String demoNo = String.valueOf(a.getDemographicNo());
                String userNo = Objects.toString(a.getProviderNo(), "");
                String apptDate = ConversionUtils.toDateString(a.getAppointmentDate());
                String apptTime = ConversionUtils.toTimeString(a.getStartTime());
                String apptStatus = Objects.toString(a.getStatus(), "");
                // Omit demographic_name from the Bill link query string (privacy contract checked by test).
                String billingUrl = safeContext + "/billing?billRegion=BC&billForm="
                        + encode(defaultBillForm)
                        + "&hotclick=&appointment_no=" + encode(apptNo)
                        + "&status=" + encode(apptStatus)
                        + "&demographic_no=" + encode(demoNo)
                        + "&user_no=" + encode(userNo)
                        + "&apptProvider_no=" + encode(providerView)
                        + "&appointment_date=" + encode(apptDate)
                        + "&start_time=" + encode(apptTime)
                        + "&bNewForm=1";
                rows.add(new BcBillingReportFragmentViewModel.UnbilledRow(
                        apptDate,
                        apptTime == null ? DEFAULT_TIME : apptTime,
                        a.getName(),
                        a.getReason(),
                        billingUrl,
                        odd));
            }
        }
        return new BcBillingReportFragmentViewModel(
                List.of(), rows, List.of(), List.of(), "0.00", List.of(), 0, 0, "0.00", "0.00");
    }

    private BcBillingReportFragmentViewModel unsettledModel(String provider, Date start, Date end) {
        List<Billing> bills = billingDao.search_unsettled_history_daterange(provider, start, end);
        List<BcBillingReportFragmentViewModel.UnsettledRow> rows = new ArrayList<>();
        if (bills != null) {
            boolean odd = false;
            for (Billing b : bills) {
                odd = !odd;
                String apptTime = ConversionUtils.toTimeString(b.getBillingTime());
                rows.add(new BcBillingReportFragmentViewModel.UnsettledRow(
                        ConversionUtils.toDateString(b.getBillingDate()),
                        apptTime == null ? DEFAULT_TIME : apptTime,
                        b.getDemographicName(),
                        doctorMatchNote(b.getApptProviderNo(), b.getProviderNo()),
                        b.getId(),
                        b.getStatus(),
                        odd));
            }
        }
        return new BcBillingReportFragmentViewModel(
                List.of(), List.of(), rows, List.of(), "0.00", List.of(), 0, 0, "0.00", "0.00");
    }

    private BcBillingReportFragmentViewModel billobModel(String provider, Date start, Date end) {
        List<BillObRow> bills = billingDao.search_billob(provider, start, end);
        BigDecimal totalPaid = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        List<BcBillingReportFragmentViewModel.BillobRow> rows = new ArrayList<>();
        if (bills != null) {
            boolean odd = false;
            for (BillObRow b : bills) {
                odd = !odd;
                String status = StringUtils.defaultString(b.status());
                String amount = formatAmount(b.total());
                if ("S".equals(status)) {
                    totalPaid = totalPaid.add(parseAmount(amount));
                }
                List<String> codes = new ArrayList<>();
                List<BillingDetail> details = billingDetailDao.findByBillingNo(b.id());
                if (details != null) {
                    for (BillingDetail detail : details) {
                        if (!"D".equals(detail.getStatus()) && codes.size() < MAX_BILLOB_CODES) {
                            codes.add(detail.getServiceCode());
                        }
                    }
                }
                rows.add(new BcBillingReportFragmentViewModel.BillobRow(
                        b.id(),
                        b.demographicName(),
                        ConversionUtils.toDateString(b.billingDate()),
                        codes,
                        amount,
                        status,
                        odd));
            }
        }
        return new BcBillingReportFragmentViewModel(
                List.of(), List.of(), List.of(), rows, totalPaid.toPlainString(), List.of(), 0, 0, "0.00", "0.00");
    }

    private BcBillingReportFragmentViewModel fluModel(String provider, Date start, Date end) {
        List<BillFluRow> bills = billingDao.search_billflu(provider, start, end);
        BigDecimal walkInTotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal clinicTotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        int walkInCount = 0;
        int clinicCount = 0;
        List<BcBillingReportFragmentViewModel.FluRow> rows = new ArrayList<>();
        if (bills != null) {
            boolean odd = false;
            for (BillFluRow b : bills) {
                odd = !odd;
                String specialty = StringUtils.defaultString(SxmlMisc.getXmlContent(b.content(), "specialty"));
                boolean walkIn = "flu".equals(specialty);
                String amount = formatAmount(b.total());
                BigDecimal fee = parseAmount(amount);
                if (walkIn) {
                    walkInCount++;
                    walkInTotal = walkInTotal.add(fee);
                } else {
                    clinicCount++;
                    clinicTotal = clinicTotal.add(fee);
                }
                rows.add(new BcBillingReportFragmentViewModel.FluRow(
                        b.id(),
                        b.demographicName(),
                        ConversionUtils.toDateString(b.billingDate()),
                        amount,
                        StringUtils.defaultString(b.status()),
                        walkIn,
                        odd));
            }
        }
        return new BcBillingReportFragmentViewModel(
                List.of(), List.of(), List.of(), List.of(), "0.00",
                rows, clinicCount, walkInCount, clinicTotal.toPlainString(), walkInTotal.toPlainString());
    }

    private static String doctorMatchNote(String apptDoctorNo, String userNo) {
        if (apptDoctorNo == null || "none".equals(apptDoctorNo) || apptDoctorNo.isEmpty()) {
            return "No Appt / INR";
        }
        return apptDoctorNo.equals(userNo) ? "With Appt. Doctor" : "Unmatched Appt. Doctor";
    }

    private static String formatAmount(String raw) {
        if (raw == null || raw.isBlank()) {
            return "0.00";
        }
        String trimmed = raw.trim();
        if (trimmed.indexOf('.') > 0) {
            return trimmed;
        }
        if (trimmed.length() == 1) {
            return "0.0" + trimmed;
        }
        if (trimmed.length() == 2) {
            return "0." + trimmed;
        }
        return trimmed.substring(0, trimmed.length() - 2) + "." + trimmed.substring(trimmed.length() - 2);
    }

    private static BigDecimal parseAmount(String amount) {
        try {
            return new BigDecimal(amount).setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException _ignored) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(Objects.toString(value, ""), StandardCharsets.UTF_8);
    }
}
