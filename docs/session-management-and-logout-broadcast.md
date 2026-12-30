# Session Management and Logout Broadcast

## Overview

CARLOS EMR uses a two-layer approach to ensure all open browser windows and tabs are cleaned up when a user's session ends, whether from manual logout, inactivity timeout, or server restart.

| Layer | Detects | Mechanism |
|-------|---------|-----------|
| **Logout broadcast** | Manual logout, server-detected timeout | `logoutPage` renders the logout helper page, which sends BroadcastChannel + localStorage messages before continuing to `logout` |
| **Session heartbeat** | Server restart, session destroyed, inactivity | Client polls `/status/SessionHeartbeat` every 60s; triggers logout on `{"valid":false}`, when it is sent on to the sign-out page, or if no successful response within the inactivity limit |

Both layers trigger the same response: broadcast "logout" to all windows, then popups close and tabs redirect to login.

## Configuration

### INACTIVITY_LIMIT_MINS

Controls how long (in minutes) a user can be idle before their session expires.

```properties
# In carlos.properties or over_ride_config.properties
INACTIVITY_LIMIT_MINS=60
```

- **Default**: 60 minutes (applied by LoginFilter when not configured)
- **Minimum recommended**: 5 minutes (lower values may cause false logouts during slow page loads)
- **Disable**: Not recommended for healthcare environments; if needed, set to a very large value

### Three Timeout Layers

CARLOS has three independent session timeout mechanisms:

1. **LoginFilter (application-level)**: Tracks `last_request_time` session attribute, compares against `INACTIVITY_LIMIT_MINS`. This is the primary inactivity timer.
   A page that refreshes itself loads its files again each time, so style sheets, scripts, pictures and
   fonts never move the timer, wherever they are. The old schedule's own address
   (`/provider/providercontrol`) starts the timer of a new session, but its automatic refresh does not
   move it. What the user asks of it does: what is posted to it (a status click, a change of group), and
   a click on another day, which the browser marks with `Sec-Fetch-User: ?1`. Browsers send that header
   over HTTPS and to localhost only, and Safari does not send it at all. There a click on another day
   looks like a refresh, and somebody who does nothing else for the whole limit is signed out.

2. **Container session timeout**: Configured in `web.xml` via `<session-timeout>`. Currently set to 120 minutes. Acts as a hard upper bound on session lifetime regardless of activity.

3. **Client-side safety net**: The injected heartbeat script tracks `lastSuccessfulHeartbeat` timestamp. If no successful heartbeat response is received within `INACTIVITY_LIMIT_MINS`, the client triggers logout. This catches edge cases like prolonged network outages. A check that gets no answer is given up after 30 seconds, so one lost answer does not stop the checks that follow.

A fourth, older check backs up the first: **`UserActivityFilter`** logs out an authenticated
session whose user has made no request of their own for longer than the session's own timeout
(`setMaxInactiveInterval`, 2 hours after login), even while background polls keep the container
session alive. Its rules (issue #5305):

- It is mapped after `LoginFilter` and before Struts prepare/execute, for REQUEST dispatches
  only. Until #5305 it was mapped after `struts2-execute`, so it never saw a Struts action.
- `autoRefresh=true` requests, the CSRFGuard script servlet (`/csrfguard`) and every path
  `LoginFilter` exempts from its own timer (`LoginFilter.isExemptFromInactivityTimer`: the
  heartbeat, the tab-alert and message polls, the schedule's self-refresh, the files pages are
  drawn with, the login and logout pages) are not user activity, so the two timers agree.
- The timer starts at the session's first authenticated request of any kind, so a session that
  only ever polls still times out, and it never moves backwards.
- It never creates a session and ignores anonymous and half-finished login sessions.
- It never redirects `/logout`, `/logoutPage`, `/index` or `/loginfailed` (the logout page posts
  to `/logout`, so redirecting it would loop).
- It writes one audit row (`logged out due to inactivity`) per inactive session; later requests
  from that session are redirected to `/logoutPage` without another row.
- Both filters answer the heartbeat of an idle session with `{"valid":false,"idle":true}` instead of
  redirecting it, because a script follows a redirect without noticing.
- A session whose timeout is zero or negative never expires, so it is never judged inactive.

## Architecture

### Components

#### `SessionHeartbeat2Action`
- Location: `io.github.carlos_emr.carlos.status.action.SessionHeartbeat2Action`
- Returns `{"valid": true}` or `{"valid": false}`; for a session past its inactivity limit the filters answer `{"valid": false, "idle": true}`. A valid session awaiting facility selection also returns `"facilitySelectionPending": true`.
- Called with `?autoRefresh=true` to bypass `UserActivityFilter` activity tracking
- Added to LoginFilter's `EXEMPT_URLS` (accessible without auth) and `EXEMPT_URLS_FOR_REQUEST_TIMEOUT` (doesn't reset inactivity timer)

