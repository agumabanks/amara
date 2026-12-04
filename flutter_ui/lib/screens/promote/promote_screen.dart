import 'dart:async';
import 'package:flutter/material.dart';
import '../../bridge/agent_channel.dart';

class PromoteScreen extends StatefulWidget {
  const PromoteScreen({super.key, this.active = true});

  final bool active;

  @override
  State<PromoteScreen> createState() => _PromoteScreenState();
}

class _PromoteScreenState extends State<PromoteScreen> {
  bool _loading = true;
  bool _refreshing = false;
  bool _overviewLoaded = false;
  bool _catalogueLoaded = false;
  int _loadGeneration = 0;
  DateTime? _lastOverviewLoadedAt;
  String? _error;
  Future<List<Map<String, dynamic>>>? _catalogueFuture;
  List<Map<String, dynamic>> _campaigns = [];
  List<Map<String, dynamic>> _listings = [];
  List<Map<String, dynamic>> _targets = [];

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void didUpdateWidget(covariant PromoteScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    final lastLoaded = _lastOverviewLoadedAt;
    if (widget.active && !oldWidget.active &&
        (lastLoaded == null || DateTime.now().difference(lastLoaded) > const Duration(seconds: 20))) {
      _load();
    }
  }

  Future<void> _load() async {
    final generation = ++_loadGeneration;
    if (mounted) setState(() {
      _loading = !_overviewLoaded;
      _refreshing = _overviewLoaded;
      if (!_overviewLoaded) _error = null;
    });
    try {
      final values = await Future.wait([
        AgentChannel.promoteCampaigns(),
        AgentChannel.promoteTargets(),
      ]);
      if (!mounted || generation != _loadGeneration) return;
      setState(() {
        _campaigns = values[0];
        _targets = values[1];
        _overviewLoaded = true;
        _lastOverviewLoadedAt = DateTime.now();
        _error = null;
      });
      unawaited(_ensureCatalogue().then<void>((_) {}, onError: (Object _) {}));
    } catch (error) {
      if (!mounted || generation != _loadGeneration) return;
      if (!_overviewLoaded) {
        setState(() => _error = error.toString());
      } else {
        _snack('Could not refresh campaigns: $error');
      }
    } finally {
      if (mounted && generation == _loadGeneration) {
        setState(() { _loading = false; _refreshing = false; });
      }
    }
  }

  Future<List<Map<String, dynamic>>> _ensureCatalogue() async {
    if (_catalogueLoaded) return _listings;
    final pending = _catalogueFuture;
    if (pending != null) return pending;
    final request = AgentChannel.promoteCatalog();
    _catalogueFuture = request;
    try {
      final rows = await request;
      if (mounted) setState(() { _listings = rows; _catalogueLoaded = true; });
      return rows;
    } catch (_) {
      _catalogueFuture = null;
      rethrow;
    }
  }

