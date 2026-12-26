<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Models\AgentDevice;
use App\Services\PromoteAssetLibrary;
use App\Services\PromoteCreativePreparation;
use App\Services\VerifiedTerminalIdentity;
use Illuminate\Http\Request;

final class PromoteAssetController extends Controller
{
    private function account(Request $request): array
    {
        $device = AgentDevice::where('device_id', $request->input('device_id'))->first();
        $token = $request->bearerToken();
        abort_unless($token && $device && hash_equals($device->agent_token_hash, hash('sha256', $token)), 401);
        $identity = app(VerifiedTerminalIdentity::class)->verify((string) $request->header('X-Terminal-Identity'));
        abort_unless($device->shopBindings()->where('revision', $device->binding_revision)
            ->whereNull('ended_at')->where('seller_id', $identity['seller_id'])->where('shop_id', $identity['shop_id'])->exists(),
            403, 'Reconnect the current shop in Amara');
        $limit = config('amara.promote_storage_by_seller.'.$identity['seller_id'],
            config('amara.promote_storage_bytes', PromoteAssetLibrary::DEFAULT_BYTES));

        return [new PromoteAssetLibrary(config('amara.promote_storage_root', storage_path('app/private/promote')), $identity['seller_id'], (int) $limit), $identity['shop_id']];
    }

    public function index(Request $request)
    {
        [$library, $shop] = $this->account($request);

        return response()->json($library->overview($shop))->header('Cache-Control', 'no-store');
    }

    public function media(Request $request, string $brief, string $channel)
    {
        [$library, $shop] = $this->account($request);
        $asset = $library->rendition($shop, $brief, $channel);
        abort_if(! $asset, 404);

        return response($asset['content'])->withHeaders(['Content-Type' => $asset['mime'],
            'Content-Length' => (string) $asset['bytes'], 'X-Content-SHA256' => $asset['digest'],
            'Content-Disposition' => 'attachment', 'Cache-Control' => 'private, no-store', 'X-Content-Type-Options' => 'nosniff']);
    }

