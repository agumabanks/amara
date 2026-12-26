<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Models\AgentDevice;
use Carbon\CarbonImmutable;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Validator;

class AgentEventController extends Controller
{
    private const TYPES = [
        'work.proposed', 'work.started', 'work.deferred', 'work.outcome',
        'effect.claimed', 'effect.dispatched', 'effect.verified', 'effect.uncertain', 'effect.reconciled',
        'owner.power_changed', 'process.started', 'process.stopping',
        'health.changed', 'health.recovered', 'heartbeat', 'config.applied', 'config.rejected',
        'pairing.issued', 'pairing.redeemed', 'pairing.revoked', 'command.status',
        'brain.trace', 'learning.candidate', 'learning.applied', 'learning.rolled_back',
    ];

    private const FACTS = [
        'failure_stage', 'failure_category', 'package_version', 'media_digest', 'product_digest',
        'verification_method', 'notice_category', 'reach_count', 'earnings_ugx',
        'trace_kind', 'trace_step', 'outcome', 'feature_impact', 'item_count', 'retry_count', 'queue_depth', 'elapsed_ms',
    ];

    public function ingest(Request $request): JsonResponse
    {
        if (strlen($request->getContent()) > 131072) {
            return response()->json(['error' => 'batch_too_large'], 413);
        }

        $data = $request->validate([
            'device_id' => ['required', 'string', 'max:191'],
            'events' => ['required', 'array', 'min:1', 'max:50'],
        ]);
        $device = AgentDevice::where('device_id', $data['device_id'])->firstOrFail();
        $token = $request->bearerToken();
        abort_unless($token && hash_equals($device->agent_token_hash, hash('sha256', $token)), 401);

        $accepted = [];
        $duplicates = [];
        $rejected = [];
        foreach ($data['events'] as $index => $event) {
            $eventId = is_array($event) && is_string($event['event_id'] ?? null) ? $event['event_id'] : null;
            $error = $this->validateEvent($event);
            if ($error) {
                $rejected[] = ['index' => $index, 'event_id' => $eventId, 'code' => $error];
                continue;
            }

            $binding = DB::table('agent_shop_bindings')->where('agent_device_id', $device->id)
                ->where('revision', $event['binding_revision'])->first();
            if (! $binding) {
                $rejected[] = ['index' => $index, 'event_id' => $eventId, 'code' => 'unknown_binding_revision'];
                continue;
            }

            $facts = $event['facts'] ?? [];
            ksort($facts);
            $normalized = $event;
            $normalized['facts'] = $facts;
            ksort($normalized);
            $digest = hash('sha256', json_encode($normalized, JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_THROW_ON_ERROR));
            $identity = ['agent_device_id' => $device->id, 'installation_id' => $event['installation_id'], 'event_id' => $eventId];
            $row = $identity + [
                'schema_version' => $event['schema_version'], 'monotonic_ms' => $event['monotonic_ms'] ?? null,
                'boot_id' => $event['boot_id'] ?? null, 'sequence' => $event['sequence'],
                'binding_revision' => $binding->revision, 'seller_id' => $binding->seller_id, 'shop_id' => $binding->shop_id,
                'event_type' => $event['event_type'], 'status' => $event['status'] ?? null,
                'reason_code' => $event['reason_code'] ?? null, 'job_id' => $event['job_id'] ?? null,
                'attempt_id' => $event['attempt_id'] ?? null, 'effect_id' => $event['effect_id'] ?? null,
                'command_id' => $event['command_id'] ?? null, 'platform' => $event['platform'] ?? null,
                'operation' => $event['operation'] ?? null, 'duration_ms' => $event['duration_ms'] ?? null,
                'app_build' => $event['app_build'], 'recipe_version' => $event['recipe_version'] ?? null,
                'occurred_at' => CarbonImmutable::parse($event['occurred_at'])->utc(), 'received_at' => now(),
                'facts' => json_encode($facts, JSON_THROW_ON_ERROR), 'canonical_digest' => $digest,
            ];
            if (DB::table('agent_events')->insertOrIgnore($row) === 1) {
                $accepted[] = $eventId;
            } else {
                $previous = DB::table('agent_events')->where($identity)->value('canonical_digest');
                if ($previous && hash_equals($previous, $digest)) {
                    $duplicates[] = $eventId;
                } else {
                    $rejected[] = ['index' => $index, 'event_id' => $eventId, 'code' => 'event_identity_conflict'];
                }
            }
        }

        return response()->json(compact('accepted', 'duplicates', 'rejected'))
            ->header('Cache-Control', 'no-store');
    }

