import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../../bridge/agent_channel.dart';
import 'promote_preview.dart';
import 'promote_delivery_report.dart';

String _errorMessage(Object error) =>
    error is PlatformException ? error.message ?? error.code : error.toString();

class PromoteScreen extends StatefulWidget {
  const PromoteScreen({super.key, this.active = true});

  final bool active;

  @override
  State<PromoteScreen> createState() => _PromoteScreenState();
}

class _PromoteScreenState extends State<PromoteScreen> {
  bool _loading = true;
  String? _error;
  String? _catalogError;
  bool _catalogLoading = false;
  int _loadVersion = 0;
  final _updating = <String>{};
  List<Map<String, dynamic>> _campaigns = [];
  List<Map<String, dynamic>> _listings = [];
  List<Map<String, dynamic>> _targets = [];

  @override
  void initState() {
    super.initState();
    if (widget.active) _load();
  }

  @override
  void didUpdateWidget(covariant PromoteScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.active && !oldWidget.active) _load();
  }

  Future<void> _load() async {
    if (!mounted) return;
    final version = ++_loadVersion;
    setState(() {
      _loading = true;
      _error = null;
      _catalogError = null;
      _catalogLoading = true;
    });
    await Future.wait([_loadLocal(version), _loadCatalog(version)]);
  }

  Future<void> _loadLocal(int version) async {
    try {
      final values = await Future.wait([
        AgentChannel.promoteCampaigns(),
        AgentChannel.promoteTargets(),
      ]);
      if (!mounted || version != _loadVersion) return;
      setState(() {
        _campaigns = values[0];
        _targets = values[1];
        _loading = false;
      });
    } catch (error) {
      if (!mounted || version != _loadVersion) return;
      setState(() {
        _error = _errorMessage(error);
        _loading = false;
      });
    }
  }

  Future<void> _loadCatalog(int version) async {
    try {
      final listings = await AgentChannel.promoteCatalog();
      if (!mounted || version != _loadVersion) return;
      setState(() {
        _listings = listings
            .where((item) => item['imageAvailable'] == true)
            .toList();
        _catalogLoading = false;
      });
    } catch (error) {
      if (!mounted || version != _loadVersion) return;
      setState(() {
        _listings = [];
        _catalogError = _errorMessage(error);
        _catalogLoading = false;
      });
    }
  }

  Future<void> _openForm({
    Map<String, dynamic>? source,
    bool editing = false,
  }) async {
    if (_listings.isEmpty) {
      _snack('No active catalogue listings with usable photos were found.');
      return;
    }
    if (!_targets.any((t) => t['ready'] == true && t['allowed'] == true)) {
      _snack(
        'Enable promotions for at least one group in WhatsApp group settings.',
      );
      return;
    }
    final created = await showModalBottomSheet<bool>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      showDragHandle: true,
      builder: (_) => _CampaignForm(
        listings: _listings,
        targets: _targets,
        source: source,
        editing: editing,
      ),
    );
    if (mounted && created == true) {
      await _loadLocal(_loadVersion);
      _snack(
        editing
            ? 'Draft updated.'
            : 'Draft saved. Preview it before activating.',
      );
    }
  }

  Future<void> _changeStatus(
    Map<String, dynamic> campaign,
    String status,
  ) async {
    final id = campaign['id'].toString();
    if (_updating.contains(id)) return;
    final cancel = status == 'CANCELLED';
    final resume = campaign['status'] == 'PAUSED';
    if (status == 'ACTIVE' || cancel) {
      final action = cancel
          ? 'Cancel campaign'
          : resume
          ? 'Resume'
          : 'Activate';
      final accepted = await showDialog<bool>(
        context: context,
        builder: (dialogContext) => AlertDialog(
          scrollable: true,
          title: Text('$action “${campaign['name']}”?'),
          content: Text(
            cancel
                ? 'This stops future ads permanently. Previous delivery records will be kept.'
                : '${_listingName(campaign['primaryListingId'].toString())}\n${_groupNames(campaign)}\n\n'
                      '${resume ? 'Only remaining slots on the original schedule will run.' : 'The ${_duration(campaign['durationMillis'] as int)} schedule starts on activation.'} '
                      'Each of the ${campaign['targetAdCount']} scheduled ads goes to one group in rotation, subject to its posting interval. Only confirmed deliveries count as verified.',
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(dialogContext, false),
              child: Text(cancel ? 'Keep campaign' : 'Review later'),
            ),
            FilledButton(
              onPressed: () => Navigator.pop(dialogContext, true),
              child: Text(action),
            ),
          ],
        ),
      );
      if (!mounted || accepted != true) return;
    }
    setState(() => _updating.add(id));
    try {
      await AgentChannel.setPromoteCampaignStatus(
        id: id,
        status: status,
        revision: campaign['revision'] as int? ?? 0,
      );
      if (!mounted) return;
      await _loadLocal(_loadVersion);
      _snack(
        status == 'ACTIVE'
            ? 'Campaign activated.'
            : 'Campaign ${status.toLowerCase()}.',
      );
    } catch (error) {
      _snack(_errorMessage(error));
    } finally {
      if (mounted) setState(() => _updating.remove(id));
    }
  }

  void _snack(String value) {
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(value)));
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(
      title: const Text('Promote'),
      actions: [
        IconButton(
          onPressed: _load,
          icon: const Icon(Icons.refresh),
          tooltip: 'Refresh campaigns',
        ),
      ],
    ),
    floatingActionButton: FloatingActionButton.extended(
      onPressed:
          _loading || _error != null || _catalogLoading || _catalogError != null
          ? null
          : _openForm,
      icon: const Icon(Icons.add),
      label: const Text('New campaign'),
    ),
    body: !widget.active
        ? const SizedBox.shrink()
        : _loading
        ? const Center(child: CircularProgressIndicator())
        : _error != null
        ? _stateMessage(
            'Could not load Promote',
            _error!,
            Icons.error_outline,
            onRetry: _load,
          )
        : RefreshIndicator(
            onRefresh: _load,
            child: ListView(
              padding: const EdgeInsets.fromLTRB(18, 8, 18, 100),
              children: [
                _intro(),
                if (_catalogLoading) const LinearProgressIndicator(),
                if (_catalogError != null)
                  _stateMessage(
                    'Catalogue unavailable',
                    _catalogError!,
                    Icons.cloud_off,
                    onRetry: _load,
                  ),
                const SizedBox(height: 20),
                if (_campaigns.isEmpty)
                  _stateMessage(
                    'No campaigns yet',
                    'Choose a catalogue item, set the posting window and select ready WhatsApp groups.',
                    Icons.campaign_outlined,
                  )
                else
                  ..._campaigns.map(_campaignCard),
              ],
            ),
          ),
  );

  Widget _intro() => Container(
    padding: const EdgeInsets.all(18),
    decoration: BoxDecoration(
      color: const Color(0xFF10201D),
      borderRadius: BorderRadius.circular(20),
      border: Border.all(color: const Color(0xFF65E6C4).withValues(alpha: .2)),
    ),
    child: const Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Icon(Icons.campaign_outlined, color: Color(0xFF65E6C4), size: 27),
        SizedBox(height: 12),
        Text(
          'Promote a listing on a schedule',
          style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800),
        ),
        SizedBox(height: 7),
        Text(
          'Pick a main product or service, choose the number of ad variations and campaign length, then select approved WhatsApp groups on this device. Templates rotate automatically. Each group’s saved posting interval still applies.',
          style: TextStyle(color: Colors.white60, height: 1.4),
        ),
        SizedBox(height: 8),
        Text(
          'This version schedules WhatsApp group ads on the paired device. Other channels and cross-device campaign syncing are not connected yet.',
          style: TextStyle(color: Color(0xFFFFD18A), fontSize: 12, height: 1.4),
        ),
      ],
    ),
  );

  Widget _campaignCard(Map<String, dynamic> campaign) {
    final state = campaign['status']?.toString() ?? 'DRAFT';
    final deliveries = (campaign['deliveries'] as List? ?? const [])
        .cast<Map>();
    final primary = _listingName(
      campaign['primaryListingId']?.toString() ?? '',
    );
    final busy = _updating.contains(campaign['id']);
    final canReview = !_catalogLoading && _catalogError == null;
    final held = (campaign['held'] as num?)?.toInt() ?? 0;
    final verified = (campaign['verified'] as num?)?.toInt() ?? 0;
    final failed = (campaign['failed'] as num?)?.toInt() ?? 0;
    final uncertain = (campaign['uncertain'] as num?)?.toInt() ?? 0;
    final pending = (campaign['pending'] as num?)?.toInt() ?? 0;
    final missed = (campaign['missed'] as num?)?.toInt() ?? 0;
    final start = DateTime.fromMillisecondsSinceEpoch(
      (campaign['startsAtMillis'] as num?)?.toInt() ?? 0,
    ).toLocal();
    return Container(
      margin: const EdgeInsets.only(bottom: 12),
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: const Color(0xFF111515),
        borderRadius: BorderRadius.circular(19),
        border: Border.all(color: Colors.white.withValues(alpha: .08)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  campaign['name']?.toString() ?? 'Campaign',
                  style: const TextStyle(
                    fontWeight: FontWeight.w800,
                    fontSize: 16,
                  ),
                ),
              ),
              _status(state),
            ],
          ),
          const SizedBox(height: 7),
          Text(
            'Main item  $primary',
            style: const TextStyle(color: Colors.white70),
          ),
          const SizedBox(height: 5),
          Text(
            '${campaign['targetAdCount']} ads · ${_duration((campaign['durationMillis'] as num?)?.toInt() ?? 0)} · ${state == 'DRAFT' ? 'starts on activation' : 'starts ${_date(start)}'}',
            style: const TextStyle(color: Colors.white54, fontSize: 12),
          ),
          const SizedBox(height: 5),
          Text(
            'Groups: ${_groupNames(campaign)}',
            style: const TextStyle(color: Colors.white54, fontSize: 12),
          ),
          const SizedBox(height: 12),
          Wrap(
            spacing: 7,
            runSpacing: 6,
            children: [
              _metric('Verified', verified, const Color(0xFF65E6C4)),
              _metric('Pending', pending, Colors.white70),
              if (held > 0) _metric('Held', held, Colors.orangeAccent),
              if (failed > 0) _metric('Failed', failed, Colors.orangeAccent),
              if (uncertain > 0)
                _metric('Needs review', uncertain, Colors.redAccent),
              if (missed > 0) _metric('Missed', missed, Colors.white38),
            ],
          ),
          const SizedBox(height: 8),
          Wrap(
            spacing: 8,
            children: [
              if (deliveries.isNotEmpty)
                TextButton.icon(
                  onPressed: () => showModalBottomSheet<void>(
                    context: context,
                    useSafeArea: true,
                    showDragHandle: true,
                    isScrollControlled: true,
                    builder: (_) => PromoteDeliveryReport(
                      name: campaign['name'].toString(),
                      deliveries: deliveries,
                      groups: _groupLabels,
                    ),
                  ),
                  icon: const Icon(Icons.bar_chart),
                  label: const Text('Delivery report'),
                ),
              if (state == 'DRAFT') ...[
                TextButton.icon(
                  onPressed: busy || !canReview
                      ? null
                      : () => showModalBottomSheet<void>(
                          context: context,
                          isScrollControlled: true,
                          useSafeArea: true,
                          showDragHandle: true,
                          builder: (_) => PromotePreview(
                            id: campaign['id'].toString(),
                            revision: campaign['revision'] as int? ?? 0,
                            count: campaign['targetAdCount'] as int,
                            groups: _groupLabels,
                          ),
                        ),
                  icon: const Icon(Icons.visibility_outlined),
                  label: const Text('Preview ads'),
                ),
                TextButton.icon(
                  onPressed: busy || !canReview
                      ? null
                      : () => _openForm(source: campaign, editing: true),
                  icon: const Icon(Icons.edit_outlined),
                  label: const Text('Edit draft'),
                ),
              ],
              TextButton.icon(
                onPressed: busy || !canReview
                    ? null
                    : () => _openForm(source: campaign),
                icon: const Icon(Icons.copy_outlined),
                label: const Text('Duplicate'),
              ),
            ],
          ),
          if (state == 'DRAFT' || state == 'PAUSED' || state == 'ACTIVE') ...[
            const SizedBox(height: 14),
            Row(
              children: [
                if (state == 'DRAFT' || state == 'PAUSED')
                  Expanded(
                    child: FilledButton.icon(
                      onPressed: busy || !canReview
                          ? null
                          : () => _changeStatus(campaign, 'ACTIVE'),
                      icon: const Icon(Icons.play_arrow),
                      label: Text(state == 'DRAFT' ? 'Activate' : 'Resume'),
                    ),
                  ),
                if (state == 'ACTIVE')
                  Expanded(
                    child: OutlinedButton.icon(
                      onPressed: busy
                          ? null
                          : () => _changeStatus(campaign, 'PAUSED'),
                      icon: const Icon(Icons.pause),
                      label: const Text('Pause'),
                    ),
                  ),
                const SizedBox(width: 8),
                IconButton(
                  onPressed: busy
                      ? null
                      : () => _changeStatus(campaign, 'CANCELLED'),
                  icon: const Icon(Icons.stop_circle_outlined),
                  tooltip: 'Cancel campaign',
                ),
              ],
            ),
          ],
        ],
      ),
    );
  }

  Map<String, String> get _groupLabels => {
    for (final target in _targets)
      target['id'].toString(): target['name'].toString(),
  };

  String _groupNames(Map<String, dynamic> campaign) {
    final names = _groupLabels;
    return (campaign['targets'] as List? ?? const [])
        .map(
          (target) => names[(target as Map)['targetId']] ?? 'Unavailable group',
        )
        .join(', ');
  }

  String _listingName(String id) {
    for (final item in _listings) {
      if (item['id'] == id) return item['title'].toString();
    }
    return id;
  }

  Widget _status(String value) => Container(
    padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 5),
    decoration: BoxDecoration(
      color: _statusColor(value).withValues(alpha: .12),
      borderRadius: BorderRadius.circular(30),
    ),
    child: Text(
      value.toLowerCase(),
      style: TextStyle(
        color: _statusColor(value),
        fontSize: 11,
        fontWeight: FontWeight.w800,
      ),
    ),
  );
  Color _statusColor(String value) => switch (value) {
    'ACTIVE' => const Color(0xFF65E6C4),
    'PAUSED' => Colors.orangeAccent,
    'COMPLETED' => Colors.lightBlueAccent,
    'CANCELLED' => Colors.white38,
    _ => Colors.white70,
  };
  Widget _metric(String label, int count, Color color) => Container(
    padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 6),
    decoration: BoxDecoration(
      color: color.withValues(alpha: .09),
      borderRadius: BorderRadius.circular(10),
    ),
    child: Text(
      '$label  $count',
      style: TextStyle(color: color, fontSize: 11, fontWeight: FontWeight.w700),
    ),
  );
  Widget _stateMessage(
    String title,
    String body,
    IconData icon, {
    VoidCallback? onRetry,
  }) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 22),
    child: Center(
      child: Column(
        children: [
          Icon(icon, size: 30, color: Colors.white38),
          const SizedBox(height: 10),
          Text(title, style: const TextStyle(fontWeight: FontWeight.w700)),
          const SizedBox(height: 5),
          Text(
            body,
            textAlign: TextAlign.center,
            style: const TextStyle(color: Colors.white54),
          ),
          if (onRetry != null)
            TextButton(onPressed: onRetry, child: const Text('Try again')),
        ],
      ),
    ),
  );
  String _duration(int millis) => '${millis ~/ 3_600_000}h';
  String _date(DateTime date) =>
      '${date.day}/${date.month} ${date.hour.toString().padLeft(2, '0')}:${date.minute.toString().padLeft(2, '0')}';
}

