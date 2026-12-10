<?php
// Standalone schema/model integration check. No Laravel app bootstrap, .env or production connection.
require '/var/www/cards.sanaa.ug/vendor/autoload.php';
require __DIR__.'/../../app/Models/AgentHeartbeat.php';

use Illuminate\Database\Capsule\Manager as Capsule;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Facade;

$db = new Capsule();
$db->addConnection(['driver' => 'sqlite', 'database' => ':memory:', 'prefix' => '']);
$db->setAsGlobal();
$db->bootEloquent();
$db->getContainer()->instance('db', $db->getDatabaseManager());
$db->getContainer()->instance('db.schema', Capsule::schema());
Facade::setFacadeApplication($db->getContainer());
Capsule::schema()->create('agent_heartbeats', function (Blueprint $table) {
    $table->id();
    $table->unsignedBigInteger('agent_device_id');
    $table->string('device_id');
    $table->integer('battery_level')->nullable();
    $table->timestamp('reported_at');
    $table->timestamps();
});
$migration = require __DIR__.'/../../database/migrations/2026_09_29_000001_add_heartbeat_sample_identity.php';
$migration->up();
function verify($condition, string $message): void {
    if (! $condition) throw new RuntimeException($message);
}
$sample = 'a83bf7ce-63b8-4c05-995a-cfa9ac080001';
$key = ['agent_device_id' => 1, 'sample_id' => $sample];
$data = ['device_id' => 'device-a', 'battery_level' => 45, 'reported_at' => '2026-09-28 12:00:00'];
$first = App\Models\AgentHeartbeat::firstOrCreate($key, $data);
$retry = App\Models\AgentHeartbeat::firstOrCreate($key, array_merge($data, ['battery_level' => 99]));
verify($first->id === $retry->id, 'Retry created a second heartbeat');
verify($retry->battery_level === 45, 'Retry rewrote the original observation');
App\Models\AgentHeartbeat::firstOrCreate(['agent_device_id' => 2, 'sample_id' => $sample], array_merge($data, ['device_id' => 'device-b']));
verify(App\Models\AgentHeartbeat::count() === 2, 'Device identity collision');
App\Models\AgentHeartbeat::create(array_merge($data, ['agent_device_id' => 1, 'reported_at' => '2026-09-29 12:00:00']));
App\Models\AgentHeartbeat::create(array_merge($data, ['agent_device_id' => 1, 'reported_at' => '2026-09-27 12:00:00']));
$latest = App\Models\AgentHeartbeat::where('agent_device_id', 1)->orderByDesc('reported_at')->first();
verify($latest->reported_at->format('Y-m-d') === '2026-09-29', 'Delayed sample displaced newer health');
try {
    App\Models\AgentHeartbeat::create(array_merge($data, $key));
    throw new RuntimeException('Unique sample constraint missing');
} catch (Illuminate\Database\UniqueConstraintViolationException $expected) {}
$migration->down();
verify(! Capsule::schema()->hasColumn('agent_heartbeats', 'sample_id'), 'Migration rollback failed');
fwrite(STDOUT, "PASS: heartbeat retry identity, device isolation, capture-time ordering, unique constraint and migration rollback\n");
