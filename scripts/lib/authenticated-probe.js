/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

/**
 * Playwright's APIRequestContext omits Secure cookies on HTTP loopback even when
 * Chromium sends them. Replay only this application's cookies explicitly, with
 * redirects disabled so a refusal probe cannot leak them to another origin.
 */
async function prepareRead(session, target, options, requireSessionCookie) {
  const {allowSecurityErrorRedirect = false, redirectTo = null, allowPost = false, mutatingPost = false, ...requestOptions} = options;
  if(mutatingPost&&(!requireSessionCookie||allowPost!==true||options.method!=='POST'))throw new Error('Mutating probe requires an explicitly enabled authenticated POST');
  const base = session.config.baseUrl;
  const url = new URL(target, base);
  if (url.origin !== base.origin || url.username || url.password) {
    throw new Error('Authenticated probe must stay on the application origin');
  }
  const host = url.hostname.replace(/^\[|\]$/g, '').toLowerCase();
  const loopback = ['localhost', '127.0.0.1', '::1'].includes(host);
  if (!['http:', 'https:'].includes(url.protocol) || (url.protocol === 'http:' && !loopback)) {
    throw new Error('Authenticated probes require HTTPS outside loopback');
  }
  // Shared probes remain read-only unless a caller explicitly enables POST.
  // Mutating POST callers additionally track unacknowledged writes below.
  // Authentication-state probes always remain read-only.
  const postEnabled = requireSessionCookie && allowPost === true;
  if (!(postEnabled ? ['GET', 'HEAD', 'POST'] : ['GET', 'HEAD']).includes(options.method || 'GET')) {
    throw new Error(!requireSessionCookie ? 'Authentication-state probes support only GET and HEAD'
      : postEnabled ? 'Authenticated refusal probes support only GET, HEAD and POST'
        : 'Authenticated refusal probes support only GET and HEAD; POST requires explicit allowPost: true');
  }
  const now = Date.now() / 1000;
  const browserCookies=await session.context.cookies();
  function cookiesFor(destination) {
    return browserCookies.filter(cookie => {
      const domain = cookie.domain.toLowerCase(),host=destination.hostname.toLowerCase();
      const domainMatches = domain.startsWith('.') ? host === domain.slice(1) || host.endsWith(domain) : host === domain;
      const path = cookie.path || '/';
      const pathMatches = destination.pathname === path || (destination.pathname.startsWith(path)
        && (path.endsWith('/') || destination.pathname[path.length] === '/'));
      return domainMatches && pathMatches && (cookie.expires === -1 || cookie.expires > now);
    }).sort((a,b)=>(b.path||'/').length-(a.path||'/').length);
  }
  const cookieHeader=destination=>{
    const cookies=cookiesFor(destination);
    if(requireSessionCookie&&!cookies.some(cookie=>cookie.name==='JSESSIONID'&&cookie.value))throw new Error('Authenticated probe requires an application session cookie');
    return cookies.map(cookie=>`${cookie.name}=${cookie.value}`).join('; ');
  };
  const targetCookie=cookieHeader(url);
  return {base,url,cookieHeader,
    allowedRedirects:[...(allowSecurityErrorRedirect?['/securityError','/noRights.html']:[]),...(redirectTo?[redirectTo]:[])],requestOptions,
    headers:{...Object.fromEntries(Object.entries(options.headers||{}).filter(([name])=>name.toLowerCase()!=='cookie')),
      ...(targetCookie?{Cookie:targetCookie}:{})}};
}

/** Authentication protocol assertions may deliberately precede login or facility selection. */
async function authenticationStateProbe(session,target,options={}) {
  const {url,headers,requestOptions}=await prepareRead(session,target,options,false);
  return session.context.request.fetch(url.href,{...requestOptions,headers,maxRedirects:0,failOnStatusCode:false});
}

async function authenticatedProbe(session,target,options={}) {
  const {base,url,cookieHeader,allowedRedirects,requestOptions,headers}=await prepareRead(session,target,options,true);
  // A retained cookie is not proof of a live server-side session. The method
  // guard can answer 405 even after logout or a service restart. Verify the
  // actual session immediately before EACH probe using this same transport.
  const heartbeat=new URL(base.pathname.replace(/\/$/,'')+'/status/SessionHeartbeat',base);
  const proof=await session.context.request.fetch(heartbeat.href,{
    method:'GET',headers:{Accept:'application/json',Cookie:cookieHeader(heartbeat)},maxRedirects:0,failOnStatusCode:false,
    ...(requestOptions.timeout===undefined?{}:{timeout:requestOptions.timeout}),
  });
  try {
    if(proof.status()!==200||(await proof.json()).valid!==true)throw new Error('Authenticated probe session is invalid; refusal evidence is inconclusive');
  } finally {await proof.dispose();}
  if (options.method === 'POST') {
    // The patient-lock print probe needs a genuine authenticated POST. Fetch
    // this session's master token instead of mistaking CSRFGuard's rejection
    // for the patient authorization check the caller means to exercise.
    const tokenUrl = new URL(base.pathname.replace(/\/$/, '') + '/csrfguard', base);
    const tokenResponse = await session.context.request.fetch(tokenUrl.href, {
      method: 'GET', headers: { Cookie: cookieHeader(tokenUrl), Accept: 'text/javascript' },
      maxRedirects: 0, failOnStatusCode: false,
      ...(requestOptions.timeout === undefined ? {} : { timeout: requestOptions.timeout }),
    });
    try {
      if (tokenResponse.status() !== 200) throw new Error('Authenticated POST probe could not fetch its CSRF token');
      const match = /masterTokenValue\s*=\s*["']([^"'\r\n]+)["']/.exec(await tokenResponse.text());
      if (!match) throw new Error('Authenticated POST probe received no CSRF master token');
      for (const name of Object.keys(headers)) {
        if (['csrf-token', 'x-requested-with'].includes(name.toLowerCase())) delete headers[name];
      }
      headers['X-Requested-With'] = 'XMLHttpRequest';
      headers['CSRF-TOKEN'] = match[1];
    } finally { await tokenResponse.dispose(); }
  }
  // Only the final request can mutate. Failed heartbeat/token preflights must
  // not falsely retain fixtures. A lost write acknowledgement must retain them.
  const operation=(async()=>{
    try {return await session.context.request.fetch(url.href, {
      ...requestOptions,headers,maxRedirects:0,failOnStatusCode:false,
    });} catch(error) {
      if(options.mutatingPost)require('./uncertain-server-writes').retainFixtures(session.context);
      throw error;
    }
  })();
  if(options.mutatingPost)require('./uncertain-server-writes').trackWrite(session.context,operation);
  const response=await operation;
  // Even no-write/include assertions must not accept a logged-out redirect.
  const status = response.status();
  if (status >= 300 && status < 400) {
    // A few least-privilege preconditions deliberately inspect the application's
    // security-error redirects, and a write leads to the page that the caller names
    // in redirectTo. Accept only these exact local routes; a login redirect must
    // still fail even in those callers.
    const location = response.headers?.().location;
    if (allowedRedirects.length && location) {
      const destination = new URL(location, url);
      if (destination.origin === base.origin && !destination.username && !destination.password
          && allowedRedirects.some(path=>destination.pathname===base.pathname.replace(/\/$/,'')+path)) return response;
    }
    throw new Error(`Authenticated probe redirected for ${options.method || 'GET'} ${url.pathname} `
      + `(HTTP ${status}); session/refusal evidence is inconclusive`);
  }
  return response;
}

module.exports = { authenticatedProbe, authenticationStateProbe };
