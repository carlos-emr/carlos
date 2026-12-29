/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';

// scripts/check-war-container-apis.py refuses a WAR that bundles an API Tomcat 11
// supplies itself (issue #5416: EL 5.0.1 shipped beside Tomcat 11's EL 6.0). These
// cases build small synthetic WARs, so they need neither Maven nor a real build.

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { spawnSync } = require('node:child_process');

const checker = path.join(__dirname, 'check-war-container-apis.py');
const rulesFile = path.join(__dirname, 'fixtures', 'tomcat-container-packages.json');

// Writes a WAR (or an exploded web application) from {jars: {name: [entries]}, classes: [entries]}.
// Entries are zip member names; a jar named with the value null is written as junk bytes.
const BUILD_WAR = String.raw`
import io, json, os, sys, zipfile
spec = json.loads(sys.argv[1])
from pathlib import Path
root = Path(sys.argv[2])
provider = root.parents[1] / "local_repo/io/github/carlos_emr/carlos-jstl/1.0.0/carlos-jstl-1.0.0.jar"
files = {entry: b"x" for entry in spec.get("classes", [])}
for source in (root / "src/main/java/jakarta/transaction").glob("*.java"):
    files["jakarta/transaction/" + source.stem + ".class"] = bytes.fromhex("cafebabe")
for name in ("SHA256SUMS", "LICENSE", "NOTICE", "component.json"):
    files["META-INF/tomcat-transaction/" + name] = (root / name).read_bytes()
for name in spec.get("missing", []):
    del files[name]
def jar_bytes(entries):
    if entries == "subset":
        return provider.read_bytes()
    if entries is None:
        return b"not a zip archive"
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w") as jar:
        for index, entry in enumerate(entries):
            if isinstance(entry, dict) and "uri" in entry:
                jar.writestr(f"META-INF/other{index}.tld", "<taglib><uri>" + entry["uri"] + "</uri></taglib>")
            elif isinstance(entry, dict):
                jar.writestr("nested.jar", jar_bytes(entry["nested"]))
            else:
                jar.writestr(entry, b"x")
    return buf.getvalue()
if spec.get("exploded"):
    root = spec["path"]
    os.makedirs(root, exist_ok=True)
    for entry, data in files.items():
        target = os.path.join(root, "WEB-INF", "classes", *entry.split("/"))
        os.makedirs(os.path.dirname(target), exist_ok=True)
        open(target, "wb").write(data)
    for name, entries in spec.get("outside", {}).items():
        open(os.path.join(root, name), "wb").write(jar_bytes(entries))
    lib = os.path.join(root, "WEB-INF", "lib")
    os.makedirs(lib, exist_ok=True)
    for name, entries in spec.get("jars", {}).items():
        open(os.path.join(lib, name), "wb").write(jar_bytes(entries))
else:
    with zipfile.ZipFile(spec["path"], "w") as war:
        war.writestr("WEB-INF/web.xml", b"<web-app/>")
        for name, entries in spec.get("outside", {}).items():
            war.writestr(name, jar_bytes(entries))
        for entry, data in files.items():
            war.writestr("WEB-INF/classes/" + entry, data)
        if "duplicate" in spec:
            war.writestr("WEB-INF/classes/" + spec["duplicate"], files[spec["duplicate"]])
        for name, entries in spec.get("jars", {}).items():
            war.writestr("WEB-INF/lib/" + name, jar_bytes(entries))
`;

const JSTL = { 'carlos-jstl-1.0.0.jar': 'subset' };

function withTempDir(body) {
  const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-war-apis-'));
  try {
    return body(directory);
  } finally {
    fs.rmSync(directory, { recursive: true, force: true });
  }
}

function build(spec) {
  const result = spawnSync('python3', ['-I', '-c', BUILD_WAR, JSON.stringify(spec),
    path.join(__dirname, '../third-party/tomcat-transaction')], { encoding: 'utf8' });
  assert.equal(result.status, 0, result.stderr);
  return spec.path;
}

function check(...args) {
  return spawnSync('python3', ['-I', checker, ...args], { encoding: 'utf8' });
}