  Future<void> _newCampaign() async {
    final created = await showModalBottomSheet<bool>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      showDragHandle: true,
      builder: (_) => _CampaignCatalogGate(
        targets: _targets,
        initialListings: _catalogueLoaded ? _listings : null,
        loadCatalogue: _ensureCatalogue,
      ),
    );
    if (created == true) _load();
  }

  Future<void> _changeStatus(Map<String, dynamic> campaign, String status) async {
    if (status == 'ACTIVE') {
      final accepted = await showDialog<bool>(
        context: context,
        builder: (dialogContext) => AlertDialog(
          title: const Text('Activate this campaign?'),
          content: Text(
            '${campaign['targetAdCount']} new ads will be released from the separate Promote queue across ${campaign['targetCount']} selected destinations. TikTok and each WhatsApp group keep their own saved posting limits. Successful posts appear here only after delivery is verified.',
          ),
          actions: [
            TextButton(onPressed: () => Navigator.pop(dialogContext, false), child: const Text('Review later')),
            FilledButton(onPressed: () => Navigator.pop(dialogContext, true), child: const Text('Activate')),
          ],
        ),
      );
      if (accepted != true) return;
    }
    try {
      await AgentChannel.setPromoteCampaignStatus(
        id: campaign['id'].toString(), status: status,
      );
      await _load();
      _snack(status == 'ACTIVE' ? 'Campaign activated.' : 'Campaign ${status.toLowerCase()}.');
    } catch (error) {
      _snack(error.toString());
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
          onPressed: _refreshing ? null : _load,
          icon: _refreshing
              ? const SizedBox.square(dimension: 19, child: CircularProgressIndicator(strokeWidth: 2))
              : const Icon(Icons.refresh),
          tooltip: 'Refresh campaigns and destinations',
        ),
      ],
    ),
    floatingActionButton: FloatingActionButton.extended(
      onPressed: _overviewLoaded ? _newCampaign : null,
      icon: const Icon(Icons.add), label: const Text('New campaign'),
    ),
    body: RefreshIndicator(
      onRefresh: _load,
      child: ListView(
        physics: const AlwaysScrollableScrollPhysics(),
        padding: const EdgeInsets.fromLTRB(18, 8, 18, 100),
        children: [
          _intro(),
          const SizedBox(height: 16),
          if (_loading)
            const _LoadingCard(message: 'Loading campaigns and destinations…'),
          if (_error != null && !_overviewLoaded)
            _stateMessage('Could not load Promote', _error!, Icons.error_outline, onRetry: _load),
          if (_overviewLoaded && _campaigns.isEmpty)
            _stateMessage('No campaigns yet', 'Choose a catalogue item, set the posting window and select ready TikTok and WhatsApp destinations.', Icons.campaign_outlined)
          else if (_overviewLoaded)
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
    child: const Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      Icon(Icons.campaign_outlined, color: Color(0xFF65E6C4), size: 27),
      SizedBox(height: 12),
      Text('Promote a listing on a schedule', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800)),
      SizedBox(height: 7),
      Text('Promote has its own durable queue beside Amara’s regular posting queue. It creates a different ad creative for each slot and releases it to one selected TikTok or WhatsApp destination at a time. Campaign posts do not consume normal product rotation; each platform’s posting cap and each group’s saved interval still apply.', style: TextStyle(color: Colors.white60, height: 1.4)),
      SizedBox(height: 8),
      Text('A campaign can use TikTok and ready WhatsApp groups assigned to this paired device. It does not post each ad to every destination.', style: TextStyle(color: Color(0xFFFFD18A), fontSize: 12, height: 1.4)),
    ]),
  );

  Widget _campaignCard(Map<String, dynamic> campaign) {
    final state = campaign['status']?.toString() ?? 'DRAFT';
    final primary = _listingName(campaign['primaryListingId']?.toString() ?? '');
    final campaignTargets = (campaign['targets'] as List? ?? const []).cast<Map>();
    final names = campaignTargets.map((target) {
      if (target['destination'] == 'TIKTOK') {
        return _targets.firstWhere((row) => row['destination'] == 'TIKTOK', orElse: () => {'name': 'TikTok'})['name'].toString();
      }
      return _targets.firstWhere((row) => row['id'] == target['targetId'], orElse: () => {'name': target['targetId']})['name'].toString();
    }).toList();
    final verified = (campaign['verified'] as num?)?.toInt() ?? 0;
    final failed = (campaign['failed'] as num?)?.toInt() ?? 0;
    final uncertain = (campaign['uncertain'] as num?)?.toInt() ?? 0;
    final pending = (campaign['pending'] as num?)?.toInt() ?? 0;
    final missed = (campaign['missed'] as num?)?.toInt() ?? 0;
    final activationBlocker = campaign['activationBlocker']?.toString().trim() ?? '';
    final receipts = (campaign['receipts'] as List? ?? const []).cast<Map>();
    final start = DateTime.fromMillisecondsSinceEpoch((campaign['startsAtMillis'] as num?)?.toInt() ?? 0).toLocal();
    return Container(
      margin: const EdgeInsets.only(bottom: 12),
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(color: const Color(0xFF111515), borderRadius: BorderRadius.circular(19), border: Border.all(color: Colors.white.withValues(alpha: .08))),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Row(children: [Expanded(child: Text(campaign['name']?.toString() ?? 'Campaign', style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 16))), _status(state)]),
        const SizedBox(height: 7),
        Text('Main item  $primary', style: const TextStyle(color: Colors.white70)),
        const SizedBox(height: 5),
        Text('${campaign['targetAdCount']} ads · ${_duration((campaign['durationMillis'] as num?)?.toInt() ?? 0)} · starts ${_date(start)}', style: const TextStyle(color: Colors.white54, fontSize: 12)),
        const SizedBox(height: 5),
        Text('Destinations: ${names.isEmpty ? 'saved targets on this device' : names.join(', ')}', style: const TextStyle(color: Colors.white54, fontSize: 12)),
        if ((state == 'DRAFT' || state == 'PAUSED') && activationBlocker.isNotEmpty) ...[
          const SizedBox(height: 10),
          Container(
            width: double.infinity,
            padding: const EdgeInsets.all(11),
            decoration: BoxDecoration(color: Colors.orangeAccent.withValues(alpha: .08), borderRadius: BorderRadius.circular(12)),
            child: Text('Saved as a draft. Activation is blocked: $activationBlocker Recreate it with a longer window, fewer ads, or more ready destinations.', style: const TextStyle(color: Colors.orangeAccent, fontSize: 12, height: 1.35)),
          ),
        ],
        const SizedBox(height: 12),
        Wrap(spacing: 7, runSpacing: 6, children: [
          _metric('Verified', verified, const Color(0xFF65E6C4)),
          _metric('Pending', pending, Colors.white70),
          if (failed > 0) _metric('Failed', failed, Colors.orangeAccent),
          if (uncertain > 0) _metric('Needs review', uncertain, Colors.redAccent),
          if (missed > 0) _metric('Missed', missed, Colors.white38),
        ]),
        if (receipts.isNotEmpty) ExpansionTile(
          tilePadding: EdgeInsets.zero,
          title: Text('Slot receipts (${receipts.length})', style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 13)),
          children: receipts.map((receipt) {
            final timestamp = DateTime.fromMillisecondsSinceEpoch((receipt['claimedAtMillis'] as num?)?.toInt() ?? 0).toLocal();
            final target = _targetName(receipt['destination']?.toString() ?? '', receipt['targetId']?.toString() ?? '');
            final outcome = receipt['outcome']?.toString() ?? 'UNKNOWN';
            final detail = receipt['detail']?.toString() ?? '';
            return ListTile(
              dense: true,
              contentPadding: const EdgeInsets.symmetric(horizontal: 4),
              title: Text('Ad ${((receipt['index'] as num?)?.toInt() ?? 0) + 1} · $target · ${outcome.toLowerCase()}'),
              subtitle: Text('${_date(timestamp)}${detail.isEmpty ? '' : ' · $detail'}', style: const TextStyle(color: Colors.white54, fontSize: 11)),
            );
          }).toList(),
        ),
        if (state == 'DRAFT' || state == 'PAUSED' || state == 'ACTIVE') ...[
          const SizedBox(height: 14),
          Row(children: [
            if (state == 'DRAFT' || state == 'PAUSED') Expanded(child: FilledButton.icon(onPressed: () => _changeStatus(campaign, 'ACTIVE'), icon: const Icon(Icons.play_arrow), label: Text(state == 'DRAFT' ? 'Activate' : 'Resume'))),
            if (state == 'ACTIVE') Expanded(child: OutlinedButton.icon(onPressed: () => _changeStatus(campaign, 'PAUSED'), icon: const Icon(Icons.pause), label: const Text('Pause'))),
            const SizedBox(width: 8),
            IconButton(onPressed: () => _changeStatus(campaign, 'CANCELLED'), icon: const Icon(Icons.stop_circle_outlined), tooltip: 'Cancel campaign'),
          ]),
        ],
      ]),
    );
  }

  String _listingName(String id) {
    for (final item in _listings) {
      if (item['id'] == id) return item['title'].toString();
    }
    return id;
  }
  String _targetName(String destination, String id) {
    if (destination == 'TIKTOK') return 'TikTok $id';
    return _targets.firstWhere((target) => target['id'] == id, orElse: () => {'name': id})['name'].toString();
  }
  Widget _status(String value) => Container(padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 5), decoration: BoxDecoration(color: _statusColor(value).withValues(alpha: .12), borderRadius: BorderRadius.circular(30)), child: Text(value.toLowerCase(), style: TextStyle(color: _statusColor(value), fontSize: 11, fontWeight: FontWeight.w800)));
  Color _statusColor(String value) => switch (value) { 'ACTIVE' => const Color(0xFF65E6C4), 'PAUSED' => Colors.orangeAccent, 'COMPLETED' => Colors.lightBlueAccent, 'CANCELLED' => Colors.white38, _ => Colors.white70 };
  Widget _metric(String label, int count, Color color) => Container(padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 6), decoration: BoxDecoration(color: color.withValues(alpha: .09), borderRadius: BorderRadius.circular(10)), child: Text('$label  $count', style: TextStyle(color: color, fontSize: 11, fontWeight: FontWeight.w700)));
  Widget _stateMessage(String title, String body, IconData icon, {VoidCallback? onRetry}) => Padding(padding: const EdgeInsets.symmetric(vertical: 22), child: Center(child: Column(children: [Icon(icon, size: 30, color: Colors.white38), const SizedBox(height: 10), Text(title, style: const TextStyle(fontWeight: FontWeight.w700)), const SizedBox(height: 5), Text(body, textAlign: TextAlign.center, style: const TextStyle(color: Colors.white54)), if (onRetry != null) TextButton(onPressed: onRetry, child: const Text('Try again'))])));
  String _duration(int millis) => '${millis ~/ 3_600_000}h';
  String _date(DateTime date) => '${date.day}/${date.month} ${date.hour.toString().padLeft(2, '0')}:${date.minute.toString().padLeft(2, '0')}';
}

