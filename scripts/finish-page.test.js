/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const {execFileSync, spawnSync} = require('node:child_process');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const {test} = require('node:test');
const {contextPath, formValues, links, moveScript, remaining, rightsBlock, withLook} = require('./finish-page');

const TAGLIB = '<%@ taglib uri="carlos" prefix="carlos" %>\n';
const there = () => true;
/** The result without the declaration that the tool has added. */
const linked = (text) => links(TAGLIB + text, there).slice(TAGLIB.length);
const valued = (text) => formValues(TAGLIB + text, 'props').slice(TAGLIB.length);

test('the path of the application is written with EL', () => {
  assert.equal(contextPath('<a href="<%= request.getContextPath() %>/x"><%=request.getContextPath()%></a>'),
    '<a href="${pageContext.request.contextPath}/x">${pageContext.request.contextPath}</a>');
  assert.equal(contextPath('<%= request.getContextPath() + "/x/y.jsp" %>'), '${pageContext.request.contextPath}/x/y.jsp');
  assert.equal(contextPath(TAGLIB + '<base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">'),
    TAGLIB + '<base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">');
  assert.equal(contextPath(TAGLIB + "f('<%= SafeEncode.forJavaScript(request.getContextPath()) %>')"),
    TAGLIB + "f('${carlos:forJavaScript(pageContext.request.contextPath)}')");
});

test('comments, other expressions and escaped places stay', () => {
  for (const same of ['<%-- <%= request.getContextPath() --%>', '<%= request.getContextPath() + "/x?a=" + a %>',
    '<%= SafeEncode.forJavaScript(request.getContextPath() + "/x") %>',
    '\\<%= request.getContextPath() %>', '$<%= request.getContextPath() %>', '<% f(request.getContextPath()); %>']) {
    assert.equal(contextPath(same), same);
  }
});

test('links to scripts and style sheets of the application become tags', () => {
  const script = '<carlos:script src="/js/x.js"/>';
  for (const link of [
    '<script type="text/javascript" src="<%= request.getContextPath() %>/js/x.js"></script>',
    '<script src="${pageContext.request.contextPath}/js/x.js" integrity="sha384-abc" crossorigin="anonymous"></script>',
    '<script src="${ pageContext.servletContext.contextPath }/js/x.js"> </script>',
    "<script src='${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/x.js'></script>",
    '<script src="${pageContext.request.contextPath}/js/x.js?v=${carlos:forUriComponent(schedulePage.assetVersion)}" integrity="sha384-abc"></script>',
    '<script src="${pageContext.request.contextPath}/js/x.js?v=${carlos:assetVersion()}"></script>',
    "<script language=\"javascript\" src=\"<c:url value='/js/x.js'/>\"></script>"]) {
    assert.equal(linked(link), script, link);
  }
  assert.equal(linked('<script defer src="${pageContext.request.contextPath}/js/x.js" id="a"></script>'),
    '<carlos:script src="/js/x.js" defer="defer" id="a"/>');
  assert.equal(linked('<link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/css/x.css" title="cold"/>'),
    '<carlos:stylesheet href="/css/x.css" title="cold"/>');
  assert.equal(linked('<link href="${pageContext.request.contextPath}/css/x.css" rel="stylesheet" media="print">'),
    '<carlos:stylesheet href="/css/x.css" media="print"/>');
});

test('the texts of the calendar are linked for the language of the user', () => {
  assert.equal(linked('<script type="text/javascript"\n   src="<%= request.getContextPath() %>/share/calendar/lang/<fmt:message key=\'global.javascript.calendar\'/>"></script>'),
    '<fmt:message key="global.javascript.calendar" var="calendarTexts"/><carlos:script src="/share/calendar/lang/${calendarTexts}"/>');
});

test('a variable counts as the path of the application only when the page sets it so', () => {
  const link = '<script src="${ctx}/js/x.js"></script>';
  const set = (value) => `<c:set var="ctx" value="${value}"/>`;
  assert.equal(linked(link), link);
  assert.equal(linked(set('${param.ctx}') + link), set('${param.ctx}') + link);
  for (const value of ['${pageContext.request.contextPath}', '${carlos:forHtmlAttribute(pageContext.request.contextPath)}']) {
    assert.equal(linked(set(value) + link), set(value) + '<carlos:script src="/js/x.js"/>');
  }
});

