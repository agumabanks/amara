<?php
trait IsolatedPublicationApplication {
 public function createApplication() {
   $app=Illuminate\Foundation\Application::configure(basePath:dirname(__DIR__))
   ->withRouting(using:function(){})
   ->withExceptions(function(Illuminate\Foundation\Configuration\Exceptions $exceptions){})
   ->create();
  $app->make(Illuminate\Contracts\Console\Kernel::class)->bootstrap();
  return $app;
 }
}