class _LoadingCard extends StatelessWidget {
  const _LoadingCard({required this.message});
  final String message;

  @override
  Widget build(BuildContext context) => Container(
    margin: const EdgeInsets.only(bottom: 12),
    padding: const EdgeInsets.all(16),
    decoration: BoxDecoration(color: const Color(0xFF111515), borderRadius: BorderRadius.circular(16)),
    child: Row(children: [
      const SizedBox.square(dimension: 18, child: CircularProgressIndicator(strokeWidth: 2)),
      const SizedBox(width: 12),
      Expanded(child: Text(message, style: const TextStyle(color: Colors.white70))),
    ]),
  );
}

class _CampaignCatalogGate extends StatefulWidget {
  const _CampaignCatalogGate({
    required this.targets,
    required this.initialListings,
    required this.loadCatalogue,
  });

  final List<Map<String, dynamic>> targets;
  final List<Map<String, dynamic>>? initialListings;
  final Future<List<Map<String, dynamic>>> Function() loadCatalogue;

  @override
  State<_CampaignCatalogGate> createState() => _CampaignCatalogGateState();
}

class _CampaignCatalogGateState extends State<_CampaignCatalogGate> {
  List<Map<String, dynamic>>? _listings;
  String? _error;
  bool _loading = false;

  @override
  void initState() {
    super.initState();
    _listings = widget.initialListings;
    if (_listings == null) _load();
  }

