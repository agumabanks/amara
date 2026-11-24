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
  String? _error;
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
    if (widget.active && !oldWidget.active) _load();
  }

  Future<void> _load() async {
    if (mounted) setState(() { _loading = true; _error = null; });
    try {
      final values = await Future.wait([
        AgentChannel.promoteCampaigns(),
        AgentChannel.promoteCatalog(),
        AgentChannel.promoteTargets(),
      ]);
      if (!mounted) return;
      setState(() {
        _campaigns = values[0];
        _listings = values[1].where((item) => item['imageAvailable'] == true).toList();
        _targets = values[2];
        _loading = false;
      });
    } catch (error) {
      if (!mounted) return;
      setState(() { _error = error.toString(); _loading = false; });
    }
  }

  Future<void> _newCampaign() async {
    if (_listings.isEmpty) {
      _snack('No active catalogue listings with usable photos were found.');
      return;
    }
    final created = await showModalBottomSheet<bool>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      showDragHandle: true,
      builder: (_) => _CampaignForm(listings: _listings, targets: _targets),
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
      actions: [IconButton(onPressed: _load, icon: const Icon(Icons.refresh), tooltip: 'Refresh campaigns')],
    ),
    floatingActionButton: FloatingActionButton.extended(
      onPressed: _loading ? null : _newCampaign,
      icon: const Icon(Icons.add), label: const Text('New campaign'),
    ),
    body: _loading
        ? const Center(child: CircularProgressIndicator())
        : _error != null
            ? _stateMessage('Could not load Promote', _error!, Icons.error_outline, onRetry: _load)
            : RefreshIndicator(
                onRefresh: _load,
                child: ListView(
                  padding: const EdgeInsets.fromLTRB(18, 8, 18, 100),
                  children: [
                    _intro(),
                    const SizedBox(height: 20),
                    if (_campaigns.isEmpty)
                      _stateMessage('No campaigns yet', 'Choose a catalogue item, set the posting window and select ready TikTok and WhatsApp destinations.', Icons.campaign_outlined)
                    else ..._campaigns.map(_campaignCard),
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
    final phone = widget.listings.where((item) => RegExp(r'phone|smartphone|mobile', caseSensitive: false)
        .hasMatch(item['title']?.toString() ?? '')).firstOrNull;
    _primaryId = (phone ?? widget.listings.first)['id']?.toString();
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
    if (_primaryId == null || _targetIds.isEmpty) { _message('Choose a primary listing, TikTok, and at least one ready WhatsApp group.'); return; }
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

  @override
  Widget build(BuildContext context) => Padding(
    padding: EdgeInsets.fromLTRB(18, 8, 18, MediaQuery.of(context).viewInsets.bottom + 24),
    child: Form(key: _formKey, child: ListView(shrinkWrap: true, children: [
      const Text('New Promote campaign', style: TextStyle(fontSize: 21, fontWeight: FontWeight.w800)),
      const SizedBox(height: 5),
      const Text('Build a draft. Nothing posts until you activate it.', style: TextStyle(color: Colors.white54)),
      const SizedBox(height: 18),
      TextFormField(controller: _name, decoration: const InputDecoration(labelText: 'Campaign name'), validator: (v) => (v?.trim().isEmpty ?? true) ? 'Add a name' : null),
      const SizedBox(height: 14),
      DropdownButtonFormField<String>(
        initialValue: _primaryId, isExpanded: true, decoration: const InputDecoration(labelText: 'Main product or service'),
        items: widget.listings.map((item) => DropdownMenuItem(value: item['id'].toString(), child: Text(item['title'].toString(), overflow: TextOverflow.ellipsis))).toList(),
        onChanged: (value) => setState(() { _primaryId = value; _supportIds.remove(value); }),
      ),
      const SizedBox(height: 14),
      TextFormField(controller: _count, keyboardType: TextInputType.number, decoration: const InputDecoration(labelText: 'Total ads across destinations', helperText: '1–100. Ads rotate across selected destinations, subject to platform caps and group intervals.'), validator: (v) { final n = int.tryParse(v ?? ''); return n == null || n < 1 || n > 100 ? 'Enter a number from 1 to 100' : null; }),
      const SizedBox(height: 14),
      DropdownButtonFormField<int>(initialValue: _durationHours, decoration: const InputDecoration(labelText: 'Campaign duration'), items: const [6, 12, 24, 48, 72].map((h) => DropdownMenuItem(value: h, child: Text('$h hours'))).toList(), onChanged: (v) => setState(() => _durationHours = v ?? 6)),
      const SizedBox(height: 18),
      const Text('Posting destinations on this device (each ad goes to one)', style: TextStyle(fontWeight: FontWeight.w700)),
      const SizedBox(height: 5),
      ...widget.targets.map(_targetTile),
      const SizedBox(height: 16),
      const Text('Optional supporting listings', style: TextStyle(fontWeight: FontWeight.w700)),
      Wrap(spacing: 7, children: widget.listings.where((item) => item['id'] != _primaryId).map((item) {
        final id = item['id'].toString();
        return FilterChip(label: Text(item['title'].toString(), overflow: TextOverflow.ellipsis), selected: _supportIds.contains(id), onSelected: (yes) => setState(() => yes ? _supportIds.add(id) : _supportIds.remove(id)));
      }).toList()),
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
      const SizedBox(height: 12),
      FilledButton.icon(onPressed: _saving ? null : _save, icon: _saving ? const SizedBox.square(dimension: 18, child: CircularProgressIndicator(strokeWidth: 2)) : const Icon(Icons.save_outlined), label: Text(_saving ? 'Saving draft…' : 'Save draft')),
    ])),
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
}
