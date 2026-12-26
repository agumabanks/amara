<?php
// Generated test cache is ignored by Git; a fresh worktree must bootstrap itself.
$testCache=__DIR__.'/../bootstrap/cache';
if(!is_dir($testCache) && !mkdir($testCache,0700,true) && !is_dir($testCache)) {
 throw new RuntimeException('Publication test cache directory unavailable');
}
require '/var/www/cards.sanaa.ug/vendor/autoload.php';
require __DIR__.'/fixtures/Controller.php';
require __DIR__.'/fixtures/AgentDevice.php';
require __DIR__.'/fixtures/TestCase.php';
require __DIR__.'/../app/Http/Controllers/Api/AgentPublicationController.php';
require __DIR__.'/IsolatedApplication.php';
require __DIR__.'/../app/Services/ApprovedYouTubeClaimRecovery.php';
