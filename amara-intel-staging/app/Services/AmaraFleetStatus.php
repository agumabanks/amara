<?php

namespace App\Services;

use App\Models\AgentHeartbeat;

/** Display only facts actually observed in a recent heartbeat. */
class AmaraFleetStatus
{
    public static function state(?AgentHeartbeat $heartbeat): string
    {
        if (! $heartbeat?->reported_at) {
            return 'unknown';
        }

        if ($heartbeat->reported_at->lt(now()->subMinutes(15))) {
            return 'stale';
        }

        foreach (self::observed($heartbeat, 'operational_alerts') ?? [] as $alert) {
            if (($alert['status'] ?? '') === 'open') return 'degraded';
        }
        return self::observed($heartbeat, 'accessibility_bound') === null ? 'online' :
            ($heartbeat->accessibility_bound ? 'healthy' : 'degraded');
    }

    public static function observed(?AgentHeartbeat $heartbeat, string $field): mixed
    {
        if (! $heartbeat || ! in_array($field, $heartbeat->observed_fields ?? [], true)) {
            return null;
        }

        return $heartbeat->{$field};
    }
}
