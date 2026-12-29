/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 */


package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Set;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.openpdf.text.DocumentException;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.dao.EChartDao;
import io.github.carlos_emr.carlos.commn.model.CdsLegacyProjectionException;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.form.util.FormTransportContainer;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.messenger.data.MsgMessageData;
import io.github.carlos_emr.carlos.messenger.pageUtil.MsgPdfAttachmentResolver.Attachment;
import io.github.carlos_emr.carlos.messenger.pageUtil.MsgPdfAttachmentResolver.Item;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.util.Doc2PDF;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Renders a patient's chart items to PDF for the Messenger attachment chooser
 * ({@code messenger/Doc2PDF}): either streams one item back as a preview, or stages every
 * ticked item for the compose window that opened the chooser ({@link MsgAttachmentStaging}).
 *
 * <p><b>The request names items, never HTML.</b> The chooser posts the patient
 * ({@code demographic_no}) and item keys ({@code item}, or {@code previewItem} with
 * {@code isPreview=true}); {@link MsgPdfAttachmentResolver} maps each key to a fixed internal
 * route, which is included in this request and captured, and the captured page is what becomes
 * the PDF. This replaces the legacy design in which the browser loaded each page into a hidden
 * frame and posted its {@code innerHTML} back as {@code srcText}: that let any {@code _msg}
 * writer store arbitrary markup as a "chart PDF", and the front-door WAF refused the posted page
 * (it carries its own {@code <script>} blocks) so the feature 403'd on packaged installs
 * (carlos-emr/carlos#4133). Nothing here needs a WAF exclusion.</p>
 *
 * <p><b>Authorization.</b> {@code _msg} write and POST, as before; access to the named patient's
 * record; and, per item, read on the security object that item's route requires
 * ({@link Item#securityObjects()}). The per-item check runs here, before the include, because an
 * included gate action that refuses would render the error page into the capture and that page
 * would be stored as the "PDF".</p>
 *
 * <p><b>The chart notes</b> (#5856) are the one item with no route: they are printed by the
 * modern chart's own print ({@link MsgEncounterPdfComposer}), which makes the PDF itself, after the
 * same checks the chart print makes. A chart the print cannot show in full is refused with 409, and
 * nothing is staged. Attached chart notes are audited as a chart print sent through Messenger, just
 * before they are staged; previewed ones as a Messenger preview, before the first byte is sent.</p>
 *
 * <p><b>Which message.</b> The chooser posts the key of the compose window that opened it
 * ({@code attachmentKey}), and the PDFs are staged under that key with the patient they were
 * rendered for. They used to be stored on the login-wide {@link MsgSessionBean}, so with two
 * compose windows open they went out with whichever message was sent next (issue #4673).</p>
 *
 * @since 2005
 * @see MsgPdfAttachmentResolver
 * @see MsgSessionBean
 */
@PageController
public class MsgAttachPDFController extends PageSupport {

    /** Renders an application route inside the current request and returns its HTML. */
    @FunctionalInterface
    interface RouteRenderer {
        String render(HttpServletRequest request, HttpServletResponse response, String route)
                throws ServletException, IOException;
    }

    /** HTML-to-PDF conversion, separated so the action can be unit tested without a renderer. */
    interface PdfConverter {
        void streamPdf(HttpServletRequest request, HttpServletResponse response, String html);

        String toBase64Pdf(HttpServletRequest request, HttpServletResponse response, String html);

        /** Streams a PDF an item printed itself, as a preview. */
        default void streamPdfBytes(HttpServletResponse response, byte[] pdf) {
            Doc2PDF.PrintPDFFromBytes(response, pdf);
        }
    }

    /**
     * Prints the chart notes as a PDF of at most {@code maxBytes} bytes
     * ({@link MsgEncounterPdfComposer#compose(HttpServletRequest, LoggedInInfo, int, long)}); a longer
     * finished print is refused with {@link MsgEncounterPdfComposer.PrintTooLargeException} before any of
     * it is copied into memory.
     */
    @FunctionalInterface
    interface EncounterPrinter {
        byte[] print(HttpServletRequest request, LoggedInInfo loggedInInfo, int demographicNo, long maxBytes)
                throws IOException, DocumentException;
    }

    /**
     * Audits chart notes leaving the chart through Messenger, attached or previewed
     * ({@link MsgEncounterPdfComposer#recordDisclosed}); strict.
     */
    @FunctionalInterface
    interface ChartNotesAudit {
        void record(LoggedInInfo loggedInInfo, int demographicNo, boolean preview);
    }

    private static final Logger logger = MiscUtils.getLogger();

    /** Why the chart documents were refused: what a message holds is fixed by the column that stores it. */
    static final String PDFS_TOO_LARGE = "The chosen chart documents are too large to send in one message."
            + " Attach fewer of them to each message.";

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private final SecurityInfoManager securityInfoManager;
    private final DemographicManager demographicManager;
    private final MsgPdfAttachmentResolver resolver;
    private final RouteRenderer routeRenderer;
    private final PdfConverter pdfConverter;
    private final EncounterPrinter encounterPrinter;
    private final ChartNotesAudit chartNotesAudit;

    public MsgAttachPDFController() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(DemographicManager.class),
                new MsgPdfAttachmentResolver(SpringUtils.getBean(EChartDao.class)),
                (req, res, route) -> new FormTransportContainer(res, new IncludedViewRequest(req, route), route).getHTML(),
                new PdfConverter() {
                    @Override
                    public void streamPdf(HttpServletRequest req, HttpServletResponse res, String html) {
                        Doc2PDF.parseString2PDF(req, res, html);
                    }

                    @Override
                    public String toBase64Pdf(HttpServletRequest req, HttpServletResponse res, String html) {
                        return Doc2PDF.parseString2Bin(req, res, html);
                    }
                },
                MsgEncounterPdfComposer::composeWithChartServices,
                MsgEncounterPdfComposer::recordDisclosed);
    }

    MsgAttachPDFController(SecurityInfoManager securityInfoManager, DemographicManager demographicManager,
                        MsgPdfAttachmentResolver resolver, RouteRenderer routeRenderer, PdfConverter pdfConverter,
                        EncounterPrinter encounterPrinter, ChartNotesAudit chartNotesAudit) {
        this.securityInfoManager = securityInfoManager;
        this.demographicManager = demographicManager;
        this.resolver = resolver;
        this.routeRenderer = routeRenderer;
        this.pdfConverter = pdfConverter;
        this.encounterPrinter = encounterPrinter;
        this.chartNotesAudit = chartNotesAudit;
    }

    /**
     * Previews one item, or attaches every ticked item.
     *
     * @return {@link #SUCCESS} after attaching (closes the chooser and refreshes compose), or
     *         {@link #NONE} when the response was written here (a PDF preview or an error status)
     * @throws IOException if an error status cannot be written
     * @throws SecurityException if the user lacks {@code _msg} write, access to the patient, or
     *         read on an item's security object
     */
    @RequestMapping(path = "/messenger/Doc2PDF", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/messenger/selfCloseAndRefreshOpener.jsp")
    public String execute() throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", "w", null)) {
            logger.warn("MsgAttachPDFController denied: provider {} lacks _msg write", providerNo(loggedInInfo));
            throw new SecurityException("missing required sec object (_msg)");
        }

        // Preview streams PHI and attach mutates the compose session, so both are POST-only.
        if (!"POST".equals(request.getMethod())) {
            logger.warn("MsgAttachPDFController refused {} from provider {}",
                    LogSafe.sanitize(request.getMethod()), providerNo(loggedInInfo));
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        int demographicNo = parsePositiveInt(demographicNoParam);
        if (demographicNo <= 0) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "A patient is required");
            return NONE;
        }
        if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)) {
            throw new SecurityException("missing required patient access");
        }
        // Negotiated across every Accept-Language preference (English otherwise), as the chooser's
        // labels are: request.getLocale() keeps only the first and would let the stored titles
        // fall back to the server locale instead.
        ResourceBundle labels = MsgPdfAttachmentResolver.labels(LocaleUtils.resolveBundleLocale(request));

        if (isPreview) {
            return preview(loggedInInfo, demographicNo, labels);
        }
        return attach(loggedInInfo, demographicNo, labels);
    }

    /**
     * The patient's display name for the demographic item's title. Looked up only for that item
     * and only after its own privilege check: {@link DemographicManager#getDemographic} enforces
     * {@code _demographic} read, which a user attaching only prescriptions or the encounter need
     * not hold.
     *
     * @return the name, or {@code null} when the patient does not exist
     */
    private String patientName(LoggedInInfo loggedInInfo, int demographicNo) {
        Demographic demographic = demographicManager.getDemographic(loggedInInfo, String.valueOf(demographicNo));
        return demographic == null ? null : demographic.getLastName() + ", " + demographic.getFirstName();
    }

    private String preview(LoggedInInfo loggedInInfo, int demographicNo, ResourceBundle labels)
            throws IOException {
        Optional<Item> item = Item.fromKey(previewItem);
        if (item.isEmpty()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Unknown attachment item");
            return NONE;
        }
        // Authorize before resolving: resolving the encounter item looks the chart up, and a
        // caller without _eChart read must not learn from the response whether one exists.
        requireItemPrivilege(loggedInInfo, item.get(), demographicNo);
        String patientName = "";
        if (item.get() == Item.DEMOGRAPHIC) {
            patientName = patientName(loggedInInfo, demographicNo);
            if (patientName == null) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND, "Patient not found");
                return NONE;
            }
        }
        Optional<Attachment> attachment = resolver.resolve(item.get(), demographicNo, patientName, labels);
        if (attachment.isEmpty()) {
            return attachmentUnavailable();
        }
        if (item.get().printsOwnPdf()) {
            // A preview must fit the same record as attaching the chart notes by themselves.
            long budget = chartNotesByteBudget(List.of(attachment.get()), new String[1], 0);
            byte[] pdf;
            try {
                pdf = printOwnPdf(attachment.get(), demographicNo, loggedInInfo, budget);
            } catch (MsgEncounterPdfComposer.PrintTooLargeException tooLarge) {
                // Nothing has been shown, so nothing is audited. Sizes only.
                logger.warn("Refused a chart notes preview: the print passed the {} bytes a message can carry", budget);
                response.sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, PDFS_TOO_LARGE);
                return NONE;
            } catch (CdsLegacyProjectionException unsupported) {
                response.sendError(HttpServletResponse.SC_CONFLICT, unsupported.getMessage());
                return NONE;
            }
            if (pdf == null) {
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "PDF generation failed");
                return NONE;
            }
            // The full chart print reaches the browser, so it is audited as the chart's own Print is: before the
            // first byte, strictly. If it cannot be recorded it throws, and nothing is sent.
            chartNotesAudit.record(loggedInInfo, demographicNo, true);
            pdfConverter.streamPdfBytes(response, pdf);
            return NONE;
        }
        String html = render(attachment.get(), demographicNo, loggedInInfo);
        if (html == null) {
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "PDF generation failed");
            return NONE;
        }
        pdfConverter.streamPdf(request, response, html);
        return NONE;
    }

    private String attach(LoggedInInfo loggedInInfo, int demographicNo, ResourceBundle labels)
            throws IOException {
        if (!MsgAttachmentStaging.isKey(attachmentKey)) {
            // The chooser is opened from a compose window and posts that window's key; without one
            // there is no message to attach to.
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "No message is being composed");
            return NONE;
        }

        // Resolve and authorize every ticked item before staging anything, so a refusal leaves
        // the message's existing attachments as they were. Unknown keys are ignored, duplicates
        // collapse, and items render in the chooser's order.
        Set<Item> selected = EnumSet.noneOf(Item.class);
        if (items != null) {
            for (String key : items) {
                Item.fromKey(key).ifPresent(selected::add);
            }
        }
        for (Item item : selected) {
            requireItemPrivilege(loggedInInfo, item, demographicNo);
        }
        String patientName = "";
        if (selected.contains(Item.DEMOGRAPHIC)) {
            patientName = patientName(loggedInInfo, demographicNo);
            if (patientName == null) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND, "Patient not found");
                return NONE;
            }
        }

        // Resolve every item, then render, and only then replace the set, so a failure part-way through
        // (an exception from a lookup, say) leaves the message's existing attachments as they were.
        List<Item> order = new ArrayList<>(selected);
        List<Attachment> attachments = new ArrayList<>();
        for (Item item : order) {
            Optional<Attachment> attachment = resolver.resolve(item, demographicNo, patientName, labels);
            if (attachment.isEmpty()) {
                // A stale chooser must not silently remove an item the sender explicitly selected.
                return attachmentUnavailable();
            }
            attachments.add(attachment.get());
        }
        // The routed items are rendered first, so the chart print, the one item that can be as large as
        // the whole chart, knows how much of the message is left for it: its finished PDF is refused before
        // it is read into memory, copied or Base64-encoded (#6161 review). The print still renders and merges
        // on disk first, as the chart's own Print does. The stored order stays the chooser's.
        String[] pdfs = new String[order.size()];
        int chartIndex = -1;
        for (int i = 0; i < order.size(); i++) {
            if (order.get(i).printsOwnPdf()) {
                chartIndex = i;
            } else {
                String html = render(attachments.get(i), demographicNo, loggedInInfo);
                pdfs[i] = html == null ? null : pdfConverter.toBase64Pdf(request, response, html);
            }
        }
        boolean chartNotesPrinted = false;
        if (chartIndex >= 0) {
            long budget = chartNotesByteBudget(attachments, pdfs, chartIndex);
            byte[] printed;
            try {
                printed = printOwnPdf(attachments.get(chartIndex), demographicNo, loggedInInfo, budget);
            } catch (CdsLegacyProjectionException unsupported) {
                // Nothing staged yet: the message keeps the attachments it had.
                response.sendError(HttpServletResponse.SC_CONFLICT, unsupported.getMessage());
                return NONE;
            } catch (MsgEncounterPdfComposer.PrintTooLargeException tooLarge) {
                // Refused before it was read into memory, copied or encoded. Nothing is staged and
                // nothing has left the chart, so nothing is audited. Sizes only.
                logger.warn("Refused chart notes for a message: the print passed the {} bytes left of {}",
                        budget, MessageTbl.PDF_ATTACHMENT_MAX_BYTES);
                response.sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, PDFS_TOO_LARGE);
                return NONE;
            }
            pdfs[chartIndex] = printed == null ? null : Base64.getEncoder().encodeToString(printed);
            chartNotesPrinted = printed != null;
        }

        // Attach replaces this message's chart-PDF set with exactly what is ticked now (ticking
        // nothing clears it). Only the PDFs: transferred chart items attached another way stay.
        // The records are built in the stored format by a scratch MsgSessionBean; its counter
        // numbers each entry's FILE_ID (0, 1, ...), which the recipient's viewer uses to tell the
        // stored PDFs apart.
        MsgSessionBean records = new MsgSessionBean();
        for (int i = 0; i < attachments.size(); i++) {
            appendPdfRecord(records, i, pdfs[i], attachments.get(i).title());
        }
        String stored = records.getPDFAttachment();
        if (!MsgMessageData.pdfAttachmentFits(stored)) {
            // The column cuts a longer text off without a word and the last PDF would arrive in two. Nothing is
            // staged, so what was attached before stays; only sizes are logged.
            logger.warn("Refused chart PDFs of {} bytes: a message holds {}", stored.length(),
                    MessageTbl.PDF_ATTACHMENT_MAX_BYTES);
            response.sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, PDFS_TOO_LARGE);
            return NONE;
        }
        if (chartNotesPrinted) {
            // The chart notes leave the chart here. Strict: if this cannot be recorded it throws, and
            // nothing is staged.
            chartNotesAudit.record(loggedInInfo, demographicNo, false);
        }
        MsgAttachmentStaging.stagePdfs(request.getSession(), attachmentKey, demographicNo, stored);
        return SUCCESS;
    }

    /** The chart's decoded PDF budget after the quoted record frames and the other payloads. */
    private static long chartNotesByteBudget(List<Attachment> attachments, String[] pdfs, int chartIndex) {
        MsgSessionBean frames = new MsgSessionBean();
        long payloadBytes = -1; // Remove the placeholder for the chart notes' payload.
        for (int i = 0; i < attachments.size(); i++) {
            String pdf = pdfs[i];
            boolean hasPayload = pdf != null && !pdf.isEmpty();
            appendPdfRecord(frames, i, i == chartIndex || hasPayload ? "A" : "", attachments.get(i).title());
            if (hasPayload) {
                // Base64 only contains ASCII and needs no quoting. Count it without copying it.
                payloadBytes += pdf.length() - 1;
            }
        }
        long available = MessageTbl.PDF_ATTACHMENT_MAX_BYTES
                - MsgMessageData.pdfAttachmentStorageBytes(frames.getPDFAttachment()) - payloadBytes;
        return Math.max(0, available) / 4 * 3;
    }

    private static void appendPdfRecord(MsgSessionBean records, int index, String pdf, String title) {
        records.setCurrentAttachmentCount(index);
        // A failed render still has a BAD record with an empty <CONTENT> for the sender to see.
        records.setAppendPDFAttachment(pdf == null ? "" : pdf, title);
    }

    private String attachmentUnavailable() throws IOException {
        request.setAttribute("carlosMessengerAttachmentUnavailable", true);
        response.sendError(HttpServletResponse.SC_BAD_REQUEST);
        return NONE;
    }

    /**
     * Read on the item's module, both globally and for this patient (a patient-specific
     * restriction on, say, {@code _rx} must refuse the item here rather than surface as a failed
     * render once the included gate redirects).
     */
    private void requireItemPrivilege(LoggedInInfo loggedInInfo, Item item, int demographicNo) {
        for (String object : item.securityObjects()) {
            if (!canRead(securityInfoManager, loggedInInfo, object, demographicNo)) {
                throw new SecurityException("missing required sec object (" + object + ")");
            }
        }
    }

    /**
     * Whether the user may read one chart item for one patient: read on each of the item's security
     * objects, both globally and for this patient. The chooser page uses the same rule to decide
     * which rows it offers (and whether it may even look up the encounter), so it never shows an
     * item, or metadata about one, that this action would refuse.
     *
     * @param securityInfoManager the privilege service
     * @param loggedInInfo the acting user
     * @param item the chart item
     * @param demographicNo the patient
     * @return {@code true} when both the global and the patient-specific read check pass
     */
    public static boolean canReadItem(SecurityInfoManager securityInfoManager, LoggedInInfo loggedInInfo,
                                      Item item, int demographicNo) {
        return item.securityObjects().stream()
                .allMatch(object -> canRead(securityInfoManager, loggedInInfo, object, demographicNo));
    }

    private static boolean canRead(SecurityInfoManager securityInfoManager, LoggedInInfo loggedInInfo,
                                   String object, int demographicNo) {
        return securityInfoManager.hasPrivilege(loggedInInfo, object, SecurityInfoManager.READ, null)
                && securityInfoManager.hasPrivilege(loggedInInfo, object, SecurityInfoManager.READ, demographicNo);
    }

    /**
     * Prints the chart notes (the item that makes its own PDF) for an authorized patient.
     *
     * @return the PDF, or {@code null} if it did not print
     * @throws CdsLegacyProjectionException if the chart print cannot show this patient's record
     * @throws SecurityException if the chart print refuses this user
     */
    private byte[] printOwnPdf(Attachment attachment, int demographicNo, LoggedInInfo loggedInInfo, long maxBytes)
            throws MsgEncounterPdfComposer.PrintTooLargeException {
        try {
            byte[] pdf = encounterPrinter.print(request, loggedInInfo, demographicNo, maxBytes);
            return pdf == null || pdf.length == 0 ? null : pdf;
        } catch (MsgEncounterPdfComposer.PrintTooLargeException tooLarge) {
            // Too large is a refusal the caller answers with 413, not a failed render.
            throw tooLarge;
        } catch (CdsLegacyProjectionException unsupported) {
            throw unsupported;
        } catch (SecurityException refused) {
            // The print refused (a chart context that is not this user's): a refusal, not a failure.
            throw refused;
        } catch (IOException | RuntimeException e) {
            // OpenPDF's DocumentException is a RuntimeException.
            // No PHI: the item kind and the exception's class only, never its message or the patient.
            logger.error("Could not print Messenger PDF attachment item {} ({})", attachment.item().key(),
                    e.getClass().getName());
            return null;
        }
    }

    /**
     * Includes the item's route and returns its HTML, or {@code null} if it did not render.
     * The route never comes from the request: it is built by {@link MsgPdfAttachmentResolver}
     * from an item key and the validated patient number.
     */
    private String render(Attachment attachment, int demographicNo, LoggedInInfo loggedInInfo) {
        try {
            if (attachment.item() == Item.PRESCRIPTIONS) {
                // The drug-profile page reads this patient's Rx session bean; make sure the
                // session holds one for THIS patient (#3875), as the chooser page also does.
                RxSessionBeanResolver.ensure(request, demographicNo, loggedInInfo.getLoggedInProviderNo());
            }
            return routeRenderer.render(request, response, attachment.route());
        } catch (ServletException | IOException | RuntimeException e) {
            // No PHI: the item kind only, never the rendered content or the patient.
            logger.error("Could not render Messenger PDF attachment item {}", attachment.item().key(), e);
            return null;
        }
    }

    /**
     * Presents the include to the item's route as a plain GET of that route: the method reads
     * {@code GET} and the only parameters visible are the route's own query parameters. The
     * item pages are read-only views behind GET-only gates (the encounter print's
     * {@code ViewClinicalController} refuses anything else, because some gated JSPs act on a
     * self-POST); without this the outer POST would be refused with 405, and this action's own
     * parameters would leak into the included page.
     *
     * <p>The parameters are parsed from the route here rather than left to the container's
     * include merge: Tomcat inserts its include wrapper beneath application wrappers, so this
     * wrapper is what the included page actually reads.</p>
     */
    static final class IncludedViewRequest extends HttpServletRequestWrapper {
        private final Map<String, String[]> parameters;

        IncludedViewRequest(HttpServletRequest request, String route) {
            super(request);
            this.parameters = Collections.unmodifiableMap(queryParameters(route));
        }

        private static Map<String, String[]> queryParameters(String route) {
            Map<String, java.util.List<String>> collected = new java.util.LinkedHashMap<>();
            int query = route == null ? -1 : route.indexOf('?');
            if (query >= 0) {
                for (String pair : route.substring(query + 1).split("&")) {
                    if (pair.isEmpty()) {
                        continue;
                    }
                    int eq = pair.indexOf('=');
                    String name = URLDecoder.decode(eq < 0 ? pair : pair.substring(0, eq), StandardCharsets.UTF_8);
                    String value = eq < 0 ? "" : URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
                    collected.computeIfAbsent(name, key -> new java.util.ArrayList<>()).add(value);
                }
            }
            Map<String, String[]> result = new java.util.LinkedHashMap<>();
            collected.forEach((name, values) -> result.put(name, values.toArray(new String[0])));
            return result;
        }

        @Override
        public String getMethod() {
            return "GET";
        }

        @Override
        public String getParameter(String name) {
            String[] values = parameters.get(name);
            return values == null || values.length == 0 ? null : values[0];
        }

        @Override
        public Map<String, String[]> getParameterMap() {
            return parameters;
        }

        @Override
        public Enumeration<String> getParameterNames() {
            return Collections.enumeration(parameters.keySet());
        }

        @Override
        public String[] getParameterValues(String name) {
            String[] values = parameters.get(name);
            return values == null ? null : values.clone();
        }
    }

    /** The acting provider's number for a security log line, sanitized; "unknown" without a session. */
    private static String providerNo(LoggedInInfo loggedInInfo) {
        return loggedInInfo == null ? "unknown" : LogSafe.sanitize(loggedInInfo.getLoggedInProviderNo());
    }

    private static int parsePositiveInt(String value) {
        if (value == null) {
            return 0;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            return Math.max(parsed, 0);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private String demographicNoParam;
    @FormField
    private String attachmentKey;
    private String[] items;
    @FormField
    private String previewItem;
    @FormField
    private boolean isPreview = false;

    public String getDemographic_no() {
        return demographicNoParam;
    }

    /** @param demographicNo the patient whose chart items are rendered */
    public void setDemographic_no(@FormField String demographicNo) {
        this.demographicNoParam = demographicNo;
    }

    public String getAttachmentKey() {
        return attachmentKey;
    }

    /** @param attachmentKey the key of the compose window the PDFs are attached to */
    public void setAttachmentKey(String attachmentKey) {
        this.attachmentKey = attachmentKey;
    }

    public String[] getItem() {
        return items == null ? null : items.clone();
    }

    /** @param items keys of the ticked items ({@link Item#key()}) to attach */
    public void setItem(@FormField String[] items) {
        this.items = items == null ? null : items.clone();
    }

    public String getPreviewItem() {
        return previewItem;
    }

    /** @param previewItem key of the single item to preview */
    public void setPreviewItem(String previewItem) {
        this.previewItem = previewItem;
    }

    public boolean isPreview() {
        return isPreview;
    }

    /** @param preview {@code true} to stream one item back instead of attaching */
    public void setIsPreview(boolean preview) {
        isPreview = preview;
    }
}
