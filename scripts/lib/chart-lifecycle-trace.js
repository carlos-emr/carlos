/* Private diagnostic for the disposable rapid-save case. */
const fs = require('node:fs');
const { performance } = require('node:perf_hooks');

const ROUTES = new Set([
  'CaseManagementEntry', 'CaseManagementView', 'status/SessionHeartbeat',
  'encounter/displayConsultation', 'encounter/displayForms', 'encounter/displayEForms',
  'encounter/displayDisease', 'encounter/displayAllergy', 'encounter/displayRx',
  'encounter/displayIssues', 'encounter/displayResolvedIssues',
  'encounter/displayDecisionSupportAlerts', 'encounter/displayEpisodes', 'encounter/displayPregnancies',
  'encounter/displayPrevention',
]);
const METHODS = new Set(['GET', 'POST']);
const TYPES = new Set(['xhr', 'fetch', 'ping']);
const ACTIONS = new Set(['edit', 'save', 'saveAndExit', 'issueList', 'viewNotesOpt', 'FamHistory', 'OMeds', 'RiskFactors']);
const NETWORK_ERRORS = new Set(['net::ERR_FAILED', 'net::ERR_ABORTED', 'net::ERR_CONNECTION_RESET',
  'net::ERR_CONNECTION_REFUSED', 'net::ERR_TIMED_OUT']);

function createChartLifecycleTrace(output) {
  fs.writeFileSync(output, '', { flag: 'wx', mode: 0o600 });
  const started = performance.now();
  const pages = new WeakMap();
  const requests = new WeakMap();
  let nextPage = 0;
  let nextRequest = 0;
  let phase = 'bootstrap';
  let variant = 0;

  function write(event, values) {
    fs.appendFileSync(output, JSON.stringify({ ms: Math.round(performance.now() - started),
      phase, variant, event, ...values }) + '\n', { encoding: 'utf8' });
  }

  function pageState(page) {
    if (pages.has(page)) return pages.get(page);
    const state = { ordinal: ++nextPage, document: 0, navigating: false, closeBegan: false, closed: false };
    pages.set(page, state);
    page.on('framenavigated', frame => {
      if (frame !== page.mainFrame()) return;
      if (state.document && !state.navigating) return;
      state.document++;
      state.navigating = false;
      write('document', { page: state.ordinal, document: state.document });
    });
    page.on('close', () => {
      state.closed = true;
      write('closed', { page: state.ordinal, document: state.document, closeBegan: state.closeBegan });
    });
    return state;
  }

  function annotate(event, request, outcome = {}) {
    const observed = requests.get(request);
    if (!observed) return;
    const { state, ...issued } = observed;
    write(event, { ...issued, currentDocument: state.document, navigating: state.navigating,
      closeBegan: state.closeBegan, closed: state.closed, ...outcome });
  }

  return {
    attach(context, origin) {
      context.on('page', pageState);
      context.on('request', request => {
        const url = new URL(request.url());
        const route = url.pathname.replace(/^\/carlos\//, '');
        const method = request.method();
        const type = request.resourceType();
        if (url.origin !== origin) return;
        let frame;
        try { frame = request.frame(); } catch { return; }
        const page = frame.page();
        const state = pageState(page);
        if (request.isNavigationRequest() && frame === page.mainFrame()) {
          state.navigating = true;
          write('navigation-begin', { page: state.ordinal, document: state.document });
        }
        if (!ROUTES.has(route) || !METHODS.has(method) || !TYPES.has(type)) return;
        // Only emit an approved action name. The request body is never retained.
        const form = new URLSearchParams(request.postData() || '');
        const methodValue = form.get('method');
        const command = form.get('cmd');
        const action = ACTIONS.has(command) ? command : ACTIONS.has(methodValue) ? methodValue : null;
        const issued = { request: ++nextRequest, page: state.ordinal, originDocument: state.document, mainFrame: frame === page.mainFrame(),
          issuedPhase: phase, issuedVariant: variant, route, method, type, action };
        requests.set(request, { ...issued, state });
        write('request', issued);
      });
      context.on('response', response => annotate('headers', response.request(), { status: response.status() }));
      context.on('requestfinished', request => annotate('request-finished', request));
      context.on('requestfailed', request => {
        const reason = request.failure()?.errorText;
        annotate('request-failed', request, { error: NETWORK_ERRORS.has(reason) ? reason : 'other' });
      });
    },
    variant(signed) {
      variant++;
      phase = 'variant-start';
      write('phase', { signed });
    },
    phase(name, page, values = {}) {
      phase = name;
      const state = page ? pageState(page) : null;
      if (state && (name === 'old-close-begin' || name === 'reopened-close-begin')) state.closeBegan = true;
      write('phase', { ...(state ? { page: state.ordinal, document: state.document } : {}), ...values });
    },
    async snapshot(name, page, patient, noteId = null) {
      const state = pageState(page);
      const snapshot = await page.evaluate(({ patient, noteId }) => {
        const panel = document.getElementById('encMainDiv');
        const card = noteId && document.getElementById('n' + noteId);
        const navbar = window.carlosNavbarLoadState;
        const statuses = ['loading', 'loaded', 'error'];
        const navbarModules = Object.fromEntries(['FamHistory', 'OMeds', 'RiskFactors'].map(name => {
          const status = navbar?.modules?.[name]?.status;
          return [name, statuses.includes(status) ? status : null];
        }));
        return {
          panelPresent: Boolean(panel), panelPatientMatches: panel?.getAttribute('data-chart-patient') === patient,
          noteCards: panel ? [...panel.querySelectorAll('[id^="n"]')].filter(node => /^n\d+$/.test(node.id)).length : 0,
          ownedCardPresent: Boolean(card && panel?.contains(card)),
          ownedCardVisible: Boolean(card && panel?.contains(card) && card.getClientRects().length &&
            getComputedStyle(card).visibility === 'visible'),
          navbarPending: Number.isInteger(navbar?.pending) ? navbar.pending : null,
          navbarFailed: Array.isArray(navbar?.failed) ? navbar.failed.length : null,
          navbarGeneration: Number.isInteger(navbar?.generation) ? navbar.generation : null,
          navbarModules,
        };
      }, { patient: String(patient), noteId }).catch(() => ({ unavailable: true }));
      write(name, { page: state.ordinal, document: state.document, ...snapshot });
    },
  };
}

module.exports = { createChartLifecycleTrace };
