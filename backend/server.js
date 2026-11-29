// NearMeet AI server: a small Express app the Android client calls for Claude-powered features.
// All app data lives in Firebase; this server only adds AI on top and never stores anything.
require('dotenv').config({ quiet: true });

const express = require('express');
const { router: aiRouter, aiErrorHandler, isConfigured } = require('./routes/ai');
const { MODEL } = require('./lib/claude');
const { PROJECT_ID } = require('./lib/auth');

const app = express();
app.disable('x-powered-by');
app.use(express.json({ limit: '100kb' }));

// Health check (no auth): lets you confirm the server is up and whether a key is configured.
app.get('/health', (req, res) => {
  res.json({ ok: true, ai: isConfigured() ? 'ready' : 'missing ANTHROPIC_API_KEY' });
});

app.use('/ai', aiRouter);
app.use('/ai', aiErrorHandler);

app.use((req, res) => res.status(404).json({ code: 'not_found', message: 'Not found' }));

const PORT = Number(process.env.PORT) || 5000;
app.listen(PORT, () => {
  console.log(`NearMeet AI server on http://localhost:${PORT} (Firebase project: ${PROJECT_ID})`);
  console.log(isConfigured()
    ? `Claude ready (model: ${MODEL}).`
    : 'No ANTHROPIC_API_KEY set: AI endpoints will answer 503 "ai_not_configured" until you add one to backend/.env.');
});
