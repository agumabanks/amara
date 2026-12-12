<?php

namespace App\Services;

use Illuminate\Support\Facades\DB;

/** Frequency observations select compiled context checks. They do not grade replies,
 * authorize actions, exchange owner voice or expose another shop's messages. */
class AmaraConversationLearning
{
    /** Repeated navigation trouble changes only the split of the existing read budget. */
    public function slowCommunitySearch(int $sellerId, int $shopId): bool
    {
        $rows = DB::table('agent_events')->where('seller_id', $sellerId)->where('shop_id', $shopId)
            ->where('platform', 'tiktok')->where('operation', 'tiktok_comment_reply')
            ->where('reason_code', 'search_navigation_unavailable')
            ->whereBetween('occurred_at', [now()->subDay(), now()])
            ->where(function ($query) {
                $query->where('event_type', 'work.outcome')->orWhere(function ($history) {
                    $history->where('event_type', 'learning.candidate')
                        ->where('recipe_version', 'distribution_history_1');
                });
            })->orderByDesc('id')->limit(30)->get(['event_type', 'facts', 'job_id', 'event_id']);
        $observed = [];
        foreach ($rows as $row) {
            if ($row->event_type === 'learning.candidate') {
                $facts = json_decode($row->facts, true);
                if (($facts['trace_step'] ?? '') !== 'shop_history' ||
                    !is_int($facts['elapsed_ms'] ?? null) || $facts['elapsed_ms'] < 0 ||
                    $facts['elapsed_ms'] > 86400000) continue;
            }
            $observed[$row->job_id ?: $row->event_id] = true;
        }
        return count($observed) >= 3;
    }

    public function searchRefocus(int $sellerId): array
    {
        $rows = DB::table('agent_events')->where('seller_id', $sellerId)
            ->where('event_type', 'brain.trace')->where('operation', 'search_typing')
            ->where('recipe_version', 'search_typing_1')->whereIn('platform', ['whatsapp', 'tiktok'])
            ->whereBetween('occurred_at', [now()->subDay(), now()])
            ->orderByDesc('id')->limit(200)->get(['platform', 'facts', 'status']);
        $counts = [];
        foreach ($rows as $row) {
            $facts = json_decode($row->facts, true);
            $version = $facts['package_version'] ?? '';
            if (!is_string($version) || !preg_match('/^[0-9]+(?:[.][0-9]+){1,4}$/D', $version) ||
                ($facts['trace_step'] ?? '') !== 'search_typing' || ($facts['trace_kind'] ?? '') !== 'device_ui') continue;
            $key = $row->platform.':'.$version;
            $counts[$key] ??= [0, 0];
            $counts[$key][1]++;
            if ($row->status === 'verified' && ($facts['outcome'] ?? '') === 'refocused') $counts[$key][0]++;
        }
        return array_slice(array_keys(array_filter($counts,
            fn ($count) => $count[0] >= 3 && $count[0] * 2 > $count[1])), 0, 20);
    }

    public function signals(int $sellerId, int $shopId): array
    {
        $base = DB::table('agent_events')
            ->where('event_type', 'learning.candidate')->where('platform', 'whatsapp')
            ->where('operation', 'conversation_context')->where('status', 'prepared')
            ->where('recipe_version', 'conversation_learning_1')
            ->where('occurred_at', '>=', now()->subDays(7))->where('occurred_at', '<=', now());
        $signals = [];
        foreach (['explicit_correction', 'identity_question'] as $signal) {
            $query = (clone $base)->where('reason_code', $signal);
            $local = (clone $query)->where('seller_id', $sellerId)->where('shop_id', $shopId)->count();
            // A single noisy phone must not establish a fleet pattern. No small
            // cohort counts or device identities are returned to another shop.
            $fleet = (clone $query)->count() >= 10 &&
                (clone $query)->distinct()->count('agent_device_id') >= 3;
            if ($local >= 3 || $fleet) $signals[] = $signal;
        }
        return $signals;
    }
}
