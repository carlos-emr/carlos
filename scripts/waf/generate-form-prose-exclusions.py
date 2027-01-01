#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""
Generate the per-form ModSecurity exclusions for clinician prose on the encounter forms.

Reads every form JSP under src/main/webapp/WEB-INF/jsp/form, works out which route each
form saves through, to which other routes its buttons send it ("Print") and which
`form_class` it posts, collects the names of its free-text cells, and writes debian/assets/modsecurity/REQUEST-901-FORM-PROSE-EXCLUSIONS-BEFORE-CRS.conf:
one chained rule per (route, form_class) that removes the six CRS content-attack tag
families that misread prose (SQLi, RCE, PHP injection, protocol, LFI, RFI) from exactly
those argument names, on POST only. The XSS family stays on: it did not fire on any
measured prose shape, and legacy views still render some stored text raw.

Why generated: 136 form JSPs carry several hundred distinct free-text names and gain new
ones over time. A hand-written list silently sends a new field back to the front-door 403.
FormProseWafExclusionRegressionTest re-derives the same table from the JSPs and fails when
the committed file and the JSPs disagree, so regenerate after editing a form:

    python3 scripts/waf/generate-form-prose-exclusions.py

What counts as a free-text cell (the same rule the test applies):
  * every <textarea> — a textarea is prose by construction;
  * an <input type="text"> whose name matches PROSE_INPUT_NAME, a documented allow-list of
    name fragments that the forms use for narrative boxes (comments, notes, observations,
    history, plan, ...) and does not match NOT_PROSE_INPUT_NAME (date, id, phone, code,
    dose, score, ...). Dates, codes, numbers and everything else stay fully inspected.
Names that contain a JSP or EL expression, or characters a ctl target cannot carry, are
reported with a SKIPPED line naming each one and stay fully inspected. They fall in two
groups, and both are deliberate residuals rather than gaps in the generator:
  * the Vascular Tracker's map-backed value(<key>) cells: libmodsecurity 3.0.14 rejects
    "ARGS:value(subjective)" in a ctl action quoted, unquoted and backslash-escaped, so the
    only per-route spelling is impossible; a config-time SecRuleUpdateTargetByTag would
    accept an anchored regex but is NOT route-scoped, and this deployment's policy is one
    route, one argument. The form cannot submit on this line anyway (its migration
    is unfinished, see docs/ui-tests/deb-install-validation.md); when it is restored, give
    its cells names this per-route file can target;
  * row-indexed cells (comment_<%=i%>, descOther<%=i %>): a global ^comment_[0-9]+$ would
    unscore the same-named prescription comment (rx/prescribe.jsp posts comment_<rand>) and
    hand a forged POST to any route a rule-free parameter name. The clean fix is a per-form
    rename to fixed repeated names, which the save (keyed by row index) must follow.

How a form is resolved:
  * the save route is the <form ... action="..."> whose path is under /form/;
  * a script of the page that sets another path under /form/ as the action sends the same
    cells there: "Print" does, to /form/createpdf or to a page of its own. The cells of the
    pages that do so are exempted there as well, or a text could be saved and not printed.
    These rules follow those of the save routes. A function that no button calls counts
    too, so do not keep one. The script files that a page loads are read as well;
  * an address that cannot be read there stops the generator with the name of the page, because
    a missing rule would only be noticed as a 403 at a clinic. Write the address out, as
    form.action = "<%= request.getContextPath() %>/form/...", put a saved one back
    (saved = form.action; ... form.action = saved), or read it by hand and name it in
    SAVE_ADDRESSES. Not seen are a form that a script builds itself and a request without a form;
  * the form_class is the hidden <input name="form_class"> — a literal value, or the JSP's
    `String formClass = "..."` assignment when the input renders that variable;
  * a JSP with prose cells but no <form> tag is a page that another JSP includes with
    <jsp:include page="..."/> (the multi-page forms); it inherits the route of the
    JSP that includes it, and the form_class posted by that page set is the hidden input
    found in the wrapper or in any page it includes.
