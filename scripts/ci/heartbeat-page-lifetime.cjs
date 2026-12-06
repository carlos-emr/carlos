'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const { spawn } = require('node:child_process');

const mode = process.argv[2];
assert(['old', 'fixed', 'unrelated'].includes(mode));
const entry = path.join(process.env.BROWSER_FIXTURES, mode === 'old' ? 'old' : 'fixed',
                        'scripts', 'application-health-playwright-checks.js');
const rendered = fs.readFileSync(process.env.RENDERED_HEARTBEAT, 'utf8');
const documents = [];
const polls = new Map();
const extra = [];
const held = new Set();
let unrelated = 0;

function send(res, type, body) {
  res.writeHead(200, {'content-type': type, 'cache-control': 'no-store'});
  res.end(body);
}
const server = http.createServer((req,res) => {
  const url = new URL(req.url, 'http://127.0.0.1');
  if (url.pathname === '/carlos/status/SessionHeartbeat') {
    const id = Number(req.headers['x-fixture-document']);
    assert(Number.isSafeInteger(id) && id >= 1);
    const calls = (polls.get(id) || 0) + 1;
    polls.set(id, calls);
    if (id === 2 && calls > 1) {
      const event = {document: id, afterFaultOpened: documents.length >= 3, abortedBeforeReply: false};
      extra.push(event);
      held.add(res);
      res.on('close', () => {event.abortedBeforeReply = !res.writableEnded; held.delete(res);});
      setTimeout(() => {if (!res.destroyed) send(res,'application/json','{"valid":true}');}, 100);
      return;
    }
    if (id === 3) {
      setTimeout(() => send(res, 'application/json','{"valid":true}'), 50);
      return;
    }
    send(res, 'application/json','{"valid":true}');
    return;
  }
  if (url.pathname === '/carlos/fixture-live-failure') {
    unrelated++;
    req.socket.destroy();
    return;
  }
  if (url.pathname === '/carlos/fixture-session') {
    res.writeHead(303, {'location':'/carlos/fixture-home', 'set-cookie':'lifetime_fixture=1; Path=/carlos; SameSite=Strict'});
    res.end();
    return;
  }
  if (!(req.headers.cookie || '').includes('lifetime_fixture=1')) {
    send(res,'text/html','<p>Fixture login</p><form action="/carlos/fixture-session" method="post"><input id="username"><input id="password" type="password"><input id="pin"><button type="submit">Sign in</button></form>');
    return;
  }
  if (url.pathname === '/carlos/provider/providercontrol') {
    const id = documents.push(true);
    // This tag lets the loopback server identify the issuing document without changing the poll timing.
    const tag = '<script>const originalFetch=window.fetch;window.fetch=function(input,options){const u=new URL(input,location.href);if(u.pathname==="/carlos/status/SessionHeartbeat"){options={...options,headers:{...options?.headers,"X-Fixture-Document":"'+id+'"}};}return originalFetch.call(this,input,options);};</script>';
    const failure = mode === 'unrelated' && id === 2
      ? '<script>fetch("/carlos/fixture-live-failure").catch(function(){});</script>' : '';
    send(res,'text/html','<!doctype html><p>Schedule fixture</p>'+tag+rendered+failure);
    return;
  }
  send(res,'text/html','<p>Fixture home. Schedule, Tickler, Consultations, Report and Incoming Docs.</p>');
});

async function run() {
  await new Promise(resolve => server.listen(0,'127.0.0.1',resolve));
  const env = {...process.env, BASE_URL:'http://127.0.0.1:'+server.address().port+'/carlos',
               CHROME_PATH:process.env.CHROME_PATH||'/usr/bin/chromium',
               TEST_USER:'fixture', TEST_PASSWORD:'fixture', TEST_PIN:'1111'};
  const child = spawn(process.execPath,[entry],{env,stdio:['ignore','pipe','pipe']});
  const timeout = setTimeout(() => child.kill('SIGTERM'), 85000);
  let output = '';
  for (const stream of [child.stdout,child.stderr]) {
    stream.on('data', chunk => { if (output.length < 800000) output+=chunk.toString(); });
  }
  let code;
  try {
    code = await new Promise((resolve,reject) => {child.on('error',reject);child.on('close',resolve);});
  } finally { clearTimeout(timeout); }
  const receipt = {mode,code,positiveDocumentPolls:polls.get(2)||0,faultRecoveryPolls:polls.get(3)||0,
                   extraPolls:extra.length,extraAfterFaultOpened:extra.filter(e=>e.afterFaultOpened).length,
                   abortedBeforeReply:extra.filter(e=>e.abortedBeforeReply).length, liveFaultRequests:unrelated,
                   passed:/PASS application health routes rendered/.test(output),
                   strictFetchFailed:/\[schedule-heartbeat\] fetch request failed/.test(output),
                   livePollTimedOut: /page\.waitForResponse: Timeout/.test(output) && /at checkLiveHeartbeatWarning/.test(output),
                   unrelatedRecorded: /\/fixture-live-failure/.test(output) && /net::ERR_(?:EMPTY_RESPONSE|CONNECTION_RESET)/.test(output)};
  if (code!==0) console.log('ENTRY_DIAGNOSTIC',JSON.stringify(output.split('\n').filter(s=>/^(Error:|TimeoutError:|FAIL |  \"(?:type|resourceType|errorText)\")/.test(s)).slice(0,5)));
  console.log('PAGE_LIFETIME',JSON.stringify(receipt));
  if (!documents.length || !polls.get(2) || !polls.get(3)) {
    // Only fixture infrastructure diagnoses appear here. No remote application or patient data is used.
    const explanation=output.split('\n').filter(s=>/Cannot find module|^Error:|TimeoutError:|^FAIL /.test(s)).slice(0,4);
    console.error('Fixture setup:',JSON.stringify(explanation));
  }
  assert(polls.get(2)>=1, 'the reloaded document must poll');
  if (mode==='old') {
    assert(extra.some(e=>e.afterFaultOpened), 'the prior page must issue a real poll during the fault check');
    assert(code===0 || receipt.strictFetchFailed || receipt.livePollTimedOut, 'unexpected failure in the old control');
  } else {
    assert(polls.get(3)>=1,'the live fault page must recover');
    assert.equal(extra.length,0,'the closed reload page issued another poll');
    if (mode==='fixed') {assert.equal(code,0);assert(receipt.passed);}
    else {assert(unrelated>0);assert.notEqual(code,0);assert(receipt.unrelatedRecorded);}
  }
}
run().catch(error=>{console.error(error.message);process.exitCode=1;}).finally(async()=>{
  for (const res of held) res.destroy();
  server.closeAllConnections();
  await new Promise(resolve=>server.close(resolve));
});





