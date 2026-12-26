<?php
// Include within the existing /api/agent group and its throttle middleware.
\Illuminate\Support\Facades\Route::get('learning-insights', [\App\Http\Controllers\Api\AgentLearningController::class, 'insights']);