"""
import os
import posixpath
import re
import sys
from collections import OrderedDict, defaultdict

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
WEBAPP = os.path.join(ROOT, "src", "main", "webapp")
FORM_DIR = os.path.join(WEBAPP, "WEB-INF", "jsp", "form")
OUTPUT = os.path.join(ROOT, "debian", "assets", "modsecurity",
                      "REQUEST-901-FORM-PROSE-EXCLUSIONS-BEFORE-CRS.conf")
FIRST_RULE_ID = 1200
# attack-xss is deliberately NOT here: the CRS XSS rules did not fire on any measured
# prose shape at paranoia level 1, and several legacy views still render stored text
# raw, so the XSS layer stays on every form cell as defence in depth.
CONTENT_ATTACK_TAGS = ("attack-sqli", "attack-rce", "attack-injection-php",
                       "attack-protocol", "attack-lfi", "attack-rfi")
# Name fragments that mark a single-line text input as a narrative box on these forms.
# "other" starts a token (or camel-case Other); it must not match mother/brother.
PROSE_INPUT_NAME = re.compile(
    r"comment|note|observ|remark|plan|reason|detail|finding|history|hx|(?:^|[^a-z])other|(?-i:Other)|desc|explain|"
    r"concern|summary|text|assess|impression|recommend|complaint|diagnos|problem|allerg|"
    r"medic|social|family|advice|counsel|consider", re.IGNORECASE)
# ...unless the name also says it holds a date, an identifier, a phone number or a
# measurement, which is never prose however it is labelled (medicationDate, allergyCode).
NOT_PROSE_INPUT_NAME = re.compile(
    r"date|time|dob|phone|fax|postal|hin\b|_no$|no$|id$|num$|code|weight|height|\bbp\b|"
    r"dose|units?$|qty|quantity|score|total|count", re.IGNORECASE)

# A tag's attribute list may embed a JSP scriptlet (<%= formClass %>) or an encoder tag
# (<carlos:encode .../>, itself possibly wrapping a scriptlet), both of which contain '>',
# so the '>' that ends the tag is the first one OUTSIDE them. find_tags() below walks the
# text by hand instead of using one regex for the whole tag: the alternation such a regex
# needs backtracks super-linearly (CodeQL and Sonar both flag it), and a scan is linear by
# construction. FormProseWafExclusionRegressionTest mirrors it step for step.
TAG_START_RE = re.compile(r"<(textarea|input|form)\b", re.IGNORECASE)
EMBEDDED_TAGS = ("<carlos:encode", "<fmt:message")
# An attribute name starts only after a non-name character (the tag's attribute text begins
# with whitespace), so each name character is scanned once even when no "=" follows.
ATTR_RE = re.compile(r"""(?:^|[^a-zA-Z_:-])([a-zA-Z_:-]++)\s*=\s*("([^"]*)"|'([^']*)')""", re.DOTALL)
# A script that sends the form to another address: document.forms[0].action = "<%= ... %>/form/createpdf?..."
ACTION_ASSIGN_RE = re.compile(r"\.action[ \t]*=(?!=)[ \t]*([^;\n]*)")
ACTION_ROUTE_RE = re.compile(r"""(["'])(?:[^"'\n]*/)?(form/[A-Za-z0-9_]+)(?:\?|\1\s*(?:$|["}]))""")
# The other ways to give a form or a button an address. None of the forms needs one.
OTHER_ACTION_RE = re.compile(
    r"""(?:(?:setAttribute|attr|prop)\(\s*["']action["']\s*,|\[\s*["']action["']\s*\]\s*=(?!=)|"""
    r"""\.formAction\s*=(?!=)|\sformaction\s*=\s*["'])[^\n]*""", re.IGNORECASE)