    private function validateEvent(mixed $event): ?string
    {
        if (! is_array($event) || array_diff(array_keys($event), [
            'schema_version', 'event_id', 'installation_id', 'boot_id', 'sequence', 'occurred_at',
            'monotonic_ms', 'event_type', 'binding_revision', 'job_id', 'attempt_id', 'effect_id',
            'command_id', 'platform', 'operation', 'status', 'reason_code', 'duration_ms',
            'app_build', 'recipe_version', 'facts',
        ])) return 'invalid_envelope';
        if (($event['schema_version'] ?? null) !== 1) return 'unsupported_schema_version';
        $rules = [
            'event_id' => 'required|uuid', 'installation_id' => 'required|uuid', 'boot_id' => 'nullable|uuid',
            'sequence' => 'required|integer|min:0', 'binding_revision' => 'required|integer|min:1',
            'occurred_at' => ['required', 'string', 'regex:/^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(?:\\.\\d{1,9})?Z$/', 'date'],
            'monotonic_ms' => 'nullable|integer|min:0',
            'event_type' => ['required', 'string', 'in:'.implode(',', self::TYPES)],
            'job_id' => 'nullable|uuid', 'attempt_id' => 'nullable|uuid', 'effect_id' => 'nullable|uuid',
            'command_id' => 'nullable|uuid', 'platform' => 'nullable|string|max:40|regex:/^[a-z0-9_]+$/',
            'operation' => 'nullable|string|max:80|regex:/^[a-z0-9_]+$/',
            'status' => 'nullable|string|in:proposed,started,deferred,skipped,prepared,dispatched,verified,uncertain,partial,escalated,reconciled,failed,rejected,completed,paused,recovered',
            'reason_code' => 'nullable|string|max:80|regex:/^[a-z0-9_]+$/',
            'duration_ms' => 'nullable|integer|min:0|max:86400000', 'app_build' => 'required|integer|min:1|max:100000000',
            'recipe_version' => 'nullable|string|max:80|regex:/^[a-zA-Z0-9_.-]+$/', 'facts' => 'nullable|array|max:15',
        ];
        if (Validator::make($event, $rules)->fails()) return 'invalid_event';
        if (str_starts_with($event['event_type'], 'work.') || str_starts_with($event['event_type'], 'effect.')) {
            if (empty($event['job_id']) || empty($event['attempt_id'])) return 'missing_work_identity';
        }
        if (str_starts_with($event['event_type'], 'effect.') && empty($event['effect_id'])) return 'missing_effect_identity';
        try {
            $occurred = CarbonImmutable::parse($event['occurred_at']);
            if ($occurred->greaterThan(now()->addMinutes(5)) || $occurred->lessThan(now()->subDays(90))) return 'event_time_out_of_range';
        } catch (\Throwable) {
            return 'invalid_event';
        }
        if (($event['operation'] ?? '') === 'search_typing' || ($event['recipe_version'] ?? '') === 'search_typing_1') {
            $facts = $event['facts'] ?? [];
            $outcome = $facts['outcome'] ?? '';
            if ($event['event_type'] !== 'brain.trace' || ($event['recipe_version'] ?? '') !== 'search_typing_1' ||
                ($event['operation'] ?? '') !== 'search_typing' || !in_array($event['platform'] ?? '', ['whatsapp','tiktok'], true) ||
                count($facts) !== 4 || ($facts['trace_kind'] ?? '') !== 'device_ui' || ($facts['trace_step'] ?? '') !== 'search_typing' ||
                !is_string($facts['package_version'] ?? null) || !preg_match('/^[0-9]+(?:[.][0-9]+){1,4}$/D', $facts['package_version']) ||
                !in_array($outcome, ['refocused','verified','field_unavailable','field_changed','unconfirmed'], true) ||
                ($event['status'] ?? '') !== (in_array($outcome, ['verified','refocused'], true) ? 'verified' : 'failed')) return 'invalid_search_observation';
        }
        foreach ($event['facts'] ?? [] as $key => $value) {
            if (! is_string($key) || ! in_array($key, self::FACTS, true) ||
                (! is_string($value) && ! is_int($value) && ! is_bool($value)) ||
                (is_string($value) && (strlen($value) > 120 || ! preg_match('/^[a-zA-Z0-9_.:-]+$/', $value)))) return 'invalid_facts';
        }
        return null;
    }
}
