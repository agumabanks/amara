import 'dart:convert';
import 'dart:math' as math;
import 'media_edit_sheet.dart';
import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../../bridge/agent_channel.dart';
import '../../widgets/friendly_error.dart';

class UploadedOfferSheet extends StatefulWidget {
  const UploadedOfferSheet({super.key, this.copyId});
  final String? copyId;
  @override
  State<UploadedOfferSheet> createState() => _UploadedOfferSheetState();
}

class _UploadedOfferSheetState extends State<UploadedOfferSheet> {
  final title = TextEditingController(),
      description = TextEditingController(),
      price = TextEditingController(),
      brand = TextEditingController(),
      cta = TextEditingController(text: 'Ask for details');
  Map<String, dynamic>? identity, finished, logo;
  final media = <Map<String, dynamic>>[];
  final mediaInfos = <String, Map<String, dynamic>>{};
  String aspect = 'portrait';
  static const aspects = {
    'portrait': 'Portrait · 9:16',
    'feed': 'Feed · 4:5',
    'square': 'Square · 1:1',
    'landscape': 'Landscape · 16:9',
  };
  double get canvasRatio => switch (aspect) {
    'feed' => 4 / 5,
    'square' => 1,
    'landscape' => 16 / 9,
    _ => 9 / 16,
  };
  final previews = <int, Uint8List>{};
  int hours = 6, count = 5, design = 0;
  bool busy = false, scratch = false, detailsOpen = false;
  String suggestedTitle = '';
  double photoSeconds = 2.5;
  String? preparation;
  String? reviewedMovie, reviewedPortrait;
  bool get motion => scratch && media.isNotEmpty;
  double get totalSeconds => media.fold(
    0,
    (n, item) =>
        n +
        (item['mimeType'] == 'video/mp4'
            ? ((item['trimEnd'] as num?)?.toDouble() ??
                      (mediaInfos[item['uri']]?['duration'] as num?)
                          ?.toDouble() ??
                      0) -
                  ((item['trimStart'] as num?)?.toDouble() ?? 0)
            : photoSeconds),
  );

  String mediaTitle(String name) {
    final words = name
        .replaceFirst(RegExp(r'\.[^.]+$'), '')
        .replaceAll(RegExp(r'[-_]+'), ' ')
        .trim();
    if (words.isEmpty ||
        RegExp(
          r'^(img|vid|dsc|pxl|screenshot|whatsapp|amara|[0-9])',
          caseSensitive: false,
        ).hasMatch(words) ||
        RegExp(r'[a-f0-9]{12,}', caseSensitive: false).hasMatch(words))
      return 'Take a look';
    return words.characters.take(120).toString();
  }

  String align = 'left';
  String? error;

  @override
  void initState() {
    super.initState();
    if (widget.copyId != null) {
      scratch = true;
      run(() async {
        final shop = await AgentChannel.promoteUploadContext(
          copyId: widget.copyId,
        );
        if (shop['recipe'] == null)
          throw StateError('Open this design in its original shop.');
        final copy = jsonDecode(shop.remove('recipe') as String) as Map;
        identity = shop;
        title.text = copy['title'];
        price.text = copy['price'];
        description.text = copy['description'];
        brand.text = copy['brand'] ?? '';
        cta.text = copy['cta'] ?? 'Ask for details';
        aspect = copy['aspect'] ?? 'portrait';
        hours = copy['hours'];
        align = copy['align'];
        design = copy['design'];
        count = copy['count'];
        photoSeconds = (copy['photoSeconds'] as num?)?.toDouble() ?? 2.5;
        media.addAll(
          (copy['media'] as List).map((v) => Map<String, dynamic>.from(v)),
        );
        if (copy['badge'] != null)
          logo = Map<String, dynamic>.from(copy['badge']);
        await loadInfos();
      });
    }
  }

  @override
  void dispose() {
    title.dispose();
    description.dispose();
    price.dispose();
    brand.dispose();
    cta.dispose();
    super.dispose();
  }

