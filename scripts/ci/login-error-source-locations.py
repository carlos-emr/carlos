"""Print only static source locations for an exception on the public login view."""
from pathlib import Path
import re
import sys

sources = Path("src/main/java")
known = {".".join(p.relative_to(sources).with_suffix("").parts) for p in sources.rglob("*.java")}
known.update({
    "org.apache.catalina.connector.Request", "org.apache.catalina.connector.Response",
    "org.apache.catalina.connector.RequestFacade", "org.apache.catalina.connector.ResponseFacade",
    "org.apache.catalina.session.StandardSession", "org.apache.catalina.session.StandardSessionFacade",
    "org.apache.catalina.core.ApplicationDispatcher", "org.apache.jasper.runtime.PageContextImpl",
    "org.apache.jsp.WEB_002dINF.jsp.login.index_jsp",
})
frame = re.compile(r"^\s*at ([\w.$]+)\.[\w$]+\((?:[\w$]+\.java):(\d{1,5})\)")
messages = {
    "Cannot create a session after the response has been committed": "new session after response commit",
    "Session already invalidated": "session already invalidated",
    "session has been invalidated": "session already invalidated",
    "getOutputStream() has already been called": "writer after output stream",
    "getWriter() has already been called": "output stream after writer",
}
active = False
events = frames = 0
observed_journal = False
for line in sys.stdin:
    if line.strip() and not line.startswith("--"):
        observed_journal = True
    if "Uncaught exception escaped filter chain" in line:
        active = "uri=/carlos/index " in line
        if active:
            events += 1
            frames = 0
    elif re.search(r"\b(?:DEBUG|INFO|WARN|ERROR|FATAL)\b\s+[\w.$-]+\s+\(", line):
        active = False
    if not active:
        continue
    if "IllegalStateException" in line:
        kind = next((label for value, label in messages.items() if value in line), "unclassified illegal state")
        print("Login exception", events, kind)
    entry = frame.match(line)
    if entry and frames < 8 and entry[1].split("$")[0] in known:
        print("Login source", events, entry[1].split("$")[0], "line", entry[2])
        frames += 1
print("Login exception records", events)
if not observed_journal:
    print("The observed journal contained no service records", file=sys.stderr)
    raise SystemExit(2)
raise SystemExit(1 if events else 0)
