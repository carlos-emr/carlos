/* CARLOS Rx mockup: drawn with the project's Bootstrap 5.3.8 and Font Awesome Free 6.7.2. FAKE data only. Nothing here talks to a server.
   SPDX-FileCopyrightText: 2026 CARLOS Contributors
   SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
(() => {
/* DRUGS comes from rx-mockup-data.js */
const TODAY = '2026-12-22', LONGDAY = 'December 22, 2026', ME = 'FAKE-Doctor Alex', HELPER = 'FAKE-Nurse Kim';
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const addDays = (d, n) => { const x = new Date(d + 'T12:00:00Z'); x.setUTCDate(x.getUTCDate() + n); return x.toISOString().slice(0, 10); };
const daysAgo = d => Math.round((new Date(TODAY + 'T12:00:00Z') - new Date(d + 'T12:00:00Z')) / 864e5);
const plural = (n, one, many) => `${n} ${n === 1 ? one : many || one + 's'}`;
const cap = s => s.charAt(0).toUpperCase() + s.slice(1).toLowerCase(), list2 = a => a.length < 2 ? a.join('') : a.slice(0, -1).join(', ') + ' and ' + a[a.length - 1];

/* ---------- FAKE patient ---------- */
const ALLERGIES = [
  { id: 'pen', name: 'PENICILLINS', hit: ['AMOXICILLIN'], re: 'Anaphylaxis, hospital 1998', sev: 'Severe', c: 3, from: '1998-06-01', ck: 'Compared with every product that contains a penicillin.' },
  { id: 'sul', name: 'SULFONAMIDES', hit: ['SULFAMETHOXAZOLE'], re: 'Rash', sev: 'Mild', c: 1, from: '2011-02-14', ck: 'Compared with sulfonamide antibiotics only.' },
  { id: 'lat', name: 'Latex', hit: [], re: 'Contact dermatitis', sev: 'Mild', c: 1, from: '2015-09-01', nc: 'Not a drug. Cannot be checked against prescriptions.' },
  { id: 'cod', name: 'CODEINE', hit: ['CODEINE'], re: 'Nausea', sev: 'Mild', c: 1, from: '2016-03-10', ck: 'Compared with every product that contains codeine.', off: { d: '2024-05-14', by: 'FAKE-Nurse Kim', why: 'Side effect, not an allergy' } },
];
/* the first one of the patient's list is used, as today */
const PHARM = [
  { id: 'corner', n: 'FAKE-Corner Pharmacy', a: '100 FAKE Avenue', c: 'Hamilton, ON L8P 2B2', t: '905-555-0155', f: '905-555-0166', note: 'FAKE closes at 18:00 on Saturday' },
  { id: 'harbour', n: 'FAKE-Harbour Pharmacy', a: '200 FAKE Street', c: 'Hamilton, ON L8P 3C3', t: '905-555-0177', f: '905-555-0188' },
  { id: 'lake', n: 'FAKE-Lakeside Pharmacy', a: '12 FAKE Road', c: 'Burlington, ON L7R 1A1', t: '905-555-0190', f: '' },
  { id: 'hill', n: 'FAKE-Hillside Pharmacy', a: '9 FAKE Crescent', c: 'Hamilton, ON L9A 2B2', t: '905-555-0133', f: '905-555-0134' },
  { id: 'hosp', n: 'FAKE-Hospital Pharmacy', a: '1 FAKE Square', c: 'Hamilton, ON L8N 4D4', t: '905-555-0144', f: '905-555-0145' },
];
const DX = ['Atrial fibrillation', 'Hypertension', 'Diabetes', 'Hypothyroidism'];
const MEDS = [
  { id: 'ven', n: 'VENTOLIN HFA 100MCG', ings: ['SALBUTAMOL'], sig: 'Inhale 2 puffs QID PRN', unit: 'puff', q: 30, start: '2026-11-20', left: null, lt: 0, ext: 'Dr. FAKE-Outside' },
  { id: 'mac', n: 'MACROBID 100MG', ings: ['NITROFURANTOIN'], sig: 'Take 1 cap PO BID x 5 days', unit: 'cap', q: 10, start: '2026-11-10', left: 0, end: '2026-11-15', lt: 0 },
  { id: 'syn', n: 'SYNTHROID TAB 88MCG USP', ings: ['LEVOTHYROXINE'], sig: 'Take 1 tab PO daily x 90 days', unit: 'tab', q: 90, start: '2026-10-30', left: 36, end: '2027-01-28', lt: 1, off: '1996-09-09', now: 1, to: 'SYNTHROID 88MCG TABLET', nosub: 1 },
  { id: 'ram', n: 'RAMIPRIL 10MG', ings: ['RAMIPRIL'], sig: 'Take 1 cap PO daily x 90 days', unit: 'cap', q: 90, start: '2026-10-30', left: 36, end: '2027-01-28', lt: 1, rf: ['90', '90'] },
  { id: 'met', n: 'METOPROLOL-L 50MG', ings: ['METOPROLOL'], sig: 'Take 1 tab PO BID x 90 days', unit: 'tab', q: 180, start: '2026-10-30', left: 36, end: '2027-01-28', lt: 1, off: '2014-06-25', now: 12, to: 'METOPROLOL 50MG TABLET', cm: 'FAKE note: dose raised in August' },
  { id: 'war', n: 'TARO-WARFARIN 5MG', ings: ['WARFARIN'], sig: 'Take 1 tab PO once daily x 90 days', unit: 'tab', q: 90, start: '2026-10-30', left: 36, end: '2027-01-28', lt: 1, rs: 'Atrial fibrillation' },
  { id: 'ato', n: 'ATORVASTATIN 40MG', ings: ['ATORVASTATIN'], sig: 'Take 1 tab PO QHS x 90 days', unit: 'tab', q: 90, start: '2026-09-28', left: 4, end: '2026-12-27', lt: 1, px: ['warn', 'Fax failed. Not confirmed as received'] },
  { id: 'mfm', n: 'METFORMIN 500MG', ings: ['METFORMIN'], sig: 'Take 1 tab PO BID x 90 days', unit: 'tab', q: 180, start: '2026-09-12', left: 0, end: '2026-12-11', lt: 1, off: '2012-10-19', now: 14, to: 'METFORMIN 500MG TABLET', px: ['', 'Never printed or faxed'] },
  { id: 'ibu', n: 'IBUPROFEN 400MG', ings: ['IBUPROFEN'], sig: 'Take 1 tab PO TID x 14 days', unit: 'tab', q: 42, start: '2026-08-03', left: 0, end: '2026-08-17', lt: 0, stop: '2026-08-09', why: 'Adverse reaction', com: 'FAKE stomach pain' },
];
const OTHERMEDS = [{ d: '2026-11-02', t: 'Vitamin D 1000 units daily, bought without a prescription' }];
const REASONS = ['Adverse reaction', 'Allergy', 'Cost', 'Discontinued by another physician', 'Dose change', 'Drug interaction', 'Entered in Error', 'Increased risk:benefit ratio', 'Ineffective treatment', 'New scientific evidence', 'No longer necessary', 'Patient request', 'Prescribing error', 'Simplifying treatment', 'Unknown', 'Other'];

/* ---------- interaction rows of these drugs, as shipped (drug data of 2020-05-28). A raises, I lowers; 1 minor, 2 moderate, 3 major; G good, F fair, P poor ---------- */
const IX = { 'AMOXICILLIN|CIPROFLOXACIN': 'A1', 'AMOXICILLIN|METOPROLOL': 'I1', 'AMOXICILLIN|WARFARIN': 'I1G', 'CIPROFLOXACIN|METOPROLOL': 'A1', 'CIPROFLOXACIN|WARFARIN': 'A2G', 'ERYTHROMYCIN|AMOXICILLIN': 'I1', 'ERYTHROMYCIN|METOPROLOL': 'A1', 'ERYTHROMYCIN|WARFARIN': 'A3G', 'HYDROCHLOROTHIAZIDE|SALBUTAMOL': 'A1G', 'IBUPROFEN|HYDROCHLOROTHIAZIDE': 'I1P', 'IBUPROFEN|METOPROLOL': 'I2G', 'IBUPROFEN|WARFARIN': 'A2F', 'METOPROLOL|HYDROCHLOROTHIAZIDE': 'A1P', 'METOPROLOL|SALBUTAMOL': 'I2P', 'METOPROLOL|LEVOTHYROXINE': 'I1P', 'METOPROLOL|WARFARIN': 'A1', 'SALBUTAMOL|HYDROCHLOROTHIAZIDE': 'A1G', 'LEVOTHYROXINE|METOPROLOL': 'I1P', 'LEVOTHYROXINE|WARFARIN': 'A2P' };
const IXNOTE = { 'HYDROCHLOROTHIAZIDE|SALBUTAMOL': ' May potentiate hypokalemia.' };
const HASIX = new Set(Object.keys(IX).flatMap(k => k.split('|')));
/* kidney doses: oscar/oscarRx/RenalDosing.xml, dated December 2006 */
const CLCR = 45, KID = {
  METFORMIN: { rows: [['50 to 60', 'give 50% of dose', 50, 60], ['10 to 49', 'give 25% of dose', 10, 49], ['under 10', 'AVOID', 0, 9]], norm: 'Normal dose: 500-850 mg BID.', note: 'When CLcr is under 50 mL/min: monitor blood glucose BID to QID with any medication change until stable.' },
  CIPROFLOXACIN: { rows: [['5 to 30', '250-500 mg po q18h', 5, 30]] },
  NITROFURANTOIN: { rows: [['under 60', 'AVOID', 0, 59]], note: 'Nitrofurantoin is not effective when CLcr is under 60 mL/min, and the risk of toxicity is increased.' },
};


/* ---- reader ---- */
/* ---------- reads simple directions, for this mockup only: what it cannot read, it says ---------- */
const FREQ = { 'ONCE DAILY': ['once daily', 1], DAILY: ['once daily', 1], 'EVERY DAY': ['once daily', 1], 'ONCE A DAY': ['once daily', 1], OD: ['once daily', 1], 'TWICE DAILY': ['twice daily', 2], 'TWICE A DAY': ['twice daily', 2], BID: ['twice daily', 2], 'THREE TIMES DAILY': ['three times daily', 3], 'THREE TIMES A DAY': ['three times daily', 3], TID: ['three times daily', 3], 'FOUR TIMES DAILY': ['four times daily', 4], 'FOUR TIMES A DAY': ['four times daily', 4], QID: ['four times daily', 4], QHS: ['at bedtime', 1], 'AT BEDTIME': ['at bedtime', 1], QAM: ['in the morning', 1], Q12H: ['every 12 hours', 2], Q8H: ['every 8 hours', 3], Q6H: ['every 6 hours', 4], 'Q4-6H': ['every 4 to 6 hours', 6], Q4H: ['every 4 hours', 6] };
const WORDS = Object.keys(FREQ).filter(k => / /.test(k)), CODES = ['DAILY', 'BID', 'TID', 'QID', 'QHS', 'QAM', 'Q12H', 'Q8H', 'Q6H', 'Q4-6H', 'Q4H'];
const WORDNUM = { one: 1, a: 1, two: 2, three: 3, four: 4, five: 5, six: 6, seven: 7, ten: 10, twelve: 12 };
const METHODS = ['Take', 'Apply', 'Rub well in', 'Inhale', 'Instil', 'Insert', 'Inject', 'Dissolve', 'Chew', 'Use'], ROUTES = ['PO', 'SL', 'SC', 'IM', 'IV', 'INH', 'NAS', 'TOP', 'PATCH', 'PR', 'PV', 'OD', 'OS', 'OU'], UNITS = ['tab', 'cap', 'mL', 'g', 'dose', 'patch', 'supp', 'inhaler', 'bottle', 'tube', 'box'];
const DEFQ = '30', UNITDAYS = { d: 1, day: 1, '/7': 1, w: 7, wk: 7, week: 7, '/52': 7, m: 30, mo: 30, mth: 30, month: 30, '/12': 30, y: 365, yr: 365, year: 365 };
const QOD = 'OD can mean right eye or once daily. Write the intended site and frequency before calculating the quantity.', QTAPER = 'Write the dose, frequency and duration for every dosing step before calculating the quantity.', QDISP = 'Check the written dispensing quantity against the dose and course duration.';
const NOTATION = /(^|[^\d.])\.\d|\d\.0+(?!\d)/;
function parseSig(text, c = {}) {
  let t = String(text || '').trim(), mitte = null;
  if (!t) return { why: 'no directions yet.', empty: 1 };
  if (c.eye && /\bOD\b/i.test(t)) return { ask: QOD, kind: 'od' };
  if (/\btaper as directed\b/i.test(t)) return c.noq ? { why: 'the taper is written "as directed".', ok: 1 } : { ask: QTAPER, kind: 'taper' };
  t = t.replace(/[.,;]?\s*\b(?:mitte|disp(?:ense)?|qty|quantity)\b\.?\s*:?\s*(\d+(?:\.\d+)?)\s*(?:tab(?:let)?s?|cap(?:sule)?s?|mL|g|bottles?|inhalers?|tubes?)?\b\.?/i, (m, n) => { mitte = Number(n); return ''; });
  const steps = []; let noLen = false;
  for (const raw of t.split(/\bthen\b/i)) {
    let p = ' ' + raw.replace(/\bone and (?:a|one)[- ]half\b|\b1 ?½|\b1 1\/2\b/gi, '1.5').replace(/½|\b1\/2\b|\bone[- ]half\b|\bhalf(?: an?)?\b/gi, '0.5').replace(/(^|[^\d.])\.(\d)/g, '$10.$2').replace(/(\d)\.0+(?!\d)/g, '$1').replace(/\b(one|two|three|four|five|six)\b(?=\s+(?:tab|cap|puff|drop|spray))/gi, m => WORDNUM[m.toLowerCase()]).replace(/\b(one|two|three|four|five|six|seven|ten|twelve)\b(?=\s+(?:day|week|month|year))/gi, m => WORDNUM[m.toLowerCase()]) + ' ';
    const eat = re => { const m = p.match(re); if (m) p = p.replace(m[0], ' '); return m; };
    const me = eat(/^\s*(take|inhale|instill?|apply|rub well in|give|use|insert|inject|dissolve|chew)\b/i), rub = me && /^(apply|rub)/i.test(me[1]);
    const cap = eat(/[.,;]?\s*\b(?:max(?:imum)?)\.?\s*(?:of\s*)?(\d+)\s*(?:tab(?:let)?s?|cap(?:sule)?s?)?\s*(?:\/|per|a|in|in a)\s*(?:day|24 ?h(?:ours|rs)?)\b/i), dpw = eat(/\b([1-6])\s*days?\s*(?:a|per|\/)\s*week\b/i);
    const l = eat(/\b(?:x|for)\s*(\d+)\s*(\/7|\/52|\/12|days?|weeks?|months?|years?|wks?|mths?|mos?|yrs?|d|w|m|y)(?![\w\/])/i) || eat(/(?<=\s)(\d+)\s*(\/7|\/52|\/12|days?|weeks?|months?|wks?|d)(?![\w\/])/i), w = l ? null : p.match(/\b(?:x|for)\s*(\d+\s*[a-z\/][a-z0-9\/]*)\b/i);
    const d = eat(/(\d+(?:\.\d+)?)(?:\s*(?:-|to)\s*(\d+(?:\.\d+)?))?\s*(tab(?:let)?s?|cap(?:sule)?s?|puffs?|drops?|sprays?|patch(?:es)?|mL|mg|mcg|units?)\b/i), po = eat(/\b(PO|by mouth|orally|SL|SC|IM|IV|TOP|PR|INH)\b/i), site = eat(/\b(?:in|into|to)?\s*(?:the\s+)?(right|left|both|each)\s+eyes?\b/i) || c.eye && eat(/\b(OS|OU)\b/);
    if (rub) eat(/\b(?:to|on|over)\s+(?:the\s+|affected\s+)?[a-z]+(?:\s+area)?\b/i);
    const f = eat(new RegExp('\\b(' + WORDS.join('|') + '|every day|daily|BID|TID|QID|QHS|QAM|Q12H|Q8H|Q6H|Q4-6H|Q4H|OD)\\b', 'i')), prn = eat(/\b(PRN|as needed|when needed|if needed)\b(?:\s+for\s+[a-z]+)?/i);
    eat(/\bwith (?:food|meals|water)\b/i); eat(/\bin the (?:morning|evening)\b/i);
    if (!d && !rub) return { why: 'no clear dose.', mitte };
    let dose = d ? d[1] : '', max = d && d[2], unit = d ? d[3].toLowerCase().replace(/^tablets?$|^tabs$/, 'tab').replace(/^capsules?$|^caps$/, 'cap') : '', mg = '';
    if (/^(mg|mcg)$/.test(unit)) { const k = c.mg && Number(dose) / c.mg; if (!k || k * 2 % 1 || k > 4) return { why: `the dose is in ${unit}, not in ${esc(c.unit || 'tab')}s.`, mitte }; mg = `${dose} ${unit}`; dose = String(k); unit = c.unit || 'tab'; }
    if (!f) return c.eye ? { ask: 'How often? The directions name no frequency.', kind: 'freq' } : { why: 'no clear frequency.', mitte };
    if (c.eye && !site) return { ask: 'Which eye? The directions name no site.', kind: 'site' };
    if (w) return { why: `"${esc(w[0])}" is not a length this page can read. Write days, weeks or months.`, mitte };
    const rest = p.replace(/[.,;]/g, ' ').replace(/\s+/g, ' ').trim(); if (rest) return { why: `"${esc(rest)}" was not understood. This mockup reads simple directions only.`, mitte };
    if (!l) noLen = true;
    const code = f[1].toUpperCase(), days = l ? Number(l[1]) * UNITDAYS[l[2].toLowerCase().replace(/^(day|week|month|year|wk|mth|mo|yr)s$/, '$1')] : 0, eye = site && ({ left: 'left', os: 'left', right: 'right' }[site[1].toLowerCase()] || 'both');
    steps.push({ meth: me ? /^rub/i.test(me[1]) ? 'Rub well in' : cap1(me[1].replace(/^instill$/i, 'instil')) : '', dose, max, unit, mg, route: eye ? { left: 'OS', right: 'OD', both: 'OU' }[eye] : po ? po[1].replace(/by mouth|orally/i, 'PO').toUpperCase() : '', po: po && /PO|mouth|orally/i.test(po[1]), code: { 'EVERY DAY': 'DAILY', 'AT BEDTIME': 'QHS' }[code] || code, freq: FREQ[code], days, prn: !!prn, eye, cap: cap ? Number(cap[1]) : 0, dpw: dpw ? Number(dpw[1]) : 0 });
  }
  const days = steps.reduce((a, s) => a + s.days, 0), prn = steps.some(s => s.prn), base = { steps, prn, days, mitte };
  if (noLen) base.days = 0;
  if (steps.some(s => !s.unit)) return { ...base, noLen, noQty: 'the directions do not say how much is used each time.' };
  if (steps.some(s => /drop|puff|spray/.test(s.unit))) return { ...base, noLen, noQty: 'drops and puffs do not add up to a bottle or an inhaler.' };
  if (noLen) return { ...base, noLen };
  const raw = steps.reduce((a, s) => a + unitsOf(s), 0), qty = Math.ceil(raw - 1e-9);
  if (mitte != null && mitte !== qty && !c.mok) return { ...base, qty, ask: QDISP, kind: 'disp' };
  return { ...base, qty, raw: raw !== qty ? raw : 0 };
}
const cap1 = s => s.charAt(0).toUpperCase() + s.slice(1).toLowerCase();
const perDayOf = s => { const n = Number(s.max || s.dose) * s.freq[1]; return s.cap ? Math.min(s.cap, n) : n; };
const unitsOf = s => perDayOf(s) * (s.dpw ? Math.floor(s.days / 7) * s.dpw + Math.min(s.days % 7, s.dpw) : s.days);
/* the boxes under "Change how this was read" correct the reading, never the printed words */
function readSig(text, c = {}) {
  const r = parseSig(text, c), o = c.ov; if (!o || r.steps?.length !== 1) return r;
  const s = { ...r.steps[0], ...o, freq: o.code ? FREQ[o.code] : r.steps[0].freq }, days = Number(s.days) || 0, one = { ...s, days, cap: 0 };
  return { ...r, ask: undefined, steps: [one], prn: !!s.prn, days, noLen: !days, qty: r.noQty || !days ? undefined : Math.ceil(unitsOf(one) - 1e-9), raw: 0, noQty: days ? r.noQty : undefined };
}
/* the quantity: typed, else written in the directions, else worked out, else the default. Drops, puffs and creams get no default */
const autoQ = (c, r) => r.mitte != null && !(r.ask && r.kind === 'disp') ? { q: String(r.mitte), by: 'written' } : r.ask || r.empty || r.noQty || c.noq || c.kind ? { q: '', by: '' } : r.qty != null ? { q: String(r.qty), by: 'calc' } : { q: S?.prefs?.q || DEFQ, by: 'default' };
const qOf = c => String(c.qty ?? autoQ(c, readSig(c.sig, c)).q), reps = c => Math.max(0, parseInt(c.rep, 10) || 0);
const endsOn = c => { const r = readSig(c.sig, c); return c.keep ? addDays(c.start, c.keep) : r.days ? addDays(c.start, r.days * (1 + reps(c))) : null; };

/* ---- state ---- */
/* ---------- state ---------- */
let S, seq = 10;
const card = (id, o) => ({ id, lt: 'Unknown', start: TODAY, rep: '0', vals: {}, ans: {}, f: null, ings: [], unit: 'tab', ...o });
const CIPRO = o => card('c1', { n: 'CIPROFLOXACIN 500MG TABLET', g: 'Ciprofloxacin', st: '500 mg', form: 'tablet', mg: 500, ings: ['CIPROFLOXACIN'], sig: 'Take 1 tab PO BID x 7 days', ea: 7.04 / 14, lt: 'No', vals: { ind: 'Urinary tract infection' }, ...o });
const AMOX = o => card('c2', { n: 'AMOXICILLIN 500MG CAPSULE', g: 'Amoxicillin', st: '500 mg', form: 'capsule', mg: 500, ings: ['AMOXICILLIN'], sig: 'Take 1 cap PO TID x 7 days', unit: 'cap', lt: 'No', ...o });
const TOBRA = () => card('c3', { n: 'TOBRAMYCIN 0.3% SOLUTION', g: 'Tobramycin', st: '0.3 %', form: 'solution', ings: ['TOBRAMYCIN'], eye: 1, sig: 'Instil 1 drop OD x 7 days', unit: 'mL', qty: '5', qsrc: 'typed', lt: 'No' });
const PRED = o => card('c4', { n: 'PREDNISONE 5MG TABLET', g: 'Prednisone', st: '5 mg', form: 'tablet', mg: 5, ings: ['PREDNISONE'], sig: 'Take 8 tabs daily x 2 days then 4 tabs daily x 2 days then 2 tabs daily x 4 days', lt: 'No', ...o });
const IBU = () => card('c5', { n: 'IBUPROFEN 400MG TABLET', g: 'Ibuprofen', st: '400 mg', form: 'tablet', mg: 400, ings: ['IBUPROFEN'], sig: 'Take 1 tab PO Q6H PRN', lt: 'No' });
const HCT = o => card('c6', { n: 'HYDROCHLOROTHIAZIDE 12.5MG TABLET', g: 'Hydrochlorothiazide', st: '12.5 mg', form: 'tablet', mg: 12.5, ings: ['HYDROCHLOROTHIAZIDE'], sig: 'Take 1 tab PO daily x 90 days', lt: 'Yes', ...o });
const ERY = () => card('c7', { n: 'ERYTHRO-BASE 250MG TABLET', g: 'Erythromycin', st: '250 mg', form: 'tablet', brand: 'ERYTHRO-BASE', mg: 250, ings: ['ERYTHROMYCIN'], sig: 'Take 1 tab PO QID x 7 days', lt: 'No' });
const EZE = () => card('c8', { n: 'EZETIMIBE 10MG TABLET', g: 'Ezetimibe', st: '10 mg', form: 'tablet', mg: 10, ings: ['EZETIMIBE'], sig: 'Take 1 tab PO daily x 90 days', lt: 'Yes', f: 'lu' });
const CUSTOM = () => card('c9', { n: 'FAKE compounded cream 2% in 60 g base', custom: 1, sig: 'Apply to the elbow BID x 14 days', qty: '60', qsrc: 'typed', unit: 'g', lt: 'No' });
const NOTE = () => card('c10', { n: 'Note', kind: 'note', sig: 'Please prepare all long-term drugs in weekly blister packs.' });
const MFM = () => ({ ...fromProduct('Metformin', '500 mg', 'tablet', ''), id: 'c11' });
const FAVS = [
  { t: 'Amoxicillin 500 mg TID x 7 days', grp: ['Antibiotics'], mk: AMOX, sig: 'Take 1 cap PO TID x 7 days' },
  { t: 'Hydrochlorothiazide 12.5 mg daily x 90 days', grp: [], mk: HCT, sig: 'Take 1 tab PO daily x 90 days' },
  { t: 'Prednisone taper 40 mg over 8 days', grp: [], mk: PRED, sig: 'Take 8 tabs daily x 2 days then 4 tabs daily x 2 days then 2 tabs daily x 4 days' },
];
/* the mockup starts from the same data each time a scene is opened */
const copyAll = l => l.map(x => ({ ...x, ...(x.grp ? { grp: [...x.grp] } : {}) })), FAV0 = copyAll(FAVS), PHARM0 = copyAll(PHARM), RS0 = Object.fromEntries(MEDS.map(m => [m.id, m.rs]));
const refill = (l, from) => l.splice(0, l.length, ...copyAll(from));
const LUCODES = { EZETIMIBE: [['380', "For use in combination with a HMG-CoA reductase inhibitor ('statin') in patients with hypercholesterolemia who have not reached target LDL levels despite the use of maximally tolerated doses."], ['381', 'For use as monotherapy in the management of hypercholesterolemia in patients who are intolerant to HMG-CoA reductase inhibitors or where HMG-CoA reductase inhibitors are contraindicated.']] };
const fromMed = m => card('r' + m.id, { rn: true, med: m.id, n: m.n, ings: m.ings, sig: m.sig, qty: String(m.q), qsrc: 'copied', unit: m.unit, lt: m.lt ? 'Yes' : 'No', off: m.off, now: m.now, to: m.to, mg: Number((m.n.match(/(\d+(?:\.\d+)?)\s*MC?G/) || [])[1]) || null, was: { sig: m.sig, q: String(m.q) }, vals: { nosub: !!m.nosub, rfq: m.rf?.[0], rfd: m.rf?.[1], ind: m.rs } });