  String _uploadError(PlatformException failure) {
    final message = (failure.message ?? '').toLowerCase();
    if (message.contains('price label'))
      return 'Shorten the price label. Keep full pricing terms in details.';
    if (message.contains('both formats'))
      return 'Shorten the video so both formats fit within 40 MiB.';
    if (message.contains('storage_full') ||
        message.contains('storage is full')) {
      return 'Your ad storage is full. Free some space before adding this ad.';
    }
    if (message.contains('brief_conflict')) {
      return 'This offer was already saved. Close it and create a new campaign for your changes.';
    }
    if (message.contains('40 mib') || message.contains('413')) {
      return 'Choose a file up to 40 MiB.';
    }
    if (message.contains('60 seconds'))
      return 'Choose a video up to 60 seconds.';
    if (message.contains('megapixels'))
      return 'Choose an image up to 24 megapixels.';
    if (message.contains('unsupported_media') ||
        message.contains('readable') ||
        message.contains('decode') ||
        message.contains('file not found') ||
        message.contains('filenotfound') ||
        message.contains('permission denial')) {
      return 'Choose this media again. Use JPG, PNG, WebP or MP4.';
    }
    return friendlyError(
      failure,
      fallback: 'Couldn’t prepare this ad. Try again.',
    );
  }

  Future<void> run(Future<void> Function() action) async {
    if (busy) return;
    setState(() {
      busy = true;
      preparation = 'Preparing your ad…';
      error = null;
    });
    try {
      await action();
    } on PlatformException catch (e) {
      if (mounted) setState(() => error = _uploadError(e));
    } on StateError catch (e) {
      if (mounted) setState(() => error = e.message);
    } catch (_) {
      if (mounted)
        setState(() => error = 'Couldn’t open this creative. Try again.');
    } finally {
      if (mounted)
        setState(() {
          busy = false;
          preparation = null;
        });
    }
  }

  Future<void> pick({bool badge = false}) => run(() async {
    final shop = await AgentChannel.promoteUploadContext();
    if (identity != null && identity!['scope'] != shop['scope'])
      throw StateError('Your shop changed. Reopen this offer.');
    final batch = scratch && !badge;
    final items = batch
        ? await AgentChannel.pickCampaignMedia()
        : [
            if (await AgentChannel.pickAttachment(mediaOnly: true)
                case final item?)
              item,
          ];
    if (!mounted || items.isEmpty) return;
    final selected = items.first;
    final merged = {
      for (final item in [...media, ...items]) item['uri']: item,
    }.values.toList();
    if (batch && merged.length > 5)
      throw StateError('Choose up to five items.');
    if (batch && merged.where((v) => v['mimeType'] == 'video/mp4').length > 1)
      throw StateError('Use one clip per design.');
    if (badge && selected['mimeType'] == 'video/mp4')
      throw StateError('Choose an image for your logo.');
    identity ??= shop..remove('recipe');
    change(() {
      if (!badge &&
          (!scratch || media.isEmpty) &&
          (title.text.trim().isEmpty || title.text == suggestedTitle)) {
        suggestedTitle = mediaTitle(selected['name']?.toString() ?? '');
        title.text = suggestedTitle;
      }
      if (!scratch) {
        finished = selected;
      } else if (badge) {
        logo = selected;
      } else {
        media
          ..clear()
          ..addAll(merged);
      }
    });
    if (scratch) await loadInfos();
  });

  Future<void> loadInfos() async {
    for (final item in media) {
      final uri = item['uri'] as String;
      if (mediaInfos.containsKey(uri)) continue;
      try {
        final info = await AgentChannel.promoteMediaInfo(
          uri,
          aspect: aspect,
          design: design,
        );
        mediaInfos[uri] = info;
        if (item['mimeType'] == 'video/mp4' &&
            item['trimEnd'] == null &&
            (info['duration'] as num? ?? 0) > 0) {
          item['trimStart'] = 0.0;
          item['trimEnd'] = math.min(
            (info['duration'] as num).toDouble(),
            math.max(
              1.0,
              60 -
                  media.where((v) => v['mimeType'] != 'video/mp4').length *
                      photoSeconds,
            ),
          );
        }
      } on PlatformException {
        mediaInfos[uri] = {};
      }
    }
  }