test('a link that is something else stays', () => {
  for (const same of [
    '<script src="../js/x.js"></script>', '<script src="/js/x.js"></script>', '<script src="https://x.example/x.js"></script>',
    '<script src="${pageContext.request.contextPath}/csrfguard"></script>',
    '<script type="module" src="${pageContext.request.contextPath}/js/x.js"></script>',
    '<script src="${pageContext.request.contextPath}/js/${page.name}.js"></script>',
    '<script src="${pageContext.request.contextPath}/js/x.js?lang=fr"></script>',
    '<script src="${pageContext.request.contextPath}/js/x.js">f();</script>',
    '<link rel="icon" href="${pageContext.request.contextPath}/images/x.ico"/>',
    '<link rel="stylesheet" href="${pageContext.request.contextPath}/css/x.css" media="<%= media %>">',
    '<%-- <script src="${pageContext.request.contextPath}/js/x.js"></script> --%>']) {
    assert.equal(linked(same), same);
  }
  const missing = '<script src="${pageContext.request.contextPath}/js/x.js"></script>';
  assert.equal(links(missing, () => false), missing);
});

test('the tags are declared once, behind the notice and before their use', () => {
  const link = '<script src="${pageContext.request.contextPath}/js/x.js"></script>';
  assert.equal(links(`<%-- Copyright --%>\n<%@ page %>\n${link}`, there),
    `<%-- Copyright --%>\n${TAGLIB}<%@ page %>\n<carlos:script src="/js/x.js"/>`);
  assert.equal(links(`${link}${TAGLIB}`, there), `${TAGLIB}<carlos:script src="/js/x.js"/>${TAGLIB}`);
  assert.equal(links(`<%-- <carlos:encode/> --%>\n${TAGLIB}<carlos:encode value="x"/>`, there), `<%-- <carlos:encode/> --%>\n${TAGLIB}<carlos:encode value="x"/>`);
  assert.equal(links('<p>Nothing to do</p>', there), '<p>Nothing to do</p>');
});

const RIGHTS = `<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.billing,_admin" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.billing");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>
<p>`;

test('the question for a right goes when the handler asks for the same or more', () => {
  const without = '<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>\n<p>';
  assert.equal(rightsBlock(RIGHTS, '_admin,_admin.billing w'), without);
  assert.equal(rightsBlock(RIGHTS, '_admin w'), without);
  assert.equal(rightsBlock(RIGHTS.replace('    }\n%>', '    }\n    int days = 7;\n%>'), '_admin w'),
    without.replace('<p>', '<%\nint days = 7;\n%>\n<p>'));
  assert.equal(rightsBlock(RIGHTS.replaceAll('roleName$', 'roleName2$').replaceAll('(String) session', 'session'), '_admin w'), without);
  const later = '<security:oscarSec roleName="<%=roleName$%>" objectName="_report" rights="r">';
  assert.equal(rightsBlock(RIGHTS + later, '_admin w'), without.replace('<p>', `<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
%>
<p>${later}`));
});

test('the question for a right stays when the handler asks for less', () => {
  for (const mark of ['_admin r', '_admin,_report w', '_report w']) {
    assert.throws(() => rightsBlock(RIGHTS, mark), /change the mark first/);
  }
  assert.throws(() => rightsBlock(RIGHTS + '<% if (authed) { %>', '_admin w'), /once more/);
  assert.throws(() => rightsBlock('<p>', '_admin w'), /No block/);
});

