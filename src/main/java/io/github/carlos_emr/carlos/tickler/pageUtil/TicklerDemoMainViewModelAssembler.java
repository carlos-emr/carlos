/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.net.MalformedURLException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerComment;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.documentManager.data.TicklerAttachmentData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerDemoMainViewModel.Attachment;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerDemoMainViewModel.CommentRow;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerDemoMainViewModel.Row;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerDemoMainViewModel.Settings;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Builds {@link TicklerDemoMainViewModel} for {@code tickler/ticklerDemoMain.jsp}.
 *
 * <p>Only the authorized patient id resolved by {@link TicklerWindowController} drives demographic and tickler queries;
 * raw request parameters are never parsed into a patient id here.</p>
 *
 * @since 2027-01-01
 */
@Service
public class TicklerDemoMainViewModelAssembler {

    private static final long ONE_DAY_IN_MS = 1000L * 60 * 60 * 24;
    private static final Pattern SAFE_THEME_NAME = Pattern.compile("[A-Za-z0-9_-]+");

    private final TicklerManager ticklerManager;
    private final ProviderDao providerDao;
    private final DemographicDao demographicDao;
    private final TicklerAttachmentService ticklerAttachmentService;
    private final StaleTicklerSelectionViewModelAssembler staleAssembler;

    public TicklerDemoMainViewModelAssembler(TicklerManager ticklerManager, ProviderDao providerDao,
            DemographicDao demographicDao, TicklerAttachmentService ticklerAttachmentService,
            StaleTicklerSelectionViewModelAssembler staleAssembler) {
        this.ticklerManager = ticklerManager;
        this.providerDao = providerDao;
        this.demographicDao = demographicDao;
        this.ticklerAttachmentService = ticklerAttachmentService;
        this.staleAssembler = staleAssembler;
    }

    /**
     * Non-patient filter and navigation parameters extracted by {@link TicklerWindowController}.
     *
     * @param demoview           echoed {@code demoview} value
     * @param ticklerView        selected status filter
     * @param xmlVdate           begin date filter
     * @param xmlAppointmentDate end date filter
     * @param parentAjaxId       optional encounter panel id
     * @param updateParent       whether opener window should refresh
     */
    public record Params(
            String demoview,
            String ticklerView,
            String xmlVdate,
            String xmlAppointmentDate,
            String parentAjaxId,
            String updateParent) {
    }

