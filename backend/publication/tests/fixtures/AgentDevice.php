<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\HasMany;
use Illuminate\Database\Eloquent\Relations\HasOne;

class AgentDevice extends Model
{
    protected $fillable = [
        'device_id', 'agent_name', 'business_name', 'owner_phone',
        'soko_account_id', 'subscription_tier', 'agent_token_hash', 'label',
    ];

    protected $casts = ['shop_verified_at' => 'datetime', 'config_fetched_at' => 'datetime', 'pairing_expires_at' => 'datetime'];

    public function shopBindings(): HasMany
    {
        return $this->hasMany(AgentShopBinding::class);
    }

    public function events(): HasMany
    {
        return $this->hasMany(AgentEvent::class);
    }

    public function latestHeartbeat(): HasOne
    {
        return $this->hasOne(AgentHeartbeat::class)->latestOfMany();
    }

    public function memorySnapshot(): HasOne
    {
        return $this->hasOne(AgentMemorySnapshot::class);
    }

    public function memoryVersions(): HasMany
    {
        return $this->hasMany(AgentMemoryVersion::class);
    }

    protected $hidden = ['agent_token_hash', 'pairing_code_hash'];

    public function configuration(): HasOne
    {
        return $this->hasOne(AgentConfig::class);
    }

    public function logs(): HasMany
    {
        return $this->hasMany(AgentLog::class);
    }

    public function heartbeats(): HasMany
    {
        return $this->hasMany(AgentHeartbeat::class);
    }
}
