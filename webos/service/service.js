/* Passes the provider's lists on to the app. LG's browser may refuse them itself, because providers rarely
 * allow requests from web pages (CORS). Only reachable on the TV itself, and only with a key made at each start.
 * Old syntax on purpose: this runs on the Node.js of the TV (0.12 or later). */
var http = require('http');
var https = require('https');
var url = require('url');
var crypto = require('crypto');
var Service = require('webos-service');

var service = new Service('app.parabol.tv.service');
var key = crypto.randomBytes(24).toString('hex');
var server = null;

function pass(target, res, redirects) {
  var o = url.parse(target);
  if (o.protocol !== 'http:' && o.protocol !== 'https:') { res.writeHead(400); res.end(); return; }
  var options = { hostname: o.hostname, port: o.port, path: o.path, auth: o.auth, headers: { 'User-Agent': 'Parabol', Accept: '*/*' } };
  var req = (o.protocol === 'https:' ? https : http).get(options, function (from) {
    if (from.statusCode >= 300 && from.statusCode < 400 && from.headers.location && redirects > 0) {
      from.resume();
      pass(url.resolve(target, from.headers.location), res, redirects - 1);
      return;
    }
    var headers = { 'Content-Type': from.headers['content-type'] || 'application/octet-stream' };
    if (from.headers['content-encoding']) headers['Content-Encoding'] = from.headers['content-encoding'];
    res.writeHead(from.statusCode, headers);
    from.pipe(res);
    from.on('error', function () { res.destroy(); });
    from.on('aborted', function () { res.destroy(); });
  });
  req.setTimeout(60000, function () { req.abort(); });
  req.on('error', function () { if (res.headersSent) res.destroy(); else { res.writeHead(502); res.end(); } });
  res.on('close', function () { req.abort(); });
}

function start(done) {
  if (server) { done(); return; }
  server = http.createServer(function (req, res) {
    var q = url.parse(req.url, true).query;
    res.setHeader('Access-Control-Allow-Origin', '*');
    if (req.method !== 'GET' || q.key !== key || !q.url) { res.writeHead(403); res.end(); return; }
    pass(q.url, res, 5);
  });
  server.listen(0, '127.0.0.1', done);
}

service.register('start', function (message) {
  // Without this the TV stops the service after a few seconds.
  if (service.activityManager && !service.keep) service.activityManager.create('parabol', function (activity) { service.keep = activity; });
  start(function () { message.respond({ returnValue: true, base: 'http://127.0.0.1:' + server.address().port + '/?key=' + key + '&url=' }); });
});
