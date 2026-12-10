<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration {
    public function up(): void
    {
        Schema::table('agent_heartbeats', function (Blueprint $table) {
            $table->uuid('sample_id')->nullable();
            $table->unique(['agent_device_id', 'sample_id'], 'agent_heartbeat_sample_unique');
        });
    }

    public function down(): void
    {
        Schema::table('agent_heartbeats', function (Blueprint $table) {
            $table->dropUnique('agent_heartbeat_sample_unique');
            $table->dropColumn('sample_id');
        });
    }
};
