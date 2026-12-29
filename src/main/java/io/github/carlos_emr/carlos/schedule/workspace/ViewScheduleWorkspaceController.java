/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.locks.Lock;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.util.WebUtils;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.SiteChoice;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * {@code GET}/{@code HEAD /schedule/workspace}: the Schedule Workspace page.
 *
 * <p>The page runs under its own Content-Security-Policy, which browsers apply together with the
 * baseline policy every response carries: script files only from CARLOS itself, no inline script
 * without this response's nonce (which the shared CSRF bootstrap and logout broadcast copy onto the
 * files they link) and no script in an attribute, style sheets only from CARLOS, and no connection to
 * any other origin. The page and every JSON answer behind it are {@code no-store}.</p>
 *
 * <p>A {@code site} parameter selects the clinic as the legacy month view does: only a site this
 * login is offered is remembered; any other value means all clinics.</p>
 *
 * @since 2026-12-21
 */
@PageController
public class ViewScheduleWorkspaceController extends PageSupport {

    /** The request attribute {@code csrf-token.jspf} and {@code LogoutBroadcastFilter} read the nonce from. */
    static final String NONCE_ATTRIBUTE = "cspNonce";
    /** The request attribute the JSP reads the page from. */
    static final String PAGE_ATTRIBUTE = "schedulePage";
    static final String SITE_SELECTED = "site_selected";
    /**
     * The session attribute the legacy booking pages read the schedule's program from
     * ({@code addappointment.jsp}, the add-record and group-record pages, repeat booking,
     * {@code AppointmentAddRecordController}). The legacy day sheet sets it to {@code "0"} each time
     * it is drawn, and those pages parse it without a null check, so a login that opens only the
     * workspace needs it set here before it opens one of them.
     */
    static final String PROGRAM_VIEW = "programId_oscarView";
    /** The program every schedule view uses: none (the legacy day sheet's constant). */
    static final String NO_PROGRAM = "0";
    /**
     * The session attribute holding every active provider's name by number, which the document, day
     * sheet report, master record and billing pages read and only the legacy day sheet fills
     * ({@code appointmentprovideradminday.jsp}). Those pages show blank names without it, and the
     * document pages failed outright, so this page fills it too.
     */
    static final String PROVIDER_NAMES = "providerBean";
    private static final int NONCE_BYTES = 18;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final transient ScheduleWorkspaceRequestValidator validator;
    private final transient ScheduleWorkspaceViewModelAssembler assembler;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient SiteDao siteDao;
    private final transient ScheduleViewContextLoader viewContextLoader;
    private final transient ProviderDao providerDao;
    private final boolean multisites;

    /**
     * Creates the action; Struts asks Spring for a new one per request. Whether sites apply comes
     * from the {@code multisites} property.
     *
     * @param validator           checks the page request and the caller's read privileges
     * @param assembler           builds the page's view model
     * @param securityInfoManager decides which sites this login is offered
     * @param siteDao             reads the sites
     * @param viewContextLoader   the session's site and schedule view, read as one snapshot
     * @param providerDao         reads the provider names other pages take from the session
     */
    @Autowired
    public ViewScheduleWorkspaceController(ScheduleWorkspaceRequestValidator validator,
                                       ScheduleWorkspaceViewModelAssembler assembler,
                                       SecurityInfoManager securityInfoManager, SiteDao siteDao,
                                       ScheduleViewContextLoader viewContextLoader, ProviderDao providerDao) {
        this(validator, assembler, securityInfoManager, siteDao, viewContextLoader, providerDao,
                IsPropertiesOn.isMultisitesEnable());
    }

    ViewScheduleWorkspaceController(ScheduleWorkspaceRequestValidator validator,
                                ScheduleWorkspaceViewModelAssembler assembler,
                                SecurityInfoManager securityInfoManager, SiteDao siteDao,
                                ScheduleViewContextLoader viewContextLoader, ProviderDao providerDao,
                                boolean multisites) {
        this.validator = validator;
        this.assembler = assembler;
        this.securityInfoManager = securityInfoManager;
        this.siteDao = siteDao;
        this.viewContextLoader = viewContextLoader;
        this.providerDao = providerDao;
        this.multisites = multisites;
    }

