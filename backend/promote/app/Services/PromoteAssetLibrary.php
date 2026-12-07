<?php

namespace App\Services;

use PDO;
use RuntimeException;

/** One private SQLite database per seller. Atomic quota admission across shops and devices. */
final class PromoteAssetLibrary
{
    public const DEFAULT_BYTES = 2_000_000_000;

    public const MAX_FILE_BYTES = 40 * 1024 * 1024;

    private PDO $db;

    public function __construct(string $root, int $seller, private int $limit = self::DEFAULT_BYTES)
    {
        if ($seller < 1 || $limit < 0) {
            throw new \InvalidArgumentException('Invalid storage account');
        }
        if (! is_dir($root) && ! mkdir($root, 0700, true) && ! is_dir($root)) {
            throw new RuntimeException('Private storage unavailable');
        }
        $this->db = new PDO('sqlite:'.$root.'/seller-'.$seller.'.sqlite', null, null, [PDO::ATTR_ERRMODE => PDO::ERRMODE_EXCEPTION]);
        $this->db->exec('PRAGMA busy_timeout=10000');
        $this->db->exec('CREATE TABLE IF NOT EXISTS media (shop INTEGER, digest TEXT, mime TEXT, bytes INTEGER, content BLOB, PRIMARY KEY(shop,digest))');
        $this->db->exec('CREATE TABLE IF NOT EXISTS renditions (shop INTEGER, brief TEXT, channel TEXT, digest TEXT, PRIMARY KEY(shop,brief,channel))');
        $this->db->exec('CREATE TABLE IF NOT EXISTS briefs (shop INTEGER, id TEXT, digest TEXT, details TEXT, created_at INTEGER, PRIMARY KEY(shop,id))');
    }

    public function overview(int $shop): array
    {
        $query = $this->db->prepare('SELECT id,details FROM briefs WHERE shop=? ORDER BY created_at DESC,rowid DESC LIMIT 50');
        $query->execute([$shop]);
        $offers = [];
        foreach ($query as $row) {
            $details = json_decode($row['details'], true, flags: JSON_THROW_ON_ERROR);
            $offers[] = ['id' => $row['id'], 'title' => $details['title'], 'hours' => $details['hours'], 'state' => 'saved'];
        }

        return ['offers' => $offers, 'used_bytes' => (int) $this->db->query('SELECT COALESCE(SUM(bytes),0) FROM media')->fetchColumn(),
            'limit_bytes' => $this->limit];
    }

    public function rendition(int $shop, string $brief, string $channel): ?array
    {
        $query = $this->db->prepare('SELECT m.digest,m.mime,m.bytes,m.content FROM renditions AS r JOIN media AS m
            ON m.shop=r.shop AND m.digest=r.digest WHERE r.shop=? AND r.brief=? AND r.channel=?');
        $query->execute([$shop, $brief, $channel]);

        return $query->fetch(PDO::FETCH_ASSOC) ?: null;
    }

    public function save(int $shop, string $id, array $details, string $path, string $mime, string $portrait, ?string $short = null): array
    {
        $size = filesize($path);
        if ($size === false || $size < 1 || $size > self::MAX_FILE_BYTES) {
            throw new \LengthException('Choose a file up to 40 MiB');
        }
        $digest = hash_file('sha256', $path);
        $json = json_encode($details, JSON_THROW_ON_ERROR);
        $this->db->exec('BEGIN IMMEDIATE');
        try {
            $lookup = $this->db->prepare('SELECT digest, details FROM briefs WHERE shop=? AND id=?');
            $lookup->execute([$shop, $id]);
            $previous = $lookup->fetch(PDO::FETCH_ASSOC);
            $lookup->closeCursor();
            if ($previous && ($previous['digest'] !== $digest || $previous['details'] !== $json)) {
                throw new \DomainException('This upload reference already belongs to a different brief');
            }
            $used = (int) $this->db->query('SELECT COALESCE(SUM(bytes),0) FROM media')->fetchColumn();
            $portraitDigest = hash_file('sha256', $portrait);
            $versions = [[$digest, $size, $path, $mime], [$portraitDigest, filesize($portrait), $portrait, 'video/mp4']];
            $shortDigest = $short ? hash_file('sha256', $short) : null;
            if ($shortDigest) {
                $versions[] = [$shortDigest, filesize($short), $short, 'video/mp4'];
            }
            foreach ($previous ? [] : $versions as [$fileDigest, $fileSize, $filePath, $fileMime]) {
                if (! $fileSize || $fileSize > self::MAX_FILE_BYTES) {
                    throw new \LengthException('Prepared media exceeds the file limit');
                }
                $existing = $this->db->prepare('SELECT 1 FROM media WHERE shop=? AND digest=?');
                $existing->execute([$shop, $fileDigest]);
                $known = (bool) $existing->fetchColumn();
                $existing->closeCursor();
                if (! $known) {
                    if ($fileSize > $this->limit - $used) {
                        throw new \OverflowException('Your Promote storage is full');
                    }
                    $input = fopen($filePath, 'rb');
                    try {
                        $insert = $this->db->prepare('INSERT INTO media VALUES(?,?,?,?,?)');
                        foreach ([$shop, $fileDigest, $fileMime, $fileSize] as $i => $value) {
                            $insert->bindValue($i + 1, $value);
                        }
                        $insert->bindParam(5, $input, PDO::PARAM_LOB);
                        $insert->execute();
                    } finally {
                        if (is_resource($input)) {
                            fclose($input);
                        }
                    }
                    $used += $fileSize;
                }
            }
            if (! $previous) {
                $this->db->prepare('INSERT INTO briefs VALUES(?,?,?,?,?)')->execute([$shop, $id, $digest, $json, time()]);
                $channels = ['whatsapp_groups' => $digest, 'whatsapp_status' => ($details['responsive_portrait'] ?? false) ? $portraitDigest : $digest, 'tiktok' => $portraitDigest,
                    'instagram_reels' => $portraitDigest];
                if ($shortDigest) {
                    $channels['youtube_shorts'] = $shortDigest;
                }
                $attach = $this->db->prepare('INSERT INTO renditions VALUES(?,?,?,?)');
                foreach ($channels as $channel => $media) {
                    $attach->execute([$shop, $id, $channel, $media]);
                }
            }
            $prepared = $this->db->prepare("SELECT digest FROM renditions WHERE shop=? AND brief=? AND channel='tiktok'");
            $prepared->execute([$shop, $id]);
            $boundPortrait = $prepared->fetchColumn();
            $prepared = $this->db->prepare("SELECT digest FROM renditions WHERE shop=? AND brief=? AND channel='youtube_shorts'");
            $prepared->execute([$shop, $id]);
            $boundShort = $prepared->fetchColumn() ?: '';
            $prepared = $this->db->prepare("SELECT digest FROM renditions WHERE shop=? AND brief=? AND channel='whatsapp_status'");
            $prepared->execute([$shop,$id]);$boundStatus = $prepared->fetchColumn();
            $this->db->exec('COMMIT');

            return ['brief_id' => $id, 'state' => 'saved', 'original_digest' => $digest, 'portrait_digest' => $boundPortrait, 'status_digest' => $boundStatus, 'short_digest' => $boundShort, 'mime' => $mime, 'used_bytes' => $used, 'limit_bytes' => $this->limit];
        } catch (\Throwable $e) {
            $this->db->exec('ROLLBACK');
            throw $e;
        }
    }
}
