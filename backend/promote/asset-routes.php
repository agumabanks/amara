<?php

// Include inside the existing throttled /api/agent group.
\Illuminate\Support\Facades\Route::post('promote-assets', [\App\Http\Controllers\Api\PromoteAssetController::class, 'store']);
\Illuminate\Support\Facades\Route::get('promote-assets', [\App\Http\Controllers\Api\PromoteAssetController::class, 'index']);
\Illuminate\Support\Facades\Route::get('promote-assets/{brief}/{channel}', [\App\Http\Controllers\Api\PromoteAssetController::class, 'media'])->whereUuid('brief')->whereIn('channel', ['tiktok', 'youtube_shorts', 'instagram_reels', 'whatsapp_status', 'whatsapp_groups']);