class _CampaignForm extends StatefulWidget {
  const _CampaignForm({
    required this.listings,
    required this.targets,
    this.source,
    required this.editing,
  });
  final Map<String, dynamic>? source;
  final bool editing;
  final List<Map<String, dynamic>> listings;
  final List<Map<String, dynamic>> targets;

  @override
  State<_CampaignForm> createState() => _CampaignFormState();
}

class _CampaignFormState extends State<_CampaignForm> {
  final _formKey = GlobalKey<FormState>();
  final _name = TextEditingController();
  final _count = TextEditingController(text: '1');
  final _discountLabel = TextEditingController();
  final _discountAmount = TextEditingController();
  final _cta = TextEditingController();
  final _feature = TextEditingController();
  final _location = TextEditingController();
  final _contact = TextEditingController();
  String? _primaryId;
  final Set<String> _supportIds = {};
  final Set<String> _targetIds = {};
  int _durationHours = 24;
  bool _saving = false;
  String? _saveError;
  bool _missingSelections = false;

  @override
  void initState() {
    super.initState();
    final source = widget.source;
    if (source == null) {
      _primaryId = widget.listings.first['id']?.toString();
      return;
    }
    final name = source['name'].toString();
    _name.text = widget.editing ? name : 'Copy of ${name.characters.take(92)}';
    _count.text = source['targetAdCount'].toString();
    _durationHours = (source['durationMillis'] as int) ~/ 3600000;
    _discountLabel.text = source['discountLabel']?.toString() ?? '';
    _discountAmount.text = source['discountAmount']?.toString() ?? '';
    final listings = widget.listings.map((item) => item['id']).toSet();
    if (listings.contains(source['primaryListingId'])) {
      _primaryId = source['primaryListingId'].toString();
    }
    final support = (source['supportingListingIds'] as List? ?? const [])
        .cast<String>();
    _supportIds.addAll(support.where(listings.contains));
    final ready = widget.targets
        .where((t) => t['ready'] == true && t['allowed'] == true)
        .map((t) => t['id'])
        .toSet();
    final selected = (source['targets'] as List).map(
      (t) => (t as Map)['targetId'].toString(),
    );
    _targetIds.addAll(selected.where(ready.contains));
    _missingSelections =
        _primaryId == null ||
        _supportIds.length != support.length ||
        _targetIds.length != selected.length;
    for (final entry in (source['widgets'] as List? ?? const []).cast<Map>()) {
      final value = entry['value'].toString();
      switch (entry['type']) {
        case 'CALL_TO_ACTION':
          _cta.text = value;
        case 'FEATURE':
          _feature.text = value;
        case 'LOCATION':
          _location.text = value;
        case 'WHATSAPP':
          _contact.text = value.replaceFirst(RegExp(r'^WhatsApp: +'), '');
      }
    }
  }

