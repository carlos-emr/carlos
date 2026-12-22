/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const h = require('./playwright-harness');

const RECEIPT_TYPE = 'ON_INR_BILLED_DATE_V1';
// Source callbacks also run when a preceding receipt cleanup refused.
const INR_SOURCE_WITHOUT_RECEIPTS = `NOT EXISTS (SELECT 1 FROM ResourceStorage WHERE resourceType='${RECEIPT_TYPE}'
  AND resourceName LIKE CONCAT('billinginr/',billinginr.billinginr_no,'/%'))`;
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
const DAY = /^\d{4}-\d{2}-\d{2}$/;

/** Both the receipt and its source must survive a browser teardown failure. */
function registerInrCleanup(s, cleanup) {
  s.cleanup(() => {
    h.assert(s.context.browser().isConnected() === false, 'INR fixture retained: browser close is unconfirmed');
    return cleanup();
  });
}

/** Track the new receipts of an initially receipt-free synthetic INR source on the specified days. */
function trackInrBillingReceipts(s, id, name, provider, serviceDate, correctedServiceDate) {
  h.assert(/^[1-9]\d*$/.test(id) && /^[1-9]\d*$/.test(s.patient) && /^FAKE-PW[a-f0-9]{16}$/.test(s.marker)
    && (name === s.marker + ',Workflow' || name.startsWith(s.marker + '-')) && DAY.test(serviceDate),
  'Expected an owned INR source and service date');
  h.assert(correctedServiceDate === undefined || (DAY.test(correctedServiceDate) && correctedServiceDate !== serviceDate),
    'Expected one distinct corrected service date');
  const owner = 'billinginr_no=? AND demographic_no=? AND BINARY demographic_name=BINARY ? AND BINARY provider_no=BINARY ?'
    + ' AND EXISTS (SELECT 1 FROM demographic WHERE demographic_no=? AND BINARY last_name=BINARY ?)';
  const ownerArgs = [id, s.patient, name, provider, s.patient, s.marker];
  const source = s.sql.rows(`SELECT status,DATE_FORMAT(createdatetime,'%Y-%m-%d') FROM billinginr WHERE ${owner}`, ownerArgs);
  h.assert(source.length === 1, 'The owned INR source is missing');
  const prefix = `billinginr/${id}/`;
  const scope = 'resourceType=? AND resourceName LIKE ?';
  const scopeArgs = [RECEIPT_TYPE, prefix + '%'];
  const count = () => s.sql.value(`SELECT COUNT(*) FROM ResourceStorage WHERE ${scope}`, scopeArgs);
  h.assert(count() === '0', 'The new INR source already has a receipt');
  const names = new Set([prefix + serviceDate]);
  if (correctedServiceDate !== undefined) names.add(prefix + correctedServiceDate);
  if (source[0][0] === 'A' && DAY.test(source[0][1])) names.add(prefix + source[0][1]);

  registerInrCleanup(s, () => {
    h.assert(s.sql.value(`SELECT COUNT(*) FROM billinginr WHERE ${owner}`, ownerArgs) === '1', 'INR receipt ownership changed');
    // The generator creates metadata-only records. Leave any other stored content intact.
    const receipt = 'fileContents IS NULL AND uploadDate IS NULL AND reference_date IS NULL AND active=0';
    const rows = s.sql.rows(`SELECT id,uuid,resourceType,resourceName,(${receipt}) FROM ResourceStorage WHERE ${scope}`, scopeArgs);
    const seenNames = new Set(), seenUuids = new Set();
    for (const [key, uuid, type, resourceName, metadataOnly] of rows) {
      h.assert(/^[1-9]\d*$/.test(key) && UUID.test(uuid) && type === RECEIPT_TYPE && names.has(resourceName)
        && metadataOnly === '1' && !seenNames.has(resourceName) && !seenUuids.has(uuid),
      'Unexpected or duplicate INR receipt; all receipts retained');
      seenNames.add(resourceName);
      seenUuids.add(uuid);
    }
    if (!rows.length) return;
    const identity = rows.map(() => '(id=? AND BINARY uuid=BINARY ? AND BINARY resourceName=BINARY ?)').join(' OR ');
    const keys = rows.flatMap(([key, uuid, , resourceName]) => [key, uuid, resourceName]);
    const exact = `BINARY resourceType=BINARY ? AND ${receipt} AND (${identity})`;
    // Serialize with both INR writers, then compare the entire namespace to the observed rows.
    // A changed key or an extra receipt makes the DELETE a no-op for every observed date.
    s.sql.transaction([
      { query: `SELECT billinginr_no FROM billinginr WHERE ${owner} FOR UPDATE`, parameters: ownerArgs },
      { query: `SELECT COUNT(*)=? AND COUNT(CASE WHEN ${exact} THEN 1 END)=? INTO @carlos_owned_inr_receipts
          FROM ResourceStorage WHERE ${scope} FOR UPDATE`,
        parameters: [rows.length, RECEIPT_TYPE, ...keys, rows.length, ...scopeArgs] },
      { query: `DELETE FROM ResourceStorage WHERE @carlos_owned_inr_receipts=1 AND ${exact}
          AND EXISTS (SELECT 1 FROM billinginr WHERE ${owner})`, parameters: [RECEIPT_TYPE, ...keys, ...ownerArgs] },
    ]);
    h.assert(count() === '0', 'INR receipt ownership or identity changed; receipts remain');
  });
}

module.exports = { trackInrBillingReceipts, registerInrCleanup, INR_SOURCE_WITHOUT_RECEIPTS, RECEIPT_TYPE };