/* one rule for "takes now", used by the list, the checks and the charts: not stopped, not deleted, not replaced, and long term, not finished, or without an end date */
const rows = () => [...S.added, ...MEDS];
const stopOf = m => m.stop ? { d: m.stop, why: m.why, com: m.com } : S.stopped.get(m.id);
const gone = m => !!stopOf(m) || S.deleted.has(m.id) || S.replaced.has(m.id);
const isLt = m => !!m.lt !== S.ltOff.has(m.id);
const takes = m => !gone(m) && (isLt(m) || m.left == null || m.left > 0);
const current = () => rows().filter(takes);
const med = id => rows().find(m => m.id === id);
const cof = id => S.cards.find(x => x.id === id);
const open = () => S.cards.filter(c => !c.saved);
const VIEWS = {
  Current: m => !gone(m), All: () => true, Active: m => takes(m), Expired: m => !gone(m) && m.left === 0,
  'Longterm/Acute': m => !gone(m), 'Longterm/Acute/Inactive/External': m => !gone(m),
};
const VTIP = { Current: 'Everything that is not stopped or deleted', All: 'Also stopped, replaced and deleted drugs', Active: 'What the patient takes now', Expired: 'The supply has ended', 'Longterm/Acute': 'The same list in two groups', 'Longterm/Acute/Inactive/External': 'The same list in four groups' };


/* ---- checks ---- */
/* ---------- warnings: one ordered list for a card, a renewal row, Save and the spoken text ---------- */
const EFF = { A: 'raises', I: 'lowers' }, EVI = { G: 'good', F: 'fair', P: 'poor' };
function pairOf(a, b) {
  const c = [[a, b, IX[a + '|' + b]], [b, a, IX[b + '|' + a]]].filter(x => x[2]).sort((x, y) => y[2][1] - x[2][1])[0]; if (!c) return null;
  return { g: Number(c[2][1]), t: `${cap(c[0])} ${EFF[c[2][0]]} the effect of ${c[1].toLowerCase()}. Evidence: ${EVI[c[2][2]] || 'not stated'}.${IXNOTE[c[0] + '|' + c[1]] || ''}` };
}
const renewing = id => S.cards.some(x => x.med === id && !x.saved);
function partners(c) {
  const a = current().filter(m => m.id !== c.med && !renewing(m.id) && m.card !== c.id).map(m => ({ ing: m.ings[0], label: m.ings[0], takes: `Takes ${m.n}: ${m.sig}.` }));
  return a.concat(open().filter(x => x.id !== c.id && x.ings.length === 1).map(x => ({ ing: x.ings[0], label: x.ings[0] + (x.rn ? '' : ' (new, not saved)'), takes: x.rn ? `Takes ${x.n}: ${x.sig}.` : '' })));
}
const nodataFor = c => c.ings.length !== 1 || !HASIX.has(c.ings[0]);
const algOn = () => S.algs.filter(a => !a.off).sort((a, b) => b.c - a.c), algOff = () => S.algs.filter(a => a.off);
const WHY = { allergy: ['Has taken it since without a reaction', 'The allergy entry is wrong or out of date', 'Benefit is greater than the risk', 'Other'], past: ['The reaction was not caused by this drug', 'Benefit is greater than the risk', 'Other'], major: ['Will monitor and adjust the dose', 'Has taken both before without a problem', 'Benefit is greater than the risk', 'Other'] };
function checks(c) {
  if (c.kind === 'note') return [];
  if (S.down) return [{ k: 'ask', chip: 'Not checked', t: 'The drug database is not available. Check allergies and interactions yourself. This is kept with the prescription.' }];
  if (c.custom) return [{ k: 'ask', chip: 'Not checked', t: 'This drug was typed by hand. Allergies, interactions and kidney doses cannot be checked.' }];
  const out = [];
  for (const g of algOn()) {
    const i = c.ings.find(x => g.hit.includes(x) || x === g.name);
    if (i) out.push({ id: 'alg' + g.id, block: g.c === 3 || g.sev === 'Unknown', k: 'allergy', chip: 'Allergy: ' + g.name, t: `${c.ings.length > 1 ? `This product contains ${i}. ` : ''}Reaction: ${g.re || 'not recorded'}`, sev: g, why: WHY.allergy });
    else if (g.nk) out.push({ k: 'ask', chip: 'Not checked: ' + g.name, t: `Reaction: ${esc(g.re || 'not recorded')}. The drug database does not know this name. Review this allergy before prescribing.` });
  }
  if (!algOn().length && !S.nkda) out.push({ k: 'ask', chip: 'Allergies not recorded', t: 'Nothing to compare with. Ask the patient, then add the allergies or NKDA.' });
  const s = rows().find(m => stopOf(m) && m.ings.some(i => c.ings.includes(i)));
  if (s) { const x = stopOf(s), hard = /^(Allergy|Adverse reaction)$/.test(x.why); out.push({ id: 'past', block: hard, k: hard ? 'past hard' : 'past', chip: hard ? 'Stopped before: ' + x.why.toLowerCase() : 'Stopped before', t: `${s.n} was stopped on ${x.d}.${hard ? '' : ' Reason: ' + x.why + '.'}${x.com ? ` "${x.com}"` : ''}`, why: WHY.past }); }
  const hits = nodataFor(c) ? [] : partners(c).map(p => ({ p, r: pairOf(c.ings[0], p.ing) })).filter(x => x.r).sort((a, b) => b.r.g - a.r.g);
  for (const h of hits.filter(x => x.r.g === 3)) out.push({ id: 'major', block: true, k: 'major', chip: 'Major interaction: ' + h.p.label, t: h.r.t, with: h.p.takes, why: WHY.major });
  for (const h of hits.filter(x => x.r.g === 2)) out.push({ k: 'moderate', chip: 'Moderate interaction: ' + h.p.label, t: h.r.t, with: h.p.takes });
  const kid = c.ings.length === 1 && KID[c.ings[0]];
  if (kid) { const r = kid.rows.find(x => CLCR >= x[2] && CLCR <= x[3]), av = r && /AVOID/.test(r[1]); out.push({ k: av ? 'moderate' : 'renal', kid, chip: `Kidney: Clcr ${CLCR}`, row: r, t: r ? `${av ? '<b>AVOID</b>' : cap(r[1])} (${r[0]}). ${kid.norm || ''} <span class="quiet">Dose table from 2006.</span>` : `Not in the dose table from 2006. Its only row is ${kid.rows[0][0]}: ${kid.rows[0][1]}.` }); }
  const dup = current().find(m => m.id !== c.med && !renewing(m.id) && m.card !== c.id && m.ings.some(i => c.ings.includes(i))), twin = open().find(x => x.id !== c.id && x.ings.some(i => c.ings.includes(i)));
  if (dup) out.push({ k: 'dup', dup, chip: 'Already takes ' + dup.n, t: `${dup.sig}${dup.end && dup.left === 0 ? `, supply ended ${dup.end}` : ''}.` });
  if (twin) out.push({ k: 'dup', chip: 'Twice in this prescription', t: `${twin.n} has the same ingredient.` });
  const min = hits.filter(x => x.r.g === 1);
  if (min.length) out.push({ k: 'minor', chip: 'Minor interaction: ' + min.map(h => h.p.label).join(', '), min: min.map(h => [h.p.label, h.r.t]) });
  return out;
}
/* what Save waits for: an unanswered warning or question, a missing name, and (asked once, at Save) missing directions or quantity */
const blocks = c => c.kind === 'note' || c.saved ? [] : [...checks(c).filter(a => a.block && !c.ans[a.id]?.ok).map(a => a.id), ...(readSig(c.sig, c).ask ? ['sig'] : [])];
const gaps = c => c.saved ? [] : c.kind === 'note' ? c.sig.trim() ? [] : ['note'] : [...(c.custom && !c.n.trim() ? ['name'] : []), ...(!c.sig.trim() && !c.nosig ? ['sig'] : []), ...(!qOf(c) && !c.noq ? ['qty'] : [])];


/* ---- pieces ---- */
/* ---------- pieces: Bootstrap 5.3.8 components and Font Awesome Free 6.7.2 icons, as the project ships them ---------- */
const ic = (n, x = '') => `<i class="fa-solid fa-${n}${x ? ' ' + x : ''}" aria-hidden="true"></i>`;
const lk = (label, a, id, x = '', i = '') => `<button type="button" class="btn btn-link" data-a="${a}"${id ? ` data-id="${id}"` : ''} ${x}>${i ? ic(i) + ' ' : ''}${label}</button>`;
/* raw controls get the Bootstrap classes here, so that no template can forget them */
const bs = h => h.replace(/<(input|textarea|select)\b(?![^>]*\sclass=)/g, (m, t) => `${m} class="form-${t === 'select' ? 'select' : 'control'}"`).replace(/<input class="form-control"([^>]*type="(?:checkbox|radio)")/g, '<input class="form-check-input"$1');
const F = (l, html, cls = '') => `<label class="f ${cls}"><span class="form-label">${l}</span>${html}</label>`;
const sel = (o, v, x = '') => `<select ${x}>${o.map(y => `<option ${y === v ? 'selected' : ''}>${y}</option>`).join('')}</select>`;
const cb = (l, on, a = '', type = 'checkbox') => `<label class="form-check"><input type="${type}" ${on ? 'checked' : ''} ${a}><span class="form-check-label">${l}</span></label>`;
const badge = (c, t, i = '') => `<span class="badge ${c}">${i ? ic(i) + ' ' : ''}${t}</span>`;
const TONE = { warn: 'bg-warning-subtle text-warning-emphasis border border-warning', grey: 'bg-secondary-subtle text-body border', ok: 'bg-success-subtle text-success-emphasis border border-success-subtle', stop: 'bg-secondary-subtle text-body border border-secondary', lt: 'text-bg-success', new: 'text-bg-primary', ext: 'b-ext border', soon: 'b-soon border', '': 'bg-white text-body border border-secondary-subtle' };
const tag = (c, h, i) => badge(TONE[c] ?? TONE[''], h, i);
/* a message: colour, icon and words say the same thing */
const ALERT = { red: ['danger', 'circle-exclamation'], amb: ['warning', 'triangle-exclamation'], ok: ['success', 'circle-check'], inf: ['info', 'circle-info'] };
const msg = (c, h, d = '', x = '') => `<div class="alert alert-${ALERT[c][0]}" ${x}>${ic(ALERT[c][1])}<div class="tx">${h}</div>${d ? `<div class="do">${d}</div>` : ''}</div>`;
const vi = (c, k, x = '') => `<input data-i="v" data-k="${k}" data-id="${c.id}" value="${esc(c.vals[k] || '')}" ${x}>`;
const vs = (c, k, o) => sel(o, c.vals[k] || o[0], `data-c="v" data-k="${k}" data-id="${c.id}"`);
const pi = (k, x = '') => `<input data-i="p" data-k="${k}" value="${esc(S.pv[k] || '')}" ${x}>`;
const ph = id => PHARM.find(p => p.id === id), phNow = () => ph(S.phs[0]);
const bar = () => `<header class="pt"><h1 class="nm">${ic('prescription')} <span class="sr">Rx: </span>FAKE-Alder, FAKE-Ruth</h1>
  <span>F &nbsp;75 y &nbsp;<span class="k">DOB</span> 1951-04-17</span>
  <span class="ph">${S.ro ? `<span class="k">Pharmacy</span> ${esc(phNow()?.n || 'none chosen')}` : `${lk('Pharmacy:', 'panel', '', 'data-v="pharmacy"')} <select class="form-select" aria-label="Pharmacy" data-c="ph">${S.phs.map(i => `<option value="${i}">${esc(ph(i).n)}</option>`).join('') || '<option>None chosen</option>'}</select>`}</span>
  <span class="ms"><span class="k">Weight</span> 68 kg (2026-11-02) &nbsp;<span class="k">eGFR</span> 48 (2026-10-19)</span>
  <span class="sp">${lk('What moved?', 'panel', '', 'data-v="moved"')}${lk('Preferences', 'panel', '', 'data-v="pref"', 'gear')}<button type="button" class="btn btn-outline-primary btn-sm" data-a="legacy">Open legacy Rx</button></span></header>`;
const sevTag = a => `<span class="badge sev${a.c}">${a.sev === 'Unknown' ? 'Severity unknown' : a.sev}</span>`;
const box = (c, t, n, more, body) => `<section class="card box" style="--c:var(--${c})"><h2 class="card-header">${t}${n != null ? ` <span>(${n})</span>` : ''}${more}</h2>${body}</section>`;
const boxBtn = (l, a, v, name) => `<button type="button" class="btn btn-link n" data-a="${a}" data-v="${v}" aria-label="${name}">${l}</button>`;
const allergyBox = (list = algOn()) => box('allergy', 'Active Allergies', list.length || null, boxBtn('Open', 'panel', 'allergies', 'Open allergies'), !list.length ? S.nkda ? '<div class="none"><b>No known allergies</b><br>Recorded today</div>' : msg('amb', '<b>Not recorded.</b> Ask the patient, then add the allergies or NKDA.') : `<ul class="list-group list-group-flush">${list.map(a => `<li class="list-group-item ${a.c === 3 ? 'al-row3' : ''}"><span class="al-name">${esc(a.name)}</span> ${sevTag(a)}<br>${esc(a.re)}${a.nc ? `<br><span class="warnt">${esc(a.nc)}</span>` : ''}</li>`).join('')}</ul>`);
/* favourites under their groups, as today; a group can be folded */
const favGroups = all => S.grps.map(g => [g, FAVS.filter(f => f.grp.includes(g))]).concat([['Ungrouped', FAVS.filter(f => !f.grp.length)]]).filter(x => all || x[1].length);
/* a postal code is never cut in two */
const pcode = t => esc(t).replace(/([A-Z]\d[A-Z]) (\d[A-Z]\d)/g, '$1\u00a0$2');
const left = () => `<aside class="left" aria-label="Allergies, history and favourites">${allergyBox()}
  ${box('db', 'Disease Registry', null, '', `<ul class="list-group list-group-flush">${DX.map(d => `<li class="list-group-item">${d}</li>`).join('')}</ul>`)}
  ${box('history', 'Medical History', null, '', '<div class="none">None recorded</div>')}
  ${S.ro ? '' : box('fav', 'Favourites', null, boxBtn('Edit', 'panel', 'favs', 'Edit favourites'), favGroups().map(([g, l]) => `<h3 class="fg"><button type="button" class="btn btn-link" data-a="fold" data-v="${esc(g)}" aria-expanded="${!S.fold.has(g)}">${ic(S.fold.has(g) ? 'chevron-right' : 'chevron-down')} ${esc(g)}</button></h3>${S.fold.has(g) ? '' : `<ul class="list-group list-group-flush">${l.map(f => `<li class="list-group-item"><button type="button" class="btn btn-link fv" data-a="fav" data-v="${FAVS.indexOf(f)}">${esc(f.t)}</button></li>`).join('')}</ul>`}`).join(''))}</aside>`;


/* ---- search ---- */
/* ---------- drug search ---------- */
function matches() {
  const words = S.q.trim().toLowerCase().split(/\s+/).filter(Boolean);
  if (S.q.trim().length < 3) return null;
  const hit = t => { const x = t.toLowerCase(); return S.exact ? x.split(/[^a-z0-9.\/]+/).join(' ').startsWith(words.join(' ')) : words.every(w => x.includes(w)); }, out = []; let off = 0;
  for (const d of DRUGS) {
    const r = [];
    for (const [st, form, brands, dead] of d.rows) {
      if (hit(`${d.g} ${st} ${form}`)) { off += dead; if (brands.length) r.push({ st, form, n: brands.length }); else if (S.off) r.push({ st, form, n: 0, gone: dead }); }
      else for (const b of brands) if (hit(`${b[0]} ${st} ${form}`)) r.push({ st, form, brand: b[0], co: b[1] });
    }
    if (r.length) out.push({ g: d.g, rows: r });
  }
  return { own: MEDS.filter(m => !gone(m) && !renewing(m.id) && hit(`${m.n} ${m.ings.join(' ')}`)), favs: FAVS.filter(f => hit(f.t)), groups: out, off };
}
const sugBox = (top, body) => `<div class="sug dropdown-menu show"><div class="top">${top}</div>${body}</div>`;
function sugHtml() {
  if (!S.sug) return '';
  if (S.down) return sugBox('<b>Drug search is not available.</b>', `<div class="nohit"><span>Renew from the list below, use a favourite, or add the drug by hand.</span><button type="button" class="btn btn-outline-secondary btn-sm" data-a="custom">${ic('pencil')} CustomDrug</button></div>`);
  const m = matches();
  if (!m) return sugBox('Type at least 3 letters.', '');
  const total = m.groups.reduce((a, g) => a + g.rows.length, 0);
  if (!total && !m.favs.length && !m.own.length) return sugBox('<b>No drug matches this search.</b>', `<div class="nohit"><span>Check the spelling. The list ends in May 2020, so a newer drug is not in it. You can add "${esc(S.q)}" by hand. It is then not checked for allergies or interactions.</span><button type="button" class="btn btn-outline-secondary btn-sm" data-a="custom">${ic('pencil')} CustomDrug</button><span class="quiet">This mockup holds only a few drugs. Try amoxicillin, ciprofloxacin or metformin.</span></div>`);
  const hl = t => { let h = esc(t); for (const w of S.q.trim().split(/\s+/)) if (w.length > 1) h = h.replace(new RegExp('(' + w.replace(/[^\w.]/g, '') + ')', 'i'), '<mark>$1</mark>'); return h; };
  let i = 0; const o = (cls, html, d, name) => { const on = i === S.hi; const h = `<div class="opt dropdown-item ${cls}${on ? ' active' : ''}" role="option" id="o${i}" aria-selected="${on}" data-a="pick" ${d}>${name ? `<span class="sr">${esc(name)}</span> ` : ''}${html}</div>`; i++; return h; };
  const grp = t => `<div class="dropdown-header" role="presentation">${t}</div>`;
  let h = '<div role="listbox" id="sug" aria-label="Matching drugs">';
  if (m.own.length) h += grp('This patient takes') + m.own.map(x => o('fav', `<span class="nm2"><b>${hl(x.n)}</b> ${esc(x.sig)}</span> ${tag('', 'ReRx', 'repeat')}`, `data-v="own:${x.id}"`)).join('');
  if (m.favs.length) h += grp('Your favourites') + m.favs.map(f => o('fav', `<span class="nm2">${hl(f.t)}</span> ${tag('', 'Favourite', 'star')}`, `data-v="fav:${FAVS.indexOf(f)}"`)).join('');
  for (const g of m.groups) h += grp(hl(g.g)) + g.rows.map(r => o(r.n === 0 ? 'off' : '', `<span class="st">${esc(r.st)}</span> <span class="nm2">${esc(r.form)}${/ with /.test(g.g) ? `, ${esc(g.g.toLowerCase())}` : ''}${r.brand ? ` &nbsp;<b>${hl(r.brand)}</b>` : ''}</span> ${tag('', r.brand ? esc(r.co) : r.n ? plural(r.n, 'product') : `No longer sold (${r.gone})`)}`, `data-v="${esc(g.g)}|${esc(r.st)}|${esc(r.form)}|${esc(r.brand || '')}"`, / with /.test(g.g) ? '' : g.g)).join('');
  return sugBox(`<b>All ${total} choices are shown</b><span class="opts">${cb('Start of the name only', S.exact, 'data-a="exact"')}${m.off ? cb(`Also no longer sold (${m.off})`, S.off, 'data-a="off"') : ''}</span>`, h + '</div>');
}
const OK = t => `<span>${ic('circle-check', 'okc')} ${t}</span>`, NOK = t => `<span>${ic('circle-question', 'noc')} ${t}</span>`;
function countLine() {
  const o = open().filter(c => c.kind !== 'note'), wait = o.filter(c => blocks(c).length), n = open().length, cur = current(), nd = cur.filter(m => !HASIX.has(m.ings[0])).map(m => m.ings[0]), nc = algOn().filter(a => a.nc || a.nk);
  if (!n) return `<div class="chk" id="count">${S.cards.length ? '<span>Saved. Nothing new to save.</span>' : `<span>Type at least 3 letters to find a drug.</span><span class="warnt">${ic('triangle-exclamation')} <b>Drug data is from 2020-05-28.</b> Newer drugs are missing.</span>`}</div>`;
  const mine = o.filter(c => !c.custom && nodataFor(c)).map(c => c.ings.join(' with ')), some = nd.length || mine.length, t = `Interactions checked with ${cur.length - nd.length} of ${cur.length} current drugs${o.length > 1 ? ' and with each other' : ''}. ${some ? `<button type="button" class="btn btn-link warnt" data-a="cover" aria-expanded="${S.cover}">What was not checked?</button>` : ''}`;
  const chk = S.down || !o.length ? '' : (some ? NOK : OK)(t) + (nc.length ? NOK(`<span class="warnt">${nc.length === 1 ? '1 allergy' : nc.length + ' allergies'} cannot be checked: ${esc(list2(nc.map(a => a.name)))}</span>`) : '');
  return `<div class="chk" id="count"><b>${plural(n, 'prescription')} not saved yet</b>${wait.length ? `<span class="redt">${ic('circle-exclamation')} ${wait.length === 1 ? esc(wait[0].n) + ' needs' : wait.length + ' need'} your answer before you can save</span>` : ''}${chk}</div>${S.cover ? `<div class="chk warnt"><span>No interaction data for ${list2([...new Set(mine.concat(nd))])}. CARLOS does not check pregnancy, breastfeeding, children's doses or maximum doses.</span></div>` : ''}`;
}
const names = a => a.length > 3 ? plural(a.length, 'prescription') : list2(a.map(x => esc(x.n)));
const pxLine = r => r.fax?.st === 'queued' ? `Faxed to ${r.fax.to} at ${r.fax.at}: in the queue.` : r.fax?.st === 'delivered' ? `Faxed to ${r.fax.to} at ${r.fax.at}: ${r.fax.how || 'delivered'}.` : r.fax?.st === 'unsure' ? `<b>The fax of ${r.fax.at} is not confirmed.</b> It may already be with the pharmacy.` : r.fax?.st === 'failed' ? `<b>The fax of ${r.fax.at} did not arrive.</b>` : r.printed.length ? `Printed at ${list2(r.printed)}.` : `<b>${r.items.length > 1 ? 'They have' : 'It has'} not been printed or faxed.</b>${S.sign === 'screen' && r.drawn ? ' You signed, but nothing was sent.' : ''}`;
const b2 = (kind, label, a, x = '', i = '') => `<button type="button" class="btn btn-${kind} btn-sm" data-a="${a}" ${x}>${i ? ic(i) + ' ' : ''}${label}</button>`;
const banner = () => ({
  saved: () => { const r = S.rx, done = r.printed.length || r.fax; return msg(r.fax?.st === 'unsure' || !done ? 'amb' : 'ok', `<b>Saved at ${r.at}.</b> ${names(r.items)} ${r.items.length > 1 ? 'are' : 'is'} in the drug profile and in the chart. ${pxLine(r)}`, b2('secondary', r.fax?.st === 'unsure' ? 'Check the fax' : done ? 'Print or fax again' : 'Print or fax', 'reopen', '', 'print') + b2('outline-secondary', 'Close', 'msg0'), 'id="savedmsg"'); },
  lost: () => msg('inf', '<b>CARLOS is asking the server whether the prescription was saved.</b> Save is off until the server answers.', '', 'role="status"'),
  conflict: () => msg('red', "<b>The prescription was NOT saved.</b> Another window changed this patient's draft at 10:39: it added RAMIPRIL 10MG and changed the quantity of CIPROFLOXACIN from 14 to 20. Your entries are still shown below. Save is off until you choose.", b2('secondary', 'Load the other draft', 'theirs') + b2('outline-secondary', 'Keep mine', 'mine')),
  dup: () => msg('amb', `<b>${esc(S.dup)} is already in this prescription.</b> Change that card if you need another dose.`, b2('outline-secondary', 'Close', 'msg0')),
  unstaged: () => msg('amb', `<b>There ${S.rr.size === 1 ? 'is 1 unstaged ReRx drug' : `are ${S.rr.size} unstaged ReRx drugs`}:</b> ${[...S.rr].map(i => esc(med(i).n)).join(', ')}. If you save now, ${S.rr.size === 1 ? 'it is' : 'they are'} not prescribed again.`, b2('secondary', 'Stage Medication', 'stage') + b2('outline-secondary', 'Save without', 'saveanyway')),
}[S.msg] || (() => ''))();
const textBan = () => S.mt ? msg(S.mt.c || 'amb', S.mt.t, (S.mt.undo ? b2('outline-secondary', 'Undo', 'undo', 'id="undo"', 'rotate-left') : '') + b2('outline-secondary', 'Close', 'mt0')) : '';
const downBan = () => S.down ? msg('red', `<b>The drug database is not available.</b> Drug search, allergy checks and interaction checks are off.${S.tried ? ' Tried again at 10:43.' : ''}<ul><li>You can still renew from the list, use a favourite or CustomDrug, print and fax.</li><li>Prescriptions written now are marked "Not checked for allergies or interactions", here and in the drug profile.</li></ul>`, b2('outline-secondary', 'Try again', 'retry', '', 'arrows-rotate')) : '';
const hold = () => /conflict|lost/.test(S.msg || '') ? 'disabled' : '';
const saveBtns = x => `<button type="button" class="btn btn-primary" data-a="saveprint" ${hold()} ${x}>${ic('print')} Save And Print</button><button type="button" class="btn btn-secondary" data-a="save" ${hold()} ${x}>${ic('floppy-disk')} Save</button>`;
const tb = (l, a, i, t) => `<button type="button" class="btn btn-secondary" data-a="${a}" ${t ? `title="${t}"` : ''}>${ic(i)} ${l}</button>`;
const search = () => S.ro ? `<div class="srch">${msg('inf', '<b>You may read prescriptions, but not write them.</b> Under Reprint you can print one again or fax it again. You can also print the drug profile.')}</div>` : `<div class="srch"><div class="srow"><label for="q" class="form-label">Drug Name:</label><div class="fld"><input id="q" type="text" role="combobox" aria-expanded="${!!S.sug}" aria-controls="sug" aria-autocomplete="list" ${S.sug && S.hi >= 0 ? `aria-activedescendant="o${S.hi}"` : ''} aria-describedby="count" autocomplete="off" value="${esc(S.q)}">${sugHtml()}</div>
  ${tb('Search', 'search', 'magnifying-glass')}${tb('CustomDrug', 'custom', 'pencil', 'Write a drug that is not in the list')}${tb('Note', 'note', 'note-sticky', 'A line of text for the pharmacy')}${tb('Reset', 'reset', 'eraser', 'Clear all new prescriptions. Undo is offered.')}<span class="sep"></span>${saveBtns('')}</div>${countLine()}</div>`;