  Future<void> _load() async {
    setState(() { _loading = true; _error = null; });
    try {
      _listings = await widget.loadCatalogue();
    } catch (error) {
      _error = error.toString();
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    if (_loading) {
      return Padding(
        padding: EdgeInsets.fromLTRB(24, 36, 24, MediaQuery.of(context).viewInsets.bottom + 36),
        child: const Column(mainAxisSize: MainAxisSize.min, children: [
          CircularProgressIndicator(),
          SizedBox(height: 16),
          Text('Loading your catalogue', style: TextStyle(fontWeight: FontWeight.w700, fontSize: 17)),
          SizedBox(height: 6),
          Text('Campaigns stay available while products and services are fetched.', textAlign: TextAlign.center, style: TextStyle(color: Colors.white60)),
        ]),
      );
    }
    if (_error != null) {
      return Padding(
        padding: EdgeInsets.fromLTRB(24, 24, 24, MediaQuery.of(context).viewInsets.bottom + 24),
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          const Icon(Icons.cloud_off_outlined, size: 32, color: Colors.orangeAccent),
          const SizedBox(height: 10),
          const Text('Could not load the catalogue', style: TextStyle(fontWeight: FontWeight.w700, fontSize: 17)),
          const SizedBox(height: 6),
          Text(_error!, textAlign: TextAlign.center, maxLines: 3, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white60)),
          const SizedBox(height: 12),
          FilledButton.icon(onPressed: _load, icon: const Icon(Icons.refresh), label: const Text('Try again')),
        ]),
      );
    }
    final listings = _listings ?? const <Map<String, dynamic>>[];
    if (!listings.any((item) => item['imageAvailable'] == true)) {
      return Padding(
        padding: EdgeInsets.fromLTRB(24, 24, 24, MediaQuery.of(context).viewInsets.bottom + 24),
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          const Icon(Icons.image_not_supported_outlined, size: 32, color: Colors.white54),
          const SizedBox(height: 10),
          Text(listings.isEmpty ? 'No catalogue items found' : 'No promotable photos found', style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 17)),
          const SizedBox(height: 6),
          Text(listings.isEmpty ? 'Refresh your catalogue and try again.' : 'Add a usable photo to at least one product or service before creating a campaign.', textAlign: TextAlign.center, style: const TextStyle(color: Colors.white60)),
          const SizedBox(height: 12),
          TextButton(onPressed: () => Navigator.pop(context), child: const Text('Close')),
        ]),
      );
    }
    return _CampaignForm(listings: listings, targets: widget.targets);
  }
}

class _CampaignForm extends StatefulWidget {
  const _CampaignForm({required this.listings, required this.targets});
  final List<Map<String, dynamic>> listings;
  final List<Map<String, dynamic>> targets;

  @override
  State<_CampaignForm> createState() => _CampaignFormState();
}

class _CampaignFormState extends State<_CampaignForm> {
  final _formKey = GlobalKey<FormState>();
  final _name = TextEditingController(text: 'Phone boost');
  final _count = TextEditingController(text: '30');
  final _discountLabel = TextEditingController();
  final _discountAmount = TextEditingController();
  final _cta = TextEditingController();
  final _feature = TextEditingController();
  final _location = TextEditingController();
  final _contact = TextEditingController();
  String? _primaryId;
  final Set<String> _supportIds = {};
  final Set<String> _targetIds = {};
  int _durationHours = 6;
  bool _saving = false;

  @override
  void initState() {
    super.initState();
    final eligible = widget.listings.where((item) => item['imageAvailable'] == true).toList();
    final phone = eligible.where((item) => RegExp(r'phone|smartphone|mobile', caseSensitive: false)
        .hasMatch(item['title']?.toString() ?? '')).firstOrNull;
    if (eligible.isNotEmpty) _primaryId = (phone ?? eligible.first)['id']?.toString();
    _targetIds.addAll(widget.targets.where((target) => target['ready'] == true && target['allowed'] == true)
        .map((target) => target['id'].toString()));
  }

  @override
  void dispose() {
    _name.dispose(); _count.dispose(); _discountLabel.dispose(); _discountAmount.dispose(); _cta.dispose(); _feature.dispose(); _location.dispose(); _contact.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    if (!_formKey.currentState!.validate()) return;
    if (_primaryId == null) { _message('Choose a primary listing.'); return; }
    setState(() => _saving = true);
    try {
      await AgentChannel.createPromoteCampaign({
        'name': _name.text.trim(), 'primaryListingId': _primaryId,
        'supportingListingIds': _supportIds.toList(), 'targetIds': _targetIds.toList(),
        'startsAtMillis': DateTime.now().millisecondsSinceEpoch,
        'durationHours': _durationHours, 'targetAdCount': int.parse(_count.text),
        'discountLabel': _discountLabel.text.trim(), 'discountAmount': _discountAmount.text.trim(),
        'widgets': [
          if (_cta.text.trim().isNotEmpty) {'type': 'CALL_TO_ACTION', 'value': _cta.text.trim()},
          if (_feature.text.trim().isNotEmpty) {'type': 'FEATURE', 'value': _feature.text.trim()},
          if (_location.text.trim().isNotEmpty) {'type': 'LOCATION', 'value': _location.text.trim()},
          if (_contact.text.trim().isNotEmpty) {'type': 'WHATSAPP', 'value': 'WhatsApp: ${_contact.text.trim()}'},
        ],
      });
      if (mounted) Navigator.pop(context, true);
    } catch (error) {
      _message(error.toString());
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  void _message(String text) => ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));

