# SPDX-License-Identifier: AGPL-3.0-or-later
"""Compile a throwaway lab deployment from the stock release WAR. Never edit sources."""
import base64
import hashlib
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

here = Path(__file__).resolve().parent
root = here.parents[1]
tomcat = Path(sys.argv[1]).resolve()
app = tomcat / "webapps/carlos"
web = app / "WEB-INF"
src = root / "src/main/java/io/github/carlos_emr/carlos"
if app.exists():
    raise SystemExit("Use a fresh disposable Tomcat webapps directory")
with zipfile.ZipFile(sys.argv[2]) as war:
    war.extractall(app)


def replace(text, before, after):
    if text.count(before) != 1:
        raise ValueError(f"Check release revision for {before}")
    return text.replace(before, after)


xml = web / "web.xml"
descriptor = xml.read_text()
if "    <filter>" not in descriptor:
    raise ValueError("Check release revision for the first servlet filter")
xml.write_text(descriptor.replace("    <filter>", """    <filter>
        <filter-name>lab</filter-name><filter-class>io.github.carlos_emr.carlos.lab.Probe</filter-class>
    </filter>
    <filter-mapping>
        <filter-name>lab</filter-name><url-pattern>/*</url-pattern>
    </filter-mapping>
    <filter>""", 1))
js = app / "js/newCaseManagementView.js"


def integrity():
    return "sha384-" + base64.b64encode(hashlib.sha384(js.read_bytes()).digest()).decode()


old = integrity()
body = js.read_text()
start = body.index("function requestNavbarColumn(")
end = body.index("function navBarLoader(", start)
js.write_text((here / "pair.js").read_text() + body[:start] +
              replace(body[start:end], "CarlosAjax.request(url, {",
                      "labRequest(state, div, retry, url, {") + body[end:])

include = web / "jsp/casemgmt/caseManagementScript.jspf"
include.write_text(replace(include.read_text(), old, integrity()))

with tempfile.TemporaryDirectory() as temp:
    def patch(name, before, after):
        path = src / (name + ".java")
        (Path(temp) / path.name).write_text(replace(path.read_text(), before, after))

    patch("utility/MariaDbCompatibilityDriver", "new org.mariadb.jdbc.Driver()", "new io.github.carlos_emr.carlos.lab.Probe()")
    base = "encounter/pageUtil/EctDisplay"
    patch(base + "Action", "public String execute() throws IOException, ServletException {",
          """public String execute() throws IOException, ServletException {
            return Panels.dispatch(this);
        }
        String original() throws IOException, ServletException {""")
    for action in ("Issues", "ResolvedIssues"):
        patch(base + action + "2Action", "caseManagementMgr.getIssues(demographicId)",
              "Panels.load(request, caseManagementMgr, demographicId)")
    patch("providers/data/ProviderData", "public static String getProviderName(String providerNo) {",
          """public static String getProviderName(String providerNo) {
              return io.github.carlos_emr.carlos.encounter.pageUtil.Panels.providerName(providerNo);
          }
          public static String readProviderName(String providerNo) {""")
    cp = f"{web}/classes:{web}/lib/*:{tomcat}/lib/*:{sys.argv[3]}"
    subprocess.run(["javac", "-proc:none", "-cp", cp, "-d", web / "classes",
                    here / "Probe.java", here / "Panels.java", *Path(temp).glob("*.java")], check=True)
