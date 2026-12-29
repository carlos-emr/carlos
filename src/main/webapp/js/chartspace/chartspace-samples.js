/*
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * The ChartSpace template editor's boxes (#4349): invented rows for a made-up patient, so a layout
 * is edited without opening anyone's chart. Included only on the template page
 * (ViewChartSpaceTemplateController), after chartspace-block-fetch.js: it replaces the shared block
 * requests (ChartSpace.fetchBlock / fetchBlocks) with answers made here, so no box ever asks the
 * server for a patient's data. Every value is FAKE, no row links anywhere, and the answers have
 * the shapes the boxes read (RowBlockDto, the allergies, medications and preventions blocks).
 *
 * Three samples (body data-sample, ChartSpaceSamplePatient): "none", a new chart with every box
 * empty; "some", a few rows in most boxes; "lots", more rows than most boxes show.
 */
(function (root) {
  'use strict';

  var SAMPLES = ['none', 'some', 'lots'];
  // How many rows each box gets in the "lots" sample: past what a box shows, so "6 of 25" shows.
  var LOTS = 25;
  // The "some" sample's rows per box.
  var SOME = 3;

  // Each list box's rows, newest first; "lots" repeats them further back in time.
  var ROWS = {
    documents: ['FAKE Consultation letter', 'FAKE Imaging report', 'FAKE Discharge summary', 'FAKE Referral'],
    labs: ['FAKE CBC', 'FAKE Lipid panel', 'FAKE HbA1c', 'FAKE Electrolytes'],
    ticklers: ['FAKE Call patient with results', 'FAKE Book follow-up', 'FAKE Renew prescription'],
    measurements: ['FAKE BP 128/82', 'FAKE Weight 72 kg', 'FAKE Heart rate 68'],
    consultations: ['FAKE Cardiology', 'FAKE Dermatology', 'FAKE Orthopaedics'],
    econsults: ['FAKE eConsult: dermatology reply', 'FAKE eConsult: cardiology reply'],
    forms: ['FAKE Annual health exam', 'FAKE Rourke 2020'],
    eforms: ['FAKE Lab requisition', 'FAKE Imaging requisition'],
    socialHistory: ['FAKE Non-smoker', 'FAKE Exercises twice a week'],
    medicalHistory: ['FAKE Hypertension', 'FAKE Appendectomy'],
    concerns: ['FAKE Fatigue'],
    reminders: ['FAKE Repeat bloodwork in 3 months'],
    familyHistory: ['FAKE Father: coronary artery disease', 'FAKE Mother: type 2 diabetes'],
    otherMeds: ['FAKE Vitamin D 1000 IU daily'],
    riskFactors: ['FAKE Family history of heart disease'],
    familyDoctor: ['FAKE-Doctor, FAKE-Family'],
    messenger: ['FAKE Message about results'],
    hrm: ['FAKE Hospital report', 'FAKE Emergency visit'],
    diseaseRegistry: ['FAKE 401 Hypertension', 'FAKE 250 Diabetes'],
    unresolvedIssues: ['FAKE Elevated blood pressure'],
    resolvedIssues: ['FAKE Ankle sprain'],
    dsAlerts: ['FAKE Influenza vaccine due'],
    careTeam: ['FAKE-Nurse, FAKE-Practice', 'FAKE-Pharmacist, FAKE-Community']
  };
  // Boxes that hold only a few entries however long the chart: never more rows than this.
  var MOST = { familyDoctor: 1, careTeam: 4 };
  // A widget the layout adds (w1, w2...): latest results and findings answer the same rows.
  var WIDGET_ROWS = ['FAKE result: within normal limits', 'FAKE result: mild change', 'FAKE result: unchanged'];

  var ALLERGIES = [
    { description: 'FAKE Penicillin', reaction: 'FAKE rash', severityCode: '3' },
    { description: 'FAKE Peanuts', reaction: 'FAKE swelling', severityCode: '4' },
    { description: 'FAKE Latex', reaction: '', severityCode: '1' }
  ];
  var MEDICATIONS = [
    { name: 'FAKE Ramipril', instructions: 'FAKE Ramipril 5 mg PO once daily', longTerm: true, current: true },
    { name: 'FAKE Metformin', instructions: 'FAKE Metformin 500 mg PO twice daily', longTerm: true, current: true },
    { name: 'FAKE Amoxicillin', instructions: 'FAKE Amoxicillin 500 mg PO three times daily x 7 days', longTerm: false, current: false }
  ];
  var PREVENTIONS = [
    { name: 'FAKE Influenza', state: 'DUE' },
    { name: 'FAKE Tdap', state: 'UP_TO_DATE' },
    { name: 'FAKE Colon screening', state: 'PENDING' },
    { name: 'FAKE Mammogram', state: 'DECLINED' }
  ];

  /** The sample on this page, from the body's data-sample (the server's choice); "some" otherwise. */
  function sampleOf(doc) {
    var value = doc && doc.body && doc.body.getAttribute ? doc.body.getAttribute('data-sample') : null;
    return SAMPLES.indexOf(value) === -1 ? 'some' : value;
  }

  /** A day n weeks back from a fixed day, so the rows read the same on every visit. */
  function weeksBack(n) {
    var day = new Date(Date.UTC(2026, 10, 30) - n * 7 * 86400000);
    return day.toISOString().slice(0, 10);
  }

  /** count rows made from the titles, cycling through them further back in time. */
  function take(titles, count, make) {
    var out = [];
    for (var i = 0; i < count; i++) {
      out.push(make(titles[i % titles.length], i));
    }
    return out;
  }

  function rows(titles, count) {
    return take(titles, count, function (title, i) {
      return { title: title, value: '', date: weeksBack(i * 3), hint: '', path: '', flags: [], details: [] };
    });
  }

  function answer(items) {
    return items.length ? { status: 'OK', items: items } : { status: 'EMPTY', items: [] };
  }

  /**
   * The answer a box gets in a sample.
   *
   * @param {string} sample none, some or lots
   * @param {string} id     the block or widget id
   * @return {object} the block's JSON
   */
  function blockAnswer(sample, id) {
    if (sample === 'none') {
      return { status: 'EMPTY', items: [] };
    }
    var lots = sample === 'lots';
    if (id === 'allergies') {
      return answer(take(ALLERGIES, lots ? ALLERGIES.length : 1, function (a, i) {
        return { description: a.description, reaction: a.reaction, startDate: weeksBack(i * 40), severityCode: a.severityCode };
      }));
    }
    if (id === 'medications') {
      return answer(take(MEDICATIONS, lots ? 12 : 2, function (m, i) {
        return { name: m.name, instructions: m.instructions + (i >= MEDICATIONS.length ? ' (FAKE ' + i + ')' : ''),
          longTerm: m.longTerm, current: m.current, expiringSoon: false, discontinued: false, external: false };
      }));
    }
    if (id === 'preventions') {
      return answer(take(PREVENTIONS, lots ? PREVENTIONS.length : 2, function (p, i) {
        return { name: p.name, description: '', state: p.state, date: weeksBack(i * 20) };
      }));
    }
    if (Object.prototype.hasOwnProperty.call(ROWS, id)) {
      var count = lots ? LOTS : Math.min(SOME, ROWS[id].length);
      return answer(rows(ROWS[id], Object.prototype.hasOwnProperty.call(MOST, id) ? Math.min(count, MOST[id]) : count));
    }
    if (/^w\d+$/.test(id)) {
      return answer(rows(WIDGET_ROWS, lots ? WIDGET_ROWS.length : 1));
    }
    return { status: 'EMPTY', items: [] };
  }

  var api = { SAMPLES: SAMPLES, sampleOf: sampleOf, blockAnswer: blockAnswer };

  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.ChartSpace = root.ChartSpace || {};
    root.ChartSpace.samples = api;
    var sample = sampleOf(root.document);
    // The shared block requests (chartspace-block-fetch.js), answered here: the same signatures,
    // the same always-resolving promises, and never a request to the server.
    root.ChartSpace.fetchBlock = function (contextPath, blockId) {
      return Promise.resolve(blockAnswer(sample, blockId));
    };
    root.ChartSpace.fetchBlocks = function (contextPath, blockIds) {
      var out = {};
      (Array.isArray(blockIds) ? blockIds : []).forEach(function (id) {
        out[id] = blockAnswer(sample, id);
      });
      return Promise.resolve(out);
    };
  }
})(typeof window !== 'undefined' ? window : this);