  Future<void> _pickPrimary() async {
    final selected = await showDialog<List<Map<String, dynamic>>>(
      context: context,
      builder: (_) => _ListingPickerDialog(
        title: 'Choose the main item',
        listings: widget.listings,
        selectedIds: _primaryId == null ? const <String>{} : {_primaryId!},
      ),
    );
    if (selected == null || selected.isEmpty) return;
    final id = selected.first['id'].toString();
    setState(() {
      _primaryId = id;
      _supportIds.remove(id);
    });
  }

  Future<void> _pickSupporting() async {
    final selected = await showDialog<List<Map<String, dynamic>>>(
      context: context,
      builder: (_) => _ListingPickerDialog(
        title: 'Add supporting items',
        listings: widget.listings,
        selectedIds: _supportIds,
        excludedId: _primaryId,
        multiSelect: true,
      ),
    );
    if (selected == null) return;
    setState(() {
      _supportIds
        ..clear()
        ..addAll(selected.map((item) => item['id'].toString()));
    });
  }

  Map<String, dynamic> get _primaryListing => widget.listings.firstWhere(
    (item) => item['id']?.toString() == _primaryId,
    orElse: () => widget.listings.first,
  );

  String _priceLabel(dynamic value) {
    final amount = value is num ? value : num.tryParse(value?.toString() ?? '');
    if (amount == null || amount <= 0) return 'Price not listed';
    return 'UGX ${amount.round()}';
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    resizeToAvoidBottomInset: true,
    body: SafeArea(top: false, child: Form(key: _formKey, child: ListView(padding: const EdgeInsets.fromLTRB(18, 8, 18, 18), children: [
      const Text('New Promote campaign', style: TextStyle(fontSize: 21, fontWeight: FontWeight.w800)),
      const SizedBox(height: 5),
      const Text('Build a draft. Nothing posts until you activate it.', style: TextStyle(color: Colors.white54)),
      const SizedBox(height: 18),
      TextFormField(controller: _name, decoration: const InputDecoration(labelText: 'Campaign name'), validator: (v) => (v?.trim().isEmpty ?? true) ? 'Add a name' : null),
      const SizedBox(height: 14),
      Text('Main product or service', style: Theme.of(context).textTheme.labelLarge),
      const SizedBox(height: 7),
      _selectedListingTile(_primaryListing, onTap: _pickPrimary),
      const SizedBox(height: 14),
      TextFormField(controller: _count, keyboardType: TextInputType.number, decoration: const InputDecoration(labelText: 'Total ads across destinations', helperText: '1–100. Ads rotate across selected destinations, subject to platform caps and group intervals.'), validator: (v) { final n = int.tryParse(v ?? ''); return n == null || n < 1 || n > 100 ? 'Enter a number from 1 to 100' : null; }),
      const SizedBox(height: 14),
      DropdownButtonFormField<int>(initialValue: _durationHours, decoration: const InputDecoration(labelText: 'Campaign duration'), items: const [6, 12, 24, 48, 72].map((h) => DropdownMenuItem(value: h, child: Text('$h hours'))).toList(), onChanged: (v) => setState(() => _durationHours = v ?? 6)),
      const SizedBox(height: 18),
      const Text('Posting destinations on this device (each ad goes to one)', style: TextStyle(fontWeight: FontWeight.w700)),
      const SizedBox(height: 5),
      ...widget.targets.map(_targetTile),
      const SizedBox(height: 8),
      const Text('Saving keeps this as a draft, even when no destination is ready yet. Add an approved destination before activation; intervals and daily platform caps are checked then.', style: TextStyle(color: Colors.white54, fontSize: 12, height: 1.35)),
      const SizedBox(height: 16),
      const Text('Optional supporting listings', style: TextStyle(fontWeight: FontWeight.w700)),
      const SizedBox(height: 7),
      OutlinedButton.icon(
        onPressed: _pickSupporting,
        icon: const Icon(Icons.search),
        label: Text(_supportIds.isEmpty ? 'Search catalogue' : 'Add or remove items (${_supportIds.length} selected)'),
      ),
      if (_supportIds.isEmpty)
        const Padding(
          padding: EdgeInsets.only(top: 4),
          child: Text('The main item will appear in every ad.', style: TextStyle(color: Colors.white54, fontSize: 12)),
        )
      else
        Padding(
          padding: const EdgeInsets.only(top: 5),
          child: Wrap(spacing: 7, runSpacing: 4, children: widget.listings
            .where((item) => _supportIds.contains(item['id']?.toString()))
            .map((item) => InputChip(
              avatar: Icon(_listingIcon(item), size: 17),
              label: ConstrainedBox(
                constraints: const BoxConstraints(maxWidth: 230),
                child: Text(item['title']?.toString() ?? 'Catalogue item', overflow: TextOverflow.ellipsis),
              ),
              onDeleted: () => setState(() => _supportIds.remove(item['id'].toString())),
            )).toList()),
        ),
      const SizedBox(height: 14),
      TextFormField(controller: _discountLabel, decoration: const InputDecoration(labelText: 'Optional discount label', hintText: 'Weekend offer')),
      const SizedBox(height: 10),
      TextFormField(controller: _discountAmount, decoration: const InputDecoration(labelText: 'Optional discount amount', hintText: '10% off')),
      const SizedBox(height: 10),
      TextFormField(controller: _cta, maxLength: 100, decoration: const InputDecoration(labelText: 'Optional ad widget / call to action', hintText: 'Message us to order')),
      const SizedBox(height: 10),
      TextFormField(controller: _feature, maxLength: 180, decoration: const InputDecoration(labelText: 'Optional product feature widget')),
      const SizedBox(height: 10),
      TextFormField(controller: _location, maxLength: 100, decoration: const InputDecoration(labelText: 'Optional location widget')),
      const SizedBox(height: 10),
      TextFormField(controller: _contact, maxLength: 32, decoration: const InputDecoration(labelText: 'Optional WhatsApp contact widget')),
    ])),
    ),
    bottomNavigationBar: SafeArea(top: false, child: Padding(
      padding: const EdgeInsets.fromLTRB(18, 8, 18, 12),
      child: FilledButton.icon(onPressed: _saving ? null : _save,
        icon: _saving ? const SizedBox.square(dimension: 18, child: CircularProgressIndicator(strokeWidth: 2)) : const Icon(Icons.save_outlined),
        label: Text(_saving ? 'Saving draft…' : 'Save draft')),
    )),
  );