VARIABLE_RE = re.compile(r"[A-Za-z_$][\w$]*")
OWN_ACTION_RE = re.compile(r"""[\w.$\[\]()"']+\.action""")
SCRIPT_FILE_RE = re.compile(r"""\bsrc\s*=\s*["'][^\n]*?([\w./-]+\.js)(?:\?[^"'\n]*)?["']""")
# Addresses that a script puts together or that stand on a button, read by hand:
# each maps to the route it posts to, or None when it posts to the form's own action or carries no prose.
SAVE_ADDRESSES = {
    ("WEB-INF/jsp/form/formselect.jsp", 'formaction="${pageContext.request.contextPath}/form/ShowForms"'): None,
    ("WEB-INF/jsp/form/formselect.jsp", 'formaction="${pageContext.request.contextPath}/form/HideForms"'): None,
    ("WEB-INF/jsp/form/formselect.jsp", 'formaction="${pageContext.request.contextPath}/form/MoveFormsUp"'): None,
    ("WEB-INF/jsp/form/formselect.jsp", 'formaction="${pageContext.request.contextPath}/form/MoveFormsDown"'): None,
    ("WEB-INF/jsp/form/formselect.jsp", "button.formAction"): None,
    ("WEB-INF/jsp/form/pharmaForms/formBPMH.jsp", 'formaction="${pageContext.request.contextPath}/formBPMHPrint"><fmt:message key="colcamex.formBPMH.print"/></button>'): None,
    ("WEB-INF/jsp/form/pharmaForms/formBPMH.jsp", 'formaction="${pageContext.request.contextPath}/formBPMHSave"><fmt:message key="colcamex.formBPMH.save"/></button>'): None,
    ("WEB-INF/jsp/form/pharmaForms/formBPMH.jsp", 'formaction="${pageContext.request.contextPath}/formBPMHReview" formnovalidate><fmt:message key="colcamex.formBPMH.review.retry"/></button>'): None,
    ("WEB-INF/jsp/form/formlabreq07.jsp", '"${formAction}"'): "/carlos/form/SaveFormAndPrint",  # <c:url value="form/SaveFormAndPrint">
    ("js/formBCAR2020Record.js", "bcarFormAction()"): None,
    ("js/formBCAR2020Record.js", "bcarFormAction().replace(/BCAR2020Save$/, 'BCAR2020SaveAndExit')"): "/carlos/form/BCAR2020SaveAndExit",
    ("js/formBCAR2020Record.js", "bcarFormAction().replace(/BCAR2020Save$/, 'BCAR2020Print')"): "/carlos/form/BCAR2020Print",
}
DYNAMIC_RE = re.compile(r"<%|\$\{")
# The only characters libmodsecurity accepts in a literal ctl target name.
LITERAL_TARGET_RE = re.compile(r"^[A-Za-z0-9_.\-]+$")
FORM_CLASS_ASSIGN_RE = re.compile(r'^\s*String\s+formClass\s*=\s*"([^"]+)"', re.MULTILINE)
# Pages under the form directory whose prose does not post to a /form/ route, and where it
# goes instead. Listed so the report says what happened to them rather than "SKIPPED".
NON_FORM_ROUTE_PAGES = {
    "addRhInjection.jsp": "posts reason/reasonOtherText to /prevention/AddPrevention, "
                          "covered by rule 1117 in REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf",
    "pharmaForms/formBPMH.jsp": "posts to /formBPMHSave and /formBPMHReview (Print to /formBPMHPrint). Rule 1146 covers its four fixed clinical text names on POST. "
                                "Chart names are displayed from the reviewed record",
}
INCLUDE_RE = re.compile(r"""<jsp:include\s+page\s*=\s*["']([^"']+)["']|<%@\s*include\s+file\s*=\s*["']([^"']+)["']""",
                        re.IGNORECASE)
# A field that lives only inside a comment is not a submittable control, so it must not produce a
# WAF exemption: a JSP <%-- --%> is stripped by the container before render, and a control inside
# an HTML <!-- --> is never sent. strip_comments() removes both before the page is scanned. JSP
# comments go first: a stray "<!--" inside one (as in formbcar2012pg2.jsp) must not be read as an
# HTML comment opener once the surrounding JSP comment is gone.
JSP_COMMENT_RE = re.compile(r"<%--.*?--%>", re.DOTALL)
HTML_COMMENT_RE = re.compile(r"<!--.*?-->", re.DOTALL)
SCRIPT_LINE_COMMENT_RE = re.compile(r"^\s*//.*$", re.MULTILINE)


