'use strict';
const http = require('node:http'), fs = require('node:fs'), path = require('node:path');
const H = __dirname;
const body = fs.readFileSync(path.join(H, 'form-body.html'), 'utf8');
const sim = fs.readFileSync(path.join(H, 'rbr-sim.js'), 'utf8');
const report = fs.readFileSync(path.join(H, 'report.js'), 'utf8');
const log = [];
const CSS = 'body{font:13px system-ui,sans-serif;margin:8px}.panel{border:2px solid #c33;background:#fee;padding:6px;margin:4px 0}td.period-active{background:#dfd}#results table{border-collapse:collapse;margin-top:8px;width:100%}#results td{border:1px solid #ccc;padding:2px 4px;vertical-align:top}tr.ok td:first-child{color:#080;font-weight:bold}tr.bad td:first-child{color:#c00;font-weight:bold}tr.bad{background:#fff0f0}input{width:40px}';
function page(variant) {
  const head = [
    '<script>window.__errors=[];window.addEventListener("error",function(e){if(e.target&&e.target.src){window.__errors.push("404 / load failed: "+e.target.getAttribute("src"));}else{window.__errors.push(e.message);}},true);</script>',
    // CARLOS eForm page head scripts are inserted ahead of the form's own (efmshowform_data.jsp).
    '<script src="/carlos/library/jquery/jquery-3.7.1.min.js"></script>',
    '<script src="/carlos/library/jquery/jquery-ui-1.14.2.min.js"></script>',
    '<script src="/carlos/js/jquery.are-you-sure.js"></script>',
  ];
  if (variant === 'before') {
    head.push('<script src="../js/jquery-1.9.1.min.js"></script>', '<script src="../share/javascript/prototype.js"></script>');
  } else if (variant === 'after') {
    // Exactly what EForm.setContextPath("/carlos") emits on the PR branch for those two tags.
    head.push('<script src="/carlos/eform/displayImage?imagefile=jquery-1.12.0.min.js"></script>', '<script src="/carlos/share/javascript/prototype-compat.js?legacyEform=1"></script>');
  }
  if (variant === 'encounter') {
    return '<!doctype html><html><head><style>' + CSS + '</style>' + head.slice(0, 2).join('') +
      '<script src="/carlos/share/javascript/prototype-compat.js"></script></head><body><div id="hdr">CARLOS encounter-style page (shim loaded <i>without</i> legacyEform=1)</div><div id="results"></div><script>' +
      'document.getElementById("results").innerHTML="<table><tr class=\\""+(window.$===window.jQuery?"ok":"bad")+"\\"><td>"+(window.$===window.jQuery?"\\u2714":"\\u2718")+"</td><td>$ stays jQuery on CARLOS pages</td><td>"+(window.$&&window.$.fn?"jQuery "+$.fn.jquery:"replaced")+"</td></tr><tr class=\\""+(typeof $$==="function"?"ok":"bad")+"\\"><td>\\u2714</td><td>$$ / Element helpers available</td><td>"+typeof $$+"</td></tr></table>";' +
      '</script></body></html>';
  }
  head.push('<script>' + sim + '</script>');
  return '<!doctype html><html><head><meta charset="utf-8"><style>' + CSS + '</style>' + head.join('\n') + '</head><body>' + body +
    '<div id="results"><i>running…</i></div><script>' + report + '</script>' +
    '<script>window.addEventListener("load",function(){try{start()}catch(e){window.__errors.push("start(): "+e.message)}try{signAndSave()}catch(e){window.__errors.push("signAndSave(): "+e.message)}setTimeout(function(){window.__report();window.__done=true},700)});</script></body></html>';
}
http.createServer((req, res) => {
  const u = new URL(req.url, 'http://x');
  const variant = u.searchParams.get('v');
  const web = path.join(H, variant === 'before' ? 'web-main' : 'web-pr');
  const send = (code, type, data) => { log.push(code + ' ' + req.method + ' ' + req.url); res.writeHead(code, { 'Content-Type': type }); res.end(data); };
  if (u.pathname === '/') return send(200, 'text/html', fs.readFileSync(path.join(H, 'index.html')));
  if (u.pathname === '/carlos/eform/efmshowform_data') return send(200, 'text/html', page(variant));
  if (u.pathname === '/carlos/eform/mockSave') return send(200, 'text/plain', 'saved');
  if (u.pathname === '/carlos/eform/displayImage' && u.searchParams.get('imagefile') === 'jquery-1.12.0.min.js') {
    // EFormAssetDeployer.deployJqueryWithCompat: jQuery 3.7.1 + jquery-compat.js under the legacy name.
    return send(200, 'text/javascript', fs.readFileSync(path.join(web, 'library/jquery/jquery-3.7.1.min.js'), 'utf8') + '\n' + fs.readFileSync(path.join(web, 'library/jquery/jquery-compat.js'), 'utf8'));
  }
  if (u.pathname.startsWith('/carlos/')) {
    const f = path.join(web, u.pathname.slice('/carlos/'.length));
    if (f.startsWith(web) && fs.existsSync(f) && fs.statSync(f).isFile()) return send(200, 'text/javascript', fs.readFileSync(f));
  }
  if (u.pathname === '/log') return send(200, 'text/plain', log.join('\n'));
  send(404, 'text/plain', 'not found');
}).listen(8765, () => console.log('listening'));