  Widget _targetTile(Map<String, dynamic> target) {
    final ready = target['ready'] == true && target['allowed'] == true;
    final id = target['id'].toString();
    return CheckboxListTile(
      contentPadding: EdgeInsets.zero,
      value: ready && _targetIds.contains(id),
      onChanged: ready ? (checked) => setState(() => checked == true ? _targetIds.add(id) : _targetIds.remove(id)) : null,
      title: Text(target['name']?.toString() ?? 'Group'),
      subtitle: Text(ready ? 'Every ${target['intervalMinutes']} min · ready' : target['readinessReason']?.toString() ?? (target['paused'] == true ? 'Paused in group settings' : 'Needs identity review or posting permission')),
      activeColor: const Color(0xFF65E6C4),
      controlAffinity: ListTileControlAffinity.leading,
    );
  }

  Widget _selectedListingTile(Map<String, dynamic> item, {required VoidCallback onTap}) {
    final type = item['type']?.toString().toUpperCase() == 'SERVICE' ? 'Service' : 'Product';
    final description = _plainListingDescription(item['description']);
    return Material(
      color: const Color(0xFF151A19),
      borderRadius: BorderRadius.circular(14),
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(14),
        child: Container(
          padding: const EdgeInsets.all(13),
          decoration: BoxDecoration(borderRadius: BorderRadius.circular(14), border: Border.all(color: Colors.white24)),
          child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Icon(_listingIcon(item), color: const Color(0xFF65E6C4)),
            const SizedBox(width: 11),
            Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(item['title']?.toString() ?? 'Catalogue item', maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(fontWeight: FontWeight.w700)),
              const SizedBox(height: 4),
              Text('$type · ${_priceLabel(item['priceUgx'])}', style: const TextStyle(color: Color(0xFF65E6C4), fontSize: 12)),
              if (description.isNotEmpty) ...[
                const SizedBox(height: 4),
                Text(description, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white60, fontSize: 12)),
              ],
            ])),
            const SizedBox(width: 7),
            const Icon(Icons.search, color: Colors.white60),
          ]),
        ),
      ),
    );
  }
}

IconData _listingIcon(Map<String, dynamic> item) =>
    item['type']?.toString().toUpperCase() == 'SERVICE' ? Icons.miscellaneous_services_outlined : Icons.inventory_2_outlined;

class _ListingPickerDialog extends StatefulWidget {
  const _ListingPickerDialog({
    required this.title,
    required this.listings,
    required this.selectedIds,
    this.excludedId,
    this.multiSelect = false,
  });

  final String title;
  final List<Map<String, dynamic>> listings;
  final Set<String> selectedIds;
  final String? excludedId;
  final bool multiSelect;

  @override
  State<_ListingPickerDialog> createState() => _ListingPickerDialogState();
}

class _ListingPickerDialogState extends State<_ListingPickerDialog> {
  final TextEditingController _search = TextEditingController();
  late final Set<String> _selected = {...widget.selectedIds};
  late final List<_PromoteListingEntry> _entries;
  int _productCount = 0;
  int _serviceCount = 0;
  int _photoCount = 0;
  Timer? _searchTimer;
  String _kind = 'ALL';

  @override
  void initState() {
    super.initState();
    _entries = widget.listings.map(_PromoteListingEntry.new).toList(growable: false);
    _serviceCount = _entries.where((entry) => entry.isService).length;
    _productCount = _entries.length - _serviceCount;
    _photoCount = _entries.where((entry) => entry.hasPhoto).length;
  }

  @override
  void dispose() {
    _searchTimer?.cancel();
    _search.dispose();
    super.dispose();
  }

  List<_PromoteSearchResult> get _filtered {
    final query = _normalizeListingQuery(_search.text);
    final candidates = _entries.where((entry) {
      final id = entry.listing['id']?.toString() ?? '';
      if (id == widget.excludedId) return false;
      final type = entry.isService ? 'SERVICE' : 'PRODUCT';
      if (_kind != 'ALL' && type != _kind) return false;
      return true;
    });
    if (query.isEmpty) {
      final suggestions = candidates.toList()
        ..sort((a, b) {
          final aSelected = _selected.contains(a.listing['id']?.toString());
          final bSelected = _selected.contains(b.listing['id']?.toString());
          if (aSelected != bSelected) return aSelected ? -1 : 1;
          final views = b.viewCount.compareTo(a.viewCount);
          return views != 0 ? views : a.title.compareTo(b.title);
        });
      return suggestions.take(30).map((entry) => _PromoteSearchResult(entry, 0)).toList(growable: false);
    }

    final tokens = query.split(' ').where((token) => token.isNotEmpty).toList(growable: false);
    final matches = <_PromoteSearchResult>[];
    for (final entry in candidates) {
      final score = entry.score(query, tokens);
      if (score >= 0) matches.add(_PromoteSearchResult(entry, score));
    }
    matches.sort((a, b) {
      final score = b.score.compareTo(a.score);
      if (score != 0) return score;
      final views = b.entry.viewCount.compareTo(a.entry.viewCount);
      return views != 0 ? views : a.entry.title.compareTo(b.entry.title);
    });
    return matches;
  }

