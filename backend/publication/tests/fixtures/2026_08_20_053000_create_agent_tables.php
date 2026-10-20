<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('agent_devices', function (Blueprint $table) {
            $table->id();
            $table->string('device_id')->unique();
            $table->string('agent_name')->default('Amara');
            $table->string('business_name')->default('Sanaa Media');
            $table->string('owner_phone')->nullable();
            $table->string('soko_account_id')->nullable();
            $table->string('subscription_tier')->default('starter');
            $table->string('agent_token_hash', 64);
            $table->timestamps();
        });

        Schema::create('agent_configs', function (Blueprint $table) {
            $table->id();
            $table->foreignId('agent_device_id')->unique()->constrained()->cascadeOnDelete();
            $table->longText('config_json')->nullable();
            $table->timestamp('updated_at')->nullable();
        });

        Schema::create('agent_logs', function (Blueprint $table) {
            $table->id();
            $table->foreignId('agent_device_id')->nullable()->constrained()->nullOnDelete();
            $table->string('device_id')->index();
            $table->string('module', 80);
            $table->string('action', 80);
            $table->string('platform', 40)->nullable();
            $table->text('summary');
            $table->boolean('escalated')->default(false);
            $table->boolean('success')->default(false);
            $table->text('error_message')->nullable();
            $table->json('metadata')->nullable();
            $table->timestamp('created_at')->useCurrent();
            $table->index(['device_id', 'created_at']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('agent_logs');
        Schema::dropIfExists('agent_configs');
        Schema::dropIfExists('agent_devices');
    }
};