test('a WAR that ships JSTL and only application classes passes', () => withTempDir(directory => {
  const war = build({ path: path.join(directory, 'carlos.war'), classes: ['io/github/carlos_emr/carlos/A.class'],
    jars: { ...JSTL, 'app-1.0.jar': ['org/example/App.class', 'module-info.class'],
      // Tomcat's own filter leaves these to the application.
      'tomcat-jdbc-11.0.27.jar': ['org/apache/tomcat/jdbc/pool/DataSource.class'],
      // An EL implementation outside the container's packages, without a factory service file.
      'el-helpers-1.0.jar': ['org/glassfish/expressly/util/Helper.class', 'jakarta/el/LocalStrings.properties'] } });
  const result = check(war);
  assert.equal(result.status, 0, result.stderr);
  assert.match(result.stdout, /^PASS .*carlos\.war: 4 jars, no container-supplied API bundled, JSTL present$/m);
}));

test('Saxon, XML Resolver and JAXP transformer providers are refused anywhere in the WAR', () => withTempDir(directory => {
  for (const exploded of [false, true]) {
    const artifact = build({ path: path.join(directory, exploded ? 'webapp' : 'carlos.war'), exploded,
      jars: { ...JSTL, 'bundle.jar': ['META-INF/versions/21/net/sf/saxon/Version.class'],
        'resolver.jar': ['org/xmlresolver/Resolver.class'],
        'other.jar': ['META-INF/services/javax.xml.transform.TransformerFactory'] },
      outside: { 'tools.jar': ['net/sf/saxon/Version.class', 'org/xmlresolver/Catalog.class',
        'META-INF/services/javax.xml.transform.TransformerFactory'] } });
    const result = check(artifact);
    assert.equal(result.status, 1);
    assert.match(result.stderr, /bundle\.jar: bundles net\/sf\/saxon\//);
    assert.match(result.stderr, /resolver\.jar: bundles org\/xmlresolver\//);
    assert.match(result.stderr, /other\.jar: .*TransformerFactory overrides the JDK transformer/);
    assert.match(result.stderr, /tools\.jar: bundles net\/sf\/saxon\//);
    assert.match(result.stderr, /tools\.jar: bundles org\/xmlresolver\//);
    assert.match(result.stderr, /tools\.jar: .*TransformerFactory overrides the JDK transformer/);
  }
}));

test('the EL 5 API jar that issue #5416 found is refused by name and package', () => withTempDir(directory => {
  const war = build({ path: path.join(directory, 'carlos.war'),
    jars: { ...JSTL, 'jakarta.el-api-5.0.1.jar': ['jakarta/el/ELContext.class', 'jakarta/el/ExpressionFactory.class'] } });
  const result = check(war);
  assert.equal(result.status, 1);
  assert.match(result.stderr, /FAIL .*!WEB-INF\/lib\/jakarta\.el-api-5\.0\.1\.jar: bundles container package jakarta\.el$/m);
  assert.match(result.stderr, /scope>provided<\/scope>/);
  assert.equal(result.stdout, '');
}));

test('container classes are refused under any jar name, multi-release path or WEB-INF/classes', () => withTempDir(directory => {
  const war = build({ path: path.join(directory, 'carlos.war'),
    classes: ['jakarta/servlet/http/Shadow.class'],
    jars: { ...JSTL,
      'uber-1.0.jar': ['org/example/App.class', 'META-INF/versions/17/jakarta/el/BeanELResolver.class'],
      'annotations-2.1.jar': ['jakarta/annotation/PostConstruct.class'],
      'embed-11.0.jar': ['org/apache/jasper/JspC.class', 'org/apache/tomcat/util/Thing.class'] } });
  const result = check(war);
  assert.equal(result.status, 1);
  for (const expected of [
    /WEB-INF\/classes\/: bundles container package jakarta\.servlet\.http$/m,
    /uber-1\.0\.jar: bundles container package jakarta\.el$/m,
    /annotations-2\.1\.jar: bundles container package jakarta\.annotation$/m,
    /embed-11\.0\.jar: bundles container package org\.apache\.jasper$/m,
    /embed-11\.0\.jar: bundles container package org\.apache\.tomcat\.util$/m,
  ]) {
    assert.match(result.stderr, expected);
  }
}));

test('a competing EL or WebSocket implementation is refused by its service file', () => withTempDir(directory => {
  const war = build({ path: path.join(directory, 'carlos.war'),
    jars: { ...JSTL, 'expressly-6.0.0.jar': ['org/glassfish/expressly/ExpressionFactoryImpl.class',
      'META-INF/services/jakarta.el.ExpressionFactory'],
    'tyrus-container-2.2.0.jar': ['org/glassfish/tyrus/container/Provider.class',
      'META-INF/services/jakarta.websocket.ContainerProvider'],
    // An application's own ServletContainerInitializer is not a container API implementation.
    'spring-web-7.0.10.jar': ['org/springframework/web/SpringServletContainerInitializer.class',
      'META-INF/services/jakarta.servlet.ServletContainerInitializer'] } });
  const result = check(war);
  assert.equal(result.status, 1);
  assert.match(result.stderr,
    /expressly-6\.0\.0\.jar: META-INF\/services\/jakarta\.el\.ExpressionFactory installs a competing container implementation$/m);
  assert.match(result.stderr,
    /tyrus-container-2\.2\.0\.jar: META-INF\/services\/jakarta\.websocket\.ContainerProvider installs a competing container implementation$/m);
  assert.doesNotMatch(result.stderr, /spring-web/);
}));

test('a WAR without JSTL is refused, because Tomcat provides none', () => withTempDir(directory => {
  const war = build({ path: path.join(directory, 'carlos.war'),
    jars: { 'jakarta.servlet.jsp.jstl-api-3.0.2.jar': ['jakarta/servlet/jsp/jstl/core/Config.class'] } });
  const result = check(war);
  assert.equal(result.status, 1);
  assert.match(result.stderr,
    /org\/apache\/taglibs\/standard\/tag\/rt\/core\/ForEachTag\.class is missing; Tomcat provides no JSTL/);
  assert.doesNotMatch(result.stderr, /jakarta\/servlet\/jsp\/jstl\/core\/Config\.class is missing/);
}));

test('an exploded web application is checked like the WAR it came from', () => withTempDir(directory => {
  const clean = build({ exploded: true, path: path.join(directory, 'clean'), classes: ['io/github/A.class'], jars: JSTL });
  const result = check(clean);
  assert.equal(result.status, 0, result.stderr);
  assert.match(result.stdout, /^PASS .*clean: 1 jars/m);

  const bundled = build({ exploded: true, path: path.join(directory, 'bundled'),
    classes: ['jakarta/el/Shadow.class'], jars: { ...JSTL, 'jakarta.el-api-5.0.1.jar': ['jakarta/el/ELContext.class'] } });
  const refused = check(clean, bundled);
  assert.equal(refused.status, 1, 'one failing artifact fails the run');
  assert.match(refused.stdout, /^PASS .*clean/m);
  assert.match(refused.stderr, /bundled[/\\]WEB-INF[/\\]lib[/\\]jakarta\.el-api-5\.0\.1\.jar: bundles container package jakarta\.el$/m);
  assert.match(refused.stderr, /bundled[/\\]WEB-INF[/\\]classes.*: bundles container package jakarta\.el$/m);
}));

test('an unreadable artifact or rules file is an error, never a pass', () => withTempDir(directory => {
  const cases = [];
  cases.push([check(path.join(directory, 'absent.war')), /does not exist/]);
  const notZip = path.join(directory, 'not-a.war');
  fs.writeFileSync(notZip, 'plain text');
  cases.push([check(notZip), /cannot open/]);
  const corruptJar = build({ path: path.join(directory, 'corrupt.war'), jars: { ...JSTL, 'broken.jar': null } });
  cases.push([check(corruptJar), /broken\.jar is not a readable jar/]);
  // A jar member whose compressed bytes are damaged inside an otherwise valid WAR.
  const damaged = path.join(directory, 'damaged.war');
  const damage = spawnSync('python3', ['-I', '-c', String.raw`
import io, sys, zipfile
inner = io.BytesIO()
with zipfile.ZipFile(inner, "w") as jar:
    jar.writestr("jakarta/servlet/jsp/jstl/core/Config.class", b"x" * 4096)
with zipfile.ZipFile(sys.argv[1], "w", zipfile.ZIP_DEFLATED) as war:
    war.writestr("WEB-INF/lib/app.jar", inner.getvalue() + b"y" * 4096)
data = bytearray(open(sys.argv[1], "rb").read())
start = data.index(b"WEB-INF/lib/app.jar") + len("WEB-INF/lib/app.jar")
for offset in range(start + 8, start + 64):
    data[offset] ^= 0xFF
open(sys.argv[1], "wb").write(bytes(data))
`, damaged], { encoding: 'utf8' });
  assert.equal(damage.status, 0, damage.stderr);
  cases.push([check(damaged), /cannot read WEB-INF\/lib\/app\.jar from .*damaged\.war/]);
  const noLib = build({ path: path.join(directory, 'empty.war') });
  cases.push([check(noLib), /has no WEB-INF\/lib\/\*\.jar/]);
  fs.mkdirSync(path.join(directory, 'not-webapp'));
  cases.push([check(path.join(directory, 'not-webapp')), /not an exploded web application/]);
  const war = build({ path: path.join(directory, 'carlos.war'), jars: JSTL });
  for (const [name, rules] of [
    ['malformed', '{'],
    ['missing-key', JSON.stringify({ containerPackages: ['jakarta/el/'], applicationPackages: [], containerServices: [] })],
    ['empty', JSON.stringify({ containerPackages: [], applicationPackages: [], containerServices: [], requiredClasses: ['A.class'] })],
    ['dotted', JSON.stringify({ containerPackages: ['jakarta.el'], applicationPackages: [], containerServices: [],
      requiredClasses: ['A.class'] })],
  ]) {
    const file = path.join(directory, `${name}.json`);
    fs.writeFileSync(file, rules);
    cases.push([check('--rules', file, war), /ERROR (cannot read )?rules .*\.json/]);
  }
  for (const [result, message] of cases) {
    assert.equal(result.status, 2, `${message}: ${result.stdout}${result.stderr}`);
    assert.match(result.stderr, message);
    assert.doesNotMatch(result.stdout, /PASS/);
  }
}));

test('the shared rules mirror Tomcat 11\'s class-loader filter and keep JSTL with the application', () => {
  const rules = JSON.parse(fs.readFileSync(rulesFile, 'utf8'));
  // WebappClassLoaderBase.filter in Tomcat 11.0.x: always loaded from the container. The exact set,
  // so a prefix that is too broad (org/apache/) or too narrow fails here, not in a real build.
  assert.deepEqual([...rules.containerPackages].sort(), ['jakarta/annotation/', 'jakarta/el/',
    'jakarta/security/auth/message/', 'jakarta/servlet/', 'jakarta/websocket/', 'javax/websocket/',
    'org/apache/catalina/', 'org/apache/coyote/', 'org/apache/el/', 'org/apache/jasper/', 'org/apache/juli/',
    'org/apache/naming/', 'org/apache/tomcat/']);
  assert.deepEqual([...rules.applicationPackages].sort(), ['jakarta/servlet/jsp/jstl/', 'org/apache/tomcat/jdbc/']);
  assert.deepEqual([...rules.containerServices].sort(), ['META-INF/services/jakarta.el.ExpressionFactory',
    'META-INF/services/jakarta.websocket.ContainerProvider',
    'META-INF/services/jakarta.websocket.server.ServerEndpointConfig$Configurator']);
  assert.ok(rules.requiredClasses.includes('jakarta/servlet/jsp/jstl/core/Config.class'));
});

test('rejects repackaged AspectJ classes including multi-release entries', () => withTempDir(directory => {
  const war = build({ path: path.join(directory, 'carlos.war'),
    jars: { ...JSTL, 'other.jar': ['META-INF/versions/17/org/aspectj/lang/Signature.class'] } });
  const result = check(war);
  assert.equal(result.status, 1);
  assert.match(result.stderr, /other.jar.*org\.aspectj/);
}));

test('ECJ and adapters are refused by name or content, even outside the class path', () => withTempDir(directory => {
  for (const exploded of [false, true]) {
    const war = build({ exploded, path: path.join(directory, exploded ? 'app' : 'app.war'),
      jars: { ...JSTL, 'ecj-3.21.0.jar': [], 'drools-ecj.jar': [], 'jasperreports-jdt-7.1.0.jar': [],
        'shaded.jar': ['META-INF/versions/25/org/eclipse/jdt/Example.class'] },
      outside: { 'ecj.jar': [], 'tools.jar': ['org/eclipse/jdt/compiler/config.properties'] } });
    const result = check(war);
    assert.equal(result.status, 1, result.stderr);
    for (const name of ['ecj-3.21.0.jar', 'drools-ecj.jar', 'jasperreports-jdt-7.1.0.jar', 'shaded.jar', 'ecj.jar', 'tools.jar']) {
      assert.ok(result.stderr.includes(name + ': forbidden Eclipse'), result.stderr);
    }
  }
}));

test('transactions must come from exactly one complete application source subset', () => withTempDir(directory => {
  const sync = 'jakarta/transaction/Synchronization.class';
  for (const exploded of [false, true]) {
    const spec = { exploded, path: path.join(directory, exploded ? 'web' : 'web.war'), jars: JSTL };
    assert.equal(check(build(spec)).status, 0);
    if (!exploded) {
      const duplicate = check(build({ ...spec, duplicate: sync }));
      assert.equal(duplicate.status, 1);
      assert.match(duplicate.stderr, /Synchronization.class: 2/);
    }
    const bad = check(build({ ...spec, path: spec.path + '-bad',
      missing: [sync, 'META-INF/tomcat-transaction/NOTICE'], classes: ['jakarta/transaction/Transactional.class'],
      jars: { ...JSTL, 'sardine-api-23.3.0.jar': [], 'jakarta.transaction-api-2.0.1.jar': [],
        'shaded.jar': ['META-INF/versions/25/' + sync] }, outside: { 'tool.jar': [{ nested: [sync] }] } }));
    assert.equal(bad.status, 1, bad.stderr);
    for (const message of ['Synchronization.class: 0', 'Transactional.class: 1', 'tomcat-transaction/NOTICE',
      'shaded.jar:', 'tool.jar!nested.jar:', 'sardine-api-23.3.0.jar:', 'jakarta.transaction-api-2.0.1.jar:']) {
      assert.ok(bad.stderr.includes(message), bad.stderr);
    }
  }
}));

test('unrelocated Xalan serializer classes are refused even in renamed jars', () => withTempDir(directory => {
  for (const exploded of [false, true]) {
    const artifact = build({ path: path.join(directory, exploded ? 'webapp' : 'carlos.war'), exploded,
      classes: ['org/apache/xml/serializer/Serializer.class'],
      jars: { ...JSTL, 'renamed.jar': ['org/apache/xml/serializer/dom3/LSSerializerImpl.class'] },
      outside: { 'tools.jar': ['META-INF/versions/25/org/apache/xml/serializer/ToXMLStream.class'] } });
    const result = check(artifact);
    assert.equal(result.status, 1, result.stderr);
    assert.match(result.stderr, /WEB-INF[/\\]classes[/\\]: bundles org\/apache\/xml\/serializer\//);
    assert.match(result.stderr, /renamed\.jar: bundles org\/apache\/xml\/serializer\//);
    assert.match(result.stderr, /tools\.jar: bundles org\/apache\/xml\/serializer\//);
  }
}));

test('the subset must provide all six URIs without competing providers or shaded XML classes', () => withTempDir(directory => {
  for (const exploded of [false, true]) {
    const spec = { exploded, path: path.join(directory, exploded ? 'web' : 'web.war') };
    const result = check(build({ ...spec, jars: { ...JSTL,
      'extra.jar': [{ uri: 'jakarta.tags.functions' }, { uri: 'http://java.sun.com/jsp/jstl/core' },
        'jakarta/servlet/jsp/jstl/core/Config.class'],
      'renamed.jar': ['META-INF/versions/25/org/eclipse/tags/shaded/org/apache/xalan/Version.class'],
      'tags.jar': ['org/eclipse/tags/shaded/org/apache/xml/serializer/dom3/LSSerializerImpl.class'],
      'jakarta.servlet.jsp.jstl-3.0.1.jar': [],
    }, outside: { 'tool.jar': [{ nested: ['other/org/apache/bcel/classfile/ConstantPool.class'] }] } }));
    assert.equal(result.status, 1, result.stderr);
    for (const message of ['jakarta.tags.functions', 'http://java.sun.com/jsp/jstl/core', 'competing JSTL class',
      'xalan/Version.class', 'LSSerializerImpl.class', 'prohibited JSTL jar', 'ConstantPool.class']) {
      assert.ok(result.stderr.includes(message), result.stderr);
    }
  }
}));

test('a partial provider under the expected name is refused', () => withTempDir(directory => {
  const result = check(build({ path: path.join(directory, 'partial.war'), jars: {
    'carlos-jstl-1.0.0.jar': [{ uri: 'jakarta.tags.core' }],
  } }));
  assert.equal(result.status, 1, result.stderr);
  assert.match(result.stderr, /differs from the pinned JSTL subset/);
  assert.match(result.stderr, /expected one provider for jakarta.tags.fmt/);
}));
