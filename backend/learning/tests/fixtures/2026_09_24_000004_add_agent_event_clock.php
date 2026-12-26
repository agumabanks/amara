<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('agent_events', function (Blueprint $table) {
            $table->unsignedSmallInteger('schema_version')->default(1);
            $table->unsignedBigInteger('monotonic_ms')->nullable();
        });
    }

    public function down(): void
    {
        Schema::table('agent_events', fn (Blueprint $table) => $table->dropColumn(['schema_version', 'monotonic_ms']));
    }
};