test('the values of a form are read from the page model', () => {
  for (const [old, now] of Object.entries({
    '<%= SafeEncode.forHtmlContent(props.getProperty("Q1", "")) %>': '<carlos:encode value="${page.values.Q1}"/>',
    '<input value="<%=SafeEncode.forHtmlAttribute(props.getProperty("Q1",""))%>">': '<input value="${carlos:forHtmlAttribute(page.values.Q1)}">',
    '<input value="<%= UtilMisc.htmlEscape(props.getProperty("Q1", "")) %>">': '<input value="${carlos:forHtml(page.values.Q1)}">',
    '<input value="<%= props.getProperty("Q1", "") %>">': '<input value="${carlos:forHtmlAttribute(page.values.Q1)}">',
    '<input value="<%= SafeEncode.forHtmlAttribute(props.getProperty("Q1", "N/A")) %>">':
      "<input value=\"${carlos:forHtmlAttribute(page.values.getOrDefault('Q1', 'N/A'))}\">",
    '<%= SafeEncode.forHtmlContent(props.getProperty("empty", "")) %>': "<carlos:encode value=\"${page.values['empty']}\"/>",
    '<%= SafeEncode.forHtmlContent(props.getProperty("1st", "")) %>': "<carlos:encode value=\"${page.values['1st']}\"/>",
    '<input type="checkbox" name="Q1" <%= props.getProperty("Q1", "") %>/>': "<input type=\"checkbox\" name=\"Q1\" ${page.checked('Q1')}/>",
    '<input type=checkbox name=\'Q1\' <%="checked=\'checked\'".equals(props.getProperty("Q1", "")) ? "checked=\'checked\'" : ""%>>':
      "<input type=checkbox name='Q1' ${page.checked('Q1')}>",
    '<carlos:encode value=\'<%= props.getProperty("Q1", "") %>\' context="htmlAttribute"/>': '<carlos:encode value="${page.values.Q1}" context="htmlAttribute"/>',
    '<carlos:encode value=\'<%=props.getProperty("Q1", "N/A")%>\'/>': "<carlos:encode value=\"${page.values.getOrDefault('Q1', 'N/A')}\"/>",
    '<option value="1" <%= props.getProperty("Q1", "").equals("1") ? "selected" : "" %>>': "<option value=\"1\" ${page.values.Q1 == '1' ? 'selected' : ''}>",
    '<input <%=(props.getProperty("Q1", "")).equalsIgnoreCase("a b")?"CHECKED":""%>>': "<input ${page.values.Q1.equalsIgnoreCase('a b') ? 'checked' : ''}>",
    '<td class="<%= props.getProperty("Q1", "").equals("") ? "none" : "some" %>">': "<td class=\"${empty page.values.Q1 ? 'none' : 'some'}\">",
  })) {
    assert.equal(valued(old), now);
  }
});

test('a value stays when its place or its use has to be decided by a person', () => {
  for (const same of [
    '<td><%= props.getProperty("Q1", "") %></td>',
    '<input type="checkbox" name="Q2" <%= props.getProperty("Q1", "") %>>',
    '<input type="text" name="Q1" <%= props.getProperty("Q1", "") %>>',
    '<a href="<%= props.getProperty("Q1", "") %>">', '<a onclick="f(\'<%= props.getProperty("Q1", "") %>\')">',
    '<carlos:encode value=\'<%= SafeEncode.forHtmlContent(props.getProperty("Q1", "")) %>\'/>',
    '<%= SafeEncode.forHtmlContent(props.getProperty("Q" + i, "")) %>', '<%= SafeEncode.forHtmlContent(other.getProperty("Q1", "")) %>',
    '<%= SafeEncode.forHtmlContent(props.getProperty("Q1", "it\'s")) %>',
    '<%-- <%= SafeEncode.forHtmlContent(props.getProperty("Q1", "")) --%>', '<% f(props.getProperty("Q1", "")); %>']) {
    assert.equal(valued(same), same);
  }
});

test('a script block without values of the server becomes a file at the same place', () => {
  const page = `<%--
  Copyright (c) 2001 Somebody
--%>
${TAGLIB}<script>var a = '<%= a %>';</script>
<script type="text/javascript">
<!-- hide
    function f() {
        return 'x';
    }
//-->
</script>
<p>`;
  const moved = moveScript(page, 'js/x.js');
  assert.equal(moved.page, page.slice(0, page.indexOf('<script type')) + '<carlos:script src="/js/x.js"/>\n<p>');
  assert.equal(moved.script, "/*\n  Copyright (c) 2001 Somebody\n */\nfunction f() {\n    return 'x';\n}\n");
});

test('a script tag ends at its own sign, and a page that never ends one takes no time', () => {
  const {script} = moveScript('<script type="text/javascript"  >\nlet a = 1 > 0;\n</script ><p>"</p>', 'js/a.js');
  assert.equal(script, 'let a = 1 > 0;\n');
  // A value of the server and a text in quotes may hold the sign that ends the tag, so this block has attributes to look at.
  assert.throws(() => moveScript('<script data-a="b>c" <%= 1 > 0 %>>let a;</script>', 'js/a.js'), /No script block/);
  const begun = Date.now();
  assert.throws(() => moveScript('<script' + '<%%>'.repeat(5000), 'js/a.js'), /No script block/);
  assert.ok(Date.now() - begun < 2000);
});

