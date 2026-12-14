import '../../widgets/friendly_error.dart';
import 'ad_template_gallery.dart';
import 'ad_studio_components.dart';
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
    _previewFrame = 0;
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
  int _previewFrame = 0;
  final _previewScroll = ScrollController();

  @override
  void dispose() {
    _generation++;
    _previewScroll.dispose();
    super.dispose();
  }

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
    final scheme = Theme.of(context).colorScheme;
    final action = paused != null
        ? TextButton(
            onPressed: _savingPublishing
                ? null
                : () => _setPublishingPaused(!paused),
            child: Text(
              paused ? 'Resume ads' : 'Pause ads',
              style: const TextStyle(fontSize: 12),
            ),
          )
        : _publishingReadFailed
        ? TextButton(
            onPressed: _loadPublishingPause,
            child: const Text('Retry status'),
          )
        : const SizedBox.shrink();
    final label = Row(
      children: [
        Icon(
          paused == null
              ? Icons.help_outline
              : paused
              ? Icons.pause_circle_outline
              : Icons.check_circle_outline,
          size: 15,
          color: paused == null ? scheme.onSurfaceVariant : scheme.primary,
        ),
        const SizedBox(width: 7),
        Expanded(
          child: Semantics(
            liveRegion: true,
            child: Text(status, style: Theme.of(context).textTheme.bodySmall),
          ),
        ),
      ],
    );
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 16),
      child: MediaQuery.textScalerOf(context).scale(14) > 20
          ? Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                label,
                Align(alignment: Alignment.centerRight, child: action),
              ],
            )
          : Row(
              children: [
                Expanded(child: label),
                action,
              ],
            ),
    );
  }

  String _message(Object e) =>
      friendlyError(e, fallback: 'Ad Studio is unavailable. Try again.');
  Future<void> _refresh() async {
    if (_dirty) {
      final discard = await showDialog<bool>(
        context: context,
        builder: (ctx) => AlertDialog(
          title: const Text('Reload saved choices?'),
          content: const Text('Your unsaved choices will be discarded.'),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(ctx, false),
              child: const Text('Keep editing'),
            ),
            TextButton(
              onPressed: () => Navigator.pop(ctx, true),
              child: const Text('Discard and reload'),
            ),
          ],
        ),
      );
      if (discard != true || !mounted) return;
    }
    await _load();
    if (mounted) await _loadPublishingPause();
  }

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
        if (!_channels.any((row) => row['id'] == _channel)) {
          _channel = _channels.first['id'] as String;
        }
        _previewTemplate = null;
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
      if (mounted && generation == _generation && _previewScroll.hasClients) {
        _previewScroll.jumpTo(0);
      }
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
                    OutlinedButton.icon(
                      onPressed: productId != null
                          ? null
                          : () async {
                              final choice = await showStudioPicker(
                                ctx,
                                title: 'Promotion product',
                                searchHint: 'Search products',
                                selected: selected,
                                items: products
                                    .map(
                                      (r) => StudioPickItem(
                                        r['id'] as String,
                                        r['title'] as String,
                                        subtitle: r['price'] as String? ?? '',
                                      ),
                                    )
                                    .toList(),
                              );
                              if (!ctx.mounted ||
                                  choice == null ||
                                  choice == selected)
                                return;
                              update(() {
                                selected = choice;
                                old.clear();
                                error = null;
                              });
                            },
                      icon: const Icon(Icons.inventory_2_outlined),
                      label: Text(
                        product['title'] as String,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                      ),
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
      'Use this business’s Soko Terminal delivery settings for areas, charges and conditions.',
    ),
  };

  Widget _detailSwitch(MapEntry<String, (String, String)> entry) =>
      SwitchListTile(
        contentPadding: const EdgeInsets.symmetric(horizontal: 4),
        title: Text(entry.value.$1),
        subtitle: Text(entry.value.$2),
        value: _options[entry.key] == true,
        onChanged: _busy ? null : (v) => _change(entry.key, v),
      );

  Widget _details() => SingleChildScrollView(
    key: const ValueKey('ad-studio-details'),
    padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        StudioSurface(
          child: SwitchListTile(
            contentPadding: EdgeInsets.zero,
            title: const Text('Use this channel for new ads'),
            subtitle: const Text(
              'Amara rotates the designs selected in Templates.',
            ),
            value: _options['enabled'] == true,
            onChanged: _busy ? null : (v) => _change('enabled', v),
          ),
        ),
        const SizedBox(height: 16),
        Text(
          'What customers see',
          style: Theme.of(
            context,
          ).textTheme.titleMedium?.copyWith(fontWeight: FontWeight.w700),
        ),
        const SizedBox(height: 6),
        Text(
          'Business name, product or service and a response route are always included.',
          style: Theme.of(context).textTheme.bodySmall,
        ),
        const SizedBox(height: 10),
        Card(
          margin: EdgeInsets.zero,
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 12),
            child: Column(
              children: [
                for (final entry in _detailLabels.entries.take(3))
                  _detailSwitch(entry),
                ExpansionTile(
                  key: PageStorageKey('more-ad-details-$_channel'),
                  tilePadding: EdgeInsets.zero,
                  title: const Text('More ad details'),
                  subtitle: const Text(
                    'Opening line, facts, availability & delivery',
                  ),
                  children: [
                    for (final entry in _detailLabels.entries.skip(3))
                      _detailSwitch(entry),
                  ],
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 16),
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
          'Add a confirmed discount and its dates. Amara shows savings only while the offer is active. Hiding prices also hides savings.',
        ),
        for (final entry in Map<String, dynamic>.from(
          _options['promotions'] as Map? ?? {},
        ).entries)
          ListTile(
            contentPadding: EdgeInsets.zero,
            title: Text(
              _catalogue
                          ?.where((r) => r['id'] == entry.key)
                          .firstOrNull?['title']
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
          'Preview your changes before saving. Text printed inside the original photo stays visible.',
        ),
        const SizedBox(height: 12),
        const Text(
          'Only public catalogue details are used. Price, availability and offer terms are never invented.',
        ),
      ],
    ),
  );
  Future<void> _pickProduct() async {
    if (_catalogue == null) await _loadCatalogue();
    if (!mounted || _busy || _catalogue?.isNotEmpty != true) return;
    final id = await showStudioPicker(
      context,
      title: 'Choose a product',
      searchHint: 'Search products or services',
      selected: _listing,
      items: _catalogue!
          .map(
            (row) => StudioPickItem(
              row['id'] as String,
              row['title'] as String,
              subtitle: row['price'] as String? ?? '',
            ),
          )
          .toList(),
    );
    if (!mounted || id == null || id == _listing) return;
    setState(() {
      _listing = id;
      _clearPreview();
      _generation++;
    });
  }

  Future<void> _pickPreviewDesign() async {
    final id = await showStudioPicker(
      context,
      title: 'Choose a design',
      searchHint: 'Search designs',
      selected: _chosenPreviewTemplate,
      icon: Icons.palette_outlined,
      items: _designs
          .map(
            (row) => StudioPickItem(
              row['id'] as String,
              row['name'] as String,
              subtitle: row['description'] as String? ?? '',
            ),
          )
          .toList(),
    );
    if (!mounted || id == null || id == _chosenPreviewTemplate) return;
    setState(() {
      _previewTemplate = id;
      _clearPreview();
      _generation++;
    });
  }

  Widget _previewChoice({
    required String keyName,
    required IconData icon,
    required String label,
    required String value,
    required VoidCallback? action,
  }) => OutlinedButton(
    key: ValueKey(keyName),
    onPressed: _busy ? null : action,
    style: OutlinedButton.styleFrom(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 9),
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
    ),
    child: Row(
      children: [
        Icon(icon, size: 18),
        const SizedBox(width: 8),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(label, style: Theme.of(context).textTheme.labelSmall),
              Text(
                value,
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
                style: Theme.of(
                  context,
                ).textTheme.bodyMedium?.copyWith(fontWeight: FontWeight.w600),
              ),
            ],
          ),
        ),
        const Icon(Icons.expand_more, size: 18),
      ],
    ),
  );

  Widget _previewPanel() {
    final listing = _catalogue?.where((r) => r['id'] == _listing).firstOrNull;
    return LayoutBuilder(
      builder: (context, viewport) {
        final ratio = _channel == 'groups' ? 1.0 : 9 / 16;
        final canvasHeight = ((viewport.maxWidth - 32) / ratio)
            .clamp(0.0, (viewport.maxHeight - 110).clamp(220.0, 720.0))
            .toDouble();
        return ListView(
          key: const ValueKey('studio-preview-scroll'),
          controller: _previewScroll,
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
          children: [
            if (_catalogue == null) ...[
              StudioSurface(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Icon(Icons.photo_camera_back_outlined, size: 32),
                    const SizedBox(height: 12),
                    Text(
                      'See your product in the design',
                      style: Theme.of(context).textTheme.titleLarge,
                    ),
                    const SizedBox(height: 8),
                    const Text(
                      'Choose a current offering, then generate a preview. Nothing is posted or saved.',
                    ),
                    const SizedBox(height: 16),
                    FilledButton.icon(
                      onPressed: _loadingCatalogue || _busy
                          ? null
                          : _loadCatalogue,
                      icon: const Icon(Icons.inventory_2_outlined),
                      label: Text(
                        _loadingCatalogue
                            ? 'Loading offerings…'
                            : 'Load business offerings',
                      ),
                    ),
                  ],
                ),
              ),
            ] else if (_catalogue!.isEmpty)
              _note(
                'No current offering with a usable photo and shopping route was found.',
              )
            else ...[
              LayoutBuilder(
                builder: (context, box) {
                  final largeText =
                      MediaQuery.textScalerOf(context).scale(16) > 22;
                  final product = _previewChoice(
                    keyName: 'preview-product-picker',
                    icon: Icons.inventory_2_outlined,
                    label: 'Product or service',
                    value: listing?['title'] as String? ?? 'Choose a product',
                    action: _pickProduct,
                  );
                  final design = _previewChoice(
                    keyName: 'preview-design-picker',
                    icon: Icons.palette_outlined,
                    label: 'Design',
                    value: _comparisonMode
                        ? '${_compareTemplates.length} to compare'
                        : _templateName(_chosenPreviewTemplate),
                    action: _comparisonMode ? null : _pickPreviewDesign,
                  );
                  if (largeText || box.maxWidth < 300)
                    return Column(
                      children: [product, const SizedBox(height: 8), design],
                    );
                  return Row(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Expanded(flex: 3, child: product),
                      const SizedBox(width: 8),
                      Expanded(flex: 2, child: design),
                    ],
                  );
                },
              ),
              const SizedBox(height: 10),
              if (_busy)
                Semantics(
                  liveRegion: true,
                  child: Text(_previewProgress ?? 'Preparing artwork…'),
                ),
              if (_comparisons.isNotEmpty)
                _comparisonResults()
              else if (_preview != null) ...[
                if (_preview!['promotionState'] == 'scheduled' ||
                    _preview!['promotionState'] == 'ended')
                  _note(
                    'This discount is outside its active dates. The preview uses the regular catalogue offer.',
                  ),
                if (_preview!['promotionState'] == 'active')
                  _note(
                    'Active discount · confirmed dates and savings are included when prices are visible.',
                  ),
                Semantics(
                  label: 'Generated artwork. Tap to enlarge.',
                  button: true,
                  child: InkWell(
                    key: const ValueKey('studio-preview-canvas'),
                    onTap: () => _inspectFrame(_previewFrame),
                    borderRadius: BorderRadius.circular(16),
                    child: ClipRRect(
                      borderRadius: BorderRadius.circular(16),
                      child: SizedBox(
                        height: canvasHeight,
                        child: ColoredBox(
                          color: const Color(0xFF0D1313),
                          child: Image.memory(
                            (_preview!['frames'] as List)[_previewFrame]
                                as Uint8List,
                            fit: BoxFit.contain,
                            semanticLabel: 'Enlarge artwork',
                          ),
                        ),
                      ),
                    ),
                  ),
                ),
                if ((_preview!['frames'] as List).length > 1)
                  Padding(
                    padding: const EdgeInsets.only(top: 8),
                    child: Wrap(
                      spacing: 6,
                      runSpacing: 4,
                      children: [
                        for (
                          var i = 0;
                          i < (_preview!['frames'] as List).length;
                          i++
                        )
                          ChoiceChip(
                            label: Text(_frameLabel(i)),
                            selected: _previewFrame == i,
                            onSelected: (_) =>
                                setState(() => _previewFrame = i),
                          ),
                      ],
                    ),
                  ),
                Wrap(
                  alignment: WrapAlignment.spaceBetween,
                  spacing: 8,
                  children: [
                    TextButton.icon(
                      onPressed: () => _inspectFrame(_previewFrame),
                      icon: const Icon(Icons.zoom_in, size: 18),
                      label: Text(
                        _preview!['format'] == 'video'
                            ? 'Enlarge frame'
                            : 'Enlarge photo',
                      ),
                    ),
                    if (_preview!['format'] == 'video')
                      TextButton.icon(
                        onPressed: _busy ? null : () => _playPreview(_preview!),
                        icon: const Icon(Icons.play_circle_outline, size: 18),
                        label: const Text('Play video preview'),
                      ),
                  ],
                ),
                if (_preview!['portraitArtwork'] != null)
                  TextButton.icon(
                    onPressed: () => _inspectArtwork({
                      ..._preview!,
                      'frames': [_preview!['portraitArtwork']],
                    }, 0),
                    icon: const Icon(Icons.crop_portrait),
                    label: const Text('Inspect portrait artwork'),
                  ),
                ExpansionTile(
                  key: ValueKey('caption-$_generation'),
                  tilePadding: EdgeInsets.zero,
                  title: const Text('Caption'),
                  subtitle: const Text(
                    'Review the text that accompanies this ad',
                  ),
                  children: [
                    Align(
                      alignment: Alignment.centerLeft,
                      child: SelectableText(_preview!['caption'] as String),
                    ),
                  ],
                ),
              ] else if (!_busy) ...[
                const SizedBox(height: 24),
                StudioSurface(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      const Icon(Icons.auto_awesome_outlined, size: 30),
                      const SizedBox(height: 12),
                      Text(
                        _comparisonMode
                            ? 'Compare your designs'
                            : 'Your product, in your chosen design',
                        style: Theme.of(context).textTheme.titleMedium
                            ?.copyWith(fontWeight: FontWeight.w700),
                      ),
                      const SizedBox(height: 8),
                      Text(
                        _comparisonMode
                            ? 'Generate up to three designs with the same product and offer.'
                            : 'Generate a preview to inspect the photo, price and contact before saving your choices.',
                      ),
                      const SizedBox(height: 10),
                      const Text('Preview only · nothing is posted or saved.'),
                    ],
                  ),
                ),
              ],
            ],
          ],
        );
      },
    );
  }

  Widget _comparisonResults() {
    final comparisons = List<Map<String, dynamic>>.of(_comparisons);
    return Padding(
      padding: const EdgeInsets.only(top: 18),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            'Compare the artwork',
            style: Theme.of(
              context,
            ).textTheme.titleMedium?.copyWith(fontWeight: FontWeight.w700),
          ),
          Text(
            'Same product and offer. Swipe to compare; tap to enlarge.',
            style: Theme.of(context).textTheme.bodySmall,
          ),
          const SizedBox(height: 12),
          SizedBox(
            height: _channel == 'groups' ? 410 : 570,
            child: ListView.separated(
              scrollDirection: Axis.horizontal,
              itemCount: comparisons.length,
              separatorBuilder: (_, _) => const SizedBox(width: 12),
              itemBuilder: (_, index) {
                final result = comparisons[index];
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
                                    (result['frames'] as List).first
                                        as Uint8List,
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
  }

  String _frameLabel(int index) {
    final times = _preview!['seconds'] as List;
    const standard = ['Opening', 'Product', 'Close'];
    const campaign = ['Reveal', 'Product', 'Detail', 'View', 'Price', 'Order'];
    final labels = times.length == 6 ? campaign : standard;
    final label = index < labels.length ? labels[index] : 'Frame ${index + 1}';
    return '$label · ${(times[index] as num).toStringAsFixed(1)}s';
  }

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
                onPressed: _refresh,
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
                'Prepared ads appear here after Amara creates them. Each record shows its delivery status.',
              ),
              TextButton(
                onPressed: _busy ? null : _refresh,
                child: const Text('Refresh saved ads'),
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
            'Check each delivery status. Prepared artwork has not necessarily been posted. Unknown deliveries stay held.',
          );
        final row = rows[index - 1];
        final id = row['id'] as String;
        final delivery = row['delivery'] as String;
        final label =
            {
              'VERIFIED': 'Publication verified',
              'UNCERTAIN': 'Delivery unknown · held',
              'PREPARED': 'Prepared · delivery not verified',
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
                    color: delivery == 'UNCERTAIN'
                        ? Theme.of(context).colorScheme.error
                        : Theme.of(context).colorScheme.onSurfaceVariant,
                  ),
                ),
                const SizedBox(height: 8),
                ExpansionTile(
                  tilePadding: EdgeInsets.zero,
                  title: const Text('Caption'),
                  children: [
                    Align(
                      alignment: Alignment.centerLeft,
                      child: SelectableText(row['caption'] as String),
                    ),
                  ],
                ),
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

  Widget _channelPicker() => Padding(
    padding: const EdgeInsets.fromLTRB(16, 0, 16, 6),
    child: StudioSurface(
      padding: const EdgeInsets.symmetric(horizontal: 12),
      child: Row(
        children: [
          const Icon(Icons.campaign_outlined, size: 18),
          const SizedBox(width: 10),
          Expanded(
            child: DropdownButtonHideUnderline(
              child: DropdownButton<String>(
                key: ValueKey('studio-channel-$_channel'),
                value: _channel,
                isExpanded: true,
                style: Theme.of(
                  context,
                ).textTheme.bodyMedium?.copyWith(fontWeight: FontWeight.w600),
                borderRadius: BorderRadius.circular(16),
                items: _channels
                    .map(
                      (c) => DropdownMenuItem(
                        value: c['id'] as String,
                        child: Text(
                          c['label'] as String,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                        ),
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
          ),
        ],
      ),
    ),
  );

  Widget _studioActions(BuildContext tabContext) => AnimatedBuilder(
    animation: DefaultTabController.of(tabContext),
    builder: (context, _) {
      if (_data == null) return const SizedBox.shrink();
      final tab = DefaultTabController.of(tabContext).index;
      final generate = tab == 2 && _catalogue?.isNotEmpty == true;
      final compare = tab == 0 && _compareTemplates.length >= 2;
      if (!_dirty && !generate && !compare && tab != 0)
        return const SizedBox.shrink();
      return SafeArea(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 8),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              if (generate || compare || tab == 0)
                SizedBox(
                  width: double.infinity,
                  child: FilledButton.icon(
                    key: ValueKey(
                      generate
                          ? 'generate-preview'
                          : compare
                          ? 'compare-selected'
                          : 'preview-my-product',
                    ),
                    onPressed: _busy || generate && _listing == null
                        ? null
                        : generate
                        ? _generate
                        : () => _openPreview(tabContext, compare: compare),
                    icon: Icon(
                      _busy
                          ? Icons.hourglass_top
                          : compare
                          ? Icons.compare_outlined
                          : Icons.visibility_outlined,
                    ),
                    label: Text(
                      _busy
                          ? _previewProgress ?? 'Preparing artwork…'
                          : generate
                          ? _comparisonMode
                                ? 'Generate comparison'
                                : 'Generate preview'
                          : compare
                          ? 'Compare (${_compareTemplates.length})'
                          : 'Preview my product',
                    ),
                  ),
                ),
              if (_dirty)
                Wrap(
                  alignment: WrapAlignment.spaceBetween,
                  crossAxisAlignment: WrapCrossAlignment.center,
                  spacing: 16,
                  children: [
                    const Text('Unsaved'),
                    TextButton(
                      onPressed: _busy ? null : _save,
                      child: const Text('Save choices'),
                    ),
                  ],
                ),
            ],
          ),
        ),
      );
    },
  );

  @override
  Widget build(BuildContext context) => DefaultTabController(
    length: 4,
    child: Builder(
      builder: (tabContext) => PopScope(
        canPop: !_dirty,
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
            toolbarHeight:
                52 *
                (MediaQuery.textScalerOf(context).scale(20) / 20).clamp(
                  1.0,
                  1.6,
                ),
            title: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Text(
                  'Ad Studio 360',
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(fontSize: 20, fontWeight: FontWeight.w700),
                ),
                if (_data != null)
                  Text(
                    _data!['business'] as String,
                    style: Theme.of(context).textTheme.labelSmall,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                  ),
              ],
            ),
            actions: [
              IconButton(
                onPressed: _busy || _savingPublishing ? null : _refresh,
                icon: const Icon(Icons.refresh),
                tooltip: 'Refresh studio',
              ),
            ],
          ),
          bottomNavigationBar: _studioActions(tabContext),
          body: Column(
            children: [
              _publishingControl(),
              Expanded(
                child: _data == null
                    ? _sampleGallery()
                    : Column(
                        children: [
                          _channelPicker(),
                          if (_busy)
                            const LinearProgressIndicator(minHeight: 2),
                          if (_error != null)
                            Padding(
                              padding: const EdgeInsets.fromLTRB(16, 4, 16, 8),
                              child: Semantics(
                                liveRegion: true,
                                child: ConstrainedBox(
                                  constraints: BoxConstraints(
                                    maxHeight:
                                        MediaQuery.sizeOf(context).height * .16,
                                  ),
                                  child: SingleChildScrollView(
                                    child: Text(
                                      _error!,
                                      style: TextStyle(
                                        color: Theme.of(
                                          context,
                                        ).colorScheme.error,
                                      ),
                                    ),
                                  ),
                                ),
                              ),
                            ),
                          TabBar(
                            isScrollable:
                                MediaQuery.textScalerOf(context).scale(14) > 20,
                            tabAlignment:
                                MediaQuery.textScalerOf(context).scale(14) > 20
                                ? TabAlignment.start
                                : TabAlignment.fill,
                            labelPadding: const EdgeInsets.symmetric(
                              horizontal: 4,
                            ),
                            labelStyle: Theme.of(context).textTheme.labelLarge
                                ?.copyWith(
                                  fontSize: 13,
                                  fontWeight: FontWeight.w600,
                                ),
                            tabs: const [
                              Tab(text: 'Templates', height: 40),
                              Tab(text: 'Ad details', height: 40),
                              Tab(text: 'Preview', height: 40),
                              Tab(text: 'Saved ads', height: 40),
                            ],
                          ),
                          Expanded(
                            child: TabBarView(
                              children: [
                                _templateGallery(tabContext),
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
