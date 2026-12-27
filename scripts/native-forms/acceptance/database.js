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

/** Read access to the database of one compared program. NULL, empty text and line ends stay distinguishable. */
const {execFileSync} = require('node:child_process');

const NAME = /^[A-Za-z0-9_]+$/;
const XML = {amp: '&', lt: '<', gt: '>', quot: '"', apos: "'"};
const plain = text => text.replace(/&(#x?[0-9a-fA-F]+|[a-z]+);/g, (all, name) => name[0] === '#' ?
    String.fromCodePoint(name[1] === 'x' ? parseInt(name.slice(2), 16) : Number(name.slice(1))) : XML[name] ?? all);

/** Rows of the client's XML output as objects; a field is null only if the client marked it so. */
function parseRows(xml) {
    return [...xml.matchAll(/<row>([\s\S]*?)<\/row>/g)].map(([, row]) => Object.fromEntries(
        [...row.matchAll(/<field name="([^"]*)"(?: xsi:nil="true" \/>|\s*>([\s\S]*?)<\/field>)/g)]
            .map(([, name, value]) => [plain(name), value === undefined ? null : plain(value)])));
}

function identifier(name) {
    if (!NAME.test(name)) throw new Error(`Not a plain identifier: ${name}`);
    return '`' + name + '`';
}
const literal = value => value === null ? 'NULL' : typeof value === 'number' ? String(value) : `'${String(value).replace(/\\/g, '\\\\').replace(/'/g, "''")}'`;

class Database {
    /** @param client command of a client that is already signed in, as a list; without it the one inside the container is used, which starts slowly */
    constructor({container, name, client}) {
        Object.assign(this, {name, client: client || ['docker', 'exec', '-i', container, 'mariadb', '-uroot'], shapes: new Map()});
        identifier(name);
    }

    run(sql, ...options) {
        const [command, ...first] = this.client;
        return execFileSync(command, [...first, '--default-character-set=utf8mb4', ...options, this.name], {input: sql, encoding: 'utf8', maxBuffer: 1 << 28});
    }

    query(sql) { return parseRows(this.run(sql, '--xml')); }

    /** Column name -> type in table order. Empty if the relation does not exist. */
    columns(table) {
        if (!this.shapes.has(table)) {
            this.shapes.set(table, Object.fromEntries(this.query(`SELECT column_name c, column_type t FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name = ${literal(table)} ORDER BY ordinal_position`).map(r => [r.c, r.t])));
        }
        return this.shapes.get(table);
    }

    idColumn(table) { return Object.keys(this.columns(table)).find(c => c.toLowerCase() === 'id') || Object.keys(this.columns(table)).find(c => /^form_?id$/i.test(c)); }

    ids(table, patient) {
        const id = identifier(this.idColumn(table));
        return this.query(`SELECT ${id} id FROM ${identifier(table)} WHERE demographic_no = ${Number(patient)} ORDER BY ${id}`).map(r => Number(r.id));
    }

    row(table, id) { return this.query(`SELECT * FROM ${identifier(table)} WHERE ${identifier(this.idColumn(table))} = ${Number(id)}`)[0] || null; }

    /** Values that a form keeps one per row elsewhere: {field: value}, or {"page/field": value} if the same question stands on several pages. */
    child({table, owner, match = {}, field, value, page}, id) {
        if (!Object.keys(this.columns(table)).length) return {};
        const where = Object.entries({...match, [owner]: Number(id)}).map(([c, v]) => `${identifier(c)} = ${literal(v)}`).join(' AND ');
        return Object.fromEntries(this.query(`SELECT ${page ? `CONCAT(${identifier(page)}, '/', ${identifier(field)})` : identifier(field)} f, ${identifier(value)} v FROM ${identifier(table)} WHERE ${where} ORDER BY 1`).map(r => [r.f, r.v]));
    }
}

module.exports = {Database, parseRows, identifier, literal};