test('a block with something of the server, or with another meaning, is not moved', () => {
  for (const block of ["<script>f('${page.x}')</script>", '<script>f(<%= x %>)</script>', "<script>f('<fmt:message key=\"x\"/>')</script>",
    '<script type="application/json">{}</script>', '<script nonce="${cspNonce}">f()</script>', '<script src="x.js"></script>',
    '<script>f(document.currentScript)</script>', "<script>f('\\${x}')</script>", '<%-- <script>f()</script> --%>']) {
    assert.throws(() => moveScript(block, 'js/x.js'), /No script block/, block);
  }
});

test('a block is not moved when one of its texts runs over several lines', () => {
  for (const text of ["`<ul>\n      <li>`", "'a \\\n      b'", '"a \\\n      b"']) {
    assert.throws(() => moveScript(`<script>\n    let x = ${text};\n    // it's\n</script>`, 'js/x.js'), /runs over several lines/, text);
  }
  const {script} = moveScript("<script>\n    /* `a\n       b` */\n    f(`a`); // don't\n    f(`b`, 'c');\n</script>", 'js/x.js');
  assert.equal(script, "/* `a\n   b` */\nf(`a`); // don't\nf(`b`, 'c');\n");
});

test('the command writes the page and says what is left', (t) => {
  const folder = fs.mkdtempSync(path.join(os.tmpdir(), 'finish-page-'));
  t.after(() => fs.rmSync(folder, {recursive: true}));
  const file = path.join(folder, 'x.jsp');
  const page = '<script src="<%= request.getContextPath() %>/js/carlosPage.js"></script><a onclick="f()" href="<%= x %>">';
  fs.writeFileSync(file, page);
  const tool = path.join(__dirname, 'finish-page.js');

  const dry = execFileSync(process.execPath, [tool, file, '--dry-run'], {encoding: 'utf8'});
  assert.match(dry, /^java 2 -> 1, .*handlers 1 -> 1, .*links 1 -> 0/);
  assert.equal(fs.readFileSync(file, 'utf8'), page);

  execFileSync(process.execPath, [tool, file]);
  assert.equal(fs.readFileSync(file, 'utf8'), TAGLIB + '<carlos:script src="/js/carlosPage.js"/><a onclick="f()" href="<%= x %>">');

  // A part has no head for the link to the classes.
  const AROUND = 'The pages around this part must link /css/carlosPage.css\n';
  for (const [source, says] of [['<td align="left">x</td>', true], ['<td>x</td>', false], ['<head></head><td align="left">x</td>', false]]) {
    fs.writeFileSync(file, source);
    assert.equal(execFileSync(process.execPath, [tool, file, '--look'], {encoding: 'utf8'}).endsWith(AROUND), says, source);
  }

  fs.writeFileSync(file, '<%@ page isELIgnored="true" %>');
  assert.equal(spawnSync(process.execPath, [tool, file], {encoding: 'utf8'}).stderr, 'This page has EL switched off\n');
  assert.equal(spawnSync(process.execPath, [tool], {encoding: 'utf8'}).status, 1);
  assert.deepEqual(remaining('<%-- <% --%>'), {java: 0, rights: 0, blocks: 0, handlers: 0, addresses: 0, links: 0, look: 0});
});

test('the old look becomes classes and styles, and the page links the file with the classes', () => {
  const STYLES = '<carlos:stylesheet href="/css/carlosPage.css"/>\n';
  const cell = '<td class="align-right" style="width: 5%">x</td>';
  assert.equal(withLook(TAGLIB + '<head>\n  <link href="a.css" rel="stylesheet"></head><td width="5%" align="right">x</td>'),
    TAGLIB + `<head>\n  ${STYLES}  <link href="a.css" rel="stylesheet"></head>${cell}`);
  assert.equal(withLook(TAGLIB + '<head></head><td align=right width=5%>x</td>'), TAGLIB + `<head>${STYLES}</head>${cell}`);
  // A part of a page has no head, and a page without an old look needs no classes.
  assert.equal(withLook('<td width="5%" align="right">x</td>'), cell);
  assert.equal(withLook('<head></head><td>x</td>'), '<head></head><td>x</td>');
});