    public function store(Request $request)
    {
        [$library, $shop] = $this->account($request);
        if ($request->boolean('render_preview')) {
            $data = $request->validate([
                'layout_version' => ['nullable','integer','in:2,3'],
                'aspect' => ['required_with:layout_version','in:portrait,feed,square,landscape'],
                'family' => ['required_with:layout_version','integer','min:0','max:4'],
                'scene_edits' => ['required_with:layout_version','json','max:8192'],
                'matte' => ['required_with:layout_version','regex:/^[a-f0-9]{6}$/i'],
                'arrangement' => ['required_if:layout_version,3','in:single,collage,pip'],
                'transition' => ['required_if:layout_version,3','in:dissolve,slide,wipe,cut'],
                'treatment' => ['required_if:layout_version,3','in:clean,warm,vivid,mono'],
                'motion' => ['required_if:layout_version,3','in:still,gentle'],
                'overlays' => ['required_if:layout_version,3','array','min:1','max:5'],
                'overlays.*' => ['file','max:4096','mimetypes:image/png'],
                'clips' => ['nullable','array','max:2'],
                'clips.*' => ['file','max:40960','mimetypes:video/mp4'],
                'clip_indexes' => ['required_if:layout_version,3','json','max:128'],
                'photo_seconds' => ['nullable', 'numeric', 'in:1.5,2.5,4,6'],
                'slides' => ['required', 'array', 'min:1', 'max:5'],
                'slides.*' => ['required', 'file', 'max:1024', 'mimetypes:image/jpeg'],
                'clip' => ['nullable', 'file', 'max:40960', 'mimetypes:video/mp4'],
                'clip_index' => ['required_with:clip', 'integer', 'min:0', 'max:4'],
                'movie_y' => ['required', 'integer', 'in:0,288,560,112,432'],
            ]);
            try {
                if((int)($data['layout_version'] ?? 0)===3) {
                    $indexes=json_decode($data['clip_indexes'],true);
                    $edits=json_decode($data['scene_edits'],true);
                    if (!is_array($indexes) || !array_is_list($indexes) || !is_array($edits) || !array_is_list($edits))
                        throw new \UnexpectedValueException('Review the media edits again.');
                    $bytes=(new \App\Services\PromoteStudioComposition)->render(
                        array_map(fn($f)=>$f->getRealPath(),array_values($data['slides'])),
                        array_map(fn($f)=>$f->getRealPath(),array_values($data['overlays'])),
                        array_map(fn($f)=>$f->getRealPath(),array_values($data['clips'] ?? [])),
                        $indexes,[
                            'aspect'=>$data['aspect'],'family'=>(int)$data['family'],'edits'=>$edits,
                            'matte'=>$data['matte'],'arrangement'=>$data['arrangement'],'transition'=>$data['transition'],
                            'treatment'=>$data['treatment'],'motion'=>$data['motion'],'photo_seconds'=>(float)($data['photo_seconds'] ?? 2.5)]);
                } else $bytes = (new PromoteCreativePreparation)->motionPreview(
                    array_map(fn ($slide) => $slide->getRealPath(), array_values($data['slides'])),
                    (int) $data['movie_y'], $request->file('clip')?->getRealPath(),
                    (int) ($data['clip_index'] ?? -1), (float) ($data['photo_seconds'] ?? 2.5), isset($data['layout_version']) ? [
                        'aspect'=>$data['aspect'], 'family'=>(int)$data['family'],
                        'edits'=>json_decode($data['scene_edits'], true, 16, JSON_THROW_ON_ERROR), 'matte'=>$data['matte'],
                    ] : []);
                return response($bytes)->withHeaders(['Content-Type' => 'video/mp4',
                    'Content-Length' => strlen($bytes), 'Cache-Control' => 'private, no-store', 'X-Content-SHA256' => hash('sha256', $bytes)]);
            } catch (\UnexpectedValueException $error) {
                return response()->json(['message' => $error->getMessage()], 422);
            }
        }
        $data = $request->validate([
            'brief_id' => ['required', 'uuid'], 'title' => ['required', 'string', 'max:140'],
            'description' => ['nullable', 'string', 'max:778'], 'price' => ['nullable', 'string', 'max:80'],
            'hours' => ['required', 'integer', 'in:1,3,6,12,24'],
            'portrait_asset' => ['nullable','file','max:40960','mimetypes:video/mp4'],
            'poster' => ['nullable', 'required_with:movie_y', 'file', 'max:768', 'mimetypes:image/jpeg'],
            'movie_y' => ['nullable', 'required_with:poster', 'integer', 'in:0,288,560,112,432'],
            'asset' => ['required', 'file', 'max:40960', 'mimetypes:image/jpeg,image/png,image/webp,video/mp4'],
        ]);
        $file = $data['asset'];
        $details = ['title' => $data['title'], 'description' => $data['description'] ?? '', 'price' => $data['price'] ?? '',
            'hours' => (int) $data['hours'], 'distribution' => 'all_enabled_destinations'];
        try {
            $path = $file->getRealPath();
            $mime = $file->getMimeType();
            $prepare = new PromoteCreativePreparation;
            $poster = $request->file('poster')?->getRealPath();
            $approvedPortrait = $request->file('portrait_asset')?->getRealPath();
            if ($approvedPortrait !== null) {
                if ($mime !== 'video/mp4' || $poster !== null || filesize($approvedPortrait)+filesize($path)>41943040)
                    throw new \UnexpectedValueException('Shorten the video so both formats fit within 40 MiB.');
                $prepare->checkExport($approvedPortrait,true);
                if(hash_file('sha256',$path)!==hash_file('sha256',$approvedPortrait)) $prepare->checkExport($path);
                $details['responsive_portrait'] = true;
                $details['approved_portrait'] = hash_file('sha256',$approvedPortrait);
            }
            if ($approvedPortrait !== null) {
                $saved=$prepare->offerCard($details['title'],$details['price'],
                    fn(?string $short)=>$library->save($shop,$data['brief_id'],$details,$path,$mime,$approvedPortrait,$short));
            } else {
            $saved = $prepare->prepare($path, $mime,
                fn (string $portrait) => $prepare->offerCard($details['title'], $details['price'],
                    fn (?string $short) => $library->save($shop, $data['brief_id'], $details, $poster ? $portrait : $path, $mime, $approvedPortrait ?? $portrait, $short)),
                $poster, (int) ($data['movie_y'] ?? 0));
            }
        } catch (\UnexpectedValueException|\LengthException $e) {
            return response()->json(['error' => 'unsupported_media', 'message' => $e->getMessage()], 422);
        } catch (\OverflowException $e) {
            return response()->json(['error' => 'storage_full'], 507);
        } catch (\DomainException $e) {
            return response()->json(['error' => 'brief_conflict'], 409);
        }

        return response()->json($saved + ['design_applied' => $poster !== null, 'portrait_approved' => $approvedPortrait !== null])->header('Cache-Control', 'no-store');
    }
}
