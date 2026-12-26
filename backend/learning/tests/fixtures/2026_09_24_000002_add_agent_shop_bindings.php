<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('agent_devices', function (Blueprint $table) {
            $table->unsignedBigInteger('binding_revision')->default(0);
        });

        Schema::create('agent_shop_bindings', function (Blueprint $table) {
            $table->id();
            $table->foreignId('agent_device_id')->constrained()->restrictOnDelete();
            $table->unsignedBigInteger('revision');
            $table->unsignedBigInteger('seller_id');
            $table->unsignedBigInteger('shop_id');
            $table->string('shop_name');
            $table->timestamp('started_at');
            $table->timestamp('last_verified_at');
            $table->timestamp('ended_at')->nullable();
            $table->boolean('legacy_latest_only')->default(false);
            $table->unique(['agent_device_id', 'revision']);
            $table->index(['seller_id', 'shop_id', 'started_at']);
        });

        // Earlier shop transitions cannot be reconstructed from the latest-only row.
        DB::table('agent_devices')->whereNotNull('observed_seller_id')->whereNotNull('observed_shop_id')
            ->chunkById(100, function ($devices) {
                foreach ($devices as $device) {
                    $observedAt = $device->shop_verified_at ?: now();
                    DB::table('agent_shop_bindings')->insert([
                        'agent_device_id' => $device->id,
                        'revision' => 1,
                        'seller_id' => $device->observed_seller_id,
                        'shop_id' => $device->observed_shop_id,
                        'shop_name' => $device->observed_shop_name ?: 'Verified shop',
                        'started_at' => $observedAt,
                        'last_verified_at' => $observedAt,
                        'legacy_latest_only' => true,
                    ]);
                    DB::table('agent_devices')->where('id', $device->id)->update(['binding_revision' => 1]);
                }
            });
    }

    public function down(): void
    {
        Schema::dropIfExists('agent_shop_bindings');
        Schema::table('agent_devices', fn (Blueprint $table) => $table->dropColumn('binding_revision'));
    }
};
