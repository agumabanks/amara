import 'dart:convert';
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
      price = TextEditingController();
  Map<String, dynamic>? identity, finished, logo;
  final media = <Map<String, dynamic>>[];
  final previews = <int, Uint8List>{};
  int hours = 6, count = 5, design = 0;
  bool busy = false, scratch = false, detailsOpen = false;
  String suggestedTitle = '';
  double photoSeconds = 2.5;
  String? preparation;
  String? reviewedMovie;
  bool get motion =>
      scratch &&
      (media.length > 1 || media.any((v) => v['mimeType'] == 'video/mp4'));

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
      });
    }
  }

  @override
  void dispose() {
    title.dispose();
    description.dispose();
    price.dispose();
    super.dispose();
  }

  String _uploadError(PlatformException failure) {
    final message = (failure.message ?? '').toLowerCase();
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
  });

  Map<String, dynamic> brief(int index) => {
    ...identity!,
    'uri': scratch ? media.first['uri'] : finished!['uri'],
    'title': title.text.trim(),
    'description': description.text.trim(),
    'price': price.text.trim(),
    'hours': hours,
    if (scratch) ...{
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
      if (index != design) reviewedMovie = null;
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
      if (scratch) 'approvedArtwork': previews[design]!,
    });
    if (mounted) Navigator.of(context).pop(result['active'] == true);
  });
  void change(VoidCallback update) => setState(() {
    update();
    reviewedMovie = null;
    previews.clear();
    error = null;
  });

  @override
  Widget build(BuildContext context) {
    final ready =
        !busy &&
        (scratch ? media.isNotEmpty : finished != null) &&
        title.text.trim().isNotEmpty;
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
            for (var i = 0; i < media.length; i++)
              ListTile(
                dense: true,
                leading: CircleAvatar(child: Text('${i + 1}')),
                title: Text(media[i]['name'] ?? 'Asset'),
                subtitle: Text(
                  media[i]['mimeType'] == 'video/mp4'
                      ? 'Video · original duration and audio'
                      : 'Photo · $photoSeconds seconds',
                ),
                trailing: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    IconButton(
                      tooltip: 'Move scene ${i + 1} earlier',
                      icon: const Icon(Icons.arrow_upward),
                      onPressed: busy || i == 0
                          ? null
                          : () => change(() {
                              final item = media.removeAt(i);
                              media.insert(i - 1, item);
                            }),
                    ),
                    IconButton(
                      tooltip: 'Move scene ${i + 1} later',
                      icon: const Icon(Icons.arrow_downward),
                      onPressed: busy || i == media.length - 1
                          ? null
                          : () => change(() {
                              final item = media.removeAt(i);
                              media.insert(i + 1, item);
                            }),
                    ),
                    IconButton(
                      tooltip: 'Remove asset',
                      icon: const Icon(Icons.close),
                      onPressed: busy
                          ? null
                          : () => change(() => media.removeAt(i)),
                    ),
                  ],
                ),
              ),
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
              Image.memory(
                selected,
                height: 320,
                fit: BoxFit.contain,
                semanticLabel: 'Selected ad design',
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
                  Text('Design ${design + 1} of $count'),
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
                        : 'Start boost',
                  ),
          ),
        ],
      ),
    );
  }
}
