<?php

namespace App\Services;

use Illuminate\Database\ConnectionInterface;
use Illuminate\Support\Collection;

/** Optional read-only extension of one already authenticated catalogue page. */
final class AmaraSeasonalDeals
{
    public function __construct(private ConnectionInterface $db) {}

    public function attach(Collection $page, bool $services, int $seller, int $shop, int $now): void
    {
        if ($page->isEmpty()) return;
        $campaign = $this->db->table('seasonal_campaigns')->where('id', 1)->where('enabled', 1)
            ->where('starts_at', '<=', $now)->where('ends_at', '>', $now)->first();
        if (!$campaign) return;
        $settings = $this->db->table('business_settings')->whereIn('type', ['system_default_currency', 'vendor_system_activation'])->pluck('value', 'type');
        if (!$this->db->table('currencies')->where('id', $settings->get('system_default_currency'))->where('code', 'UGX')->exists()) return;
        $ids = $page->pluck('id');
        if ($services) {
            $offers = $this->db->table('seasonal_service_offers as o')
                ->join('service_offerings as s', 's.id', '=', 'o.service_id')
                ->join('service_providers as sp', 'sp.id', '=', 's.service_provider_id')
                ->join('users as u', 'u.id', '=', 'sp.user_id')
                ->whereIn('s.id', $ids)->where('sp.status', 'approved')->where('u.banned', 0)
                ->where('sp.user_id', $seller)->where('o.owner_id', $seller)
                ->where('s.is_published', 1)->where('s.moderation_status', 'approved')
                ->where('s.currency', 'UGX')->where('s.slug', '!=', '')
                ->where('o.status', 'approved')->where('o.enabled', 1)
                ->get(['s.id','s.base_price as base','o.percent'])->keyBy('id');
        } else {
            $offers = $this->db->table('seasonal_offers as o')
                ->join('products as p', 'p.id', '=', 'o.product_id')
                ->join('users as u', 'u.id', '=', 'p.user_id')
                ->join('shops as sh', 'sh.id', '=', 'p.shop_id')
                ->whereIn('p.id', $ids)->where('o.owner_id', $seller)->where('p.user_id', $seller)
                ->where('sh.user_id', $seller)->where('sh.id', $shop)->whereNull('sh.deleted_at')
                ->where('u.banned', 0)->where('p.approved', 1)->where('p.published', 1)
                ->whereNull('p.deleted_at')->where('p.digital', 0)->where('p.wholesale_product', 0)
                ->where('p.auction_product', 0)->where('p.unit_price', '>', 0)
                ->where(fn($q) => $q->where('p.added_by', 'admin')->when($settings->get('vendor_system_activation') == 1,
                    fn($q) => $q->orWhere(fn($q) => $q->where('p.added_by','seller')->where('sh.verification_status',1))))
                ->where('o.status', 'approved')->where('o.enabled', 1)
                ->selectSub(fn($q) => $q->from('product_stocks as ps')->selectRaw('MIN(ps.price)')
                    ->whereColumn('ps.product_id', 'p.id')->where('ps.price','>',0)
                    ->whereColumn('ps.qty','>=','p.min_qty')->where('ps.qty','>',0), 'base')
                ->addSelect(['p.id','p.variant_product','p.discount','p.discount_type','p.discount_start_date',
                    'p.discount_end_date','o.percent'])->get()->keyBy('id');
        }
        if ($offers->isEmpty()) return;
        $taxes = $services ? collect() : $this->db->table('product_taxes')->whereIn('product_id', $offers->keys())
            ->get(['product_id','tax','tax_type'])->groupBy('product_id');
        foreach ($page as $row) {
            $offer = $offers->get($row->id);
            if (!$offer || $offer->base <= 0 || $offer->percent < 1 || $offer->percent > 90) continue;
            $base = (float) $offer->base;
            $price = $base * (100 - $offer->percent) / 100;
            if (!$services && ($offer->discount_start_date === null ||
                ($now >= $offer->discount_start_date && $now <= $offer->discount_end_date))) {
                $regular = match ($offer->discount_type) {
                    'percent' => $base * (100 - $offer->discount) / 100,
                    'amount' => $base - $offer->discount,
                    default => $base,
                };
                $price = min($regular, $price);
            }
            $original = $base;
            $current = $price;
            foreach ($taxes->get($row->id, []) as $tax) {
                if ($tax->tax_type === 'percent') {
                    $original += $base * $tax->tax / 100;
                    $current += $price * $tax->tax / 100;
                } elseif ($tax->tax_type === 'amount') {
                    $original += $tax->tax;
                    $current += $tax->tax;
                }
            }
            if (round($current) <= 0 || round($current) >= round($original)) continue;
            $row->seasonal_deal = [
                'active' => true, 'campaign_title' => $campaign->title,
                'starts_at' => (int) $campaign->starts_at, 'ends_at' => (int) $campaign->ends_at,
                'listing_id' => ($services ? 'service:' : '') . $row->id,
                'original_ugx' => (int) round($original), 'price_ugx' => (int) round($current),
                'from' => $services || (bool) $offer->variant_product,
            ];
        }
    }
}
