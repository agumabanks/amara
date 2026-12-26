<?php
use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;
return new class extends Migration {
 public function up(): void {Schema::table('agent_devices',function(Blueprint $t){$t->unsignedBigInteger('observed_seller_id')->nullable();$t->unsignedBigInteger('observed_shop_id')->nullable();$t->string('observed_shop_name')->nullable();$t->timestamp('shop_verified_at')->nullable();});}
 public function down(): void {Schema::table('agent_devices',fn(Blueprint $t)=>$t->dropColumn(['observed_seller_id','observed_shop_id','observed_shop_name','shop_verified_at']));}
};
