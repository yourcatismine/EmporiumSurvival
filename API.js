#!/usr/bin/env node
// Simple HTTP test client for the Emporium Link API
// Usage:
//   node API.js [host] [port] [code] [--wait|-w]
// Examples:
//   node API.js                (defaults to 127.0.0.1:27510)
//   node API.js localhost 27510
//   node API.js localhost 27510 ABC123 --wait

const http = require('http');
const https = require('https');
const { URL } = require('url');

const host = process.argv[2] || '208.84.103.77';
const port = process.argv[3] || '28011';
const possibleCode = process.argv[4] && !process.argv[4].startsWith('-') ? process.argv[4] : null;
const waitFlag = process.argv.includes('--wait') || process.argv.includes('-w');

let url = `http://${host}:${port}/emporium/link/generate`;
if (possibleCode) {
    url += `?code=${encodeURIComponent(possibleCode)}`;
    if (waitFlag) url += `&wait=1`;
} else if (waitFlag) {
    url += `?wait=1`;
}

console.log('Requesting:', url);

function requestUrl(urlStr) {
    return new Promise((resolve, reject) => {
        try {
            const u = new URL(urlStr);
            const lib = u.protocol === 'https:' ? https : http;
            const opts = { method: 'GET', timeout: 10000, headers: { 'User-Agent': 'Emporium-API-Test/1.0' } };
            const req = lib.request(u, opts, (res) => {
                let data = '';
                res.setEncoding('utf8');
                res.on('data', chunk => data += chunk);
                res.on('end', () => resolve({ status: res.statusCode, headers: res.headers, body: data }));
            });
            req.on('error', err => reject(err));
            req.on('timeout', () => { req.destroy(new Error('timeout')); });
            req.end();
        } catch (err) { reject(err); }
    });
}

(async function main() {
    try {
        const res = await requestUrl(url);
        console.log('Status:', res.status);
        console.log('Headers:', JSON.stringify(res.headers));
        console.log('Body:', res.body);
    } catch (err) {
        console.error('Request failed:', err && err.code ? err.code : err.message);
        console.error(err.stack || err);
    }
})();