def strip_comments(text):
    return HTML_COMMENT_RE.sub(" ", JSP_COMMENT_RE.sub(" ", text))


def puts_back(script, value):
    """Whether the value is a variable that never holds anything but the form's own address, or nothing yet."""
    if not VARIABLE_RE.fullmatch(value):
        return False
    held = re.findall(r"(?:^|[;{}(,]|\b(?:var|let|const)\b)[ \t]*" + re.escape(value) + r"[ \t]*=(?!=)[ \t]*([^;\n]*)",
                      script, re.MULTILINE)
    return bool(held) and all(address.strip() in ('""', "''") or OWN_ACTION_RE.fullmatch(address.strip()) for address in held)


def scripted_routes(source, name, page=None):
    """The routes that the scripts of a file set as the action of its form. A browser runs a script
    that is wrapped in <!-- -->, so only JSP comments and commented script lines are left out. Stops
    at an address that it cannot read. name is the path of the file under src/main/webapp, page the
    form that loads it if it is a script file."""
    script = SCRIPT_LINE_COMMENT_RE.sub(" ", JSP_COMMENT_RE.sub(" ", source))
    unread = [m.group(0).strip() for m in OTHER_ACTION_RE.finditer(script)
              if (name, m.group(0).strip()) not in SAVE_ADDRESSES]
    routes = OrderedDict()
    for found in OTHER_ACTION_RE.finditer(script):
        entry = (name, found.group(0).strip())
        if SAVE_ADDRESSES.get(entry):
            routes[SAVE_ADDRESSES[entry]] = True
    for value in (m.group(1).strip() for m in ACTION_ASSIGN_RE.finditer(script)):
        route = ACTION_ROUTE_RE.match(value)
        if route:
            routes["/carlos/" + route.group(2)] = True
        elif (name, value) in SAVE_ADDRESSES:
            if SAVE_ADDRESSES[(name, value)]:
                routes[SAVE_ADDRESSES[(name, value)]] = True
        elif not puts_back(script, value):
            unread.append(value)
    if unread:
        sys.exit(f"{name}{' (loaded by ' + page + ')' if page else ''}: a script sends the form to an address that cannot be read here: {'; '.join(unread)}\n"
                 "Without a rule the firewall can refuse the text there that it lets the user save. "
                 "See \"How a form is resolved\" in this script.")
    return list(routes)


def script_files(source):
    """The script files that a page loads, as paths under src/main/webapp; one of a jar or of another host is not there."""
    names = OrderedDict.fromkeys(m.group(1).lstrip("/") for m in SCRIPT_FILE_RE.finditer(JSP_COMMENT_RE.sub(" ", source)))
    return [name for name in names if os.path.isfile(os.path.join(WEBAPP, name))]


def routes_of_scripts(source, page_key):
    routes = OrderedDict.fromkeys(scripted_routes(source, posixpath.join("WEB-INF/jsp/form", page_key)))
    for name in script_files(source):
        with open(os.path.join(WEBAPP, name), encoding="utf-8", errors="replace") as script:
            routes.update(OrderedDict.fromkeys(scripted_routes(script.read(), name, page_key)))
    return list(routes)


def attrs(raw):
    out = {}
    for m in ATTR_RE.finditer(raw):
        out[m.group(1).lower()] = m.group(3) if m.group(3) is not None else m.group(4)
    return out


def skip_embedded_tag(text, start, tag):
    """Index just past the '/>' of an embedded self-closing JSP tag (<carlos:encode .../> or
    <fmt:message .../>) opening at start, or -1 when the tag does not close that way: its body
    may hold a scriptlet, but no other '<' and no '>' before the closing '/>'."""
    j = start + len(tag)
    if j < len(text) and (text[j].isalnum() or text[j] == "_"):
        return -1
    n = len(text)
    while j < n:
        if text.startswith("<%", j):
            k = text.find("%>", j + 2)
            if k < 0:
                return -1
            j = k + 2
        elif text[j] == ">":
            return j + 1 if text[j - 1] == "/" else -1
        elif text[j] == "<":
            return -1
        else:
            j += 1
    return -1


