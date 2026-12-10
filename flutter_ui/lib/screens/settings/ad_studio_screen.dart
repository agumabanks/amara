import '../../widgets/friendly_error.dart';
import 'ad_template_gallery.dart';
import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../../bridge/agent_channel.dart';

class AdStudioScreen extends StatefulWidget {
  const AdStudioScreen({super.key});
  @override
  State<AdStudioScreen> createState() => _AdStudioScreenState();
}

class _AdStudioScreenState extends State<AdStudioScreen> {
  Map<String, dynamic>? _data;
  Map<String, dynamic> _settings = {};
  String _channel = 'groups';
  String _sampleChannel = 'groups';
  final Set<String> _compareTemplates = {};
  bool _comparisonMode = false;
  List<Map<String, dynamic>> _comparisons = [];
  String? _previewProgress;
  List<Map<String, dynamic>> get _designs {
    final row = _channels.singleWhere((c) => c['id'] == _channel);
    final metadata = (row['templateDefinitions'] as List? ?? const [])
        .map((e) => Map<String, dynamic>.from(e as Map))
        .toList();
    return _templates
        .map(
          (id) => metadata.firstWhere(
            (d) => d['id'] == id,
            orElse: () => {
              'id': id,
              'name': _name(id),
              'collection': 'Original',
              'description': 'Preview this design with your own offering.',
              'isNew': false,
            },
          ),
        )
        .toList();
  }

  String _templateName(String id) => _data == null || !_templates.contains(id)
      ? _name(id)
      : _designs.singleWhere((d) => d['id'] == id)['name'] as String;
  void _clearPreview() {
    _preview = null;
    _comparisons = [];
    _previewProgress = null;
  }

  late Future<List<Map<String, dynamic>>> _templateDefinitions;
  String? _error, _listing, _previewTemplate;
  bool? _publishingPaused;
  bool _savingPublishing = false;
  bool _publishingReadFailed = false;
  int _publishingRead = 0;
  bool _dirty = false, _busy = false, _loadingCatalogue = false;
  List<Map<String, dynamic>>? _catalogue;
  Map<String, dynamic>? _preview;
  final Map<String, Future<Uint8List>> _samples = {};
  final Map<String, Future<Uint8List>> _thumbnails = {};
  int _generation = 0;
  Future<Map<String, dynamic>>? _libraryRequest;
  String get _scope => _data!['scope'] as String;
  Map<String, dynamic> get _options =>
      (_settings['channels'] as Map)[_channel] as Map<String, dynamic>;
  List<Map<String, dynamic>> get _channels => (_data!['channels'] as List)
      .map((e) => Map<String, dynamic>.from(e as Map))
      .toList();
  List<String> get _templates => List<String>.from(
    _channels.singleWhere((e) => e['id'] == _channel)['templates'] as List,
  );
  List<String> get _enabled => List<String>.from(_options['templates'] as List);
  String get _chosenPreviewTemplate =>
      _previewTemplate ?? _enabled.firstOrNull ?? _templates.first;

  @override
  void initState() {
    super.initState();
    _loadTemplateDefinitions();
    _load();
    _loadPublishingPause();
  }

  void _loadTemplateDefinitions() {
    _templateDefinitions = AgentChannel.adStudioTemplates()
        .timeout(const Duration(seconds: 6))
        .catchError((Object _) => <Map<String, dynamic>>[]);
  }

  Future<void> _loadPublishingPause() async {
    final read = ++_publishingRead;
    setState(() {
      _publishingPaused = null;
      _publishingReadFailed = false;
    });
    try {
      final paused = await AgentChannel.adPublishingPaused().timeout(
        const Duration(seconds: 6),
      );
      if (!mounted || read != _publishingRead) return;
      setState(() {
        _publishingPaused = paused;
        _publishingReadFailed = paused == null;
      });
    } catch (_) {
      if (mounted && read == _publishingRead) {
        setState(() => _publishingReadFailed = true);
      }
    }
  }

