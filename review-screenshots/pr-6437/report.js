// Runs last: renders a visible result table into the page.
window.__report = function () {
  function row(name, ok, detail) { return '<tr class="' + (ok ? 'ok' : 'bad') + '"><td>' + (ok ? '✔' : '✘') + '</td><td>' + name + '</td><td>' + (detail || '') + '</td></tr>'; }
  var rp = document.getElementById('resourcesPanel'), gp = document.getElementById('guidePanel');
  var dollarIsProto = typeof window.$ === 'function' && !window.$.fn;
  var rows = '';
  rows += row('Script errors on load', window.__errors.length === 0, window.__errors.length ? window.__errors.map(function (e) { return e.replace(/</g, '&lt;'); }).join('<br>') : 'none');
  rows += row('start() ran', !!window.__started);
  rows += row('Resource + guide panels hidden on load', rp && getComputedStyle(rp).display === 'none' && getComputedStyle(gp).display === 'none');
  rows += row("$ is Prototype-style (form's $('id') works)", dollarIsProto, typeof window.$ === 'undefined' ? '$ undefined' : (window.$.fn ? '$ is jQuery ' + window.$.fn.jquery : 'shim'));
  rows += row("$$('.1w') digit-leading class", !!document.querySelector('td.period-active'));
  rows += row('next().next() label lookup', window.__labelViaNext === 'Smoking in home', String(window.__labelViaNext));
  rows += row('Sign &amp; Save: .success()', window.__saveSuccess === 'saved', String(window.__saveSuccess));
  rows += row('Sign &amp; Save: .complete(jqXHR, status)', !!window.__completeArgs && window.__completeArgs[0] === 'number' && window.__completeArgs[1] === 'success', JSON.stringify(window.__completeArgs));
  rows += row("CARLOS chrome still uses jQuery(...)", typeof window.jQuery === 'function' && jQuery('#hdr').length === 1, window.jQuery ? 'jQuery ' + jQuery.fn.jquery : 'missing');
  document.getElementById('results').innerHTML = '<table>' + rows + '</table>';
};
