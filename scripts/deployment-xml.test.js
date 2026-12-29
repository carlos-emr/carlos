#!/usr/bin/env node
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
/*
 * Every XML file and tag library the WAR ships must be well-formed. One duplicated attribute in one Spring file
 * stops Tomcat, and neither the compiler nor the build reads these files. The JUnit test that loads the Spring
 * files runs an hour later. Expat with namespaces rejects what the server's own parser rejects; it opens no DTD.
 */
const assert = require('node:assert/strict');
const {execFileSync} = require('node:child_process');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const test = require('node:test');

const root = path.resolve(__dirname, '..');
// Left empty when Struts 1 was removed. Nothing reads it.
const unread = new Set(['src/main/webapp/WEB-INF/struts-config.xml']);

const PARSER = `
import sys, xml.parsers.expat as expat
for name in sys.stdin.read().split('\\0'):
    try:
        with open(name, 'rb') as source:
            expat.ParserCreate(namespace_separator=' ').ParseFile(source)
    except expat.ExpatError as error:
        print(name + ': ' + str(error))
`;

function malformed(directory, files) {
  const output = execFileSync('python3', ['-I', '-c', PARSER],
    {cwd: directory, input: files.join('\0'), encoding: 'utf8'});
  return output.split('\n').filter(Boolean);
}

function shippedXml() {
  return ['src/main/resources', 'src/main/webapp'].flatMap(base =>
    fs.readdirSync(path.join(root, base), {recursive: true})
      .filter(name => /\.(xml|tld)$/.test(name))
      .map(name => path.posix.join(base, name.split(path.sep).join('/'))))
    .filter(name => !unread.has(name));
}

test('shouldParseEveryXmlAndTagLibraryFile_inTheWar', () => {
  const files = shippedXml();
  for (const required of ['src/main/resources/applicationContext.xml', 'src/main/resources/applicationContextOneId.xml',
    'src/main/webapp/WEB-INF/web.xml', 'src/main/webapp/WEB-INF/classes/struts.xml',
    'src/main/webapp/WEB-INF/carlos-tag.tld']) {
    assert.ok(files.includes(required), required + ' was not checked');
  }
  assert.deepEqual(malformed(root, files), []);
});

test('shouldNameTheFileAndLine_forEachKindOfDamage', () => {
  const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'deployment-xml-'));
  try {
    const cases = {
      'duplicate.xml': '<beans>\n<bean id="a" primary="true" primary="true"/>\n</beans>',
      'unclosed.xml': '<beans>\n<bean id="a">\n</beans>',
      'prefix.xml': '<beans>\n<context:component-scan/>\n</beans>',
      'empty.xml': '',
      'sound.xml': '<beans xmlns:context="urn:context">\n<context:component-scan/>\n</beans>',
    };
    for (const [name, text] of Object.entries(cases)) fs.writeFileSync(path.join(directory, name), text);
    const found = malformed(directory, Object.keys(cases));
    assert.deepEqual(found.map(line => line.split(':')[0]), ['duplicate.xml', 'unclosed.xml', 'prefix.xml', 'empty.xml']);
    assert.match(found[0], /duplicate attribute: line 2/);
  } finally {
    fs.rmSync(directory, {recursive: true, force: true});
  }
});