  Future<void> _setPublishingPaused(bool pause) async {
    if (_savingPublishing ||
        _publishingPaused == null ||
        _publishingPaused == pause)
      return;
    setState(() => _savingPublishing = true);
    try {
      if (!pause) {
        final confirmed = await showDialog<bool>(
          context: context,
          builder: (context) => AlertDialog(
            title: const Text('Resume scheduled ads?'),
            content: const Text(
              'Enabled channels can publish eligible ads on their schedules.',
            ),
            actions: [
              TextButton(
                onPressed: () => Navigator.pop(context, false),
                child: const Text('Cancel'),
              ),
              FilledButton(
                onPressed: () => Navigator.pop(context, true),
                child: const Text('Resume ads'),
              ),
            ],
          ),
        );
        if (confirmed != true || !mounted) return;
      }
      if (!await AgentChannel.setAmaraSetting('adPublishingHold', pause)) {
        throw StateError('Setting was rejected');
      }
      if (mounted) await _loadPublishingPause();
    } catch (_) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text(
              pause
                  ? 'Could not pause ads. Check the publishing status and try again.'
                  : 'Could not resume ads. Check the publishing status and try again.',
            ),
          ),
        );
        await _loadPublishingPause();
      }
    } finally {
      if (mounted) setState(() => _savingPublishing = false);
    }
  }

  Widget _publishingControl() {
    final paused = _publishingPaused;
    final status = paused == null
        ? (_publishingReadFailed
              ? 'Publishing status unavailable'
              : 'Checking publishing status…')
        : (paused ? 'Ad publishing paused' : 'Ad publishing enabled');
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 6),
      child: SizedBox(
        width: double.infinity,
        child: Wrap(
          alignment: WrapAlignment.spaceBetween,
          crossAxisAlignment: WrapCrossAlignment.center,
          spacing: 12,
          runSpacing: 4,
          children: [
            Semantics(liveRegion: true, child: Text(status)),
            if (paused != null)
              TextButton.icon(
                onPressed: _savingPublishing
                    ? null
                    : () => _setPublishingPaused(!paused),
                icon: Icon(paused ? Icons.play_arrow : Icons.pause),
                label: Text(paused ? 'Resume ads' : 'Pause ads'),
              )
            else if (_publishingReadFailed)
              TextButton(
                onPressed: _loadPublishingPause,
                child: const Text('Retry status'),
              ),
          ],
        ),
      ),
    );
  }

  String _message(Object e) =>
      friendlyError(e, fallback: 'Ad Studio is unavailable. Try again.');
  Future<void> _load() async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final data = await AgentChannel.adStudio(
        includeLibrary: false,
      ).timeout(const Duration(seconds: 12));
      if (!mounted) return;
      setState(() {
        _data = data;
        _libraryRequest = null;
        _settings = Map<String, dynamic>.from(
          jsonDecode(jsonEncode(data['settings'])) as Map,
        );
        _dirty = false;
        _catalogue = null;
        _clearPreview();
        _compareTemplates.clear();
        _listing = null;
        _thumbnails.clear();
        _generation++;
      });
    } catch (e) {
      if (mounted)
        setState(() {
          _data = null;
          _settings = {};
          _catalogue = null;
          _preview = null;
          _libraryRequest = null;
          _thumbnails.clear();
          _generation++;
          _error = _message(e);
        });
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  void _change(String key, dynamic value) => setState(() {
    _options[key] = value;
    _dirty = true;
    _clearPreview();
    _error = null;
    _generation++;
  });
  Future<bool> _save() async {
    if (_busy) return false;
    final channels = Map<String, dynamic>.from(_settings['channels'] as Map);
    for (final entry in channels.entries) {
      final options = entry.value as Map;
      if (options['enabled'] == true &&
          (options['templates'] as List).isEmpty) {
        setState(
          () => _error =
              'Choose at least one template for ${_channels.singleWhere((c) => c['id'] == entry.key)['label']}, or switch that channel off.',
        );
        return false;
      }
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final saved = await AgentChannel.saveAdStudio(
        _scope,
        _settings['revision'] as int,
        Map<String, dynamic>.from(_settings['channels'] as Map),
      );
      if (!mounted) return false;
      setState(() {
        _settings = Map<String, dynamic>.from(
          jsonDecode(jsonEncode(saved)) as Map,
        );
        _dirty = false;
      });
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text('Saved for new ads. Posting schedules are unchanged.'),
        ),
      );
      return true;
    } catch (e) {
      if (mounted) setState(() => _error = _message(e));
      return false;
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _loadCatalogue() async {
    if (_loadingCatalogue || _busy) return;
    setState(() {
      _loadingCatalogue = true;
      _error = null;
    });
    try {
      final rows = await AgentChannel.adStudioCatalogue(_scope);
      if (mounted)
        setState(() {
          _catalogue = rows;
          _listing = rows.firstOrNull?['id'] as String?;
        });
    } catch (e) {
      if (mounted) setState(() => _error = _message(e));
    } finally {
      if (mounted) setState(() => _loadingCatalogue = false);
    }
  }

  Future<void> _generate() async {
    if (_listing == null || _busy) return;
    final generation = ++_generation;
    final channel = _channel;
    final templateIds = _comparisonMode
        ? _compareTemplates.toList()
        : [_chosenPreviewTemplate];
    if (templateIds.isEmpty) return;
    final options = Map<String, dynamic>.from(
      jsonDecode(jsonEncode(_options)) as Map,
    );
    final listing = _listing!;
    setState(() {
      _busy = true;
      _error = null;
      _clearPreview();
    });
    try {
      final results = <Map<String, dynamic>>[];
      for (final template in templateIds) {
        if (!mounted || generation != _generation) return;
        setState(
          () => _previewProgress =
              'Preparing ${results.length + 1} of ${templateIds.length}…',
        );
        final result = await AgentChannel.adStudioPreview(
          _scope,
          channel,
          template,
          listing,
          options: options,
          revision: _settings['revision'] as int,
        ).timeout(const Duration(seconds: 45));
        if (results.isNotEmpty &&
            result['offerFingerprint'] != null &&
            results.first['offerFingerprint'] != result['offerFingerprint']) {
          throw PlatformException(
            code: 'STUDIO_OFFER_CHANGED',
            message: 'Offering changed during comparison',
          );
        }
        results.add(result);
      }
      if (mounted && generation == _generation)
        setState(() {
          _preview = results.first;
          _comparisons = _comparisonMode ? results : [];
        });
    } catch (e) {
      if (mounted && generation == _generation)
        setState(() => _error = _message(e));
    } finally {
      if (mounted)
        setState(() {
          _busy = false;
          _previewProgress = null;
        });
    }
  }

  Future<void> _openPreview(
    BuildContext tabContext, {
    String? template,
    bool compare = false,
  }) async {
    setState(() {
      _previewTemplate = template ?? _previewTemplate;
      _comparisonMode = compare;
      _clearPreview();
      _generation++;
    });
    DefaultTabController.of(tabContext).animateTo(2);
    if (_catalogue == null) await _loadCatalogue();
  }

  void _toggleComparison(String template) {
    if (_compareTemplates.length == 3 &&
        !_compareTemplates.contains(template)) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text('Compare up to three templates at a time.'),
        ),
      );
      return;
    }
    setState(() {
      if (!_compareTemplates.remove(template)) _compareTemplates.add(template);
      _clearPreview();
      _generation++;
    });
  }

  Future<void> _playPreview(Map<String, dynamic> preview) async {
    if (_busy || _listing == null) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final opened = await AgentChannel.adStudioPlayPreview(
        _scope,
        _channel,
        preview['template'] as String,
        _listing!,
        options: Map<String, dynamic>.from(_options),
        revision: _settings['revision'] as int,
        offerFingerprint: preview['offerFingerprint'] as String?,
      ).timeout(const Duration(minutes: 3));
      if (!opened) throw StateError('The video preview could not be opened.');
    } catch (e) {
      if (mounted) setState(() => _error = _message(e));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _editPromotion([String? productId]) async {
    if (_catalogue == null) await _loadCatalogue();
    if (!mounted || _busy || _catalogue == null) return;
    final products = _catalogue!.where((r) => r['fixedPrice'] == true).toList();
    if (products.isEmpty) {
      setState(
        () => _error =
            'A current offering with a fixed catalogue price is needed for a discount.',
      );
      return;
    }
    if (productId != null && !products.any((r) => r['id'] == productId)) {
      setState(
        () => _error =
            'This promotion product is no longer available with a fixed price. Remove its old promotion or refresh the catalogue.',
      );
      return;
    }
    final saved = Map<String, dynamic>.from(
      _options['promotions'] as Map? ?? {},
    );
    var selected = products.any((r) => r['id'] == productId)
        ? productId!
        : products.first['id'] as String;
    final previous = saved[selected] as Map?;
    final old = TextEditingController(
      text: previous?['originalPrice']?.toString() ?? '',
    );
    final start = TextEditingController(
      text: previous?['startsOn'] as String? ?? '',
    );
    final end = TextEditingController(
      text: previous?['endsOn'] as String? ?? '',
    );
    String? error;
    final route = DialogRoute<Map<String, dynamic>>(
      context: context,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, update) {
          final product = products.singleWhere((r) => r['id'] == selected);
          return AlertDialog(
            title: const Text('Discount promotion'),
            content: SizedBox(
              width: 440,
              child: SingleChildScrollView(
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Text(
                      'Confirm the real original price and promotion dates. The offer price comes from your current catalogue; update it in Soko Terminal first if needed.',
                    ),
                    const SizedBox(height: 14),
                    DropdownButtonFormField<String>(
                      initialValue: selected,
                      isExpanded: true,
                      decoration: const InputDecoration(
                        labelText: 'Promotion product',
                      ),
                      items: products
                          .map(
                            (r) => DropdownMenuItem(
                              value: r['id'] as String,
                              child: Text(
                                r['title'] as String,
                                overflow: TextOverflow.ellipsis,
                              ),
                            ),
                          )
                          .toList(),
                      onChanged: productId != null
                          ? null
                          : (value) => update(() {
                              selected = value!;
                              old.clear();
                              error = null;
                            }),
                    ),
                    const SizedBox(height: 12),
                    Text('Current offer price: ${product['price']}'),
                    TextField(
                      controller: old,
                      keyboardType: TextInputType.number,
                      decoration: const InputDecoration(
                        labelText: 'Original price (UGX)',
                        hintText: 'Before this discount',
                      ),
                    ),
                    TextField(
                      controller: start,
                      decoration: const InputDecoration(
                        labelText: 'Starts on (YYYY-MM-DD)',
                        helperText: 'All dates use Kampala time.',
                      ),
                    ),
                    TextField(
                      controller: end,
                      decoration: const InputDecoration(
                        labelText: 'Ends on (YYYY-MM-DD)',
                        helperText: 'Offer ends at the end of this day.',
                      ),
                    ),
                    const SizedBox(height: 12),
                    const Text(
                      'Saving this confirms these terms for new ads on the selected channel. It does not post an ad or change a catalogue price.',
                    ),
                    if (error != null)
                      Text(
                        error!,
                        style: TextStyle(
                          color: Theme.of(ctx).colorScheme.error,
                        ),
                      ),
                  ],
                ),
              ),
            ),
            actions: [
              TextButton(
                onPressed: () => Navigator.pop(ctx),
                child: const Text('Cancel'),
              ),
              FilledButton(
                onPressed: () {
                  final original = int.tryParse(
                    old.text.replaceAll(',', '').trim(),
                  );
                  final offer = product['priceUgx'] as int;
                  final first = DateTime.tryParse(start.text.trim());
                  final last = DateTime.tryParse(end.text.trim());
                  bool exactDate(String text, DateTime? date) =>
                      date != null &&
                      RegExp(r'^\d{4}-\d{2}-\d{2}$').hasMatch(text) &&
                      date.toIso8601String().substring(0, 10) == text;
                  if (original == null ||
                      original <= offer ||
                      original > 1000000000000 ||
                      !exactDate(start.text.trim(), first) ||
                      !exactDate(end.text.trim(), last) ||
                      last!.isBefore(first!) ||
                      last.difference(first).inDays > 366) {
                    update(
                      () => error =
                          'Use an original price above the offer price and valid start/end dates within one year.',
                    );
                    return;
                  }
                  Navigator.pop(ctx, <String, dynamic>{
                    'listingId': selected,
                    'originalPrice': original,
                    'offerPrice': offer,
                    'startsOn': start.text.trim(),
                    'endsOn': end.text.trim(),
                  });
                },
                child: const Text('Confirm terms'),
              ),
            ],
          );
        },
      ),
    );
    final result = await Navigator.of(context, rootNavigator: true).push(route);
    await route.completed;
    old.dispose();
    start.dispose();
    end.dispose();
    if (result != null && mounted) {
      saved[result['listingId'] as String] = result;
      _change('promotions', saved);
    }
  }

  String _name(String value) => value
      .replaceFirst('square-', '')
      .split('-')
      .map((v) => v.isEmpty ? v : '${v[0].toUpperCase()}${v.substring(1)}')
      .join(' ');
  Widget _image(
    Future<Uint8List> future, {
    double? height,
    VoidCallback? retry,
  }) => FutureBuilder<Uint8List>(
    future: future,
    builder: (_, snapshot) => snapshot.hasData
        ? Image.memory(
            snapshot.data!,
            fit: BoxFit.contain,
            height: height,
            gaplessPlayback: true,
          )
        : SizedBox(
            height: height ?? 150,
            child: Center(
              child: snapshot.hasError
                  ? (retry == null
                        ? const Icon(Icons.broken_image_outlined)
                        : TextButton(
                            onPressed: retry,
                            child: const Text('Retry image'),
                          ))
                  : const CircularProgressIndicator(strokeWidth: 2),
            ),
          ),
  );
  Widget _note(String text, {IconData icon = Icons.info_outline}) => Card(
    child: Padding(
      padding: const EdgeInsets.all(14),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Icon(icon, size: 19),
          const SizedBox(width: 10),
          Expanded(child: Text(text)),
        ],
      ),
    ),
  );
  Widget _sampleImage(String channel, String template, {double? height}) {
    final key = '$channel:$template';
    return _image(
      _samples.putIfAbsent(
        key,
        () => AgentChannel.adStudioSample(
          channel,
          template,
        ).timeout(const Duration(seconds: 12)),
      ),
      height: height,
      retry: () => setState(() {
        _samples.remove(key);
      }),
    );
  }

  Widget _sampleGallery() => FutureBuilder<List<Map<String, dynamic>>>(
    future: _templateDefinitions,
    builder: (context, snapshot) {
      final channels = snapshot.data?.isNotEmpty == true
          ? snapshot.data!
          : const <Map<String, dynamic>>[
              {
                'id': 'groups',
                'label': 'WhatsApp groups',
                'templates': ['square-offer-spotlight', 'square-offer-ribbon'],
              },
            ];
      final selected = channels.firstWhere(
        (channel) => channel['id'] == _sampleChannel,
        orElse: () => channels.first,
      );
      final channel = selected['id'] as String;
      return ListView(
        padding: const EdgeInsets.all(16),
        children: [
          if (_busy) const LinearProgressIndicator(),
          _note(
            _busy
                ? 'Checking your Soko Terminal business…'
                : _error ?? 'Open Soko Terminal to verify your business.',
          ),
          Align(
            alignment: Alignment.centerLeft,
            child: OutlinedButton(
              onPressed: _busy
                  ? null
                  : () {
                      _loadTemplateDefinitions();
                      _load();
                    },
              child: const Text('Retry'),
            ),
          ),
          const SizedBox(height: 18),
          Text(
            'Template samples',
            style: Theme.of(context).textTheme.titleLarge,
          ),
          const Text(
            'Browse sample artwork. Connect your shop to use your own products.',
          ),
          if (channels.length > 1)
            Wrap(
              spacing: 8,
              children: [
                for (final row in channels)
                  ChoiceChip(
                    label: Text(row['label'] as String),
                    selected: row['id'] == channel,
                    onSelected: (_) =>
                        setState(() => _sampleChannel = row['id'] as String),
                  ),
              ],
            ),
          for (final template in List<String>.from(
            selected['templates'] as List,
          ))
            Card(
              child: Column(
                children: [
                  ListTile(title: Text(_name(template))),
                  _sampleImage(channel, template, height: 220),
                ],
              ),
            ),
        ],
      );
    },
  );

  Widget _templateGallery(BuildContext tabContext) => AdTemplateGallery(
    key: ValueKey('gallery-$_channel'),
    channel: _channel,
    templates: _designs,
    enabled: _enabled,
    comparing: _compareTemplates,
    channelEnabled: _options['enabled'] == true,
    busy: _busy,
    image: (id) => _sampleImage(_channel, id),
    onChannel: (v) => _change('enabled', v),
    onUse: (id, use) {
      final next = [..._enabled];
      if (use) {
        if (!next.contains(id)) next.add(id);
      } else {
        next.remove(id);
      }
      _change('templates', next);
    },
    onPreview: (id) => _openPreview(tabContext, template: id),
    onCompare: _toggleComparison,
    onOpenComparison: () => _openPreview(tabContext, compare: true),
  );
  static const _detailLabels = {
    'showPrice': (
      'Price',
      'Show catalogue prices in the artwork, caption and video text.',
    ),
    'showPhone': (
      'Public WhatsApp number',
      'Use the verified public catalogue or business number.',
    ),
    'showLink': (
      'Shopping link',
      'Keep this enabled if the offering has no public phone number.',
    ),
    'showDescription': (
      'Supporting details',
      'Include a short, grounded catalogue fact.',
    ),
    'showHook': (
      'Attention opening',
      'Start with a relevant question or attention line.',
    ),
    'showLocation': (
      'Location hashtags',
      'Include location tags from the business catalogue.',
    ),
    'showAvailability': (
      'Availability',
      'Use the catalogue stock count when known; otherwise ask the customer to confirm.',
    ),
    'showDelivery': (
      'Delivery details',
      'Include delivery coverage and conditions from this business’s Soko Terminal settings.',
    ),
  };

  Widget _detailSwitch(MapEntry<String, (String, String)> entry) =>
      SwitchListTile(
        contentPadding: EdgeInsets.zero,
        title: Text(entry.value.$1),
        subtitle: Text(entry.value.$2),
        value: _options[entry.key] == true,
        onChanged: _busy ? null : (v) => _change(entry.key, v),
      );

  Widget _details() => ListView(
    key: const ValueKey('ad-studio-details'),
    padding: const EdgeInsets.all(16),
    children: [
      SwitchListTile(
        contentPadding: EdgeInsets.zero,
        title: const Text('Use this channel for new ads'),
        subtitle: const Text(
          'Amara rotates the designs selected in Templates.',
        ),
        value: _options['enabled'] == true,
        onChanged: _busy ? null : (v) => _change('enabled', v),
      ),
      _note(
        'Always included: the business name, offering identity and a way for customers to respond.',
        icon: Icons.lock_outline,
      ),
      for (final entry in _detailLabels.entries.take(3)) _detailSwitch(entry),
      ExpansionTile(
        key: PageStorageKey('more-ad-details-$_channel'),
        tilePadding: EdgeInsets.zero,
        title: const Text('More ad details'),
        subtitle: const Text(
          'Opening line, product facts, availability & delivery',
        ),
        children: [
          for (final entry in _detailLabels.entries.skip(3))
            _detailSwitch(entry),
        ],
      ),
      const SizedBox(height: 12),
      _note(
        'Delivery areas and charges come from this business’s Soko Terminal delivery settings. Amara uses the configured coverage and asks for a location pin when the charge depends on the address.',
      ),
      if (_channel == 'status') ...[
        const Text('Status artwork format'),
        Wrap(
          spacing: 8,
          children: ['automatic', 'photo', 'video']
              .map(
                (v) => ChoiceChip(
                  label: Text(_name(v)),
                  selected: (_options['mediaFormat'] ?? 'automatic') == v,
                  onSelected: _busy ? null : (_) => _change('mediaFormat', v),
                ),
              )
              .toList(),
        ),
      ],
      const Divider(),
      Text(
        'Discount promotions',
        style: Theme.of(context).textTheme.titleMedium,
      ),
      const Text(
        'Savings and dates appear only for confirmed offers during their promotion window. Hiding prices also hides discount amounts and percentages. Select Offer Ribbon or Offer Spotlight in Templates for the new treatments.',
      ),
      for (final entry in Map<String, dynamic>.from(
        _options['promotions'] as Map? ?? {},
      ).entries)
        ListTile(
          contentPadding: EdgeInsets.zero,
          title: Text(
            _catalogue?.where((r) => r['id'] == entry.key).firstOrNull?['title']
                    as String? ??
                'Product ${entry.key}',
          ),
          subtitle: Text(
            '${(entry.value as Map)['startsOn']} – ${(entry.value as Map)['endsOn']}',
          ),
          onTap: _busy ? null : () => _editPromotion(entry.key),
          trailing: IconButton(
            tooltip: 'Remove promotion',
            icon: const Icon(Icons.delete_outline),
            onPressed: _busy
                ? null
                : () {
                    final next = Map<String, dynamic>.from(
                      _options['promotions'] as Map,
                    );
                    next.remove(entry.key);
                    _change('promotions', next);
                  },
          ),
        ),
      OutlinedButton.icon(
        onPressed: _busy || _loadingCatalogue ? null : _editPromotion,
        icon: const Icon(Icons.local_offer_outlined),
        label: const Text('Add discount promotion'),
      ),
      const Divider(),
      const Text('Artwork theme'),
      const SizedBox(height: 10),
      Wrap(
        spacing: 8,
        children: ['automatic', 'light', 'dark']
            .map(
              (value) => ChoiceChip(
                label: Text(_name(value)),
                selected: _options['theme'] == value,
                onSelected: _busy ? null : (_) => _change('theme', value),
              ),
            )
            .toList(),
      ),
      const SizedBox(height: 16),
      _note(
        'These switches control text Amara adds. Text already printed inside a catalogue photograph remains visible. Review the preview before using that photograph.',
      ),
      const SizedBox(height: 12),
      const Text(
        'Only public catalogue details are used. Price, availability and offer terms are never invented.',
      ),
    ],
  );
  Widget _previewPanel() => ListView(
    padding: const EdgeInsets.all(16),
    children: [
      _note(
        'Preview your product with these options. Nothing is posted or saved.',
      ),
      if (_catalogue == null)
        FilledButton.icon(
          onPressed: _loadingCatalogue || _busy ? null : _loadCatalogue,
          icon: const Icon(Icons.inventory_2_outlined),
          label: Text(
            _loadingCatalogue
                ? 'Loading offerings…'
                : 'Load business offerings',
          ),
        ),
      if (_catalogue != null && _catalogue!.isEmpty)
        const Text(
          'No current offering with a usable photo and shopping route was found.',
        ),
      if (_catalogue?.isNotEmpty == true) ...[
        DropdownButtonFormField<String>(
          initialValue: _listing,
          isExpanded: true,
          decoration: const InputDecoration(labelText: 'Product or service'),
          items: _catalogue!
              .map(
                (r) => DropdownMenuItem(
                  value: r['id'] as String,
                  child: Text(
                    r['title'] as String,
                    overflow: TextOverflow.ellipsis,
                  ),
                ),
              )
              .toList(),
          onChanged: _busy
              ? null
              : (v) => setState(() {
                  _listing = v;
                  _clearPreview();
                  _generation++;
                }),
        ),
        const SizedBox(height: 16),
        if (!_comparisonMode)
          DropdownButtonFormField<String>(
            key: ValueKey('$_channel:$_previewTemplate'),
            initialValue: _chosenPreviewTemplate,
            decoration: const InputDecoration(labelText: 'Template'),
            items: _templates
                .map(
                  (t) =>
                      DropdownMenuItem(value: t, child: Text(_templateName(t))),
                )
                .toList(),
            onChanged: _busy
                ? null
                : (v) => setState(() {
                    _previewTemplate = v;
                    _clearPreview();
                    _generation++;
                  }),
          ),
        const SizedBox(height: 16),
        FilledButton.icon(
          onPressed: _busy ? null : _generate,
          icon: const Icon(Icons.visibility_outlined),
          label: Text(
            _busy
                ? _previewProgress ?? 'Preparing artwork…'
                : _comparisonMode
                ? 'Generate comparison'
                : 'Generate preview',
          ),
        ),
      ],
      if (_comparisonMode) ...[
        const SizedBox(height: 12),
        Text(
          'Same offering · ${_compareTemplates.length} designs · same options',
        ),
        Wrap(
          spacing: 8,
          children: [
            for (final id in _compareTemplates)
              Chip(label: Text(_templateName(id))),
          ],
        ),
      ],
      if (_comparisons.isNotEmpty) _comparisonResults(),
      if (_preview != null && _comparisons.isEmpty) ...[
        const SizedBox(height: 18),
        if (_preview!['promotionState'] == 'scheduled')
          _note(
            'This discount has not started yet. Preview shows the regular catalogue ad.',
          ),
        if (_preview!['promotionState'] == 'ended')
          _note(
            'This discount has ended. Preview shows the regular catalogue ad.',
          ),
        if (_preview!['promotionState'] == 'active')
          _note(
            'Active discount · the dates and savings are included when prices are visible.',
          ),
        Text(
          '${_preview!['listing']}',
          style: Theme.of(context).textTheme.titleMedium,
        ),
        if (_preview!['format'] == 'video')
          const Padding(
            padding: EdgeInsets.symmetric(vertical: 8),
            child: Text('Video frames · opening, offering and closing'),
          ),
        if (_preview!['portraitArtwork'] != null)
          OutlinedButton.icon(
            onPressed: () => _inspectArtwork({
              ..._preview!,
              'frames': [_preview!['portraitArtwork']],
            }, 0),
            icon: const Icon(Icons.crop_portrait),
            label: const Text('Inspect portrait artwork'),
          ),
        if (_preview!['format'] == 'video')
          OutlinedButton.icon(
            onPressed: _busy ? null : () => _playPreview(_preview!),
            icon: const Icon(Icons.play_circle_outline),
            label: const Text('Play video preview'),
          ),
        SizedBox(
          height: _channel == 'groups' ? 330 : 390,
          child: ListView.separated(
            scrollDirection: Axis.horizontal,
            itemCount: (_preview!['frames'] as List).length,
            separatorBuilder: (_, _) => const SizedBox(width: 12),
            itemBuilder: (_, i) => SizedBox(
              width: _channel == 'groups' ? 310 : 220,
              child: Column(
                children: [
                  Expanded(
                    child: InkWell(
                      onTap: () => _inspectFrame(i),
                      child: Image.memory(
                        (_preview!['frames'] as List)[i] as Uint8List,
                        fit: BoxFit.contain,
                        semanticLabel: 'Enlarge artwork',
                      ),
                    ),
                  ),
                  TextButton.icon(
                    onPressed: () => _inspectFrame(i),
                    icon: const Icon(Icons.zoom_in),
                    label: Text(
                      _preview!['format'] == 'video'
                          ? '${(_preview!['seconds'] as List)[i]}s · Enlarge'
                          : 'Enlarge photo',
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
        const SizedBox(height: 16),
        const Text('Caption'),
        const SizedBox(height: 8),
        SelectableText(_preview!['caption'] as String),
      ],
    ],
  );
  Widget _comparisonResults() => Padding(
    padding: const EdgeInsets.only(top: 18),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          'Compare the artwork',
          style: Theme.of(context).textTheme.titleLarge,
        ),
        const Text(
          'Each design uses the same offering, price and contact. Tap artwork to enlarge it.',
        ),
        const SizedBox(height: 12),
        SizedBox(
          height: _channel == 'groups' ? 410 : 570,
          child: ListView.separated(
            scrollDirection: Axis.horizontal,
            itemCount: _comparisons.length,
            separatorBuilder: (_, _) => const SizedBox(width: 12),
            itemBuilder: (_, index) {
              final result = _comparisons[index];
              final id = result['template'] as String;
              return SizedBox(
                width: _channel == 'groups' ? 300 : 250,
                child: Card(
                  child: Padding(
                    padding: const EdgeInsets.all(12),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        Text(
                          _templateName(id),
                          style: Theme.of(context).textTheme.titleMedium,
                        ),
                        Text(result['listing'] as String, maxLines: 2),
                        const SizedBox(height: 10),
                        Expanded(
                          child: InkWell(
                            onTap: () => _inspectArtwork(
                              result['portraitArtwork'] == null
                                  ? result
                                  : {
                                      ...result,
                                      'frames': [result['portraitArtwork']],
                                    },
                              0,
                            ),
                            child: Image.memory(
                              result['portraitArtwork'] as Uint8List? ??
                                  (result['frames'] as List).first as Uint8List,
                              fit: BoxFit.contain,
                            ),
                          ),
                        ),
                        TextButton(
                          onPressed: () => _inspectArtwork(
                            result['portraitArtwork'] == null
                                ? result
                                : {
                                    ...result,
                                    'frames': [result['portraitArtwork']],
                                  },
                            0,
                          ),
                          child: const Text('Inspect artwork'),
                        ),
                        if (result['format'] == 'video')
                          TextButton.icon(
                            onPressed: _busy
                                ? null
                                : () => _playPreview(result),
                            icon: const Icon(Icons.play_circle_outline),
                            label: const Text('Play video'),
                          ),
                        if (result['format'] == 'video')
                          Wrap(
                            spacing: 4,
                            children: [
                              for (
                                var frame = 0;
                                frame < (result['frames'] as List).length;
                                frame++
                              )
                                TextButton(
                                  onPressed: () =>
                                      _inspectArtwork(result, frame),
                                  child: Text(
                                    '${(result['seconds'] as List)[frame]}s',
                                  ),
                                ),
                            ],
                          ),
                      ],
                    ),
                  ),
                ),
              );
            },
          ),
        ),
        const SizedBox(height: 12),
        const Text(
          'Choose which designs to use in Templates, then save your choices.',
        ),
      ],
    ),
  );

  void _inspectFrame(int index) => _inspectArtwork(_preview!, index);
  void _inspectArtwork(Map<String, dynamic> preview, int index) {
    final bytes = (preview['frames'] as List)[index] as Uint8List;
    showDialog<void>(
      context: context,
      builder: (context) => Dialog.fullscreen(
        child: Scaffold(
          appBar: AppBar(
            leading: const CloseButton(),
            title: Text(preview['listing'] as String),
          ),
          body: InteractiveViewer(
            maxScale: 5,
            child: Center(
              child: Image.memory(
                bytes,
                fit: BoxFit.contain,
                width: double.infinity,
                height: double.infinity,
              ),
            ),
          ),
        ),
      ),
    );
  }

  Widget _library() {
    if (_data!['library'] == null) {
      return FutureBuilder<Map<String, dynamic>>(
        future: _libraryRequest ??= AgentChannel.adStudio(),
        builder: (context, snapshot) {
          if (snapshot.hasError ||
              (snapshot.hasData && snapshot.data!['scope'] != _scope)) {
            return Center(
              child: TextButton(
                onPressed: _load,
                child: const Text('Reload artwork for the current business'),
              ),
            );
          }
          if (!snapshot.hasData)
            return const Center(child: CircularProgressIndicator());
          return _artworkRows(snapshot.data!['library'] as List);
        },
      );
    }
    return _artworkRows(_data!['library'] as List);
  }

  Widget _artworkRows(List entries) {
    final rows = entries
        .map((e) => Map<String, dynamic>.from(e as Map))
        .toList();
    if (rows.isEmpty)
      return Center(
        child: Padding(
          padding: const EdgeInsets.all(24),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              const Icon(Icons.photo_library_outlined, size: 48),
              const SizedBox(height: 16),
              const Text(
                'New artwork will appear here as Amara prepares ads. Saved artwork does not mean it was posted.',
              ),
              TextButton(
                onPressed: _busy ? null : _load,
                child: const Text('Refresh library'),
              ),
            ],
          ),
        ),
      );
    return ListView.builder(
      padding: const EdgeInsets.all(16),
      itemCount: rows.length + 1,
      itemBuilder: (_, index) {
        if (index == 0)
          return _note(
            'Saved artwork is separate from delivery. Only VERIFIED means Amara confirmed publication. Unknown results remain held.',
          );
        final row = rows[index - 1];
        final id = row['id'] as String;
        final delivery = row['delivery'] as String;
        final label =
            {
              'VERIFIED': 'Verified publication',
              'UNCERTAIN': 'Delivery unknown · held',
              'PREPARED': 'Prepared · no delivery proof',
              'FAILED': 'Attempt failed',
              'CLAIMED': 'Preparing publication',
              'ACTING': 'Posting in progress',
              'VERIFICATION_PENDING': 'Checking publication',
            }[delivery] ??
            delivery;
        return Card(
          child: Padding(
            padding: const EdgeInsets.all(12),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                if (row['mediaAvailable'] == true)
                  Center(
                    child: _image(
                      _thumbnails.putIfAbsent(
                        id,
                        () => AgentChannel.adStudioThumbnail(_scope, id),
                      ),
                      height: 210,
                    ),
                  ),
                const SizedBox(height: 10),
                Text(
                  row['title'] as String,
                  style: Theme.of(context).textTheme.titleMedium,
                ),
                Text('${_name(row['template'] as String)} · ${row['format']}'),
                const SizedBox(height: 6),
                Text(
                  label,
                  style: TextStyle(
                    color: delivery == 'VERIFIED'
                        ? Colors.greenAccent
                        : delivery == 'UNCERTAIN'
                        ? Colors.amber
                        : null,
                  ),
                ),
                const SizedBox(height: 8),
                SelectableText(row['caption'] as String),
                if (row['mediaAvailable'] == true)
                  TextButton.icon(
                    onPressed: () async {
                      try {
                        await AgentChannel.adStudioOpenArtwork(_scope, id);
                      } catch (e) {
                        if (mounted) setState(() => _error = _message(e));
                      }
                    },
                    icon: const Icon(Icons.open_in_new),
                    label: const Text('Open saved artwork'),
                  )
                else
                  const Text(
                    'Media is no longer stored. Its delivery record is retained.',
                  ),
              ],
            ),
          ),
        );
      },
    );
  }

  @override
  Widget build(BuildContext context) => DefaultTabController(
    length: 4,
    child: Builder(
      builder: (context) => PopScope(
        canPop: !_dirty && !_busy,
        onPopInvokedWithResult: (didPop, result) async {
          if (didPop || _busy) return;
          final leave = await showDialog<bool>(
            context: context,
            builder: (ctx) => AlertDialog(
              title: const Text('Discard unsaved changes?'),
              content: const Text('Saved settings will stay in use.'),
              actions: [
                TextButton(
                  onPressed: () => Navigator.pop(ctx, false),
                  child: const Text('Keep editing'),
                ),
                TextButton(
                  onPressed: () => Navigator.pop(ctx, true),
                  child: const Text('Discard'),
                ),
              ],
            ),
          );
          if (leave == true && mounted) {
            setState(() => _dirty = false);
            if (context.mounted) Navigator.pop(context);
          }
        },
        child: Scaffold(
          appBar: AppBar(
            toolbarHeight: 56 * MediaQuery.textScalerOf(context).scale(20) / 20,
            title: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Text('Ad Studio 360'),
                if (_data != null)
                  Text(
                    _data!['business'] as String,
                    style: Theme.of(context).textTheme.bodySmall,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                  ),
              ],
            ),
            actions: [
              if (_dirty)
                TextButton(
                  onPressed: _busy ? null : _save,
                  child: const Text('Save'),
                )
              else
                IconButton(
                  onPressed: _busy || _savingPublishing
                      ? null
                      : () {
                          _load();
                          _loadPublishingPause();
                        },
                  icon: const Icon(Icons.refresh),
                  tooltip: 'Refresh studio',
                ),
            ],
          ),
          bottomNavigationBar: AnimatedBuilder(
            animation: DefaultTabController.of(context),
            builder: (context, _) =>
                _data != null &&
                    (_dirty ||
                        _compareTemplates.length >= 2 ||
                        DefaultTabController.of(context).index == 0)
                ? SafeArea(
                    child: Padding(
                      padding: const EdgeInsets.fromLTRB(16, 8, 16, 8),
                      child: Wrap(
                        alignment: WrapAlignment.spaceBetween,
                        crossAxisAlignment: WrapCrossAlignment.center,
                        spacing: 10,
                        runSpacing: 8,
                        children: [
                          if (_compareTemplates.length >= 2)
                            FilledButton.tonalIcon(
                              key: const ValueKey('compare-selected'),
                              onPressed: _busy
                                  ? null
                                  : () => _openPreview(context, compare: true),
                              icon: const Icon(Icons.compare_outlined),
                              label: Text(
                                'Compare (${_compareTemplates.length})',
                              ),
                            ),
                          if (!_dirty && _compareTemplates.length < 2)
                            SizedBox(
                              width: double.infinity,
                              child: FilledButton.icon(
                                key: const ValueKey('preview-my-product'),
                                onPressed: _busy
                                    ? null
                                    : () => _openPreview(context),
                                icon: const Icon(Icons.visibility_outlined),
                                label: const Text('Preview my product'),
                              ),
                            ),
                          if (_dirty) const Text('Unsaved'),
                          if (_dirty)
                            FilledButton(
                              onPressed: _busy ? null : _save,
                              child: const Text('Save choices'),
                            ),
                        ],
                      ),
                    ),
                  )
                : const SizedBox.shrink(),
          ),
          body: Column(
            children: [
              _publishingControl(),
              Expanded(
                child: _data == null
                    ? _sampleGallery()
                    : Column(
                        children: [
                          Padding(
                            padding: const EdgeInsets.fromLTRB(16, 8, 16, 8),
                            child: DropdownButtonFormField<String>(
                              key: ValueKey('studio-channel-$_channel'),
                              initialValue: _channel,
                              isExpanded: true,
                              decoration: const InputDecoration(
                                labelText: 'Ad channel',
                                prefixIcon: Icon(Icons.campaign_outlined),
                                isDense: true,
                              ),
                              items: _channels
                                  .map(
                                    (c) => DropdownMenuItem(
                                      value: c['id'] as String,
                                      child: Text(c['label'] as String),
                                    ),
                                  )
                                  .toList(),
                              onChanged: _busy
                                  ? null
                                  : (id) {
                                      if (id == null || id == _channel) return;
                                      setState(() {
                                        _channel = id;
                                        _clearPreview();
                                        _previewTemplate = null;
                                        _compareTemplates.clear();
                                        _comparisonMode = false;
                                        _generation++;
                                      });
                                    },
                            ),
                          ),
                          if (_busy) const LinearProgressIndicator(),
                          if (_error != null)
                            Padding(
                              padding: const EdgeInsets.all(12),
                              child: Text(
                                _error!,
                                style: const TextStyle(color: Colors.amber),
                              ),
                            ),
                          const TabBar(
                            isScrollable: true,
                            tabAlignment: TabAlignment.start,
                            labelPadding: EdgeInsets.symmetric(horizontal: 12),
                            tabs: [
                              Tab(text: 'Templates'),
                              Tab(text: 'Ad details'),
                              Tab(text: 'Preview'),
                              Tab(text: 'Saved ads'),
                            ],
                          ),
                          Expanded(
                            child: TabBarView(
                              children: [
                                _templateGallery(context),
                                _details(),
                                _previewPanel(),
                                Builder(builder: (_) => _library()),
                              ],
                            ),
                          ),
                        ],
                      ),
              ),
            ],
          ),
        ),
      ),
    ),
  );
}
