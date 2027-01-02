/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * Unit tests for the keyboard wiring (#5058) and the typed text of src/main/webapp/share/calendar/calendar-setup.js.
 *
 * The Calendar.setup shim binds Flatpickr to a date box. A keyboard user could not reach most
 * calendar buttons (an <img>, or an <a> with no href) and, with allowInput, the arrow keys stayed in
 * the box. These tests run the real shim in a vm against a small fake DOM and a Flatpickr stub that,
 * like Flatpickr, copies its hook lists when it is created, and check what each key and click does.
 * The real Flatpickr's own day keys (arrows, Enter, Escape) are not re-tested here, nor is typing into the box:
 * calendar-eform-browser-check.js does that with the bundled Flatpickr in a browser. Run with:
 *   node --test scripts/calendar-setup-keyboard.test.js
 */

const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const CALENDAR = path.join(__dirname, '..', 'src', 'main', 'webapp', 'share', 'calendar');
const SHIM = fs.readFileSync(path.join(CALENDAR, 'calendar-setup.js'), 'utf8');

/** A DOM element with the parts the shim touches. */
function element(document, tagName, attributes = {}, textContent = '') {
  const attrs = new Map(Object.entries(attributes));
  const listeners = {};
  const el = {
    tagName, textContent, value: '', style: {}, validity: '',
    setCustomValidity: (message) => { el.validity = message; },
    reportValidity: () => { el.reported = (el.reported || 0) + 1; el.focus(); return !el.validity; },
    getClientRects: () => [{}],
    getBoundingClientRect: () => ({ left: 0, top: 0, bottom: 0 }),
    removeAttribute: (name) => { attrs.delete(name); },
    hasAttribute: (name) => attrs.has(name),
    getAttribute: (name) => (attrs.has(name) ? attrs.get(name) : null),
    setAttribute: (name, value) => { attrs.set(name, String(value)); },
    addEventListener: (type, fn) => { (listeners[type] ||= []).push(fn); },
    focus: () => { document.activeElement = el; },
    /** Dispatch an event; returns it, with defaultPrevented. */
    fire: (type, props = {}) => {
      const event = { type, defaultPrevented: false, preventDefault() { this.defaultPrevented = true; }, stopPropagation() {}, ...props };
      (listeners[type] || []).forEach((fn) => fn(event));
      return event;
    },
  };
  return el;
}

/**
 * Runs Calendar.setup on box `d` with trigger `dcal`; returns the page.
 * @param {Object} opts trigger: { tagName, attributes, text }; params: extra Calendar.setup params; tt: Calendar._TT
 */
function setUp({ trigger = { tagName: 'IMG' }, params = {}, tt = {}, guardedClose = true, field = true } = {}) {
  const document = { activeElement: null, addEventListener: () => {} };
  document.body = element(document, 'BODY');
  document.activeElement = document.body;
  const box = element(document, 'INPUT', { type: 'text', id: 'd' });
  const button = element(document, trigger.tagName, { id: 'dcal', ...(trigger.attributes || {}) }, trigger.text || '');
  const other = element(document, 'INPUT', { type: 'text', id: 'other' });
  const days = { selected: element(document, 'SPAN', {}, '5'), today: element(document, 'SPAN', {}, '19') };
  document.getElementById = (id) => ({ d: field ? box : null, dcal: button, other }[id] || null);
  // A trigger with no field gets a stand-in field inserted beside it (#5055).
  const inserted = [];
  document.createElement = (tagName) => {
    const el = element(document, tagName.toUpperCase());
    el.style = {};
    return el;
  };
  button.parentNode = { insertBefore: (el, before) => { inserted.push({ el, before }); } };
  button.nextSibling = other;
  const calendarContainer = {
    querySelector: (selector) => (/\.selected/.test(selector) ? days.selected : /\.today/.test(selector) ? days.today : null),
    contains: (el) => el === days.selected || el === days.today,
  };
  let instance = null;
  const flatpickr = (target, options) => {
    // Like Flatpickr: the hook lists are copied when the instance is created.
    const onClose = [].concat(options.onClose || []).slice();
    instance = {
      input: target, isOpen: false, calendarContainer, options, closes: 0, dates: [],
      config: options, l10n: LOCALE,
      formatDate: () => '2026-12-31',
      isEnabled: () => true,
      setDate(date) { this.dates.push(date); },
      open() { this.isOpen = true; },
      // Real Flatpickr's close() has no re-entry guard: it clears isOpen and fires onClose
      // every time it is called. guardedClose: false models that.
      close() {
        if (guardedClose && !this.isOpen) return;
        this.isOpen = false; this.closes += 1;
        if (this.closes > 50) throw new RangeError('close() re-entered itself');
        onClose.forEach((hook) => hook([], '', instance));
      },
      toggle() { if (this.isOpen) this.close(); else this.open(); },
    };
    return instance;
  };
  flatpickr.parseDate = () => undefined;
  const submitted = [];
  const windowListeners = {};
  function HTMLFormElement() {}
  HTMLFormElement.prototype.submit = function () { submitted.push(this); };
  const context = { console, document, flatpickr, HTMLFormElement, setTimeout: () => {},
    addEventListener: (type, fn) => { windowListeners[type] = fn; } };
  context.window = context;
  box.form = new HTMLFormElement();
  box.parentNode = { insertBefore: (el) => { inserted.push({ el }); el.parentNode = box.parentNode; }, removeChild: () => { inserted.pop(); } };
  context.Calendar = { _flatpickrReady: true, _pendingSetups: [], _pendingLocaleUrl: null, _FD: null, _flatpickrLocale: null, _TT: tt };
  vm.createContext(context);
  vm.runInContext(SHIM, context);
  context.Calendar.setup({ inputField: 'd', ifFormat: '%Y-%m-%d', button: 'dcal', ...params });
  assert.ok(instance, 'Calendar.setup did not initialise flatpickr');
  return { document, box, button, other, days, inserted, submitted, windowListeners, fp: instance, Calendar: context.Calendar };
}

const LOCALE = {
  months: {
    shorthand: ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'],
    longhand: ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'],
  },
  amPM: ['AM', 'PM'],
};

/** What the box's reader makes of a text, as local date and time, or undefined. */
function read(format, text, { partial = false, l10n = LOCALE } = {}) {
  const date = setUp().Calendar._dateReader(format, l10n, partial)(text);
  if (!date) return undefined;
  const pad = (n, size = 2) => String(n).padStart(size, '0');
  return `${pad(date.getFullYear(), 4)}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} `
    + `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}

test('shouldMakeAnImgTriggerAFocusableNamedButton_whenItHasNoName', () => {
  const page = setUp({ tt: { CHOOSE_DATE: 'Choisir une date' } });
  assert.equal(page.button.getAttribute('tabindex'), '0');
  assert.equal(page.button.getAttribute('role'), 'button');
  assert.equal(page.button.getAttribute('aria-label'), 'Choisir une date', 'the name comes from the calendar lang file');
});

test('shouldNameTheTriggerInEnglish_whenTheLangFileHasNoString', () => {
  assert.equal(setUp().button.getAttribute('aria-label'), 'Choose a date');
});

test('shouldKeepATriggersOwnName_whenItHasAltTitleOrText', () => {
  for (const trigger of [{ tagName: 'IMG', attributes: { alt: 'Calendar' } }, { tagName: 'IMG', attributes: { title: 'Pick' } },
    { tagName: 'A', text: 'pick' }]) {
    const page = setUp({ trigger });
    assert.equal(page.button.getAttribute('tabindex'), '0', `${trigger.tagName} is focusable`);
    assert.equal(page.button.getAttribute('aria-label'), null, `${trigger.tagName} keeps its own name`);
  }
});

test('shouldLeaveRealControlsFocusAndKeys_asTheyAre', () => {
  for (const trigger of [{ tagName: 'BUTTON', text: 'cal' }, { tagName: 'A', attributes: { href: '#' }, text: 'pick' },
    { tagName: 'INPUT', attributes: { type: 'button', value: '...' } }, { tagName: 'IMG', attributes: { tabindex: '-1' } }]) {
    const page = setUp({ trigger });
    const what = `${trigger.tagName} ${JSON.stringify(trigger.attributes || {})}`;
    assert.equal(page.button.getAttribute('role'), null, `${what} gets no role`);
    assert.equal(page.button.getAttribute('tabindex'), (trigger.attributes || {}).tabindex || null, `${what} keeps its tabindex`);
    assert.equal(page.button.getAttribute('aria-label'), null, `${what} keeps its own name, or stays out of the tab order unnamed`);
    const enter = page.button.fire('keydown', { key: 'Enter' });
    assert.equal(enter.defaultPrevented, false, 'the shim adds no key handler to a control the keyboard already activates');
    assert.equal(page.fp.isOpen, false);
  }
});

test('shouldNameAnIconOnlyButton_withoutChangingItsFocusOrKeys', () => {
  const page = setUp({ trigger: { tagName: 'BUTTON', attributes: { type: 'button' } }, tt: { CHOOSE_DATE: 'Wybierz datę' } });
  assert.equal(page.button.getAttribute('aria-label'), 'Wybierz datę');
  assert.equal(page.button.getAttribute('role'), null);
  assert.equal(page.button.getAttribute('tabindex'), null);
});

test('shouldLeaveAFormFieldTrigger_asItIs', () => {
  const page = setUp({ trigger: { tagName: 'INPUT', attributes: { type: 'text' } } });
  assert.equal(page.button.getAttribute('aria-label'), null);
  assert.equal(page.button.getAttribute('role'), null);
});

test('shouldOpenAndFocusTheChosenDay_whenEnterOrSpaceIsPressedOnAnImgTrigger', () => {
  for (const key of ['Enter', ' ']) {
    const page = setUp();
    page.button.focus();
    const event = page.button.fire('keydown', { key });
    assert.ok(event.defaultPrevented, `${JSON.stringify(key)} is taken by the trigger`);
    assert.equal(page.fp.isOpen, true);
    assert.equal(page.document.activeElement, page.days.selected, 'focus moves to the selected day');
  }
});

test('shouldIgnoreOtherKeys_onTheTrigger', () => {
  const page = setUp();
  const tab = page.button.fire('keydown', { key: 'Tab' });
  assert.equal(tab.defaultPrevented, false);
  assert.equal(page.fp.isOpen, false);
});

test('shouldFocusTheChosenDay_whenARealButtonIsActivatedFromTheKeyboard', () => {
  const page = setUp({ trigger: { tagName: 'BUTTON' } });
  page.button.focus();
  page.button.fire('click', { detail: 0 });
  assert.equal(page.fp.isOpen, true);
  assert.equal(page.document.activeElement, page.days.selected);
});

test('shouldOnlyToggle_whenTheTriggerIsClickedWithTheMouse', () => {
  const page = setUp();
  page.box.focus();
  page.button.fire('click', { detail: 1 });
  assert.equal(page.fp.isOpen, true);
  assert.equal(page.document.activeElement, page.box, 'a mouse click moves no focus into the calendar');
  page.fp.close();
  assert.equal(page.document.activeElement, page.box, 'and closing moves none either');
  page.button.fire('click', { detail: 1 });
  page.button.fire('click', { detail: 1 });
  assert.equal(page.fp.isOpen, false, 'a second click closes it, as before');
});

test('shouldReturnFocusToTheTrigger_whenACalendarOpenedFromItCloses', () => {
  const page = setUp();
  page.button.focus();
  page.button.fire('keydown', { key: 'Enter' });
  // Flatpickr focuses the box, then closes, when a day is picked or Escape is pressed.
  page.box.focus();
  page.fp.close();
  assert.equal(page.document.activeElement, page.button);
});

test('shouldLeaveFocusWhereTheUserMovedIt_whenTheCalendarClosesThen', () => {
  const page = setUp();
  page.button.fire('keydown', { key: 'Enter' });
  page.other.focus();
  page.fp.close();
  assert.equal(page.document.activeElement, page.other);
});

test('shouldStillCallThePagesOnClose_beforeTheFocusReturns', () => {
  const calls = [];
  const page = setUp({ params: { onClose: (cal) => calls.push(typeof cal.hide) } });
  page.button.fire('keydown', { key: 'Enter' });
  page.fp.close();
  assert.deepEqual(calls, ['function'], 'the page\'s onClose still gets the legacy calendar object');
  assert.equal(page.document.activeElement, page.button);
});

test('shouldBindAHiddenStandInAtTheTrigger_whenThereIsNoFieldAndThePageTakesTheDates', () => {
  // billingShortcutPg1.jsp: the trigger's field is a textarea named, not identified, billDate.
  const page = setUp({ field: false, trigger: { tagName: 'A', attributes: { href: '#' }, text: '[Service Date]' },
    params: { multiple: [], onClose: () => {} } });
  assert.equal(page.inserted.length, 1, 'one stand-in field is inserted');
  const { el, before } = page.inserted[0];
  assert.equal(page.fp.input, el, 'Flatpickr is bound to the stand-in, not to the trigger');
  assert.equal(before, page.other, 'the stand-in goes right after the trigger');
  assert.equal(el.tagName, 'INPUT');
  assert.equal(el.style.display, 'none');
  assert.equal(el.getAttribute('aria-hidden'), 'true');
  assert.equal(page.fp.options.positionElement, page.button, 'the calendar opens at the trigger');
  assert.deepEqual([...page.fp.options.ignoredFocusElements], [page.button], 'a press on the trigger does not count as leaving');
  page.button.fire('click', { detail: 1 });
  assert.equal(page.fp.isOpen, true, 'one click on the trigger opens it');
  page.button.fire('click', { detail: 1 });
  assert.equal(page.fp.isOpen, false, 'and the next closes it');
});

test('shouldKeepBindingToTheTrigger_whenThereIsNoFieldAndNoHookForTheDates', () => {
  const page = setUp({ field: false });
  assert.equal(page.inserted.length, 0, 'no stand-in: there would be nowhere to put the pick');
  assert.equal(page.fp.input, page.button);
});

test('shouldCloseOnce_whenThePagesOnCloseEndsWithCalHide', () => {
  // billingShortcutPg1.jsp's onClose ends with the jscalendar idiom cal.hide() (#5055).
  const page = setUp({ guardedClose: false, params: { onClose: (cal) => cal.hide() } });
  page.fp.open();
  page.fp.close();
  assert.equal(page.fp.closes, 1, 'hide() made while closing must not close again');
  assert.equal(page.fp.isOpen, false);
});

test('shouldStillCloseAnOpenCalendar_whenHideIsCalledFromOutsideOnClose', () => {
  let legacy;
  const page = setUp({ guardedClose: false, params: { onClose: (cal) => { legacy = cal; } } });
  page.fp.open();
  page.fp.close();
  page.fp.open();
  legacy.hide();
  assert.equal(page.fp.isOpen, false);
  assert.equal(page.fp.closes, 2);
});

test('shouldMoveIntoTheOpenCalendar_whenArrowDownIsPressedInAnEmptyBox', () => {
  const page = setUp();
  page.box.focus();
  page.fp.open();
  const event = page.box.fire('keydown', { key: 'ArrowDown' });
  assert.ok(event.defaultPrevented);
  assert.equal(page.document.activeElement, page.days.selected);
  page.box.focus();
  page.fp.close();
  assert.equal(page.document.activeElement, page.box, 'a calendar entered from the box gives focus back to the box');
});

test('shouldKeepArrowDownInTheBox_whenItHoldsText', () => {
  const page = setUp();
  page.box.focus();
  page.box.value = '2026-10';
  page.fp.open();
  const event = page.box.fire('keydown', { key: 'ArrowDown' });
  assert.equal(event.defaultPrevented, false);
  assert.equal(page.document.activeElement, page.box);
});

test('shouldOpenAndMoveIntoTheCalendar_whenAltArrowDownIsPressedInTheBox', () => {
  const page = setUp();
  page.box.focus();
  page.box.value = '2026-10-05';
  const event = page.box.fire('keydown', { key: 'ArrowDown', altKey: true });
  assert.ok(event.defaultPrevented);
  assert.equal(page.fp.isOpen, true);
  assert.equal(page.document.activeElement, page.days.selected);
});

test('shouldNotOpenFromTheBox_whenThePageReservesOpeningForItsButton', () => {
  const page = setUp({ params: { clickOpens: false } });
  page.box.focus();
  const event = page.box.fire('keydown', { key: 'ArrowDown', altKey: true });
  assert.equal(event.defaultPrevented, false);
  assert.equal(page.fp.isOpen, false);
});

test('shouldCloseTheCalendarAndKeepFocus_whenEscapeIsPressedInTheBox', () => {
  const page = setUp();
  page.box.focus();
  page.fp.open();
  const event = page.box.fire('keydown', { key: 'Escape' });
  assert.ok(event.defaultPrevented);
  assert.equal(page.fp.isOpen, false);
  assert.equal(page.document.activeElement, page.box);
  const closed = page.box.fire('keydown', { key: 'Escape' });
  assert.equal(closed.defaultPrevented, false, 'Escape in the box with the calendar closed is left to the page');
});

test('shouldReadARealDate_inTheFormatOfTheBox', () => {
  for (const [format, text, expected] of [
    ['Y-m-d', '1980-05-12', '1980-05-12 00:00:00'], ['Y-m-d', '1980/05/12', '1980-05-12 00:00:00'],
    ['Y-m-d', ' 1980-5-2 ', '1980-05-02 00:00:00'], ['Y-m-d', '2024-02-29', '2024-02-29 00:00:00'],
    ['Y-m-d', '0099-01-01', '0099-01-01 00:00:00'], ['Y/m/d', '1980-05-12', '1980-05-12 00:00:00'],
    ['d/m/Y', '12/05/1980', '1980-05-12 00:00:00'], ['d/m/Y', '12.05.1980', '1980-05-12 00:00:00'],
    ['Ymd', '19800512', '1980-05-12 00:00:00'], ['d-M-Y', '12-may-1980', '1980-05-12 00:00:00'],
    ['F j, Y', 'May 2, 1980', '1980-05-02 00:00:00'], ['M Y', 'May 1980', '1980-05-01 00:00:00'],
    ['Y-m-d H:i', '1980-05-12 14:30', '1980-05-12 14:30:00'], ['Y-m-d H:i', '1980-05-12', '1980-05-12 00:00:00'],
    ['Y-m-d H:i:S', '1980-05-12 14:30:15', '1980-05-12 14:30:15'], ['Y-m-d H:i:S', '1980-05-12 14:30', '1980-05-12 14:30:00'],
    ['Y-m-d h:i K', '1980-05-12 12:05 am', '1980-05-12 00:05:00'], ['Y-m-d h:i K', '1980-05-12 2:05 PM', '1980-05-12 14:05:00'],
    ['d-M-Y H:i', '12-May-1980 14:30', '1980-05-12 14:30:00'],
  ]) assert.equal(read(format, text), expected, `"${text}" in ${format}`);
  assert.match(read('d', '31'), /-01-31 /, 'a box for the day alone');
  const french = { ...LOCALE, months: { ...LOCALE.months, shorthand: ['janv', 'févr', 'mars', 'avr', 'mai', 'juin', 'juil', 'août', 'sept', 'oct', 'nov', 'déc'] } };
  assert.equal(read('d-M-Y', '12-Févr.-1980', { l10n: french }), '1980-02-12 00:00:00');
});

test('shouldRefuseText_thatIsNoExactDateInTheFormat', () => {
  for (const [format, ...texts] of [
    ['Y-m-d', '19800512', '05/02/2026', '02-05-2026', '5/3/2026', 'Mar 5 2026', '20260405', '2026-02-31', '2023-02-29', '2026-13-01',
      '2026-00-10', '2026-01-00', '0000-01-01', '26-03-05', '2026', '2026-05', 'abc', '2026-05-12x', '2026-05-12 09:30'],
    ['d/m/Y', '1980-05-12', '31/02/1980', '05/12', '12/05/80'],
    ['Ymd', '1980512', '1980-05-12'], ['M Y', '1980', 'Foo 1980'], ['d', '32', '0'],
    ['Y-m-d H:i', '12/11/2026 09:30', '2026-05-12 24:00', '2026-05-12 09:60', '2026-05-12 9'],
    ['Y-m-d h:i K', '2026-05-12 13:05 PM', '2026-05-12 0:05 AM', '2026-05-12 9:05', '2026-05-12 9:05 XM'],
  ]) for (const text of texts) assert.equal(read(format, text), undefined, `"${text}" in ${format}`);
});

test('shouldReadAYearOrAYearAndMonth_onlyWhereThePageAcceptsThem', () => {
  assert.equal(read('Y-m-d', '2019', { partial: true }), '2019-01-01 00:00:00');
  assert.equal(read('Y-m-d', '2019-05', { partial: true }), '2019-05-01 00:00:00');
  assert.equal(read('Y-m-d', '2019-05-06', { partial: true }), '2019-05-06 00:00:00');
  assert.equal(read('Y-m-d', '2019-13', { partial: true }), undefined);
  const allergy = fs.readFileSync(path.join(CALENDAR, '..', '..', 'WEB-INF', 'jsp', 'rx', 'AddReaction2.jsp'), 'utf8');
  assert.match(allergy, /<carlos:script src="\/js\/rx\/addReaction\.js"/, 'the allergy page loads its reaction script');
  assert.match(allergy, /data-start="rx\.addReaction"/, 'the allergy form starts its reaction script');
  const allergyScript = fs.readFileSync(path.join(CALENDAR, '..', '..', 'js', 'rx', 'addReaction.js'), 'utf8');
  assert.match(allergyScript, /inputField:\s*['"]startDate['"],[^}]*partialDates:\s*true/, 'the allergy start date accepts them (#4807)');
});

test('shouldLeaveTheParsingToFlatpickr_whenTheFormatIsUnknown', () => {
  const page = setUp({ params: { ifFormat: 'yyyy-mm-dd' } });
  assert.equal(page.Calendar._dateReader('yyyy-mm-dd', LOCALE, false), null);
  page.box.value = 'abc';
  page.fp.setDate('abc', true);
  assert.deepEqual(page.fp.dates, ['abc']);
});

test('shouldKeepAndMarkTheTextAndStopTheSave_whenItIsNoDate', () => {
  const page = setUp();
  page.box.focus();
  page.box.fire('focus');
  for (const text of ['19800512', '2026-02-31', '2026-05']) {
    page.box.value = text;
    page.box.fire('input', { isTrusted: true });
    page.fp.setDate(text, true, 'Y-m-d');
    assert.equal(page.box.value, text);
    assert.deepEqual(page.fp.dates, [], 'Flatpickr never sees the text');
    assert.equal(page.box.getAttribute('aria-invalid'), 'true');
    assert.match(page.box.validity, /2026-12-31/, 'the message shows how to write the date');
    assert.equal(page.inserted.length, 1, 'one message, however often the text is refused');
    page.box.form.submit();
    const event = { target: page.box.form, submitter: null, preventDefault() { this.stopped = true; }, stopImmediatePropagation() {} };
    page.windowListeners.submit(event);
    assert.deepEqual(page.submitted, []);
    assert.equal(event.stopped, true);
  }
  page.box.value = '1980-05-12';
  page.box.fire('input');
  page.fp.setDate('1980-05-12', true, 'Y-m-d');
  assert.equal(page.fp.dates.length, 1);
  assert.equal(page.fp.dates[0].getTime(), new Date(1980, 4, 12).getTime());
  assert.equal(page.box.getAttribute('aria-invalid'), null);
  assert.equal(page.box.getAttribute('aria-describedby'), null);
  assert.equal(page.box.validity, '');
  assert.equal(page.inserted.length, 0);
  page.box.form.submit();
  assert.deepEqual(page.submitted, [page.box.form]);
});

test('shouldNeitherChangeNorRefuseTheText_whenTheUserDidNotTypeIt', () => {
  const page = setUp();
  page.box.value = 'May 2019';
  page.box.fire('focus');
  page.fp.setDate('May 2019', true, 'Y-m-d');
  page.box.value = '2019-05'; // a page script's own spelling, announced as page scripts do
  page.box.fire('input', { isTrusted: false });
  page.fp.setDate('2019-05', true, 'Y-m-d');
  assert.equal(page.box.value, '2019-05');
  assert.deepEqual(page.fp.dates, []);
  assert.equal(page.box.validity, '');
  page.box.form.submit();
  assert.equal(page.submitted.length, 1);
});

/** The string is there in every lang file, translated, with the same place for the example date. */
function assertTranslated(key) {
  const string = (lang) => new RegExp(`${key}"\\] = "([^"]+)"`)
    .exec(fs.readFileSync(path.join(CALENDAR, 'lang', `calendar-${lang}.js`), 'utf8'))?.[1];
  const english = string('en');
  assert.ok(english, `calendar-en.js has no ${key} string`);
  for (const lang of ['es', 'fr', 'pl', 'pt']) {
    const text = string(lang);
    assert.ok(text, `calendar-${lang}.js has no ${key} string`);
    assert.notEqual(text, english, `calendar-${lang}.js has the English text, not a translation`);
    assert.equal(text.includes('{0}'), english.includes('{0}'), `calendar-${lang}.js shows the example date`);
  }
}

test('shouldNameTheTrigger_inEveryCalendarLangFile', () => assertTranslated('CHOOSE_DATE'));

test('shouldSayThatADateCannotBeRead_inEveryCalendarLangFile', () => assertTranslated('INVALID_DATE'));
