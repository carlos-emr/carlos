/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * @since 2026-12-11
 */
'use strict';

const { createRecorder, markFailedStep } = require('./playwright-harness');
const { hasUncertainWrites } = require('./uncertain-server-writes');

class CheckFailure extends Error {}

function check(condition, message) {
  if (!condition) throw new CheckFailure(message);
}

function failureReason(error) {
  if (error instanceof AggregateError) return error.errors.map(failureReason).join(', ');
  if (error instanceof CheckFailure) return error.message;
  if (error?.name === 'TimeoutError') return 'Browser operation timed out';
  return 'Browser, fixture or strict-recorder assertion failed';
}

function appendEvidence(recorder, archived) {
  for (const [key, entries] of Object.entries(archived)) recorder[key].push(...entries);
}

async function runAndCloseNewPages(context, body) {
  const previousPages = new Set(context.pages());
  const errors = [];
  try {
    await body();
  } catch (error) {
    errors.push(error);
  }
  for (const page of context.pages()) {
    if (!previousPages.has(page) && !page.isClosed()) {
      try {
        await page.close();
      } catch (error) {
        errors.push(error);
      }
    }
  }
  if (errors.length === 1) throw errors[0];
  if (errors.length) throw new AggregateError(errors);
}

/** Run every named step and archive safe failure evidence for the enclosing workflow. */
function stepRunner(session, { name, stepCount, log = console.log }) {
  const failures = [];
  const ids = new Set();
  const archived = createRecorder();
  return {
    async run(label, body) {
      const id = label.split(' ')[0];
      check(id && !ids.has(id), 'A browser step has a missing or duplicate ID');
      ids.add(id);
      const marks = Object.fromEntries(Object.keys(archived).map(key => [key, session.recorder[key].length]));
      try {
        await session.step(label, () => runAndCloseNewPages(session.context, body));
      } catch (error) {
        if (typeof error?.exitCode === 'number' && /^Interrupted by SIG/.test(error.message)) throw error;
        for (const [key, entries] of Object.entries(archived)) {
          for (const entry of session.recorder[key].splice(marks[key])) {
            const evidence = { label: id };
            if (Number.isInteger(entry.status)) evidence.status = entry.status;
            if (['log', 'error', 'warning', 'confirm', 'alert', 'prompt'].includes(entry.type)) evidence.type = entry.type;
            entries.push(evidence);
          }
        }
        if (hasUncertainWrites(session.context)) {
          appendEvidence(session.recorder, archived);
          throw markFailedStep(new CheckFailure('POST outcome is unknown. Workflow stopped and fixtures retained.'), label);
        }
        failures.push({ id, label });
        log(`  FAIL ${name}: ${label} -- ${failureReason(error)}`);
      }
    },
    finish() {
      appendEvidence(session.recorder, archived);
      const countMessage = ids.size !== stepCount ? ` Executed ${ids.size} of ${stepCount} named steps.` : '';
      if (failures.length) {
        const failureMessage = `${failures.length} of ${stepCount} steps failed: ${failures.map(({ id }) => id).join(', ')}.`;
        throw markFailedStep(new Error(failureMessage + countMessage), failures[0].label);
      }
      check(!countMessage, countMessage.trim());
    },
  };
}

module.exports = { check, CheckFailure, stepRunner };
