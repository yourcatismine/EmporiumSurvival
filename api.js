const puppeteer = require('puppeteer-extra');
const StealthPlugin = require('puppeteer-extra-plugin-stealth');
const axios = require('axios');

puppeteer.use(StealthPlugin());

// --- CONFIGURATION ---
const CONFIG = {
    WEBHOOK_URL: 'https://discord.com/api/webhooks/1450548633954160850/jKhY_3xmqTKLGTVT8SR1AbwAcCeRcUxoC-Xfct9VtzvuXF4omMFa_r3MnlQW1hZrd0KO',
    TIKTOK_USER: 'hwphh',
    CHECK_INTERVAL: 60 * 1000,

    // SET THIS TO TRUE TO TEST YOUR WEBHOOK
    // It will send a notification for the first video it finds immediately.
    TEST_MODE: true
};

let knownVideoIds = new Set();
let isFirstRun = true;

async function checkTikTok() {
    console.log(`\n[${new Date().toLocaleTimeString()}] Checking TikTok for @${CONFIG.TIKTOK_USER}...`);

    let browser;
    try {
        browser = await puppeteer.launch({
            headless: "new",
            args: ['--no-sandbox', '--disable-setuid-sandbox', '--disable-dev-shm-usage']
        });

        const page = await browser.newPage();

        // Use a real User-Agent to trick TikTok into thinking we are a real Chrome user
        await page.setUserAgent('Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/114.0.0.0 Safari/537.36');

        // Disable caching so we always get fresh data
        await page.setCacheEnabled(false);

        await page.goto(`https://www.tiktok.com/@${CONFIG.TIKTOK_USER}`, {
            waitUntil: 'networkidle2',
        });

        // Scrape the top 6 videos
        const recentVideos = await page.evaluate(() => {
            const elements = document.querySelectorAll('[data-e2e="user-post-item"] a');
            return Array.from(elements).slice(0, 6).map(el => ({
                link: el.href,
                id: el.href.split('/').pop()
            }));
        });

        if (recentVideos.length === 0) {
            console.log("❌ ERROR: No videos found. TikTok might be blocking this IP or selectors changed.");
            return;
        }

        // DEBUG: Print what we found
        console.log(`Found ${recentVideos.length} videos. Top ID: ${recentVideos[0].id}`);

        if (isFirstRun) {
            console.log(`⚠️ First Run. Memorizing ${recentVideos.length} videos...`);
            recentVideos.forEach(v => knownVideoIds.add(v.id));

            // IF TEST MODE IS ON: Send notification for the newest video immediately
            if (CONFIG.TEST_MODE) {
                console.log("🔔 TEST MODE ON: Sending test notification for the latest video...");
                await sendWebhook(recentVideos[0].link, true);
            }

            isFirstRun = false;
        } else {
            // Normal Check Loop
            let newVideosFound = 0;
            for (const video of recentVideos) {
                if (!knownVideoIds.has(video.id)) {
                    console.log(`🚨 DETECTED NEW VIDEO: ${video.id}`);
                    await sendWebhook(video.link, false);
                    knownVideoIds.add(video.id);
                    newVideosFound++;
                }
            }

            if (newVideosFound === 0) {
                console.log("✅ No changes detected.");
            }
        }

    } catch (error) {
        console.error("❌ Scraping Error:", error.message);
    } finally {
        if (browser) await browser.close();
    }
}

async function sendWebhook(link, isTest) {
    try {
        const message = isTest
            ? `🧪 **TEST SNIPE** (Bot Started)\nChecking if this works: ${link}`
            : `@everyone **NEW TIKTOK UPLOAD!** 🎵\n${link}`;

        await axios.post(CONFIG.WEBHOOK_URL, {
            content: message,
            username: "TikTok Sniper",
            avatar_url: "https://cdn4.iconfinder.com/data/icons/social-media-flat-7/64/Social-media_Tiktok-512.png"
        });
        console.log("📨 Webhook sent successfully.");
    } catch (err) {
        console.error("❌ Failed to send webhook:", err.message);
    }
}

console.log("Sniper started...");
checkTikTok();
setInterval(checkTikTok, CONFIG.CHECK_INTERVAL);