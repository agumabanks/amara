<?php

namespace App\Services;

use Illuminate\Support\Facades\DB;

/** Frequency observations select compiled context checks. They do not grade replies,
 * authorize actions, exchange owner voice or expose another shop's messages. */
class AmaraConversationLearning
{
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