    /**
     * Validates the request, remembers an offered site, sets the schedule program the legacy
     * booking pages read ({@link #PROGRAM_VIEW}), and forwards to the page under its own
     * Content-Security-Policy.
     *
     * @return {@link #SUCCESS} to render the page, or {@link #NONE} when an error status was written
     * @throws SecurityException without a session, a required read privilege, or access to the
     *                           provider the request names
     * @throws IOException       if writing an error status fails
     */
    @RequestMapping(path = "/schedule/workspace", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/schedule/workspace.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        Optional<ScheduleWorkspaceRequest> validated = validator.validatePage(request, response);
        if (validated.isEmpty()) {
            return NONE;
        }
        ScheduleWorkspaceRequest page = validated.get();
        HttpSession session = request.getSession(false);
        if (session == null) {
            // Ended since the validator read the login from it; never start a new one here.
            throw new SecurityException("missing session");
        }
        // A HEAD asks what a GET would answer and changes nothing.
        boolean remember = !"HEAD".equals(request.getMethod());
        // Counted before the site is read: a choice made between the two is a later one as well.
        int choicesBefore = ScheduleViewContextLoader.siteChoices(session);
        ScheduleRangeComposer.ViewContext view = viewContextLoader.load(request, page.providerNo());
        String siteBefore = view.rememberedSite();
        String site = request.getParameter("site");
        boolean siteChosen = site != null && multisites;
        if (siteChosen) {
            List<Site> offered = SiteChoice.offeredSites(siteDao, page.providerNo(),
                    SiteChoice.hasAccessPrivacy(securityInfoManager, page.loggedInInfo()));
            view = view.withRememberedSite(SiteChoice.offeredOrNull(site, offered));
        }
        String contextPath = request.getContextPath();
        // Built with the chosen site; a page refused for it (a provider that site does not offer)
        // throws here and leaves the session's site as it was.
        ScheduleWorkspaceViewModel model = assembler.assemble(page, view,
                new ScheduleWorkspaceViewModelAssembler.PageContext(contextPath,
                        ScheduleViewRoute.legacyUrl(contextPath, request, page.start()), session.getCreationTime()));
        if (siteChosen && remember) {
            rememberSite(session, view.rememberedSite(), siteBefore, choicesBefore);
        }
        // A constant, as the legacy day sheet writes it: the booking form this page opens reads it.
        if (remember) {
            session.setAttribute(PROGRAM_VIEW, NO_PROGRAM);
            rememberProviderNames(session);
            // The workspace is open again: the schedule links lead here once more.
            session.removeAttribute(ScheduleViewRoute.LEGACY_CHOICE);
        }

        String nonce = nonce();
        request.setAttribute(NONCE_ATTRIBUTE, nonce);
        request.setAttribute(PAGE_ATTRIBUTE, model);
        response.addHeader("Content-Security-Policy", policy(nonce));
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        return SUCCESS;
    }

    /**
     * Stores the page's site, but only over the choice this request read: a site or group chosen since then
     * ({@link ScheduleWorkspaceContextController}) stands, with the site it was checked against. The count shows
     * a choice that left the site as it was; the site itself shows one a legacy page stored, which does not
     * count.
     */
    private static void rememberSite(HttpSession session, String site, String siteBefore, int choicesBefore) {
        Lock writeLock = ScheduleViewContextLoader.contextLock(session).writeLock();
        writeLock.lock();
        try {
            synchronized (WebUtils.getSessionMutex(session)) {
                if (ScheduleViewContextLoader.siteChoices(session) == choicesBefore
                        && Objects.equals(session.getAttribute(SITE_SELECTED), siteBefore)) {
                    ScheduleViewContextLoader.rememberSite(session, site);
                }
            }
        } finally {
            writeLock.unlock();
        }
    }

    /** Fills {@link #PROVIDER_NAMES} once per session, as the legacy day sheet does. */
    private void rememberProviderNames(HttpSession session) {
        if (session.getAttribute(PROVIDER_NAMES) instanceof Properties names && !names.isEmpty()) {
            return;
        }
        Properties names = new Properties();
        for (Provider provider : providerDao.getActiveProviders()) {
            names.setProperty(provider.getProviderNo(), provider.getFormattedName());
        }
        session.setAttribute(PROVIDER_NAMES, names); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- the clinic's own provider names, nothing from the request
    }

    /**
     * The page's policy. FullCalendar positions events with {@code style} attributes, so those are
     * allowed; {@code <style>} elements and inline script are not.
     *
     * @param nonce this response's nonce
     * @return the {@code Content-Security-Policy} value
     */
    static String policy(String nonce) {
        return "script-src 'self' 'nonce-" + nonce + "'; script-src-attr 'none'; style-src-elem 'self'; "
                + "style-src-attr 'unsafe-inline'; connect-src 'self'; img-src 'self' data:; font-src 'self'";
    }

    /** @return a fresh nonce: 144 random bits, Base64 URL-safe without padding */
    static String nonce() {
        byte[] bytes = new byte[NONCE_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
