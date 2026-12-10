/**
 * config.ts — Sanaa Live Commerce service configuration.
 * 
 * Defaults are tuned for the Uganda/Democratic Republic of Congo deployment context.
 * Secrets (Bearer tokens, KMS keys, database URLs) MUST be provided through
 * environment variables at runtime; never commit credentials.
 */

const env = process.env;

// Configuration with runtime validation
export const config = {
  // Server
  port: Number(env.PORT) || 3000,

  // Tenant & region
  tenant: env.TENANT_ID || "uganda-default",
  region: env.REGION || "africa",
  timezone: env.TIMEZONE || "Africa/Kampala",

  // Live session scheduling
  defaultLiveStartHour: Number(env.DEFAULT_LIVE_START_HOUR) || 20, // 20:00 local
  defaultLiveDurationMinutes: Number(env.DEFAULT_LIVE_DURATION_MINUTES) || 240, // 4h max
  preparationLeadMinutes: Number(env.PREPARATION_LEAD_MINUTES) || 60, // reserve at -60 min
  preCheckLeadMinutes: Number(env.PRE_CHECK_LEAD_MINUTES) || 5, // prepare at -5 min

  // Data caps (MiB)
  mediaSpoolMiB: Number(env.MEDIA_SPOOL_MIB) || 192,
  installedAvatarPackMiB: Number(env.INSTALLED_AVATAR_PACK_MIB) || 128,
  imagesMiB: Number(env.IMAGES_MIB) || 24,
  encryptedCatalogueMiB: Number(env.ENCRYPTED_CATALOGUE_MIB) || 16,
  totalLivePrivateDiskMiB: Number(env.TOTAL_LIVE_PRIVATE_DISK_MIB) || 384,

  // Playback caps
  maxConcurrentHardwareDecoders: Number(env.MAX_CONCURRENT_HARDWARE_DECODERS) || 2,
  pendingFragmentDownloads: Number(env.PENDING_FRAGMENT_DOWNLOADS) || 2,
  inferenceJobsPerDevice: Number(env.INFERENCE_JOBS_PER_DEVICE) || 2,

  // Groq / inference
  groqMaxTokens: Number(env.GROQ_MAX_TOKENS) || 4096,
  groqContextTimeoutSeconds: Number(env.GROQ_CONTEXT_TIMEOUT_SECONDS) || 300,

  // Retry budgets
  retryBaseDelayMs: Number(env.RETRY_BASE_DELAY_MS) || 1000,
  retryMaxDelayMs: Number(env.RETRY_MAX_DELAY_MS) || 30000,
  retryMaxAttempts: Number(env.RETRY_MAX_ATTEMPTS) || 6,

  // Event outbox
  outboxBatchSize: Number(env.OUTBOX_BATCH_SIZE) || 50,
  outboxFlushIntervalMs: Number(env.OUTBOX_FLUSH_INTERVAL_MS) || 30000,

  // Security
  legacyAgentBearerToken: env.LEGACY_AGENT_BEARER_TOKEN,
  deviceBearerToken: env.DEVICE_BEARER_TOKEN,
  idempotencyKeyPrefix: env.IDEMPOTENCY_KEY_PREFIX || "live-commerce",

  // Validation
  requireLegacyAgentBearer: env.REQUIRE_LEGACY_AGENT_BEARER !== "false",
  requireDeviceBearer: env.REQUIRE_DEVICE_BEARER !== "false",
} as const;

// Export key types for consumers
export type Config = typeof config;

export default config;