  void _searchChanged(String _) {
    _searchTimer?.cancel();
    _searchTimer = Timer(const Duration(milliseconds: 120), () {
      if (mounted) setState(() {});
    });
  }

  void _finish() {
    final selected = _entries.where((entry) => _selected.contains(entry.listing['id']?.toString()))
        .map((entry) => entry.listing).toList(growable: false);
    Navigator.pop(context, selected);
  }

  @override
  Widget build(BuildContext context) {
    final results = _filtered;
    final query = _normalizeListingQuery(_search.text);
    final height = MediaQuery.sizeOf(context).height;
    final availableHeight = height - MediaQuery.of(context).viewInsets.bottom;
    return AlertDialog(
      title: Text(widget.title),
      content: SizedBox(
        width: 560,
        height: (availableHeight * .66).clamp(180.0, 620.0).toDouble(),
        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          TextField(
            controller: _search,
            autofocus: true,
            onChanged: _searchChanged,
            textInputAction: TextInputAction.search,
            decoration: InputDecoration(
              hintText: 'Search a product, brand, model, or service',
              prefixIcon: const Icon(Icons.search),
              suffixIcon: _search.text.isEmpty ? null : IconButton(
                tooltip: 'Clear search',
                onPressed: () { _searchTimer?.cancel(); _search.clear(); setState(() {}); },
                icon: const Icon(Icons.close),
              ),
              border: const OutlineInputBorder(),
            ),
          ),
          const SizedBox(height: 10),
          Wrap(spacing: 7, children: [
            _filterChip('ALL', 'All ${widget.listings.length}'),
            _filterChip('PRODUCT', 'Products $_productCount'),
            _filterChip('SERVICE', 'Services $_serviceCount'),
          ]),
          const SizedBox(height: 7),
          Text(
            query.isEmpty
                ? '${_entries.any((entry) => entry.viewCount > 0) ? 'Most viewed' : 'Suggested items'} · ${results.length} shown · $_photoCount with usable photos'
                : '${results.length} ranked matches · $_photoCount with usable photos in the catalogue',
            style: const TextStyle(color: Colors.white54, fontSize: 12),
          ),
          const SizedBox(height: 4),
          Expanded(child: results.isEmpty
            ? const Center(child: Text('No matching catalogue items. Try another search.', textAlign: TextAlign.center, style: TextStyle(color: Colors.white60)))
            : ListView.separated(
                itemCount: results.length,
                separatorBuilder: (_, __) => const Divider(height: 1),
                itemBuilder: (context, index) {
                  final result = results[index];
                  final entry = result.entry;
                  final item = entry.listing;
                  final id = item['id']?.toString() ?? '';
                  final selected = _selected.contains(id);
                  final hasPhoto = entry.hasPhoto;
                  final type = entry.isService ? 'Service' : 'Product';
                  final description = _plainListingDescription(item['description']);
                  final category = entry.category.isEmpty ? '' : ' · ${entry.category}';
                  final views = entry.viewCount > 0 ? ' · ${entry.viewCount} views' : '';
                  final detail = '$type$category · ${_price(item['priceUgx'])}$views${hasPhoto ? '' : ' · Needs a usable photo'}${description.isEmpty ? '' : ' · $description'}';
                  return ListTile(
                    key: ValueKey('promote-listing-$id'),
                    contentPadding: const EdgeInsets.symmetric(horizontal: 3, vertical: 3),
                    leading: Icon(_listingIcon(item), color: const Color(0xFF65E6C4)),
                    enabled: hasPhoto,
                    title: Text(item['title']?.toString() ?? 'Catalogue item', maxLines: 2, overflow: TextOverflow.ellipsis),
                    subtitle: Text(detail, maxLines: 2, overflow: TextOverflow.ellipsis, style: const TextStyle(color: Colors.white60, fontSize: 12)),
                    trailing: !hasPhoto
                      ? const Icon(Icons.image_not_supported_outlined, color: Colors.white38)
                      : widget.multiSelect
                      ? Checkbox(value: selected, onChanged: (_) => _toggle(id))
                      : selected ? const Icon(Icons.check_circle, color: Color(0xFF65E6C4)) : const Icon(Icons.chevron_right),
                    onTap: !hasPhoto ? null : () {
                      if (widget.multiSelect) {
                        _toggle(id);
                      } else {
                        Navigator.pop(context, <Map<String, dynamic>>[item]);
                      }
                    },
                  );
                },
              )),
        ]),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.pop(context), child: const Text('Cancel')),
        if (widget.multiSelect)
          FilledButton(onPressed: _finish, child: Text('Use selected (${_selected.length})')),
      ],
    );
  }

  Widget _filterChip(String value, String label) => ChoiceChip(
    label: Text(label),
    selected: _kind == value,
    onSelected: (_) => setState(() => _kind = value),
  );

  void _toggle(String id) => setState(() => _selected.contains(id) ? _selected.remove(id) : _selected.add(id));

  String _price(dynamic value) {
    final amount = value is num ? value : num.tryParse(value?.toString() ?? '');
    if (amount == null || amount <= 0) return 'Price not listed';
    return 'UGX ${amount.round()}';
  }
}

