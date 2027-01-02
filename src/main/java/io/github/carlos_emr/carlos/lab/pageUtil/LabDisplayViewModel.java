/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Derived from WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonProperty;

import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabEmbeddedPdfPreviewModel;

/**
 * Immutable view model for {@code WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp}.
 *
 * <p>Holds precomputed display data, authorization flags, URLs, and localized client settings
 * so the JSP renders strictly with EL, JSTL, and CARLOS encoding tags without scriptlets.</p>
 *
 * @param locale Locale negotiated resource-bundle locale
 * @param languageTag String BCP 47 language tag for the {@code <html>} element
 * @param baseHref String application base URL ending with a slash
 * @param title String browser window title
 * @param unreadable boolean {@code true} when the stored report cannot be parsed
 * @param printError boolean {@code true} when PDF/RTF generation failed for the current request
 * @param versionChainReliable boolean {@code true} when the report version chain could be verified
 * @param showPendingTicklers boolean {@code true} when the pending-tickler banner should render
 * @param pendingTicklerCount int count of pending patient ticklers
 * @param pendingTicklersUrl String popup URL for viewing the patient's ticklers
 * @param pendingTicklers List&lt;PendingTickler&gt; pending ticklers shown in the info banner
 * @param hasDuplicateInfo boolean {@code true} when this version duplicates an earlier version
 * @param duplicateOfLab String 1-based version number duplicated by this report
 * @param hasMissingTests boolean {@code true} when tests from earlier versions are missing
 * @param missingTests List&lt;MissingTest&gt; missing test entries and status descriptions
 * @param reports List&lt;ReportSection&gt; rendered report sections (one, or all versions in All view)
 * @param clientSettings ClientSettings serialized into {@code data-settings} for {@code js/lab/labDisplay.js}
 * @since 2027-01-01
 */
