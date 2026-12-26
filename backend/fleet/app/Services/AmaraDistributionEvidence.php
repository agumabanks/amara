<?php

namespace App\Services;

use App\Models\AgentDevice;

/** A read-only view of the current shop on one device. */
final class AmaraDistributionEvidence
{
    private const ROUTES = [
        'broadcast_group_whatsapp' => 'WhatsApp groups',
        'post_whatsapp_media_status' => 'WhatsApp My Status',
        'post_whatsapp_status' => 'WhatsApp My Status',
        'post_whatsapp_group_status' => 'WhatsApp Group Status',
        'post_tiktok' => 'TikTok feed',
        'post_tiktok_story' => 'TikTok Stories',
        'tiktok_public_comment' => 'TikTok public comments',
        'post_instagram' => 'Instagram',
        'post_youtube_short' => 'YouTube Shorts',
    ];

    private const SETUP = [
        'whatsapp' => 'WhatsApp Group Status', 'tiktok' => 'TikTok public comments',
        'instagram' => 'Instagram', 'youtube' => 'YouTube Shorts',
    ];

    private const LABELS = [
        'disabled'=>'Off', 'app_missing'=>'App missing', 'account_pending'=>'Account needed',
        'preparation_cooldown'=>'Preparation cooling down', 'channel_missing'=>'Channel needed',
        'review_required'=>'Owner review needed', 'restriction_detected'=>'Upload restriction',
        'audio_permission_required'=>'Audio permission needed', 'schedule_binding_missing'=>'Schedule unbound',
        'configured'=>'Configured', 'community_configured'=>'Community enabled',
        'community_feed_disabled'=>'Feed off', 'community_disabled'=>'Community off',
        'group_status_disabled'=>'Groups or Status off', 'group_status_enrollment_missing'=>'Enrollment needed',
        'group_assignment_missing'=>'Assignments missing', 'soko_folder_missing'=>'Soko folder needed',
        'group_status_configured'=>'Group Status configured',
    ];

    public function forDevice(AgentDevice $device): array
    {
        $binding=$device->shopBindings()->whereNull('ended_at')->orderByDesc('revision')->first();
        if (!$binding) return [];
        $now=now();
        $rows=$device->events()->where('seller_id',$binding->seller_id)->where('shop_id',$binding->shop_id)
            ->where('binding_revision',$binding->revision)
            ->whereBetween('occurred_at',[$now->copy()->subDay(),$now])
            ->whereIn('operation',[...array_keys(self::ROUTES),'distribution_setup'])
            ->whereIn('event_type',['effect.claimed','effect.dispatched','effect.verified','effect.uncertain','brain.trace'])
            ->orderByDesc('occurred_at')->orderByDesc('id')
            ->select(['event_type','installation_id','operation','status','platform','effect_id','recipe_version','facts','occurred_at'])
            ->cursor();
        return self::summarize($rows,$now->copy()->subHours(6)->timestamp);
    }

    /** Count distinct effects. Never resolve a conflict by picking the most recent event. */
    public static function summarize(iterable $rows, int $freshSince): array
    {
        $totals = array_fill_keys(array_values(self::ROUTES),[
            'verified'=>0,'uncertain'=>0,'pending'=>0,'dispatches'=>0,'claimsOnly'=>0,'unpaired'=>0,'setup'=>null,
        ]);
        $byRoute=[];
        foreach ($rows as $row) {
            if ($row->event_type==='brain.trace') {
                $name=self::SETUP[$row->platform] ?? null;
                if (!$name || $row->operation!=='distribution_setup' || $row->recipe_version!=='distribution_setup_1'
                    || $row->occurred_at->timestamp<$freshSince) continue;
                $state=$row->facts['outcome'] ?? null;
                if (is_string($state)) $totals[$name]['setup'] ??= self::LABELS[$state] ?? null;
                continue;
            }
            $name=self::ROUTES[$row->operation] ?? null;
            if (!$name || !$row->effect_id) continue;
            $key=$row->installation_id.':'.$row->operation.':'.$row->effect_id;
            $signal=match($row->event_type) {
                'effect.claimed'=>'claim',
                'effect.dispatched'=>'sent',
                'effect.verified'=>($row->status==='verified' && ($row->facts['verification_method'] ?? null)==='device_verifier')
                    ? 'verified' : 'uncertain',
                'effect.uncertain'=>'uncertain',
                default=>null,
            };
            if ($signal) $byRoute[$name][$key][$signal]=true;
        }
        foreach ($byRoute as $name=>$effects) {
            foreach ($effects as $signals) {
                if (!isset($signals['sent'])) {
                    $category=isset($signals['verified']) || isset($signals['uncertain']) ? 'unpaired' : 'claimsOnly';
                } else {
                    $totals[$name]['dispatches']++;
                    $category=isset($signals['uncertain']) ? 'uncertain' : (isset($signals['verified']) ? 'verified' : 'pending');
                }
                $totals[$name][$category]++;
            }
        }
        return $totals;
    }
}
