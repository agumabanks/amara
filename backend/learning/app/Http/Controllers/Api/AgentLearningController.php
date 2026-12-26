<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Models\AgentDevice;
use App\Services\AmaraConversationLearning;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;

class AgentLearningController extends Controller
{
    public function insights(Request $request): JsonResponse
    {
        $data = $request->validate([
            'device_id' => ['required', 'string', 'max:191'],
            'shop_scope' => ['required', 'string', 'regex:/^[0-9]+:[0-9]+$/'],
        ]);
        $device = AgentDevice::where('device_id', $data['device_id'])->firstOrFail();
        $token = $request->bearerToken();
        abort_unless($token && hash_equals($device->agent_token_hash, hash('sha256', $token)), 401);
        $binding = DB::table('agent_shop_bindings')->where('agent_device_id', $device->id)
            ->whereNull('ended_at')->orderByDesc('revision')->first();
        abort_unless($binding && $data['shop_scope'] === $binding->seller_id.':'.$binding->shop_id, 403);

        return response()->json([
            'schema_version' => 1, 'shop_scope' => $data['shop_scope'], 'ttl_seconds' => 21600,
            'slow_community_search' => (new AmaraConversationLearning)->slowCommunitySearch($binding->seller_id, $binding->shop_id),
            'search_refocus' => (new AmaraConversationLearning)->searchRefocus($binding->seller_id),
            'distribution_reads' => (new AmaraConversationLearning)->distributionReads(
                $binding->seller_id, $binding->shop_id, $device->id),
            'observation_hints' => (new AmaraConversationLearning)->observationHints(
                $binding->seller_id, $binding->shop_id, $device->id),
            'signals' => (new AmaraConversationLearning)->signals($binding->seller_id, $binding->shop_id),
            'purpose' => 'context_checks_only', 'model_training_performed' => false,
        ])->header('Cache-Control', 'no-store');
    }
}