def find_tags(text):
    """(kind, attribute text) for every textarea/input/form start tag, in document order.

    A scriptlet or an embedded self-closing JSP tag (<carlos:encode .../>, <fmt:message .../>)
    inside the attribute list is stepped over whole; any other '<' is an ordinary character. A
    tag with no closing '>' is skipped and the scan resumes after its name, so tags inside it
    are still found."""
    found = []
    i = 0
    n = len(text)
    while True:
        m = TAG_START_RE.search(text, i)
        if not m:
            return found
        j = m.end()
        end = -1
        while j < n:
            if text[j] == ">":
                end = j
                break
            if text.startswith("<%", j):
                k = text.find("%>", j + 2)
                if k < 0:
                    break
                j = k + 2
            else:
                after_embedded = -1
                for tag in EMBEDDED_TAGS:
                    if text[j:j + len(tag)].lower() == tag:
                        after_embedded = skip_embedded_tag(text, j, tag)
                        break
                j = after_embedded if after_embedded > 0 else j + 1
        if end < 0:
            i = m.end()
            continue
        found.append((m.group(1).lower(), text[m.end():end]))
        i = end + 1


def include_key(page_key, target):
    """The key under which an included page is analysed: its path under the form directory,
    resolved against the including page's own directory (an absolute /WEB-INF/jsp/form/...
    target is taken from that root), so a nested page and its includer agree."""
    prefix = "/WEB-INF/jsp/form/"
    if target.startswith(prefix):
        return posixpath.normpath(target[len(prefix):])
    if target.startswith("/"):
        return posixpath.basename(target)
    return posixpath.normpath(posixpath.join(posixpath.dirname(page_key), target))


def analyse(path, page_key):
    with open(path, encoding="utf-8", errors="replace") as page:
        source = page.read()
    text = strip_comments(source)
    info = {"route": None, "form_class": None, "names": [], "dynamic": [], "has_form": False,
            "scripted": routes_of_scripts(source, page_key),
            "includes": [include_key(page_key, m.group(1) or m.group(2)) for m in INCLUDE_RE.finditer(text)]}
    for tag, raw in find_tags(text):
        a = attrs(raw)
        if tag == "form":
            info["has_form"] = True
            action = a.get("action", "")
            r = re.search(r"/form/[A-Za-z0-9_]+", action)
            if r and info["route"] is None:
                info["route"] = "/carlos" + r.group(0)
            continue
        name = a.get("name")
        if not name:
            continue
        if tag == "input":
            if a.get("type", "").lower() == "hidden" and name == "form_class":
                value = a.get("value", "")
                if DYNAMIC_RE.search(value):
                    assign = FORM_CLASS_ASSIGN_RE.search(text)
                    info["form_class"] = assign.group(1) if assign else None
                else:
                    info["form_class"] = value
                continue
            if a.get("type", "").lower() != "text" or not PROSE_INPUT_NAME.search(name) \
                    or NOT_PROSE_INPUT_NAME.search(name):
                continue
        if DYNAMIC_RE.search(name) or not LITERAL_TARGET_RE.match(name):
            if name not in info["dynamic"]:
                info["dynamic"].append(name)
            continue
        if name not in info["names"]:
            info["names"].append(name)
    return info


def resolve(f, infos, includers, depth=0):
    """(save route, form_class, other routes) a page's cells are posted under, following jsp:include upwards."""
    info = infos[f]
    if info["route"] is not None:
        form_class = info["form_class"]
        scripted = OrderedDict.fromkeys(info["scripted"])
        for page in info["includes"]:
            if page in infos:
                form_class = infos[page]["form_class"] if form_class is None else form_class
                scripted.update(OrderedDict.fromkeys(infos[page]["scripted"]))
        return info["route"], form_class, [route for route in scripted if route != info["route"]]
    if not info["has_form"] and f in includers and depth < 5:
        return resolve(includers[f], infos, includers, depth + 1)
    return None, None, []


