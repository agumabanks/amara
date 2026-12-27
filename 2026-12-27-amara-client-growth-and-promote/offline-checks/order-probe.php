<?php
// Run from the Amara checkout. Uses Laravel libraries with only a synthetic in-memory connection.
if (PHP_SAPI !== 'cli') exit;
require '../vendor/autoload.php';
use Illuminate\Database\Capsule\Manager;
use Illuminate\Support\Facades\Facade;
use App\Services\SokoReadRepository;
$capsule = new Manager;
$capsule->addConnection(['driver'=>'sqlite','database'=>':memory:'], 'soko_readonly');
$capsule->getContainer()->instance('db',$capsule->getDatabaseManager());
Facade::setFacadeApplication($capsule->getContainer());
$db=$capsule->getConnection('soko_readonly');
$db->statement('CREATE TABLE shops(id INTEGER,user_id INTEGER,name TEXT,deleted_at TEXT)');
$db->statement('CREATE TABLE orders(id INTEGER,code TEXT,user_id INTEGER,seller_id INTEGER,delivery_status TEXT,payment_status TEXT,grand_total TEXT,created_at TEXT)');
$db->statement('CREATE TABLE order_details(id INTEGER,order_id INTEGER,product_id INTEGER,item_name TEXT,quantity INTEGER,price INTEGER)');
foreach ([12,13] as $shop) $db->table('shops')->insert(['id'=>$shop,'user_id'=>7,'name'=>'shop'.$shop]);
foreach (range(1,51) as $id) {
    $db->table('orders')->insert(['id'=>$id,'seller_id'=>7,'user_id'=>45,'delivery_status'=>'pending','payment_status'=>'paid','grand_total'=>'12000','created_at'=>'2026-12-24 12:00:00+03:00']);
    foreach (range(1,2) as $line) $db->table('order_details')->insert(['order_id'=>$id,'product_id'=>$line,'price'=>6000,'quantity'=>1]);
}
$repo = new SokoReadRepository;
foreach ([12,13] as $shop) {
    $rows=$repo->forIdentity(7,$shop)->recentOrders('shop'.$shop);
    $ids=$rows->pluck('id')->unique();
    printf("Seller 7 shop %d. Rows %d, distinct order IDs %d of 51, newest %d, oldest %d\n",$shop,$rows->count(),$ids->count(),$ids->max(),$ids->min());
}
$db->table('orders')->where('id',1)->update(['payment_status'=>'refunded']);
echo 'Old order 1 refund visible in next fetch: '.($repo->forIdentity(7,12)->recentOrders('shop12')->contains('id',1)?'yes':'no').PHP_EOL;
