<?php
// Run only on the canonical VPS. Dry-run by default; --commit is a separate,
// explicitly owner-approved operation, never part of validation or installation.
try {
$options=getopt('',['envelope:','commit','expected-claim-hash:']);
if(!isset($options['envelope']))throw new RuntimeException('--envelope is required');
$root=dirname(__DIR__,2);$service=dirname($root);
require $service.'/vendor/autoload.php';
require $root.'/backend/publication/app/Services/ApprovedYouTubeClaimRecovery.php';
$app=require $service.'/bootstrap/app.php';$app->make(Illuminate\Contracts\Console\Kernel::class)->bootstrap();
$envelope=json_decode(file_get_contents($options['envelope']),true,512,JSON_THROW_ON_ERROR);
$accepted=json_decode(file_get_contents($root.'/app/src/main/assets/publication-accepted-199.json'),true,512,JSON_THROW_ON_ERROR);
$result=(new App\Services\ApprovedYouTubeClaimRecovery(Illuminate\Support\Facades\DB::connection(),$accepted))
 ->reconcile($envelope,array_key_exists('commit',$options),$options['expected-claim-hash']??null);
echo json_encode($result,JSON_PRETTY_PRINT).PHP_EOL;
} catch (\Throwable $error) {
 fwrite(STDERR,"YouTube claim recovery refused: ".$error->getMessage().PHP_EOL);exit(1);
}
