// Only signed-in NearMeet users may call the AI endpoints, so nobody else can spend the API credits.
// The app sends its Firebase ID token; verifying it needs only the project ID (Google's public keys
// are fetched automatically), so no service-account file is required.
const { initializeApp } = require('firebase-admin/app');
const { getAuth } = require('firebase-admin/auth');

const PROJECT_ID = process.env.FIREBASE_PROJECT_ID || 'nearmeet-9882b';
initializeApp({ projectId: PROJECT_ID });

async function requireFirebaseUser(req, res, next) {
  const header = req.get('authorization') || '';
  const token = header.startsWith('Bearer ') ? header.slice(7) : null;
  if (!token) return res.status(401).json({ code: 'unauthenticated', message: 'Sign in first.' });
  try {
    req.user = await getAuth().verifyIdToken(token);
    return next();
  } catch {
    return res.status(401).json({ code: 'unauthenticated', message: 'Your session has expired. Sign in again.' });
  }
}

// Simple per-user limit (in memory, so it resets when the server restarts). Plenty for a portfolio
// app; it stops one account from burning through the API budget.
const WINDOW_MS = 60 * 60 * 1000;
const MAX_PER_WINDOW = Number(process.env.AI_REQUESTS_PER_HOUR || 30);
const usage = new Map(); // uid -> timestamps of recent requests

function rateLimitPerUser(req, res, next) {
  const now = Date.now();
  const recent = (usage.get(req.user.uid) || []).filter((t) => now - t < WINDOW_MS);
  if (recent.length >= MAX_PER_WINDOW) {
    return res.status(429).json({ code: 'rate_limited', message: 'AI limit reached. Try again in a little while.' });
  }
  recent.push(now);
  usage.set(req.user.uid, recent);
  return next();
}

module.exports = { requireFirebaseUser, rateLimitPerUser, PROJECT_ID };