class _PromoteListingEntry {
  _PromoteListingEntry(this.listing)
      : isService = listing['type']?.toString().toUpperCase() == 'SERVICE',
        hasPhoto = listing['imageAvailable'] == true,
        title = listing['title']?.toString() ?? '',
        category = listing['category']?.toString().trim() ?? '',
        viewCount = listing['viewCount'] is num ? (listing['viewCount'] as num).toInt() : 0,
        normalizedTitle = _normalizeListingQuery(listing['title']?.toString() ?? ''),
        normalizedCategory = _normalizeListingQuery(listing['category']?.toString() ?? ''),
        normalizedDescription = _normalizeListingQuery(_plainListingDescription(listing['description'])),
        normalizedId = _normalizeListingQuery(listing['id']?.toString() ?? '');

  final Map<String, dynamic> listing;
  final String title;
  final String category;
  final String normalizedTitle;
  final String normalizedCategory;
  final String normalizedDescription;
  final String normalizedId;
  final bool isService;
  final bool hasPhoto;
  final int viewCount;

  late final List<String> _titleWords = _listingWords(normalizedTitle);
  late final List<String> _categoryWords = _listingWords(normalizedCategory);
  late final List<String> _descriptionWords = _listingWords(normalizedDescription);

  int score(String query, List<String> queryTokens) {
    if (normalizedTitle == query || normalizedId == query) return 12000;
    if (normalizedTitle.startsWith(query)) return 10000;
    if (normalizedTitle.contains(query)) return 8500;

    var matched = 0;
    var score = 0;
    for (final token in queryTokens) {
      if (normalizedId.contains(token)) {
        matched++;
        score += 2600;
      } else if (_titleWords.any((word) => word == token)) {
        matched++;
        score += 2200;
      } else if (_titleWords.any((word) => word.startsWith(token))) {
        matched++;
        score += 1800;
      } else if (_categoryWords.any((word) => word == token || word.startsWith(token))) {
        matched++;
        score += 1200;
      } else if (_descriptionWords.any((word) => word == token || word.startsWith(token))) {
        matched++;
        score += 500;
      } else if (token.length >= 4 && _titleWords.any((word) => _isCloseSpelling(token, word))) {
        matched++;
        score += 2400;
        if (_titleWords.isNotEmpty && _isCloseSpelling(token, _titleWords.first)) {
          score += 1200;
        }
      }
    }
    if (matched == 0) return -1;
    if (matched == queryTokens.length) score += 1800;
    return score + (hasPhoto ? 25 : 0);
  }
}

class _PromoteSearchResult {
  const _PromoteSearchResult(this.entry, this.score);
  final _PromoteListingEntry entry;
  final int score;
}

String _plainListingDescription(dynamic value) {
  var text = value?.toString() ?? '';
  text = text.replaceAll(RegExp(r'<[^>]*>'), ' ');
  final entities = <String, String>{
    '&nbsp;': ' ', '&#160;': ' ', '&amp;': '&', '&lt;': '<', '&gt;': '>',
    '&quot;': '"', '&#39;': String.fromCharCode(39), '&#x27;': String.fromCharCode(39),
  };
  for (final entry in entities.entries) {
    text = text.replaceAll(RegExp(entry.key, caseSensitive: false), entry.value);
  }
  return text.replaceAll(RegExp(r'\s+'), ' ').trim();
}

String _normalizeListingQuery(String value) => value
    .toLowerCase()
    .replaceAll(RegExp(r'[^a-z0-9]+'), ' ')
    .trim()
    .replaceAll(RegExp(r'\s+'), ' ');

List<String> _listingWords(String value) => value.split(' ').where((word) => word.isNotEmpty).toList(growable: false);

bool _isCloseSpelling(String query, String candidate) {
  final maxDistance = query.length >= 6 ? 2 : 1;
  if ((query.length - candidate.length).abs() > maxDistance) return false;
  var previous = List<int>.generate(candidate.length + 1, (index) => index);
  for (var row = 1; row <= query.length; row++) {
    final current = List<int>.filled(candidate.length + 1, row);
    var rowMinimum = current[0];
    for (var column = 1; column <= candidate.length; column++) {
      final substitutionCost = query.codeUnitAt(row - 1) == candidate.codeUnitAt(column - 1) ? 0 : 1;
      var distance = current[column - 1] + 1;
      final deletion = previous[column] + 1;
      if (deletion < distance) distance = deletion;
      final substitution = previous[column - 1] + substitutionCost;
      if (substitution < distance) distance = substitution;
      current[column] = distance;
      if (current[column] < rowMinimum) rowMinimum = current[column];
    }
    if (rowMinimum > maxDistance) return false;
    previous = current;
  }
  return previous.last <= maxDistance;
}
