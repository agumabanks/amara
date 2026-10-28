import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

/// Read-only projection of recorded evidence, never a retry or publication control.
class ReceiptsScreen extends StatefulWidget {
  const ReceiptsScreen({super.key});
  @override
  State<ReceiptsScreen> createState() => _ReceiptsScreenState();
}

class _ReceiptsScreenState extends State<ReceiptsScreen> {
  static const channel = MethodChannel('com.sanaa.agent/core');
  static const labels = {
    'verified': 'Confirmed by a receipt',
    'dispatched_unverified': 'Needs checking',
    'uncertain': 'Result unknown',
    'failed_before_dispatch': 'Not sent',
    'held': 'Waiting for review',
    'prepared': 'Ready, not sent',
    'completed': 'Finished on this phone',
    'cancelled': 'Cancelled',
    'expired': 'Time ran out',
  };
  static const tasks = {
    'reply_whatsapp': 'WhatsApp reply',
    'send_whatsapp': 'WhatsApp message',
    'notify_owner_whatsapp': 'Message to your manager',
    'post_youtube_short': 'YouTube Short',
    'post_tiktok': 'TikTok video',
    'post_tiktok_story': 'TikTok story',
  };
  static const explanations = {
    'verified':
        'A receipt confirmed the action at the recorded destination. This does not prove the words were correct or a sale happened.',
    'dispatched_unverified':
        'The action was started, but the result has not been confirmed. Check the original app. Do not send or post it again automatically.',
    'uncertain':
        'Amara could not prove what happened. Check the original app before relying on this result. Do not send or post it again automatically.',
    'failed_before_dispatch':
        'This attempt stopped before sending or posting. Review the reason before deciding what to do next.',
    'held':
        'This attempt is waiting. Ask the owner to review the reason. Keep policy holds in place. Never appeal, start training, dismiss a notice or repost removed content.',
    'prepared': 'The action is ready, but nothing has been sent or posted yet.',
    'completed':
        'This task finished on the phone. It did not send a message or publish a post.',
    'cancelled': 'This attempt was cancelled before sending or posting.',
    'expired': 'This attempt ran out of time before sending or posting.',
  };
  List<Map> _rows = [];
  final Map<String, Future<List<Map>>> _history = {};
  final Set<String> _opened = {};
  String _app = 'All apps', _outcome = 'All statuses', _query = '';
  bool _loading = false;
  String? _error;
  int _request = 0;
  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final request = ++_request;
    setState(() {
      _loading = true;
      _error = null;
      _rows = [];
    });
    try {
      final value = await channel
          .invokeListMethod<dynamic>('actionReceipts', {
            if (_app != 'All apps') 'module': _app,
            if (_outcome != 'All statuses') 'outcome': _outcome,
            if (_query.isNotEmpty) 'query': _query,
            'limit': 100,
          })
          .timeout(const Duration(seconds: 10));
      if (value == null || value.any((row) => row is! Map))
        throw StateError('Receipt read unconfirmed');
      if (mounted && request == _request)
        setState(() => _rows = value.take(100).cast<Map>().toList());
    } catch (_) {
      if (mounted && request == _request)
        setState(
          () => _error =
              'We could not check the records. This does not mean there were no actions.',
        );
    } finally {
      if (mounted && request == _request) setState(() => _loading = false);
    }
  }

  Future<List<Map>> _startHistory(String key) {
    final future = _readHistory(key);
    // Attach an error observer immediately; the expanded builder may mount next frame.
    future.ignore();
    return future;
  }

  Future<List<Map>> _readHistory(String key) async {
    final value = await channel
        .invokeListMethod<dynamic>('receiptHistory', {'key': key})
        .timeout(const Duration(seconds: 10));
    if (value == null || value.any((row) => row is! Map))
      throw StateError('History read unconfirmed');
    return value.cast<Map>();
  }

  String _when(dynamic value) {
    if (value is! num || !value.isFinite || value <= 0)
      return 'Time not recorded';
    try {
      final time = DateTime.fromMillisecondsSinceEpoch(value.toInt());
      return '${time.day}/${time.month}/${time.year} at ${time.hour.toString().padLeft(2, '0')}:${time.minute.toString().padLeft(2, '0')}';
    } catch (_) {
      return 'Time could not be checked';
    }
  }

  String _text(Map row, String key) =>
      row[key] is String ? row[key] as String : '';
  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(
      title: const Text('What Amara did'),
      actions: [
        IconButton(
          tooltip: 'Check records again',
          onPressed: _loading ? null : _load,
          icon: const Icon(Icons.refresh),
        ),
      ],
    ),
    body: RefreshIndicator(
      onRefresh: _load,
      child: ListView.builder(
        physics: const AlwaysScrollableScrollPhysics(),
        padding: const EdgeInsets.all(16),
        itemCount: _rows.length + 1,
        itemBuilder: (context, index) =>
            index == 0 ? _header() : _card(_rows[index - 1]),
      ),
    ),
  );
  Widget _header() => Column(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      const Text(
        'Check what happened',
        style: TextStyle(fontSize: 22, fontWeight: FontWeight.bold),
      ),
      const SizedBox(height: 8),
      const Text(
        'A saved action is not always a completed action. A receipt does not prove a correct answer or a sale.',
      ),
      const SizedBox(height: 16),
      DropdownButtonFormField<String>(
        initialValue: _app,
        isExpanded: true,
        decoration: const InputDecoration(
          labelText: 'App',
          border: OutlineInputBorder(),
        ),
        items: [
          'All apps',
          'TikTok',
          'YouTube',
          'WhatsApp',
          'Soko',
          'Market',
          'Doctor',
          'Memory',
          'General',
        ].map((app) => DropdownMenuItem(value: app, child: Text(app))).toList(),
        onChanged: (value) {
          if (value != null) {
            _app = value;
            _load();
          }
        },
      ),
      const SizedBox(height: 12),
      DropdownButtonFormField<String>(
        initialValue: _outcome,
        isExpanded: true,
        decoration: const InputDecoration(
          labelText: 'What happened',
          border: OutlineInputBorder(),
        ),
        items: ['All statuses', ...labels.keys]
            .map(
              (status) => DropdownMenuItem(
                value: status,
                child: Text(
                  labels[status] ?? status,
                  overflow: TextOverflow.ellipsis,
                ),
              ),
            )
            .toList(),
        onChanged: (value) {
          if (value != null) {
            _outcome = value;
            _load();
          }
        },
      ),
      const SizedBox(height: 12),
      TextField(
        decoration: const InputDecoration(
          labelText: 'Search actions or destinations',
          border: OutlineInputBorder(),
          prefixIcon: Icon(Icons.search),
        ),
        onSubmitted: (value) {
          _query = value.trim();
          _load();
        },
      ),
      const SizedBox(height: 16),
      if (_loading)
        Semantics(
          liveRegion: true,
          child: const Text('Checking your records…'),
        ),
      if (_error != null) ...[
        Text(
          _error!,
          style: TextStyle(color: Theme.of(context).colorScheme.error),
        ),
        TextButton(onPressed: _load, child: const Text('Try again')),
      ],
      if (!_loading && _error == null && _rows.isEmpty)
        const Text('No saved records match this view.'),
    ],
  );
  Widget _card(Map row) {
    final status = _text(row, 'outcome');
    final key = _text(row, 'idempotency_key');
    return Card(
      margin: const EdgeInsets.only(top: 12),
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              tasks[_text(row, 'capability')] ?? 'Other recorded work',
              style: const TextStyle(fontSize: 18, fontWeight: FontWeight.bold),
            ),
            const SizedBox(height: 8),
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Icon(
                  status == 'verified'
                      ? Icons.fact_check_outlined
                      : Icons.info_outline,
                ),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(
                    labels[status] ?? 'Needs owner review',
                    style: const TextStyle(
                      fontSize: 16,
                      fontWeight: FontWeight.bold,
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 8),
            Text(_when(row['updated_at'])),
            if (_text(row, 'target').isNotEmpty)
              Text('Destination: ${_text(row, 'target')}'),
            const SizedBox(height: 8),
            Text(
              explanations[status] ??
                  'This result has not been explained. Ask the owner to review the saved evidence. No success is claimed.',
            ),
            ExpansionTile(
              title: const Text('Record details'),
              tilePadding: EdgeInsets.zero,
              onExpansionChanged: (open) {
                if (open && key.isNotEmpty)
                  setState(() {
                    _opened.add(key);
                    _history.putIfAbsent(key, () => _startHistory(key));
                  });
              },
              children: [
                for (final field in {
                  'capability': 'Action code',
                  'outcome': 'Recorded status',
                  'dispatch_certainty': 'Sending certainty',
                  'stage': 'Last step',
                  'platform': 'App',
                  'shop_scope': 'Business / account reference',
                  'evidence': 'Recorded evidence',
                  'platform_ref': 'App reference',
                  'content_hash': 'Content fingerprint',
                  'media_digest': 'Media fingerprint',
                  'app_version': 'Amara version',
                }.entries)
                  if (_text(row, field.key).isNotEmpty)
                    Align(
                      alignment: Alignment.centerLeft,
                      child: SelectableText(
                        '${field.value}: ${_text(row, field.key)}',
                      ),
                    ),
                for (final field in {
                  'intended_at': 'Planned time',
                  'prepared_at': 'Prepared',
                  'dispatched_at': 'Started sending',
                  'settled_at': 'Result recorded',
                }.entries)
                  Align(
                    alignment: Alignment.centerLeft,
                    child: Text('${field.value}: ${_when(row[field.key])}'),
                  ),
                if (row['attempt'] is int)
                  Align(
                    alignment: Alignment.centerLeft,
                    child: Text('Recorded attempt: ${row['attempt']}'),
                  ),
                if (key.isEmpty)
                  const Text(
                    'Earlier records cannot be checked without an action reference.',
                  ),
                if (_opened.contains(key))
                  FutureBuilder<List<Map>>(
                    future: _history[key],
                    builder: (context, snapshot) {
                      if (snapshot.hasError)
                        return Column(
                          children: [
                            const Text(
                              'Earlier records could not be checked. Existing evidence is kept.',
                            ),
                            TextButton(
                              onPressed: () => setState(() {
                                _history[key] = _startHistory(key);
                              }),
                              child: const Text('Try history again'),
                            ),
                          ],
                        );
                      if (!snapshot.hasData)
                        return const Text('Checking earlier records…');
                      if (snapshot.data!.isEmpty)
                        return const Text(
                          'No earlier entries returned for this record.',
                        );
                      return Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          const Text(
                            'Earlier entries — original evidence kept',
                          ),
                          for (final event in snapshot.data!)
                            Padding(
                              padding: const EdgeInsets.symmetric(vertical: 8),
                              child: Text(
                                '${_when(event['at'])} — ${labels[event['outcome']] ?? 'Needs owner review'}\n${_text(event, 'evidence')}',
                              ),
                            ),
                        ],
                      );
                    },
                  ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}