    /**
     * Assembles the immutable patient tickler list view model.
     *
     * @param user              logged-in user
     * @param authorizedPatient authorized positive demographic id, or {@code null} when none applies
     * @param params            display/filter parameters
     * @param session           existing HTTP session, or {@code null}
     * @param servletContext    servlet context for optional theme script lookup
     * @param locale            current display locale
     * @param contextPath       application context path
     * @return immutable view model for {@code ticklerDemoMain.jsp}
     */
    public TicklerDemoMainViewModel assemble(LoggedInInfo user, Integer authorizedPatient, Params params,
            HttpSession session, ServletContext servletContext, Locale locale, String contextPath) {
        String safeContextPath = StringUtils.defaultString(contextPath);
        String userNo = user == null ? "" : StringUtils.defaultString(user.getLoggedInProviderNo());
        String userNoParam = SafeEncode.forUriComponent(userNo);

        String demoview = params.demoview() == null ? "all" : params.demoview();
        String ticklerView = params.ticklerView() == null ? "A" : params.ticklerView();
        String xmlVdate = params.xmlVdate() == null ? "" : params.xmlVdate();
        String xmlAppointmentDate = params.xmlAppointmentDate() == null ? "8888-12-31" : params.xmlAppointmentDate();
        String parentAjaxId = StringUtils.defaultString(params.parentAjaxId());
        String updateParent = params.updateParent() != null ? params.updateParent() : "false";

        String dateBegin = xmlVdate.isEmpty() ? "0001-01-01" : xmlVdate;
        String dateEnd = xmlAppointmentDate.isEmpty() ? "8888-12-31" : xmlAppointmentDate;

        List<Tickler> ticklers = authorizedPatient == null ? List.of()
                : ticklerManager.search_tickler_bydemo(user, authorizedPatient, ticklerView,
                        ConversionUtils.fromDateString(dateBegin), ConversionUtils.fromDateString(dateEnd));
        if (ticklers == null) {
            ticklers = List.of();
        }
        Map<Integer, List<TicklerAttachmentData>> attachmentsByTickler =
                ticklerAttachmentService.listAttachments(user, ticklers);
        if (attachmentsByTickler == null) {
            attachmentsByTickler = Map.of();
        }

        CarlosProperties properties = CarlosProperties.getInstance();
        long ticklerWarnDays = NumberUtils.toLong(properties.getProperty("tickler_warn_period"), -1L);
        boolean ignoreWarning = ticklerWarnDays < 0;
        boolean ticklerEditEnabled = Boolean.parseBoolean(properties.getProperty("tickler_edit_enabled"));
        long nowMillis = System.currentTimeMillis();
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");

        List<Row> rows = new ArrayList<>(ticklers.size());
        String rowColour = "lilac";
        for (Tickler tickler : ticklers) {
            rowColour = "lilac".equals(rowColour) ? "white" : "lilac";
            boolean warn = false;
            if (!ignoreWarning && tickler.getServiceDate() != null) {
                long daysDifference = (nowMillis - tickler.getServiceDate().getTime()) / ONE_DAY_IN_MS;
                warn = daysDifference >= ticklerWarnDays;
            }
            String cellClass = warn ? rowColour + "Red" : rowColour;
            rows.add(buildRow(tickler, cellClass, ticklerEditEnabled, attachmentsByTickler,
                    dateFormat, locale, safeContextPath, userNoParam));
        }

        Demographic headerDemographic = authorizedPatient == null ? null : demographicDao.getDemographicById(authorizedPatient);
        String addTicklerUrl = headerDemographic == null ? null
                : safeContextPath + "/tickler/ViewAddTickler?updateParent=true&parentAjaxId="
                        + SafeEncode.forUriComponent(parentAjaxId)
                        + "&bFirstDisp=false&messageID=null&demographic_no="
                        + SafeEncode.forUriComponent(String.valueOf(headerDemographic.getDemographicNo()))
                        + "&chart_no=" + SafeEncode.forUriComponent(StringUtils.defaultString(headerDemographic.getChartNo()))
                        + "&name=" + SafeEncode.forUriComponent(StringUtils.defaultString(headerDemographic.getDisplayName()));

        GregorianCalendar now = new GregorianCalendar();
        int curYear = now.get(Calendar.YEAR);
        int curMonth = now.get(Calendar.MONTH) + 1;
        String beginCalendarUrl = safeContextPath + "/billing/CA/ON/ViewBillingCalendarPopup?type=admission&year="
                + curYear + "&month=" + curMonth;
        String endCalendarUrl = safeContextPath + "/billing/CA/ON/ViewBillingCalendarPopup?type=end&year="
                + curYear + "&month=" + curMonth;

        CustomScript customScript = resolveCustomScript(properties, servletContext);
        StaleTicklerSelectionViewModel staleSelection = staleAssembler.assemble(session, user);

        Settings settings = new Settings(
                safeContextPath,
                parentAjaxId,
                updateParent,
                safeContextPath + "/CaseManagementEntryTicklerNote",
                safeContextPath + "/CaseManagementEntryTicklerNoteSave",
                LocaleUtils.getMessage(locale, "tickler.ticklerDemoMain.msgConfirmDelete"),
                LocaleUtils.getMessage(locale, "tickler.ticklerMain.errorNoteSaveFailed"),
                "CompletePatientTicklers",
                "DeletePatientTicklers");

        return new TicklerDemoMainViewModel(
                demoview,
                parentAjaxId,
                updateParent,
                ticklerView,
                xmlVdate,
                xmlAppointmentDate,
                !"D".equals(ticklerView),
                beginCalendarUrl,
                endCalendarUrl,
                addTicklerUrl,
                customScript.path(),
                customScript.hideConReport(),
                customScript.cardswipe(),
                customScript.oceanHost(),
                staleSelection,
                rows,
                settings);
    }

