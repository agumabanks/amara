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

    /** Recent paired outcomes only. A peer can suggest extra observations,
     * never another publication, a target, a tap or a reduced proof requirement. */
    public function observationHints(int $sellerId, int $shopId, int $deviceId): array
    {
        $base = DB::table('agent_events')->where('seller_id', $sellerId)->where('shop_id', $shopId)
            ->whereBetween('occurred_at', [now()->subDay(), now()])->whereNotNull('job_id');
        $hints = [];
        foreach ([
            'group_receipt' => ['whatsapp', 'broadcast_group_whatsapp'],
            'profile_settle' => ['tiktok', 'post_tiktok'],
        ] as $hint => [$platform, $operation]) {
            $local = (clone $base)->where('agent_device_id', $deviceId)->where('platform', $platform);
            if ($hint === 'group_receipt') {
                $local->where('operation', $operation)->where('event_type', 'effect.uncertain')
                    ->where('status', 'uncertain')->whereNotNull('effect_id');
            } else {
                $local->where('operation', 'tiktok_post_publish')->where('event_type', 'work.outcome')
                    ->whereIn('status', ['failed','escalated'])->where('reason_code', 'profile_unavailable');
            }
            if ($local->distinct()->count('job_id') < 3) continue;

            $rows = (clone $base)->where('agent_device_id', '<>', $deviceId)
                ->where('platform', $platform)->where('operation', $operation)
                ->whereIn('event_type', ['effect.verified','effect.uncertain'])->whereNotNull('effect_id')
                ->orderByDesc('id')->limit(200)->get(['agent_device_id','event_type','status','facts','effect_id']);
            $peers = [];
            foreach ($rows as $row) {
                $verified = $row->event_type === 'effect.verified' && $row->status === 'verified' &&
                    (json_decode($row->facts, true)['verification_method'] ?? null) === 'device_verifier';
                $effects = $peers[$row->agent_device_id] ?? [];
                $peers[$row->agent_device_id][$row->effect_id] = $verified && ($effects[$row->effect_id] ?? true);
            }
            foreach ($peers as $effects) {
                $confirmed = count(array_filter($effects));
                if ($confirmed >= 3 && $confirmed * 4 >= count($effects) * 3) {
                    $hints[] = $hint;
                    break;
                }
            }
        }
        return $hints;
    }

    /** Optional extra reads only. One local miss with strong peer evidence, or three
     * independent local misses in a row. A newer local success ends the suggestion.
     * Keep this separate so older phones retain the original two-hint contract. */
    public function distributionReads(int $sellerId, int $shopId, int $deviceId): array
    {
        $routes = [
            'story_ring' => ['tiktok','post_tiktok_story'],
            'group_viewer' => ['whatsapp','post_whatsapp_group_status'],
            'instagram_upload' => ['instagram','post_instagram'],
            'shorts_upload' => ['youtube','post_youtube_short'],
            'comment_footer' => ['tiktok','tiktok_public_comment'],
        ];
        $base = DB::table('agent_events')->where('seller_id',$sellerId)->where('shop_id',$shopId)
            ->whereBetween('occurred_at',[now()->subDay(),now()])->whereNotNull('job_id');
        $hints = [];
        foreach ($routes as $code => [$platform,$operation]) {
            $terminal = (clone $base)->where('platform',$platform)->where('operation',$operation)
                ->whereIn('event_type',['effect.uncertain','effect.verified'])->whereNotNull('effect_id');
            $local = $code === 'comment_footer'
                ? (clone $base)->where('platform','tiktok')->where('operation','tiktok_comment_reply')
                    ->where('event_type','work.outcome')->where(function ($q) {
                        $q->where('status','completed')->orWhereIn('reason_code',[
                            'comment_composer_not_bound','tablet_composer_not_bound','comment_composer_unavailable',
                            'comment_send_control_changed','comment_send_control_unavailable_or_ambiguous']);
                    })
                : clone $terminal;
            $recent = $local->where('agent_device_id',$deviceId)->orderByDesc('occurred_at')->orderByDesc('id')
                ->limit(32)->get(['job_id','event_type','status','effect_id']);
            $jobs = $effects = [];
            foreach ($recent as $row) {
                if ($row->status === 'completed' || $row->event_type === 'effect.verified') break;
                if ($code !== 'comment_footer') {
                    if ($row->status !== 'uncertain' || isset($effects[$row->effect_id])) continue;
                    $effects[$row->effect_id] = true;
                } elseif (!in_array($row->status,['partial','failed','escalated','skipped'],true)) continue;
                $jobs[$row->job_id] = true;
            }
            if (!$jobs) continue;
            if (count($jobs) >= 3) {
                $hints[] = $code;
                continue;
            }
            $rows = $terminal->where('agent_device_id','<>',$deviceId)->orderByDesc('occurred_at')->orderByDesc('id')
                ->limit(200)->get(['agent_device_id','effect_id','event_type','status','facts']);
            $peers = [];
            foreach ($rows as $row) {
                $good = $row->event_type === 'effect.verified' && $row->status === 'verified' &&
                    (json_decode($row->facts,true)['verification_method'] ?? null) === 'device_verifier';
                $peers[$row->agent_device_id][$row->effect_id] =
                    $good && ($peers[$row->agent_device_id][$row->effect_id] ?? true);
            }
            foreach ($peers as $sample) {
                $wins = count(array_filter($sample));
                if ($wins >= 3 && $wins * 4 >= count($sample) * 3) {
                    $hints[] = $code;
                    break;
                }
            }
        }
        return $hints;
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
