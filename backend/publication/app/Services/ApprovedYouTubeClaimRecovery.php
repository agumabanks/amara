<?php
namespace App\Services;
use Illuminate\Database\ConnectionInterface;
use RuntimeException;

/** Operator-reviewed reconciliation of an already-approved immutable proof.
 * Default is read-only. Never imports a new proof or touches phone transactions. */
final class ApprovedYouTubeClaimRecovery {
 public function __construct(private ConnectionInterface $db,private array $accepted) {}
 public function reconcile(array $e,bool $commit=false,?string $expectedClaimHash=null):array {
  $fields=['effect_key_hash','capability_hash','target_hash','content_hash_hash','created_at_hash','updated_at_hash','original_evidence_hash'];
  foreach(array_merge($fields,['proof_hash','shop_scope_hash','media_sha256']) as $key)
   if(!isset($e[$key]) || !preg_match('/^[a-f0-9]{64}$/D',$e[$key]))throw new RuntimeException('Invalid proof envelope');
  if($e['capability_hash']!==hash('sha256','post_youtube_short'))throw new RuntimeException('Wrong capability');
  $fingerprint=hash('sha256',implode('|',array_map(fn($k)=>$e[$k],$fields)));
  if(($this->accepted[$fingerprint]??null)!==$e['proof_hash'])throw new RuntimeException('Proof is not in the approved immutable manifest');
  return $this->db->transaction(function()use($e,$commit,$expectedClaimHash){
   if(!$commit && $this->db->getDriverName()==='pgsql')$this->db->statement('SET TRANSACTION READ ONLY');
   $matches=[];
   foreach($this->db->table('amara_publication_claims')->where('work_hash',$e['effect_key_hash'])->where('media_sha256',$e['media_sha256'])->get() as $row) {
    $channel=$this->db->table('amara_publication_channels')->where('id',$row->channel_id)->first();
    if($channel && hash('sha256',$channel->handle)===$e['target_hash'] && hash('sha256',$row->shop_scope)===$e['shop_scope_hash'])$matches[]=[$row,$channel];
   }
   if(count($matches)!==1)throw new RuntimeException('Original claim is missing or ambiguous');
   [$row,$channel]=$matches[0];$claimHash=hash('sha256',$row->id);
   if(!in_array($row->state,['UNCERTAIN','VERIFIED'],true))throw new RuntimeException('Claim is not a finished uncertain effect');
   if($commit) {
    if($expectedClaimHash!==$claimHash)throw new RuntimeException('Fresh reviewed claim hash is required');
    $this->db->table('amara_publication_channels')->where('id',$channel->id)->lockForUpdate()->first();
    $fresh=$this->db->table('amara_publication_claims')->where('id',$row->id)->lockForUpdate()->first();
    if(!in_array($fresh->state,['UNCERTAIN','VERIFIED'],true))throw new RuntimeException('Claim state changed; review again');
    if($fresh->state==='UNCERTAIN') {
     $this->db->table('amara_publication_claims')->where('id',$row->id)->where('state','UNCERTAIN')->update([
      'state'=>'VERIFIED','evidence_hash'=>$e['proof_hash'],'expires_at'=>null,'updated_at'=>now()]);
     $this->db->table('amara_publication_channels')->where('id',$channel->id)->where('busy_claim_id',$row->id)->update(['busy_claim_id'=>null]);
    }
   }
   return ['approved_proof'=>true,'claim_hash'=>$claimHash,'original_state'=>$row->state,
    'proposed_state'=>'VERIFIED','would_release_own_busy_pointer'=>$channel->busy_claim_id===$row->id,
    'committed'=>$commit,'publication_attempted'=>false,'phone_ledger_modified'=>false];
  });
 }
}
