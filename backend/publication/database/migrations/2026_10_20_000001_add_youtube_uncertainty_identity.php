<?php
use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;
return new class extends Migration {
 public function up():void {Schema::table('amara_publication_claims',function(Blueprint $t){
  $t->unsignedTinyInteger('isolation_version')->default(1);
  $t->char('content_identity',64)->nullable();
  $t->index(['channel_id','content_identity'],'amara_publication_content_index');
 });}
 public function down():void {Schema::table('amara_publication_claims',function(Blueprint $t){
  $t->dropIndex('amara_publication_content_index');$t->dropColumn(['isolation_version','content_identity']);
 });}
};