def collect():
    # Walk the subdirectories too (pharmaForms/): a nested page is keyed by its path under the
    # form directory, so it is reported under that name rather than silently left out.
    files = sorted(os.path.relpath(os.path.join(directory, name), FORM_DIR)
                   for directory, _, names in os.walk(FORM_DIR)
                   for name in names if name.endswith(".jsp"))
    infos = {f: analyse(os.path.join(FORM_DIR, f), f) for f in files}
    includers = {}
    for f in files:
        for page in infos[f]["includes"]:
            if page in infos and infos[page]["route"] is None:
                includers[page] = f
    groups = OrderedDict()   # (route, form_class) -> ordered names
    saves = set()            # the keys of groups that save a form
    report = []
    for f in files:
        info = infos[f]
        # Report first: a form whose prose cells are ALL dynamic has no names to group and
        # would otherwise vanish from the report while staying blocked by the WAF.
        for d in info["dynamic"]:
            report.append(f"SKIPPED {f}: name {d!r} cannot be a literal ctl target")
        if f in NON_FORM_ROUTE_PAGES:
            # Reported whether or not any literal cell was found: the point is to say where
            # the page's prose went, not to exempt it here.
            report.append(f"NOTE {f}: {NON_FORM_ROUTE_PAGES[f]}")
            continue
        if not info["names"]:
            continue
        route, form_class, others = resolve(f, infos, includers)
        if route is None:
            report.append(f"SKIPPED {f}: prose cells but no /form/ save route ({len(info['names'])} names)")
            continue
        saves.add((route, form_class))
        targets = [route, *others]
        if "/carlos/form/SaveForm" in targets and "/carlos/form/AutosaveForm" not in targets:
            targets.append("/carlos/form/AutosaveForm")
        for target in targets:
            names = groups.setdefault((target, form_class), [])
            names.extend(n for n in info["names"] if n not in names)
    # The save routes first, so that a new print button moves no rule id of theirs.
    ordered = OrderedDict(sorted(groups.items(), key=lambda kv: (kv[0] not in saves, kv[0][0], kv[0][1] or "")))
    return ordered, report