/* ---- profile ---- */
/* ---------- drug profile ---------- */
function daysCell(m) {
  const x = stopOf(m); if (x) return `Stopped ${x.d === TODAY ? 'today' : x.d}`; if (S.deleted.has(m.id)) return 'Deleted today'; if (S.replaced.has(m.id)) return 'Renewed today';
  if (m.left == null) return 'No end date'; if (m.left > 0) return m.left <= 30 ? `<b>${m.left}</b>` : String(m.left);
  return `0 <span class="quiet">ended ${plural(daysAgo(m.end), 'day')} ago</span>`;
}
const pxTag = r => r.fax?.st === 'queued' ? ['', `Fax in the queue since ${r.fax.at}`, 'fax'] : r.fax?.st === 'delivered' ? null : r.fax?.st === 'unsure' ? ['warn', 'Fax not confirmed', 'fax'] : r.fax?.st === 'failed' ? ['warn', 'Fax failed. Not confirmed as received', 'fax'] : r.printed.length ? null : ['', 'Not printed or faxed yet', 'print'];
const act = (m, l, a, w, off) => `<td class="act">${off ? '' : `<button type="button" class="btn btn-link" data-a="${a}" data-id="${m.id}" aria-label="${w} ${esc(m.n)}">${l}</button>`}</td>`;
function row(m) {
  const x = stopOf(m), off = gone(m), all = S.allCols, on = isLt(m), soon = !off && m.left > 0 && m.left <= 30, px = m.isNew ? pxTag(S.rx) : m.px, nm = esc(m.n), ro = S.ro;
  const cls = [x || S.deleted.has(m.id) ? 'disc' : off ? 'exp' : m.ext ? 'ext' : m.left === 0 && !on ? 'exp' : '', on && !off ? 'ltm' : '', soon ? 'soon' : '', S.rr.has(m.id) ? 'table-primary' : ''].join(' ').trim();
  const tags = [m.isNew ? tag('new', 'New today') : '', S.replaced.has(m.id) ? tag('grey', 'Renewed today', 'repeat') : '', S.deleted.has(m.id) ? tag('stop', 'Entered in Error', 'ban') : '', x ? tag('stop', `Stopped: ${esc(x.why)}`, 'ban') : '', soon ? tag('soon', 'Runs out soon', 'clock') : '', m.nochk ? tag('warn', m.nochk, 'circle-question') : '', px && !off ? tag(px[0], px[1], px[2]) : '', m.ext && !all ? tag('ext', `Outside provider: ${esc(m.ext)}`, 'user-doctor') : ''].join('');
  const lt = off || ro ? on ? 'Yes' : 'No' : `<label class="form-check form-switch"><input class="form-check-input" type="checkbox" role="switch" ${on ? 'checked' : ''} aria-label="Long term, ${nm}" data-a="ltsw" data-id="${m.id}"><span class="form-check-label">${on ? 'Yes' : 'No'}</span></label>`;
  return `<tr class="${cls}">${all ? `<td class="d">${m.start}</td>` : ''}<td class="d">${m.start}</td><td class="d">${daysCell(m)}</td><td>${lt}</td>
    <td class="med"><button type="button" class="btn btn-link mn" data-a="hist" data-id="${m.id}" title="Drug history">${nm}</button> <span>${esc(m.sig)}</span> <span class="quiet">${m.kind ? '' : `Qty:${esc(m.q || '')} Repeats:${m.rep || 0}`}</span>${m.rs ? ` <button type="button" class="btn btn-link rs" data-a="pane" data-v="reason" data-id="${m.id}" aria-label="Reason: ${esc(m.rs)}, for ${nm}">Reason: ${esc(m.rs)}</button>` : ''}${m.cm || x?.com ? ` <span class="quiet">${ic('comment')} "${esc(x?.com || m.cm)}"</span>` : ''} <span class="tags">${tags}</span></td>
    ${ro ? '' : `<td class="act">${S.deleted.has(m.id) || S.replaced.has(m.id) ? '' : `<label class="form-check"><input class="form-check-input" type="checkbox" data-a="rr" data-id="${m.id}" ${S.rr.has(m.id) ? 'checked' : ''}><span class="form-check-label">ReRx<span class="sr"> ${nm}</span></span></label>`}</td>${act(m, 'Del', 'del', 'Del: delete', off)}${act(m, 'Discon', 'stop', 'Discon: discontinue', off)}`}
    ${all ? `<td>${ro ? esc(m.rs || '') : `<button type="button" class="btn btn-link" data-a="pane" data-v="reason" data-id="${m.id}" aria-label="${m.rs ? 'Change the' : 'Add a'} reason for ${nm}">${m.rs ? 'Change' : 'Add'}</button>`}</td><td>unknown</td><td>${esc(m.ext || 'local')}</td><td><label class="form-check"><input class="form-check-input" type="checkbox" aria-label="Hide ${nm} from CPP" ${ro ? 'disabled' : ''}></label></td>` : ''}<td class="act pos"><button type="button" class="btn btn-link" data-a="menu" data-id="${m.id}" aria-expanded="${S.menu === m.id}" aria-label="More for ${nm}">${ic('ellipsis')} More</button>${S.menu === m.id ? menu(m) : ''}</td></tr>`;
}
const menu = m => `<div class="dropdown-menu show rowmenu">${[['Reason', m.rs || 'none', 'pane', 'reason'], ['Comment', m.cm ? 'yes' : 'none', 'pane', 'details'], ['Past Med', 'unknown', 'pane', 'details'], ['Location Prescribed', m.ext || 'local', 'pane', 'details'], ['Hide from CPP', 'no', 'pane', 'details'], ['Entered Date', m.start, 'pane', 'details'], ['Drug history', '', 'hist'], ['Drug Information', '', 'nd', 'Drug Information opens in its own window, as today.'], ['All details', '', 'pane', 'details']].map(x => `<button type="button" class="dropdown-item" data-a="${x[2]}" data-v="${x[3] || ''}" data-id="${m.id}">${x[0]}<span class="v">${esc(x[1])}</span></button>`).join('')}</div>`;
const SORTS = { 'Start Date': m => m.start, 'Days to Exp': m => m.left == null ? 9999 : m.left, 'LT Med': m => isLt(m) ? 0 : 1, Medication: m => m.n };
const sorted = l => { const s = S.sort; if (!s) return l; const f = SORTS[s.k]; return [...l].sort((a, b) => (f(a) < f(b) ? -1 : f(a) > f(b) ? 1 : 0) * s.d); };
const th = t => { const s = S.sort?.k === t ? S.sort.d : 0; return `<th scope="col" ${s ? `aria-sort="${s > 0 ? 'ascending' : 'descending'}"` : ''}><button type="button" class="btn btn-link" data-a="sort" data-v="${t}" title="Sort by ${t}">${t} ${ic(s > 0 ? 'sort-up' : s < 0 ? 'sort-down' : 'sort', s ? '' : 'dim')}</button></th>`; };
const TBL = 'table table-sm table-striped align-middle prof';
const table = (l, capt) => `<div class="scrollx" ${S.allCols ? 'tabindex="0" role="region" aria-label="Drug profile, all columns"' : ''}><table class="${TBL}"><caption class="sr">${capt}</caption><thead><tr>${S.allCols ? '<th scope="col">Entered Date</th>' : ''}${Object.keys(SORTS).map(th).join('')}${S.ro ? '' : '<th scope="col">Represcribe</th><th scope="col">Delete</th><th scope="col">Discontinue</th>'}${S.allCols ? '<th scope="col">Reason</th><th scope="col">Past Med</th><th scope="col">Location Prescribed</th><th scope="col">Hide from CPP</th>' : ''}<th scope="col"><span class="sr">More</span></th></tr></thead><tbody>${sorted(l).map(row).join('')}</tbody></table></div>`;
const ltList = () => MEDS.filter(m => !gone(m) && isLt(m) && !renewing(m.id));
/* earlier prescriptions: who wrote it, where it went, every print and fax */
const firstPrintBlocked = rx => S.ro && !rx.printed.length && !rx.fax;
const FIRST_PRINT_NOTICE = 'This prescription was never printed or faxed. Only a person who may prescribe can do that.';
const CP = 'FAKE-Corner Pharmacy', OLDRX = [
  { d: '2026-11-10', ids: ['mac'], to: CP, st: ['ok', 'Faxed: delivered', 'circle-check'], log: [['2026-11-10 14:07', `Faxed to ${CP}: delivered`, ME]] },
  { d: '2026-10-30', ids: ['syn', 'ram', 'met', 'war'], to: CP, st: ['grey', 'Printed 2 times', 'print'], log: [['2026-10-30 09:31', 'Printed', ME], ['2026-11-02 10:15', 'Printed', 'FAKE-Nurse Kim']] },
  { d: '2026-09-28', ids: ['ato'], to: CP, st: ['warn', 'Fax failed. Not confirmed as received', 'triangle-exclamation'], log: [['2026-09-28 11:20', `Fax to ${CP} failed`, ME]] },
  { d: '2026-09-12', ids: ['mfm'], to: '', st: ['warn', 'Never printed or faxed', 'triangle-exclamation'], log: [] },
  { d: '2026-08-03', ids: ['ibu'], to: CP, st: ['grey', 'Printed once', 'print'], log: [['2026-08-03 15:12', 'Printed', ME]] },
];
function reprint() {
  const f = S.rq.trim().toLowerCase(), hit = t => !f || t.toLowerCase().includes(f);
  const line = m => `<li><b>${esc(m.n)}</b> ${esc(m.sig)} <span class="quiet">${m.kind ? '' : `Qty:${esc(m.q || '')} Repeats:${m.rep || 0}`}</span>${stopOf(m) ? ' ' + tag('stop', `Stopped ${stopOf(m).d}: ${esc(stopOf(m).why)}`, 'ban') : ''}</li>`;
  const item = (key, d, st, who, l, log, fax) => { const b = (t, a, i) => `<button type="button" class="btn btn-link" data-a="${a}" data-v="${key}" ${a === 'rlog' ? `aria-expanded="${S.rlog === key}"` : ''} aria-label="${t}: prescription of ${d}">${ic(i)} ${t}</button>`; return `<li class="list-group-item"><span class="r">${b('View', 'rview', 'eye')}${S.ro && !log.length ? '' : b('Reprint', 'rprint', 'print')}${fax ? b('Fax again', 'rprint', 'fax') : ''}${log.length ? b(`All prints (${log.length})`, 'rlog', 'list') : ''}</span><b>${d}</b> ${st} <span class="quiet">${who}</span><ul>${l.map(line).join('')}</ul>${S.ro && !log.length ? `<div class="quiet">${FIRST_PRINT_NOTICE}</div>` : ''}${S.rlog === key ? `<div class="sub2">${log.map(x => `<div>${x[0]}: ${x[1]} by ${x[2]}</div>`).join('')}</div>` : ''}</li>`; };
  const now = [S.rx, ...S.past].filter(Boolean).map((x, i) => { const t = pxTag(x) || ['ok', x.fax ? 'Faxed' : 'Printed', 'circle-check']; return hit(x.items.map(c => c.n).join(' ') + TODAY) ? item('n' + i, `${TODAY} ${x.at}`, tag(...t), `${ME}${x.fax ? ', ' + x.fax.to : ''}`, x.items.map(c => ({ n: c.n, sig: c.sig, q: qOf(c), rep: reps(c), kind: c.kind, id: 'x' })), x.printed.map(p => [`${TODAY} ${p}`, 'Printed', ME]).concat(x.fax ? [[`${TODAY} ${x.fax.at}`, `Faxed to ${x.fax.to}`, ME]] : []), x.fax) : ''; });
  const old = OLDRX.map((r, i) => { const xl = S.olds[i]?.xlog || [], last = xl[xl.length - 1], st = !last ? r.st : /ax/.test(last[1]) ? ['grey', 'Faxed again today: waiting', 'clock'] : ['grey', 'Printed again today', 'print']; return hit(r.d + ' ' + r.ids.map(id => med(id).n).join(' ')) ? item(String(i), r.d, tag(...st), ME + (r.to ? ', ' + r.to : ''), r.ids.map(med), r.log.concat(xl), r.log.some(z => /ax/.test(z[1]))) : ''; }), all = now.concat(old).filter(Boolean);
  return `<section class="card rep" aria-labelledby="rept"><div class="card-header"><h3 id="rept">${ic('print')} Reprint</h3><label class="rq">Find <input data-i="rq" value="${esc(S.rq)}" placeholder="Drug or date"></label><span class="quiet">Looking at a prescription is not recorded as a reprint. Printing it is.</span>${b2('outline-secondary', 'Close', 'reprint')}</div><ul class="list-group list-group-flush">${all.join('') || '<li class="list-group-item">No prescription matches.</li>'}</ul></section>`;
}
const shownViews = () => { const v = Object.keys(VIEWS), on = v.filter(x => S.prefs['v:' + x]); return on.length ? on : v; };
function profile() {
  const vs6 = shownViews(); if (!vs6.includes(S.view)) S.view = vs6.includes(S.prefs.first) ? S.prefs.first : vs6[0];
  const list = rows(), l = list.filter(VIEWS[S.view]), four = S.view.includes('External'), lt = m => isLt(m), n = ltList().length, tk = S.rr.size;
  const groups = S.view.startsWith('Longterm') ? [['Longterm', l.filter(lt)], ['Acute', l.filter(m => !lt(m) && (!four || !m.ext && m.left !== 0))], ...(four ? [['Inactive', l.filter(m => !lt(m) && m.left === 0 && !m.ext)], ['External', l.filter(m => m.ext && !lt(m))]] : [])] : [[null, l]];
  const nd = (t, x) => lk(t, 'nd', '', `data-v="${x}"`), own = 'opens in its own window, as today.';
  return `<div class="sec" id="prof"><h2 class="hd">Patient Drug Profile <span class="soft">${plural(l.length, 'medication')}. ${VTIP[S.view]}.</span></h2>
    <div class="tools">${lk(tk ? `Print (${tk} ticked)` : 'Print', 'panel', '', 'data-v="pprint"', 'print')}${lk('Reprint', 'reprint', '', `aria-expanded="${S.reprint}"`, 'clock-rotate-left')}${S.ro ? '' : lk(`Represcribe Long Term Meds (${n})`, 'renew', '', n ? '' : 'disabled', 'repeat')}${nd('Timeline Drug Profile', `The Timeline ${own}`)}${nd('ODB Formulary', `The ODB Formulary ${own}`)}${nd('EAP (SADIE)', `EAP (SADIE) ${own}`)}${nd('DHDR', `The provincial dispensing history ${own} The link is there when the clinic has set the service up.`)}<span class="gap"></span>${lk(S.allCols ? 'Usual columns' : 'All columns', 'cols', '', '', 'table-columns')}</div>
    ${S.reprint ? reprint() : ''}
    <div class="views"><div class="btn-group btn-group-sm" role="group" aria-label="Show">${vs6.map(v => `<button type="button" class="btn btn-outline-secondary ${S.view === v ? 'active' : ''}" data-a="view" data-v="${v}" aria-pressed="${S.view === v}" title="${VTIP[v]}">${v}${v.startsWith('Longterm') ? '' : ` <span class="cnt">(${list.filter(VIEWS[v]).length})</span>`}</button>`).join('')}</div>${lk('Change this view', 'panel', '', 'data-v="pref" title="Choose which lists you see and which one opens first"')}</div>
    ${groups.map(([g, r]) => (g ? `<h3 class="gh">${g} <span>(${r.length || 'none'})</span></h3>` : '') + (r.length ? table(r, g || S.view) : '')).join('')}
    <div class="key"><span><i class="kb">Italic</i> long term</span><span><b class="ko">Orange</b> runs out within 30 days</span><span><b class="kg">Grey</b> supply ended</span><span><b class="kp">Purple</b> outside provider</span><span><b class="kg"><s>Struck out</s></b> stopped or deleted</span></div></div>
    <div class="sec"><h2 class="hd oth">Other Medications <span class="soft">Noted in the chart. Not checked against prescriptions.</span></h2><table class="${TBL}"><thead><tr><th scope="col">Date Entered</th><th scope="col">Medication</th></tr></thead><tbody>${OTHERMEDS.map(o => `<tr><td class="d">${o.d}</td><td class="med">${esc(o.t)}</td></tr>`).join('')}</tbody></table></div>
    <div class="quiet foot">${ic('database')} Drug data is from 2020-05-28. ODB prices and Limited Use codes are from July 2025.</div>`;
}
const selectionBar = () => S.rr.size ? `<div class="alert alert-primary selbar" role="region" aria-label="Drugs ticked for ReRx"><span><b>${S.rr.size} ticked for ReRx:</b> ${[...S.rr].map(i => esc(med(i)?.n || '')).join(', ')}</span>${b2('outline-secondary', 'Cancel', 'rr0')}${b2('primary', 'Stage Medication', 'stage', '', 'repeat')}</div>` : '';


/* ---- card ---- */
/* ---------- one new prescription ---------- */
const AL = { allergy: ['danger', 'circle-exclamation'], major: ['danger', 'circle-exclamation'], 'past hard': ['warning', 'clock-rotate-left'], past: ['light', 'clock-rotate-left'], moderate: ['warning', 'triangle-exclamation'], minor: ['light', 'circle-info'], renal: ['info', 'flask'], dup: ['info', 'clone'], ask: ['warning', 'circle-question'], end: ['light', 'calendar-day'] };
const alRow = (k, chip, body, act = '', x = '') => `<div class="alert alert-${AL[k][0]} al ${k}" ${x}><span class="badge chip">${ic(AL[k][1])} ${esc(chip)}</span>${body}${act ? `<span class="do">${act}</span>` : ''}</div>`;
const grpAttr = t => `role="group" aria-label="${esc(t)}"`;
function answer(a, c) {
  const n = c.ans[a.id] || {}, d = `data-id="${c.id}" data-k="${a.id}"`;
  if (n.ok) return `<span><b>Prescribed anyway:</b> ${esc(n.r === 'Other' ? n.o : n.r)}. Kept in the chart with your name.</span>${lk('Change', 'reask', c.id, `data-k="${a.id}" aria-label="Change your reason: ${esc(a.chip)}"`)}`;
  return `<select data-c="why" ${d} aria-label="Reason to prescribe anyway: ${esc(a.chip)}"><option value="">Choose a reason</option>${a.why.map(x => `<option ${n.r === x ? 'selected' : ''}>${x}</option>`).join('')}</select>${n.r === 'Other' ? `<input data-i="oth" ${d} value="${esc(n.o || '')}" placeholder="Write the reason" aria-label="Your reason">` : ''}${/allergy entry/.test(n.r || '') ? lk('Open the allergy entry', 'panel', '', 'data-v="allergies"') : ''}${b2('outline-secondary', 'Prescribe anyway', 'anyway', `${d} ${n.r && (n.r !== 'Other' || n.o) ? '' : 'disabled'}`)}${b2('outline-danger', 'Remove this drug', 'rm', `data-id="${c.id}"`)}`;
}
function alertRow(a, c) {
  if (a.k === 'dup' && a.dup) return alRow('dup', a.chip, `<span>${c.dup === 'replace' ? 'It is replaced when you save.' : c.dup === 'keep' ? 'Both stay on the list.' : esc(a.t)}</span>`, c.dup ? lk('Change', 'dupx', c.id, `aria-label="Change the answer about ${esc(a.dup.n)}"`) : b2('outline-secondary', 'Replace it', 'dup', `data-v="replace" data-id="${c.id}"`) + b2('outline-secondary', 'Keep both', 'dup', `data-v="keep" data-id="${c.id}"`), grpAttr(a.chip));
  const kid = a.kid, more = kid || a.min, on = more && c[kid ? 'ok' : 'om'];
  const row = alRow(a.k, a.chip, `${a.t ? `<span>${a.block ? `<b>${esc(a.t)}</b>` : a.t}</span>` : ''}${a.sev ? sevTag(a.sev) : ''}${a.with ? `<span>${esc(a.with)}</span>` : ''}${more ? lk(`${on ? 'Hide' : 'Show'} ${kid ? 'dose table' : 'details'}`, 'tog', c.id, `data-v="${kid ? 'ok' : 'om'}" aria-expanded="${!!on}"`) : ''}`, a.block ? answer(a, c) : '', a.block ? grpAttr(a.chip) : '');
  return row + (on && kid ? `<div class="sub2"><table class="table table-sm table-bordered w-auto"><thead><tr><th scope="col">Clcr</th><th scope="col">Recommendation</th></tr></thead><tbody>${kid.rows.map(r => `<tr class="${a.row === r ? 'hl' : ''}"><td>${r[0]}</td><td>${r[1]}</td></tr>`).join('')}</tbody></table><div class="quiet">${kid.norm || ''} ${kid.note || ''} This dose table is from 2006. Clcr 45 = (140 - 75) x 68 kg (2026-11-02) x 1.25 x 0.85 / 104 (creatinine 2026-10-19). ${lk('Enter a new value', 'nd', '', 'data-v="The measurement window opens here, as today."')} ${lk('Refresh', 'nd', '', 'data-v="Weight and creatinine are read again."')}</div></div>` : '') + (on && a.min ? `<div class="sub2">${a.min.map(x => `<div><b>${esc(x[0])}</b>: ${x[1]}</div>`).join('')}</div>` : '');
}
/* the questions of the directions reader: Save waits for these */
function askRow(c) {
  const r = c.kind ? {} : readSig(c.sig, c); if (!r.ask) return '';
  const b = (t, v, a = 'fill') => b2('outline-secondary', t, a, `data-v="${v}" data-id="${c.id}"`);
  const act = { od: () => b('It means right eye', 'right') + b('It means once daily', 'once'), freq: () => b('Once daily', 'f:daily') + b('Twice daily', 'f:BID') + b('3 times daily', 'f:TID') + b('4 times daily', 'f:QID'), site: () => b('Right eye', 's:right eye') + b('Left eye', 's:left eye') + b('Both eyes', 's:both eyes'), taper: () => b('Leave the quantity empty', '', 'noq'), disp: () => b(`Keep ${r.mitte} as written`, 'keep', 'disp') + b(`Write ${r.qty}`, 'use', 'disp') }[r.kind]();
  return alRow('ask', 'Question', `<span>${esc(r.ask)}${r.kind === 'disp' ? ` <b>${r.mitte}</b> is written, the directions give <b>${r.qty}</b>.` : ''}</span>`, act, grpAttr('Question about the directions'));
}
/* asked once, when Save is pressed: something the pharmacy needs is missing */
const GAP = { name: ['No name', 'This drug has no name yet. It cannot be saved without one.', 'Write the name'], note: ['Empty note', 'There is no text in this note.', 'Write the text'], sig: ['No directions', 'The pharmacy gets no directions for this drug.', 'Write the directions', 'Save without directions', 'nosig'], qty: ['No quantity', 'The pharmacy may have to call you.', 'Enter a quantity', 'Save without a quantity', 'noq'] };
function gapRow(c) {
  const g = c.gap && gaps(c)[0], x = GAP[g]; if (!g) return '';
  return alRow('ask', x[0], `<span>${x[1]}</span>`, b2('outline-secondary', x[2], 'gapfix', `data-v="${g}" data-id="${c.id}"`) + (x[3] ? b2('outline-secondary', x[3], 'gapok', `data-v="${x[4]}" data-id="${c.id}"`) : ''), `${grpAttr(x[0])} data-gap="1"`);
}
function noEnd(c) {
  if (c.kind || c.lt === 'Yes' || endsOn(c)) return ''; const r = readSig(c.sig, c), q = Number(qOf(c)); if (r.empty || r.ask) return '';
  const pd = r.steps && !r.noQty ? Math.max(...r.steps.map(perDayOf)) : 0;
  return alRow('end', 'No end date', `<span>It stays on the active list and in the checks until someone stops it.${pd && q ? ` ${q} ${esc(c.unit)}s last about ${plural(Math.floor(q / pd), 'day')} at the full dose.` : ''} Or end it after:</span>`, [7, 14, 30, 90].map(d => b2('outline-secondary', `${d} days`, 'keep', `data-v="${d}" data-id="${c.id}"`)).join('') + b2('outline-secondary', 'Long term', 'keep', `data-v="lt" data-id="${c.id}"`), grpAttr('No end date'));
}
function quiet(c) {
  if (S.down || c.custom || c.kind) return ''; const a = checks(c), has = f => a.some(f), line = [];
  if (!has(x => x.k === 'allergy')) line.push(OK(c.ings.includes('HYDROCHLOROTHIAZIDE') ? 'Allergies: no match. SULFONAMIDES is compared with antibiotics only' : 'Allergies: no match'));
  if (nodataFor(c)) line.push(NOK('<b>Interactions: not checked.</b> There is no data for this drug')); else if (!has(x => /minor|moderate|major/.test(x.k) && !x.kid)) line.push(OK('Interactions: none listed'));
  if (!has(x => x.kid)) line.push(NOK('Kidney: no dose guidance held'));
  return line.length ? `<div class="ckl">${line.join('')}</div>` : '';
}
/* where the quantity comes from, in words */
function qtyFrom(c) {
  const r = readSig(c.sig, c), q = String(c.qty ?? '').trim(), auto = c.qty == null ? autoQ(c, r) : null, own = r.mitte != null ? String(r.mitte) : r.qty != null ? String(r.qty) : '', say = r.mitte != null ? 'The directions say' : 'The directions give', use = b2('link', `Use ${own}`, 'useq', `data-id="${c.id}"`);
  if (auto) return auto.by === 'default' ? `<span class="warnt"><b>Qty ${auto.q} is your default quantity,</b> not calculated: ${r.why || 'no length of treatment.'}</span>` : auto.by === 'written' ? '<span class="quiet">Qty: as written in the directions</span>' : auto.by === 'calc' ? `<span class="quiet">Qty: calculated${r.raw ? `, ${r.raw} rounded up to ${r.qty}` : ''}</span>` : '';
  if (!q) return own ? `<span class="warnt"><b>No quantity.</b> ${say} ${own}. ${use}</span>` : '';
  if (own && own !== q) return `<span class="warnt"><b>Qty ${esc(q)} was ${c.qsrc === 'copied' ? 'copied' : 'typed'}.</b> ${say} ${own}. ${use}</span>`;
  if (c.qsrc === 'copied' && c.was && c.sig !== c.was.sig) return `<span class="warnt"><b>Qty ${esc(q)} is from last time.</b> Check it against the new directions.</span>`;
  return `<span class="quiet">Qty: ${c.qsrc === 'copied' ? 'same as last time' : 'typed'}</span>`;
}
const doseWords = s => `${s.unit ? `<b>${esc(s.dose)}${s.max ? ' to ' + esc(s.max) : ''} ${esc(s.unit)}</b>${s.mg ? ` (${s.mg})` : ''}` : `<b>${esc(s.meth || 'use')}</b>, amount not stated,`}${s.po ? ' by mouth' : ''}${s.eye ? ` <b>in ${s.eye === 'both' ? 'both eyes' : 'the ' + s.eye + ' eye'}</b>` : ''} <b>${esc(s.freq[0])}</b>${/DAILY|DAY/.test(s.code) ? '' : ` (${esc(s.code)})`}${s.dpw ? `, <b>${plural(s.dpw, 'day')} a week</b>` : ''}${s.prn ? ' <b>only when needed</b>' : ''}${s.cap ? `, <b>at most ${s.cap} a day</b>` : ''}${s.days ? ` for <b>${plural(s.days, 'day')}</b>` : ''}`;
const readLine = (h, cls = '') => `<div class="read ${cls}"><span class="quiet">Read as:</span> ${h}</div>`;
function readHtml(c) {
  if (c.kind === 'note') return ''; const r = readSig(c.sig, c), q = Number(qOf(c)), kv = t => `<span class="quiet">${t}</span>`;
  const hint = NOTATION.test(c.sig) ? `<div class="read ask">${ic('triangle-exclamation')} <span>Check dose notation. Enter 0.5 instead of .5 and 1 instead of 1.0 to prevent misreading.</span>${b2('outline-secondary', 'Correct it', 'notation', `data-id="${c.id}"`)}</div>` : '';
  if (r.ask) return hint + readLine('<span><b>Not read yet.</b> The question above must be answered first.</span>', 'ask');
  if (r.empty) return readLine(`<span>Type the directions. The quantity is worked out from them.</span>${c.qty ? qtyFrom(c) : ''}`);
  if (r.why) return hint + readLine(`<span><b>Not read:</b> ${r.why}</span>${qtyFrom(c)}`, 'ask');
  const end = endsOn(c), n = reps(c), lt = c.lt === 'Yes';
  return `${hint}${readLine(`<span>${r.steps.map(doseWords).join(' <b>then</b> ')}</span>${qtyFrom(c)}${r.noQty ? `<span class="warnt">Quantity not calculated: ${r.noQty}</span>` : ''}${end ? kv(`${lt ? 'Supply until' : 'Ends'} ${end}${n ? `, with ${plural(n, 'repeat')}${q ? `. ${q * (1 + n)} ${esc(c.unit)}s in all` : ''}` : ''}`) : ''}${c.ea && q > 0 ? kv(`$${(c.ea * q).toFixed(2)} (ODB price, July 2025)`) : ''}${lk('Change how this was read', 'more', c.id)}`)}${n && !lt && !c.ltAsked ? `<div class="read ask">${kv('With repeats:')} <span>is this a long-term drug?</span>${b2('outline-secondary', 'Yes, long term', 'ltask', `data-v="Yes" data-id="${c.id}"`)}${b2('outline-secondary', 'No', 'ltask', `data-v="No" data-id="${c.id}"`)}</div>` : ''}`;
}