    private Row buildRow(Tickler tickler, String cellClass, boolean ticklerEditEnabled,
            Map<Integer, List<TicklerAttachmentData>> attachmentsByTickler, SimpleDateFormat dateFormat,
            Locale locale, String contextPath, String userNoParam) {
        Demographic demographic = tickler.getDemographicNo() == null ? null
                : demographicDao.getDemographicById(tickler.getDemographicNo());
        String doctorName = "";
        if (demographic != null && StringUtils.isNotEmpty(demographic.getProviderNo())) {
            Provider doctor = providerDao.getProvider(demographic.getProviderNo());
            doctorName = doctor == null ? "" : StringUtils.defaultString(doctor.getFormattedName());
        }
        String assignedToName = "";
        if (StringUtils.isNotEmpty(tickler.getTaskAssignedTo())) {
            Provider assignee = providerDao.getProvider(tickler.getTaskAssignedTo());
            assignedToName = assignee == null ? "" : StringUtils.defaultString(assignee.getFormattedName());
        }
        String statusCode = tickler.getStatus() == null ? "" : tickler.getStatus().name();
        String statusLabel = switch (statusCode) {
            case "A" -> "Active";
            case "C" -> "Completed";
            case "D" -> "Deleted";
            default -> statusCode;
        };
        String demographicName = demographic == null ? ""
                : StringUtils.defaultString(demographic.getLastName()) + ", "
                        + StringUtils.defaultString(demographic.getFirstName());
        String serviceDate = tickler.getServiceDate() == null ? "" : dateFormat.format(tickler.getServiceDate());
        String updateDate = tickler.getUpdateDate() == null ? "" : dateFormat.format(tickler.getUpdateDate());
        String priority = tickler.getPriority() == null ? "" : tickler.getPriority().name();
        int demoNo = tickler.getDemographicNo() == null ? 0 : tickler.getDemographicNo();
        String editUrl = ticklerEditEnabled
                ? contextPath + "/tickler/ViewTicklerEdit?tickler_no=" + tickler.getId()
                : null;
        String demographicUrl = contextPath + "/demographic/DemographicEdit?demographic_no=" + demoNo;

        List<Attachment> attachments = buildAttachments(tickler,
                attachmentsByTickler.getOrDefault(tickler.getId(), List.of()), contextPath, userNoParam);
        List<CommentRow> comments = buildComments(tickler, ticklerEditEnabled, cellClass, locale);

        return new Row(
                tickler.getId(),
                demoNo,
                cellClass,
                statusCode,
                statusLabel,
                priority,
                demographicName,
                doctorName,
                serviceDate,
                updateDate,
                assignedToName,
                StringUtils.defaultString(tickler.getMessage()),
                editUrl,
                demographicUrl,
                attachments,
                comments);
    }

    /**
     * Builds viewer links for a tickler's attachments.
     *
     * @param tickler     tickler owning the attachments
     * @param attachments resolved attachments for the tickler
     * @param contextPath application context path
     * @param userNoParam URI-encoded logged-in provider number
     * @return immutable list of attachment link entries
     */
    public static List<Attachment> buildAttachments(Tickler tickler, List<TicklerAttachmentData> attachments,
            String contextPath, String userNoParam) {
        if (attachments == null || attachments.isEmpty()) {
            return List.of();
        }
        List<Attachment> result = new ArrayList<>(attachments.size());
        for (TicklerAttachmentData attachment : attachments) {
            String href = attachmentUrl(tickler, attachment, contextPath, userNoParam);
            result.add(new Attachment(
                    attachment.isViewable() ? StringUtils.defaultString(attachment.getDisplayName()) : "",
                    href,
                    attachment.isViewable()));
        }
        return result;
    }