def render(groups):
    out = []
    # The generated file lives under debian/ and carries that tree's licence (debian/copyright:
    # "Files: debian/*" is AGPL-3.0-or-later), which is why it differs from this script's own
    # GPL-2.0-or-later header ("Files: *").
    out.append("# SPDX-License-Identifier: AGPL-3.0-or-later\n# Copyright (C) 2026 CARLOS Contributors\n#")
    out.append("# GENERATED FILE — do not edit by hand. Regenerate with\n"
               "#     python3 scripts/waf/generate-form-prose-exclusions.py\n"
               "# after changing any JSP under src/main/webapp/WEB-INF/jsp/form.\n"
               "# FormProseWafExclusionRegressionTest fails the build when this file and\n"
               "# the form JSPs disagree.\n#")
    out.append("# Clinician free text on the encounter forms (ids 1200-1399)\n"
               "# ------------------------------------------------------------\n"
               "# The encounter forms (antenatal, palliative care, mental health and\n"
               "# the rest) are the largest pool of clinician prose in CARLOS, and nearly all\n"
               "# of them save through one generic route, /form/formname, which reads every\n"
               "# posted parameter by name into that form's table. At CRS paranoia level 1\n"
               "# ordinary prose in those cells (a pasted link with \"&cmd=\", a note beginning\n"
               "# with an internal IP address, \"select ... and order\") scores as an attack\n"
               "# and the packaged front door answers 403 before the application sees the\n"
               "# save. See rule 1010 in REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf for the\n"
               "# rule ids and tag families involved; the treatment here is the same,\n"
               "# per argument, per route, and additionally per form.\n#\n"
               "# Each rule below is keyed on the route that saves the form, or that a script of\n"
               "# the page sends it to instead (\"Print\"), on POST, and — for the generic\n"
               "# routes — the form's own form_class parameter, so a discharge summary field name is\n"
               "# exempt only when a discharge summary is being saved. The targets are the form's\n"
               "# <textarea> cells and the single-line inputs whose names mark them as\n"
               "# narrative boxes (see the generator's PROSE_INPUT_NAME); dates, codes,\n"
               "# numbers, ids and form_class itself stay fully inspected, as does every\n"
               "# other argument on these routes. Nothing here is request-wide. The XSS\n"
               "# family is NOT removed: the CRS XSS rules did not fire on any measured\n"
               "# prose shape at paranoia level 1, and legacy form views render stored\n"
               "# cells raw, so that layer stays on every cell as defence in depth.\n#\n"
               "# The form_class-keyed rules are phase 2 (the POST body is parsed there);\n"
               "# the CRS content-attack rules are phase 2 as well, and this file loads\n"
               "# before them, so the exclusions still apply first. Route-only rules stay\n"
               "# phase 1 like the rest of the BEFORE-CRS exclusions.")
    merged = OrderedDict()
    for (route, form_class), names in groups.items():
        if route.startswith("/carlos/form/"):
            merged.setdefault((form_class, tuple(names)), []).append(route[len("/carlos/form/"):])
        else:
            merged.setdefault((form_class, tuple(names), route), []).append(route)
    rule_id = FIRST_RULE_ID
    total = 0
    for key, targets in merged.items():
        form_class, names_tuple = key[0], key[1]
        names = list(names_tuple)
        total += len(names)
        if len(key) == 2:
            route_regex = f"/carlos/form/(?:{'|'.join(targets)})" if len(targets) > 1 else f"/carlos/form/{targets[0]}"
            label_route = route_regex
        else:
            route_regex = re.escape(targets[0])
            label_route = targets[0]
        label = f"{label_route} form_class={form_class}" if form_class else label_route
        out.append(f"\n# {rule_id}: {label} ({len(names)} free-text cells)")
        phase = 2 if form_class else 1
        lines = [f'SecRule REQUEST_URI "@rx ^{route_regex}(?:[;?]|$)" \\',
                 f'    "id:{rule_id},phase:{phase},pass,nolog,chain"',
                 '    SecRule REQUEST_METHOD "@streq POST" \\']
        if form_class:
            lines += ['        "t:none,chain"',
                      '        SecRule &ARGS:form_class "@eq 1" "t:none,chain"',
                      f'        SecRule ARGS:/\\A(?-i:form_class)\\z/ "@streq {form_class}" \\']
            indent = "            "
        else:
            indent = "        "
        lines += [indent + '"t:none,\\']
        ctl = [f"{indent}ctl:ruleRemoveTargetByTag={tag};ARGS:{name}"
               for name in names for tag in CONTENT_ATTACK_TAGS]
        lines += [c + ",\\" for c in ctl[:-1]] + [ctl[-1] + '"']
        out.append("\n".join(lines))
        rule_id += 1
    out.insert(3, f"# {rule_id - FIRST_RULE_ID} rules, {total} free-text cells, ids {FIRST_RULE_ID}-{rule_id - 1}.")
    return "\n".join(out) + "\n"


def main():
    groups, report = collect()
    content = render(groups)
    if "--check" in sys.argv:
        current = ""
        if os.path.exists(OUTPUT):
            with open(OUTPUT, encoding="utf-8") as generated:
                current = generated.read()
        for line in report:
            print(line, file=sys.stderr)
        if current != content:
            print(f"{OUTPUT} is stale; regenerate it", file=sys.stderr)
            sys.exit(1)
        print("form prose exclusions are up to date")
        return
    with open(OUTPUT, "w", encoding="utf-8") as fh:
        fh.write(content)
    for line in report:
        print(line, file=sys.stderr)
    print(f"wrote {os.path.relpath(OUTPUT, ROOT)}: {len(groups)} rules, "
          f"{sum(len(n) for n in groups.values())} free-text cells")
    for (route, fc), names in groups.items():
        print(f"  {route:32s} {str(fc):22s} {len(names):3d}")


if __name__ == "__main__":
    main()