public record LabDisplayViewModel(
        Locale locale,
        String languageTag,
        String baseHref,
        String title,
        boolean unreadable,
        boolean printError,
        boolean versionChainReliable,
        boolean showPendingTicklers,
        int pendingTicklerCount,
        String pendingTicklersUrl,
        List<PendingTickler> pendingTicklers,
        boolean hasDuplicateInfo,
        String duplicateOfLab,
        boolean hasMissingTests,
        List<MissingTest> missingTests,
        List<ReportSection> reports,
        ClientSettings clientSettings) {

    public LabDisplayViewModel {
        pendingTicklers = pendingTicklers == null ? List.of() : List.copyOf(pendingTicklers);
        missingTests = missingTests == null ? List.of() : List.copyOf(missingTests);
        reports = reports == null ? List.of() : List.copyOf(reports);
    }

    /**
     * Builds the minimal view model used when a stored HL7 report cannot be parsed by any handler.
     *
     * @param locale Locale negotiated resource-bundle locale
     * @param baseHref String application base URL ending with a slash
     * @param printError boolean {@code true} if triggered after a failed print attempt
     * @param versionChainReliable boolean whether the report version chain was verified
     * @return LabDisplayViewModel flagged as unreadable
     */
    public static LabDisplayViewModel unreadable(
            Locale locale,
            String baseHref,
            boolean printError,
            boolean versionChainReliable) {
        Locale resolved = locale == null ? Locale.ENGLISH : locale;
        return new LabDisplayViewModel(
                resolved,
                resolved.toLanguageTag(),
                baseHref == null ? "/" : baseHref,
                "",
                true,
                printError,
                versionChainReliable,
                false,
                0,
                "",
                List.of(),
                false,
                null,
                false,
                List.of(),
                List.of(),
                null);
    }

    /**
     * Pending tickler entry displayed in the report alert banner.
     *
     * @param id int tickler primary key
     * @param message String tickler message text
     * @param editUrl String full URL to open the tickler editor
     */
    public record PendingTickler(int id, String message, String editUrl) {
    }

    /**
     * Missing test entry reported by {@code LabVersionComparator}.
     *
     * @param name String test name missing from the current version
     * @param statusDescription String human-readable order status description
     */
    public record MissingTest(String name, String statusDescription) {
    }

    /**
     * Provider lab macro menu entry.
     *
     * @param name String macro name
     * @param closeOnSuccess boolean whether to close the window after the macro succeeds
     */
    public record MacroOption(String name, boolean closeOnSuccess) {
    }

    /**
     * Colleague eligible (or opted out) for filing labs on behalf.
     *
     * @param providerNo String colleague provider number
     * @param providerName String colleague display name
     * @param allowed boolean {@code true} when colleague allows filing on behalf
     */
    public record FilingCandidate(String providerNo, String providerName, boolean allowed) {
    }

    /**
     * Version navigation link in the multi-version header bar.
     *
     * @param versionNumber int 1-based version number
     * @param current boolean {@code true} when this link represents the currently displayed version
     * @param url String full link URL when not current
     */
    public record VersionLink(int versionNumber, boolean current, String url) {
    }

    /**
     * Tickler linked specifically to the displayed lab report.
     *
     * @param priority String priority text (e.g., {@code High})
     * @param highPriority boolean {@code true} when priority is {@code High}
     * @param completed boolean {@code true} when status is completed ({@code C})
     * @param serviceDate String formatted service date text
     * @param assignedTo String assignee display name or {@code N/A}
     * @param message String tickler message body
     */
    public record LinkedTickler(
            String priority,
            boolean highPriority,
            boolean completed,
            String serviceDate,
            String assignedTo,
            String message) {
    }

    /**
     * Acknowledgement status row for a single provider on a version of the report.
     *
     * @param providerName String provider display name
     * @param statusCode String routing status code ({@code A}, {@code F}, or other)
     * @param timestamp String formatted acknowledgement timestamp when status is {@code A}
     * @param commentLabelId String DOM ID for the comment label span
     * @param commentTextId String DOM ID for the comment text span
     * @param comment String saved comment text
     * @param hasComment boolean {@code true} when a non-empty comment exists
     */
    public record AckEntry(
            String providerName,
            String statusCode,
            String timestamp,
            String commentLabelId,
            String commentTextId,
            String comment,
            boolean hasComment) {
    }

    /**
     * Acknowledgement history block for one report version.
     *
     * @param versionNumber int 1-based version number
     * @param showVersionColumn boolean {@code true} when multiple versions exist
     * @param entries List&lt;AckEntry&gt; provider acknowledgement entries for that version
     */
    public record VersionAckHistory(int versionNumber, boolean showVersionColumn, List<AckEntry> entries) {
        public VersionAckHistory {
            entries = entries == null ? List.of() : List.copyOf(entries);
        }
    }

    /**
     * One observation header section within a report.
     *
     * @param heading String header text with OLIS order-info suffix removed
     * @param orderInformation boolean {@code true} when OLIS order-info suffix should be appended
     * @param tableKind String one of {@code meditech-narrative}, {@code unstructured}, or {@code structured}
     * @param tableId String unique DOM table ID (preserving {@code tblDiscs2}/{@code tblDiscs3}/{@code tblDiscs4} on first use)
     * @param showSpecimenInfo boolean {@code true} for MEDITECH MIC specimen metadata
     * @param specimenSource String specimen source text
     * @param specimenDescription String specimen description text
     * @param cls boolean {@code true} for CLS message formatting
     * @param showLicenseColumn boolean {@code true} for ExcellerisON license number column
     * @param rows List&lt;ResultRow&gt; ordered rows rendered inside the section table
     */
    public record HeaderSection(
            String heading,
            boolean orderInformation,
            String tableKind,
            String tableId,
            boolean showSpecimenInfo,
            String specimenSource,
            String specimenDescription,
            boolean cls,
            boolean showLicenseColumn,
            List<ResultRow> rows) {
        public HeaderSection {
            rows = rows == null ? List.of() : List.copyOf(rows);
        }
    }

    /**
     * Single display row inside a {@link HeaderSection} table.
     *
     * @param rowType String one of {@code obr-header}, {@code unstructured-header}, {@code epsilon-named},
     *     {@code epsilon-unnamed}, {@code hhsemr-named}, {@code hhsemr-unnamed}, {@code spire-long},
     *     {@code spire-short}, {@code unstructured}, {@code narrative-line}, {@code alpha-ft},
     *     {@code pathl7-ft}, {@code cls-unstructured}, {@code standard}, {@code comment}, {@code obr-fallback}
     * @param lineClass String CSS class for the {@code <tr>}
     * @param alternateRow boolean {@code true} for shaded alternate row
     * @param indented boolean {@code true} when preceded by an OBR header row
     * @param showNameCell boolean {@code true} to emit the name cell (false emits empty {@code <td></td>})
     * @param blankNameLink boolean {@code true} to emit an empty link for duplicate rows
     * @param obxName String observation display name
     * @param observationHref String download or test-history URL
     * @param popupObservation boolean {@code true} when the name link opens a popup instead of downloading
     * @param loincInfoUrl String MedlinePlus LOINC info popup URL, or {@code null}
     * @param resultAlign String {@code left} or {@code right}
     * @param resultKind String one of {@code download-pdf}, {@code not-pdf}, {@code text}, or {@code rtf-preview}
     * @param embeddedDownloadHref String download URL for embedded PDF results
     * @param resultText String result or comment body text (raw; JSP applies the context encoder)
     * @param resultEmphasized boolean {@code true} when rendered inside {@code <em>}
     * @param blocked boolean {@code true} when {@code isTestResultBlocked} returned true
     * @param abnormalFlag String abnormal flag code
     * @param showAbnormalFlagCell boolean {@code true} for optional Spire long-row abnormal cell
     * @param referenceRange String reference range text
     * @param showRefRangeCell boolean {@code true} for optional Spire long-row range cell
     * @param units String unit text
     * @param showUnitsCell boolean {@code true} for optional Spire long-row units cell
     * @param timestamp String observation timestamp
     * @param showTimestamp boolean {@code true} when timestamp cell has text
     * @param resultStatus String observation result status (including {@code /BLOCKED} for blocked GDML)
     * @param licenseNo String ExcellerisON license number (empty when unchanged from previous row)
     * @param colspan int colspan for header/comment/fallback rows
     * @param boldLargeObr boolean {@code true} when OBR header uses emphasized large font
     * @param obrStatus String optional ExcellerisON order request status
     * @param indentPre boolean {@code true} when {@code <pre>} should indent 100px
     * @param breakMarkers boolean {@code true} to encode {@code resultText} with break markers
     * @param rtfBreaks boolean {@code true} to encode {@code resultText} with newline-to-break encoding
     * @param labPdfPreview LabEmbeddedPdfPreviewModel preview model passed to {@code lab-embedded-pdf-preview.jspf}
     */
    public record ResultRow(
            String rowType,
            String lineClass,
            boolean alternateRow,
            boolean indented,
            boolean showNameCell,
            boolean blankNameLink,
            String obxName,
            String observationHref,
            boolean popupObservation,
            String loincInfoUrl,
            String resultAlign,
            String resultKind,
            String embeddedDownloadHref,
            String resultText,
            boolean resultEmphasized,
            boolean blocked,
            String abnormalFlag,
            boolean showAbnormalFlagCell,
            String referenceRange,
            boolean showRefRangeCell,
            String units,
            boolean showUnitsCell,
            String timestamp,
            boolean showTimestamp,
            String resultStatus,
            String licenseNo,
            int colspan,
            boolean boldLargeObr,
            String obrStatus,
            boolean indentPre,
            boolean breakMarkers,
            boolean rtfBreaks,
            LabEmbeddedPdfPreviewModel labPdfPreview) {
    }

    /**
     * Spire ZDS supplementary segment row.
     *
     * @param name String segment name
     * @param result String segment result
     * @param provider String segment provider
     * @param timestamp String segment timestamp
     * @param status String segment status
     * @param alternateRow boolean {@code true} for shaded alternate row
     */
    public record SpireZdsRow(
            String name,
            String result,
            String provider,
            String timestamp,
            String status,
            boolean alternateRow) {
    }

    /**
     * Complete display model for one HL7 lab report section on {@code labDisplay.jsp}.
     *
     * @param segmentId String HL7 segment/lab number
     * @param labNo int numeric lab ID
     * @param multiLabId String comma-separated version IDs
     * @param providerNo String effective viewing provider number
     * @param reviewerProviderNo String authenticated session provider number
     * @param ackFlag boolean {@code true} when already acknowledged by {@code providerNo}
     * @param labStatus String current routing status for {@code providerNo}
     * @param showMacros boolean {@code true} when macro dropdown should render
     * @param macros List&lt;MacroOption&gt; parsed lab macros
     * @param ackMode String {@code filing}, {@code direct}, or {@code comment}
     * @param offerFiling boolean {@code true} when colleague filing dialog should render
     * @param filingEndpoint String {@code /oscarMDS/FileLabsOnBehalf} endpoint URL
     * @param filingCandidates List&lt;FilingCandidate&gt; eligible colleagues for filing on behalf
     * @param showReviewAndUnlink boolean {@code true} when review link and unlink button should render
     * @param reviewUrl String patient-search assignment review URL
     * @param reportRevision String optimistic concurrency revision token for unlinking
     * @param showEChartButton boolean {@code true} when E-Chart button should render
     * @param patientNameLinksToSearch boolean {@code true} when patient name opens patient search popup
     * @param patientSearchUrl String patient search popup URL
     * @param reqTableId String requisition table display identifier
     * @param reqId String requisition link identifier
     * @param showShortcutForm1 boolean {@code true} when first shortcut form button renders
     * @param shortcutForm1Short String short label for first shortcut form
     * @param shortcutForm1Url String URL for first shortcut form
     * @param showShortcutForm2 boolean {@code true} when second shortcut form button renders
     * @param shortcutForm2Short String short label for second shortcut form
     * @param shortcutForm2Url String URL for second shortcut form
     * @param showRecall boolean {@code true} when recall button renders
     * @param showLabelControls boolean {@code true} when label inputs/buttons render
     * @param hasLabel boolean {@code true} when a label is currently saved
     * @param label String current saved label (empty when unset)
     * @param labelDisplay String displayed label text ({@code (not set)} when unset)
     * @param showDiscipline boolean {@code true} when ExcellerisON discipline banner renders
     * @param discipline String discipline text
     * @param versionLinks List&lt;VersionLink&gt; individual version links (empty when only one version)
     * @param allVersionsUrl String URL for the combined {@code All} versions view
     * @param linkedToDemographic boolean {@code true} when linked to a patient chart
     * @param patientName String patient display name
     * @param dob String patient date of birth
     * @param age String patient age
     * @param healthNum String patient health insurance number
     * @param olisPatientOpenKeys List&lt;String&gt; OLIS patient mismatch element keys
     * @param showNextAppointment boolean {@code true} when next appointment row renders
     * @param nextAppointment String next appointment display text
     * @param homePhone String patient home phone
     * @param workPhone String patient work phone
     * @param sex String patient sex
     * @param excellerisOn boolean {@code true} for ExcellerisON message formatting
     * @param patientLocation String reporting lab / patient location
     * @param cls boolean {@code true} for CLS message formatting
     * @param serviceDate String service/collection date
     * @param reportStatusChangeDate String ExcellerisON report status change date
     * @param requestDate String request date
     * @param dateLabReceived String received timestamp
     * @param orderStatus String order status
     * @param clientRef String client reference number
     * @param accessionNum String accession number
     * @param alternativePatientIdentifier String ExcellerisON reference number
     * @param remarks String PID NTE remarks
     * @param docName String ordering provider display name
     * @param ccDocs String carbon-copied providers
     * @param linkedTicklers List&lt;LinkedTickler&gt; ticklers linked to this lab
     * @param ackHistory List&lt;VersionAckHistory&gt; acknowledgement history across versions
     * @param sections List&lt;HeaderSection&gt; observation header sections
     * @param spireZdsRows List&lt;SpireZdsRow&gt; Spire ZDS rows
     * @param allLicenseNames List&lt;String&gt; distinct ExcellerisON lab license names
     * @param rawHl7 String raw HL7 payload (null in All view)
     * @param rawHl7ElementId String unique DOM element ID for the raw HL7 block
     */
    public record ReportSection(
            String segmentId,
            int labNo,
            String multiLabId,
            String providerNo,
            String reviewerProviderNo,
            boolean ackFlag,
            String labStatus,
            boolean showMacros,
            List<MacroOption> macros,
            String ackMode,
            boolean offerFiling,
            String filingEndpoint,
            List<FilingCandidate> filingCandidates,
            boolean showReviewAndUnlink,
            String reviewUrl,
            String reportRevision,
            boolean showEChartButton,
            boolean patientNameLinksToSearch,
            String patientSearchUrl,
            String reqTableId,
            String reqId,
            boolean showShortcutForm1,
            String shortcutForm1Short,
            String shortcutForm1Url,
            boolean showShortcutForm2,
            String shortcutForm2Short,
            String shortcutForm2Url,
            boolean showRecall,
            boolean showLabelControls,
            boolean hasLabel,
            String label,
            String labelDisplay,
            boolean showDiscipline,
            String discipline,
            List<VersionLink> versionLinks,
            String allVersionsUrl,
            boolean linkedToDemographic,
            String patientName,
            String dob,
            String age,
            String healthNum,
            List<String> olisPatientOpenKeys,
            boolean showNextAppointment,
            String nextAppointment,
            String homePhone,
            String workPhone,
            String sex,
            boolean excellerisOn,
            String patientLocation,
            boolean cls,
            String serviceDate,
            String reportStatusChangeDate,
            String requestDate,
            String dateLabReceived,
            String orderStatus,
            String clientRef,
            String accessionNum,
            String alternativePatientIdentifier,
            String remarks,
            String docName,
            String ccDocs,
            List<LinkedTickler> linkedTicklers,
            List<VersionAckHistory> ackHistory,
            List<HeaderSection> sections,
            List<SpireZdsRow> spireZdsRows,
            List<String> allLicenseNames,
            String rawHl7,
            String rawHl7ElementId) {
        public ReportSection {
            macros = macros == null ? List.of() : List.copyOf(macros);
            filingCandidates = filingCandidates == null ? List.of() : List.copyOf(filingCandidates);
            versionLinks = versionLinks == null ? List.of() : List.copyOf(versionLinks);
            olisPatientOpenKeys = olisPatientOpenKeys == null ? List.of() : List.copyOf(olisPatientOpenKeys);
            linkedTicklers = linkedTicklers == null ? List.of() : List.copyOf(linkedTicklers);
            ackHistory = ackHistory == null ? List.of() : List.copyOf(ackHistory);
            sections = sections == null ? List.of() : List.copyOf(sections);
            spireZdsRows = spireZdsRows == null ? List.of() : List.copyOf(spireZdsRows);
            allLicenseNames = allLicenseNames == null ? List.of() : List.copyOf(allLicenseNames);
        }
    }

    /**
     * Normal range bounds for abnormal history lookup configuration.
     *
     * @param min double lower bound
     * @param max double upper bound
     */
    public record NormalRange(double min, double max) {
    }

    /**
     * Configuration entry for client-side lab value history tooltips.
     *
     * @param name String short label
     * @param loinc String LOINC/coding identifier serialized as {@code LOINC}
     * @param testName String test name matched against row anchor text
     * @param values List&lt;String&gt; placeholder list populated by client fetch
     * @param dates List&lt;String&gt; placeholder list populated by client fetch
     * @param normalRange NormalRange bounds deciding when to fetch history
     */
    public record LabHistoryConfig(
            String name,
            @JsonProperty("LOINC") String loinc,
            String testName,
            List<String> values,
            List<String> dates,
            NormalRange normalRange) {
        public LabHistoryConfig {
            values = values == null ? List.of() : List.copyOf(values);
            dates = dates == null ? List.of() : List.copyOf(dates);
        }
    }

    /**
     * Localized strings passed to {@code js/lab/labDisplay.js}.
     *
     * @param comment String comment prompt message
     * @param confirmAck String acknowledgement confirmation message
     * @param confirmAckUnmatched String unmatched-lab acknowledgement confirmation message
     * @param confirmRemoveLabel String remove-label confirmation message
     * @param labelRequired String blank-label validation message
     * @param labelNotSaved String label persistence failure message
     * @param unlink String unlink-reason prompt message
     * @param unlinkArchived String archived-measurements notice template with {@code {0}}
     * @param unlinkNoticeClose String accessible close-button label
     * @param assignmentConflict String stale assignment conflict message
     */
    public record ClientMessages(
            String comment,
            String confirmAck,
            String confirmAckUnmatched,
            String confirmRemoveLabel,
            String labelRequired,
            String labelNotSaved,
            String unlink,
            String unlinkArchived,
            String unlinkNoticeClose,
            String assignmentConflict) {
    }

    /**
     * Client-side configuration serialized via {@code carlos:forJsonAttribute}.
     *
     * @param contextPath String servlet context path
     * @param providerNo String effective viewing provider number
     * @param labNo String primary segment/lab number
     * @param demographicNo String linked demographic number or empty string
     * @param inWindow boolean {@code true} when opened in a standalone popup window
     * @param confirmAck boolean {@code true} when acknowledgement prompts for confirmation
     * @param matchOnLoad boolean {@code true} when unmatched labs open patient search on load
     * @param patientSearchUrl String patient search popup URL
     * @param printError boolean {@code true} when printing failed
     * @param recallTaskTo String recall delegate provider number when auto-assigned, else empty
     * @param recallTicklerPriority String recall tickler priority
     * @param labPatientCheckUrl String patient-link check POST endpoint
     * @param addCommentUrl String add-comment POST endpoint
     * @param runMacroUrl String run-macro POST endpoint
     * @param unlinkUrl String unlink-demographic POST endpoint
     * @param createLabelUrl String create-label POST endpoint
     * @param removeLabelUrl String remove-label POST endpoint
     * @param printPdfUrl String print-PDF POST endpoint
     * @param linkReqUrl String link-requisition popup URL
     * @param labValuesUrl String historical lab values GET endpoint
     * @param sendDemoMessageUrl String send-message popup URL
     * @param forwardTicklerUrl String forward-tickler popup URL
     * @param labConfigs List&lt;LabHistoryConfig&gt; validated abnormal-history lookup configs
     * @param messages ClientMessages localized browser messages
     */
    public record ClientSettings(
            String contextPath,
            String providerNo,
            String labNo,
            String demographicNo,
            boolean inWindow,
            boolean confirmAck,
            boolean matchOnLoad,
            String patientSearchUrl,
            boolean printError,
            String recallTaskTo,
            String recallTicklerPriority,
            String labPatientCheckUrl,
            String addCommentUrl,
            String runMacroUrl,
            String unlinkUrl,
            String createLabelUrl,
            String removeLabelUrl,
            String printPdfUrl,
            String linkReqUrl,
            String labValuesUrl,
            String sendDemoMessageUrl,
            String forwardTicklerUrl,
            List<LabHistoryConfig> labConfigs,
            ClientMessages messages) {
        public ClientSettings {
            labConfigs = labConfigs == null ? List.of() : List.copyOf(labConfigs);
        }
    }
}
