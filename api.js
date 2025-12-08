// Simple API smoke test for EmporiumSurvival HTTP endpoints.
// Uses only built-in Node.js modules.

const http = require('http');

// Configurable via env or inline defaults.
const HOST = process.env.ES_HOST || 'nl-01.freezehost.pro';
const PORT = parseInt(process.env.ES_PORT || '11566', 10); // matches settings.link-api.port
const TOKEN = process.env.ES_TOKEN || '475bf8fa0bd04e3f94610458e0bbf80762ce6f656ea24b11981851976d0c21b6';     // matches settings.lagclear.api.token

// Endpoint to hit. Default is the lagclear log API.
const PATH = process.env.ES_PATH || `/emporium/survival/listen?token=${encodeURIComponent(TOKEN)}`;
// How often to poll (ms). Default 30s.
const INTERVAL_MS = parseInt(process.env.ES_INTERVAL_MS || '5000', 10);

function runOnce() {
    const options = {
        hostname: HOST,
        port: PORT,
        path: PATH,
        method: 'GET',
        headers: {
            'X-API-Token': TOKEN,
            'Accept': 'application/json'
        },
        timeout: 5000
    };

    const req = http.request(options, (res) => {
        let data = '';
        res.on('data', (chunk) => { data += chunk; });
        res.on('end', () => {
            console.log(`Status: ${res.statusCode}`);
            console.log('Headers:', res.headers);
            try {
                const parsed = JSON.parse(data);
                console.log('Body (parsed):', JSON.stringify(parsed, null, 2));
            } catch (err) {
                console.log('Body (raw):', data);
                console.error('Failed to parse JSON:', err.message);
            }
        });
    });

    req.on('error', (err) => {
        console.error('Request error:', err.message);
    });

    req.on('timeout', () => {
        req.destroy(new Error('Request timed out'));
    });

    req.end();
}

function loop() {
    runOnce();
    setTimeout(loop, INTERVAL_MS);
}

loop();
