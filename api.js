// Example script to request a link code from the plugin's API on port 25185.
// Run with: node api.js
// This uses long-poll (?wait=1) so it will hold the HTTP connection
// until a player redeems the code (or 60s timeout from the server).

const http = require('http');

const HOST = 'sg-sgp02.altr.cc';
const PORT = 25185;

function request(path, label) {
    const url = `http://${HOST}:${PORT}${path}`;
    console.log(`\n[${label}] GET`, url);

    http.get(url, (res) => {
        const { statusCode } = res;
        let data = '';

        res.on('data', (chunk) => {
            data += chunk.toString('utf8');
        });

        res.on('end', () => {
            console.log(`[${label}] Status:`, statusCode);
            try {
                const json = JSON.parse(data);
                console.log(`[${label}] JSON:`, json);
            } catch (err) {
                console.log(`[${label}] Raw:`, data);
            }
        });
    }).on('error', (err) => {
        console.error(`[${label}] Failed:`, err.message);
    });
}

// Step 1: generate code quickly (no wait)
function generateThenWait() {
    const generatePath = '/emporium/link/generate';
    const waitBase = '/emporium/link/generate?wait=1&code=';

    const url = `http://${HOST}:${PORT}${generatePath}`;
    console.log('\n[generate] GET', url);

    http.get(url, (res) => {
        let data = '';
        res.on('data', (chunk) => { data += chunk.toString('utf8'); });
        res.on('end', () => {
            let code;
            try {
                const json = JSON.parse(data);
                code = json.code;
                console.log('[generate] Status:', res.statusCode, 'Code:', code, 'expires_in:', json.expires_in);
            } catch (err) {
                console.log('[generate] Raw:', data);
                return;
            }
            if (!code) {
                console.log('[generate] No code returned.');
                return;
            }
            // Step 2: wait on that exact code
            request(`${waitBase}${encodeURIComponent(code)}`, 'wait');
        });
    }).on('error', (err) => {
        console.error('[generate] Failed:', err.message);
    });
}

generateThenWait();
