<?php

namespace App\Console\Commands;

use App\Models\AgentDevice;
use Illuminate\Console\Command;
use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\Log;
use Illuminate\Support\Facades\Schema;

/** Detect silence even when a force-stopped phone cannot send its own report. */
class AmaraWatchFleet extends Command
{
    protected $signature = 'amara:watch-fleet {--dry-run : Inspect without notifications or cache writes}';
    protected $description = 'Alert administrators when a reporting-enabled Amara device stops reporting';

    public function handle(): int
    {
        $stale = 0;
        AgentDevice::whereHas('heartbeats', fn ($q) => $q->where('reported_at', '>=', now()->subDay()))
            ->with('configuration')->chunkById(100, function ($devices) use (&$stale) {
                foreach ($devices as $device) {
                    // Arrival order is not observation order: offline outboxes may upload old samples.
                    $last = $device->heartbeats()->orderByDesc('reported_at')->orderByDesc('id')->first();
                    $config = $device->configuration?->config_json ?? [];
                    if (! $last || version_compare($last->agent_version ?? '0', '0.10.89', '<') ||
                        ! in_array('operational_alerts', $last->observed_fields ?? [], true) ||
                        $last->reported_at->gte(now()->subMinutes(30)) ||
                        ($config['remote_work_paused'] ?? false) || ($config['system_lockout'] ?? false)) continue;
                    $stale++;
                    if ($this->option('dry-run')) continue;
                    if (! Cache::add('amara-silent:'.$device->id, true, now()->addHours(6))) continue;
                    Log::warning('Amara device stopped reporting', ['agent_device_id' => $device->id,
                        'last_observed_at' => $last->reported_at->toIso8601String(), 'status' => 'unknown']);
                    if (Schema::hasTable('users') && Schema::hasTable('notifications')) {
                        try {
                            $notification = \Filament\Notifications\Notification::make()->title('Amara stopped reporting')->warning()
                                ->body('Device '.$device->id.' has not reported for over 30 minutes. Work status is unknown; inspect connectivity and phone control. An intentional owner pause may also cause silence.')
                                ->toDatabase();
                            foreach (\App\Models\User::whereIn('role', ['admin', 'super_admin'])->get() as $admin) $admin->notifyNow($notification);
                        } catch (\Throwable $error) {
                            Cache::forget('amara-silent:'.$device->id);
                            Log::error('Amara silence notification deferred', ['agent_device_id' => $device->id, 'error_class' => get_class($error)]);
                        }
                    }
                }
            });
        $this->info('Amara fleet checked; stale='.$stale.($this->option('dry-run') ? '; dry-run' : ''));
        return self::SUCCESS;
    }
}