/* ---------- the fields that open one at a time ---------- */
const PHRASES = ['with food', 'on an empty stomach', 'until gone', 'as needed for pain', 'before meals and at bedtime', 'in the morning'];
const PREV = { CIPROFLOXACIN: ['Take 1 tab PO BID x 7 days', 'Take 1 tab PO BID x 3 days', 'Take 1 tab PO BID x 10 days'], AMOXICILLIN: ['Take 1 cap PO TID x 7 days', 'Take 1 cap PO TID x 10 days'], WARFARIN: ['Take 1 tab PO once daily x 90 days'] };
const prevOf = c => [...new Set([...(PREV[c.ings[0]] || []), ...rows().filter(m => m.ings[0] && m.ings[0] === c.ings[0]).map(m => m.sig)])].filter(x => x !== c.sig);
const pickBtn = (c, k, v, l = v) => b2('outline-secondary', esc(l), 'setv', `data-k="${k}" data-v="${esc(v)}" data-id="${c.id}"`);
const startF = c => `${F('Start Date', `<input data-i="start" data-id="${c.id}" value="${c.vals.sdu ? '' : esc(c.vals.sd ?? c.start)}" placeholder="${c.vals.sdu ? 'unknown' : 'yyyy, yyyy-mm or yyyy-mm-dd'}" ${c.vals.sdu ? 'disabled' : ''}><span class="quiet">Prints only when it is not the day of writing.</span>`, 'wide')}${cb('Start date unknown', c.vals.sdu, `data-a="tick" data-k="sdu" data-id="${c.id}"`)}`;
const groupTicks = (a, on) => `<span class="fb"><span class="form-label">Groups</span>${S.grps.map(g => cb(g, on.includes(g), `${a} value="${esc(g)}"`)).join('')}</span>`;
function fieldBox(c) {
  const done = b2('outline-secondary', 'Close', 'fld', `data-v="" data-id="${c.id}"`), quit = b2('outline-secondary', 'Cancel', 'fld', `data-v="" data-id="${c.id}"`), wrap = h => `<div class="fe">${h}</div>`, full = t => `<span class="quiet full">${t}</span>`;
  if (c.f === 'ind') return wrap(`${F('Indication', vi(c, 'ind', 'placeholder="Type a diagnosis or a code"'), 'grow')}<span class="fb"><span>This patient has:</span>${DX.map(d => pickBtn(c, 'ind', d)).join('')}</span>${done}${full('Kept in the chart, not printed. Words that are not in the diagnosis list are kept as typed.')}`);
  if (c.f === 'spec') return wrap(`${F('Special Instructions', vi(c, 'spec'), 'grow')}<span class="fb">${PHRASES.map(d => pickBtn(c, 'spec', d)).join('')}</span>${done}${full('Printed under the directions.')}`);
  if (c.f === 'prev') { const l = prevOf(c); return wrap(`<span class="fb"><b>Previous directions:</b> ${l.length ? l.map(d => b2('outline-secondary', esc(d), 'usesig', `data-v="${esc(d)}" data-id="${c.id}"`)).join('') : 'none for this drug.'}</span>${done}`); }
  if (c.f === 'start') return wrap(startF(c) + done);
  if (c.f === 'lu') { const l = LUCODES[c.ings[0]]; return wrap(l ? `<table class="table table-sm table-bordered lu"><caption>Limited Use Codes for ${esc(c.n)}</caption><thead><tr><th scope="col">Code</th><th scope="col">When it applies</th></tr></thead><tbody>${l.map(x => `<tr><td>${b2(c.vals.lu === x[0] ? 'secondary' : 'outline-secondary', `${c.vals.lu === x[0] ? 'Used:' : 'Use'} ${x[0]}`, 'setv', `data-k="lu" data-v="${x[0]}" data-id="${c.id}"`, c.vals.lu === x[0] ? 'check' : '')}</td><td>${esc(x[1])}</td></tr>`).join('')}</tbody></table>${done}${full('Printed for the pharmacy. ODB list of July 2025.')}` : `<span class="full"><b>No Limited Use code is listed for this drug.</b></span>${F('LU Code', vi(c, 'lu'))}${done}`); }
  if (c.f === 'fav') return wrap(`${F('Favourite Name', `<input data-i="v" data-k="favn" data-id="${c.id}" value="${esc(c.vals.favn ?? `${c.n}, ${c.sig}`)}">`, 'grow')}${groupTicks(`data-a="favgrp" data-id="${c.id}"`, c.favg || [])}${b2('secondary', 'Add to Favourites', 'favsave', `data-id="${c.id}"`, 'star')}${quit}${full('A favourite keeps the directions, quantity, repeats and "Substitution Not Allowed".')}`);
  if (c.f === 'name') return wrap(`${F('Name on the prescription', `<input data-i="v" data-k="newn" data-id="${c.id}" value="${esc(c.vals.newn ?? c.n)}">`, 'grow')}${b2('secondary', 'Change the name', 'rename', `data-id="${c.id}"`)}${quit}<span class="warnt full"><b>With another name this is a drug typed by hand.</b> Allergies, interactions and kidney doses are then no longer checked.</span>`);
  return '';
}
const TREAT = ['', 'Continuous/chronic', 'Acute', 'One Time', 'Long-term - As needed', 'Short-term - As needed'], STATUS = ['', 'New', 'Active', 'Suspended', 'Aborted', 'Completed', 'Obsolete', 'Nullified'];
const EXTRA = { rfq: 'Refill', wd: 'Written Date', com: 'Comment', di: 'Dispense Interval', pd: 'Pickup Date', prot: 'Protocol Reference', lrd: 'Last Refill Date', pc: 'Patient Compliance', pm: 'Past Medication', tt: 'Treatment Type', ps: 'Prescription Status', na: 'Non-Authoritative', out: 'Outside Provider' };
const extras = c => Object.keys(EXTRA).filter(k => c.vals[k] && c.vals[k] !== 'Unknown').map(k => EXTRA[k]);
const dl = (id, o) => `<datalist id="${id}">${o.map(x => `<option value="${x}">`).join('')}</datalist>`;
function moreHtml(c) {
  const r = readSig(c.sig, c), s = r.steps?.length === 1 ? r.steps[0] : null, one = !!s, dis = one ? '' : 'disabled', ov = (k, v, x = '') => `<input data-i="ov" data-k="${k}" data-id="${c.id}" value="${esc(v ?? '')}" ${dis} ${x}>`, yn = k => vs(c, k, ['Unknown', 'Yes', 'No']);
  return `<div class="more"><fieldset><legend>How the directions were read</legend><div class="mg">${F('Method', ov('meth', s?.meth, `list="${c.id}m"`))}${F('Route', ov('route', s?.route, `list="${c.id}o"`))}${F('Frequency', sel(['', ...Object.keys(FREQ).filter(k => CODES.includes(k) || k === 'OD')], s ? { 'ONCE DAILY': 'DAILY', 'ONCE A DAY': 'DAILY', 'TWICE DAILY': 'BID', 'TWICE A DAY': 'BID', 'THREE TIMES DAILY': 'TID', 'THREE TIMES A DAY': 'TID', 'FOUR TIMES DAILY': 'QID', 'FOUR TIMES A DAY': 'QID' }[s.code] || s.code : '', `data-c="ovf" data-id="${c.id}" ${dis}`))}${F('Min', ov('dose', s?.dose, 'inputmode="decimal"'))}${F('Max', ov('max', s ? s.max || s.dose : '', 'inputmode="decimal"'))}${F('Duration', ov('days', s?.days || '', 'inputmode="numeric"'))}${F('Duration Unit', sel(['days', 'weeks', 'months'], 'days', dis))}${F('Drug Form', vs(c, 'form', [(c.form || 'tablet').toUpperCase(), 'Other']))}${cb('As needed (PRN)', r.prn, `data-c="ovp" data-id="${c.id}" ${dis}`)}</div>${dl(c.id + 'm', METHODS)}${dl(c.id + 'o', ROUTES)}<div class="quiet">${r.steps?.length > 1 ? `${r.steps.length} steps were read. Change the directions to change a step.` : 'These boxes correct the quantity and the end date. The pharmacy gets the words in Instructions.'}</div></fieldset>
    <fieldset><legend>Printed for the pharmacy</legend><div class="mg">${F('Special Instructions', vi(c, 'spec'), 'wide')}${F('LU Code', vi(c, 'lu'))}${F('Written Date', vi(c, 'wd', `placeholder="${TODAY}"`))}${startF(c)}${F('Dispense Interval', vi(c, 'di'))}${F('Refill Duration (days)', vi(c, 'rfd', 'inputmode="numeric"'))}${F('Refill Quantity', vi(c, 'rfq', 'inputmode="numeric"'))}${cb('Substitution Not Allowed', c.vals.nosub, `data-a="tick" data-k="nosub" data-id="${c.id}"`)}</div></fieldset>
    <fieldset><legend>Kept in the chart, not printed</legend><div class="mg">${F('Indication', vi(c, 'ind'), 'wide')}${F('Comment', vi(c, 'com'), 'wide')}${F('Pickup Date', vi(c, 'pd', 'placeholder="yyyy-mm-dd"'))}${F('Pickup Time', vi(c, 'pt', 'placeholder="hh:mm"'))}${F('Protocol Reference', vi(c, 'prot'))}${F('Last Refill Date', vi(c, 'lrd', 'placeholder="yyyy-mm-dd"'))}${F('Patient Compliance', yn('pc'))}${F('Past Medication', yn('pm'))}${F('Treatment Type', vs(c, 'tt', TREAT))}${F('Prescription Status', vs(c, 'ps', STATUS))}${cb('Non-Authoritative', c.vals.na, `data-a="tick" data-k="na" data-id="${c.id}"`)}${cb('Prescribed by Outside Provider', c.vals.out, `data-a="tick" data-k="out" data-id="${c.id}"`)}${c.vals.out ? F('Outside provider: Name', vi(c, 'on'), 'wide') + F('OHIP No', vi(c, 'oo', 'inputmode="numeric"')) : ''}</div></fieldset></div>`;
}
function brandPick(c) {
  if (c.ings.length > 1) return `<span class="ing">Contains ${esc(c.ings.join(' + '))}</span>`;
  const r = c.g && DRUGS.find(d => d.g === c.g)?.rows.find(x => x[0] === c.st && x[1] === c.form); if (!r || !r[2].length) return '';
  return `<label class="ing">Brand: <select data-c="brand" data-id="${c.id}" aria-label="Brand for ${esc(c.n)}"><option value="">Any (${plural(r[2].length, 'product')})</option>${r[2].map(b => `<option value="${esc(b[0])}" ${c.brand === b[0] ? 'selected' : ''}>${esc(b[0])}, ${esc(b[1])}</option>`).join('')}</select></label>`;
}
const warnRows = c => checks(c).map(a => alertRow(a, c)).join('') + askRow(c) + gapRow(c);
const sigBox = c => `<textarea id="${c.id}s" rows="1" data-i="sig" data-id="${c.id}" aria-label="Instructions for ${esc(c.n || 'the drug typed by hand')}">${esc(c.sig)}</textarea>`;
const edgeOf = c => { const b = blocks(c); return b.length ? b.length === 1 && b[0] === 'sig' ? 'need' : 'stop' : c.gap && gaps(c).length ? 'need' : ''; };
function cardHtml(c) {
  const v = (l, k, x, n) => `<span>${lk(n ? `${l} (${n})` : l, 'fld', c.id, `data-v="${k}" aria-expanded="${c.f === k}"`)}${x ? `: <b class="val">${esc(x)}</b>` : ''}</span>`, rm = b2('outline-secondary', 'Remove', 'rm', `data-id="${c.id}" aria-label="Remove ${esc(c.n || 'the drug typed by hand')}" title="Take it off this prescription (was X)"`, 'xmark');
  if (c.kind === 'note') return `<section class="card rxc ${edgeOf(c)}" id="${c.id}" aria-labelledby="${c.id}n"><div class="card-header ch"><h3 class="dn" id="${c.id}n">${ic('note-sticky')} Note</h3><span class="rt">${rm}</span></div><div class="card-body">${gapRow(c) ? `<div class="als">${gapRow(c)}</div>` : ''}<div class="flds nt">${F('Text for the pharmacy', sigBox(c))}</div><div class="read"><span>Printed as written. A note is not checked and has no quantity.</span></div></div></section>`;
  const ask = !!readSig(c.sig, c).ask, ex = extras(c), lu = LUCODES[c.ings[0]]?.length;
  const head = c.custom ? `<h3 class="sr" id="${c.id}n">${esc(c.n || 'Drug typed by hand')}</h3><label class="cn"><b>Name:</b> <input data-i="cn" data-id="${c.id}" id="${c.id}cn" value="${esc(c.n)}" placeholder="Name, strength and form"></label>${tag('warn', 'Typed by hand', 'pencil')}` : `<h3 class="dn" id="${c.id}n">${esc(c.n)}</h3>${lk('Info', 'nd', c.id, `data-v="Drug Information opens in its own window, as today." aria-label="Info: ${esc(c.n)}"`, 'circle-info')}${lk('Edit name', 'fld', c.id, `data-v="name" aria-expanded="${c.f === 'name'}"`)}${brandPick(c)}`;
  return `<section class="card rxc ${edgeOf(c)}" id="${c.id}" aria-labelledby="${c.id}n"><div class="card-header ch">${head}${c.saved ? tag('lt', `Saved ${c.saved}`, 'check') : ''}
    <span class="rt"><span class="seg" role="radiogroup" aria-label="Long Term for ${esc(c.n)}"><b>Long Term:</b>${['Yes', 'No', 'Unknown'].map(x => cb(x, c.lt === x, `name="lt${c.id}" data-c="lt" data-id="${c.id}" value="${x}"`, 'radio')).join('')}</span>${lk('Add to Favourites', 'fld', c.id, `data-v="fav" aria-expanded="${c.f === 'fav'}" title="Keep this prescription as a favourite (was F)"`, 'star')}${c.rn ? b2('outline-secondary', 'Close', 'shut', `data-id="${c.id}" aria-label="Close the full card for ${esc(c.n)}"`) : ''}${rm}</span></div><div class="card-body">
    <div class="als">${warnRows(c)}${noEnd(c)}${quiet(c)}</div>${c.f === 'name' || c.f === 'fav' ? fieldBox(c) : ''}
    <div class="flds">${F('Instructions', sigBox(c), ask ? 'bad' : '')}<div class="f"><label class="form-label" for="${c.id}q">Qty/Mitte</label><span class="input-group"><input id="${c.id}q" data-i="qty" data-id="${c.id}" value="${esc(qOf(c))}" inputmode="decimal"><input data-i="unit" data-id="${c.id}" value="${esc(c.unit)}" list="units" aria-label="Unit"></span></div>${F('Repeats', `<input id="${c.id}r" data-i="rep" data-id="${c.id}" value="${esc(c.rep)}" inputmode="numeric">`)}</div>
    <div id="${c.id}read">${c.from ? `<div class="quiet">Filled in from your prescription of ${c.from}.</div>` : ''}${readHtml(c)}</div>
    <div class="lnks">${v('Indication', 'ind', c.vals.ind)}${v('Special Instructions', 'spec', c.vals.spec)}${v('Previous directions', 'prev')}${v('LU Code', 'lu', c.vals.lu, c.vals.lu ? 0 : lu)}${v('Start Date', 'start', c.vals.sdu ? 'unknown' : c.vals.sd && c.vals.sd !== TODAY ? c.vals.sd : 'today')}${cb('Substitution Not Allowed', c.vals.nosub, `data-a="tick" data-k="nosub" data-id="${c.id}"`)}${lk(c.more ? 'less' : 'more', 'more', c.id, `aria-expanded="${!!c.more}"`, c.more ? 'chevron-up' : 'chevron-down')}${ex.length && !c.more ? `<span class="quiet">Also set: ${ex.join(', ')}</span>` : ''}</div>${c.f && c.f !== 'name' && c.f !== 'fav' ? fieldBox(c) : ''}${c.more ? moreHtml(c) : ''}</div></section>`;
}

/* a renewal: one row until it is opened, with the same reading, quantity and checks as a card */
const lastOf = m => stopOf(m) ? `stopped ${stopOf(m).d}` : m.left > 0 ? `${plural(m.left, 'day')} left` : m.end ? `supply ended ${plural(daysAgo(m.end), 'day')} ago` : 'no end date';
const rnRead = c => { const r = readSig(c.sig, c), end = endsOn(c), qf = qtyFrom(c); return `<div class="rr2" id="${c.id}read">${r.ask ? '<span class="warnt"><b>Not read yet.</b> See the question below.</span>' : r.empty ? '<span class="warnt">No directions yet.</span>' : r.why ? `<span class="warnt"><b>Not read:</b> ${r.why}</span>${qf}` : `<span>${r.steps.map(doseWords).join(' <b>then</b> ')}${end ? `, until ${end}${reps(c) ? ` with ${plural(reps(c), 'repeat')}` : ''}` : c.lt === 'Yes' ? '' : ', no end date'}</span>${r.noQty || /same as last time/.test(qf) ? '' : qf}`}${NOTATION.test(c.sig) ? `<span class="warnt">Check dose notation.</span>${b2('outline-secondary', 'Correct it', 'notation', `data-id="${c.id}"`)}` : ''}</div>`; };
function rnHtml(c) {
  const m = med(c.med), a = checks(c), nod = !S.down && nodataFor(c), v = c.vals, chip = x => x.k === 'dup' ? '' : `<button type="button" class="btn btn-sm c ${x.k.split(' ')[0]}" data-a="openrn" data-id="${c.id}">${ic(AL[x.k][1])} ${esc(x.chip)}${x.kid ? (x.row ? ': ' + x.row[1] : '') + ' (table from 2006)' : ''}</button>`, hard = a.filter(x => x.block && !c.ans[x.id]?.ok).map(x => alertRow(x, c)).join('') + askRow(c) + gapRow(c);
  const carried = [v.nosub ? tag('grey', 'Substitution Not Allowed') : '', v.rfq ? tag('grey', `Refill: ${esc(v.rfq)}${v.rfd ? ` every ${esc(v.rfd)} days` : ''}`) : '', v.spec ? tag('grey', `Special Instructions: ${esc(v.spec)}`) : '', v.ind ? tag('grey', `Indication: ${esc(v.ind)}`) : ''].join('');
  return `<section class="rnx ${edgeOf(c)}" id="${c.id}" aria-label="${esc(c.n)}"><div class="rn"><div class="nmc"><h3 class="dn">${esc(c.n)}</h3><div class="sub">Last ${m.start}, ${lastOf(m)}</div>${carried ? `<div class="tags">${carried}</div>` : ''}${c.off ? `<div class="offl">${tag('warn', `Not sold since ${c.off}`, 'triangle-exclamation')}${lk(`Write as any ${esc(c.to)}`, 'anyb', c.id)}</div>` : ''}</div>
    <div class="sgc">${sigBox(c)}${rnRead(c)}</div><input id="${c.id}q" data-i="qty" data-id="${c.id}" aria-label="Quantity for ${esc(c.n)}" value="${esc(qOf(c))}" inputmode="decimal"><input id="${c.id}r" data-i="rep" data-id="${c.id}" aria-label="Repeats for ${esc(c.n)}" value="${esc(c.rep)}" inputmode="numeric">
    <div class="chips">${a.map(chip).join('')}${nod ? `<span class="badge c q">${ic('circle-question')} Interactions not checked: no data</span>` : ''}${!a.length && !nod ? `<span class="badge c q">${ic('circle-check')} No allergy match, no interaction listed</span>` : ''}</div><div class="rb">${b2('outline-secondary', 'Open', 'openrn', `data-id="${c.id}" aria-label="Open the full card for ${esc(c.n)}"`)}${b2('outline-secondary', 'Remove', 'rm', `data-id="${c.id}" aria-label="Remove ${esc(c.n)}"`)}</div></div>${hard ? `<div class="als">${hard}</div>` : ''}</section>`;
}
const COPIED = 'Copied from the last prescription: name, instructions, special instructions, quantity, repeats, refill, "Substitution Not Allowed", Long Term, indication, dispense interval, protocol, past medication, compliance, treatment type and form. Not copied: comment, pickup, last refill date, outside provider and status.';
function cardsHtml() {
  if (!S.cards.length) return ''; const saved = S.cards.every(c => c.saved), off = S.cards.filter(c => c.off && !c.saved); let first = true;
  const rnh = `<div class="rnn quiet">${COPIED}</div><div class="rnh" aria-hidden="true"><span>Medication</span><span>Instructions</span><span>Qty/Mitte</span><span>Repeats</span><span>Checks</span><span></span></div>`;
  return `<div class="sec new"><h2 class="hd">New prescriptions <span class="soft">${saved ? `Saved at ${S.rx.at}. Change one and save again to replace it.` : 'Not prescribed until you save'}</span></h2>${dl('units', UNITS)}${off.length > 1 ? `<div class="rnn"><span class="warnt">${ic('triangle-exclamation')} <b>${off.length} products are no longer sold.</b> The pharmacy will need another one.</span> ${b2('outline-secondary', `Write all ${off.length} as any product sold now`, 'anyb')}</div>` : ''}${S.cards.map(c => { if (!c.rn || c.open) return cardHtml(c); const h = first ? rnh : ''; first = false; return h + rnHtml(c); }).join('')}${open().length ? `<div class="ends">${saveBtns('data-end="1"')}<span class="quiet">${plural(open().length, 'prescription')} not saved yet</span></div>` : ''}</div>`;
}