    private static String attachmentUrl(Tickler tickler, TicklerAttachmentData attachment,
            String contextPath, String userNoParam) {
        if (!attachment.isViewable()) {
            return null;
        }
        String attachmentId = SafeEncode.forUriComponent(attachment.getDocumentId());
        return switch (attachment.getDocumentType()) {
            case DOC -> contextPath + "/documentManager/ManageDocumentDisplay?doc_no=" + attachmentId
                    + "&providerNo=" + userNoParam + "&searchProviderNo=" + userNoParam + "&status=";
            case HRM -> contextPath + "/hospitalReportManager/Display?id=" + attachmentId;
            case EFORM -> contextPath + "/eform/efmshowform_data?fdid=" + attachmentId;
            case FORM -> {
                String formName = attachment.getFormName();
                if (formName == null) {
                    yield null;
                }
                yield contextPath + "/form/forwardshortcutname?formname=" + SafeEncode.forUriComponent(formName)
                        + "&demographic_no=" + SafeEncode.forUriComponent(String.valueOf(tickler.getDemographicNo()))
                        + "&formId=" + attachmentId;
            }
            case LAB -> labAttachmentUrl(attachment.getLabType(), attachmentId, contextPath, userNoParam);
        };
    }

    private static String labAttachmentUrl(String labType, String attachmentId, String contextPath, String userNoParam) {
        String labQuery = "?segmentID=" + attachmentId + "&providerNo=" + userNoParam
                + "&searchProviderNo=" + userNoParam + "&status=";
        if (LabResultData.isMDS(labType)) {
            return contextPath + "/oscarMDS/ViewSegmentDisplay" + labQuery;
        }
        if (LabResultData.isCML(labType)) {
            return contextPath + "/lab/CA/ON/ViewCMLDisplay" + labQuery;
        }
        if (labType == null || LabResultData.isHL7TEXT(labType)) {
            return contextPath + "/lab/CA/ALL/ViewLabDisplay" + labQuery;
        }
        return contextPath + "/lab/CA/BC/ViewLabDisplay" + labQuery;
    }

    private static List<CommentRow> buildComments(Tickler tickler, boolean ticklerEditEnabled,
            String cellClass, Locale locale) {
        Set<TicklerComment> comments = tickler.getComments();
        if (!ticklerEditEnabled || comments == null || comments.isEmpty()) {
            return List.of();
        }
        List<CommentRow> rows = new ArrayList<>(comments.size());
        for (TicklerComment comment : comments) {
            // Preserve historical comments even when the author no longer exists.
            Provider commentProvider = comment.getProvider();
            String providerName = commentProvider == null ? ""
                    : StringUtils.defaultString(commentProvider.getLastName()) + ","
                            + StringUtils.defaultString(commentProvider.getFirstName());
            String dateOrTime = comment.isUpdateDateToday()
                    ? StringUtils.defaultString(comment.getUpdateTime(locale))
                    : StringUtils.defaultString(comment.getUpdateDate(locale));
            rows.add(new CommentRow(cellClass, providerName, dateOrTime, StringUtils.defaultString(comment.getMessage())));
        }
        return rows;
    }

    private record CustomScript(String path, String hideConReport, String cardswipe, String oceanHost) {
    }

    private static CustomScript resolveCustomScript(CarlosProperties properties, ServletContext servletContext) {
        if (servletContext == null) {
            return new CustomScript(null, "", "", "");
        }
        String customJs = StringUtils.defaultIfBlank(properties.getProperty("cme_js"), "default");
        if (!SAFE_THEME_NAME.matcher(customJs).matches()) {
            return new CustomScript(null, "", "", "");
        }
        String scriptPath = "/js/custom/" + customJs + "/ticklerMain.js";
        try {
            if (servletContext.getResource(scriptPath) == null) {
                return new CustomScript(null, "", "", "");
            }
        } catch (MalformedURLException _) {
            return new CustomScript(null, "", "", "");
        }
        String hideConReport = String.valueOf(properties.isPropertyActive("hide_ConReport_link"));
        String cardswipe = String.valueOf(properties.getBooleanProperty("cardswipe", "false"));
        String oceanHost = "ocean".equalsIgnoreCase(customJs)
                ? SafeEncode.forUriComponent(properties.getProperty("ocean_host"))
                : "";
        return new CustomScript(scriptPath, hideConReport, cardswipe, oceanHost);
    }
}
