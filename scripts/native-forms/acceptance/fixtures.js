/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';

/**
 * Gives the FAKE patients, the clinician and the clinic the same details in every compared program, so that a different
 * value on a page is a difference of the program. It changes rows of a disposable database that is restored afterwards.
 */
const {identifier, literal} = require('./database');

const PLACE = {
    ON: {city: 'TORONTO', email: 'on', people: {female: ['FAKE-ADA', '102 FAKE STREET', 'M5V 1A2'], male: ['FAKE-OMAR', '103 FAKE STREET', 'M5V 1A3'], infant: ['FAKE-MILO', '101 FAKE STREET', 'M5V 1A1']}},
    BC: {city: 'VANCOUVER', email: 'bc', people: {female: ['FAKE-IRIS', '202 FAKE AVENUE', 'V6B 1A2'], male: ['FAKE-HUGO', '203 FAKE AVENUE', 'V6B 1A3'], infant: ['FAKE-LEO', '201 FAKE AVENUE', 'V6B 1A1']}},
};
const PEOPLE = {
    female: {title: 'MS', last_name: 'FAKE-ADULT', sex: 'F', year_of_birth: '1992', month_of_birth: '03', date_of_birth: '14'},
    male: {title: 'MR', last_name: 'FAKE-ADULT', sex: 'M', year_of_birth: '1958', month_of_birth: '11', date_of_birth: '02'},
    infant: {title: '', last_name: 'FAKE-INFANT', sex: 'M', year_of_birth: '2026', month_of_birth: '06', date_of_birth: '15'},
};

/** SQL statements for one database. A patient that the seed lacks is copied from the adult woman first. */
function alignment(db, region, patients, provider) {
    const place = PLACE[region], statements = [];
    const update = (table, values, key, id) => {
        const known = db.columns(table), set = Object.entries(values).filter(([c]) => c in known).map(([c, v]) => `${identifier(c)} = ${literal(v)}`);
        statements.push(`UPDATE ${identifier(table)} SET ${set.join(', ')} WHERE ${identifier(key)} = ${literal(id)}`);
    };
    for (const [person, id] of Object.entries(patients)) {
        if (!db.query(`SELECT demographic_no n FROM demographic WHERE demographic_no = ${Number(id)}`).length) {
            const columns = Object.keys(db.columns('demographic'));
            statements.push(`INSERT INTO demographic (${columns.map(identifier)}) SELECT ${columns.map(c => c === 'demographic_no' ? Number(id) : identifier(c))} FROM demographic WHERE demographic_no = ${Number(patients.female)}`);
            if (person === 'male') update('demographic', {hin: region === 'ON' ? '1000003036' : '9000003013', ver: region === 'ON' ? 'EF' : ''}, 'demographic_no', id);
        }
        const [first_name, address, postal] = place.people[person];
        update('demographic', {...PEOPLE[person], first_name, address, postal, city: place.city, province: region, hc_type: region, email: `fake.${person}.${place.email}@example.invalid`, chart_no: `FAKE-${region}-${person}`,
            family_doctor: '<rdohip></rdohip><rd></rd>', date_joined: '2026-06-20', patient_status: 'AC', roster_status: '', phone2: ''}, 'demographic_no', id);
    }
    // The medication history cannot be saved for a patient without a word about allergies.
    if (patients.male && !db.query(`SELECT allergyid n FROM allergies WHERE demographic_no = ${Number(patients.male)}`).length) {
        const known = db.columns('allergies'), row = Object.entries({demographic_no: patients.male, entry_date: '2026-06-20', DESCRIPTION: 'FAKE NKDA', TYPECODE: 0, archived: 0, position: 0, lastUpdateDate: '2026-06-20 00:00:00', providerNo: provider}).filter(([c]) => c in known);
        statements.push(`INSERT INTO allergies (${row.map(([c]) => identifier(c)).join(', ')}) VALUES (${row.map(([, v]) => literal(v)).join(', ')})`);
    }
    update('provider', {last_name: 'FAKE-DOCTOR', first_name: 'FAKE-ALEX', ohip_no: '123456', work_phone: '', address: ''}, 'provider_no', provider);
    const clinic = db.query('SELECT clinic_no n FROM clinic ORDER BY clinic_no LIMIT 1')[0];
    if (clinic) update('clinic', {clinic_name: 'FAKE Clinic', clinic_address: '1 FAKE ROAD', clinic_city: place.city, clinic_postal: 'M5V 1A9'}, 'clinic_no', clinic.n);
    return statements;
}

module.exports = {alignment};
