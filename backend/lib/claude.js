// Thin wrapper around the Claude API for NearMeet's AI features.
//
// Every call asks for JSON that matches a Zod schema (structured outputs), so the app never has to
// parse free-form text. The model and effort are configurable from .env.
const Anthropic = require('@anthropic-ai/sdk');
const { zodOutputFormat } = require('@anthropic-ai/sdk/helpers/zod');

const API_KEY = process.env.ANTHROPIC_API_KEY || process.env.CLAUDE_API_KEY || '';

// Default: Claude Opus 5.5. For short descriptions and matching, Claude Haiku 5.5
// (CLAUDE_MODEL=claude-haiku-5-5) is ~40x cheaper per token and usually plenty.
const MODEL = process.env.CLAUDE_MODEL || 'claude-opus-5-5';
// These are short, simple tasks: low effort keeps them fast and cheap.
const EFFORT = process.env.CLAUDE_EFFORT || 'low';

// Opus 5.5 / Sonnet 5.5 / Fable can re-run a request on another model if a safety
// classifier declines it. Haiku has no server-side fallback.
const SUPPORTS_FALLBACK = /^claude-(opus-5|sonnet-5-5|fable)/.test(MODEL);

const client = API_KEY ? new Anthropic({ apiKey: API_KEY, timeout: 60_000, maxRetries: 2 }) : null;

class AiNotConfiguredError extends Error {}
class AiRefusalError extends Error {}

function isConfigured() {
  return client !== null;
}

/**
 * Sends one request and returns the parsed object matching `schema`.
 * Throws AiNotConfiguredError, AiRefusalError, Anthropic.APIError, or a ZodError.
 */
async function generateJson({ system, user, schema, maxTokens = 16000 }) {
  if (!client) throw new AiNotConfiguredError('ANTHROPIC_API_KEY is not set');

  const params = {
    model: MODEL,
    max_tokens: maxTokens,
    system,
    messages: [{ role: 'user', content: user }],
    output_config: { effort: EFFORT, format: zodOutputFormat(schema) },
  };

  const response = SUPPORTS_FALLBACK
    ? await client.beta.messages.create({
        ...params,
        betas: ['server-side-fallback-2026-07-01'],
        fallbacks: 'default',
      })
    : await client.messages.create(params);

  if (response.stop_reason === 'refusal') {
    throw new AiRefusalError(response.stop_details?.explanation || 'The request was declined.');
  }
  if (response.stop_reason === 'max_tokens') {
    throw new Error('Response was cut off (max_tokens).');
  }

  const text = response.content
    .filter((block) => block.type === 'text')
    .map((block) => block.text)
    .join('');
  return schema.parse(JSON.parse(text));
}

module.exports = { generateJson, isConfigured, AiNotConfiguredError, AiRefusalError, MODEL, Anthropic };