#### `LogoutBroadcastFilter`
- Location: `src/main/java/io/github/carlos_emr/carlos/app/LogoutBroadcastFilter.java`
- Servlet filter registered in `web.xml` before Struts execution
- Injects ~1KB inline JavaScript into all authenticated HTML responses
- Exclusions configured via init-param (excludes `/logoutPage` to prevent self-listening and `/status/SessionHeartbeat` so timeout polling stays lightweight)
- Fast-passes static assets, AJAX requests, and anonymous public pages before wrapping
- Configures the 1 MB append buffer lazily only after a wrapped response is marked `text/html`
- Wraps `POST /login` and `POST /forcepasswordresetSubmit` before Struts so the first
  authenticated HTML page after login/reset receives the heartbeat script; failed submissions
  still skip injection because no authenticated `user` session attribute exists after the chain

#### `logoutPage`
- Public Struts action that renders `/WEB-INF/jsp/login/logout.jsp`
- The JSP broadcasts the logout signal before redirecting to `/logout`
- Includes `<meta http-equiv="refresh">` as no-JavaScript fallback
- `/logout` itself forwards to the same JSP, instead of redirecting to the login page, when it ended
  a session that held a ONE ID grant but could not take the browser through the ONE ID logout. The
  page then says that the ONE ID session may still be open

### Injected JavaScript Behavior

The script injected by `LogoutBroadcastFilter` does two things:

**1. Logout Listener**
- Listens on `BroadcastChannel('carlos_logout')` (primary)
- Listens on `window.storage` event for `carlos_logout_signal` key (fallback for older browsers)
- On receiving signal: closes window (works for popups) or redirects to login page

**2. Session Heartbeat**
- Polls `status/SessionHeartbeat?autoRefresh=true` every 60 seconds
- On `{"valid": true}`: updates `lastSuccessfulHeartbeat` timestamp
- On `{"valid": false}`, 401 or 403: broadcasts logout to all windows
- On `{"valid": false, "idle": true}` (the session is past its inactivity limit), or when the poll is sent on
  to `/logoutPage`: covers the page and goes to `/logoutPage` itself, which broadcasts the logout and ends the
  session. The window is not closed first: until that session has ended, the server turns the next sign-in
  away too
- On network error: silently retries next cycle (no false logout)
- If no successful response for longer than `INACTIVITY_LIMIT_MINS`: triggers logout (safety net)

### Idempotency

Each window uses a `done` flag (called `logoutInProgress` in concept) to ensure:
- The broadcast is sent at most once per window
- `window.close()` and redirect execute at most once
- Receiving a broadcast while already logging out is a no-op

### Guard Against Duplicate Injection

The script sets `window.__carlosLogoutActive = true` at the start. If the script runs a second time (e.g., nested frames), the guard prevents duplicate listeners and heartbeat timers.

## Scenarios

### Manual Logout
1. User clicks logout -> browser loads `/logoutPage`
2. The logout page broadcasts `'logout'` via BroadcastChannel + localStorage
3. All other windows receive signal -> popups close, tabs redirect to login
4. The logout page redirects to `/logout` -> session invalidated -> login page shown

### Inactivity Timeout (Server-Detected)
1. User idle for configured period. Next real request from any window hits LoginFilter.
2. LoginFilter detects `last_request_time` exceeded -> redirects that window to `/logoutPage`
3. Same as manual logout from step 2 onward

### Inactivity Timeout (Heartbeat-Detected)
1. User idle. Heartbeat polls every 60s without moving the timer. Once the limit has passed, `LoginFilter`
   refuses the session but does not end it.
2. The next heartbeat poll, at most a minute later, returns `{"valid": false, "idle": true}`, and its window
   goes to `/logoutPage`
3. Same as manual logout from step 2 onward

A session the container itself has ended answers `{"valid": false}`: that window calls
`logout(true)` -> all windows notified -> popups close, tabs redirect

