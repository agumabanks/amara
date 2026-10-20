<?php
use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;
return new class extends Migration {
 public function up():void {
  Schema::create('amara_publication_channels',function(Blueprint $t){$t->id();$t->string('handle',101)->unique();$t->uuid('busy_claim_id')->nullable();});
  Schema::create('amara_publication_grants',function(Blueprint $t){$t->id();$t->unsignedBigInteger('channel_id');$t->unsignedBigInteger('agent_device_id');$t->string('shop_scope',80);$t->unique(['channel_id','agent_device_id','shop_scope'],'amara_publication_grant_unique');});
  Schema::create('amara_publication_claims',function(Blueprint $t){$t->uuid('id')->primary();$t->unsignedBigInteger('channel_id');$t->unsignedBigInteger('agent_device_id');$t->string('shop_scope',80);$t->char('work_hash',64);$t->char('media_sha256',64);$t->char('lease_hash',64);$t->string('state',24);$t->timestamp('expires_at')->nullable();$t->char('evidence_hash',64)->nullable();$t->timestamps();$t->index(['channel_id','media_sha256'],'amara_publication_media_index');});
 }
 public function down():void {Schema::dropIfExists('amara_publication_claims');Schema::dropIfExists('amara_publication_grants');Schema::dropIfExists('amara_publication_channels');}
};