  @override
  void dispose() {
    _name.dispose();
    _count.dispose();
    _discountLabel.dispose();
    _discountAmount.dispose();
    _cta.dispose();
    _feature.dispose();
    _location.dispose();
    _contact.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    if (!_formKey.currentState!.validate()) {
      _message('Check the campaign name and number of ads.');
      return;
    }
    if (_discountLabel.text.trim().isEmpty !=
        _discountAmount.text.trim().isEmpty) {
      _message(
        'Enter both the discount label and amount, or leave both blank.',
      );
      return;
    }
    if (_primaryId == null || _targetIds.isEmpty) {
      _message('Choose a primary listing and at least one ready group.');
      return;
    }
    final count = int.parse(_count.text);
    if (_targetIds.length > count) {
      _message('Schedule at least one ad per selected group.');
      return;
    }
    if (_supportIds.length > count ~/ 4) {
      _message(
        'Every fourth ad features one supporting listing. Increase the ad count or remove supporting listings.',
      );
      return;
    }
    final spacing = Duration(hours: _durationHours).inMilliseconds ~/ count;
    final ids = _targetIds.toList();
    for (var i = 0; i + ids.length < count && i < ids.length; i++) {
      final target = widget.targets.firstWhere((t) => t['id'] == ids[i]);
      final minutes = (target['intervalMinutes'] as num?)?.toInt() ?? 60;
      if (spacing * ids.length < Duration(minutes: minutes).inMilliseconds) {
        _message(
          '${target['name']} requires $minutes minutes between ads. Extend the duration or reduce the ad count.',
        );
        return;
      }
    }
    setState(() {
      _saving = true;
      _saveError = null;
    });
    try {
      final values = <String, dynamic>{
        if (widget.editing) ...{
          'id': widget.source!['id'],
          'revision': widget.source!['revision'] ?? 0,
        },
        'name': _name.text.trim(),
        'primaryListingId': _primaryId,
        'supportingListingIds': _supportIds.toList(),
        'targetIds': ids,
        'durationHours': _durationHours,
        'targetAdCount': count,
        'discountLabel': _discountLabel.text.trim(),
        'discountAmount': _discountAmount.text.trim(),
        'widgets': [
          if (_cta.text.trim().isNotEmpty)
            {'type': 'CALL_TO_ACTION', 'value': _cta.text.trim()},
          if (_feature.text.trim().isNotEmpty)
            {'type': 'FEATURE', 'value': _feature.text.trim()},
          if (_location.text.trim().isNotEmpty)
            {'type': 'LOCATION', 'value': _location.text.trim()},
          if (_contact.text.trim().isNotEmpty)
            {'type': 'WHATSAPP', 'value': 'WhatsApp: ${_contact.text.trim()}'},
        ],
      };
      if (widget.editing) {
        await AgentChannel.updatePromoteDraft(values);
      } else {
        await AgentChannel.createPromoteCampaign(values);
      }
      if (mounted && ModalRoute.of(context)?.isCurrent == true) {
        Navigator.pop(context, true);
      }
    } catch (error) {
      _message(_errorMessage(error));
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  void _message(String text) {
    if (mounted) setState(() => _saveError = text);
  }

  @override
  Widget build(BuildContext context) => Padding(
    padding: EdgeInsets.fromLTRB(
      18,
      8,
      18,
      MediaQuery.of(context).viewInsets.bottom + 24,
    ),
    child: Form(
      key: _formKey,
      child: SingleChildScrollView(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          mainAxisSize: MainAxisSize.min,
          children: [
            Text(
              widget.editing
                  ? 'Edit draft'
                  : widget.source != null
                  ? 'Duplicate campaign'
                  : 'New Promote campaign',
              style: const TextStyle(fontSize: 21, fontWeight: FontWeight.w800),
            ),
            const SizedBox(height: 5),
            const Text(
              'Nothing posts until you activate this draft.',
              style: TextStyle(color: Colors.white54),
            ),
            if (_missingSelections)
              const Text(
                'Some listings or groups are unavailable. Review the remaining selections before saving.',
                style: TextStyle(color: Colors.orangeAccent),
              ),
            const SizedBox(height: 18),
            TextFormField(
              controller: _name,
              maxLength: 100,
              decoration: const InputDecoration(labelText: 'Campaign name'),
              validator: (v) =>
                  (v?.trim().isEmpty ?? true) ? 'Add a name' : null,
            ),
            const SizedBox(height: 14),
            DropdownButtonFormField<String>(
              initialValue: _primaryId,
              isExpanded: true,
              decoration: const InputDecoration(
                labelText: 'Main product or service',
              ),
              items: widget.listings
                  .map(
                    (item) => DropdownMenuItem(
                      value: item['id'].toString(),
                      child: Text(
                        item['title'].toString(),
                        overflow: TextOverflow.ellipsis,
                      ),
                    ),
                  )
                  .toList(),
              onChanged: (value) => setState(() {
                _primaryId = value;
                _supportIds.remove(value);
              }),
            ),
            const SizedBox(height: 14),
            TextFormField(
              controller: _count,
              keyboardType: TextInputType.number,
              decoration: const InputDecoration(
                labelText: 'Number of ads',
                helperText: '1–100 ads, subject to group posting intervals',
              ),
              validator: (v) {
                final n = int.tryParse(v ?? '');
                return n == null || n < 1 || n > 100
                    ? 'Enter a number from 1 to 100'
                    : null;
              },
            ),
            const SizedBox(height: 14),
            DropdownButtonFormField<int>(
              initialValue: _durationHours,
              decoration: const InputDecoration(labelText: 'Campaign duration'),
              items:
                  ({
                        1,
                        6,
                        12,
                        24,
                        48,
                        72,
                        168,
                        336,
                        720,
                        _durationHours,
                      }.toList()..sort())
                      .map(
                        (h) => DropdownMenuItem(
                          value: h,
                          child: Text(
                            h == 1
                                ? '1 hour'
                                : h >= 168 && h % 24 == 0
                                ? '${h ~/ 24} days'
                                : '$h hours',
                          ),
                        ),
                      )
                      .toList(),
              onChanged: (v) => setState(() => _durationHours = v ?? 24),
            ),
            const SizedBox(height: 18),
            const Text(
              'Ready WhatsApp groups on this device',
              style: TextStyle(fontWeight: FontWeight.w700),
            ),
            const SizedBox(height: 5),
            ...widget.targets.map(_targetTile),
            const SizedBox(height: 16),
            const Text(
              'Optional supporting listings',
              style: TextStyle(fontWeight: FontWeight.w700),
            ),
            const Text('Every fourth ad can feature one supporting listing.'),
            Wrap(
              spacing: 7,
              children: widget.listings
                  .where((item) => item['id'] != _primaryId)
                  .map((item) {
                    final id = item['id'].toString();
                    return FilterChip(
                      label: Text(
                        item['title'].toString(),
                        overflow: TextOverflow.ellipsis,
                      ),
                      selected: _supportIds.contains(id),
                      onSelected: (yes) => setState(
                        () =>
                            yes ? _supportIds.add(id) : _supportIds.remove(id),
                      ),
                    );
                  })
                  .toList(),
            ),
            const SizedBox(height: 14),
            TextFormField(
              controller: _discountLabel,
              maxLength: 80,
              decoration: const InputDecoration(
                labelText: 'Optional discount label',
                hintText: 'Weekend offer',
              ),
            ),
            const SizedBox(height: 10),
            TextFormField(
              controller: _discountAmount,
              maxLength: 40,
              decoration: const InputDecoration(
                labelText: 'Optional discount amount',
                hintText: '10% off',
              ),
            ),
            const SizedBox(height: 10),
            TextFormField(
              controller: _cta,
              maxLength: 100,
              decoration: const InputDecoration(
                labelText: 'Optional ad widget / call to action',
                hintText: 'Message us to order',
              ),
            ),
            const SizedBox(height: 10),
            TextFormField(
              controller: _feature,
              maxLength: 180,
              decoration: const InputDecoration(
                labelText: 'Optional product feature widget',
              ),
            ),
            const SizedBox(height: 10),
            TextFormField(
              controller: _location,
              maxLength: 100,
              decoration: const InputDecoration(
                labelText: 'Optional location widget',
              ),
            ),
            const SizedBox(height: 10),
            TextFormField(
              controller: _contact,
              maxLength: 32,
              decoration: const InputDecoration(
                labelText: 'Optional WhatsApp contact widget',
              ),
            ),
            const SizedBox(height: 12),
            if (_saveError != null)
              Text(
                _saveError!,
                style: TextStyle(color: Theme.of(context).colorScheme.error),
              ),
            FilledButton.icon(
              onPressed: _saving ? null : _save,
              icon: _saving
                  ? const SizedBox.square(
                      dimension: 18,
                      child: CircularProgressIndicator(strokeWidth: 2),
                    )
                  : const Icon(Icons.save_outlined),
              label: Text(
                _saving
                    ? 'Saving draft…'
                    : widget.editing
                    ? 'Save changes'
                    : 'Save draft',
              ),
            ),
          ],
        ),
      ),
    ),
  );

  Widget _targetTile(Map<String, dynamic> target) {
    final ready = target['ready'] == true && target['allowed'] == true;
    final id = target['id'].toString();
    return CheckboxListTile(
      contentPadding: EdgeInsets.zero,
      value: ready && _targetIds.contains(id),
      onChanged: ready
          ? (checked) => setState(
              () =>
                  checked == true ? _targetIds.add(id) : _targetIds.remove(id),
            )
          : null,
      title: Text(target['name']?.toString() ?? 'Group'),
      subtitle: Text(
        ready
            ? 'Every ${target['intervalMinutes']} min · ready'
            : target['paused'] == true
            ? 'Paused in group settings'
            : 'Needs identity review or posting permission',
      ),
      activeColor: const Color(0xFF65E6C4),
      controlAffinity: ListTileControlAffinity.leading,
    );
  }
}
