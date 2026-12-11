'use strict';

const { createHash } = require('node:crypto');
const h = require('./playwright-harness');

const RECEIPT_TYPE = 'ON_INR_BILLED_DATE_V1';

// Java UUID.nameUUIDFromBytes uses an MD5 name UUID (version 3, RFC 4122 variant).
function receiptUuid(name) {
  const bytes = createHash('md5').update(RECEIPT_TYPE + '/' + name, 'utf8').digest();
  bytes[6] = (bytes[6] & 0x0f) | 0x30;
  bytes[8] = (bytes[8] & 0x3f) | 0x80;
  return bytes.toString('hex').replace(/^(.{8})(.{4})(.{4})(.{4})(.{12})$/, '$1-$2-$3-$4-$5');
}

/** Track only dates this newly created synthetic INR source can contribute to the generator. */
function trackInrBillingReceipts(s, id, name, provider, serviceDate) {
  const owner = 'billinginr_no=? AND demographic_no=? AND BINARY demographic_name=BINARY ? AND provider_no=?';
  const ownerArgs = [id, s.patient, name, provider];
  const source = s.sql.rows(`SELECT status,DATE_FORMAT(createdatetime,'%Y-%m-%d') FROM billinginr WHERE ${owner}`, ownerArgs);
  h.assert(source.length === 1 && /^\d{4}-\d{2}-\d{2}$/.test(serviceDate), 'INR receipt fixture or service day is missing');
  const prefix = `billinginr/${id}/`;
  const count = () => s.sql.value('SELECT COUNT(*) FROM ResourceStorage WHERE BINARY resourceType=BINARY ? AND resourceName LIKE ?',
    [RECEIPT_TYPE, `${prefix}%`]);
  h.assert(count() === '0', 'The new INR source already has a receipt');
  const days = new Set([serviceDate]);
  if (source[0][0] === 'A' && /^\d{4}-\d{2}-\d{2}$/.test(source[0][1])) days.add(source[0][1]);

  s.cleanup(() => {
    s.sql.transaction([...days].map(day => ({
      query: `DELETE FROM ResourceStorage WHERE uuid=? AND BINARY resourceType=BINARY ? AND BINARY resourceName=BINARY ?
              AND EXISTS (SELECT 1 FROM billinginr WHERE ${owner})`,
      parameters: [receiptUuid(prefix + day), RECEIPT_TYPE, prefix + day, ...ownerArgs],
    })));
    h.assert(count() === '0', 'An INR receipt remained outside the verified fixture dates or source');
  });
}

module.exports = { trackInrBillingReceipts };