  Future<void> editScene(int index) async {
    if (busy) return;
    final item = media[index];
    Map<String, dynamic>? info;
    await run(() async {
      info = await AgentChannel.promoteMediaInfo(
        item['uri'],
        aspect: aspect,
        design: design,
        atSeconds: (item['trimStart'] as num?)?.toDouble() ?? 0,
      );
    });
    if (!mounted || info == null) return;
    final edited = await showModalBottomSheet<Map<String, dynamic>>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      showDragHandle: true,
      builder: (_) => PromoteMediaEditor(
        item: item,
        info: info!,
        aspect: aspect,
        design: design,
      ),
    );
    if (edited != null && mounted) {
      final target = media.indexWhere((v) => v['uri'] == item['uri']);
      if (target >= 0) change(() => media[target] = edited);
    }
  }

  Map<String, dynamic> brief(int index) => {
    ...identity!,
    'uri': scratch ? media.first['uri'] : finished!['uri'],
    'title': title.text.trim(),
    'description': description.text.trim(),
    'price': price.text.trim(),
    'hours': hours,
    if (scratch) ...{
      'layoutVersion': 2,
      'aspect': aspect,
      'brand': brand.text.trim(),
      'cta': cta.text.trim(),
      'design': index,
      'count': count,
      'align': align,
      'media': media,
      'badge': logo,
      'photoSeconds': photoSeconds,
      'sources': media.map((v) => v['uri']).toList(),
      'logo': logo?['uri'],
    },
  };

  Future<void> preview(int index) => run(() async {
    setState(() {
      if (index != design) {
        reviewedMovie = null;
        reviewedPortrait = null;
      }
      design = index;
    });
    for (var offset = 0; offset < count; offset++) {
      final next = (index + offset) % count;
      if (previews.containsKey(next)) continue;
      final bytes = await AgentChannel.previewOfferDesign(brief(next));
      if (!mounted) return;
      setState(() {
        previews[next] = bytes;
        preparation = 'Preparing designs · ${previews.length} of $count';
      });
    }
  });
  Future<void> save() => run(() async {
    final result = await AgentChannel.savePromoteAsset({
      ...brief(design),
      if (motion) 'reviewedMovie': reviewedMovie!,
      if (motion && aspect != 'portrait') 'reviewedPortrait': reviewedPortrait!,
      if (scratch) 'approvedArtwork': previews[design]!,
    });
    if (mounted) Navigator.of(context).pop(result['active'] == true);
  });
  void change(VoidCallback update) => setState(() {
    update();
    reviewedMovie = null;
    reviewedPortrait = null;
    previews.clear();
    error = null;
  });

  @override
  Widget build(BuildContext context) {
    final ready =
        !busy &&
        (scratch ? media.isNotEmpty : finished != null) &&
        title.text.trim().isNotEmpty &&
        (!motion || totalSeconds <= 60.05);
    final selected = previews[design];
    return SingleChildScrollView(
      padding: EdgeInsets.fromLTRB(
        20,
        0,
        20,
        MediaQuery.viewInsetsOf(context).bottom + 24,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        mainAxisSize: MainAxisSize.min,
        children: [
          Text(
            'What’s your next ad?',
            style: Theme.of(context).textTheme.headlineSmall,
          ),
          const SizedBox(height: 12),
          CupertinoSlidingSegmentedControl<bool>(
            groupValue: scratch,
            children: const {
              false: Text('Finished ad'),
              true: Text('Create with Amara'),
            },
            onValueChanged: (v) {
              if (!busy && v != null) change(() => scratch = v);
            },
          ),
          if (scratch && media.length < 5)
            ListTile(
              contentPadding: EdgeInsets.zero,
              leading: const Icon(CupertinoIcons.photo),
              title: Text(
                scratch
                    ? (media.isEmpty
                          ? 'Add campaign media'
                          : 'Add another asset')
                    : finished?['name']?.toString() ??
                          'Choose a photo or video',
              ),
              subtitle: scratch
                  ? const Text('Select up to five items, including one video')
                  : null,
              onTap: busy ? null : () => pick(),
            ),
          if (scratch) ...[
            if (media.isNotEmpty) ...[
              const Text('Your scenes · Tap a photo to edit. Hold to reorder.'),
              SizedBox(
                height:
                    224 +
                    math.max(
                          0,
                          MediaQuery.textScalerOf(context).scale(14) - 14,
                        ) *
                        3,
                child: ReorderableListView(
                  scrollDirection: Axis.horizontal,
                  buildDefaultDragHandles: false,
                  onReorder: (oldIndex, newIndex) {
                    if (!busy)
                      change(() {
                        if (newIndex > oldIndex) newIndex--;
                        media.insert(newIndex, media.removeAt(oldIndex));
                      });
                  },
                  children: [
                    for (var i = 0; i < media.length; i++)
                      ReorderableDelayedDragStartListener(
                        key: ValueKey(media[i]['uri']),
                        index: i,
                        enabled: !busy,
                        child: SizedBox(
                          width: 224,
                          child: Card(
                            child: Padding(
                              padding: const EdgeInsets.all(8),
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.stretch,
                                children: [
                                  InkWell(
                                    onTap: busy ? null : () => editScene(i),
                                    child: SizedBox(
                                      height: 100,
                                      child: Stack(
                                        fit: StackFit.expand,
                                        children: [
                                          ColoredBox(
                                            color: const Color(0xff202526),
                                            child:
                                                mediaInfos[media[i]['uri']]?['thumbnail']
                                                    is Uint8List
                                                ? Image.memory(
                                                    mediaInfos[media[i]['uri']]!['thumbnail']
                                                        as Uint8List,
                                                    fit: BoxFit.contain,
                                                    cacheWidth: 256,
                                                    excludeFromSemantics: true,
                                                  )
                                                : Icon(
                                                    media[i]['mimeType'] ==
                                                            'video/mp4'
                                                        ? Icons
                                                              .play_circle_outline
                                                        : Icons.photo_outlined,
                                                  ),
                                          ),
                                          Positioned(
                                            left: 4,
                                            top: 4,
                                            child: CircleAvatar(
                                              radius: 13,
                                              child: Text('${i + 1}'),
                                            ),
                                          ),
                                        ],
                                      ),
                                    ),
                                  ),
                                  Text(
                                    media[i]['name'] ?? 'Asset',
                                    maxLines: 1,
                                    overflow: TextOverflow.ellipsis,
                                  ),
                                  Text(
                                    media[i]['mimeType'] == 'video/mp4'
                                        ? 'Video · trim and frame'
                                        : 'Photo · $photoSeconds seconds',
                                    maxLines: 1,
                                  ),
                                  Row(
                                    mainAxisAlignment:
                                        MainAxisAlignment.spaceBetween,
                                    children: [
                                      IconButton(
                                        tooltip: 'Move scene ${i + 1} earlier',
                                        icon: const Icon(Icons.arrow_back),
                                        onPressed: busy || i == 0
                                            ? null
                                            : () => change(() {
                                                media.insert(
                                                  i - 1,
                                                  media.removeAt(i),
                                                );
                                              }),
                                      ),
                                      IconButton(
                                        tooltip: 'Move scene ${i + 1} later',
                                        icon: const Icon(Icons.arrow_forward),
                                        onPressed: busy || i == media.length - 1
                                            ? null
                                            : () => change(() {
                                                media.insert(
                                                  i + 1,
                                                  media.removeAt(i),
                                                );
                                              }),
                                      ),
                                      IconButton(
                                        tooltip: 'Edit scene ${i + 1}',
                                        icon: const Icon(Icons.tune),
                                        onPressed: busy
                                            ? null
                                            : () => editScene(i),
                                      ),
                                      IconButton(
                                        tooltip: 'Remove asset',
                                        icon: const Icon(Icons.close),
                                        onPressed: busy
                                            ? null
                                            : () => change(
                                                () => media.removeAt(i),
                                              ),
                                      ),
                                    ],
                                  ),
                                ],
                              ),
                            ),
                          ),
                        ),
                      ),
                  ],
                ),
              ),
              DropdownButtonFormField<String>(
                initialValue: aspect,
                isExpanded: true,
                decoration: const InputDecoration(labelText: 'Canvas'),
                items: aspects.entries
                    .map(
                      (e) =>
                          DropdownMenuItem(value: e.key, child: Text(e.value)),
                    )
                    .toList(),
                onChanged: busy
                    ? null
                    : (v) {
                        if (v != null) change(() => aspect = v);
                      },
              ),
              const Text(
                'Vertical channels use a separately composed portrait version. Review both formats before launch.',
              ),
            ],
            if (motion && media.any((item) => item['mimeType'] != 'video/mp4'))
              DropdownButtonFormField<double>(
                isExpanded: true,
                initialValue: photoSeconds,
                decoration: const InputDecoration(labelText: 'Photo pacing'),
                items: [1.5, 2.5, 4.0, 6.0]
                    .map(
                      (n) => DropdownMenuItem(
                        value: n,
                        child: Text('$n seconds per photo'),
                      ),
                    )
                    .toList(),
                onChanged: busy
                    ? null
                    : (v) {
                        if (v != null) change(() => photoSeconds = v);
                      },
              ),
            ListTile(
              contentPadding: EdgeInsets.zero,
              leading: const Icon(Icons.branding_watermark_outlined),
              title: Text(logo?['name'] ?? 'Add logo (optional)'),
              onTap: busy ? null : () => pick(badge: true),
              trailing: logo == null
                  ? null
                  : IconButton(
                      tooltip: 'Remove logo',
                      icon: const Icon(Icons.close),
                      onPressed: busy ? null : () => change(() => logo = null),
                    ),
            ),
          ],
          if (!scratch)
            ListTile(
              contentPadding: EdgeInsets.zero,
              leading: Icon(
                finished == null
                    ? CupertinoIcons.clock
                    : CupertinoIcons.check_mark_circled_solid,
              ),
              title: Text(
                finished == null ? 'Boost for $hours hours' : title.text,
              ),
              subtitle: Text(
                finished == null
                    ? 'Change duration or add details'
                    : '$hours-hour boost · Edit details',
              ),
              trailing: Icon(
                detailsOpen
                    ? CupertinoIcons.chevron_up
                    : CupertinoIcons.chevron_down,
              ),
              onTap: busy
                  ? null
                  : () => setState(() => detailsOpen = !detailsOpen),
            ),
          if (!scratch && detailsOpen && finished != null)
            TextButton(
              onPressed: busy ? null : () => pick(),
              child: const Text('Change photo or video'),
            ),
          if (scratch || detailsOpen)
            for (final field in [
              (title, 'Offer title', 140),
              (
                description,
                scratch
                    ? 'Features and details (optional)'
                    : 'Details (optional)',
                778,
              ),
              (price, 'Price and currency (optional)', 80),
            ])
              TextField(
                controller: field.$1,
                enabled: !busy,
                maxLength: field.$3,
                maxLines: field.$1 == description ? 2 : 1,
                onChanged: (_) => change(() {}),
                decoration: InputDecoration(labelText: field.$2),
              ),
          if (scratch) ...[
            TextField(
              controller: brand,
              enabled: !busy,
              maxLength: 60,
              onChanged: (_) => change(() {}),
              decoration: const InputDecoration(
                labelText: 'Brand name (optional)',
              ),
            ),
            TextField(
              controller: cta,
              enabled: !busy,
              maxLength: 60,
              onChanged: (_) => change(() {}),
              decoration: const InputDecoration(labelText: 'Call to action'),
            ),
            const Text(
              'Keep visual copy short. Full details stay in the campaign caption.',
            ),
            CupertinoSlidingSegmentedControl<int>(
              groupValue: count,
              children: {
                for (final n in [5, 10, 20]) n: Text('$n designs'),
              },
              onValueChanged: (v) {
                if (!busy && v != null)
                  change(() {
                    count = v;
                    design = design % count;
                  });
              },
            ),
            const SizedBox(height: 10),
            CupertinoSlidingSegmentedControl<String>(
              groupValue: align,
              children: const {
                'left': Text('Left'),
                'center': Text('Center'),
                'right': Text('Right'),
              },
              onValueChanged: (v) {
                if (!busy && v != null) change(() => align = v);
              },
            ),
            if (selected == null)
              OutlinedButton(
                onPressed: ready ? () => preview(design) : null,
                child: const Text('Preview designs'),
              )
            else ...[
              const SizedBox(height: 12),
              Center(
                child: ConstrainedBox(
                  constraints: const BoxConstraints(maxHeight: 440),
                  child: AspectRatio(
                    aspectRatio: canvasRatio,
                    child: Image.memory(
                      selected,
                      fit: BoxFit.contain,
                      semanticLabel: 'Selected ad design',
                    ),
                  ),
                ),
              ),
              SizedBox(
                height: 76,
                child: ListView.separated(
                  scrollDirection: Axis.horizontal,
                  itemCount: count,
                  separatorBuilder: (_, _) => const SizedBox(width: 4),
                  itemBuilder: (context, i) {
                    final art = previews[i];
                    return SizedBox(
                      width: 48,
                      child: Semantics(
                        button: true,
                        selected: i == design,
                        label: 'Select design ${i + 1}',
                        child: InkWell(
                          onTap: busy || art == null
                              ? null
                              : () => setState(() {
                                  reviewedMovie = null;
                                  reviewedPortrait = null;
                                  design = i;
                                }),
                          child: DecoratedBox(
                            decoration: BoxDecoration(
                              border: Border.all(
                                width: 2,
                                color: i == design
                                    ? Theme.of(context).colorScheme.primary
                                    : Colors.transparent,
                              ),
                            ),
                            child: Padding(
                              padding: const EdgeInsets.all(2),
                              child: art == null
                                  ? const SizedBox()
                                  : Image.memory(
                                      art,
                                      cacheWidth: 96,
                                      excludeFromSemantics: true,
                                    ),
                            ),
                          ),
                        ),
                      ),
                    );
                  },
                ),
              ),
              Row(
                mainAxisAlignment: MainAxisAlignment.center,
                children: [
                  IconButton(
                    tooltip: 'Previous design',
                    onPressed: busy
                        ? null
                        : () => preview((design - 1 + count) % count),
                    icon: const Icon(CupertinoIcons.chevron_left),
                  ),
                  Flexible(
                    child: Text(
                      '${const ['Spotlight', 'Editorial', 'Split', 'Gallery', 'Bold'][design % 5]} · ${design + 1} of $count',
                    ),
                  ),
                  IconButton(
                    tooltip: 'Next design',
                    onPressed: busy
                        ? null
                        : () => preview((design + 1) % count),
                    icon: const Icon(CupertinoIcons.chevron_right),
                  ),
                ],
              ),
            ],
          ],
          if (scratch && selected != null)
            Text(
              'YouTube Shorts uses a separate title and price card.',
              style: Theme.of(context).textTheme.bodySmall,
            ),
          if (scratch || detailsOpen)
            DropdownButton<int>(
              value: hours,
              isExpanded: true,
              items: [1, 3, 6, 12, 24]
                  .map(
                    (n) => DropdownMenuItem(
                      value: n,
                      child: Text('$n-hour boost'),
                    ),
                  )
                  .toList(),
              onChanged: busy ? null : (v) => setState(() => hours = v!),
            ),
          if (motion)
            Text(
              '${totalSeconds.toStringAsFixed(1)} seconds · Review required after every edit',
            ),
          if (motion && totalSeconds > 60.05)
            const Text(
              'Trim the clip or shorten photo pacing to keep the ad under 60 seconds.',
            ),
          if (error != null)
            Text(
              error!,
              style: TextStyle(color: Theme.of(context).colorScheme.error),
            ),
          if (busy) ...[
            const LinearProgressIndicator(),
            Semantics(
              liveRegion: true,
              child: Text(preparation ?? 'Preparing your ad…'),
            ),
          ],
          if (error?.contains('Open Terminal') == true)
            TextButton.icon(
              onPressed: busy
                  ? null
                  : () => run(AgentChannel.openPromoteTerminal),
              icon: const Icon(Icons.open_in_new),
              label: const Text('Verify shop in Terminal'),
            ),
          FilledButton(
            onPressed: !scratch && finished == null && !busy
                ? () => pick()
                : ready && motion && selected != null && reviewedMovie == null
                ? () => run(() async {
                    final uri = await AgentChannel.reviewOfferMovie(
                      brief(design),
                    );
                    if (mounted) setState(() => reviewedMovie = uri);
                  })
                : ready &&
                      motion &&
                      aspect != 'portrait' &&
                      reviewedPortrait == null &&
                      selected != null
                ? () => run(() async {
                    final uri = await AgentChannel.reviewOfferMovie({
                      ...brief(design),
                      'aspect': 'portrait',
                      'previewLabel': 'Portrait version',
                    });
                    if (mounted) setState(() => reviewedPortrait = uri);
                  })
                : ready && (!scratch || selected != null)
                ? save
                : null,
            child: busy
                ? const CupertinoActivityIndicator()
                : Text(
                    !scratch && finished == null
                        ? 'Choose your ad'
                        : motion && selected != null && reviewedMovie == null
                        ? 'Review video'
                        : motion &&
                              selected != null &&
                              reviewedMovie != null &&
                              aspect != 'portrait' &&
                              reviewedPortrait == null
                        ? 'Review portrait version'
                        : 'Start boost',
                  ),
          ),
        ],
      ),
    );
  }
}
