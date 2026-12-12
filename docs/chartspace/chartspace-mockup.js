(function () {
  'use strict';

  /* The page has one light look, like the legacy page; keep Bootstrap's components light too. */
  document.documentElement.setAttribute('data-bs-theme', 'light');

  /* ------------------------------------------------------------------ *
   * 1. Box registry: what exists. Adding a box is one entry here plus a
   *    loader on the server; layouts only ever refer to these ids.
   * ------------------------------------------------------------------ */
  var REGISTRY = [
    { id: 'familyDoctor', title: 'Family Doctor', add: 'Add a family doctor' },
    { id: 'preventions', title: 'Preventions', add: 'Add a prevention', dot: true },
    { id: 'ticklers', title: 'Tickler', add: 'Add a tickler' },
    { id: 'messenger', title: 'Messenger', add: 'Write a message' },
    { id: 'documents', title: 'Documents', add: 'Upload a document', sorts: true },
    { id: 'labs', title: 'Lab Result', add: 'Open the lab requisition' },
    { id: 'hrm', title: 'HRM Documents', add: 'Open HRM' },
    { id: 'measurements', title: 'Measurements', add: 'Add measurements' },
    { id: 'consultations', title: 'Consultations', add: 'Request a consultation' },
    { id: 'forms', title: 'Forms', add: 'Open a form' },
    { id: 'eforms', title: 'eForms', add: 'Open an eForm' },
    { id: 'socialHistory', title: 'Social History', add: 'Add social history', color: 'cpp', plain: true },
    { id: 'medicalHistory', title: 'Medical History', add: 'Add medical history', color: 'cpp', plain: true },
    { id: 'concerns', title: 'Ongoing Concerns', add: 'Add an ongoing concern', color: 'cpp', plain: true },
    { id: 'reminders', title: 'Reminders', add: 'Add a reminder', color: 'cpp', plain: true },
    { id: 'diseaseRegistry', title: 'Disease Registry', add: 'Add to the disease registry' },
    { id: 'familyHistory', title: 'Family History', add: 'Add family history' },
    { id: 'allergies', title: 'Allergies', add: 'Add an allergy' },
    { id: 'medications', title: 'Medications', add: 'Open Rx' },
    { id: 'otherMeds', title: 'Other Meds', add: 'Add other meds' },
    { id: 'riskFactors', title: 'Risk Factors', add: 'Add a risk factor' },
    { id: 'unresolvedIssues', title: 'Unresolved Issues', add: 'Add an issue' },
    { id: 'resolvedIssues', title: 'Resolved Issues', add: 'Add an issue' },
    { id: 'dsAlerts', title: 'Decision Support Alerts', add: 'Open decision support' },
    { id: 'careTeam', title: 'Health Care Team', add: 'Add a team member' },
    /* Cardiology test boxes. Each reads one measurement type and shows only the most recent
       result, one finding per row. No result of that type: the box is empty and follows the
       clinic's empty-box rule. */
    { id: 'ecg', title: 'ECG', kind: 'latest', mtype: 'ECG', add: 'Add an ECG result' },
    { id: 'echo', title: 'Echocardiogram', kind: 'latest', mtype: 'ECHO', add: 'Add an echocardiogram result' },
    { id: 'est', title: 'Exercise Stress Test', kind: 'latest', mtype: 'EST', add: 'Add an exercise stress test result' },
    { id: 'secho', title: 'Stress Echo', kind: 'latest', mtype: 'SECHO', add: 'Add a stress echo result' },
    { id: 'holter', title: 'Holter Monitor', kind: 'latest', mtype: 'HOLT', add: 'Add a Holter result' },
    { id: 'angio', title: 'Angiogram', kind: 'latest', mtype: 'ANGIO', add: 'Add an angiogram result' },
    /* Other cardiac findings: every cardiac result that has no box of its own (calcium score, carotid
       doppler, ABI, cardiac MRI...), newest first. Which measurement types count is a clinic list. */
    { id: 'otherCardiac', title: 'Other Cardiac Findings', kind: 'findings', mtypes: ['CAC', 'CAROT', 'ABI', 'CMRI', 'MIBI'], add: 'Add a cardiac finding' }
  ];
  var CARDIAC_TESTS = ['ecg', 'echo', 'est', 'secho', 'holter', 'angio', 'otherCardiac'];
  function allOff(ids) { var m = {}; ids.forEach(function (id) { m[id] = 'off'; }); return m; }
  function merge(a, b) { var m = {}; [a, b].forEach(function (o) { Object.keys(o).forEach(function (k) { m[k] = o[k]; }); }); return m; }
  var BUILTIN = {};
  REGISTRY.forEach(function (b) { BUILTIN[b.id] = b; });

  /* ------------------------------------------------------------------ *
   * 1b. Widgets. A widget is a type plus settings, so one type makes many
   *     boxes ("Latest result" + ECG, + HOLT, ...). The built-in boxes above
   *     are widgets with fixed settings; a provider's own are stored in the
   *     layout as { id: { type, title, settings } }. Settings are only ever
   *     values from these lists, checked again by the server.
   * ------------------------------------------------------------------ */
  /* Measurement types the clinic has defined (real chart: the measurementType table). */
  var MTYPES = { ECG: 'ECG', ECHO: 'Echocardiogram', EST: 'Exercise stress test', SECHO: 'Stress echo', HOLT: 'Holter monitor',
    ANGIO: 'Angiogram', CAC: 'Coronary calcium score', CAROT: 'Carotid doppler', ABI: 'Ankle-brachial index', CMRI: 'Cardiac MRI',
    MIBI: 'Nuclear stress test' };
  /* What a Links widget can offer (real chart: the clinic's eForms, reports and calculators). */
  var LINKS = { consultNote: ['Cardiology Consult Note', 'eForm'], echoReq: ['Echo Requisition', 'eForm'], holterReq: ['Holter Requisition', 'eForm'],
    estReq: ['Stress Test Requisition', 'eForm'], chads: ['CHA\u2082DS\u2082-VASc / HAS-BLED', 'calculator'], lipid: ['Lipid Flowsheet', 'flowsheet'],
    testHistory: ['Cardiac Test History', 'report'], referralLetter: ['Letter to Referring Doctor', 'eForm'] };
  /* Stand-ins for Ocean's toolbar, which the real page loads from the clinic's Ocean host. */
  var OCEAN_ACTIONS = [['Send an eReferral', 'Ocean', 'Opens Ocean eReferral for this patient'], ['Send a form or questionnaire', 'Ocean', 'Sends an Ocean eForm to the patient'],
    ['Message the patient', 'Ocean', 'Secure patient message through Ocean'], ['Online booking', 'Ocean', 'The patient\'s Ocean booking link']];
  var WIDGET_TYPES = {
    latest: { label: 'Latest result', help: 'The most recent result of one measurement type, one finding per row.' },
    findings: { label: 'Findings', help: 'The latest result of each of several measurement types, newest first.' },
    links: { label: 'Links', help: 'eForms, reports and calculators, one click each. The same for every patient.', tool: true },
    ocean: { label: 'Ocean', help: "Ocean's toolbar, where the clinic's Show Ocean setting is on. One per layout.", tool: true, single: true }
  };
  function has(o, k) { return Object.prototype.hasOwnProperty.call(o, k); }
  /* A stored widget, cleaned: unknown types, unknown settings and empty lists are refused. */
  function cleanWidget(w) {
    if (!w || typeof w !== 'object' || !has(WIDGET_TYPES, w.type)) return null;
    var st = w.settings && typeof w.settings === 'object' ? w.settings : {};
    function pick(list, from) { return (Array.isArray(list) ? list : []).filter(function (k, i, a) { return typeof k === 'string' && has(from, k) && a.indexOf(k) === i; }); }
    var out = { type: w.type, title: '', settings: {} };
    if (w.type === 'latest') { if (typeof st.mtype !== 'string' || !has(MTYPES, st.mtype)) return null; out.settings.mtype = st.mtype; }
    if (w.type === 'findings') { out.settings.mtypes = pick(st.mtypes, MTYPES); if (!out.settings.mtypes.length) return null; }
    if (w.type === 'links') { out.settings.links = pick(st.links, LINKS); if (!out.settings.links.length) return null; }
    out.title = String(w.title || '').replace(/\s+/g, ' ').trim().slice(0, 40) || defaultTitle(out);
    return out;
  }
  function defaultTitle(w) { return w.type === 'latest' ? MTYPES[w.settings.mtype] : WIDGET_TYPES[w.type].label; }
  /* A stored widget as a box definition, the same shape as a built-in one. */
  function widgetDef(id, w) {
    var d = { id: id, title: w.title, kind: w.type, custom: true, color: 'w-' + w.type, tool: !!WIDGET_TYPES[w.type].tool };
    if (w.type === 'latest') { d.mtype = w.settings.mtype; d.add = 'Add a result: ' + MTYPES[d.mtype]; }
    if (w.type === 'findings') { d.mtypes = w.settings.mtypes; d.add = 'Add a finding'; }
    if (w.type === 'links') d.links = w.settings.links;
    return d;
  }
  function defOf(id, cfg) {
    if (has(BUILTIN, id)) return BUILTIN[id];
    cfg = cfg || state.config;
    return cfg && cfg.widgets && has(cfg.widgets, id) ? widgetDef(id, cfg.widgets[id]) : null;
  }
  function allIds(cfg) { return Object.keys(BUILTIN).concat(Object.keys(cfg.widgets || {})); }
  var REGIONS = ['left', 'cpp', 'right'];
  var REGION_LABELS = { left: 'Left', cpp: 'History', right: 'Right' };
  var REGION_HEADINGS = { left: 'Left column', cpp: 'History boxes (centre)', right: 'Right column' };
  /* auto: shown, and an empty box follows the clinic's empty-box rule. always: shown even when empty. */
  /* off: hidden only while empty. A box with data is never hidden silently; it waits in "More boxes". */
  var MODES = { auto: 'Shown', always: 'Always shown', tuck: 'In "More boxes"', off: 'Off (in "More boxes" if it has data)' };

  /* ------------------------------------------------------------------ *
   * 2. Presets: starting points, not the only possible layouts.
   * ------------------------------------------------------------------ */
  var DEFAULT_SETTINGS = {
    expandOnHover: true, fitToScreen: true, emptyBoxes: 'tuck', font: 'arial',
    sizes: { visibleRows: 6, expandRows: 20, rowHeight: 18, leftWidth: 20, rightWidth: 20, expandedWidth: 30, hoverDelay: 250 }
  };
  var DEFAULT_LEFT = ['familyDoctor', 'preventions', 'ticklers', 'messenger', 'documents', 'labs', 'hrm', 'measurements', 'consultations', 'forms', 'eforms'];
  var DEFAULT_CPP = ['socialHistory', 'medicalHistory', 'concerns', 'reminders'];
  var DEFAULT_RIGHT = ['diseaseRegistry', 'familyHistory', 'allergies', 'medications', 'otherMeds', 'riskFactors', 'unresolvedIssues', 'resolvedIssues', 'dsAlerts', 'careTeam'];
  var PRESETS = {
    familyPractice: {
      label: 'Default (family practice)', short: 'Default',
      regions: { left: DEFAULT_LEFT, cpp: DEFAULT_CPP, right: DEFAULT_RIGHT.concat(CARDIAC_TESTS) },
      modes: allOff(CARDIAC_TESTS)
    },
    /* Cardiology: the left column and history boxes as the default, without the GP-only ones
       (preventions, social and medical history, ongoing concerns); the right column drops every
       default box and shows the latest result of each cardiac test, then other cardiac findings. */
    cardiology: {
      label: 'Cardiology', short: 'Cardiology',
      regions: { left: DEFAULT_LEFT, cpp: DEFAULT_CPP, right: CARDIAC_TESTS.concat(DEFAULT_RIGHT) },
      modes: allOff(DEFAULT_RIGHT.concat(['preventions', 'socialHistory', 'medicalHistory', 'concerns']))
    },
    eyeCare: {
      label: 'Eye care (draft)', short: 'Eye care',
      regions: {
        left: [],
        cpp: ['medicalHistory', 'concerns', 'familyHistory', 'reminders'],
        right: ['allergies', 'medications', 'labs', 'documents', 'consultations', 'measurements', 'forms', 'eforms', 'ticklers',
          'preventions', 'familyDoctor', 'messenger', 'hrm', 'socialHistory', 'diseaseRegistry', 'otherMeds', 'riskFactors',
          'unresolvedIssues', 'resolvedIssues', 'dsAlerts', 'careTeam']
      },
      modes: merge(allOff(CARDIAC_TESTS), { preventions: 'tuck', familyDoctor: 'tuck', messenger: 'tuck', hrm: 'tuck', socialHistory: 'tuck', diseaseRegistry: 'tuck',
        otherMeds: 'tuck', riskFactors: 'tuck', unresolvedIssues: 'tuck', resolvedIssues: 'tuck', dsAlerts: 'tuck', careTeam: 'tuck' })
    }
  };

  /* ------------------------------------------------------------------ *
   * 3. Normalise: any stored layout becomes a valid one. Unknown ids are
   *    dropped, missing boxes are appended (tucked), values are clamped.
   *    The server does the same before it sends the layout.
   * ------------------------------------------------------------------ */
  var SIZE_SPECS = [
    { key: 'visibleRows', label: 'Rows per box (not fitted)', cssVar: '--cs-visible-rows', min: 3, max: 12, step: 1, unit: '' },
    { key: 'expandRows', label: 'Rows when expanded', cssVar: '--cs-expand-rows', min: 8, max: 30, step: 1, unit: '' },
    { key: 'rowHeight', label: 'Row height', cssVar: '--cs-row-h', min: 16, max: 28, step: 1, unit: 'px' },
    { key: 'leftWidth', label: 'Left column', cssVar: '--cs-left-w', min: 12, max: 32, step: 1, unit: '%' },
    { key: 'rightWidth', label: 'Right column', cssVar: '--cs-right-w', min: 12, max: 32, step: 1, unit: '%' },
    { key: 'expandedWidth', label: 'Expanded box width', cssVar: '--cs-expanded-w', min: 18, max: 44, step: 1, unit: 'rem' },
    { key: 'hoverDelay', label: 'Hover delay', cssVar: '--cs-hover-delay', min: 0, max: 800, step: 50, unit: 'ms' }
  ];

  /* User style settings. Only values from these lists (or a plain #rrggbb colour) are ever applied,
     so a stored layout can't carry arbitrary CSS. The server would check the same lists. */
  var FONTS = {
    arial: { label: 'Arial (legacy)', stack: 'Arial, "Helvetica Neue", Helvetica, sans-serif' },
    verdana: { label: 'Verdana', stack: 'Verdana, Geneva, sans-serif' },
    tahoma: { label: 'Tahoma', stack: 'Tahoma, Verdana, sans-serif' },
    system: { label: 'System font', stack: 'system-ui, -apple-system, "Segoe UI", Roboto, sans-serif' }
  };
  var TEXT_SIZES = { sm: 'Small (11px)', md: 'Default (12px)', lg: 'Large (13px)', xl: 'Larger (14px)' };
  var TEXT_REM = { sm: 0.6875, md: 0.75, lg: 0.8125, xl: 0.875 };
  var HEX = /^#[0-9a-f]{6}$/i;

  function clamp(n, lo, hi, dflt) { n = Number(n); return isFinite(n) ? Math.min(hi, Math.max(lo, Math.round(n))) : dflt; }

  function fromPreset(id) {
    var p = PRESETS[id] || PRESETS.familyPractice;
    return normalise({ version: 1, preset: PRESETS[id] ? id : 'familyPractice', regions: p.regions, modes: p.modes, rows: {},
      settings: DEFAULT_SETTINGS });
  }

  function normalise(raw) {
    raw = raw && typeof raw === 'object' ? raw : {};
    var widgets = {};
    if (raw.widgets && typeof raw.widgets === 'object') Object.keys(raw.widgets).forEach(function (id) {
      var w = /^w[0-9]{1,6}$/.test(id) ? cleanWidget(raw.widgets[id]) : null;
      if (!w) return;
      if (WIDGET_TYPES[w.type].single && Object.keys(widgets).some(function (k) { return widgets[k].type === w.type; })) return;
      widgets[id] = w;
    });
    var known = { widgets: widgets };
    var seen = {};
    var regions = {};
    REGIONS.forEach(function (r) {
      var list = raw.regions && Array.isArray(raw.regions[r]) ? raw.regions[r] : [];
      regions[r] = list.filter(function (id) {
        if (!defOf(id, known) || seen[id]) return false;
        seen[id] = true; return true;
      });
    });
    var modes = {};
    var rows = {};
    var colors = {}, text = {}, boldHead = {}, sort = {};
    allIds(known).map(function (id) { return defOf(id, known); }).forEach(function (b) {
      var c = raw.colors && raw.colors[b.id];
      if (typeof c === 'string' && HEX.test(c)) colors[b.id] = c.toLowerCase();
      var t = raw.text && raw.text[b.id];
      if (TEXT_SIZES[t] && t !== 'md') text[b.id] = t;
      if (raw.boldHead && raw.boldHead[b.id] === true) boldHead[b.id] = true;
      if (b.sorts && raw.sort && raw.sort[b.id] === 'type') sort[b.id] = 'type';
      if (!seen[b.id]) { regions.right.push(b.id); modes[b.id] = 'tuck'; }
      var m = raw.modes && raw.modes[b.id];
      if (MODES[m]) modes[b.id] = m; else if (!modes[b.id]) modes[b.id] = 'auto';
      var r = raw.rows && raw.rows[b.id];
      if (r !== undefined && r !== null && r !== '') rows[b.id] = clamp(r, 1, 30, 6);
    });
    var s = raw.settings || {};
    var sizes = {};
    SIZE_SPECS.forEach(function (spec) {
      sizes[spec.key] = clamp(s.sizes && s.sizes[spec.key], spec.min, spec.max, DEFAULT_SETTINGS.sizes[spec.key]);
    });
    return {
      version: 1,
      preset: PRESETS[raw.preset] ? raw.preset : 'familyPractice',
      regions: regions, modes: modes, rows: rows, widgets: widgets,
      colors: colors, text: text, boldHead: boldHead, sort: sort,
      settings: {
        expandOnHover: s.expandOnHover !== false,
        fitToScreen: s.fitToScreen !== false,
        emptyBoxes: ['tuck', 'collapse', 'show'].indexOf(s.emptyBoxes) >= 0 ? s.emptyBoxes : 'tuck',
        font: FONTS[s.font] ? s.font : 'arial',
        showOcean: s.showOcean !== false,
        sizes: sizes
      }
    };
  }

  /* ------------------------------------------------------------------ *
   * 4. Sample data for the two required test cases. Modelled on the dev
   *    database's demo patients 1 (full) and 4 (minimal). All FAKE.
   * ------------------------------------------------------------------ */
  /* A row: text, date, flags, value, and x: the detail shown when the row is hovered. */
  function R(t, d, flags, v, x) { return { t: t, d: d || '', f: flags || [], v: v || '', x: x || '' }; }
  /* A document row also carries its type (the legacy document categories). */
  function D(t, d, c, flags) { var r = R(t, d, flags); r.c = c; return r; }
  var DOC_TYPES = ['Consult', 'Lab', 'Radiology', 'Others'];
  var PATIENTS = {
    full: {
      name: 'FAKE-Jacky, FAKE-Jones',
      facts: [['MRP', 'DOCTOR CARLOSDOC'], ['', 'M 41 y'], ['DOB', '1985-06-15'], ['HIN', '9876543225 AB'], ['Phone', '913-265-4870'], ['Next appt', '08-Dec-2026']],
      data: {
        familyDoctor: [],
        preventions: [R('Tdap', 'overdue', ['overdue']), R('Influenza', 'due', ['due']), R('Pneu-C-20', 'due', ['due']), R('Td', 'due', ['due']),
          R('HPV', 'due', ['due']), R('Pneu-C-13', 'due', ['due']), R('COVID-19', '12-Oct-2025', ['done']), R('Influenza', '03-Nov-2025', ['done']),
          R('Td', '14-Feb-2016', ['done']), R('Hep B', '22-Jun-2010', ['done'])],
        ticklers: [R('Call re: cardiology referral', '28-Nov-2026', ['overdue']), R('Review urinalysis with patient', '05-Dec-2026', ['unread']),
          R('Repeat ALT in 6 months', '30-Mar-2027')],
        messenger: [],
        documents: [D('Diagnostic Test Report FAKE-Jacky FAKE-Jones', '29-Jun-2025', 'Radiology'), D('Consultant Report FAKE-Jacky FAKE-Jones', '28-Jun-2025', 'Consult'),
          D('Diagnostic Test Report FAKE-Jacky FAKE-Jones', '28-Jun-2025', 'Radiology'), D('Consultant Report FAKE-Jacky FAKE-Jones', '24-Jun-2025', 'Consult'),
          D('Respiratory Report FAKE-Jacky FAKE-Jones', '24-Jun-2025', 'Lab'), D('Holter Monitor Report', '02-May-2025', 'Others'), D('Echocardiogram Report', '17-Apr-2025', 'Others'),
          D('Referral Letter', '10-Mar-2025', 'Consult')],
        labs: [R('TROPONIN HS', '14-Nov-2026', ['abn', 'unread']), R('LIPID PANEL', '14-Nov-2026', ['abn']), R('HbA1c', '14-Nov-2026'), R('CBC', '02-Sep-2026'),
          R('URINALYSIS', '09-Jun-2023', ['abn']), R('URINALYSIS', '09-Jun-2023'), R('URINALYSIS', '09-Jun-2023', ['abn']), R('URINALYSIS', '09-Jun-2023'),
          R('URINALYSIS', '09-Jun-2023'), R('URINALYSIS', '09-Jun-2023'), R('ELECTROLYTES', '12-Jan-2023'), R('CREATININE', '12-Jan-2023'),
          R('TSH', '12-Jan-2023'), R('FERRITIN', '30-Mar-2022')],
        hrm: [R('Synthetic demonstration examination', '25-Jan-2023'), R('Synthetic demonstration examination', '25-Jan-2023'),
          R('Synthetic demonstration examination', '25-Jan-2023'), R('Synthetic demonstration examination', '25-Jan-2023', ['unread']),
          R('Synthetic demonstration examination', '25-Jan-2023', ['unread']), R('Synthetic demonstration examination', '25-Jan-2023', ['unread']),
          R('Synthetic demonstration examination', '25-Jan-2023')],
        measurements: [R('BP', '14-Nov-2026', ['abn'], '148/92'), R('HR', '14-Nov-2026', [], '88'), R('WT', '14-Nov-2026', [], '84 kg'),
          R('BMI', '14-Nov-2026', [], '27.4'), R('LDL', '14-Nov-2026', ['abn'], '3.9'), R('A1C', '14-Nov-2026', [], '6.1%'),
          R('eGFR', '02-Sep-2026', [], '88'), R('ALT', '30-Mar-2022', [], '23')],
        consultations: [R('Cardiology - FAKE-L, FAKE-Danny', '21-May-2024'), R('Acarology - FAKE-C, FAKE-John', '17-May-2024'),
          R('Cetology - FAKE-C, FAKE-John', '17-May-2024'), R('Acarology - FAKE-L, FAKE-Danny', '17-May-2024'),
          R('Cetology - FAKE-L, FAKE-Danny', '16-May-2024'), R('Embryology - FAKE-C, FAKE-John', '09-May-2024'),
          R('Cardiology - FAKE-L, FAKE-Danny', '02-Feb-2024')],
        forms: [R('Lab Req 2007', '13-Nov-2026', ['unread']), R('Lab Req 2010', '13-Nov-2026'), R('MMSE', '13-Nov-2026'), R('Rourke', '13-Nov-2026'),
          R('Rourke2020', '13-Nov-2026'), R('Growth Charts', '25-Mar-2024')],
        eforms: [R('Cardiology Consult Note', '14-Nov-2026', [], '', 'Subject: palpitations follow-up, Holter reviewed'),
          R('Echo Requisition', '10-Mar-2025', [], '', 'Subject: LVH on ECG, assess LV function'),
          R('Holter Requisition', '10-Mar-2025', [], '', 'Subject: 48 h Holter for palpitations')],
        socialHistory: [R('Non-smoker since 2015'), R('Night-shift warehouse worker')],
        medicalHistory: [R('Hypertension (2019)'), R('Appendectomy (2004)'), R('Atrial ectopy on Holter (2025)')],
        concerns: [R('Palpitations, worse with caffeine'), R('Raised LDL despite statin')],
        reminders: [R('Prefers a phone call before 5 pm')],
        diseaseRegistry: [],
        familyHistory: [R('Father: MI at 58'), R('Mother: type 2 diabetes')],
        allergies: [R('METFORMIN', '08-May-2024'), R('MACROLIDES', '08-May-2024')],
        medications: [R('Ramipril 5 mg PO daily', '', ['longterm']), R('Atorvastatin 40 mg PO qhs', '', ['longterm']), R('Metoprolol 25 mg PO BID', '', ['longterm']),
          R('Amoxicillin 500 mg PO TID x 7 d', '', ['inactive']), R('Naproxen 250 mg PO PRN', '', ['inactive'])],
        otherMeds: [R('Vitamin D 1000 IU daily'), R('Omega-3 1 g daily')],
        riskFactors: [R('Hypertension'), R('Family history of premature CAD')],
        unresolvedIssues: [], resolvedIssues: [], dsAlerts: [],
        careTeam: [R('FAKE-provider, FAKE-Anna · Cardiology')],
        /* Cardiac test measurements, newest result first; each result is a date and its findings. */
        ecg: [{ d: '14-Nov-2026', rows: [R('Sinus rhythm, rate 88'), R('LVH by voltage criteria', '', ['abn']), R('PR 164 ms, QRS 94 ms, QTc 418 ms'), R('No acute ST or T changes')] },
          { d: '21-May-2024', rows: [R('Sinus rhythm, rate 76'), R('Normal axis and intervals')] }],
        echo: [{ d: '17-Apr-2025', rows: [R('LVEF 60%'), R('Mild concentric LVH', '', ['abn']), R('Normal RV size and function'), R('No significant valve disease'), R('RVSP 28 mmHg')] }],
        est: [{ d: '10-Jun-2025', rows: [R('Bruce protocol, 10:30 min, 11.8 METs'), R('Reached 92% of predicted max HR'), R('No ischaemic ST changes'), R('Negative for ischaemia')] }],
        holter: [{ d: '02-May-2025', rows: [R('48 h, sinus rhythm throughout, mean HR 74'), R('Frequent PACs, 2.1% burden', '', ['abn']), R('No pauses over 2 s, no VT'), R('Diary palpitations matched PACs')] },
          { d: '11-Jan-2023', rows: [R('24 h, sinus rhythm, rare PACs')] }],
        angio: [{ d: '20-Aug-2025', rows: [R('Right radial, dominant RCA'), R('Prox LAD 80% stenosis', '', ['abn']), R('LCx mild luminal irregularities'),
          R('RCA no significant disease'), R('LVEDP 14 mmHg'), R('PCI to prox LAD, 1 DES (same sitting)')] }],
        /* other cardiac measurement types (read by the "Other Cardiac Findings" findings widget) */
        'test:CAC': [{ d: '03-Feb-2025', rows: [R('112 Agatston, 68th percentile', '', ['abn']), R('LAD 96, LCx 16, RCA 0')] }],
        'test:CAROT': [{ d: '28-Jan-2025', rows: [R('<50% stenosis bilaterally'), R('Antegrade vertebral flow')] }],
        'test:ABI': [{ d: '28-Jan-2025', rows: [R('1.05 R, 1.08 L'), R('Normal')] }],
        'test:CMRI': [{ d: '12-Sep-2024', rows: [R('No late gadolinium enhancement'), R('LVEF 61%, mild LVH')] }]
      },
      notes: [
        { date: '14-Nov-2026 10:20', type: 'face to face encounter with client', text: 'Follow-up of palpitations. Holter showed atrial ectopy only.\nBP 148/92, repeat 144/90. LDL 3.9 on atorvastatin 20 mg.\nPlan: increase atorvastatin to 40 mg, home BP log, review in 4 weeks.', sign: 'Signed on 14-Nov-2026 10:41 by FAKE-Doctor Carlosdoc' },
        { date: '02-Sep-2026 15:05', type: 'telephone encounter', text: 'Called with CBC and eGFR results, both normal. No new symptoms.', sign: 'Signed on 02-Sep-2026 15:09 by FAKE-Doctor Carlosdoc' },
        { date: '21-May-2024 17:56', type: 'face to face encounter with client', text: 'Referred to cardiology for intermittent palpitations.\nECG today: sinus rhythm, rate 76.', sign: 'Signed on 21-May-2024 17:58 by FAKE-Doctor Carlosdoc' },
        { date: '10-Jun-2024 17:03', type: 'Email Note', text: 'Email subject: appointment reminder\nSent to the address on file.', sign: '' }
      ]
    },
    minimal: {
      name: 'FAKE-Kevin, FAKE-Vastal',
      facts: [['MRP', 'DOCTOR CARLOSDOC'], ['', 'M 41 y'], ['DOB', '1985-02-03'], ['HIN', 'not on file'], ['Phone', 'not on file'], ['Next appt', 'none']],
      data: { preventions: [R('Influenza', 'due', ['due']), R('Td', 'due', ['due'])] },
      notes: []
    }
  };

  /* Test results are kept by measurement type, so any widget can read any type. */
  Object.keys(PATIENTS).forEach(function (p) {
    var data = PATIENTS[p].data, tests = PATIENTS[p].tests = {};
    REGISTRY.forEach(function (b) { if (b.kind === 'latest' && data[b.id]) { tests[b.mtype] = data[b.id]; delete data[b.id]; } });
    Object.keys(data).forEach(function (k) { if (k.indexOf('test:') === 0) { tests[k.slice(5)] = data[k]; delete data[k]; } });
  });
  /* Hover detail for the sample rows (in the real chart, each loader sends it). */
  function details(list, xs) { xs.forEach(function (x, i) { if (x && list[i]) list[i].x = x; }); }
  (function () {
    var d = PATIENTS.full.data;
    details(d.consultations, ['To FAKE-Dr FAKE-Morrow (Cardiology)\nStatus: completed, report received\nReason: intermittent palpitations',
      'To FAKE-Dr FAKE-Hollis (Acarology)\nStatus: booked 03-Jun-2024', 'To FAKE-Dr FAKE-Quint (Cetology)\nStatus: waiting for appointment',
      'To FAKE-Dr FAKE-Hollis (Acarology)\nStatus: cancelled', 'To FAKE-Dr FAKE-Quint (Cetology)\nStatus: completed',
      'To FAKE-Dr FAKE-Abel (Embryology)\nStatus: completed', 'To FAKE-Dr FAKE-Morrow (Cardiology)\nStatus: completed\nReason: chest pain on exertion']);
    details(d.medications, ['Ramipril 5 mg PO once daily\nQty 90, 3 repeats \u00b7 started 08-May-2024 \u00b7 long-term\nPrescribed by FAKE-Doctor Carlosdoc',
      'Atorvastatin 40 mg PO at bedtime\nQty 90, 3 repeats \u00b7 increased from 20 mg 14-Nov-2026 \u00b7 long-term',
      'Metoprolol tartrate 25 mg PO twice daily\nQty 180, 3 repeats \u00b7 started 21-May-2024 \u00b7 long-term',
      'Amoxicillin 500 mg PO three times daily for 7 days\nQty 21 \u00b7 ended 15-Feb-2025', 'Naproxen 250 mg PO as needed for pain\nQty 30 \u00b7 stopped 02-Sep-2026']);
    details(d.ticklers, ['Assigned to FAKE-Doctor Carlosdoc by FAKE-Reception Desk\nPriority: high', 'Assigned to FAKE-Doctor Carlosdoc\nUnread', 'Assigned to FAKE-Nurse FAKE-Lane']);
    details(d.labs, ['High-sensitivity troponin 18 ng/L (H)\nFrom FAKE-Community Lab \u00b7 not yet acknowledged', 'LDL 3.9 mmol/L (H), HDL 1.1, TG 1.8\nFrom FAKE-Community Lab',
      'HbA1c 6.1%\nFrom FAKE-Community Lab', 'CBC within normal limits\nFrom FAKE-Community Lab']);
    details(d.documents, ['Chest X-ray: no acute findings\nRadiology \u00b7 from FAKE-General Hospital', 'Cardiology consult: palpitations, atrial ectopy\nConsult \u00b7 from FAKE-Dr FAKE-Morrow']);
  })();

  /* ------------------------------------------------------------------ *
   * 5. State, stored per viewer (in the real chart: per provider, server side).
   * ------------------------------------------------------------------ */
  var STORE_KEY = 'chartspace-mockup-layout-v3';
  var state = { patient: 'full', config: fromPreset('familyPractice'), open: {}, query: '' };
  try {
    var stored = localStorage.getItem(STORE_KEY);
    if (stored) state.config = normalise(JSON.parse(stored));
  } catch (e) { /* no storage or unreadable value: start from the preset */ }

  function save() {
    try { localStorage.setItem(STORE_KEY, JSON.stringify(state.config)); } catch (e) { /* storage unavailable: keep in memory */ }
  }

  /* ------------------------------------------------------------------ *
   * 6. Rendering
   * ------------------------------------------------------------------ */
  var root = document.getElementById('cs-root');
  function el(tag, cls, text) {
    var n = document.createElement(tag);
    if (cls) n.className = cls;
    if (text !== undefined && text !== null) n.textContent = text;
    return n;
  }
  function defaultColor(def) {
    return getComputedStyle(document.documentElement).getPropertyValue('--box-' + (def.color || def.id)).trim() || '#5a5a5a';
  }
  function boxColor(def) { return state.config.colors[def.id] || 'var(--box-' + (def.color || def.id) + ')'; }
  /* White heading text, or black on a light colour the user picked. */
  function headFg(def) {
    var c = state.config.colors[def.id];
    if (!c) return '';
    var n = parseInt(c.slice(1), 16), r = n >> 16, g = (n >> 8) & 255, b = n & 255;
    return (0.299 * r + 0.587 * g + 0.114 * b) / 255 > 0.6 ? '#000' : '#fff';
  }
  function styleBox(node, head, def) {
    node.style.setProperty('--box-color', boxColor(def));
    var fg = headFg(def);
    if (fg) node.style.setProperty('--box-fg', fg);
    var t = state.config.text[def.id];
    if (t) node.style.setProperty('--cs-box-font', TEXT_REM[t] + 'rem');
    if (state.config.boldHead[def.id]) head.classList.add('is-bold');
  }

  /* What the box loader returns (the "server"), before search or grouping. Each widget type reads
     its own source: a chart list, the latest result of a measurement type, several types, a fixed
     list of links, or Ocean. */
  var MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
  function dateKey(text) {
    var m = /^(\d{2})-(\w{3})-(\d{4})/.exec(text || '');
    return m ? Number(m[3]) * 10000 + MONTHS.indexOf(m[2]) * 100 + Number(m[1]) : 0;
  }
  function latestOf(mtype) { var l = (PATIENTS[state.patient].tests || {})[mtype]; return l && l.length ? l[0] : null; }
  function rawRows(id) {
    var def = defOf(id);
    if (!def) return [];
    if (def.kind === 'latest') {
      var latest = latestOf(def.mtype);   /* newest first, as the server would send it */
      if (!latest) return [];
      return latest.rows.map(function (r, i) { return R(r.t, i === 0 ? latest.d : '', r.f, r.v, MTYPES[def.mtype] + ' \u00b7 ' + latest.d); });
    }
    if (def.kind === 'findings') {
      return def.mtypes.map(function (m) {
        var l = latestOf(m);
        if (!l) return null;
        var abn = l.rows.some(function (r) { return r.f.indexOf('abn') >= 0; });
        var fresh = l.rows.some(function (r) { return r.f.indexOf('new') >= 0; });
        var row = R(MTYPES[m] + ': ' + l.rows[0].t, l.d, (abn ? ['abn'] : []).concat(fresh ? ['new'] : []), '',
          l.rows.map(function (r) { return r.t; }).join('\n'));
        row.k = dateKey(l.d);
        return row;
      }).filter(Boolean).sort(function (a, b) { return b.k - a.k; });
    }
    if (def.kind === 'links') return def.links.map(function (k) { return R(LINKS[k][0], LINKS[k][1]); });
    if (def.kind === 'ocean') {
      return state.config.settings.showOcean
        ? OCEAN_ACTIONS.map(function (a) { return R(a[0], a[1], [], '', a[2]); })
        : [R('Ocean is turned off for this clinic', '', ['inactive'], '', 'Administration > eChart Display Settings > Show Ocean')];
    }
    var d = PATIENTS[state.patient].data[id];
    return Array.isArray(d) ? d : [];
  }
  /* Chart data, as opposed to a tool's fixed rows: what "never hide data silently" protects. */
  function hasData(id) { var def = defOf(id); return !!def && !def.tool && rawRows(id).length > 0; }

  /* Search: a row matches when its text, value, date or type contains the query. */
  function matches(parts) {
    var q = state.query;
    return !q || parts.join(' ').toLowerCase().indexOf(q) >= 0;
  }
  /* Grouped by type: a heading row per type (it takes a row, but isn't counted), dates newest first within each. */
  function arrange(id, rows) {
    if (state.config.sort[id] !== 'type' || !rows.length) return rows;
    var groups = {};
    rows.forEach(function (r) { var k = r.c || 'Others'; (groups[k] = groups[k] || []).push(r); });
    var out = [];
    Object.keys(groups).sort().forEach(function (k) {
      out.push({ t: k, n: groups[k].length, group: true, f: [], d: '', v: '' });
      out.push.apply(out, groups[k]);
    });
    return out;
  }
  function arrangedRows(id) { return arrange(id, rawRows(id)); }
  function rowsFor(id) {
    return arrange(id, rawRows(id).filter(function (r) { return matches([r.t, r.v, r.d, r.c || '']); }));
  }
  function itemCount(rows) { return rows.filter(function (r) { return !r.group; }).length; }

  /* Text with the search query marked, built from text nodes only (never HTML). */
  function hl(parent, text) {
    text = String(text);
    var q = state.query;
    var lower = text.toLowerCase();
    var i = 0, j;
    while (q && (j = lower.indexOf(q, i)) >= 0) {
      if (j > i) parent.appendChild(document.createTextNode(text.slice(i, j)));
      parent.appendChild(el('mark', 'cs-hit', text.slice(j, j + q.length)));
      i = j + q.length;
    }
    if (i < text.length) parent.appendChild(document.createTextNode(text.slice(i)));
    return parent;
  }

  function applySizes() {
    var s = state.config.settings.sizes;
    SIZE_SPECS.forEach(function (spec) {
      var v = s[spec.key];
      root.style.setProperty(spec.cssVar, spec.unit === 'px' ? (v / 16) + 'rem' : v + spec.unit);
    });
    root.style.setProperty('--cs-head-h', 'var(--cs-row-h)');
    root.classList.toggle('cs-hover-expand', state.config.settings.expandOnHover);
    root.style.setProperty('--cs-font-family', FONTS[state.config.settings.font].stack);
  }

  function renderRow(def, r) {
    if (r.group) {
      var g = el('li', 'cs-row is-group');
      g.appendChild(el('span', 'cs-row-title', r.t + ' (' + r.n + ')'));
      return g;
    }
    var li = el('li', 'cs-row');
    r.f.forEach(function (f) { li.classList.add('is-' + f); });
    if (def.plain) li.classList.add('is-plain');
    if (def.dot) li.appendChild(el('span', 'cs-dot'));
    var a = hl(el('a', 'cs-row-title'), r.t);
    a.href = '#';
    /* Hover (or keyboard focus) shows the whole row and its detail; a click opens the item. */
    li.dataset.tip = [r.t + (r.v ? ' \u00b7 ' + r.v : ''), r.d, r.x].filter(Boolean).join('\n');
    a.setAttribute('data-toast', 'Opens "' + r.t + '" in its viewer, as the legacy box does.');
    li.appendChild(a);
    if (r.v) li.appendChild(hl(el('span', 'cs-row-value'), r.v));
    if (r.d) li.appendChild(hl(el('span', 'cs-row-meta'), r.d));
    return li;
  }

  function renderBox(def, rows, opts) {
    var visible = Object.hasOwn(fit, def.id) ? fit[def.id]
      : state.config.rows[def.id] || state.config.settings.sizes.visibleRows;
    opts = opts || {};
    var empty = rows.length === 0;
    var collapsed = opts.nomatch || (empty && state.config.settings.emptyBoxes === 'collapse' && state.config.modes[def.id] !== 'always');
    var shownRows = collapsed || visible === 0 ? 0 : Math.max(1, Math.min(rows.length, visible));
    var more = !collapsed && rows.length > visible;
    var items = itemCount(rows);
    var shownItems = itemCount(rows.slice(0, shownRows));

    var slot = el('div', 'cs-slot');
    slot.dataset.box = def.id;
    slot.style.setProperty('--rows', shownRows);
    if (more) slot.classList.add('has-more');
    if (opts.nomatch) slot.classList.add('is-nomatch');
    if (!empty) slot.classList.add('can-expand');
    if (collapsed) slot.classList.add('is-collapsed');
    if (state.open[def.id]) slot.classList.add('is-open');

    var box = el('div', 'cs-box');
    var head = el('div', 'cs-head');
    styleBox(slot, head, def);
    var title = el('span', 'cs-title', def.title);
    head.appendChild(title);
    var spin = el('span', 'cs-refresh-dot', '\u21bb');
    spin.setAttribute('aria-hidden', 'true');
    head.appendChild(spin);
    if (def.sorts && rawRows(def.id).length) {
      var byType = state.config.sort[def.id] === 'type';
      var sortBtn = el('button', 'cs-hbtn cs-sort', byType ? 'Type' : 'Date');
      sortBtn.type = 'button';
      sortBtn.title = byType ? 'Grouped by type. Click to list by date.' : 'Listed by date. Click to group by type.';
      sortBtn.setAttribute('aria-label', sortBtn.title);
      sortBtn.addEventListener('click', function () {
        if (byType) delete state.config.sort[def.id]; else state.config.sort[def.id] = 'type';
        commit();
      });
      head.appendChild(sortBtn);
    }
    if (!empty) {
      var pinned = slot.classList.contains('is-open');
      var count = el(more ? 'button' : 'span', 'cs-count');
      count.appendChild(el('span', 'cs-when-closed', more ? shownItems + ' of ' + items : String(items)));
      count.appendChild(el('span', 'cs-when-open', pinned ? 'Show less' : String(items)));
      if (more) {
        var left = items - shownItems;
        count.type = 'button';
        count.setAttribute('aria-expanded', pinned ? 'true' : 'false');
        count.title = left + ' more. ' + (state.config.settings.expandOnHover ? 'Hover the title bar or click' : 'Click') + ' to see all ' + items + '.';
        count.setAttribute('aria-label', 'Showing ' + shownItems + ' of ' + items + '. ' + count.title);
        count.addEventListener('click', function () { state.open[def.id] = !state.open[def.id]; render(); });
      } else {
        count.title = 'Showing all ' + items;
      }
      head.appendChild(count);
    }
    var tuck = el('button', 'cs-hbtn cs-tuck', '−');
    tuck.type = 'button';
    tuck.setAttribute('aria-label', 'Move ' + def.title + ' into More boxes');
    tuck.title = 'Move into "More boxes"';
    tuck.addEventListener('click', function () { state.config.modes[def.id] = 'tuck'; commit(); toast(def.title + ' moved into "More boxes".'); });
    head.appendChild(tuck);
    var gear = el('button', 'cs-hbtn cs-tuck', '\u2699');
    gear.type = 'button';
    gear.setAttribute('aria-label', def.title + ' settings');
    gear.title = 'Box settings: column, position, items, colour, text size';
    gear.addEventListener('click', function () { openBoxSettings(def.id); });
    head.appendChild(gear);
    var add = el('button', 'cs-hbtn', '+');
    add.type = 'button';
    add.setAttribute('aria-label', def.add);
    add.title = def.add;
    add.addEventListener('click', function () { openAdd(def); });
    if (def.add) head.appendChild(add);
    box.appendChild(head);

    if (!collapsed) {
      var ul = el('ul', 'cs-rows');
      if (empty) {
        var li = el('li', 'cs-row cs-empty-row');
        li.appendChild(el('span', 'cs-row-title', 'None recorded'));
        ul.appendChild(li);
      } else {
        rows.forEach(function (r) { ul.appendChild(renderRow(def, r)); });
      }
      box.appendChild(ul);
    }
    slot.appendChild(box);
    return slot;
  }

  function renderMini(def, rows) {
    var mini = el('div', 'cs-mini' + (rows.length ? '' : ' is-empty'));
    var head = el('div', 'cs-head');
    styleBox(mini, head, def);
    head.appendChild(el('span', 'cs-title', def.title));
    if (rows.length) head.appendChild(el('span', 'cs-count', String(rows.length)));
    var show = el('button', 'cs-hbtn cs-show', 'Show in column');
    show.type = 'button';
    show.addEventListener('click', function () {
      state.config.modes[def.id] = rows.length ? 'auto' : 'always';
      commit();
      toast(def.title + ' is back in its column.');
    });
    head.appendChild(show);
    var add = el('button', 'cs-hbtn', '+');
    add.type = 'button';
    add.setAttribute('aria-label', def.add);
    add.title = def.add;
    add.addEventListener('click', function () { openAdd(def); });
    if (def.add) head.appendChild(add);
    mini.appendChild(head);
    mini.dataset.box = def.id;
    var ul = el('ul', 'cs-rows');
    if (rows.length) rows.forEach(function (r) { ul.appendChild(renderRow(def, r)); });
    else { var none = el('li', 'cs-row cs-empty-row'); none.appendChild(el('span', 'cs-row-title', 'None recorded')); ul.appendChild(none); }
    mini.appendChild(ul);
    return mini;
  }

  function renderDrawer(region, defs) {
    var drawer = el('div', 'cs-drawer');
    /* Boxes with something in them come first, and look different from the empty ones. */
    defs = defs.slice().sort(function (a, b) { return hasData(b.id) - hasData(a.id); });
    var withData = defs.filter(function (d) { return hasData(d.id); });
    if (withData.length) drawer.classList.add('has-data');
    if (state.open['drawer-' + region]) drawer.classList.add('is-open');
    var panel = drawer;
    var head = el('div', 'cs-head cs-drawer-head');
    head.style.setProperty('--box-color', 'var(--cs-drawer-head)');
    var t = head.appendChild(el('span', 'cs-title', 'More boxes (' + defs.length + ')'));
    if (withData.length) {
      t.appendChild(document.createTextNode(' \u00b7 '));
      t.appendChild(el('span', 'cs-warn-mark', '\u25b2'));
      t.appendChild(document.createTextNode(' ' + withData.length + ' with data'));
    } else t.appendChild(document.createTextNode(' \u00b7 all empty'));
    var pin = el('button', 'cs-hbtn', drawer.classList.contains('is-open') ? '▴' : '▾');
    pin.type = 'button';
    pin.setAttribute('aria-label', 'Open More boxes');
    pin.setAttribute('aria-expanded', drawer.classList.contains('is-open') ? 'true' : 'false');
    pin.addEventListener('click', function () { state.open['drawer-' + region] = !state.open['drawer-' + region]; render(); });
    head.appendChild(pin);
    panel.appendChild(head);
    var chips = el('div', 'cs-chips');
    defs.forEach(function (d) {
      var n = hasData(d.id) ? itemCount(rawRows(d.id)) : 0;
      var c = el('span', 'cs-chip' + (n ? ' has-data' : ''), d.title);
      c.dataset.box = d.id;
      c.style.setProperty('--box-color', boxColor(d));
      c.title = n ? d.title + ': ' + n + ' on file' + (state.config.modes[d.id] === 'off' ? ' (turned off, but it has data)' : '')
        : d.tool ? d.title + ' (tool)' : d.title + ': nothing recorded';
      if (n) c.appendChild(el('span', 'cs-chip-n', String(n)));
      chips.appendChild(c);
    });
    panel.appendChild(chips);
    var boxes = el('div', 'cs-drawer-boxes');
    defs.forEach(function (d) { boxes.appendChild(renderMini(d, rowsFor(d.id))); });
    panel.appendChild(boxes);
    return drawer;
  }

  function renderRegion(region) {
    var host = document.getElementById('cs-region-' + region);
    host.textContent = '';
    var cfg = state.config;
    var tucked = [];
    var shown = 0;
    cfg.regions[region].forEach(function (id) {
      var def = defOf(id);
      var mode = cfg.modes[id];
      var raw = rawRows(id);
      var rows = rowsFor(id);
      if (mode === 'off' && !(state.query && rows.length)) {
        if (hasData(id)) tucked.push(def);
        return;
      }
      /* While searching, a box with matches is shown in its column even if it is tucked away,
         and a box with data but no match shrinks to a dimmed title bar. */
      if (state.query && raw.length) {
        if (rows.length) { host.appendChild(renderBox(def, rows)); shown++; return; }
        if (mode === 'tuck') { tucked.push(def); return; }
        host.appendChild(renderBox(def, [], { nomatch: true })); shown++; return;
      }
      if (mode === 'tuck' || (raw.length === 0 && cfg.settings.emptyBoxes === 'tuck' && mode !== 'always')) { tucked.push(def); return; }
      host.appendChild(renderBox(def, rows));
      shown++;
    });
    return { shown: shown, tucked: tucked };
  }

  function renderNotes() {
    var host = document.getElementById('cs-notes');
    host.textContent = '';
    var notes = PATIENTS[state.patient].notes;
    if (!notes.length) {
      host.appendChild(el('div', 'cs-notes-empty', 'No encounter notes yet. Notes are written in the legacy eChart for now.'));
      return;
    }
    var shownNotes = matchingNotes();
    if (!shownNotes.length) {
      host.appendChild(el('div', 'cs-notes-empty', 'No notes match "' + state.query + '".'));
      return;
    }
    shownNotes.forEach(function (n) {
      var card = el('article', 'cs-note' + (n.unsigned ? ' is-unsigned' : ''));
      var body = hl(el('div', 'cs-note-body'), n.text);
      if (n.sign) { body.appendChild(document.createTextNode('\n')); body.appendChild(hl(el('span', 'cs-note-sign'), '[' + n.sign + ']')); }
      card.appendChild(body);
      var bar = el('div', 'cs-note-bar');
      bar.appendChild(hl(el('span'), n.type));
      bar.appendChild(hl(el('span'), 'Encounter date: ' + n.date));
      card.appendChild(bar);
      host.appendChild(card);
    });
  }

  function matchingNotes() {
    return PATIENTS[state.patient].notes.filter(function (n) { return matches([n.text, n.type, n.date, n.sign]); });
  }

  function renderSearchSummary() {
    var sum = document.getElementById('cs-search-sum');
    var typed = document.getElementById('cs-search').value.trim();
    if (!state.query) { sum.textContent = typed ? 'Keep typing' : ''; return; }
    var rows = 0, boxes = 0;
    allIds(state.config).map(function (id) { return defOf(id); }).forEach(function (b) {
      var m = itemCount(rowsFor(b.id));
      if (m) { rows += m; boxes++; }
    });
    var notes = matchingNotes().length;
    sum.textContent = rows || notes
      ? rows + ' in ' + boxes + (boxes === 1 ? ' box' : ' boxes') + ', ' + notes + (notes === 1 ? ' note' : ' notes')
      : 'No matches';
  }

  function renderPatient() {
    var p = PATIENTS[state.patient];
    document.getElementById('cs-name').textContent = p.name;
    var facts = document.getElementById('cs-facts');
    facts.textContent = '';
    p.facts.forEach(function (f) {
      var s = el('span');
      if (f[0]) { s.appendChild(el('b', '', f[0])); s.appendChild(document.createTextNode(' ')); }
      s.appendChild(document.createTextNode(f[1]));
      facts.appendChild(s);
    });
    var src = state.config.preset;
    document.getElementById('cs-layout-pick').value = src;
    document.getElementById('cs-layout-chip').hidden = !isCustomised();
  }

  function isCustomised() {
    return JSON.stringify(state.config) !== JSON.stringify(fromPreset(state.config.preset));
  }

  /* ------------------------------------------------------------------ *
   * Fit to screen: each side column gets the window height below its top,
   * and the rows are shared among its boxes. Every box with rows gets one,
   * then one more at a time in turn, so a short box shows everything and the
   * long ones split what is left. A box's own row setting caps its share.
   * ------------------------------------------------------------------ */
  var fit = {};

  function allocateRows(totals, budget) {
    // Spend only available rows. A box with no remaining space still has
    // its heading and a count button to reveal all its results.
    var rows = totals.map(function () { return 0; });
    var left = Math.max(0, budget);
    var grew = true;
    while (left > 0 && grew) {
      grew = false;
      for (var i = 0; i < rows.length && left > 0; i++) {
        if (rows[i] < totals[i]) { rows[i]++; left--; grew = true; }
      }
    }
    return rows;
  }

  function computeFit() {
    fit = {};
    if (!state.config.settings.fitToScreen || window.matchMedia('(max-width: 40rem)').matches) return;
    var rowH = state.config.settings.sizes.rowHeight;
    ['left', 'right'].forEach(function (region) {
      var host = document.getElementById('cs-region-' + region);
      if (!host.offsetParent) return;
      var avail = window.innerHeight - (host.getBoundingClientRect().top + window.scrollY) - rowH / 2;
      var ids = [];
      var totals = [];
      Array.prototype.forEach.call(host.children, function (child) {
        var gap = parseFloat(getComputedStyle(child).marginBottom) || 0;
        if (child.classList.contains('can-expand')) {
          var id = child.dataset.box;
          ids.push(id);
          totals.push(Math.min(rowsFor(id).length, state.config.rows[id] || Infinity));
          avail -= rowH + gap; // its header
        } else {
          avail -= child.offsetHeight + gap; // an empty box or the "More boxes" drawer
        }
      });
      var rows = allocateRows(totals, Math.floor(avail / rowH));
      ids.forEach(function (id, i) { fit[id] = rows[i]; });
    });
  }

  function render() {
    fit = {};
    renderAll();
    computeFit();
    if (Object.keys(fit).length) renderAll();
    document.querySelectorAll('.cs-slot.is-open').forEach(placeOpen);
    document.querySelectorAll('.cs-drawer.is-open').forEach(placeDrawer);
    /* The centre column fits the window too; its notes scroll inside it. */
    var main = document.querySelector('.cs-col-main');
    var fitMain = state.config.settings.fitToScreen && !window.matchMedia('(max-width: 40rem)').matches;
    main.style.maxHeight = fitMain ? Math.max(200, window.innerHeight - (main.getBoundingClientRect().top + window.scrollY) - 4) + 'px' : '';
  }

  var resizeTimer = null;
  window.addEventListener('resize', function () {
    clearTimeout(resizeTimer);
    resizeTimer = setTimeout(render, 120);
  });

  /* ------------------------------------------------------------------ *
   * Open in the right direction: a box opens downwards when it fits, and
   * otherwise moves up just enough, never above the patient bar. If even
   * the whole window cannot hold it, it shows what fits and scrolls inside,
   * so the page itself never scrolls.
   * ------------------------------------------------------------------ */
  var EDGE_PX = 4;

  function windowRoom() {
    var bar = document.querySelector('.cs-patient-bar');
    var top = bar && getComputedStyle(bar).position === 'sticky' ? bar.getBoundingClientRect().bottom : 0;
    return { top: top + EDGE_PX, bottom: window.innerHeight - EDGE_PX };
  }

  function placeOpen(slot) {
    var total = rowsFor(slot.dataset.box).length;
    var rowPx = state.config.settings.sizes.rowHeight;
    var room = windowRoom();
    var fits = Math.max(1, Math.floor((room.bottom - room.top - rowPx) / rowPx));
    var rows = Math.min(total, state.config.settings.sizes.expandRows, fits);
    var height = rowPx * (rows + 1);
    var top = slot.getBoundingClientRect().top;
    var shift = Math.max(0, Math.min(top + height - room.bottom, top - room.top));
    slot.style.setProperty('--cs-open-rows', rows);
    slot.style.setProperty('--cs-shift', shift + 'px');
  }

  function placeDrawer(drawer) {
    var room = windowRoom();
    var r = drawer.getBoundingClientRect();
    var head = state.config.settings.sizes.rowHeight;
    var below = room.bottom - (r.top + head);
    var above = r.top - room.top;
    var wanted = state.config.settings.sizes.expandRows * head;
    var up = below < wanted && above > below;
    drawer.classList.toggle('opens-up', up);
    drawer.style.setProperty('--cs-drawer-max', Math.max(head, Math.min(wanted, up ? above : below)) + 'px');
  }

  ['mouseover', 'focusin'].forEach(function (type) {
    root.addEventListener(type, function (e) {
      var slot = e.target.closest && e.target.closest('.cs-slot.can-expand');
      if (slot && !(e.relatedTarget && slot.contains(e.relatedTarget))) placeOpen(slot);
      var drawer = e.target.closest && e.target.closest('.cs-drawer');
      if (drawer && !(e.relatedTarget && drawer.contains(e.relatedTarget))) placeDrawer(drawer);
    });
  });

  /* ------------------------------------------------------------------ *
   * Drag and drop: drag a box by its title bar (or a "More boxes" chip) to
   * any place in the left or right column or the history boxes, or onto
   * "More boxes" to tuck it away. The ⚙ dialog's Column and Position do the
   * same from the keyboard.
   * ------------------------------------------------------------------ */
  var dragId = null;
  function enableDrag() {
    document.querySelectorAll('#cs-layout .cs-slot > .cs-box > .cs-head, #cs-layout .cs-mini > .cs-head, #cs-layout .cs-chip').forEach(function (h) {
      h.setAttribute('draggable', 'true');
      if (!h.title) h.title = 'Drag to move this box';
    });
  }
  function dragSource(t) { var n = t.closest && t.closest('.cs-slot, .cs-mini, .cs-chip'); return n && n.dataset.box; }
  function clearDropMarks() {
    document.querySelectorAll('.cs-drop-before, .cs-drop-after, .cs-drop-zone').forEach(function (n) { n.classList.remove('cs-drop-before', 'cs-drop-after', 'cs-drop-zone'); });
  }
  /* Where a drop lands: the drawer, or before/after a box in a column. */
  function dropTarget(e) {
    var drawer = e.target.closest('.cs-drawer');
    if (drawer) return { drawer: drawer };
    var host = e.target.closest('#cs-region-left, #cs-region-right, #cs-region-cpp');
    if (!host) return null;
    var region = host.id.replace('cs-region-', '');
    var slot = e.target.closest('.cs-slot');
    if (slot && slot.dataset.box !== dragId) {
      var r = slot.getBoundingClientRect();
      return { region: region, host: host, slot: slot, after: e.clientY > r.top + r.height / 2 };
    }
    return { region: region, host: host };
  }
  var layoutEl = document.getElementById('cs-layout');
  /* A box dragged out of the hover-opened "More boxes" panel: the first quick move leaves the panel
     before the browser starts the drag, the panel closes, and the drag is cancelled. So the panel
     stays open while the button is held down in it. */
  layoutEl.addEventListener('mousedown', function (e) {
    var d = e.target.closest && e.target.closest('.cs-drawer');
    if (d && e.button === 0) d.classList.add('is-held');
  });
  document.addEventListener('mouseup', function () {
    document.querySelectorAll('.cs-drawer.is-held').forEach(function (d) { d.classList.remove('is-held'); });
  });
  layoutEl.addEventListener('dragstart', function (e) {
    dragId = dragSource(e.target);
    if (!dragId) return;
    e.dataTransfer.effectAllowed = 'move';
    e.dataTransfer.setData('text/plain', defOf(dragId).title);
    /* No hover-open while dragging: an opening box would cover the drop places. This waits until
       the drag has started: hiding the dragged element (a box inside the open "More boxes"
       panel) during dragstart makes the browser cancel the drag. */
    var src = e.target.closest('.cs-slot, .cs-mini, .cs-chip');
    setTimeout(function () {
      if (!dragId) return;
      layoutEl.classList.add('is-dragging');
      layoutEl.removeAttribute('data-empty-left');
      layoutEl.removeAttribute('data-empty-right');
      root.classList.remove('cs-hover-expand');
      document.querySelectorAll('.cs-slot.is-hover, .cs-drawer.is-open, .cs-drawer.is-held').forEach(function (x) { x.classList.remove('is-hover', 'is-open', 'is-held'); });
      if (src) src.classList.add('cs-dragging-src');
    }, 0);
  });
  layoutEl.addEventListener('dragover', function (e) {
    if (!dragId) return;
    var t = dropTarget(e);
    if (!t) return;
    e.preventDefault();
    clearDropMarks();
    if (t.drawer) t.drawer.classList.add('cs-drop-zone');
    else if (t.slot) t.slot.classList.add(t.after ? 'cs-drop-after' : 'cs-drop-before');
    else t.host.classList.add('cs-drop-zone');
  });
  layoutEl.addEventListener('drop', function (e) {
    if (!dragId) return;
    var t = dropTarget(e);
    if (!t) return;
    e.preventDefault();
    var id = dragId, cfg = state.config;
    if (t.drawer) {
      cfg.modes[id] = 'tuck';
      toast(defOf(id).title + ' moved to "More boxes".');
    } else {
      REGIONS.forEach(function (r) { cfg.regions[r] = cfg.regions[r].filter(function (x) { return x !== id; }); });
      var list = cfg.regions[t.region];
      var at = t.slot ? list.indexOf(t.slot.dataset.box) + (t.after ? 1 : 0) : list.length;
      /* Dropped on the empty space below the boxes: after the last box that is showing. */
      if (!t.slot) {
        var shownIds = Array.prototype.map.call(t.host.querySelectorAll(':scope > .cs-slot'), function (n) { return n.dataset.box; });
        if (shownIds.length) at = list.indexOf(shownIds[shownIds.length - 1]) + 1;
      }
      list.splice(Math.max(0, at), 0, id);
      /* An empty box dropped into a column stays there ("always shown"); otherwise the empty-box
         rule would tuck it straight back into "More boxes". */
      if (!rawRows(id).length) cfg.modes[id] = 'always';
      else if (cfg.modes[id] === 'tuck' || cfg.modes[id] === 'off') cfg.modes[id] = 'auto';
      toast(defOf(id).title + ' moved to the ' + REGION_LABELS[t.region].toLowerCase() + (t.region === 'cpp' ? ' boxes.' : ' column.'));
    }
    dragId = null;
    layoutEl.classList.remove('is-dragging');
    clearDropMarks();
    commit();
  });
  layoutEl.addEventListener('dragend', function () {
    dragId = null;
    layoutEl.classList.remove('is-dragging');
    ['left', 'right'].forEach(function (region) {
      layoutEl.toggleAttribute('data-empty-' + region, !document.getElementById('cs-region-' + region).children.length);
    });
    clearDropMarks();
    document.querySelectorAll('.cs-dragging-src').forEach(function (n) { n.classList.remove('cs-dragging-src'); });
    applySizes();
  });

  function renderAll() {
    applySizes();
    renderPatient();
    var layout = document.getElementById('cs-layout');
    var left = renderRegion('left');
    var cpp = renderRegion('cpp');
    var right = renderRegion('right');
    /* One "More boxes" for the whole page, at the end of the right column. Each box keeps its own
       column in the layout, so "Show in column" puts it back where it was. */
    var tucked = left.tucked.concat(cpp.tucked, right.tucked);
    if (tucked.length) document.getElementById('cs-region-right').appendChild(renderDrawer('all', tucked));
    layout.toggleAttribute('data-empty-left', left.shown === 0);
    layout.toggleAttribute('data-empty-right', right.shown + tucked.length === 0);
    enableDrag();
    renderNotes();
    renderSearchSummary();
  }

  /* ------------------------------------------------------------------ *
   * 7. Config panel
   * ------------------------------------------------------------------ */
  function renderConfig() {
    var cfg = state.config;
    document.getElementById('cs-opt-hover').checked = cfg.settings.expandOnHover;
    document.getElementById('cs-opt-ocean').checked = cfg.settings.showOcean;
    document.getElementById('cs-opt-fit').checked = cfg.settings.fitToScreen;
    document.getElementById('cs-opt-empty').value = cfg.settings.emptyBoxes;
    document.getElementById('cs-preset').value = cfg.preset;
    document.getElementById('cs-font').value = cfg.settings.font;

    var sizes = document.getElementById('cs-sizes');
    sizes.textContent = '';
    SIZE_SPECS.forEach(function (spec) {
      var row = el('div', 'cs-size-row');
      var lab = el('label', '');
      lab.htmlFor = 'cs-size-' + spec.key;
      lab.appendChild(document.createTextNode(spec.label));
      lab.appendChild(el('div', 'cs-var', spec.cssVar));
      var input = el('input', 'form-range');
      input.type = 'range'; input.id = 'cs-size-' + spec.key;
      input.min = spec.min; input.max = spec.max; input.step = spec.step;
      input.value = cfg.settings.sizes[spec.key];
      var out = el('output', '', cfg.settings.sizes[spec.key] + spec.unit);
      out.htmlFor = input.id;
      input.addEventListener('input', function () {
        state.config.settings.sizes[spec.key] = Number(input.value);
        out.textContent = input.value + spec.unit;
        commit(true);
      });
      row.appendChild(lab); row.appendChild(input); row.appendChild(out);
      sizes.appendChild(row);
    });

    var tbody = document.getElementById('cs-box-rows');
    tbody.textContent = '';
    REGIONS.forEach(function (region) {
      var hr = el('tr', 'cs-region-label');
      var td = el('td', '', REGION_HEADINGS[region] + (cfg.regions[region].length ? '' : ' (empty, so it is hidden)')); td.colSpan = 5; hr.appendChild(td);
      tbody.appendChild(hr);
      cfg.regions[region].forEach(function (id, idx) {
        var def = defOf(id);
        var tr = el('tr');
        var name = el('td');
        var sw = el('span', 'cs-swatch'); sw.style.setProperty('--box-color', boxColor(def));
        name.appendChild(sw); name.appendChild(document.createTextNode(def.title + (def.custom ? ' (widget)' : '')));
        tr.appendChild(name);

        var modeTd = el('td');
        var mode = el('select', 'form-select form-select-sm');
        mode.id = 'cs-mode-' + id;
        mode.setAttribute('aria-label', def.title + ': shows');
        Object.keys(MODES).forEach(function (m) { var o = el('option', '', MODES[m]); o.value = m; mode.appendChild(o); });
        mode.value = cfg.modes[id];
        mode.addEventListener('change', function () { cfg.modes[id] = mode.value; commit(); });
        modeTd.appendChild(mode); tr.appendChild(modeTd);

        var regTd = el('td');
        var reg = el('select', 'form-select form-select-sm');
        reg.id = 'cs-region-' + id;
        reg.setAttribute('aria-label', def.title + ': column');
        REGIONS.forEach(function (r) { var o = el('option', '', REGION_LABELS[r]); o.value = r; reg.appendChild(o); });
        reg.value = region;
        reg.addEventListener('change', function () {
          cfg.regions[region] = cfg.regions[region].filter(function (x) { return x !== id; });
          cfg.regions[reg.value].push(id);
          commit();
        });
        regTd.appendChild(reg); tr.appendChild(regTd);

        var rowsTd = el('td');
        var rows = el('input', 'form-control form-control-sm');
        rows.type = 'number'; rows.min = 1; rows.max = 30; rows.id = 'cs-rows-' + id;
        rows.placeholder = String(cfg.settings.sizes.visibleRows);
        rows.style.width = '4rem';
        rows.setAttribute('aria-label', def.title + ': rows before more (blank uses the default)');
        rows.value = cfg.rows[id] || '';
        rows.addEventListener('change', function () {
          if (rows.value === '') delete state.config.rows[id]; else state.config.rows[id] = clamp(rows.value, 1, 30, 6);
          commit(true);
        });
        rowsTd.appendChild(rows); tr.appendChild(rowsTd);

        var moveTd = el('td', 'text-nowrap');
        [['↑', -1, 'up'], ['↓', 1, 'down']].forEach(function (m) {
          var b = el('button', 'cs-move', m[0]);
          b.type = 'button';
          b.setAttribute('aria-label', 'Move ' + def.title + ' ' + m[2]);
          var to = idx + m[1];
          b.disabled = to < 0 || to >= cfg.regions[region].length;
          b.addEventListener('click', function () {
            var list = cfg.regions[region];
            list.splice(idx, 1); list.splice(to, 0, id);
            commit();
          });
          moveTd.appendChild(b);
        });
        var cog = el('button', 'cs-move', '\u2699');
        cog.type = 'button';
        cog.setAttribute('aria-label', 'More settings for ' + def.title);
        cog.title = 'Colour, text size and more';
        cog.addEventListener('click', function () { openBoxSettings(id); });
        moveTd.appendChild(cog);
        tr.appendChild(moveTd);
        tbody.appendChild(tr);
      });
    });
    document.getElementById('cs-json').value = JSON.stringify(cfg, null, 2);
  }

  function commit(keepPanel) {
    // Preserved panel handlers close over this object.
    Object.assign(state.config, normalise(state.config));
    save();
    render();
    if (keepPanel) document.getElementById('cs-json').value = JSON.stringify(state.config, null, 2);
    else renderConfig();
  }

  /* ------------------------------------------------------------------ *
   * 8. Box settings dialog: one box's column, position, mode, items,
   *    heading colour, bold heading, text size and (Documents) order.
   * ------------------------------------------------------------------ */
  var boxModalEl = document.getElementById('cs-box-modal');
  var editing = null;

  function field(labelText, control, help) {
    var wrap = el('div', 'row align-items-center g-2');
    var l = el('label', 'col-5 form-label', labelText);
    l.htmlFor = control.id;
    var c = el('div', 'col-7');
    c.appendChild(control);
    if (help) c.appendChild(el('div', 'form-text mt-0', help));
    wrap.appendChild(l); wrap.appendChild(c);
    return wrap;
  }
  function selectOf(id, options, value) {
    var sel = el('select', 'form-select form-select-sm');
    sel.id = id;
    Object.keys(options).forEach(function (k) { var o = el('option', '', options[k]); o.value = k; sel.appendChild(o); });
    sel.value = value;
    return sel;
  }
  function regionOf(id) {
    return REGIONS.filter(function (r) { return state.config.regions[r].indexOf(id) >= 0; })[0];
  }

  function buildBoxSettings() {
    var id = editing, def = defOf(id), cfg = state.config;
    /* Handlers read state.config when they run: every save replaces the layout object. */
    var body = document.getElementById('cs-box-modal-body');
    body.textContent = '';
    document.getElementById('cs-box-modal-title').textContent = def.title + ' box';
    var region = regionOf(id);

    var col = selectOf('cs-b-col', REGION_HEADINGS, region);
    col.addEventListener('change', function () {
      state.config.regions[region] = state.config.regions[region].filter(function (x) { return x !== id; });
      state.config.regions[col.value].push(id);
      commit(); buildBoxSettings();
    });
    body.appendChild(field('Column', col));

    var list = cfg.regions[region], idx = list.indexOf(id);
    var pos = el('div', 'd-flex align-items-center gap-1');
    pos.id = 'cs-b-pos';
    [['↑ Up', -1], ['↓ Down', 1]].forEach(function (m) {
      var b = el('button', 'btn btn-sm btn-outline-secondary py-0', m[0]);
      b.type = 'button';
      var to = idx + m[1];
      b.disabled = to < 0 || to >= list.length;
      b.addEventListener('click', function () { var l = state.config.regions[region]; l.splice(idx, 1); l.splice(to, 0, id); commit(); buildBoxSettings(); });
      pos.appendChild(b);
    });
    pos.appendChild(el('span', 'small text-body-secondary ms-1', (idx + 1) + ' of ' + list.length));
    body.appendChild(field('Position', pos));

    var mode = selectOf('cs-b-mode', MODES, cfg.modes[id]);
    mode.addEventListener('change', function () { state.config.modes[id] = mode.value; commit(); });
    body.appendChild(field('Shows', mode));

    var items = el('input', 'form-control form-control-sm');
    items.type = 'number'; items.min = 1; items.max = 30; items.id = 'cs-b-items';
    items.placeholder = 'Fit to screen';
    items.value = cfg.rows[id] || '';
    items.addEventListener('change', function () {
      if (items.value === '') delete state.config.rows[id]; else state.config.rows[id] = clamp(items.value, 1, 30, 6);
      items.value = state.config.rows[id] || '';
      commit();
    });
    body.appendChild(field('Items to show', items, 'The most rows before "6 of 18". Blank: share the column\'s room.'));

    var colorWrap = el('div', 'd-flex align-items-center gap-1');
    colorWrap.id = 'cs-b-color-wrap';
    var color = el('input', 'form-control form-control-sm form-control-color');
    color.type = 'color'; color.id = 'cs-b-color';
    color.value = cfg.colors[id] || defaultColor(def);
    color.setAttribute('aria-label', 'Heading colour');
    color.addEventListener('input', function () { state.config.colors[id] = color.value; commit(true); });
    var dflt = el('button', 'btn btn-sm btn-outline-secondary py-0', 'Default');
    dflt.type = 'button';
    dflt.disabled = !cfg.colors[id];
    dflt.addEventListener('click', function () { delete state.config.colors[id]; commit(); buildBoxSettings(); });
    colorWrap.appendChild(color); colorWrap.appendChild(dflt);
    body.appendChild(field('Heading colour', colorWrap));

    var bold = el('input', 'form-check-input');
    bold.type = 'checkbox'; bold.id = 'cs-b-bold';
    bold.checked = !!cfg.boldHead[id];
    bold.addEventListener('change', function () { if (bold.checked) state.config.boldHead[id] = true; else delete state.config.boldHead[id]; commit(); });
    var boldWrap = el('div', 'form-check mb-0'); boldWrap.appendChild(bold);
    var boldField = field('Bold heading', boldWrap);
    boldField.querySelector('label').htmlFor = 'cs-b-bold';
    body.appendChild(boldField);

    var size = selectOf('cs-b-size', TEXT_SIZES, cfg.text[id] || 'md');
    size.addEventListener('change', function () { if (size.value === 'md') delete state.config.text[id]; else state.config.text[id] = size.value; commit(); });
    body.appendChild(field('Text size', size));

    if (def.custom) {
      var w = cfg.widgets[id];
      var what = WIDGET_TYPES[w.type].label + (w.type === 'latest' ? ': ' + MTYPES[w.settings.mtype]
        : w.type === 'findings' ? ': ' + w.settings.mtypes.map(function (m) { return MTYPES[m]; }).join(', ')
        : w.type === 'links' ? ': ' + w.settings.links.length + ' links' : '');
      var info = el('div', 'small text-body-secondary mt-2', 'Widget \u00b7 ' + what);
      body.appendChild(info);
      var rm = el('button', 'btn btn-sm btn-outline-danger mt-2', 'Remove this widget');
      rm.type = 'button';
      rm.addEventListener('click', function () {
        delete state.config.widgets[id];
        commit();   /* before closing: closing the dialog redraws the panel from the layout */
        if (window.bootstrap) window.bootstrap.Modal.getOrCreateInstance(boxModalEl).hide();
        toast(def.title + ' widget removed.');
      });
      body.appendChild(rm);
    }
    if (def.sorts) {
      var order = selectOf('cs-b-order', { date: 'By date, newest first', type: 'Grouped by type' }, cfg.sort[id] || 'date');
      order.addEventListener('change', function () { if (order.value === 'type') state.config.sort[id] = 'type'; else delete state.config.sort[id]; commit(); });
      body.appendChild(field('Order', order));
    }
  }

  function openBoxSettings(id) {
    editing = id;
    buildBoxSettings();
    if (window.bootstrap) window.bootstrap.Modal.getOrCreateInstance(boxModalEl).show();
  }
  document.getElementById('cs-box-reset').addEventListener('click', function () {
    var cfg = state.config, id = editing;
    [cfg.colors, cfg.text, cfg.boldHead, cfg.sort, cfg.rows].forEach(function (m) { delete m[id]; });
    commit(); buildBoxSettings();
  });

  /* ------------------------------------------------------------------ *
   * 9. Refresh after an addition. The legacy Tickler popup already
   *    broadcasts on a per-patient channel; here every popup does, naming
   *    the box that changed, and the chart reloads only that box.
   * ------------------------------------------------------------------ */
  var CHANNEL = 'carlos_chart_refresh_';
  function openChannel(patient) {
    try { return typeof BroadcastChannel === 'function' ? new BroadcastChannel(CHANNEL + patient) : null; } catch (e) { return null; }
  }
  Object.keys(PATIENTS).forEach(function (p) {
    var ch = openChannel(p);
    if (ch) ch.onmessage = function (e) {
      if (p === state.patient && e.data && defOf(e.data.block)) refreshBlock(e.data.block);
    };
  });
  /* What a popup does after it saves: say which box changed. */
  function announce(block) {
    var ch = openChannel(state.patient);
    if (ch) { ch.postMessage({ block: block }); ch.close(); } else refreshBlock(block);
  }
  function slotOf(id) { return document.querySelector('.cs-slot[data-box="' + id + '"]'); }
  function refreshBlock(id) {
    var patient = state.patient;
    var slot = slotOf(id);
    if (slot) slot.classList.add('is-refreshing');
    setTimeout(function () {
      var def = defOf(id);
      if (patient !== state.patient || !def) return;
      var current = slotOf(id);
      var rows = rowsFor(id);
      if (current && rows.length) {
        var next = renderBox(def, rows);
        current.replaceWith(next);
        enableDrag();
        if (next.classList.contains('is-open')) placeOpen(next);
        renderSearchSummary();
      } else {
        // A newly populated box can leave the drawer or change search placement.
        // Preserve the focused control in any other box through that reflow.
        var focused = document.activeElement;
        var owner = focused.closest('[data-box]');
        var selector = owner && owner.dataset.box;
        var index = owner && Array.from(owner.querySelectorAll('a,button,input')).indexOf(focused);
        var notes = document.getElementById('cs-notes');
        var noteChildren = Array.from(notes.childNodes);
        render();
        notes.replaceChildren.apply(notes, noteChildren);
        var replacement = selector && slotOf(selector);
        var target = replacement && replacement.querySelectorAll('a,button,input')[index];
        if (target) target.focus({ preventScroll: true });
        else if (focused.isConnected && document.activeElement !== focused) focused.focus({ preventScroll: true });
      }
      var s = slotOf(id);
      if (s) { s.classList.add('is-refreshed'); setTimeout(function () { s.classList.remove('is-refreshed'); }, 1800); }
      toast(def.title + ' refreshed.');
    }, 400);
  }

  function clearNew(rows) {
    rows.forEach(function (row) { row.f = row.f.filter(function (f) { return f !== 'new'; }); });
  }

  function validTestDate(text) {
    if (!/^\d{2}-[A-Z][a-z]{2}-\d{4}$/.test(text)) return false;
    var parts = text.split('-');
    var day = Number(parts[0]), month = MONTHS.indexOf(parts[1]), year = Number(parts[2]);
    var date = new Date(year, month, day);
    return date.getFullYear() === year && date.getMonth() === month && date.getDate() === day;
  }

  function today() {
    var d = new Date();
    var mon = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'][d.getMonth()];
    return ('0' + d.getDate()).slice(-2) + '-' + mon + '-' + d.getFullYear();
  }

  var addModalEl = document.getElementById('cs-add-modal');
  var adding = null;
  function input(id, label, opts) {
    var c = el(opts && opts.area ? 'textarea' : 'input', 'form-control form-control-sm');
    c.id = id;
    if (!(opts && opts.area)) c.type = 'text'; else c.rows = 4;
    if (opts && opts.value) c.value = opts.value;
    if (opts && opts.required) c.required = true;
    var w = el('div', 'mb-2');
    var l = el('label', 'form-label', label); l.htmlFor = id;
    w.appendChild(l); w.appendChild(c);
    return w;
  }
  function openAdd(def) {
    adding = def;
    document.getElementById('cs-add-modal-title').textContent = def.add;
    var f = document.getElementById('cs-add-fields');
    f.textContent = '';
    if (def.kind === 'latest' || def.kind === 'findings') {
      if (def.kind === 'findings') {
        var tw = el('div', 'mb-2');
        var tl = el('label', 'form-label', 'Test'); tl.htmlFor = 'cs-a-mtype';
        tw.appendChild(tl);
        tw.appendChild(selectOf('cs-a-mtype', def.mtypes.reduce(function (o, m) { o[m] = MTYPES[m]; return o; }, {}), def.mtypes[0]));
        f.appendChild(tw);
      }
      f.appendChild(input('cs-a-date', 'Test date (DD-Mon-YYYY)', { value: today(), required: true }));
      document.getElementById('cs-a-date').addEventListener('input', function () { this.setCustomValidity(''); });
      f.appendChild(input('cs-a-text', 'Findings, one per line', { area: true, required: true }));
    } else {
      f.appendChild(input('cs-a-text', def.plain ? 'Text' : 'Description', { required: true }));
      if (def.id === 'measurements') f.appendChild(input('cs-a-value', 'Value'));
      if (def.sorts) {
        var w = el('div', 'mb-2');
        var l = el('label', 'form-label', 'Type'); l.htmlFor = 'cs-a-type';
        var sel = selectOf('cs-a-type', DOC_TYPES.reduce(function (o, t) { o[t] = t; return o; }, {}), 'Others');
        w.appendChild(l); w.appendChild(sel); f.appendChild(w);
      }
      if (!def.plain) f.appendChild(input('cs-a-date', 'Date', { value: today() }));
    }
    if (!def.plain) {
      var chk = el('div', 'form-check');
      var cb = el('input', 'form-check-input'); cb.type = 'checkbox'; cb.id = 'cs-a-abn';
      var cl = el('label', 'form-check-label', def.mtype || def.mtypes ? 'First finding is abnormal' : 'Abnormal or urgent'); cl.htmlFor = 'cs-a-abn';
      chk.appendChild(cb); chk.appendChild(cl); f.appendChild(chk);
    }
    if (window.bootstrap) window.bootstrap.Modal.getOrCreateInstance(addModalEl).show();
    setTimeout(function () { var t = document.getElementById('cs-a-text'); if (t) t.focus(); }, 200);
  }
  document.getElementById('cs-add-form').addEventListener('submit', function (e) {
    e.preventDefault();
    var def = adding;
    var val = function (id) { var n = document.getElementById(id); return n ? n.value.trim() : ''; };
    var abn = document.getElementById('cs-a-abn');
    var flags = ['new'].concat(abn && abn.checked ? ['abn'] : []);
    var isTest = def.kind === 'latest' || def.kind === 'findings';
    var store = isTest ? PATIENTS[state.patient].tests : PATIENTS[state.patient].data;
    var key = isTest ? (def.kind === 'latest' ? def.mtype : val('cs-a-mtype')) : def.id;
    var list = store[key] = Array.isArray(store[key]) ? store[key] : [];
    var added;
    if (isTest) {
      if (!validTestDate(val('cs-a-date'))) {
        var date = document.getElementById('cs-a-date');
        date.setCustomValidity('Enter a valid date, for example 03-Nov-2026.');
        date.reportValidity();
        return;
      }
      var lines = val('cs-a-text').split('\n').map(function (x) { return x.trim(); }).filter(Boolean);
      if (!lines.length) return;
      added = lines.map(function (t, i) { return R(t, '', i === 0 ? flags : ['new']); });
      list.unshift({ d: val('cs-a-date'), rows: added });
      list.sort(function (a, b) { return dateKey(b.d) - dateKey(a.d); });
    } else {
      if (!val('cs-a-text')) return;
      var r = R(val('cs-a-text'), def.plain ? '' : val('cs-a-date'), flags, val('cs-a-value'));
      if (def.sorts) r.c = val('cs-a-type');
      list.unshift(r);
      added = [r];
    }
    setTimeout(function () { clearNew(added); }, 3200);
    if (window.bootstrap) window.bootstrap.Modal.getOrCreateInstance(addModalEl).hide();
    /* The mockup's data stands in for the server; the popup only says which box changed. */
    announce(def.id);
  });

  /* ------------------------------------------------------------------ *
   * 9b. Add a widget: pick a type, then its settings. The result is one
   *     entry in the layout's "widgets", placed at the top of a column.
   * ------------------------------------------------------------------ */
  var widgetModalEl = document.getElementById('cs-widget-modal');
  function hasWidgetType(type) { var w = state.config.widgets; return Object.keys(w).some(function (k) { return w[k].type === type; }); }
  function checkList(name, options, checked) {
    var wrap = el('div', 'cs-checks');
    wrap.setAttribute('role', 'group');
    Object.keys(options).forEach(function (k) {
      var id = 'cs-w-' + name + '-' + k;
      var d = el('div', 'form-check');
      var cb = el('input', 'form-check-input'); cb.type = 'checkbox'; cb.id = id; cb.name = name; cb.value = k; cb.checked = checked.indexOf(k) >= 0;
      var l = el('label', 'form-check-label', Array.isArray(options[k]) ? options[k][0] + ' (' + options[k][1] + ')' : options[k] + ' (' + k + ')');
      l.htmlFor = id;
      d.appendChild(cb); d.appendChild(l); wrap.appendChild(d);
    });
    return wrap;
  }
  function spaced(node) { node.classList.add('mb-2'); return node; }
  function buildWidgetForm(type) {
    var f = document.getElementById('cs-widget-fields');
    f.textContent = '';
    var types = {};
    Object.keys(WIDGET_TYPES).forEach(function (k) { types[k] = WIDGET_TYPES[k].label + (WIDGET_TYPES[k].single && hasWidgetType(k) ? ' (already added)' : ''); });
    var sel = selectOf('cs-w-type', types, type);
    sel.addEventListener('change', function () { buildWidgetForm(sel.value); });
    f.appendChild(spaced(field('Type', sel, WIDGET_TYPES[type].help)));
    if (type === 'latest') {
      f.appendChild(spaced(field('Measurement type', selectOf('cs-w-mtype', Object.keys(MTYPES).reduce(function (o, k) { o[k] = MTYPES[k] + ' (' + k + ')'; return o; }, {}), 'MIBI'))));
    } else if (type === 'findings') {
      var g = el('div', 'mb-2'); g.appendChild(el('div', 'form-label', 'Measurement types'));
      g.appendChild(checkList('mtypes', MTYPES, ['CAC', 'CAROT', 'ABI'])); f.appendChild(g);
    } else if (type === 'links') {
      var g2 = el('div', 'mb-2'); g2.appendChild(el('div', 'form-label', 'Links'));
      g2.appendChild(checkList('links', LINKS, ['consultNote', 'echoReq', 'holterReq', 'chads'])); f.appendChild(g2);
    } else if (type === 'ocean') {
      f.appendChild(el('p', 'small text-body-secondary mb-2', hasWidgetType('ocean') ? 'This layout already has the Ocean widget.'
        : 'On the real page this box loads Ocean\'s own toolbar from the clinic\'s Ocean host, as the legacy eChart does. Here it shows stand-ins.'));
    }
    var title = el('input', 'form-control form-control-sm');
    title.id = 'cs-w-title'; title.maxLength = 40; title.placeholder = 'Default: the type or test name';
    f.appendChild(spaced(field('Title', title)));
    f.appendChild(field('Column', selectOf('cs-w-col', REGION_HEADINGS, 'right')));
  }
  document.getElementById('cs-add-widget').addEventListener('click', function () {
    buildWidgetForm('latest');
    if (window.bootstrap) window.bootstrap.Modal.getOrCreateInstance(widgetModalEl).show();
  });
  document.getElementById('cs-widget-form').addEventListener('submit', function (e) {
    e.preventDefault();
    var type = document.getElementById('cs-w-type').value;
    if (WIDGET_TYPES[type].single && hasWidgetType(type)) { toast('This layout already has the ' + WIDGET_TYPES[type].label + ' widget.'); return; }
    var checked = function (name) { return Array.prototype.map.call(document.querySelectorAll('input[name="' + name + '"]:checked'), function (c) { return c.value; }); };
    var settings = {};
    if (type === 'latest') settings.mtype = document.getElementById('cs-w-mtype').value;
    if (type === 'findings') settings.mtypes = checked('mtypes');
    if (type === 'links') settings.links = checked('links');
    var w = cleanWidget({ type: type, title: document.getElementById('cs-w-title').value, settings: settings });
    if (!w) { toast('Pick at least one.'); return; }
    var n = 1;
    while (state.config.widgets['w' + n]) n++;
    var id = 'w' + n, col = document.getElementById('cs-w-col').value;
    state.config.widgets[id] = w;
    state.config.regions[col].unshift(id);
    state.config.modes[id] = 'always';
    if (window.bootstrap) window.bootstrap.Modal.getOrCreateInstance(widgetModalEl).hide();
    commit();
    toast(w.title + ' added to the top of the ' + REGION_HEADINGS[col].toLowerCase() + '.');
  });

  /* ------------------------------------------------------------------ *
   * 9c. Hover. A box opens from its title bar (after the hover delay) and
   *     stays open while the pointer is over it. Its rows are then free for
   *     their own hover detail, and a click on a row opens the item.
   * ------------------------------------------------------------------ */
  var hoverTimer = null;
  var HEAD_SEL = '.cs-slot.can-expand > .cs-box > .cs-head';
  root.addEventListener('mouseover', function (e) {
    if (!root.classList.contains('cs-hover-expand') || dragId) return;
    var head = e.target.closest && e.target.closest(HEAD_SEL);
    if (!head) return;
    var slot = head.parentNode.parentNode;
    if (slot.classList.contains('is-hover')) return;
    clearTimeout(hoverTimer);
    hoverTimer = setTimeout(function () {
      if (!slot.isConnected) return;
      document.querySelectorAll('.cs-slot.is-hover').forEach(function (x) { if (x !== slot) x.classList.remove('is-hover'); });
      placeOpen(slot);
      slot.classList.add('is-hover');
    }, state.config.settings.sizes.hoverDelay);
  });
  root.addEventListener('mouseout', function (e) {
    var head = e.target.closest && e.target.closest(HEAD_SEL);
    if (head && !(e.relatedTarget && head.contains(e.relatedTarget))) clearTimeout(hoverTimer);
    var box = e.target.closest && e.target.closest('.cs-slot.is-hover > .cs-box');
    if (box && !(e.relatedTarget && box.contains(e.relatedTarget))) box.parentNode.classList.remove('is-hover');
  });

  /* Row detail: the whole row (never cut off), its date and what the loader knows about it. */
  var tip = document.getElementById('cs-tip');
  var tipTimer = null;
  function hideTip() { clearTimeout(tipTimer); tip.hidden = true; }
  function showTip(row) {
    if (!row.isConnected || !row.dataset.tip) return;
    tip.textContent = row.dataset.tip;
    tip.hidden = false;
    var r = row.getBoundingClientRect();
    var w = tip.offsetWidth, h = tip.offsetHeight;
    var left = Math.min(Math.max(4, r.left), window.innerWidth - w - 4);
    var top = r.bottom + 2;
    if (top + h > window.innerHeight - 4) top = Math.max(4, r.top - h - 2);
    tip.style.left = left + 'px';
    tip.style.top = top + 'px';
  }
  root.addEventListener('mouseover', function (e) {
    var row = e.target.closest && e.target.closest('.cs-row[data-tip]');
    if (!row || dragId || (e.relatedTarget && row.contains(e.relatedTarget))) return;
    clearTimeout(tipTimer);
    tipTimer = setTimeout(function () { showTip(row); }, 350);
  });
  root.addEventListener('mouseout', function (e) {
    var row = e.target.closest && e.target.closest('.cs-row[data-tip]');
    if (row && !(e.relatedTarget && row.contains(e.relatedTarget))) hideTip();
  });
  root.addEventListener('focusin', function (e) { var row = e.target.closest && e.target.closest('.cs-row[data-tip]'); if (row) showTip(row); else hideTip(); });
  root.addEventListener('focusout', hideTip);
  ['click', 'dragstart'].forEach(function (t) { root.addEventListener(t, hideTip); });
  window.addEventListener('scroll', hideTip, true);
  document.addEventListener('keydown', function (e) { if (e.key === 'Escape') hideTip(); });

  /* ------------------------------------------------------------------ *
   * 9d. New encounter note: the legacy editor's essentials (encounter type,
   *     the "[date .: ]" stamp, Save / Sign & Save / Sign, Save & Bill).
   *     On the real page this is the legacy editor itself, brought in.
   *     Saved notes stay read only.
   * ------------------------------------------------------------------ */
  var ENC_TYPES = ['face to face encounter with client', 'telephone encounter with client', 'video encounter with client',
    'email encounter with client', 'encounter without client'];
  var encType = document.getElementById('cs-enc-type');
  var encText = document.getElementById('cs-enc-text');
  var encStatus = document.getElementById('cs-enc-status');
  ENC_TYPES.forEach(function (t) { var o = el('option', '', t); o.value = t; encType.appendChild(o); });
  function nowTime() { var d = new Date(); return ('0' + d.getHours()).slice(-2) + ':' + ('0' + d.getMinutes()).slice(-2); }
  function stamp() { return '[' + today() + ' .: ]\n'; }
  function resetEditor() {
    encText.value = stamp();
    encStatus.textContent = 'New note';
    document.getElementById('cs-enc-date').textContent = 'Encounter date: ' + today();
  }
  resetEditor();
  encText.addEventListener('input', function () { encStatus.textContent = 'Not saved yet'; });
  document.getElementById('cs-patient-pick').addEventListener('change', resetEditor);
  document.getElementById('cs-editor').addEventListener('submit', function (e) {
    e.preventDefault();
    var how = e.submitter ? e.submitter.value : 'save';
    var text = encText.value.trim();
    if (!text || text === stamp().trim()) { toast('Type the note first.'); encText.focus(); return; }
    var when = today() + ' ' + nowTime();
    var who = 'FAKE-Doctor Carlosdoc';
    PATIENTS[state.patient].notes.unshift({ date: when, type: encType.value, text: text, unsigned: how === 'save',
      sign: (how === 'save' ? 'Saved, not signed, on ' : 'Signed on ') + when + ' by ' + who });
    resetEditor();
    renderNotes();
    renderSearchSummary();
    toast(how === 'bill' ? 'Signed and saved. On the real page the billing screen opens next for this encounter.'
      : how === 'sign' ? 'Note signed and saved.' : 'Note saved. It stays unsigned until it is signed.');
  });

  /* ------------------------------------------------------------------ *
   * 10. Search: filters every box and the notes as you type.
   *     "/" jumps to the search box; Escape clears it.
   * ------------------------------------------------------------------ */
  var searchEl = document.getElementById('cs-search');
  var searchTimer = null;
  searchEl.addEventListener('input', function () {
    clearTimeout(searchTimer);
    searchTimer = setTimeout(function () {
      var q = searchEl.value.trim().toLowerCase();
      state.query = q.length >= 2 ? q : '';
      state.open = {};
      render();
    }, 80);
  });
  searchEl.addEventListener('keydown', function (e) {
    if (e.key === 'Escape') { searchEl.value = ''; state.query = ''; render(); searchEl.blur(); }
  });
  document.addEventListener('keydown', function (e) {
    var t = e.target;
    if (e.key !== '/' || e.ctrlKey || e.metaKey || e.altKey) return;
    if (t && (t.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(t.tagName))) return;
    e.preventDefault();
    searchEl.focus();
  });

  var fontSel = document.getElementById('cs-font');
  Object.keys(FONTS).forEach(function (k) { var o = el('option', '', FONTS[k].label); o.value = k; fontSel.appendChild(o); });
  fontSel.addEventListener('change', function () { state.config.settings.font = fontSel.value; commit(); });

  var presetSel = document.getElementById('cs-preset');
  Object.keys(PRESETS).forEach(function (id) { var o = el('option', '', PRESETS[id].label); o.value = id; presetSel.appendChild(o); });
  presetSel.addEventListener('change', function () { state.config = fromPreset(presetSel.value); state.open = {}; commit(); });
  var layoutPick = document.getElementById('cs-layout-pick');
  Object.keys(PRESETS).forEach(function (id) { var o = el('option', '', 'Layout: ' + PRESETS[id].short); o.value = id; layoutPick.appendChild(o); });
  layoutPick.addEventListener('change', function () {
    /* Keeps the behaviour and size settings; swaps which boxes go where. */
    var settings = state.config.settings;
    var old = state.config;
    state.config = fromPreset(layoutPick.value);
    /* ...and the provider's own widgets, at the top of the same columns. */
    REGIONS.forEach(function (r) {
      var mine = old.regions[r].filter(function (id) { return has(old.widgets, id); });
      mine.forEach(function (id) { state.config.widgets[id] = old.widgets[id]; state.config.modes[id] = old.modes[id]; });
      state.config.regions[r] = mine.concat(state.config.regions[r]);
    });
    state.config.settings = settings;
    state.open = {};
    commit();
  });
  document.getElementById('cs-reset').addEventListener('click', function () { state.config = fromPreset(presetSel.value); state.open = {}; commit(); toast('Layout reset to ' + PRESETS[presetSel.value].label + '.'); });
  document.getElementById('cs-opt-hover').addEventListener('change', function (e) { state.config.settings.expandOnHover = e.target.checked; commit(); });
  document.getElementById('cs-opt-ocean').addEventListener('change', function (e) { state.config.settings.showOcean = e.target.checked; commit(); });
  document.getElementById('cs-opt-fit').addEventListener('change', function (e) { state.config.settings.fitToScreen = e.target.checked; commit(); });
  document.getElementById('cs-opt-empty').addEventListener('change', function (e) { state.config.settings.emptyBoxes = e.target.value; commit(); });
  document.getElementById('cs-scope').addEventListener('change', function (e) {
    toast(e.target.value === 'clinic' ? 'In the real chart, only admins can save the clinic default.' : 'Saving to your own layout.');
  });
  document.getElementById('cs-patient-pick').addEventListener('change', function (e) { state.patient = e.target.value; state.open = {}; render(); });
  /* Box settings apply live; rebuild the panel's table once the dialog closes. */
  boxModalEl.addEventListener('hidden.bs.modal', function () { renderConfig(); });
  document.getElementById('cs-copy').addEventListener('click', function () {
    var ta = document.getElementById('cs-json');
    var text = ta.value;
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(function () { toast('Layout JSON copied.'); }, function () { ta.select(); toast('Press Ctrl+C to copy the selected JSON.'); });
    } else { ta.select(); toast('Press Ctrl+C to copy the selected JSON.'); }
  });

  /* Mockup-only: links and "+" buttons explain what they would open. */
  var toastEl = document.getElementById('cs-toast');
  function toast(msg) {
    document.getElementById('cs-toast-text').textContent = msg;
    if (window.bootstrap) window.bootstrap.Toast.getOrCreateInstance(toastEl, { delay: 2600 }).show();
  }
  root.addEventListener('click', function (e) {
    var t = e.target.closest('[data-toast]');
    if (!t) return;
    e.preventDefault();
    toast(t.getAttribute('data-toast'));
  });

  render();
  renderConfig();
})();