### Server Restart / Session Destroyed
1. Server restarts. All sessions lost.
2. During restart: heartbeat polls get network errors -> silently ignored (no false logout)
3. Once server is back: next heartbeat returns `{"valid": false}` (old session gone)
4. `broadcastLogout()` fires -> all windows close/redirect

### Prolonged Network Outage
1. Network goes down. Heartbeat polls fail silently.
2. After configured inactivity limit with no successful `{"valid": true}`, client-side safety net fires.
3. `broadcastLogout()` -> all windows close/redirect. Patient data protected.

### Session Already Expired When a Protected Page Is Requested

When the browser sends an invalid session ID, the shared unauthenticated rejection handler
redirects pages to `/index`. This avoids broadcasting a logout or ending a newer sign-in in
another tab. Pages without a session ID and unauthenticated pages with a still-valid ID
retain the `/logoutPage` redirect. Scripts and downloads still receive HTTP 401.

### Session Ended While a Page Was Rendering
1. A logout in another tab (or a browser check's teardown logout) invalidates the session while a
   page of that session is still rendering, for example a slow schedule.
2. The page reads the invalidated session and fails. `errorpage.jsp` hands the failure to
   `SessionEndedDuringRequest`; the schedule's own "no user" guard checks
   `SessionEndedDuringRequest.sessionEnded` the same way.
3. A browser page is sent straight to the sign-in page (`/index`), **not** `/logoutPage`; a script
   or download gets the usual `401` (`UnauthenticatedRejectionResolver.rejectEndedSessionRequest`).
4. Why not `/logoutPage`: it broadcasts a logout to every tab and then POSTs `/logout` with whatever
   session the browser holds by then. If the clinician has already signed in again in another tab,
   that would end the new sign-in. The ended session needs no logout, and the logout that ended it
   has already broadcast.

### Only Popup Windows Open (Main Window Closed)
1. Each popup has the injected listener with its own heartbeat
2. The first popup to detect session loss broadcasts to all others
3. All popups close (`window.close()` works since they were opened via `window.open()`)

## Browser Constraints

- **`window.close()`**: Only works for windows opened via `window.open()` (popups). For tabs opened by the user, the browser ignores `window.close()` and the script falls back to redirecting to the login page after 200ms.
- **BroadcastChannel**: Supported in all modern browsers. Not available in IE11.
- **localStorage `storage` event**: Provides fallback for browsers without BroadcastChannel. The event only fires in *other* windows (not the one that set the value), which is exactly the desired behavior.

## Performance Impact

- Heartbeat interval: 60 seconds per window
- With 10 open windows: ~10 additional requests/minute to the server
- `SessionHeartbeat2Action` is extremely lightweight (no Spring beans, no business logic)
- Comparable to existing `tabAlertsRefresh.jsp` polling already in the application
- Logout script buffering is limited to authenticated or session-establishing HTML responses.
  Anonymous login/error pages, `/library/`, `/share/`, AJAX, JSON, and binary responses avoid
  the 1 MB injection buffer.
- Downstream `reset()` / `resetBuffer()` calls clear any deferred `Content-Length`, so error
  responses generated after a wrapped page cannot inherit stale lengths from the abandoned body.

## Testing

### Quick Verification
1. `make install` - build succeeds with no errors
2. Log in, open multiple windows/tabs
3. Click logout in one window -> verify all others close or redirect

### Inactivity Timeout Test
1. Set `INACTIVITY_LIMIT_MINS=2` in `over_ride_config.properties`
2. Restart server
3. Log in, open multiple windows
4. Wait 2+ minutes without interaction
5. Verify all windows detect expiry and close/redirect

### Server Restart Test
1. Log in, open multiple windows
2. Run `server restart`
3. Once server is back, within 60s all windows should detect loss and redirect

### Exclusion Verification
- Login page (`/index`, usually reached through `/context/`): injected script should NOT appear (no valid session)
- Login failure page (`/loginfailed`): injected script should NOT appear and should not trigger the 1 MB append buffer
- Static assets under `/library/` and `/share/`: no injection and no 1 MB append buffer
- AJAX responses: check browser devtools Network tab -> script not in AJAX responses
- `/logoutPage`: script NOT injected (in exclusion list)
- Heartbeat polling: verify `last_request_time` is NOT reset (check debug logs with `debug-on`)
