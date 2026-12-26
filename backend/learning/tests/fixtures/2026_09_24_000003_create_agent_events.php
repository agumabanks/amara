<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('agent_events', function (Blueprint $table) {
            $table->id();
            $table->foreignId('agent_device_id')->constrained()->restrictOnDelete();
            $table->uuid('installation_id');
            $table->uuid('event_id');
            $table->uuid('boot_id')->nullable();
            $table->unsignedBigInteger('sequence');
            $table->unsignedBigInteger('binding_revision');
            $table->unsignedBigInteger('seller_id');
            $table->unsignedBigInteger('shop_id');
            $table->string('event_type', 64);
            $table->string('status', 40)->nullable();
            $table->string('reason_code', 80)->nullable();
            $table->uuid('job_id')->nullable();
            $table->uuid('attempt_id')->nullable();
            $table->uuid('effect_id')->nullable();
            $table->uuid('command_id')->nullable();
            $table->string('platform', 40)->nullable();
            $table->string('operation', 80)->nullable();
            $table->unsignedInteger('duration_ms')->nullable();
            $table->unsignedInteger('app_build');
            $table->string('recipe_version', 80)->nullable();
            $table->timestamp('occurred_at');
            $table->timestamp('received_at')->useCurrent();
            if (Schema::getConnection()->getDriverName() === 'pgsql') {
                $table->jsonb('facts');
            } else {
                $table->json('facts');
            }
            $table->char('canonical_digest', 64);
            $table->unique(['agent_device_id', 'installation_id', 'event_id'], 'agent_events_identity_unique');
            $table->index(['agent_device_id', 'occurred_at'], 'agent_events_device_time');
            $table->index(['seller_id', 'shop_id', 'occurred_at'], 'agent_events_shop_time');
            $table->index(['agent_device_id', 'job_id', 'attempt_id'], 'agent_events_work_path');
            $table->index(['agent_device_id', 'status', 'occurred_at'], 'agent_events_status_time');
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('agent_events');
    }
};
