import 'dart:async';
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
  final salesBrief = TextEditingController();
  final sticker = TextEditingController();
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
  Uint8List? previousPreview;
  bool previewFailed = false;
  int hours = 6, count = 5, design = 4;
  bool simple = true, aiBusy = false, infoLoading = false, reviewing = false;
  int revision = 0, aiTicket = 0, ideaIndex = 0;
  Timer? previewTimer, aiTimer;
  List<Map<String, dynamic>> ideas = [], ideaAssets = [];
  String arrangement = 'single',
      transition = 'dissolve',
      treatment = 'clean',
      background = 'ambient',
      motionStyle = 'gentle';
  String visualDescription = '', aiNote = '';

  bool busy = false, scratch = false, detailsOpen = false;
  String suggestedTitle = '';
  double photoSeconds = 2.5;
  String? preparation;
  String? reviewedMovie, reviewedPortrait;
  bool get motion => scratch && media.isNotEmpty;
  String? get clipIssue {
    if (!scratch) return null;
    for (final item in media.where((v) => v['mimeType'] == 'video/mp4')) {
      final duration =
          (mediaInfos[item['uri']]?['duration'] as num?)?.toDouble() ?? 0;
      if (duration <= 0)
        return 'Couldn’t read this clip. Check it again or replace it.';
      final start = (item['trimStart'] as num?)?.toDouble() ?? 0;
      final end = (item['trimEnd'] as num?)?.toDouble() ?? duration;
      if (math.min(end, duration) - start < .5)
        return 'Use at least half a second from each clip.';
    }
    return null;
  }

  Widget clipMessage(String issue) => Column(
    children: [
      Text(issue),
      if (issue.startsWith('Couldn’t read'))
        TextButton(
          onPressed: busy || infoLoading ? null : () => run(finishInfos),
          child: const Text('Check clips again'),
        ),
    ],
  );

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
      run(() => restore(copyId: widget.copyId));
    } else {
      unawaited(loadDrafts());
    }
  }

  List<Map<String, dynamic>> savedDrafts = [];
  String? draftsScope;
  bool draftsUnavailable = false;

  Future<void> loadDrafts() async {
    try {
      final result = await AgentChannel.promoteEditorDrafts();
      if (!mounted) return;
      setState(() {
        draftsUnavailable = false;
        draftsScope = result['scope'] as String;
        savedDrafts = (result['drafts'] as List)
            .map((row) => Map<String, dynamic>.from(row as Map))
            .toList();
      });
    } catch (_) {
      if (mounted)
        setState(() {
          draftsUnavailable = true;
          savedDrafts = [];
          draftsScope = null;
        });
    }
  }

  Future<void> restore({String? copyId, String? draftId}) async {
    final shop = await AgentChannel.promoteUploadContext(
      copyId: copyId,
      draftId: draftId,
      scope: draftsScope,
    );
    if (!mounted) return;
    if (shop['recipe'] == null)
      throw StateError('Open this design in its original shop.');
    final copy = jsonDecode(shop.remove('recipe') as String) as Map;
    identity = shop;
    scratch = copy['scratch'] != false;
    hours = copy['hours'];
    suggestedTitle = copy['suggestedTitle'] ?? '';
    if (!scratch) {
      finished = Map<String, dynamic>.from(copy['finished']);
      title.text = copy['title'];
      description.text = copy['description'];
      price.text = copy['price'];
      try {
        mediaInfos[finished!['uri']] = await AgentChannel.promoteMediaInfo(
          finished!['uri'],
        );
      } on PlatformException {
        throw StateError('Choose this ad again to restore its media.');
      }
      return;
    }
    title.text = copy['title'];
    price.text = copy['price'];
    description.text = copy['description'];
    brand.text = copy['brand'] ?? '';
    cta.text = copy['cta'] ?? 'Ask for details';
    aspect = copy['aspect'] ?? 'portrait';
    align = copy['align'];
    count = copy['count'];
    selectIdeaDesign(copy['design']);
    photoSeconds = (copy['photoSeconds'] as num?)?.toDouble() ?? 2.5;
    salesBrief.text = copy['salesBrief'] ?? copy['description'] ?? '';
    arrangement = copy['arrangement'] ?? 'single';
    transition = copy['transition'] ?? 'dissolve';
    treatment = copy['treatment'] ?? 'clean';
    background = copy['background'] ?? 'ambient';
    motionStyle = copy['motion'] ?? 'gentle';
    visualDescription = copy['visualDescription'] ?? '';
    sticker.text = copy['sticker'] ?? '';
    media.addAll(
      (copy['media'] as List).map((v) => Map<String, dynamic>.from(v)),
    );
    if (copy['badge'] != null) logo = Map<String, dynamic>.from(copy['badge']);
    await loadInfos();
    if (simple) await refreshFirstPreview();
  }

  @override
  void dispose() {
    previewTimer?.cancel();
    aiTimer?.cancel();
    salesBrief.dispose();
    sticker.dispose();
    title.dispose();
    description.dispose();
    price.dispose();
    brand.dispose();
    cta.dispose();
    super.dispose();
  }

  String _uploadError(PlatformException failure) {
    final message = (failure.message ?? '').toLowerCase();
    if (message.contains('shorten the headline'))
      return 'Shorten the headline for this design. Keep full details in the caption.';
    if (message.contains('shorten the brand name'))
      return 'Use a shorter brand name or choose a wider design.';
    if (message.contains('shorten the call to action'))
      return 'Shorten the call to action or choose a wider design.';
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
    final merged = [...media];
    for (final item in items) {
      if (!merged.any((v) => v['uri'] == item['uri'])) merged.add(item);
    }
    if (batch && merged.length > 5)
      throw StateError('Choose up to five items.');
    if (batch && merged.where((v) => v['mimeType'] == 'video/mp4').length > 2)
      throw StateError('Use up to two clips per design.');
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
      ideas.clear();
      previousPreview = null;
      if (!scratch) {
        finished = selected;
      } else if (badge) {
        logo = selected;
      } else {
        media
          ..clear()
          ..addAll(
            merged.map(
              (v) => {
                ...v,
                'sceneId':
                    v['sceneId'] ??
                    '${DateTime.now().microsecondsSinceEpoch}-${v['uri']}',
              },
            ),
          );
      }
    });
    if (scratch) {
      if (simple) {
        await refreshFirstPreview();
        unawaited(finishInfos());
      } else {
        await loadInfos();
      }
    } else {
      try {
        mediaInfos[selected['uri']] = await AgentChannel.promoteMediaInfo(
          selected['uri'],
        );
      } catch (_) {}
    }
  });

  Future<void> loadInfos() async {
    for (final item in List.of(media)) {
      final uri = item['uri'] as String;
      try {
        final info =
            mediaInfos[uri] ??
            await AgentChannel.promoteMediaInfo(
              uri,
              aspect: aspect,
              design: design,
            );
        if (item['mimeType'] != 'video/mp4' ||
            (info['duration'] as num? ?? 0) > 0) {
          mediaInfos[uri] = info;
        }
        if (item['mimeType'] == 'video/mp4' &&
            item['trimEnd'] == null &&
            (info['duration'] as num? ?? 0) > 0) {
          final duration = (info['duration'] as num).toDouble();
          final start = ((item['trimStart'] as num?)?.toDouble() ?? 0).clamp(
            0.0,
            duration,
          );
          item['trimStart'] = start;
          item['trimEnd'] =
              start +
              math.min(
                math.min(6.0, duration - start),
                math.max(
                  1.0,
                  60 -
                      media.where((v) => v['mimeType'] != 'video/mp4').length *
                          photoSeconds,
                ),
              );
        }
      } on PlatformException {
        // A temporary picker or codec error can recover on the next read.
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
        arrangement: arrangement,
        assetCount: media.length,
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
        arrangement: arrangement,
        assetCount: media.length,
      ),
    );
    if (edited != null && mounted) {
      final target = media.indexWhere(
        (v) => item['sceneId'] != null
            ? v['sceneId'] == item['sceneId']
            : v['uri'] == item['uri'],
      );
      if (target >= 0)
        change(() {
          media[target] = edited;
          ideas.clear();
        });
    }
  }

  Map<String, dynamic> brief(int index) => {
    ...identity!,
    'uri': scratch ? media.first['uri'] : finished!['uri'],
    'title': title.text.trim(),
    'description': description.text.trim(),
    'price': price.text.trim(),
    'hours': hours,
    'captionOrder': 'title-price-details',
    if (scratch) ...{
      'layoutVersion': 3,
      'aspect': aspect,
      'arrangement': arrangement,
      'transition': transition,
      'treatment': treatment,
      'background': background,
      'motion': motionStyle,
      'sticker': sticker.text.trim(),
      if (visualDescription.isNotEmpty) 'visualDescription': visualDescription,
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
  Future<void> saveDraft() => run(() async {
    pausePlanner();
    await AgentChannel.savePromoteEditorDraft({
      ...brief(design),
      'scratch': scratch,
      'salesBrief': salesBrief.text,
      'suggestedTitle': suggestedTitle,
      if (!scratch) 'finished': finished,
    });
    if (mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Draft saved on this phone.')),
      );
      Navigator.of(context).pop();
    }
  });

  Widget draftButton() => TextButton.icon(
    onPressed: busy || infoLoading ? null : saveDraft,
    icon: const Icon(Icons.bookmark_border),
    label: const Text('Save draft & close'),
  );

  Future<void> save() => run(() async {
    final result = await AgentChannel.savePromoteAsset({
      ...brief(design),
      if (motion) 'reviewedMovie': reviewedMovie!,
      if (motion && aspect != 'portrait') 'reviewedPortrait': reviewedPortrait!,
      if (scratch) 'approvedArtwork': previews[design]!,
    });
    if (mounted) Navigator.of(context).pop(result['active'] == true);
  });
  void change(VoidCallback update) {
    revision++;
    setState(() {
      update();
      previewFailed = false;
      reviewedMovie = null;
      reviewedPortrait = null;
      previews.clear();
      error = null;
    });
    previewTimer?.cancel();
    if (simple && scratch && media.isNotEmpty) {
      previewTimer = Timer(const Duration(milliseconds: 180), () {
        if (mounted && !reviewing) unawaited(refreshFirstPreview());
      });
    }
  }

  Future<void> finishInfos() async {
    if (mounted) setState(() => infoLoading = true);
    try {
      await loadInfos();
    } finally {
      if (mounted) setState(() => infoLoading = false);
    }
  }

  Future<void> refreshFirstPreview() async {
    if (media.isEmpty || !scratch || identity == null) return;
    previewTimer?.cancel();
    final ticket = revision;
    final watch = Stopwatch()..start();
    Uint8List art;
    try {
      art = await AgentChannel.previewOfferDesign({
        ...brief(design),
        'draftPreview': true,
      });
    } catch (failure) {
      if (mounted && ticket == revision) {
        setState(() {
          previewFailed = true;
          error = failure is PlatformException
              ? _uploadError(failure)
              : 'Couldn’t preview this media. Replace it or adjust the design.';
        });
      }
      return;
    }
    if (!mounted || ticket != revision) return;
    setState(() {
      previewFailed = false;
      previews[design] = art;
      previousPreview = art;
    });
    // Numeric latency only, never merchant text or media paths.
    debugPrint('PromoteStudio first_preview_ms=${watch.elapsedMilliseconds}');
  }

  Future<void> askAi() async {
    if (aiBusy ||
        !scratch ||
        media.isEmpty ||
        salesBrief.text.trim().isEmpty ||
        identity == null)
      return;
    aiTimer?.cancel();
    final ticket = ++aiTicket, atRevision = revision;
    final submittedBrief = salesBrief.text.trim();
    final assets = media.map((v) => Map<String, dynamic>.from(v)).toList();
    setState(() {
      aiBusy = true;
      aiNote = 'Amara is creating three ideas…';
    });
    try {
      final plan = await AgentChannel.planPromoteAd({
        'scope': identity!['scope'],
        'brief': submittedBrief,
        'assets': [
          for (final item in assets)
            {
              'mimeType': item['mimeType'],
              'width': mediaInfos[item['uri']]?['width'] ?? 0,
              'height': mediaInfos[item['uri']]?['height'] ?? 0,
              'duration': mediaInfos[item['uri']]?['duration'] ?? 0,
            },
        ],
      });
      if (!mounted ||
          ticket != aiTicket ||
          atRevision != revision ||
          reviewing ||
          reviewedMovie != null)
        return;
      ideas = (plan['variants'] as List)
          .map((v) => Map<String, dynamic>.from(v))
          .toList();
      ideaAssets = assets;
      aiNote = plan['assisted'] == true
          ? 'Three ideas from your details'
          : (plan['reason'] ?? 'Instant ideas are ready');
      applyIdea(0);
    } catch (_) {
      if (mounted && ticket == aiTicket)
        setState(
          () => aiNote = 'Your draft is ready. AI can retry when connected.',
        );
    } finally {
      if (mounted && ticket == aiTicket) {
        setState(() {
          aiBusy = false;
          if (aiNote == 'Amara is creating three ideas…') aiNote = '';
        });
        if (simple &&
            !reviewing &&
            reviewedMovie == null &&
            submittedBrief != salesBrief.text.trim() &&
            salesBrief.text.trim().isNotEmpty) {
          aiTimer?.cancel();
          aiTimer = Timer(const Duration(milliseconds: 400), askAi);
        }
      }
    }
  }

  void briefChanged(String value) {
    change(() {
      description.text = value.trim();
      final facts = value
          .trim()
          .split(RegExp(r'[\n;]+|(?<=[.!?])\s+'))
          .map((fact) => fact.trim().replaceFirst(RegExp(r'[.!]+$'), ''))
          .toList();
      final currency = RegExp(
        r'(?:(?:UGX|USD|KES|TZS|EUR|GBP|USh|Shs|\$)\s*[0-9][0-9,.]*|[0-9][0-9,.]*\s*/=)',
        caseSensitive: false,
      );
      final generic = RegExp(
        r'^(?:new stock|just arrived|available now|special offer|sale|shop now|take a look|explore this offer)$',
        caseSensitive: false,
      );
      title.text =
          facts
              .where(
                (fact) =>
                    fact.isNotEmpty &&
                    fact.length <= 52 &&
                    !currency.hasMatch(fact) &&
                    !generic.hasMatch(fact),
              )
              .firstOrNull ??
          (suggestedTitle.isEmpty ? 'Explore this offer' : suggestedTitle);
      price.text = '';
      final matches = currency.allMatches(value).toList();
      if (matches.length == 1) {
        final amount = matches.single
            .group(0)!
            .replaceFirst(RegExp(r'[.,]+$'), '');
        final standalone = RegExp(
          '^(?:price[: ]+)?${RegExp.escape(amount)}\$',
          caseSensitive: false,
        );
        if (amount.length <= 26 && facts.any(standalone.hasMatch))
          price.text = amount;
      }
      sticker.clear();
      visualDescription = '';
      ideas.clear();
    });
    aiTimer?.cancel();
    if (value.trim().isNotEmpty)
      aiTimer = Timer(const Duration(milliseconds: 1100), () {
        if (mounted) unawaited(askAi());
      });
  }

  void selectIdeaDesign(int index) {
    design = index.clamp(0, 19);
    if (design >= count) count = design < 10 ? 10 : 20;
  }

  void applyIdea(int index) {
    if (ideas.isEmpty) {
      change(() {
        ideaIndex = index;
        selectIdeaDesign([4, 4, 7][index]);
        arrangement = media.length < 2
            ? 'single'
            : ['single', 'collage', 'pip'][index];
        transition = index == 2 ? 'slide' : 'dissolve';
        treatment = index == 1 ? 'warm' : 'clean';
      });
      return;
    }
    final row = ideas[index];
    final current = {
      for (final item in media) (item['sceneId'] ?? item['uri']): item,
    };
    if (ideaAssets.any((v) => !current.containsKey(v['sceneId'] ?? v['uri'])))
      return;
    change(() {
      ideaIndex = index;
      title.text = row['headline'];
      price.text = row['price'];
      cta.text = row['cta'];
      sticker.text = row['sticker'];
      visualDescription = row['visualDescription'];
      selectIdeaDesign((row['design'] as num).toInt());
      arrangement = row['arrangement'];
      transition = row['transition'];
      treatment = row['treatment'];
      background = row['background'];
      motionStyle = row['motion'];
      photoSeconds = (row['photoSeconds'] as num).toDouble();
      final order = (row['order'] as List).cast<int>();
      media
        ..clear()
        ..addAll(
          order.map(
            (i) => Map<String, dynamic>.from(
              current[ideaAssets[i]['sceneId'] ?? ideaAssets[i]['uri']]!,
            ),
          ),
        );
      for (final item in media.where((v) => v['mimeType'] == 'video/mp4')) {
        final original = ideaAssets.firstWhere(
          (v) => (v['sceneId'] ?? v['uri']) == (item['sceneId'] ?? item['uri']),
        );
        final start = (original['trimStart'] as num?)?.toDouble() ?? 0;
        final end =
            (original['trimEnd'] as num?)?.toDouble() ??
            (mediaInfos[item['uri']]?['duration'] as num?)?.toDouble() ??
            6;
        item['trimStart'] = start;
        item['trimEnd'] = math.min(
          end,
          start + (row['clipSeconds'] as num).toDouble(),
        );
      }
    });
  }

  Future<void> replaceScene(int index) => run(() async {
    final replacement = await AgentChannel.pickAttachment(mediaOnly: true);
    if (!mounted || replacement == null) return;
    final next = [...media]..[index] = replacement;
    if (next.where((v) => v['mimeType'] == 'video/mp4').length > 2)
      throw StateError('Use up to two clips.');
    mediaInfos.remove(replacement['uri']);
    change(() {
      media[index] = {
        ...replacement,
        'sceneId': '${DateTime.now().microsecondsSinceEpoch}',
      };
      ideas.clear();
    });
    await loadInfos();
    if (simple) await refreshFirstPreview();
  });

  bool canSplit(Map<String, dynamic> item) {
    final start = (item['trimStart'] as num?)?.toDouble() ?? 0;
    final end =
        (item['trimEnd'] as num?)?.toDouble() ??
        (mediaInfos[item['uri']]?['duration'] as num?)?.toDouble() ??
        0;
    return item['mimeType'] == 'video/mp4' &&
        end - start >= 1 &&
        media.length < 5 &&
        media.where((v) => v['mimeType'] == 'video/mp4').length < 2;
  }

  void splitScene(int index) {
    final item = media[index];
    final start = (item['trimStart'] as num?)?.toDouble() ?? 0;
    final end =
        (item['trimEnd'] as num?)?.toDouble() ??
        (mediaInfos[item['uri']]?['duration'] as num?)?.toDouble() ??
        0;
    if (!canSplit(item)) return;
    change(() {
      final stamp = DateTime.now().microsecondsSinceEpoch;
      media[index] = {
        ...item,
        'sceneId': '$stamp-a',
        'trimStart': start,
        'trimEnd': (start + end) / 2,
      };
      media.insert(index + 1, {
        ...item,
        'sceneId': '$stamp-b',
        'trimStart': (start + end) / 2,
        'trimEnd': end,
      });
      ideas.clear();
    });
  }

  void pausePlanner() {
    aiTimer?.cancel();
    aiTicket++;
    if (aiBusy) {
      setState(() {
        aiBusy = false;
        aiNote = '';
      });
    }
  }

  Future<void> sceneActions(int index) async {
    pausePlanner();
    final action = await showModalBottomSheet<String>(
      context: context,
      showDragHandle: true,
      builder: (context) => SafeArea(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            ListTile(
              title: const Text('Replace image or clip'),
              leading: const Icon(Icons.swap_horiz),
              onTap: () => Navigator.pop(context, 'replace'),
            ),
            ListTile(
              title: const Text('Crop, trim & frame'),
              leading: const Icon(Icons.crop),
              onTap: () => Navigator.pop(context, 'edit'),
            ),
            if (canSplit(media[index]))
              ListTile(
                title: const Text('Split clip at midpoint'),
                leading: const Icon(Icons.content_cut),
                onTap: () => Navigator.pop(context, 'split'),
              ),
            if (index > 0)
              ListTile(
                title: const Text('Move earlier'),
                leading: const Icon(Icons.arrow_back),
                onTap: () => Navigator.pop(context, 'earlier'),
              ),
            if (index + 1 < media.length)
              ListTile(
                title: const Text('Move later'),
                leading: const Icon(Icons.arrow_forward),
                onTap: () => Navigator.pop(context, 'later'),
              ),
            ListTile(
              title: const Text('Remove scene'),
              leading: const Icon(Icons.delete_outline),
              onTap: () => Navigator.pop(context, 'remove'),
            ),
          ],
        ),
      ),
    );
    if (!mounted) return;
    switch (action) {
      case 'replace':
        await replaceScene(index);
      case 'edit':
        await editScene(index);
      case 'split':
        splitScene(index);
      case 'earlier':
        change(() => media.insert(index - 1, media.removeAt(index)));
      case 'later':
        change(() => media.insert(index + 1, media.removeAt(index)));
      case 'remove':
        change(() {
          media.removeAt(index);
          ideas.clear();
        });
    }
  }

  Future<void> reviewSimple() => run(() async {
    pausePlanner();
    setState(() {
      reviewing = true;
    });
    try {
      if (reviewedMovie == null) {
        final uri = await AgentChannel.reviewOfferMovie(brief(design));
        if (!mounted || uri == null) return;
        setState(() => reviewedMovie = uri);
      }
      if (aspect != 'portrait' && reviewedPortrait == null) {
        final uri = await AgentChannel.reviewOfferMovie({
          ...brief(design),
          'aspect': 'portrait',
          'previewLabel': 'Portrait version',
        });
        if (mounted && uri != null) setState(() => reviewedPortrait = uri);
      }
    } finally {
      if (mounted) setState(() => reviewing = false);
    }
  });

  void openTools() {
    pausePlanner();
    revision++;
    setState(() {
      simple = false;
      if (media.isEmpty) design = 0;
      if (reviewedMovie == null) previews.clear();
    });
  }

  Widget buildStudio(BuildContext context) {
    final picked = scratch ? media.isNotEmpty : finished != null;
    final art = previews[design];
    final display = art ?? previousPreview;
    final ready =
        !busy &&
        !infoLoading &&
        picked &&
        title.text.trim().isNotEmpty &&
        clipIssue == null &&
        (!scratch || totalSeconds <= 60);
    final approved =
        reviewedMovie != null &&
        (aspect == 'portrait' || reviewedPortrait != null);
    final info = !scratch && finished != null
        ? mediaInfos[finished!['uri']]
        : null;
    Widget chip(String text, VoidCallback action, IconData icon) => ActionChip(
      avatar: Icon(icon, size: 18),
      label: Text(text),
      onPressed: busy ? null : action,
    );
    return SafeArea(
      child: SingleChildScrollView(
        padding: EdgeInsets.fromLTRB(
          20,
          8,
          20,
          24 + MediaQuery.viewInsetsOf(context).bottom,
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          mainAxisSize: MainAxisSize.min,
          children: [
            Text(
              picked
                  ? (scratch ? 'Your ad' : 'Your finished ad')
                  : 'Create an ad',
              style: Theme.of(context).textTheme.headlineSmall,
            ),
            const SizedBox(height: 8),
            if (!picked) ...[
              const Text('Add photos or clips. Amara creates the first draft.'),
              const SizedBox(height: 20),
              FilledButton.icon(
                onPressed: busy
                    ? null
                    : () {
                        setState(() => scratch = true);
                        pick();
                      },
                icon: const Icon(Icons.auto_awesome),
                label: const Text('Choose photos & videos'),
              ),
              const SizedBox(height: 8),
              OutlinedButton.icon(
                onPressed: busy
                    ? null
                    : () {
                        setState(() => scratch = false);
                        pick();
                      },
                icon: const Icon(Icons.check_circle_outline),
                label: const Text('Use a finished ad'),
              ),
              TextButton(
                onPressed: busy ? null : openTools,
                child: const Text('Advanced editor'),
              ),
              for (final draft in savedDrafts)
                ListTile(
                  title: Text(draft['title']),
                  subtitle: const Text('Continue saved draft'),
                  onTap: busy
                      ? null
                      : () => run(() => restore(draftId: draft['id'])),
                  trailing: IconButton(
                    tooltip: 'Delete saved draft',
                    icon: const Icon(Icons.delete_outline),
                    onPressed: busy
                        ? null
                        : () => run(() async {
                            await AgentChannel.deletePromoteEditorDraft(
                              draftsScope!,
                              draft['id'],
                            );
                            await loadDrafts();
                          }),
                  ),
                ),
              if (draftsUnavailable)
                TextButton(
                  onPressed: loadDrafts,
                  child: const Text('Retry saved drafts'),
                ),
            ] else ...[
              const SizedBox(height: 12),
              if (scratch)
                Center(
                  child: ConstrainedBox(
                    constraints: BoxConstraints(
                      maxHeight: math.min(
                        280.0,
                        MediaQuery.sizeOf(context).height * .30,
                      ),
                    ),
                    child: AspectRatio(
                      aspectRatio: canvasRatio,
                      child: previewFailed
                          ? Center(
                              child: OutlinedButton.icon(
                                onPressed: busy
                                    ? null
                                    : () => run(refreshFirstPreview),
                                icon: const Icon(Icons.refresh),
                                label: const Text('Retry preview'),
                              ),
                            )
                          : display != null
                          ? Image.memory(
                              display,
                              fit: BoxFit.contain,
                              semanticLabel: 'Your ad preview',
                            )
                          : const Center(child: CircularProgressIndicator()),
                    ),
                  ),
                ),
              if (!scratch && info?['thumbnail'] is Uint8List)
                SizedBox(
                  height: 230,
                  child: Image.memory(
                    info!['thumbnail'] as Uint8List,
                    fit: BoxFit.contain,
                  ),
                ),
              FilledButton(
                onPressed: !ready || (scratch && art == null)
                    ? null
                    : scratch && !approved
                    ? reviewSimple
                    : save,
                child: Text(
                  scratch && !approved
                      ? (reviewedMovie != null
                            ? 'Review story version'
                            : 'Review ad')
                      : 'Start boost',
                ),
              ),
              if (scratch) ...[
                const SizedBox(height: 10),
                TextField(
                  controller: salesBrief,
                  enabled: !busy,
                  maxLength: 778,
                  maxLines: 2,
                  onChanged: briefChanged,
                  onSubmitted: (_) => askAi(),
                  decoration: const InputDecoration(
                    labelText: 'What are we selling?',
                    hintText: 'Product, price, offer and key features…',
                    counterText: '',
                  ),
                ),
                Row(
                  children: [
                    if (aiBusy)
                      const Padding(
                        padding: EdgeInsets.all(8),
                        child: SizedBox(
                          width: 16,
                          height: 16,
                          child: CircularProgressIndicator(strokeWidth: 2),
                        ),
                      ),
                    Expanded(
                      child: Text(
                        aiNote.isEmpty
                            ? 'AI uses the details you share.'
                            : aiNote,
                        style: Theme.of(context).textTheme.bodySmall,
                      ),
                    ),
                    IconButton(
                      tooltip: 'Improve with AI',
                      onPressed:
                          busy || aiBusy || salesBrief.text.trim().isEmpty
                          ? null
                          : askAi,
                      icon: const Icon(Icons.auto_awesome),
                    ),
                  ],
                ),
                Wrap(
                  spacing: 8,
                  runSpacing: 4,
                  children: [
                    for (var i = 0; i < 3; i++)
                      ChoiceChip(
                        label: Text(
                          ideas.isEmpty
                              ? (media.length > 1
                                    ? [
                                        'Spotlight',
                                        'Collage',
                                        'Picture in picture',
                                      ]
                                    : [
                                        'Spotlight',
                                        'Editorial',
                                        'Split layout',
                                      ])[i]
                              : ideas[i]['name'],
                        ),
                        selected: ideaIndex == i,
                        onSelected: busy ? null : (_) => applyIdea(i),
                      ),
                  ],
                ),
                const SizedBox(height: 8),
                SizedBox(
                  height: 88,
                  child: ReorderableListView(
                    scrollDirection: Axis.horizontal,
                    buildDefaultDragHandles: false,
                    onReorder: (a, b) {
                      if (!busy)
                        change(() {
                          if (b > a) b--;
                          media.insert(b, media.removeAt(a));
                        });
                    },
                    children: [
                      for (var i = 0; i < media.length; i++)
                        ReorderableDelayedDragStartListener(
                          key: ValueKey(media[i]['sceneId'] ?? media[i]['uri']),
                          index: i,
                          child: SizedBox(
                            width: 88,
                            child: Padding(
                              padding: const EdgeInsets.only(right: 8),
                              child: Semantics(
                                label: 'Edit scene ${i + 1}',
                                button: true,
                                child: InkWell(
                                  onTap: busy ? null : () => sceneActions(i),
                                  child: ClipRRect(
                                    borderRadius: BorderRadius.circular(12),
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
                                                  excludeFromSemantics: true,
                                                )
                                              : const Icon(
                                                  Icons.image_outlined,
                                                ),
                                        ),
                                        Positioned(
                                          left: 4,
                                          top: 4,
                                          child: CircleAvatar(
                                            radius: 10,
                                            child: Text(
                                              '${i + 1}',
                                              style: const TextStyle(
                                                fontSize: 11,
                                              ),
                                            ),
                                          ),
                                        ),
                                        if (media[i]['mimeType'] == 'video/mp4')
                                          const Positioned(
                                            right: 4,
                                            bottom: 4,
                                            child: Icon(
                                              Icons.play_circle_fill,
                                              size: 20,
                                            ),
                                          ),
                                      ],
                                    ),
                                  ),
                                ),
                              ),
                            ),
                          ),
                        ),
                    ],
                  ),
                ),
                Wrap(
                  spacing: 8,
                  runSpacing: 4,
                  children: [
                    if (media.length < 5)
                      chip(
                        'Add media',
                        () => pick(),
                        Icons.add_photo_alternate_outlined,
                      ),
                    chip('Edit & effects', openTools, Icons.tune),
                    chip(aspects[aspect]!, openTools, Icons.aspect_ratio),
                  ],
                ),
                ExpansionTile(
                  tilePadding: EdgeInsets.zero,
                  title: const Text('Post caption'),
                  children: [
                    Align(
                      alignment: Alignment.centerLeft,
                      child: Text(
                        [
                          title.text,
                          price.text,
                          description.text,
                        ].where((v) => v.trim().isNotEmpty).join('\n'),
                      ),
                    ),
                  ],
                ),
              ] else ...[
                Text(
                  title.text,
                  style: Theme.of(context).textTheme.titleMedium,
                ),
                TextButton(
                  onPressed: busy ? null : () => pick(),
                  child: const Text('Replace ad'),
                ),
                TextButton(
                  onPressed: busy
                      ? null
                      : () {
                          detailsOpen = true;
                          openTools();
                        },
                  child: const Text('Edit caption'),
                ),
              ],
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
              if (scratch)
                Text(
                  infoLoading
                      ? 'Checking your media…'
                      : '${totalSeconds.toStringAsFixed(1)} seconds · ${arrangement == 'single'
                            ? 'Product focus'
                            : arrangement == 'pip'
                            ? 'Picture in picture'
                            : 'Collage'}',
                  style: Theme.of(context).textTheme.bodySmall,
                ),
              if (!infoLoading && clipIssue != null) clipMessage(clipIssue!),
              if (scratch && totalSeconds > 60)
                const Text(
                  'Trim a clip or shorten the pacing to keep the ad under 60 seconds.',
                ),
              const SizedBox(height: 10),
              Text(
                scratch
                    ? 'Review the video and caption before starting.'
                    : 'Uses your supplied ad. No AI redesign.',
                style: Theme.of(context).textTheme.bodySmall,
              ),
              draftButton(),
            ],
            if (busy) ...[
              const SizedBox(height: 8),
              const LinearProgressIndicator(),
              Text(preparation ?? 'Preparing your ad…'),
            ],
            if (error != null)
              Text(
                error!,
                style: TextStyle(color: Theme.of(context).colorScheme.error),
              ),
            if (error?.contains('Open Terminal') == true)
              TextButton(
                onPressed: busy
                    ? null
                    : () => run(AgentChannel.openPromoteTerminal),
                child: const Text('Verify shop in Terminal'),
              ),
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) =>
      simple ? buildStudio(context) : buildAdvanced(context);

  Widget buildAdvanced(BuildContext context) {
    final ready =
        !busy &&
        (scratch ? media.isNotEmpty : finished != null) &&
        title.text.trim().isNotEmpty &&
        !infoLoading &&
        clipIssue == null &&
        (!motion || totalSeconds <= 60);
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
          TextButton.icon(
            onPressed: busy
                ? null
                : () {
                    salesBrief.text = description.text;
                    setState(() => simple = true);
                    if (scratch && media.isNotEmpty)
                      unawaited(run(refreshFirstPreview));
                  },
            icon: const Icon(Icons.arrow_back),
            label: const Text('Back to ad'),
          ),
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
                  ? const Text(
                      'Select up to five items, including two video scenes',
                    )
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
                        key: ValueKey(media[i]['sceneId'] ?? media[i]['uri']),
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
                onChanged: (_) => change(() {
                  if (field.$1 == description) visualDescription = '';
                }),
                decoration: InputDecoration(
                  labelText: field.$2,
                  hintText: field.$1 == price ? '100,000/=' : null,
                ),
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
            TextField(
              controller: sticker,
              enabled: !busy,
              maxLength: 28,
              onChanged: (_) => change(() {}),
              decoration: const InputDecoration(
                labelText: 'Sale sticker (only an actual offer)',
              ),
            ),
            for (final control
                in <
                  (String, String, Map<String, String>, void Function(String))
                >[
                  (
                    'Arrangement',
                    arrangement,
                    {
                      'single': 'Product focus',
                      'collage': 'Collage',
                      'pip': 'Picture in picture',
                    },
                    (v) => change(() => arrangement = v),
                  ),
                  (
                    'Transition',
                    transition,
                    {
                      'dissolve': 'Blend',
                      'slide': 'Slide',
                      'wipe': 'Wipe',
                      'cut': 'Cut',
                    },
                    (v) => change(() => transition = v),
                  ),
                  (
                    'Filter',
                    treatment,
                    {
                      'clean': 'Original',
                      'warm': 'Warm',
                      'vivid': 'Vivid',
                      'mono': 'Monochrome',
                    },
                    (v) => change(() => treatment = v),
                  ),
                  (
                    'Background',
                    background,
                    {'solid': 'Solid colour', 'ambient': 'Soft image'},
                    (v) => change(() => background = v),
                  ),
                  (
                    'Animation',
                    motionStyle,
                    {'still': 'Still', 'gentle': 'Gentle motion'},
                    (v) => change(() => motionStyle = v),
                  ),
                ])
              DropdownButtonFormField<String>(
                initialValue: control.$2,
                decoration: InputDecoration(labelText: control.$1),
                isExpanded: true,
                items: control.$3.entries
                    .map(
                      (e) =>
                          DropdownMenuItem(value: e.key, child: Text(e.value)),
                    )
                    .toList(),
                onChanged: busy
                    ? null
                    : (v) {
                        if (v != null) control.$4(v);
                      },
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
          if (!infoLoading && clipIssue != null) clipMessage(clipIssue!),
          if (motion && totalSeconds > 60)
            const Text(
              'Trim the clip or shorten photo pacing to keep the ad under 60 seconds.',
            ),
          if (error != null)
            Text(
              error!,
              style: TextStyle(color: Theme.of(context).colorScheme.error),
            ),
          if (identity != null &&
              (scratch ? media.isNotEmpty : finished != null))
            draftButton(),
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
