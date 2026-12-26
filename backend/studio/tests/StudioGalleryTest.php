<?php

namespace Tests\Unit\Services;

use App\Services\SokoReadRepository;
use Illuminate\Support\Facades\DB;
use Tests\TestCase;

class StudioGalleryTest extends TestCase
{
    private SokoReadRepository $repo;

    protected function setUp(): void
    {
        parent::setUp();
        config()->set('services.sanaa_agent.soko_public_base_url', 'https://example.test');
        config()->set('database.connections.soko_readonly', ['driver' => 'sqlite', 'database' => ':memory:', 'prefix' => '']);
        DB::purge('soko_readonly');
        $db = DB::connection('soko_readonly');
        $db->statement('CREATE TABLE shops(id INTEGER,user_id INTEGER,name TEXT,address TEXT,whatsapp TEXT,deleted_at TEXT)');
        $db->statement('CREATE TABLE products(id INTEGER,user_id INTEGER,published INTEGER,approved INTEGER,deleted_at TEXT,
            name TEXT,description TEXT,unit_price INTEGER,current_stock INTEGER,unit TEXT,category_id INTEGER,
            photos TEXT, slug TEXT,num_of_sale INTEGER,rating REAL,thumbnail_img INTEGER)');
        $db->statement('CREATE TABLE service_providers(id INTEGER,user_id INTEGER)');
        $db->statement('CREATE TABLE service_offerings(id INTEGER,service_provider_id INTEGER,is_published INTEGER,
            moderation_status TEXT,title TEXT,slug TEXT,summary TEXT,description TEXT,base_price INTEGER,
            cover_image_id INTEGER,currency TEXT,service_type TEXT,fulfillment_type TEXT,delivery_timeframe TEXT,
            booking_count INTEGER,view_count INTEGER,gallery_media TEXT)');
        $db->statement('CREATE TABLE service_offering_media(id INTEGER,service_offering_id INTEGER,upload_id INTEGER,type TEXT,position INTEGER)');
        $db->statement('CREATE TABLE uploads(id INTEGER,file_name TEXT)');
        $db->table('shops')->insert(['id'=>3, 'user_id'=>7, 'name'=>'Example']);
        foreach (range(1, 13) as $id) {
            $db->table('uploads')->insert(['id'=>$id, 'file_name'=>$id===13 ? '../unsafe' : "image-$id.jpg"]);
        }
        $this->repo = app(SokoReadRepository::class)->forIdentity(7, 3);
    }

    private function photos(array $ids): array
    {
        return array_map(static fn ($n) => "https://example.test/image-$n.jpg", $ids);
    }

    public function test_products_bind_a_full_gallery_without_altering_existing_eight_slot_bindings(): void
    {
        $db = DB::connection('soko_readonly');
        foreach ([[1,7,1,1], [2,8,1,1], [3,7,0,1], [4,7,1,0]] as [$id, $shop, $published, $approved]) {
            $db->table('products')->insert(['id'=>$id,'user_id'=>$shop,'published'=>$published,'approved'=>$approved,
                'thumbnail_img'=>1,'photos'=>'2, 3,2,1,4,999,5,6,7,8,9,10,11,12,13,https://example.test/x']);
        }
        $rows = $this->repo->activeListings('Example');
        $this->assertSame([1], $rows->pluck('id')->all());
        $this->assertSame($this->photos(range(1, 6)), $rows[0]->gallery_urls);
        $this->assertSame($this->photos(range(1, 12)), $rows[0]->studio_gallery_urls);
        $this->assertCount(0, $this->repo->activeListings('Example', 50, 1));
    }

    public function test_services_merge_published_image_sources_in_order_and_keep_other_rows_out(): void
    {
        $db = DB::connection('soko_readonly');
        $db->statement('INSERT INTO service_providers VALUES (1,7),(2,8)');
        foreach ([[1,1,1,'approved'],[2,2,1,'approved'],[3,1,0,'approved'],[4,1,1,'pending'],[5,1,1,'approved']] as [$id,$provider,$published,$status]) {
            $db->table('service_offerings')->insert(['id'=>$id,'service_provider_id'=>$provider,'is_published'=>$published,
                'moderation_status'=>$status,'cover_image_id'=>1,
                'gallery_media'=>$id===5 ? 'malformed' : '[3,1,"2",999,3,{"upload_id":4},13,"https://example.test/y"]']);
        }
        $db->statement("INSERT INTO service_offering_media VALUES (1,1,5,'image',3),(2,1,6,'image',2),
            (3,1,3,'image',1),(4,1,7,'video',1),(5,2,8,'image',1),(6,3,9,'image',1)");
        $rows = $this->repo->publishedServices('Example');
        $this->assertSame([1,5], $rows->pluck('id')->all());
        $this->assertSame($this->photos([1,3,2,6,5]), $rows[0]->studio_gallery_urls);
        $this->assertSame($this->photos([1]), $rows[1]->studio_gallery_urls);
        $this->assertFalse(property_exists($rows[0], 'gallery_media'));
        $this->assertFalse(property_exists($rows[0], 'gallery_urls'));
    }
}