/* ---- panels ---- */
/* ---------- side panels: Bootstrap offcanvas, always closed the same way ---------- */
const pan = (t, c, h, cls = '') => `<div class="offcanvas offcanvas-end show pan ${cls}" style="--pc:${c}" role="dialog" aria-labelledby="pant" tabindex="-1"><div class="offcanvas-header"><h2 class="offcanvas-title" id="pant">${t}</h2><button type="button" class="btn btn-link" data-a="panel" data-v="" id="panx">${ic('xmark')} Close</button></div><div class="offcanvas-body" ${/<(button|input|select|textarea|summary)/.test(h) ? '' : 'tabindex="0" role="region" aria-labelledby="pant"'}>${S.pdone ? msg('ok', S.pdone.t, S.pdone.undo ? b2('outline-secondary', 'Undo', 'pundo', 'id="pundo"', 'rotate-left') : '') : ''}${h}</div></div>`;
const it = (h, cls = '') => `<li class="list-group-item ${cls}">${h}</li>`, its = l => `<ul class="list-group">${l.join('')}</ul>`;
const ln = h => `<div class="ln">${h}</div>`, big = (kind, label, a, x = '', i = '') => `<button type="button" class="btn btn-${kind}" data-a="${a}" ${x}>${i ? ic(i) + ' ' : ''}${label}</button>`;
const cancel = (v = '', id = '') => big('outline-secondary', 'Cancel', 'panel', `data-v="${v}" ${id ? `id="${id}"` : ''}`), note = (h, c = 'amb') => msg(c, h);
const okd = k => S.saidOk === k ? ` ${tag('ok', 'Saved', 'check')}` : '';
const SEV = [['Mild', 1], ['Moderate', 2], ['Severe', 3], ['Unknown', 2], ['No Reaction', 1]], LIFE = ['Not Set', 'Newborn: Birth to 28 days', 'Infant: 29 days to 2 years', 'Child: 2 years to 15 years', 'Adolescent: 16 to 17', 'Adult: 18 years'];
/* what the allergy search can find in this mockup: name, kind, ingredients it warns for, words */
const ALGDB = [
  ['PENICILLINS', 'Drug class', ['AMOXICILLIN'], 'Warns for every penicillin, alone or in a combination product.'], ['AMOXICILLIN', 'Ingredient', ['AMOXICILLIN'], 'Warns for every product that contains amoxicillin, also in a combination.'], ['CLAVULIN', 'Brand', ['AMOXICILLIN'], 'Recorded by its ingredients, amoxicillin and clavulanic acid. Warns for both.'],
  ['SULFONAMIDES', 'Drug class', ['SULFAMETHOXAZOLE'], 'Warns for sulfonamide antibiotics.'], ['CIPROFLOXACIN', 'Ingredient', ['CIPROFLOXACIN'], 'Warns for every product that contains ciprofloxacin.'], ['CODEINE', 'Ingredient', ['CODEINE'], 'Warns for every product that contains codeine.'], ['ERYTHROMYCIN', 'Ingredient', ['ERYTHROMYCIN'], 'Warns for every product that contains erythromycin.'], ['IBUPROFEN', 'Ingredient', ['IBUPROFEN'], 'Warns for every product that contains ibuprofen.'], ['METFORMIN', 'Ingredient', ['METFORMIN'], 'Warns for every product that contains metformin.'], ['RAMIPRIL', 'Ingredient', ['RAMIPRIL'], 'Warns for every product that contains ramipril.'], ['WARFARIN', 'Ingredient', ['WARFARIN'], 'Warns for every product that contains warfarin.'],
];
const FCOPY = [
  { t: 'Ezetimibe 10 mg daily x 90 days', grp: [], sig: 'Take 1 tab PO daily x 90 days', mk: o => ({ ...fromProduct('Ezetimibe', '10 mg', 'tablet', ''), ...o }) }, { t: 'Nitrofurantoin 100 mg BID x 5 days', grp: [], sig: 'Take 1 cap PO BID x 5 days', mk: o => ({ ...fromProduct('Nitrofurantoin', '100 mg', 'capsule', ''), ...o }) }, { t: 'Ramipril 5 mg daily x 90 days', grp: [], sig: 'Take 1 cap PO daily x 90 days', mk: o => ({ ...fromProduct('Ramipril', '5 mg', 'capsule', ''), ...o }) },
];
const MOVED = [['F', 'Add to Favourites, in the same corner of the card'], ['X', 'Remove, in the same corner of the card'], ['* beside the directions', 'Previous directions, under the directions'], ['Show/Hide Special Instructions', 'Special Instructions, under the directions'], ['Indication box', 'Indication, under the directions'], ['Long Term under Qty', 'Long Term, at the top right of the card'], ['Method, Route, Frequency, Min, Max, Duration', 'the "Read as" line, in words. The boxes are under "Change how this was read"'], ['+ in the Reason column', 'More, then Reason. A reason on file shows on the row'], ['Past Med, Location Prescribed, Hide from CPP, Entered Date', 'More, or All columns'], ['+ beside Active Allergies', 'Open'], ['edit, copy, Favourite groups', 'Edit, beside Favourites'], ['Print & Add to encounter note, Fax & Add to encounter note', 'Print or Fax, with one tick for the encounter note'], ['Red * beside the lists', 'Change this view'], ['Drug database version', 'the last line of the page'], ['Click on a drug name', 'the same: it opens the drug history'], ['Discontinue and Del', 'the same place. Del now names the drug and can be undone'], ['Up and down arrows', 'not on this page. Click a heading to sort']];
const stopAdvice = (m, fc) => {
  const al = /^(Allergy|Adverse reaction)$/.test(fc.why), err = fc.why === 'Entered in Error';
  return `${al ? note(`${cb(`Also add ${esc(m.ings.join(' and ') || m.n)} to this patient's allergies`, fc.al, 'data-c="pt" data-k="al"')}<div>Without this, the next prescriber is told that it was stopped, but gets no allergy warning.</div>`) : ''}${err ? note('This does the same as Del: the drug leaves every list and no longer counts as something the patient took.') : ''}`;
};
const PV = { // one function per panel
  stop: (m, nm, fc) => pan(`Discontinue ${nm}`, 'var(--meds)', `<div><b>${nm}</b><br>${esc(m.sig)}. Started ${m.start}.</div>${F('Reason', sel(['Choose a reason', ...REASONS], fc.why, 'id="why" data-c="p" data-k="why"'))}<div id="stop-advice">${stopAdvice(m, fc)}</div>${F('Reason Comment', `<textarea rows="3" data-i="p" data-k="com">${esc(fc.com || '')}</textarea>`)}${renewing(m.id) ? note(`${nm} is in the new prescriptions on this page. It is taken out of them.`) : ''}<div>A signed note with the drug, reason and comment is added to the chart. <b>The pharmacy is not told.</b> If refills are left there, contact them.</div>${ln(cancel() + big('danger', 'Discontinue', 'dostop', '', 'ban'))}`),
  del: (m, nm) => pan(`Delete ${nm}`, 'var(--meds)', `<div><b>Delete ${nm}, ${esc(m.sig)}, started ${m.start}?</b></div><div>Use this only when it was entered by mistake. It is marked "Entered in Error": it leaves the lists, both charts and the checks. The record is kept.</div><div>Did the patient take it? Then use ${lk('Discontinue', 'stop', m.id)}</div>${ln(cancel('', 'delx') + big('danger', 'Delete', 'dodel', '', 'trash-can'))}`),
  reason: (m, nm, fc) => pan(`Reason: ${nm}`, 'var(--meds)', `<h3>On file</h3>${m.rs ? its([it(`${S.ro ? '' : `<span class="r">${lk('Archive', 'setrs', m.id, 'data-v=""', 'box-archive')}</span>`}<b>${esc(m.rs)}</b><br><span class="quiet">Added ${m.start} by ${ME}</span>`)]) : '<div class="quiet">None recorded.</div>'}${S.ro ? '' : `<h3>Add a reason</h3>${ln(DX.map(d => b2('outline-secondary', d, 'setrs', `data-v="${d}" data-id="${m.id}"`)).join(''))}${F('Or find a diagnosis', pi('dx', 'placeholder="Name or code"'))}${ln(big('secondary', 'Add reason', 'setrs', `data-id="${m.id}" ${fc.dx ? '' : 'disabled'}`))}`}`),
  details: (m, nm) => { const x = stopOf(m), kv = (a, b) => `<span>${a}</span><span>${b}</span>`;
    return pan(`All details: ${nm}`, 'var(--meds)', `<div class="kv">${kv('Medication', `<b>${nm}</b>`)}${kv('Instructions', esc(m.sig))}${kv('Quantity, repeats', `${esc(m.q || 'none')}, ${m.rep || 0}`)}${kv('Start Date', m.start)}${kv('End date', m.end || 'none')}${kv('Entered Date', `${m.start}, by ${ME}`)}${kv('Prescribed by', esc(m.ext || ME))}${kv('Reason', `${esc(m.rs || 'none')} ${S.ro ? '' : lk('Change', 'pane', m.id, 'data-v="reason" aria-label="Change the reason"')}`)}${x ? kv('Stopped', `${x.d}: ${esc(x.why)}`) : ''}${kv('Ingredient', esc(m.ings.join(', ') || 'not known'))}${S.ro ? kv('Comment', esc(m.cm || 'none')) + kv('Drug Form', /cap/.test(m.unit) ? 'CAPSULE' : 'TABLET') + kv('Past Med', 'Unknown') + kv('Hide from CPP', 'no') : ''}</div>${S.ro ? '<div class="quiet">You can look at this. To change it you need the right to write prescriptions.</div>' : `<fieldset class="fs"><legend>Can be changed here</legend>${F('Comment', `<textarea rows="2">${esc(m.cm || '')}</textarea>`)}<div class="mg two2">${F('Drug Form', sel(['TABLET', 'CAPSULE', 'SOLUTION'], /cap/.test(m.unit) ? 'CAPSULE' : 'TABLET'))}${F('Past Med', sel(['Unknown', 'Yes', 'No'], 'Unknown'))}</div>${cb('Hide from CPP', false)}${ln(big('secondary', 'Save Changes', 'nd', 'data-v="Changes to a saved drug are not kept in this mockup."', 'floppy-disk'))}</fieldset>`}`); },
  history: (m, nm) => { const h = m.id === 'met' ? [[m.start, m.sig, m.q, 'In use'], ['2026-08-01', 'Take 1 tab PO BID x 90 days', 180, 'Renewed 2026-10-30'], ['2026-05-04', 'Take 0.5 tab PO BID x 90 days', 90, 'Dose changed 2026-08-01'], ['2026-04-20', 'Take 0.5 tab PO daily x 14 days', 7, 'Dose changed 2026-05-04']] : [[m.start, m.sig, m.q, stopOf(m) ? `Stopped ${stopOf(m).d}: ${stopOf(m).why}` : S.replaced.has(m.id) ? 'Renewed today' : m.left === 0 ? `Ended ${m.end}` : 'In use']];
    return pan(`Drug history: ${nm}`, 'var(--meds)', `${its(h.map((x, i) => it(`<b>${x[0]}</b> ${tag(i ? 'grey' : '', esc(x[3]))}<br>${esc(x[1])}<br><span class="quiet">Qty:${esc(x[2])} Repeats:0. ${m.ext ? `Outside provider: ${esc(m.ext)}` : ME}</span>`)))}${S.ro ? '' : ln(big('secondary', 'Represcribe', 'rx1', `data-id="${m.id}"`, 'repeat') + big('outline-secondary', 'Add to Favourites', 'histfav', `data-id="${m.id}"`, 'star'))}${ln(lk('Drug Information', 'nd', '', 'data-v="Drug Information opens in its own window, as today."', 'circle-info') + lk('All details', 'pane', m.id, 'data-v="details"'))}`); },
  /* allergies: the same panel is also a page of its own, for people who have only the allergy right */
  allergies: (m, nm, fc) => { const on = algOn(), off = algOff(), t = S.algTab, l = t === 'on' ? on : t === 'off' ? off : [...on, ...off], tb = (k, l2, n) => `<button type="button" class="btn btn-outline-secondary ${t === k ? 'active' : ''}" aria-pressed="${t === k}" data-a="algtab" data-v="${k}">${l2} (${n})</button>`;
    return pan('Allergies', 'var(--allergy)', `<div class="btn-group btn-group-sm" role="group" aria-label="Show">${tb('on', 'Active', on.length)}${tb('off', 'Inactive', off.length)}${tb('all', 'All', on.length + off.length)}</div>${l.length ? its(l.map(a => it(`<span class="r">${a.off ? lk('Reactivate', 'algon', a.id, `aria-label="Reactivate ${esc(a.name)}"`) : lk('Modify', 'algedit', a.id, `aria-label="Modify ${esc(a.name)}"`) + lk('Inactivate', 'algoff', a.id, `aria-label="Inactivate ${esc(a.name)}"`)}</span><span class="al-name">${esc(a.name)}</span> ${sevTag(a)}<br>${esc(a.re || 'Reaction not recorded')}. Since ${a.from}.<br><span class="${a.nc || a.nk ? 'warnt' : 'quiet'}">${a.off ? `Inactivated ${a.off.d} by ${esc(a.off.by)}: ${esc(a.off.why)}` : a.nc || (a.nk ? 'The drug database does not know this name. Cannot be checked against prescriptions.' : a.ck)}</span>`, a.c === 3 && !a.off ? 'al-row3' : ''))) : `<div class="quiet">${t === 'off' ? 'No inactive allergies.' : 'No active allergies.'}</div>`}
    <h3>Add an Allergy</h3>${ln(`${big('outline-secondary', 'NKDA', 'nkda', on.length ? 'disabled' : '')}${big('outline-secondary', 'Penicillin', 'algnew', 'data-v="PENICILLINS"')}${big('outline-secondary', 'Sulfa', 'algnew', 'data-v="SULFONAMIDES"')}<span class="quiet">${on.length ? 'NKDA is off because allergies are on file.' : 'NKDA records "No known allergies".'}</span>`)}${ln(F('Find a drug, class or ingredient', pi('aq', 'id="aq"')) + big('secondary', 'Search', 'algfind', '', 'magnifying-glass'))}${ln(`${big('outline-secondary', 'Custom Allergy', 'algnew', 'data-v=""', 'pencil')}<span class="quiet">Not checked against prescriptions.</span>`)}<div class="quiet">After a change, the new prescriptions behind this panel are checked again and both charts are updated.</div>`); },
  addallergy: (m, nm, fc) => { const q = (fc.aq || '').trim(), own = fc.kind === 'own', ed = S.algs.find(a => a.id === fc.ed), f = !own && !ed && q.length > 2 ? ALGDB.filter(x => x[0].toLowerCase().includes(q.toLowerCase())) : [], ch = ALGDB.find(x => x[0] === fc.al), same = ch && algOn().find(a => a.hit?.some(h => ch[2].includes(h)));
    const pickOne = S.down ? note('The allergy search did not complete: the server could not be reached. Nothing was saved.', 'red') : f.length ? `<fieldset class="fs"><legend>Found for "${esc(q)}"</legend>${f.map(x => `<label class="pick form-check"><input class="form-check-input" type="radio" name="alx" data-c="p" data-k="al" value="${x[0]}" ${fc.al === x[0] ? 'checked' : ''}><span><b>${x[0]}</b> ${tag('', x[1])}<br><span class="quiet">${x[3]}</span></span></label>`).join('')}</fieldset>` : q ? note(`Nothing was found for "${esc(q)}". Check the spelling, or use Custom Allergy. This mockup knows only a few names, for example amoxicillin and codeine.`) : '<div class="quiet">Type at least 3 letters.</div>';
    return pan(ed ? `Modify: ${esc(ed.name)}` : own ? 'Custom Allergy' : 'Add an Allergy', 'var(--allergy)', `${ed ? `<div>Saving keeps the old version as inactive, as today.</div>` : own ? `${note('CARLOS cannot check a custom allergy against prescriptions.')}${F('Name', pi('own', 'id="own"'))}<fieldset class="fs"><legend>This is an</legend>${['Allergy to non-drug substance', 'Adverse reaction to drug'].map(x => cb(x, fc.own2 === x, `name="own2" data-c="p" data-k="own2" value="${x}"`, 'radio')).join('')}</fieldset>` : `${ln(F('Find a drug, class or ingredient', pi('aq', 'id="aq"')) + big('secondary', 'Search', 'algfind', '', 'magnifying-glass'))}${pickOne}`}
    ${F('Reaction', `<textarea rows="2" data-i="p" data-k="re">${esc(fc.re || '')}</textarea>`)}<div class="mg">${F('Severity Of Reaction', sel(['Choose', ...SEV.map(x => x[0])], fc.sev || 'Choose', 'id="sev" data-c="p" data-k="sev"'))}${F('Onset Of Reaction', sel(['Unknown', 'Immediate', 'Gradual', 'Slow'], 'Unknown'))}${F('Start Date', pi('from', 'placeholder="yyyy, yyyy-mm or yyyy-mm-dd"'), 'wide')}${F('Age Of Onset', '<input inputmode="numeric">')}${F('Life Stage', sel(LIFE, 'Not Set'), 'wide')}</div>
    ${fc.err ? `<div role="alert">${note(fc.err, 'red')}</div>` : ''}${same && !ed ? note(`This patient already has ${esc(same.name)} on file. That entry warns for ${ch[0].toLowerCase()} too.`) : ''}${ln(cancel('allergies') + big('primary', ed ? 'Save Changes' : 'Add Allergy', 'algsave'))}${ed ? '' : '<div class="quiet">When it is added, a "No known allergies" entry is removed, and the page says so.</div>'}`); },
  algoff: (m, nm, fc) => { const a = S.algs.find(x => x.id === fc.id); return pan(`Inactivate: ${esc(a.name)}`, 'var(--allergy)', `<div><b>${esc(a.name)}</b> ${sevTag(a)}<br>${esc(a.re)}</div><div>It moves to the inactive list and is no longer checked against prescriptions. The record is kept.</div>${F('Reason', pi('why', 'id="offwhy" placeholder="For example: tolerated since"'))}${fc.err ? `<div role="alert">${note(fc.err, 'red')}</div>` : ''}${ln(cancel('allergies') + big('danger', 'Inactivate', 'algoffgo'))}`); },
  pharmacy: (m, nm, fc) => { const mine = S.phs.map(ph), q = (fc.pq || '').trim().toLowerCase(), f = q.length > 1 ? PHARM.filter(p => !S.phs.includes(p.id) && `${p.n} ${p.a} ${p.c} ${p.t}`.toLowerCase().includes(q)) : [], ad = p => `${esc(p.a)}, ${pcode(p.c)}<br>Tel ${p.t} &nbsp; ${p.f ? 'Fax ' + p.f : '<span class="warnt">No fax number</span>'}`;
    return pan('Pharmacy', '#045228', `<h3>This patient's pharmacies</h3>${mine.length ? its(mine.map((p, i) => it(`<span class="r">${i ? lk('Make first', 'phfirst', p.id, `aria-label="Make first: ${esc(p.n)}"`, 'arrow-up') : ''}${lk('Edit', 'phedit', p.id, `aria-label="Edit ${esc(p.n)}"`)}${lk('Remove from List', 'phrm', p.id, `aria-label="Remove from List: ${esc(p.n)}"`)}</span><b>${esc(p.n)}</b> ${i ? '' : tag('lt', 'Used now', 'check')}<br>${ad(p)}${p.note ? `<br><span class="quiet">Notes: ${esc(p.note)}</span>` : ''}`))) : note('No pharmacy is on file for this patient. The prescription can be printed. To fax it, find a pharmacy below.')}
    <h3>Another one</h3>${ln(F("Find a pharmacy in the clinic's list", pi('pq', 'id="pq" placeholder="Name, street, city or phone"')) + big('outline-secondary', 'Add a pharmacy', 'phnew', '', 'plus'))}${q.length > 1 ? f.length ? its(f.map(p => it(`<span class="r">${b2('secondary', 'Use this one', 'phadd', `data-id="${p.id}" aria-label="Use this one: ${esc(p.n)}"`)}</span><b>${esc(p.n)}</b><br>${ad(p)}`))) : note(`The clinic's list has nothing for "${esc(fc.pq)}". Check the spelling, or add the pharmacy.`) : ''}<div class="quiet">Picking or adding a pharmacy uses it for this prescription and keeps it on the patient's list. The first one is used next time.</div>`); },
  addpharm: (m, nm, fc) => { const e = ph(fc.id), p = e || {}, tw = !e && fc.n && PHARM.find(x => x.n.toLowerCase() === fc.n.trim().toLowerCase()), g = k => pi(k);
    return pan(e ? `Edit ${esc(e.n)}` : 'Add a pharmacy', '#045228', `<div class="mg two2">${F('Pharmacy Name', g('n'), 'wide')}${F('Address', g('a'), 'wide')}${F('City', g('city'))}${F('Province', g('prov'))}${F('Postal Code', g('pc'))}${F('Phone 1', g('t'))}${F('Phone 2', g('t2'))}${F('Fax', g('f'))}${F('Email', g('em'), 'wide')}${F('Service Location Identifier', g('sli'), 'wide')}${F('Notes', `<textarea rows="2" data-i="p" data-k="note">${esc(fc.note || '')}</textarea>`, 'wide')}</div>${tw ? note(`<b>${esc(tw.n)}, ${esc(tw.a)}</b> is already in the clinic's list. ${lk('Use that one', 'phadd', tw.id)}`) : ''}${ln(cancel('pharmacy') + big('primary', e ? 'Save Changes' : 'Add and use', 'phsave') + (e ? big('outline-danger', 'Delete', 'nd', 'data-v="Deleting takes the pharmacy out of the whole clinic\'s list. It asks first."', 'trash-can') : ''))}<div class="quiet">The whole clinic sees this pharmacy.${e ? ' Delete is only for people who may delete a pharmacy.' : ''}</div>`); },
  favs: (m, nm, fc) => { const q = (fc.fq || '').trim().toLowerCase(), e = FAVS[fc.i];
    if (e) { const c = favCard(e, fc), r = readSig(c.sig, c), s = r.steps?.length === 1 ? r.steps[0] : null;
      return pan('Edit a favourite', 'var(--fav)', `${F('Favourite Name', pi('t'))}${F(e.custom ? 'Custom Drug Name' : 'Drug', e.custom ? pi('dn') : `<input value="${esc(c.n)}" readonly>`)}${F('Instructions', `<textarea rows="2" data-i="p" data-k="sig">${esc(fc.sig || '')}</textarea>`)}<div class="mg two2">${F('Qty/Mitte', pi('q', `placeholder="${esc(autoQ({ ...c, qty: null }, r).q)}"`))}${F('Repeats', pi('rep'))}</div>${r.ask ? note(r.ask) : readLine(r.why ? `<span><b>Not read:</b> ${r.why}</span>` : `<span>${r.steps.map(doseWords).join(' <b>then</b> ')}</span>`, r.why ? 'ask' : '')}<details><summary>Change how this was read</summary><div class="mg two2">${F('Min', `<input value="${esc(s?.dose || '')}">`)}${F('Max', `<input value="${esc(s?.max || s?.dose || '')}">`)}${F('Frequency', sel(['', ...CODES, 'OD'], s?.code || ''))}${F('Duration (days)', `<input value="${s?.days || ''}">`)}</div></details>${groupTicks('data-a="pgrp"', fc.grp || [])}${cb('Substitution Not Allowed', fc.nosub, 'data-c="pt" data-k="nosub"')}${ln(big('outline-secondary', 'Cancel', 'favback') + big('primary', 'Save Changes', 'favput') + big('outline-danger', 'Delete Favourite', 'favdel', '', 'trash-can'))}`); }
    return pan('Favourites', 'var(--fav)', `${F('Find', pi('fq', 'id="fq"'))}${its(FAVS.map((f, i) => !q || f.t.toLowerCase().includes(q) ? it(`<span class="r">${lk('Edit', 'favedit', '', `data-v="${i}" aria-label="Edit: ${esc(f.t)}"`)}</span><b>${esc(f.t)}</b> ${f.grp.map(g => tag('grey', esc(g), 'folder')).join('')}<br><span class="quiet">${esc(f.sig)}</span>`) : ''))}${ln(big('outline-secondary', 'Copy from a colleague', 'panel', 'data-v="favcopy"', 'copy') + big('outline-secondary', 'Favourite groups', 'panel', 'data-v="favgroups"', 'folder'))}${cb('Allow other providers to copy my favourites', S.share, 'data-c="share"')}${okd('share')}<div class="quiet">Your new prescriptions stay as they are while you edit.</div>`); },
  favcopy: (m, nm, fc) => { const l = FCOPY, n = l.filter((x, i) => fc['k' + i] && !FAVS.some(f => f.t === x.t)).length; return pan('Copy from a colleague', 'var(--fav)', `${F('Colleague', sel(['FAKE-Doctor Blair (shares 3)'], ''))}<div class="quiet">Only colleagues who allow it are listed.</div><fieldset class="fs"><legend>Favourites of FAKE-Doctor Blair</legend>${l.map((x, i) => { const has = FAVS.some(f => f.t === x.t); return cb(x.t + (has ? ' (you have it)' : ''), has || fc['k' + i], `data-c="pt" data-k="k${i}" ${has ? 'disabled' : ''}`); }).join('')}</fieldset>${ln(cancel('favs') + big('primary', n ? `Copy ${plural(n, 'favourite')}` : 'Copy', 'favcopy', n ? '' : 'disabled', 'copy'))}<div class="quiet">One you already have is not copied twice.</div>`); },
  favgroups: (m, nm, fc) => pan('Favourite groups', 'var(--fav)', `${its(favGroups(1).map(([g, l], i) => it(fc.ren === g ? `${ln(F('New name', pi('rn', 'id="rn"')) + big('secondary', 'Save', 'grpput') + big('outline-secondary', 'Cancel', 'grpren', 'data-v=""'))}` : `${g === 'Ungrouped' ? '' : `<span class="r">${lk('Rename', 'grpren', '', `data-v="${esc(g)}" aria-label="Rename ${esc(g)}"`)}${i ? lk('Move up', 'grpup', '', `data-v="${esc(g)}" aria-label="Move up: ${esc(g)}"`) : ''}${lk('Delete', 'grpdel', '', `data-v="${esc(g)}" aria-label="Delete the group ${esc(g)}"`)}</span>`}<b>${esc(g)}</b> <span class="quiet">${plural(l.length, 'favourite')}</span>`)))}${ln(F('New group', pi('gn', 'id="gn"')) + big('secondary', 'Add', 'grpnew', '', 'plus'))}<div class="quiet">Deleting a group keeps its favourites. A favourite can be in more than one group.</div>${ln(big('outline-secondary', 'Back to the favourites', 'panel', 'data-v="favs"'))}`),
  pref: () => { const P = (k, l, v, x = '') => `${F(l, sel(x, v, `data-c="pref" data-k="${k}"`))}`, T = (k, l) => `<div>${cb(l, S.prefs[k], `data-c="pref" data-k="${k}"`)}${okd(k)}</div>`;
    return pan('Preferences: Prescriptions', '#5a5a5a', `<fieldset class="fs"><legend>Prescribing page</legend>${[["The clinic's choice (Legacy Rx)", 'def'], ['CARLOS Rx (preview)', 'new'], ['Legacy Rx', 'old']].map(x => cb(x[0], S.prefs.page === x[1], `name="pg" data-c="pref" data-k="page" value="${x[1]}"`, 'radio')).join('')}${okd('page')}<div>Saved prescriptions show on both pages. Prescriptions that are not saved yet stay on the page where you started them. You can change back at any time.</div></fieldset>
    <fieldset class="fs"><legend>Patient Drug Profile</legend>${Object.keys(VIEWS).map(v => T('v:' + v, v)).join('')}${P('first', 'Opens with', S.prefs.first, shownViews())}${okd('first')}<div class="quiet">With no list ticked, all of them are shown.</div></fieldset>
    <fieldset class="fs"><legend>Writing</legend>${F('Quantity when none can be calculated', `<input data-i="prefq" value="${esc(S.prefs.q)}" inputmode="numeric">`)}${okd('q')}${P('lev', 'Rx Interaction Warning Level', S.prefs.lev, ["Use the clinic's level (Show all)", 'Show all', 'Moderate and major', 'Major only', 'None'])}${okd('lev')}<div class="quiet">If a level hides something, the prescription says so.</div></fieldset>
    <fieldset class="fs"><legend>Printing and faxing</legend>${P('size', 'Page size', S.size, SIZES)}${okd('size')}${P('sign', 'Signature', S.prefs.sign, ['Sign on the screen', 'Leave empty, sign on paper'])}${okd('sign')}${T('close', 'Close Rx after printing')}${T('qr', 'Print QR Codes on Prescriptions')}${T('dob', 'Show Patient DOB on Rx')}</fieldset>
    <fieldset class="fs"><legend>In the general Preferences</legend>${ln(['Signature Stamp', 'Edit Text Signature', 'Contact Information'].map(x => lk(x, 'nd', '', `data-v="${x} opens in its own window, as today."`, 'up-right-from-square')).join(''))}</fieldset>`); },
  moved: () => pan('What moved?', '#003e5d', `<div>For people who know the old page: these have a new name or a new place.</div><table class="table table-sm table-bordered"><thead><tr><th scope="col">Before</th><th scope="col">Now</th></tr></thead><tbody>${MOVED.map(x => `<tr><td>${esc(x[0])}</td><td>${esc(x[1])}</td></tr>`).join('')}</tbody></table>`),
  legacy: () => { const n = open().length; return pan('Open legacy Rx', '#003e5d', `${note(`<b>${plural(n, 'prescription')} on this page ${n === 1 ? 'is' : 'are'} not saved.</b> Legacy Rx does not show ${n === 1 ? 'it' : 'them'}. ${n === 1 ? 'It stays' : 'They stay'} here until you save or remove ${n === 1 ? 'it' : 'them'}.`)}<div>Prescriptions that are saved show on both pages.</div>${ln(cancel() + big('primary', 'Save first', 'legsave', '', 'floppy-disk') + big('outline-secondary', 'Open legacy Rx now', 'leggo'))}`); },
  print: () => printPanel(),
};
function panel() {
  const m = med(S.pid), nm = m && esc(m.n), P = S.panel; if (!P) return '';
  return (PV[P] || (() => ''))(m, nm, S.pv);
}
/* a full window in front of the page: a Bootstrap modal under the patient bar */
const win = (t, x, body) => `<div class="modal show d-block prn" role="dialog" aria-modal="true" aria-labelledby="prnt" tabindex="-1"><div class="modal-dialog modal-fullscreen"><div class="modal-content"><div class="modal-header"><h2 class="modal-title" id="prnt">${t}</h2>${x}</div><div class="modal-body cols">${body}</div></div></div></div>`;
PV.pprint = () => { const all = rows().filter(x => !gone(x) || S.rr.has(x.id)), l = S.rr.size ? all.filter(x => S.rr.has(x.id)) : all, sec = [['Takes now', l.filter(takes)], ['Supply ended', l.filter(x => !gone(x) && !takes(x))], ['Stopped', l.filter(gone)]].filter(x => x[1].length);
  return win('Print the drug profile', `<button type="button" class="btn btn-link" data-a="panel" data-v="" id="panx">${ic('xmark')} Close</button>`, `<div class="pv" tabindex="0" role="region" aria-label="What will be printed"><div class="sheet pf"><div class="s2"><div><b>FAKE-Ruth FAKE-Alder</b>${S.prefs.dob ? ' &nbsp; DOB 1951-04-17' : ''}</div><div>${LONGDAY}</div></div>${S.rr.size ? `<div class="pfb"><b>Selected drugs only: ${l.length} of ${all.length}</b></div>` : ''}<div class="pfb"><b>Allergies:</b> ${algOn().map(a => `${esc(a.name)} (${esc(a.re)}, ${a.sev.toLowerCase()})`).join('; ')}</div>${sec.map(s => `<div class="pfb"><b>${s[0]}</b><table>${s[1].map(x => `<tr><td class="d">${x.start}</td><td><b>${esc(x.n)}</b> ${esc(x.sig)}</td><td class="d">${isLt(x) ? 'Long term' : ''}</td><td class="d">${S.replaced.has(x.id) ? 'Renewed today' : S.deleted.has(x.id) ? 'Entered in Error' : stopOf(x) ? `Stopped ${stopOf(x).d}: ${esc(stopOf(x).why)}` : x.end ? `${x.left === 0 ? 'Ended' : 'Until'} ${x.end}` : 'No end date'}</td></tr>`).join('')}</table></div>`).join('')}<div class="pfb"><b>Other Medications</b><table>${OTHERMEDS.map(o => `<tr><td class="d">${o.d}</td><td>${esc(o.t)}</td></tr>`).join('')}</table></div><div class="sg pg">Page 1 of 1</div></div></div><div class="ac"><div>${S.rr.size ? `<b>Only the ${S.rr.size} ticked drugs are printed.</b> Take the ticks away to print them all.` : 'Every drug that is not stopped is printed, with every dose.'}</div>${big('primary', 'Print', 'nd', 'data-v="The browser\'s print window opens here."', 'print')}${big('outline-secondary', 'Close', 'panel', 'data-v=""')}</div>`); };


/* ---- print ---- */
/* ---------- print and fax ---------- */
const INK = '<svg viewBox="0 0 200 40" width="200" height="40" aria-label="FAKE signature" role="img"><path d="M6 30C14 6 22 6 20 24s14-20 18-8-2 18 8 6 12-14 16-2 10-2 16-6 8 14 16 4 14-14 20-2 12 6 22-2 18 4 34-6" fill="none" stroke="#111" stroke-width="1.8" stroke-linecap="round"/></svg>';
const SIZES = ['Letter', 'Half letter', 'A4', 'A6'], signed = () => oldSigned() ? true : S.ro ? false : S.sign === 'screen' && S.show?.drawn;
/* an earlier prescription keeps the signature it was sent with: a copy never signs again, whoever makes it */
const oldSigned = () => !!S.show?.old && !!(S.show.first || S.show.printed.length), who = () => S.ro ? HELPER : ME;
const unitOf = (u, q) => u ? ' ' + esc(u) + (/^(mL|g)$/.test(u) || Number(q) === 1 ? '' : 's') : '';
const SHEET = c => { const q = qOf(c), v = c.vals, start = v.sd ?? c.start; return c.kind === 'note' ? `<li><b>Note:</b> ${esc(c.sig)}</li>` : `<li><b>${esc(c.n)}</b><br>${esc(c.sig)}${v.spec ? `<br>${esc(v.spec)}` : ''}<br>${q ? `Qty: ${esc(q)}${unitOf(c.unit, q)} &nbsp; ` : ''}Repeats: ${esc(c.rep || 0)}${v.nosub ? ' &nbsp; <b>No substitution</b>' : ''}${v.lu ? ` &nbsp; LU Code: ${esc(v.lu)}` : ''}${!v.sdu && start && start !== (v.wd || TODAY) ? `<br>Start Date: ${esc(start)}` : ''}${v.di ? `<br>Dispense Interval: ${esc(v.di)}` : ''}${v.rfd || v.rfq ? `<br>Refill: ${v.rfq ? `Qty ${esc(v.rfq)} ` : ''}${v.rfd ? `every ${esc(v.rfd)} days` : ''}` : ''}</li>`; };
const longDay = d => new Date(d + 'T12:00:00Z').toLocaleDateString('en-US', { year: 'numeric', month: 'long', day: 'numeric', timeZone: 'UTC' });
function sheets(rx) {
  const per = { Letter: 7, A4: 7, 'Half letter': 3, A6: 2 }[S.size], pages = [], p = phNow(), big = /^(Letter|A4)$/.test(S.size); for (let i = 0; i < rx.items.length; i += per) pages.push(rx.items.slice(i, i + per));
  return pages.map((l, i) => `<div class="sheet ${big ? '' : 'half'}"><div class="s1"><div class="who"><span class="rxl" aria-hidden="true">Rx</span><span><b>${ME}</b><br>Pract. No. 999998<br>CARLOS Demo Clinic<br>Hamilton, Ontario L0R 4K3<br>Tel: 555-555-5555<br>Fax: 555-555-5555</span></div>${S.noph || !p ? '<div></div>' : `<div><b>${esc(p.n)}</b><br>${esc(p.a)}<br>${pcode(p.c)}<br>Tel: ${p.t}${p.f ? `<br>Fax: ${p.f}` : ''}</div>`}</div><div class="s2"><div><b>FAKE-Ruth FAKE-Alder</b>${S.prefs.dob ? ' &nbsp; DOB 1951-04-17' : ''}<br>12 FAKE Street, Hamilton, ON L8P 1A1<br>905-555-0123 &nbsp; HIN 0000000001 (FAKE)</div><div class="d">${rx.old ? longDay(rx.at) : LONGDAY}</div></div>${rx.replaces ? `<div class="rpl"><b>Replaces the prescription of ${rx.replaces} today.</b></div>` : ''}<ol start="${i * per + 1}">${l.map(SHEET).join('')}</ol>${S.pv.notes ? `<div class="sg">${esc(S.pv.notes)}</div>` : ''}<div class="sg">Signature:<div class="line">${signed() ? INK : ''}</div>${ME}${signed() ? `<br><span class="sm">Signed electronically by ${ME}, ${rx.old && rx.first ? rx.first : `${TODAY} 10:43`}</span>` : ''}${S.didPrint && (rx.printed.length > 1 || rx.first) ? `<br><span class="sm">Copy. Reprint by ${who()}. Originally ${rx.old && rx.faxed1 ? 'Faxed' : 'Printed'}: ${rx.old && rx.first ? rx.first : `${TODAY} ${rx.printed[0]}`}. Times Printed: ${rx.printed.length}</span>` : ''}${S.asfax ? '<div class="conf">This fax contains confidential patient information and should only be viewed by the intended recipient(s)</div>' : ''}<div class="pg">Page ${i + 1} of ${pages.length}</div></div></div>`).join('');
}
/* why Fax is off, in one sentence with one way out; empty when it is on */
function faxWhy(rx, wait) {
  const p = phNow();
  if (S.faxcfg === 'none') return ['The clinic has no outgoing fax account. An administrator can add one under Administration, Faxes, Configure Fax.', ''];
  if (S.faxcfg === 'denied') return ['You may not send faxes. Print the prescription, or ask your administrator.', ''];
  if (oldSigned() && !S.ro && p?.f && !wait && rx.fax?.st !== 'unsure') return null;
  if (S.ro && (!p || !p.f)) return [p ? `${esc(p.n)} has no fax number.` : 'No pharmacy is chosen.', 'Someone who may write prescriptions can add it.'];
  if (!p) return ['No pharmacy is chosen.', lk('Choose one', 'panel', '', 'data-v="pharmacy"')];
  if (!p.f) return [`${esc(p.n)} has no fax number.`, lk('Add one', 'phedit', p.id)];
  if (rx.fax?.st === 'unsure') return ['Check the last fax first.', ''];
  if (wait) return ['Answer the question above first.', ''];
  if (S.ro && !signed()) return ['It is not signed. Only the prescriber can sign it.', ''];
  if (S.ro && !rx.fax) return ['It was never faxed. The first fax is sent by someone who may write prescriptions.', ''];
  if (S.ro) return null;
  if (S.sign === 'paper') return ['A fax needs a signature on the screen.', ''];
  if (!signed()) return ['Sign first.', ''];
  return null;
}
function printPanel() {
  const rx = S.show, f = rx.fax, p = phNow(), un = f?.st === 'unsure', noq = rx.items.filter(c => !c.kind && !qOf(c) && !c.noq), old = rx.items.map(c => med(c.med)).filter(m => m && stopOf(m)), wait = noq.length && !rx.noqOk || old.length && !rx.stopOk && !rx.look, sent = f && !un && f.st !== 'failed', queued = f && f.st !== 'failed', why = faxWhy(rx, wait);
  const x = rx.old ? `<button type="button" class="btn btn-link" data-a="closerx" id="panx">${ic('xmark')} Close</button>` : `<button type="button" class="btn btn-link" data-a="editrx" id="panx" title="Change it. The next save replaces this one">${ic('pencil')} Edit Rx</button>`;
  const pv = `<div class="pv" tabindex="0" role="region" aria-label="What will be sent"><div class="btn-group btn-group-sm" role="group" aria-label="Show">${[['On paper', 0], ['As a fax', 1]].map(z => `<button type="button" class="btn btn-outline-secondary ${!!S.asfax === !!z[1] ? 'active' : ''}" aria-pressed="${!!S.asfax === !!z[1]}" data-a="asfax" data-v="${z[1]}">${z[0]}</button>`).join('')}</div>${sheets(rx)}</div>`;
  if (firstPrintBlocked(rx)) return win(`Prescription of ${rx.at}`, x, `${pv}<div class="ac">${msg('inf', FIRST_PRINT_NOTICE)}${big('outline-secondary', 'Close Window', 'closerx')}</div>`);
  if (rx.look) return win(`Prescription of ${rx.at}`, x, `${pv}<div class="ac"><div><b>A copy to look at.</b> Looking is not recorded as a reprint.</div>${big('secondary', 'Reprint', 'look0', '', 'print')}${big('outline-secondary', 'Close Window', 'closerx')}</div>`);
  const lastPrint = rx.printed.at(-1);
  const told = [
    old.length && !rx.stopOk ? msg('amb', `<b>${esc(old[0].n)} was stopped on ${stopOf(old[0]).d}: ${esc(stopOf(old[0]).why)}.</b> With a new copy the pharmacy can dispense it again.`, b2('outline-secondary', 'Print it anyway', 'stopok')) : '',
    noq.length && !rx.noqOk ? msg('amb', `<b>${names(noq)} ${noq.length > 1 ? 'have' : 'has'} no quantity.</b> The pharmacy may have to call you.`, (rx.old ? '' : b2('secondary', 'Edit Rx', 'editrx')) + b2('outline-secondary', 'Leave it out', 'noqok')) : '',
    un ? msg('amb', `<b>The fax result of ${f.at} could not be confirmed.</b> It may already be queued. Check the fax outbox before sending again. What does it say?`, b2('outline-secondary', 'It was sent', 'faxres', 'data-v="delivered"') + b2('outline-secondary', 'It was not sent', 'faxres', 'data-v="failed"')) : '',
    f?.st === 'failed' ? msg('amb', `<b>The fax of ${f.at} was not sent${f.how ? ': ' + f.how : ''}.</b> The pharmacy does not have it.`) : '',
    f?.st === 'queued' ? msg('ok', `<b>In the fax queue since ${f.at}.</b> To ${esc(f.to)}, ${f.no}. The Rx page shows when it is delivered.`) : '', f?.st === 'delivered' ? msg('ok', `<b>Faxed at ${f.at}</b> to ${esc(f.to)}, ${f.no}: ${f.how || 'delivered'}.`) : '',
    S.again ? msg('amb', `<b>This was already faxed at ${f.at}.</b> The pharmacy may dispense it twice.${p && f.to !== p.n ? ` The first fax went to ${esc(f.to)}. This one goes to ${esc(p.n)}.` : ''}`, b2('secondary', 'Send it again', 'faxgo', 'data-v="yes"') + b2('outline-secondary', 'Cancel', 'again0')) : '',
    S.didPrint ? msg('ok', `<b>Sent to the printer at ${lastPrint}.</b> Look if it came out: CARLOS cannot see that.`)
      : lastPrint ? msg('inf', `Last printed on ${lastPrint.includes(' ') ? lastPrint : TODAY + ' ' + lastPrint}.`) : '',
    rx.note ? msg('ok', `<b>Added to the encounter note</b> that is open in the ${S.noteTo || 'chart'}. Sign the note there.`) : '',
    rx.told ? msg('amb', `<b>The pharmacy may already have the first version.</b> Tell them. This page says that it replaces the prescription of ${rx.replaces}.`) : '',
  ].join('');
  const sign = oldSigned() ? `<fieldset class="fs"><legend>${ic('signature')} Signature</legend><div>Signed by <b>${ME}</b>${rx.first ? `, ${rx.first}` : ''}. A copy keeps this signature.</div></fieldset>` : S.ro ? `<fieldset class="fs"><legend>${ic('signature')} Signature</legend><div><b>Not signed.</b> Only the prescriber can sign it. Printed now, it has an empty line to sign on.</div></fieldset>` : `<fieldset class="fs"><legend>${ic('signature')} Signature</legend>${[['screen', 'Sign on the screen'], ['paper', 'Leave empty, sign on paper']].map(z => cb(z[1], S.sign === z[0], `name="sgn" data-c="sign" value="${z[0]}" ${queued ? 'disabled' : ''}`, 'radio')).join('')}${S.sign === 'screen' ? rx.drawn ? `<div>Signed at 10:43. ${queued ? 'It cannot be changed after a fax.' : lk('Clear', 'unsign', '', 'aria-label="Clear the signature"', 'eraser')}</div>` : '<button type="button" class="btn btn-outline-secondary pad" data-a="sign">Sign here with a finger, a pen or the mouse</button>' : ''}</fieldset>`;
  const go = `${big('primary', rx.printed.length ? 'Print again' : 'Print', 'print', `id="prnb" ${wait ? 'disabled' : ''}`, 'print')}${big('secondary', `${sent ? 'Fax again' : 'Fax'}${p ? ` to ${esc(p.n)}${p.f ? ', ' + p.f : ''}` : ''}`, 'faxgo', why ? 'disabled aria-describedby="faxwhy"' : '', 'fax')}${why ? `<div class="warnt" id="faxwhy">${ic('circle-info')} ${why[0]} ${why[1]}</div>` : ''}${rx.old ? '' : `<div>${cb('Add to encounter note', S.note, `data-a="note1" ${rx.note ? 'disabled' : ''}`)}<div class="quiet">CARLOS remembers your last choice.</div></div>`}`;
  const lines = S.faxcfg === 'lines' ? sel(['555-555-5555 (Hamilton)', '555-555-5556 (FAKE-Second office)'], '', 'aria-label="From Fax Number"') : '555-555-5555', addr = S.faxcfg === 'lines' ? `<span>Clinic address</span><span>${sel(['Hamilton', 'FAKE-Second office'], 'Hamilton', 'aria-label="Clinic address"')}</span>` : '';
  const where = `<fieldset class="fs"><legend>Where it goes</legend><div class="kv"><span>Pharmacy</span><span><b>${p ? esc(p.n) : 'None chosen'}</b> ${S.ro ? '' : lk('Change', 'panel', '', 'data-v="pharmacy" aria-label="Change the pharmacy"')}</span><span>Fax Number</span><span>${p?.f || 'none'}</span><span>From Fax Number</span><span>${lines}</span><span>Page size</span><span>${sel(SIZES, S.size, 'data-c="size" aria-label="Page size"')}</span>${addr}</div>${cb('Remove Pharmacy Info', S.noph, 'data-a="noph"')}</fieldset>`;
  return win(`Prescription of ${rx.at}`, x, `${pv}<div class="ac">${told}${sign}${go}${where}
    ${S.ro ? '' : F(`Additional Notes to add to Rx${S.pv.notes ? ' ' + tag('ok', 'Saved', 'check') : ''}`, `<textarea rows="2" data-i="p" data-k="notes">${esc(S.pv.notes || '')}</textarea>`)}<div><b>Drug Information:</b> ${rx.items.filter(c => !c.kind).map(c => lk(esc(c.n), 'nd', '', 'data-v="Drug Information opens in its own window, as today."')).join(', ')}</div>
    <div class="two">${S.ro ? '' : big('outline-secondary', 'Create New Prescription', 'closerx', 'data-v="new"', 'plus')}${big('outline-secondary', 'Close Window', 'closerx', 'id="closew"')}</div><div class="quiet">This window stays open after printing and faxing, until you close it.</div></div>`);
}

/* ---------- states that need words ---------- */
const gallery = () => {
  const b = (t, h, d) => `<div class="gi"><div class="gt"><b>${t}</b></div>${h}<div class="quiet">${d}</div></div>`, alg = x => box('allergy', 'Active Allergies', null, boxBtn('Open', 'none', '', 'Open allergies'), x), no = (h, c = 'amb') => msg(c, h), ck = (cls, chip, t, act = '') => alRow(cls, chip, `<span>${t}</span>`, act), tr = (t, a) => b2('outline-secondary', t, 'none', a ? `aria-label="${a}"` : ''), none = h => `<div class="none"><b>${h}</b></div>`, line = h => `<div class="ckl">${h}</div>`;
  const r = (n, sig, tags, cls = '') => `<tr class="${cls}"><td class="med"><b class="mn">${n}</b> <span>${sig}</span> <span class="tags">${tags.map(x => tag(...x)).join('')}</span></td></tr>`, spin = '<span class="spinner-border spinner-border-sm" aria-hidden="true"></span>';
  const g = (t, wide, tiles) => `<h2 class="gh2">${t}</h2><div class="gal${wide ? ' wide' : ''}">${tiles.join('')}</div>`;
  return g('Allergies', 0, [
    b('Allergies on file', allergyBox(ALLERGIES.filter(a => !a.off)), 'Severe first, then moderate and mild.'), b('Asked, none', alg(`${none('No known allergies')}<div class="none">Recorded 2026-11-02</div>`), 'Only when someone recorded NKDA.'), b('Never asked', alg(no('<b>Not recorded.</b> Ask the patient, then add the allergies or NKDA.')), 'Today this looks the same as "none".'), b('No permission', alg(no('<b>You do not have access to allergies.</b> Ask your administrator.')), 'Today the box is missing, with no message.'), b('Could not load', alg(no(`<b>Allergies could not be loaded.</b> Do not rely on this page for allergies. ${tr('Try again', 'Try again: load the allergies')}`, 'red')), 'Never an empty box.')])
  + g('Adding and changing an allergy', 1, [
    b('Not saved', no('<b>Allergy NOT saved: the server could not be reached.</b> Your entries are still in this form. Press "Add Allergy" to try again.', 'red'), 'The form keeps every entry.'), b('Not known if it was saved', no(`<b>The allergy save could not be confirmed: the server answered with an unexpected page; your session may have ended.</b> It may or may not have been recorded. Check the patient's allergy list before pressing "Add Allergy" again. ${tr('Load the list again')}`, 'red'), 'Pressing twice could record it twice.'), b('Changed elsewhere', no('<b>Allergy NOT saved: this allergy was changed or inactivated in another window after this form was opened.</b> Saving would record a second version of it.', 'red'), 'As today.'), b('Saved, but not known to the drug database', no('<b>The allergy was saved, but CARLOS could not look up its drug identifiers.</b> It may not be checked against prescriptions; review it before prescribing.'), 'The same words stand on every new prescription.'), b('Not inactivated', no('<b>The allergy could not be inactivated: the server refused the request (HTTP 403).</b> Reload the list to check its current status before trying again.', 'red'), 'As today.')])
  + g('Checks on a new prescription', 1, [
    b('Still checking', line(`<span>${spin} Checking allergies and interactions. Save waits for the answer</span>`), 'Today Save does not wait.'), b('Checked, none listed', line(OK('Interactions: none listed')), 'Today the card shows nothing.'), b('No data for this drug', line(NOK('<b>Interactions: not checked.</b> There is no data for this drug')), 'Today the card shows nothing.'), b('Check failed', ck('allergy', 'Could not check', 'Allergies and interactions could not be checked.', tr('Try again', 'Check again')), 'A failed check is never shown as "none listed". Save asks first.'), b('Turned off for this patient', ck('ask', 'Checks are off', 'Turned off in the master record of this patient.', tr('Change', 'Change the setting in the master record')), 'Today the card shows nothing.'), b('Turned off for the clinic', ck('ask', 'Allergy checks are off', 'Your clinic switched allergy checks off. Check allergies yourself.'), 'Today the card shows nothing.'), b('Your level hides some', ck('ask', 'Hidden by your level', '2 minor interactions are not shown.', tr('Show them')), 'Today nothing says so.'), b('Allergies never asked', ck('ask', 'Allergies not recorded', 'Nothing to compare with. Ask the patient.', tr('Open allergies')), 'Shown on every new prescription until it is answered.'), b('Allergy the database does not know', ck('ask', 'Not checked: FAKE-ALLERGEN', 'Reaction: hives. The drug database does not know this name. Review this allergy before prescribing.'), 'As today.'), b('Major interaction without details', ck('major', 'Major interaction: DIGOXIN', 'The drug data gives no effect and no evidence for this pair.'), 'It still needs an answer before Save.'), b('Creatinine missing', ck('ask', 'Kidney: not calculated', 'No creatinine on file.', tr('Enter it')), 'Asked only for drugs that have a dose table.'), b('Drug database being updated', ck('ask', 'Not checked', 'The drug database is being updated. Checks come back when it is done.', tr('Try again', 'Check again after the update')), 'Prescribing goes on, and the prescription is marked.')])
  + g('Directions and quantity', 1, [
    b('Working out the quantity', readLine(`<span>${spin} Reading the directions</span>`), 'Save waits for the answer.'), b('It did not work', readLine(`<span><b>The quantity could not be worked out.</b> The server did not answer.</span>${tr('Retry')}`, 'ask'), 'The typed directions stay as they are.'), b('More than 128 codes', ck('ask', 'Too many codes', 'Only the first 128 Limited Use codes are listed. Type the code if yours is missing.'), 'As today.')])
  + g('The drug list', 1, [
    b('Loading', line(`<span>${spin} Loading the drug profile</span>`), 'Never an empty table while it loads.'), b('No drugs', none('No medications recorded.'), 'Said in words.'), b('Could not load', no(`<b>The drug profile could not be loaded.</b> New drugs cannot be checked against it. ${tr('Try again', 'Load the drug profile again')}`, 'red'), 'Save waits until the list is back.'), b('A change was refused', no('<b>RAMIPRIL 10MG was not stopped.</b> Another person changed it at 10:40. The list was loaded again. Look at it, then try again.', 'red'), 'Today a switch flips back without a reason.')])
  + `<h2 class="gh2">Other kinds of rows</h2><table class="${TBL}"><caption class="sr">Examples of rows</caption><tbody>${r('Note', 'Please prepare all long-term drugs in weekly blister packs.', [['grey', 'Note for the pharmacy', 'note-sticky']])}${r('ACCUPRIL 20MG', 'Take 1 tab daily', [['', 'Imported from another clinic'], ['warn', 'Start date unknown', 'circle-question']])}${r('FAKE compounded cream 2%', 'Apply to the elbow BID', [['warn', 'Not checked: typed by hand', 'circle-question']])}${r('LASIX 40MG', 'Take 1 tab daily', [['', 'Started in 2019, day unknown'], ['', 'Hidden from CPP', 'eye-slash']], 'ltm')}${r('RAMIPRIL 5MG', 'Take 1 cap PO daily x 90 days', [['grey', 'Renewed 2026-10-30', 'repeat']], 'exp')}${r('CELEBREX 200MG', 'Take 1 cap daily', [['stop', 'Entered in Error', 'ban']], 'disc')}</tbody></table>`
  + g('Saving, printing and faxing', 1, [
    b('You were logged out', no(`<b>Your session has ended.</b> What you typed is still on this page. Log in again in the window that opens, then save. ${tr('Log in again')}`), 'Nothing typed is lost.'), b('The fax was refused', no('<b>The fax was not sent: the pharmacy\'s number was not accepted.</b> Correct the number, or print.', 'red'), 'With the reason of the fax service.'), b('The preview belongs to another prescription', no(`<b>The prescription preview is missing or belongs to a different prescription or patient.</b> Reopen the intended prescription before faxing. ${tr('Load it again')}`), 'Print and Fax are off. As today.'), b('The signature is there, the fax is not', no('<b>Signature found, but fax has not been sent.</b>'), 'As today.'), b('The note was not added', no(`<b>The fax is queued. The encounter note was not changed.</b> ${tr('Retry adding to encounter note')} ${tr('Copy the text')}`), 'Only the note is repeated, never the fax.'), b('The printing notes were changed elsewhere', no(`<b>Another window changed the additional notes.</b> Yours are not saved. ${tr('Reload current form')}`), 'As today.')]);
};


/* ---- scenes ---- */
/* ---------- scenes ---------- */
const base = () => {
  refill(FAVS, FAV0); refill(PHARM, PHARM0); MEDS.forEach(m => { m.rs = RS0[m.id]; });
  return { cards: [], added: [], stopped: new Map(), deleted: new Set(), replaced: new Set(), ltOff: new Set(), rr: new Set(), algs: ALLERGIES.map(a => ({ ...a })), nkda: false, phs: ['corner', 'harbour', 'lake'], fold: new Set(), grps: ['Antibiotics', 'Heart'], past: [], olds: {}, rx: null, show: null, view: 'Current', q: '', sug: false, hi: -1, exact: false, off: false, panel: null, pid: null, pv: {}, pdone: null, ret: null, back: null, msg: null, mt: null, after: false, down: false, tried: false, cover: false, sign: 'screen', size: 'Letter', note: false, noph: false, asfax: false, again: 0, faxcfg: 'ok', menu: null, allCols: false, sort: null, reprint: false, rq: '', rlog: null, gallery: false, ro: false, algTab: 'on', share: false, saidOk: null,
    prefs: { page: 'new', first: 'Current', q: '30', lev: "Use the clinic's level (Show all)", sign: 'Sign on the screen', close: false, qr: false, dob: true, ...Object.fromEntries(Object.keys(VIEWS).map(v => ['v:' + v, true])) }, focus: null, say: '' };
};
const six = () => ltList().map(fromMed), OPENP = (p, id, pv = {}) => () => { S.panel = p; S.pid = id; S.pv = pv; }, FAXED = (st, x = {}) => ({ st, at: '10:44', to: 'FAKE-Corner Pharmacy', no: '905-555-0166', ...x });
// Simulate the reply to a save-status check. No request leaves the mockup.
function checkSave() {
  S.cards = [CIPRO()];
  S.msg = 'lost';
  const pending = S;
  setTimeout(() => {
    if (S !== pending) return;
    if (new URLSearchParams(location.search).get('save') === 'not-saved') {
      S.msg = null;
      text('<b>The prescription was not saved.</b> Your entries are still here. You can save now.', null, 'red');
    } else {
      doSave(false);
    }
    draw();
  }, 3000);
}
const SCENES = [
  ['open', 'Opened', 'Write', 'As it opens from either chart. The names, the order and the colours are today\'s.', () => {}],
  ['search', 'Drug search', 'Write', 'Real product names. Try "cipro 500", "metf" or "warf". Down arrow and Enter pick one.', () => { S.q = 'amox'; S.sug = true; }],
  ['card', 'New prescription', 'Write', 'Change the directions and watch the quantity and the end date.', () => { S.cards = [CIPRO()]; }],
  ['allergy', 'Severe allergy', 'Write', 'Save waits for a reason or for "Remove". The two new drugs are also checked against each other.', () => { S.cards = [AMOX(), CIPRO()]; }],
  ['major', 'Major interaction', 'Write', 'Needs an answer, like a severe allergy. Moderate and minor ones do not.', () => { S.cards = [ERY()]; }],
  ['unclear', 'Unclear directions', 'Write', 'The questions of the new directions reader, with a button for each answer.', () => { S.cards = [TOBRA(), PRED({ sig: 'Take 8 tabs daily x 2 days then taper as directed' })]; }],
  ['reader', 'Written numbers', 'Write', 'A written quantity that does not fit, a dose that can be misread, and a course that is rounded up.', () => { S.cards = [CIPRO({ sig: 'Take 1 tab PO BID x 7 days. Mitte 20' }), PRED({ sig: 'Take .5 tab daily x 10 days' }), { ...MFM(), id: 'c12', sig: 'Take 1 1/2 tabs daily x 7 days', from: '', lt: 'No', dup: 'keep' }]; }],
  ['prn', 'As-needed drug', 'Write', 'Stopped before, no end date, and a default quantity: three things today\'s page does not say.', () => { S.cards = [IBU()]; }],
  ['dup', 'Already takes it', 'Write', 'The same ingredient is on the list. Replace it, or keep both.', () => { S.cards = [MFM()]; }],
  ['custom', 'CustomDrug and Note', 'Write', 'A drug typed by hand says that it is not checked. A note has no quantity.', () => { S.cards = [CUSTOM(), NOTE()]; }],
  ['gaps', 'Something is missing', 'Write', 'Save asks once about missing directions or a missing quantity, and names the drug.', () => { S.cards = [CIPRO({ sig: '', vals: {} }), { ...CUSTOM(), sig: 'Apply to the elbow BID x 14 days', qty: null, qsrc: null }]; trySave(true); }],
  ['lu', 'Limited Use code', 'Write', 'The codes for this drug, in readable rows.', () => { S.cards = [EZE()]; }],
  ['more', 'All fields', 'Write', 'Every field of today\'s card, in three groups that say what prints.', () => { S.cards = [CIPRO({ more: true })]; }],
  ['renew', 'Represcribe Long Term', 'Renew', 'Six renewals. Change a dose and the quantity follows.', () => { S.cards = six(); }],
  ['mixed', 'New drug and renewals', 'Renew', 'Everything not saved yet stands in one list. Nothing disappears.', () => { S.cards = [CIPRO(), fromMed(med('war')), fromMed(med('ram'))]; }],
  ['ticks', 'Forgotten ticks', 'Renew', 'Two drugs are ticked for ReRx but not staged. Save asks, as today.', () => { S.cards = [CIPRO()]; S.rr = new Set(['ram', 'ven']); S.msg = 'unstaged'; }],
  ['stop', 'Discontinue', 'Stop', 'No reason is chosen for you. With "Adverse reaction" an allergy can be recorded in the same step.', OPENP('stop', 'ram', { why: 'Choose a reason' })],
  ['del', 'Del', 'Stop', 'Names the drug, and can be undone.', OPENP('del', 'mac')],
  ['saved', 'Saved', 'Print and fax', 'Says what was saved, and that it has not been printed or faxed.', () => { S.cards = [CIPRO()]; doSave(false); }],
  ['print', 'Print and fax', 'Print and fax', 'Print and fax in one visit. The button names the pharmacy.', () => { S.cards = [CIPRO()]; doSave(true); S.rx.drawn = true; }],
  ['printed', 'After printing', 'Print and fax', 'Stays open until you close it. Fax is still possible.', () => { S.cards = [CIPRO()]; doSave(true); S.rx.drawn = true; S.note = true; A.print(); }],
  ['faxed', 'After faxing', 'Print and fax', 'The fax page has the confidentiality line. The signature can no longer be changed.', () => { S.cards = [CIPRO()]; doSave(true); S.rx.drawn = true; A.faxgo(); S.asfax = true; }],
  ['sign', 'Sign on the screen', 'Print and fax', 'Draw a signature to enable Fax.', () => { S.cards = [CIPRO()]; doSave(true); }],
  ['pages', 'Small paper', 'Print and fax', 'Every page has the patient, the prescriber, the signature and its number.', () => { S.size = 'Half letter'; S.cards = six(); doSave(true); S.rx.drawn = true; }],
  ['nofax', 'No fax number', 'Print and fax', 'A button that cannot be used says why, and what to do.', () => { S.phs = ['lake', 'corner', 'harbour']; S.cards = [CIPRO()]; doSave(true); S.rx.drawn = true; }],
  ['unsure', 'Fax not confirmed', 'Print and fax', 'Fax stays off until someone has looked.', () => { S.cards = [CIPRO()]; doSave(true); S.rx.drawn = true; S.rx.fax = FAXED('unsure'); }],
  ['reprint', 'Reprint', 'Print and fax', 'Opens where it opens today, with dose, quantity, pharmacy and every print.', () => { S.reprint = true; S.rlog = '1'; }],
  ['conflict', 'Changed elsewhere', 'When something is wrong', 'Another window changed the draft. Save is off until you choose.', () => { S.cards = [CIPRO()]; S.msg = 'conflict'; }],
  ['lost', 'Not known if saved', 'When something is wrong', 'Wait for the server to confirm whether the prescription was saved.', checkSave],
  ['down', 'Drug database down', 'When something is wrong', 'The message stays until the database answers. Try again, twice.', () => { S.down = true; S.cards = [fromMed(med('ram')), CIPRO()]; }],
  ['readonly', 'May only read', 'Who may do what', 'What a person may not do is not offered. Reprint and Fax again are.', () => { S.ro = true; S.reprint = true; }],
  ['copyro', 'A copy by a helper', 'Who may do what', 'Reprint and Fax again without the right to prescribe: the prescriber\'s signature stays, the copy names who made it.', () => { S.ro = true; S.reprint = true; const r = oldRx('0'); r.look = 0; showRx(r); A.print(); }],
  ['states', 'Other states', 'When something is wrong', 'Loading, empty, no permission, failed: each in words.', () => { S.gallery = true; }],
  ['allergies', 'Allergies', 'Allergies and pharmacy', 'Each entry says what it is compared with.', OPENP('allergies')],
  ['offalg', 'Inactive allergies', 'Allergies and pharmacy', 'Who inactivated it, when and why. It can be made active again.', () => { S.algTab = 'off'; S.panel = 'allergies'; }],
  ['addallergy', 'Add an allergy', 'Allergies and pharmacy', 'One search for classes, ingredients and brands.', OPENP('addallergy', null, { aq: 'amox', al: 'AMOXICILLIN' })],
  ['ownalg', 'Custom Allergy', 'Allergies and pharmacy', 'Says that it cannot be checked, and asks which kind it is.', OPENP('addallergy', null, { kind: 'own', own: 'FAKE adhesive tape' })],
  ['pharmacy', 'Pharmacy', 'Allergies and pharmacy', 'The pharmacies of this patient.', OPENP('pharmacy')],
  ['findpharm', 'Find a pharmacy', 'Allergies and pharmacy', 'Search by name, street, city or phone.', OPENP('pharmacy', null, { pq: 'hamilton' })],
  ['addpharm', 'Add a pharmacy', 'Allergies and pharmacy', 'Warns when the clinic already has it.', OPENP('addpharm', null, { n: 'FAKE-Hillside Pharmacy', a: '9 FAKE Crescent', city: 'Hamilton', prov: 'ON', pc: 'L9A 2B2', t: '905-555-0133', f: '905-555-0134' })],
  ['history', 'Drug history', 'Look up', 'Opens from the drug name, as today.', OPENP('history', 'met')],
  ['reason', 'Reason', 'Look up', 'The reason shows on the row once it is recorded.', OPENP('reason', 'ram')],
  ['details', 'All details', 'Look up', 'The fields that were spread over rare columns.', OPENP('details', 'met')],
  ['allcols', 'All columns', 'Look up', 'Today\'s columns, one click away.', () => { S.allCols = true; }],
  ['pprint', 'Print the profile', 'Look up', 'Every dose, and what has ended.', OPENP('pprint')],
  ['favs', 'Favourites', 'Settings', 'One place for editing, groups and copying.', OPENP('favs')],
  ['favedit', 'Edit a favourite', 'Settings', 'The same reading of the directions as on a prescription.', () => { S.panel = 'favs'; A.favedit(0); }],
  ['favcopy', 'Copy favourites', 'Settings', 'Only from colleagues who allow it.', OPENP('favcopy', null, { k0: true, k1: true })],
  ['favgroups', 'Favourite groups', 'Settings', 'A favourite can be in more than one group.', OPENP('favgroups')],
  ['pref', 'Preferences', 'Settings', 'Each prescriber chooses the old or the new page.', OPENP('pref')],
  ['legacy', 'Back to legacy Rx', 'Settings', 'Says first that unsaved prescriptions stay here.', () => { S.cards = [CIPRO(), fromMed(med('ram'))]; S.panel = 'legacy'; }],
  ['moved', 'What moved?', 'Settings', 'For the first days. Always reachable from the top bar.', OPENP('moved')],
];
const go = id => { const sc = SCENES.find(s => s[0] === id) || SCENES[0]; S = base(); S.scene = sc[0]; sc[4](); S.focus = null; S.say = ''; S.back = null; draw(); pgs().scrollTop = 0; };


/* ---- draw ---- */
/* ---------- draw ---------- */
const app = () => document.querySelector('.rx'), pgs = () => app().querySelector('.pgs');
const same = b => { if (!b) return null; if (b.id) return '#' + CSS.escape(b.id); let s = ''; for (const k of ['a', 'c', 'i', 'k', 'v', 'id']) if (b.dataset[k] != null) s += `[data-${k}="${CSS.escape(b.dataset[k])}"]`; if (s && (b.type === 'radio' || b.type === 'checkbox' && b.value !== 'on')) s += `[value="${CSS.escape(b.value)}"]`; return s || null; };
const grow = () => app().querySelectorAll('textarea[data-i=sig]').forEach(t => { t.style.height = 'auto'; t.style.height = t.scrollHeight + 2 + 'px'; });
const SCROLLERS = ['.pgs', '.pan .offcanvas-body', '.prn .pv', '.prn .ac'];
function draw() {
  const el = document.activeElement, inApp = el && app().contains(el), keep = inApp ? same(el) : null, pos = inApp && /TEXTAREA|INPUT/.test(el.tagName) && el.type !== 'checkbox' && el.type !== 'radio' && el.selectionStart != null ? [el.selectionStart, el.selectionEnd] : null, tops = SCROLLERS.map(q => app().querySelector(q)?.scrollTop || 0), full = S.panel === 'print' || S.panel === 'pprint', p = panel();
  app().innerHTML = bs(bar() + `<div class="pgs" ${full ? 'inert' : ''}><div class="lay${p && !full ? ' haspan' : ''}">${left()}<main>${S.gallery ? gallery() : search() + downBan() + banner() + textBan() + cardsHtml() + profile()}</main></div></div>` + (full ? '' : selectionBar()) + p);
  if (S.msg === 'lost') {
    pgs().tabIndex = 0;
    app().querySelectorAll('input, textarea, select, button').forEach(t => { t.disabled = true; });
  }
  grow(); SCROLLERS.forEach((q, i) => { const x = app().querySelector(q); if (x && tops[i] && S.panel === draw.p) x.scrollTop = tops[i]; else if (x && q === '.pgs') x.scrollTop = tops[i]; }); draw.p = S.panel;
  const f = S.focus || keep; if (f) { const t = app().querySelector(f); if (t) { t.focus({ preventScroll: f === keep && !S.focus }); if (S.focus) t.closest('.rxc,.rnx,.alert')?.scrollIntoView({ block: 'nearest' }); if (pos && f === keep) try { t.setSelectionRange(pos[0], pos[1]); } catch (e) { /* not a text box */ } } }
  S.focus = null; const say = document.getElementById('say'); if (say && S.say) { say.textContent = S.say; S.say = ''; }
  document.getElementById('scene').value = S.scene;
  const sc = SCENES.find(x => x[0] === S.scene), note = document.querySelector('.mk-note'); if (note && note.textContent !== sc[3]) note.textContent = sc[3];
}
const text = (t, undo, c) => { S.mt = { t, undo, c }; S.say = t.replace(/<[^>]+>/g, '') + (undo ? ' Undo is available.' : ''); if (undo) S.focus = '#undo'; };
const touch = c => { if (c.saved) { c.redo = c.saved; c.saved = null; } if (S.msg === 'saved') S.msg = null; };
const spoken = c => { if (c.kind) return ''; const w = checks(c).filter(a => a.k !== 'dup').map(a => a.chip); return `${w.length ? w.join('. ') + '.' : 'No allergy match.'} ${S.down || c.custom ? '' : nodataFor(c) ? 'Interactions not checked.' : w.some(x => /interaction/.test(x)) ? '' : 'No interaction listed.'}`; };
function addCard(c, focus) {
  const had = open().find(x => c.n && x.n === c.n && !c.kind); S.q = ''; S.sug = false; S.hi = -1; S.mt = null; if (!hold()) S.msg = null;
  if (had) { S.msg = 'dup'; S.dup = had.n; S.focus = `#${had.id}s`; S.say = `${had.n} is already in this prescription.`; return; }
  c.id = 'c' + (++seq); S.cards = [c, ...open()]; S.focus = focus ? `#${c.id}${focus}` : `#${c.id}s`; S.say = `${c.n || 'Drug typed by hand'} added. ${spoken(c)}`;
}
function fromProduct(g, st, form, brand) {
  const n = `${brand || g} ${st} ${form}`.replace(/(\d) (mg|mcg|%)/g, '$1$2').toUpperCase(), ings = g.toUpperCase().split(/ WITH | AND /), unit = /caps/.test(form) ? 'cap' : /tab/.test(form) ? 'tab' : /cream|ointment|gel/.test(form) ? 'g' : 'mL', mg = /^\d+(\.\d+)? mg$/.test(st) ? parseFloat(st) : null;
  const old = ings.length === 1 && MEDS.find(m => m.ings[0] === ings[0] && !m.ext && m.n.replace(/ /g, '').includes(st.replace(/ /g, '').toUpperCase()) && m.unit === unit);
  return card('x', { n, g, st, form, brand, ings, unit, mg, eye: /%/.test(st) && /solution|ointment|drops/.test(form) && /^(cipro|tobra)/i.test(g) ? 1 : 0, sig: old ? old.sig : '', from: old ? old.start : '', lt: old ? old.lt ? 'Yes' : 'No' : 'Unknown' });
}


/* ---- actions ---- */
/* ---------- what the buttons do ---------- */
function pick(v) {
  if (v.startsWith('own:')) { S.q = ''; S.sug = false; S.hi = -1; return stageIds([v.slice(4)]); }
  if (v.startsWith('fav:')) { const f = FAVS[v.slice(4)], c = favCard(f, f); c.lt = 'Unknown'; return addCard(c); }
  addCard(fromProduct(...v.split('|')));
}
/* a favourite keeps directions, quantity, repeats and "Substitution Not Allowed"; the rest is asked again */
const favCard = (e, x) => { const c = e.mk({ sig: x.sig || '' }); return { ...c, n: e.custom && x.dn ? x.dn : c.n, rep: x.rep || '0', vals: { nosub: !!x.nosub }, ...(x.q ? { qty: String(x.q), qsrc: 'typed' } : {}) }; };
function stageIds(ids) {
  const add = ids.filter(i => !renewing(i)).map(i => fromMed(med(i))); ids.forEach(i => S.rr.delete(i)); S.mt = null; if (!hold()) S.msg = null; if (!add.length) { S.say = 'Already in the new prescriptions.'; return; }
  S.cards = [...add, ...open()]; S.focus = `#${add[0].id}s`; S.say = `${plural(add.length, 'drug')} staged: ${add.map(c => c.n).join(', ')}.`;
}
function doSave(toPrint) {
  const o = S.cards.some(c => c.redo) ? S.cards : open(), prev = S.rx, redo = o.some(c => c.redo), at = prev ? '10:52' : '10:42'; if (!o.length) return;
  if (prev && redo) S.added = S.added.filter(r => !prev.items.some(i => i.id === r.card)); else if (prev) S.past.unshift(prev);
  const add = o.map(c => {
    const end = endsOn(c), d = c.dup === 'replace' && checks(c).find(a => a.dup)?.dup; if (c.med) S.replaced.add(c.med); if (d) S.replaced.add(d.id);
    return { id: 'n' + c.id, card: c.id, isNew: true, n: c.n || 'Drug typed by hand', ings: c.ings, sig: [c.sig, c.vals.spec].filter(Boolean).join('. '), unit: c.unit, q: qOf(c), rep: reps(c), start: c.vals.sdu ? 'unknown' : c.vals.sd || c.start, end, left: end ? Math.max(0, -daysAgo(end) - 1) : null, lt: c.lt === 'Yes' ? 1 : 0, kind: c.kind, rs: c.vals.ind, cm: c.vals.com, ext: c.vals.out ? c.vals.on || 'name not given' : '', nochk: S.down ? 'Not checked for allergies or interactions' : c.custom ? 'Not checked: typed by hand' : '' };
  });
  S.added = [...add, ...S.added]; S.rx = { at, items: o.map(c => ({ ...c, vals: { ...c.vals }, ans: { ...c.ans }, redo: null })), printed: [], fax: null, replaces: redo ? prev.at : null, told: redo && !!(prev.printed.length || prev.fax) };
  S.cards = []; S.mt = null; S.msg = 'saved'; S.say = `Saved at ${at}. ${o.length > 3 ? plural(o.length, 'prescription') : list2(o.map(c => c.n))}.`; S.focus = '#q';
  if (toPrint) showRx(S.rx);
}
function showRx(rx) { S.show = rx; S.didPrint = false; rx.stopOk = false; S.panel = 'print'; S.again = 0; S.asfax = false; S.focus = rx.look ? '#panx' : '#prnb'; }
const gapAt = { name: 'cn', note: 's', sig: 's', qty: 'q' };
function trySave(toPrint, sure) {
  if (hold()) return; const o = open(); S.after = toPrint;
  if (!o.length) { if (toPrint && S.rx) showRx(S.rx); else S.say = 'Nothing new to save.'; return; }
  const c = o.find(x => blocks(x).length);
  if (c) { const b = blocks(c)[0]; S.focus = b === 'sig' ? `#${c.id} .al.ask button` : `#${c.id} select[data-c=why]`; S.say = `${c.n} needs your answer before you can save.`; return; }
  const g = o.filter(x => gaps(x).length);
  if (g.length) { g.forEach(x => { x.gap = 1; }); const x = g[0], k = GAP[gaps(x)[0]]; S.focus = `#${x.id} [data-gap] button`; S.say = `${x.n || 'Drug typed by hand'}: ${k[0]}. ${k[1]}`; return; }
  if (S.rr.size && !sure) { S.msg = 'unstaged'; S.focus = '.alert [data-a=stage]'; S.say = `There ${S.rr.size === 1 ? 'is 1 unstaged ReRx drug' : `are ${S.rr.size} unstaged ReRx drugs`}.`; return; }
  S.rr.clear(); doSave(toPrint);
}
const dropRenewal = id => { const w = S.cards; S.cards = S.cards.filter(c => c.med !== id || c.saved); S.rr.delete(id); return () => { S.cards = w; }; };
const oldRx = v => { if (v[0] === 'n') return [S.rx, ...S.past].filter(Boolean)[v.slice(1)]; const r = OLDRX[v], fx = r.log.find(x => /ax/.test(x[1])); return S.olds[v] ||= { at: r.d, old: 1, first: r.log[0]?.[0] || '', faxed1: /ax/.test(r.log[0]?.[1] || ''), xlog: [], items: r.ids.map(i => ({ ...fromMed(med(i)), rn: false })), printed: r.log.filter(x => x[1] === 'Printed').map(x => x[0]), fax: fx ? FAXED(/failed/.test(fx[1]) ? 'failed' : 'delivered', { at: fx[0] }) : null }; };
const toast = t => { const x = document.querySelector('.mk-toast'); if (!x) return; x.textContent = t; x.hidden = false; clearTimeout(toast.t); toast.t = setTimeout(() => { x.hidden = true; }, 5000); };
const PF = '.pan .offcanvas-body input, .pan .offcanvas-body button, .pan .offcanvas-body select', done = (t, undo) => { S.pdone = { t, undo }; S.say = t.replace(/<[^>]+>/g, '') + (undo ? ' Undo is available.' : ''); };
const again = () => open().length ? ' The new prescriptions were checked again.' : '';
const A = {
  panel: (v, id, el) => { if (v) { if (S.panel === 'print' && v !== 'print') S.ret = 'print'; else if (!S.panel) S.back = same(el); if (v !== S.panel) S.pv = v === 'pharmacy' || v === 'print' ? { notes: S.pv.notes } : {}; S.focus = v === 'pprint' ? '#panx' : PF; S.panel = v; } else if (S.ret) { S.panel = S.ret; S.ret = null; S.focus = '#prnb'; } else { S.panel = null; S.focus = S.back || '#q'; S.back = null; } },
  pane: (v, id, el) => { if (!S.panel) S.back = same(el); S.pid = id; S.pv = {}; S.panel = v; S.focus = '.pan .offcanvas-body button, .pan .offcanvas-body input'; }, hist: (v, id, el) => { S.back = same(el); S.pid = id; S.panel = 'history'; S.focus = '#panx'; },
  view: v => { S.view = v; S.say = `${v}, ${plural(rows().filter(VIEWS[v]).length, 'medication')}.`; }, cols: () => { S.allCols = !S.allCols; }, sort: v => { const s = S.sort; S.sort = !s || s.k !== v ? { k: v, d: 1 } : s.d > 0 ? { k: v, d: -1 } : null; S.say = S.sort ? `Sorted by ${v}, ${S.sort.d > 0 ? 'ascending' : 'descending'}.` : 'Usual order.'; },
  off: () => { S.off = !S.off; S.focus = '#q'; }, exact: () => { S.exact = !S.exact; S.focus = '#q'; }, cover: () => { S.cover = !S.cover; }, menu: (v, id) => { S.menu = S.menu === id ? null : id; }, reprint: () => { S.reprint = !S.reprint; S.focus = '[data-a=reprint]'; }, rlog: v => { S.rlog = S.rlog === v ? null : v; }, fold: v => { S.fold.has(v) ? S.fold.delete(v) : S.fold.add(v); },
  rr: (v, id) => { S.rr.has(id) ? S.rr.delete(id) : S.rr.add(id); if (S.msg === 'unstaged') S.msg = null; S.say = `${S.rr.size} ticked for ReRx.`; }, rr0: () => { S.rr.clear(); S.say = 'No drug is ticked.'; S.focus = '#q'; }, stage: () => stageIds([...S.rr]), renew: () => stageIds(ltList().map(m => m.id)), rx1: (v, id) => { S.panel = null; stageIds([id]); }, saveanyway: () => { S.msg = null; trySave(S.after, true); },
  ltsw: (v, id) => { const f = () => { S.ltOff.has(id) ? S.ltOff.delete(id) : S.ltOff.add(id); }; f(); const m = med(id), on = isLt(m); text(`<b>LT Med of ${esc(m.n)} is now ${on ? 'Yes' : 'No'}.</b> ${on ? 'It stays on the active list until someone stops it.' : 'It leaves the active list when its supply ends.'}`, f); S.focus = `[data-a=ltsw][data-id="${id}"]`; },
  more: (v, id) => { const c = cof(id); c.more = !c.more; if (c.rn) c.open = true; }, tog: (v, id) => { const c = cof(id); c[v] = !c[v]; }, tick: (v, id, el) => { const c = cof(id), k = el.dataset.k; touch(c); c.vals[k] = !c.vals[k]; }, openrn: (v, id) => { cof(id).open = true; S.focus = `#${id}s`; }, shut: (v, id) => { const c = cof(id); c.open = false; c.f = null; c.more = false; S.focus = `#${id}s`; },
  fld: (v, id) => { const c = cof(id); c.f = c.f === v ? null : v || null; S.focus = c.f ? `#${id} .fe input, #${id} .fe button` : `#${id}s`; }, setv: (v, id, el) => { const c = cof(id), k = el.dataset.k; touch(c); c.vals[k] = v; c.f = null; S.focus = `#${id}s`; S.say = `${v} added.`; },
  setsig: (c, v) => { touch(c); c.sig = v; c.ov = null; c.noq = 0; c.nosig = 0; c.mok = 0; c.from = ''; if (c.qsrc !== 'typed' && (readSig(v, c).qty != null || readSig(v, c).mitte != null)) { c.qty = null; c.qsrc = null; } }, usesig: (v, id) => { const c = cof(id); A.setsig(c, v); c.f = null; S.focus = `#${id}s`; },
  notation: (v, id) => { const c = cof(id); A.setsig(c, c.sig.replace(/(^|[^\d.])\.(\d)/g, '$10.$2').replace(/(\d)\.0+(?!\d)/g, '$1')); S.focus = `#${id}s`; S.say = 'The dose is written without a leading point or a trailing zero now.'; },
  disp: (v, id) => { const c = cof(id), r = readSig(c.sig, c); touch(c); if (v === 'keep') c.mok = 1; else c.sig = c.sig.replace(/(\b(?:mitte|disp(?:ense)?|qty|quantity)\b\.?\s*:?\s*)\d+(?:\.\d+)?/i, `$1${r.qty}`); if (c.qsrc !== 'typed') { c.qty = null; c.qsrc = null; } S.focus = `#${id}q`; S.say = `Quantity ${qOf(c)}.`; },
  rename: (v, id) => { const c = cof(id); if (!c.vals.newn || c.vals.newn === c.n) { c.f = null; return; } touch(c); c.n = c.vals.newn; c.custom = 1; c.ings = []; c.g = null; c.f = null; c.ans = {}; S.say = 'The name was changed. This drug is no longer checked.'; S.focus = `#${id}s`; },
  favgrp: (v, id, el) => { const c = cof(id), g = el.value; c.favg = (c.favg || []).includes(g) ? c.favg.filter(x => x !== g) : [...(c.favg || []), g]; }, favsave: (v, id) => { const c = cof(id), t = c.vals.favn ?? `${c.n}, ${c.sig}`, copy = { ...c, vals: {}, ans: {}, f: null, more: false, gap: 0, saved: null, redo: null, rn: false, med: null }; FAVS.push({ t, grp: c.favg || [], sig: c.sig, q: c.qsrc === 'typed' ? c.qty : '', rep: c.rep, nosub: !!c.vals.nosub, custom: c.custom, dn: c.custom ? c.n : '', mk: o => ({ ...copy, vals: {}, ans: {}, ...o }) }); c.f = null; text(`<b>Added to Favourites:</b> ${esc(t)}`, null, 'ok'); S.focus = `#${id}s`; },
  histfav: (v, id) => { const m = med(id), t = `${m.n}, ${m.sig}`; if (FAVS.some(f => f.t === t)) return done('This is already one of your favourites.'); const f = { t, grp: [], sig: m.sig, mk: o => ({ ...fromMed(m), rn: false, med: null, was: null, qty: null, qsrc: null, ...o }) }; FAVS.push(f); done(`<b>Added to Favourites:</b> ${esc(t)}`, () => { FAVS.splice(FAVS.indexOf(f), 1); }); },
  favedit: v => { const f = FAVS[v]; S.pv = { i: v, t: f.t, sig: f.sig, q: f.q || '', rep: f.rep || '0', grp: [...f.grp], nosub: !!f.nosub, dn: f.dn || '' }; S.focus = '.pan [data-k=t]'; }, favback: () => { S.pv = {}; S.focus = '#fq'; }, pgrp: (v, id, el) => { const g = el.value, l = S.pv.grp || []; S.pv.grp = l.includes(g) ? l.filter(x => x !== g) : [...l, g]; },
  favcopy: () => { const l = FCOPY.filter((x, i) => S.pv['k' + i] && !FAVS.some(f => f.t === x.t)).map(x => ({ ...x, grp: [] })); if (!l.length) return; FAVS.push(...l); S.pv = {}; S.panel = 'favs'; done(`<b>Copied:</b> ${l.map(x => esc(x.t)).join('; ')}`, () => { l.forEach(f => FAVS.splice(FAVS.indexOf(f), 1)); }); S.focus = '#pundo'; },
  grpren: v => { S.pv = v ? { ren: v, rn: v } : {}; S.focus = v ? '#rn' : '#gn'; }, grpput: () => { const o = S.pv.ren, n = (S.pv.rn || '').trim(); if (!n || n !== o && S.grps.includes(n)) { S.say = n ? `There is already a group ${n}.` : 'Type a name.'; toast(S.say); S.focus = '#rn'; return; } S.grps = S.grps.map(g => g === o ? n : g); FAVS.forEach(f => { f.grp = f.grp.map(g => g === o ? n : g); }); S.pv = {}; done(`<b>Renamed:</b> ${esc(o)} is now ${esc(n)}`); S.focus = '#gn'; },
  grpup: v => { const i = S.grps.indexOf(v); if (i > 0) { S.grps.splice(i, 1); S.grps.splice(i - 1, 0, v); } done(`<b>${esc(v)}</b> moved up.`); S.focus = '#gn'; }, grpdel: v => { const o = [...S.grps], w = FAVS.filter(f => f.grp.includes(v)); S.grps = S.grps.filter(g => g !== v); w.forEach(f => { f.grp = f.grp.filter(g => g !== v); }); done(`<b>${esc(v)}</b> was deleted. Its favourites are kept.`, () => { S.grps = o; w.forEach(f => f.grp.push(v)); }); S.focus = '#pundo'; },
  grpnew: () => { const n = (S.pv.gn || '').trim(); if (!n || S.grps.includes(n)) { S.say = n ? `There is already a group ${n}.` : 'Type a name.'; toast(S.say); S.focus = '#gn'; return; } S.grps.push(n); S.pv = {}; done(`<b>${esc(n)}</b> was added.`); S.focus = '#gn'; },
  favput: () => { const p = S.pv, f = FAVS[p.i]; Object.assign(f, { t: p.t || f.t, sig: p.sig, q: p.q, rep: p.rep, grp: p.grp, nosub: p.nosub, dn: p.dn }); S.pv = {}; done(`<b>Saved:</b> ${esc(f.t)}`); S.focus = '#fq'; }, favdel: () => { const i = Number(S.pv.i), f = FAVS[i]; FAVS.splice(i, 1); S.pv = {}; done(`<b>Deleted:</b> ${esc(f.t)}`, () => { FAVS.splice(i, 0, f); }); S.focus = '#pundo'; },
  anyb: (v, id) => { S.cards.filter(c => c.off && !c.saved && (!id || c.id === id)).forEach(c => { touch(c); c.n = c.to; c.off = null; }); S.say = 'Written as any product sold now.'; S.focus = id ? `#${id}s` : '#q'; },
  keep: (v, id) => { const c = cof(id); touch(c); if (v === 'lt') c.lt = 'Yes'; else c.keep = Number(v); S.focus = `#${id}s`; S.say = v === 'lt' ? 'Marked as long term.' : `Stays on the active list until ${endsOn(c)}.`; }, ltask: (v, id) => { const c = cof(id); touch(c); if (v === 'Yes') c.lt = 'Yes'; c.ltAsked = 1; S.focus = `#${id}r`; }, dup: (v, id) => { cof(id).dup = v; S.focus = `#${id}s`; }, dupx: (v, id) => { cof(id).dup = null; S.focus = `#${id} [data-a=dup]`; },
  rm: (v, id) => { const w = S.cards, c = cof(id); if (c.saved) return text('<b>This one is saved.</b> To take it back, use Del in the drug list.'); S.cards = w.filter(x => x.id !== id); text(`<b>${esc(c.n || 'The drug typed by hand')} was removed</b> from the new prescriptions.`, () => { S.cards = w; }); },
  reset: () => { const w = S.cards; if (!open().length) { S.say = 'Nothing to clear.'; return; } S.cards = []; if (S.msg !== 'saved') S.msg = null; text('<b>All new prescriptions were cleared.</b>', () => { S.cards = w; }); }, undo: () => { S.mt?.undo?.(); S.mt = null; S.focus = '#q'; S.say = 'Undone.'; }, pundo: () => { S.pdone?.undo?.(); S.pdone = null; S.focus = PF; S.say = 'Undone.'; }, msg0: () => { S.msg = null; S.focus = '#q'; }, mt0: () => { S.mt = null; S.focus = '#q'; },
  search: () => { S.sug = true; S.focus = '#q'; }, pick, fav: v => pick('fav:' + v), custom: () => addCard(card('x', { n: S.q.trim(), custom: 1, sig: '', unit: '', lt: 'Unknown' }), 'cn'), note: () => addCard(card('x', { n: 'Note', kind: 'note', sig: '' })),
  reask: (v, id, el) => { cof(id).ans[el.dataset.k].ok = 0; }, anyway: (v, id, el) => { const c = cof(id), a = c.ans[el.dataset.k]; if (!a?.r || a.r === 'Other' && !a.o) return; touch(c); a.ok = 1; S.focus = `#${id}s`; S.say = 'Your reason is kept in the chart.'; },
  fill: (v, id) => { const c = cof(id), w = v.slice(2); touch(c); c.sig = v === 'right' ? c.sig.replace(/\bOD\b/i, 'in the right eye') : v === 'once' ? c.sig.replace(/\bOD\b/i, 'once daily') : c.sig.replace(/\s*((?:x|for)\s*\d.*)?$/i, m => ` ${v[0] === 'f' ? w : /both/.test(w) ? 'in both eyes' : 'in the ' + w}${m}`); const r = readSig(c.sig, c); S.focus = r.ask ? `#${id} .al.ask button` : `#${id}s`; S.say = r.ask || 'The directions are clear now.'; },
  noq: (v, id) => { const c = cof(id); touch(c); c.noq = 1; c.qty = ''; c.qsrc = 'typed'; S.focus = `#${id}q`; S.say = 'No quantity will be printed unless you type one.'; }, useq: (v, id) => { const c = cof(id); touch(c); c.qty = null; c.qsrc = null; S.focus = `#${id}q`; S.say = `Quantity ${qOf(c)}.`; },
  gapfix: (v, id) => { S.focus = `#${id}${gapAt[v]}`; const c = cof(id); if (c.rn && v === 'name') c.open = true; }, gapok: (v, id) => { cof(id)[v] = 1; trySave(S.after); },
  save: () => trySave(false), saveprint: () => trySave(true), reopen: () => showRx(S.rx), editrx: () => { S.panel = null; S.msg = null; S.cards = [...S.rx.items.map(c => ({ ...c, vals: { ...c.vals }, saved: S.rx.at })), ...open()]; S.focus = `#${S.cards[0].id}s`; },
  theirs: () => { S.msg = null; S.cards = [fromMed(med('ram')), CIPRO({ qty: '20', qsrc: 'typed' })]; text('<b>The other draft was loaded.</b> Your own entries were replaced.', null, 'ok'); }, mine: () => { S.msg = null; text('<b>Your entries are kept.</b> The changes of the other window are not used.', null, 'ok'); },

  retry: () => { if (!S.tried) { S.tried = true; S.say = 'Still not available.'; return; } S.down = false; S.tried = false; text(`<b>The drug database is back.</b>${again()}`, null, 'ok'); },
  stop: (v, id, el) => { if (S.panel !== 'del') S.back = same(el); S.pid = id; S.pv = { why: 'Choose a reason' }; S.panel = 'stop'; S.focus = '#why'; }, del: (v, id, el) => { S.back = same(el); S.pid = id; S.panel = 'del'; S.focus = '#delx'; },
  dostop: () => { const p = S.pv, m = med(S.pid); if (!p.why || p.why === 'Choose a reason') { S.focus = '#why'; S.say = 'Choose a reason first.'; return; } if (p.why === 'Entered in Error') return A.dodel(); const back = dropRenewal(m.id), al = p.al ? m.ings.map(i => ({ id: 's' + (++seq), name: i, hit: [i], re: p.com || p.why, sev: 'Unknown', c: 2, from: TODAY, ck: `Compared with every product that contains ${i.toLowerCase()}.` })) : []; S.stopped.set(m.id, { d: TODAY, why: p.why, com: p.com }); S.algs.push(...al); S.panel = null; text(`<b>${esc(m.n)} was discontinued:</b> ${esc(p.why)}. A signed note was added to the chart.${al.length ? ` ${esc(m.ings.join(' and '))} was added to the allergies.` : ''}`, () => { S.stopped.delete(m.id); S.algs = S.algs.filter(a => !al.includes(a)); back(); }); },
  dodel: () => { const m = med(S.pid), back = dropRenewal(m.id); S.deleted.add(m.id); S.panel = null; text(`<b>${esc(m.n)} was deleted</b> and marked "Entered in Error".`, () => { S.deleted.delete(m.id); back(); }); }, setrs: (v, id) => { const m = med(id); m.rs = v ?? S.pv.dx ?? ''; S.pv = {}; S.say = m.rs ? 'Reason added.' : 'Reason archived.'; S.focus = '#panx'; },
  algtab: v => { S.algTab = v; }, algnew: v => { S.pv = v ? { aq: v, al: v } : { kind: 'own' }; S.panel = 'addallergy'; S.focus = v ? '.pan textarea' : '#own'; }, algfind: () => { const q = S.pv.aq || ''; S.pv = { aq: q, al: ALGDB.filter(x => q.length > 2 && x[0].toLowerCase().includes(q.toLowerCase())).length === 1 ? ALGDB.find(x => x[0].toLowerCase().includes(q.toLowerCase()))[0] : '' }; S.panel = 'addallergy'; S.focus = '.pan input[name=alx], #aq'; },
  algedit: (v, id) => { const a = S.algs.find(x => x.id === id); S.pv = { ed: id, re: a.re, sev: a.sev, from: a.from }; S.panel = 'addallergy'; S.focus = '.pan textarea'; }, algoff: (v, id) => { S.pv = { id }; S.panel = 'algoff'; S.focus = '#offwhy'; },
  algoffgo: () => { const p = S.pv, a = S.algs.find(x => x.id === p.id); if (!p.why?.trim()) { p.err = 'Write a reason first.'; S.focus = '#offwhy'; return; } a.off = { d: TODAY, by: ME, why: p.why.trim() }; S.pv = {}; S.panel = 'allergies'; S.focus = '#panx'; done(`<b>${esc(a.name)} was inactivated.</b>${again()}`, () => { a.off = null; }); },
  algon: (v, id) => { const a = S.algs.find(x => x.id === id), o = a.off; a.off = null; S.algTab = 'on'; S.focus = '#panx'; done(`<b>${esc(a.name)} is active again.</b>${again()}`, () => { a.off = o; }); }, nkda: () => { S.nkda = true; S.focus = '#panx'; done('<b>"No known allergies" was recorded.</b>', () => { S.nkda = false; }); },
  algsave: () => { const p = S.pv, ed = S.algs.find(a => a.id === p.ed), d = ALGDB.find(x => x[0] === p.al), own = p.kind === 'own', err = (t, f) => { p.err = t; S.focus = f; }; if (!ed && own && !(p.own || '').trim()) return err('Write what the patient reacts to.', '#own'); if (!ed && own && !p.own2) return err('Choose what kind it is.', '.pan input[name=own2]'); if (!ed && !own && !d) return err('Search for the drug, class or ingredient and pick one.', '#aq'); if (!p.sev || p.sev === 'Choose') return err('Choose the severity. "Unknown" is a valid answer.', '#sev');
    const c = SEV.find(x => x[0] === p.sev)[1], from = p.from || TODAY; if (ed) { const old = { ...ed }; Object.assign(ed, { re: p.re, sev: p.sev, c, from }); S.pv = {}; S.panel = 'allergies'; S.focus = '#panx'; return done(`<b>${esc(ed.name)} was changed.</b>${again()}`, () => { Object.assign(ed, old); }); }
    const had = S.nkda, a = { id: 'a' + (++seq), name: own ? p.own.trim() : d[0], hit: own ? [] : d[2], re: p.re, sev: p.sev, c, from, ...(own ? /non-drug/.test(p.own2) ? { nc: 'Not a drug. Cannot be checked against prescriptions.' } : { nk: 1 } : { ck: d[3] }) }; S.algs.push(a); S.nkda = false; S.pv = {}; S.panel = 'allergies'; S.algTab = 'on'; S.focus = '#panx'; done(`<b>${esc(a.name)} was added.</b>${had ? ' The entry "No known allergies" was removed.' : ''}${again()}`, () => { S.algs = S.algs.filter(x => x !== a); S.nkda = had; }); },
  phfirst: (v, id) => { const o = S.phs; S.phs = [id, ...o.filter(x => x !== id)]; done(`<b>${esc(ph(id).n)}</b> is used now, and next time.`, () => { S.phs = o; }); S.focus = '#panx'; }, phrm: (v, id) => { const o = S.phs; S.phs = o.filter(x => x !== id); done(`<b>${esc(ph(id).n)}</b> was removed from this patient's list. The clinic's list keeps it.`, () => { S.phs = o; }); S.focus = '#pundo'; }, phadd: (v, id) => { const o = S.phs; S.phs = [id, ...o.filter(x => x !== id)]; S.pv = { notes: S.pv.notes }; S.panel = 'pharmacy'; done(`<b>${esc(ph(id).n)}</b> is used now, and was added to this patient's list.`, () => { S.phs = o; }); S.focus = '#panx'; },
  phnew: () => { S.pv = { notes: S.pv.notes, prov: 'ON', n: S.pv.pq || '' }; S.panel = 'addpharm'; S.focus = '.pan [data-k=n]'; }, phedit: (v, id, el) => { const p = ph(id), m = p.c.match(/^(.*), (\w\w) (.*)$/) || []; if (S.panel === 'print') S.ret = 'print'; else if (!S.panel) S.back = same(el); S.pv = { notes: S.pv.notes, id, n: p.n, a: p.a, city: m[1] || p.c, prov: m[2] || '', pc: m[3] || '', t: p.t, f: p.f, note: p.note || '' }; S.panel = 'addpharm'; S.focus = p.f ? '.pan [data-k=n]' : '.pan [data-k=f]'; },
  phsave: () => { const p = S.pv, e = ph(p.id), v = { n: (p.n || '').trim(), a: p.a || '', c: `${p.city || ''}, ${p.prov || ''} ${p.pc || ''}`, t: p.t || '', f: p.f || '', note: p.note || '' }; if (!v.n) { S.focus = '.pan [data-k=n]'; S.say = 'Write the name of the pharmacy.'; return; } if (e) { Object.assign(e, v); S.pv = { notes: p.notes }; S.panel = 'pharmacy'; S.focus = '#panx'; return done(`<b>${esc(v.n)}</b> was changed for the whole clinic.`); } const id = 'p' + (++seq); PHARM.push({ id, ...v }); A.phadd('', id); },
  legacy: (v, id, el) => { if (open().length) { S.back = same(el); S.pv = {}; S.panel = 'legacy'; S.focus = '.pan .ln button'; } else toast('Mockup: Legacy Rx opens here, for the same patient.'); }, legsave: () => { S.panel = null; trySave(false); if (!open().length) toast('Mockup: saved. Legacy Rx opens here, for the same patient.'); }, leggo: () => { S.panel = null; S.focus = '#q'; toast('Mockup: Legacy Rx opens here. The unsaved prescriptions stay on this page.'); },
  sign: () => { S.show.drawn = true; S.focus = '#prnb'; S.say = 'Signed.'; }, unsign: () => { S.show.drawn = false; S.focus = '[data-a=sign]'; }, note1: () => { S.note = !S.note; }, noph: () => { S.noph = !S.noph; }, asfax: v => { S.asfax = v === '1'; }, noqok: () => { S.show.noqOk = 1; S.focus = '#prnb'; }, stopok: () => { S.show.stopOk = 1; S.focus = '#prnb'; }, again0: () => { S.again = 0; S.focus = '#prnb'; },
  print: () => { if (firstPrintBlocked(S.show)) return; S.didPrint = true; const t = S.show.printed.length || S.show.old ? '10:46' : '10:43'; S.show.printed.push(t); S.show.xlog?.push([`${TODAY} ${t}`, 'Printed', who()]); if (S.note && !S.show.old) S.show.note = 1; S.focus = '#closew'; S.say = 'Sent to the printer.'; if (S.prefs.close) toast('Mockup: the Rx window closes here.'); }, faxgo: v => { const f = S.show.fax, p = phNow(); if (f && f.st !== 'failed' && v !== 'yes') { S.again = 1; S.focus = '.ac [data-a=faxgo][data-v=yes]'; S.say = 'This was already faxed. Send it again?'; return; } S.show.fax = { st: 'queued', at: f ? '10:47' : '10:44', to: p.n, no: p.f }; S.show.xlog?.push([`${TODAY} 10:47`, `Faxed to ${p.n}`, who()]); if (S.note && !S.show.old) S.show.note = 1; S.again = 0; S.focus = '#closew'; S.say = 'In the fax queue.'; }, faxres: v => { S.show.fax = { ...S.show.fax, st: v, how: v === 'delivered' ? 'sent, checked in the fax list' : '' }; S.focus = v === 'failed' ? '#prnb' : '#closew'; },
  closerx: () => { S.panel = null; S.again = 0; if (S.show === S.rx) { S.msg = 'saved'; S.focus = '.alert [data-a=reopen]'; } else S.focus = S.back || '#q'; S.show = null; }, rprint: (v, id, el) => { S.back = same(el); const r = oldRx(v); r.look = 0; showRx(r); }, rview: (v, id, el) => { S.back = same(el); const r = oldRx(v); r.look = 1; showRx(r); }, look0: () => { S.show.look = 0; S.focus = '#prnb'; },
  nd: v => toast('Mockup: ' + v), none: () => toast('Mockup: this button is drawn, but it does nothing here.'),
};
const C = {
  why: (c, t) => { const k = t.dataset.k; c.ans[k] = { r: t.value, o: c.ans[k]?.o || '' }; }, lt: (c, t) => { touch(c); c.lt = t.value; }, brand: (c, t) => { touch(c); c.brand = t.value; c.n = `${t.value || c.g} ${c.st} ${c.form}`.replace(/(\d) (mg|mcg|%)/g, '$1$2').toUpperCase(); }, v: (c, t) => { touch(c); c.vals[t.dataset.k] = t.value; }, ovf: (c, t) => { touch(c); c.ov = { ...c.ov, code: t.value || undefined }; }, ovp: (c, t) => { touch(c); c.ov = { ...c.ov, prn: t.checked }; },
  p: (c, t) => { S.pv[t.dataset.k] = t.value; }, pt: (c, t) => { S.pv[t.dataset.k] = t.checked; }, sign: (c, t) => { S.sign = t.value; }, size: (c, t) => { S.size = t.value; }, share: (c, t) => { S.share = t.checked; S.saidOk = 'share'; S.say = 'Saved.'; }, ph: (c, t) => { S.phs = [t.value, ...S.phs.filter(x => x !== t.value)]; S.say = `${phNow().n} is used now.`; },
  pref: (c, t) => { const k = t.dataset.k, v = t.type === 'checkbox' ? t.checked : t.value; if (k === 'size') S.size = v; else S.prefs[k] = v; if (k === 'sign') S.sign = v === 'Sign on the screen' ? 'screen' : 'paper'; if (k === 'first') S.view = v; S.saidOk = k; S.say = 'Saved.'; },
};
const LIVE = { p: 1, rq: 1, prefq: 1 };
const I = {
  sig: (c, t) => { if (c.kind) { touch(c); c.sig = t.value; } else A.setsig(c, t.value); }, qty: (c, t) => { touch(c); c.qty = t.value; c.qsrc = 'typed'; c.noq = 0; }, unit: (c, t) => { touch(c); c.unit = t.value; }, rep: (c, t) => { touch(c); c.rep = t.value; }, v: (c, t) => { touch(c); c.vals[t.dataset.k] = t.value; }, ov: (c, t) => { touch(c); c.ov = { ...c.ov, [t.dataset.k]: t.value }; }, cn: (c, t) => { touch(c); c.n = t.value; }, start: (c, t) => { touch(c); c.vals.sd = t.value; const m = t.value.match(/^(\d{4})(?:-(\d\d))?(?:-(\d\d))?$/); if (m) c.start = `${m[1]}-${m[2] || '01'}-${m[3] || '01'}`; }, oth: (c, t) => { c.ans[t.dataset.k].o = t.value; },
  p: (c, t) => { S.pv[t.dataset.k] = t.value; S.pv.err = null; }, rq: (c, t) => { S.rq = t.value; }, prefq: (c, t) => { S.prefs.q = t.value; S.saidOk = 'q'; },
};
function init() {
  const mk = document.querySelector('.mk'), grp = [...new Set(SCENES.map(s => s[2]))];
  mk.innerHTML = `<b>CARLOS Rx mockup · FAKE data</b>
    <label for="scene">Show a scene</label>
    <select id="scene">${grp.map(g => `<optgroup label="${g}">${SCENES.filter(s => s[2] === g).map(s => `<option value="${s[0]}">${s[1]}</option>`).join('')}</optgroup>`).join('')}</select>
    <span class="mk-note" aria-live="polite"></span>
    <span class="mk-sizes">Window: ${[['1027', '580', 'as it opens from the legacy chart today'], ['1366', '768', 'laptop'], ['1920', '1080', 'full screen']].map(z => `<button type="button" data-w="${z[0]}" data-h="${z[1]}" title="${z[2]}">${z[0]} x ${z[1]}</button>`).join('')}</span>`;
  document.getElementById('scene').addEventListener('change', e => go(e.target.value));
  document.addEventListener('click', e => {
    const w = e.target.closest('[data-w]'); if (w) { const f = document.querySelector('.mk-frame'); f.style.width = w.dataset.w + 'px'; f.style.height = w.dataset.h + 'px'; grow(); return; }
    const a = e.target.closest('[data-a]'); if (!a || a.disabled) { if ((S.sug && !e.target.closest('.fld')) || S.menu) { S.sug = false; S.menu = null; draw(); } return; }
    if (S.menu && a.dataset.a !== 'menu') S.menu = null; if (S.sug && !e.target.closest('.fld') && a.dataset.a !== 'search') S.sug = false; if (a.dataset.a !== 'pundo') S.pdone = null; S.saidOk = null;
    A[a.dataset.a]?.(a.dataset.v, a.dataset.id, a); draw();
  });
  document.addEventListener('change', e => {
    const t = e.target, k = t.dataset.c;
    if (!C[k]) return;
    S.saidOk = null;
    C[k](cof(t.dataset.id), t);
    // Keep the same select while the browser matches a typed reason.
    if (t.id === 'why' && S.panel === 'stop') {
      S.pv.al = false;
      document.getElementById('stop-advice').innerHTML = bs(stopAdvice(med(S.pid), S.pv));
      return;
    }
    draw();
  });
  document.addEventListener('input', e => { const t = e.target; if (t.id === 'q') { S.q = t.value; S.sug = true; S.hi = -1; return draw(); } const k = t.dataset.i; if (!k) return; const c = cof(t.dataset.id); if (I[k] && (c || LIVE[k])) { I[k](c, t); draw(); } });
  document.addEventListener('keydown', e => {
    if (e.target.closest('.mk')) return;
    if (e.key === 'Escape') { if (S.sug) S.sug = false; else if (S.menu) S.menu = null; else if (S.panel === 'print') A.closerx(); else if (S.panel) { const here = e.target.closest?.('.pgs'); S.pdone = null; A.panel(''); if (here) S.focus = null; } else { const c = S.cards.find(x => x.f); if (!c) return; c.f = null; S.focus = `#${c.id}s`; } return draw(); }
    /* a panel that covers part of the page keeps the Tab key to itself, so the cursor never goes to a control nobody can see */
    const pn = e.key === 'Tab' && S.panel && document.querySelector('.rx > .pan'); if (pn && pn.contains(document.activeElement) && app().clientWidth < 1700) { const l = [...pn.querySelectorAll('button, input, select, textarea, summary, a[href], [tabindex="0"]')].filter(x => !x.disabled && x.offsetParent && !(x.type === 'radio' && !x.checked && x.name && pn.querySelector(`input[name="${x.name}"]:checked`))), i = l.indexOf(document.activeElement), to = e.shiftKey ? i <= 0 ? l[l.length - 1] : null : i === l.length - 1 ? l[0] : null; if (to) { e.preventDefault(); to.focus(); } return; }
    if (e.key === '/' && !/INPUT|TEXTAREA|SELECT/.test(e.target.tagName) && !S.panel) { e.preventDefault(); document.getElementById('q')?.focus(); return; }
    if (e.key === 'Enter' && e.target.id === 'aq') { e.preventDefault(); A.algfind(); return draw(); }
    if (e.key === 'Enter' && e.target.dataset?.i === 'sig' && !e.shiftKey && !cof(e.target.dataset.id)?.kind) { e.preventDefault(); const c = cof(e.target.dataset.id); if (c.rn) c.open = true; c.f = 'spec'; S.focus = `#${c.id} .fe input`; return draw(); }
    if (e.target.id !== 'q') return;
    if (e.key === 'Tab') { if (S.sug) { S.sug = false; setTimeout(draw); } return; }
    if (!S.sug) { if (e.key === 'ArrowDown' && S.q) { S.sug = true; e.preventDefault(); draw(); } return; }
    const n = document.querySelectorAll('.opt[role=option]').length;
    if (e.key === 'ArrowDown') S.hi = Math.min(n - 1, S.hi + 1); else if (e.key === 'ArrowUp') S.hi = Math.max(-1, S.hi - 1); else if (e.key === 'Enter') { if (S.hi < 0) return; pick(document.getElementById('o' + S.hi).dataset.v); } else return;
    e.preventDefault(); draw(); document.getElementById('o' + S.hi)?.scrollIntoView({ block: 'nearest' });
  });
  addEventListener('resize', grow);
  const p = new URLSearchParams(location.search); if (p.get('bare')) document.body.classList.add('bare'); if (p.get('full')) document.body.classList.add('full');
  go(p.get('s') || (location.hash || '').slice(1) || 'open'); addEventListener('hashchange', () => { const h = location.hash.slice(1); if (SCENES.some(s => s[0] === h)) go(h); });
  if (p.get('fax')) { S.faxcfg = p.get('fax'); draw(); }
  window.__rx = { go, SCENES, state: () => S, draw, checks, readSig, blocks, gaps, qOf, endsOn, rows, current };
}
document.readyState === 'loading' ? document.addEventListener('DOMContentLoaded', init) : init();
})();
