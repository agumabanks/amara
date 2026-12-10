import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

/// Plain-language activity results. Original ledger evidence stays in details.
class ReceiptsScreen extends StatefulWidget {
  const ReceiptsScreen({super.key});
  @override
  State<ReceiptsScreen> createState() => _ReceiptsScreenState();
}

class _ReceiptsScreenState extends State<ReceiptsScreen> {
  static const channel = MethodChannel('com.sanaa.agent/core');
  static const modules = [
    'All apps',
    'TikTok',
    'YouTube',
    'WhatsApp',
    'Soko',
    'Market',
    'Doctor',
    'Memory',
    'General',
  ];
  static const outcomeLabels = {
    '': 'All results',
    'verified': 'Confirmed',
    'dispatched_unverified': 'Waiting for confirmation',
    'uncertain': 'Please check',
    'failed_before_dispatch': 'Not sent',
    'held': 'Paused',
    'prepared': 'Ready, not sent',
    'completed': 'Task finished',
    'cancelled': 'Cancelled',
    'expired': 'Time passed',
    'BLOCKED_POLICY': 'Owner review needed',
  };
  static final _cache = <String, List<Map<dynamic, dynamic>>>{};
  final _history = <String, Future<List<Map<dynamic, dynamic>>>>{};
  final _expanded = <String>{};
  final _search = TextEditingController();
  Timer? _debounce;
  int _request = 0;
  List<Map<dynamic, dynamic>> receipts = [];
  String module = 'All apps', outcome = '', query = '';
  bool busy = true;
  String? error;
  String get _filterKey => '$module|$outcome|$query';

  @override
  void initState() {
    super.initState();
    receipts = _cache[_filterKey] ?? [];
    load();
  }

  @override
  void dispose() {
    _request++;
    _debounce?.cancel();
    _search.dispose();
    super.dispose();
  }

  Future<void> load() async {
    final request = ++_request;
    final filter = _filterKey;
    setState(() {
      busy = true;
      error = null;
      receipts = _cache[filter] ?? [];
    });
    try {
      final value = await channel
          .invokeListMethod<dynamic>('actionReceipts', {
            if (module != 'All apps') 'module': module,
            if (outcome.isNotEmpty) 'outcome': outcome,
            if (query.isNotEmpty) 'query': query,
            'limit': 100,
          })
          .timeout(const Duration(seconds: 10));
      final rows = (value ?? const []).whereType<Map>().toList();
      if (_cache.length >= 12 && !_cache.containsKey(filter)) {
        _cache.remove(_cache.keys.first);
      }
      _cache[filter] = rows;
      if (mounted && request == _request) setState(() => receipts = rows);
    } catch (_) {
      if (mounted && request == _request) {
        setState(() => error = 'Activity could not refresh. Tap Try again.');
      }
    } finally {
      if (mounted && request == _request) setState(() => busy = false);
    }
  }

  Future<List<Map<dynamic, dynamic>>> history(String key) async {
    final value = await channel
        .invokeListMethod<dynamic>('receiptHistory', {'key': key})
        .timeout(const Duration(seconds: 10));
    return (value ?? const []).whereType<Map>().toList();
  }

  String when(dynamic value) {
    if (value is! num || value == 0) return 'Time not recorded';
    final at = DateTime.fromMillisecondsSinceEpoch(value.toInt()).toLocal();
    final now = DateTime.now();
    final day = DateTime(at.year, at.month, at.day);
    final today = DateTime(now.year, now.month, now.day);
    final label = day == today
        ? 'Today'
        : day == today.subtract(const Duration(days: 1))
        ? 'Yesterday'
        : '${at.day}/${at.month}/${at.year}';
    return '$label, ${at.hour.toString().padLeft(2, '0')}:${at.minute.toString().padLeft(2, '0')}';
  }

  String explanation(String status) => switch (status) {
    'verified' => 'Amara checked that this was sent or posted.',
    'dispatched_unverified' =>
      'Amara tried to send or post this. The result has not been confirmed yet.',
    'uncertain' =>
      'This may have been sent or posted. Check the app before trying again so it is not sent twice.',
    'failed_before_dispatch' =>
      'Nothing was sent or posted. Open More details to see what stopped it.',
    'held' =>
      'Nothing was sent or posted. Something needs attention before Amara can continue.',
    'BLOCKED_POLICY' =>
      'YouTube needs the owner to review a policy notice. Amara has stopped YouTube work.',
    'prepared' => 'This is ready, but it has not been sent or posted.',
    'completed' =>
      'Amara finished this task. This result does not mean a message or post was sent.',
    'cancelled' => 'This was cancelled before anything was sent.',
    'expired' => 'The planned time passed before this was sent.',
    _ => 'The result is not confirmed. Open More details to check the record.',
  };

  String actionName(Map<dynamic, dynamic> row) {
    final capability = '${row['capability'] ?? ''}'.toLowerCase();
    if (capability.contains('youtube') && capability.contains('post')) {
      return 'YouTube video';
    }
    if (capability.contains('tiktok') && capability.contains('post')) {
      return 'TikTok post';
    }
    if (capability.contains('whatsapp')) {
      return capability.contains('status')
          ? 'WhatsApp status'
          : 'WhatsApp message';
    }
    if (capability.contains('comment')) return 'Comment';
    if (capability.contains('research') || capability.contains('market')) {
      return 'Market check';
    }
    final platform = '${row['platform'] ?? row['module'] ?? ''}';
    return platform.isEmpty ? 'Amara task' : '$platform activity';
  }

  Color colorFor(String status) => switch (status) {
    'verified' || 'completed' => const Color(0xFF65E6C4),
    'failed_before_dispatch' => const Color(0xFFF58D8D),
    'uncertain' ||
    'dispatched_unverified' ||
    'BLOCKED_POLICY' => const Color(0xFFFFCB75),
    _ => const Color(0xFFB5C4BF),
  };

  IconData iconFor(String status) => switch (status) {
    'verified' || 'completed' => Icons.check_circle_outline,
    'failed_before_dispatch' => Icons.cancel_outlined,
    'uncertain' || 'dispatched_unverified' => Icons.help_outline,
    _ => Icons.pause_circle_outline,
  };

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(
      title: const Text('Activity receipts'),
      actions: [
        IconButton(
          tooltip: 'Refresh activity',
          onPressed: busy ? null : load,
          icon: const Icon(Icons.refresh),
        ),
      ],
    ),
    body: RefreshIndicator(
      onRefresh: load,
      child: ListView.builder(
        keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
        physics: const AlwaysScrollableScrollPhysics(),
        padding: const EdgeInsets.only(bottom: 24),
        itemCount: receipts.isEmpty ? 2 : receipts.length + 1,
        itemBuilder: (context, index) {
          if (index == 0) {
            return Column(
              children: [
                _filters(),
                if (busy) const LinearProgressIndicator(minHeight: 2),
                if (error != null)
                  Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 16),
                    child: Row(
                      children: [
                        Expanded(child: Text(error!)),
                        TextButton(
                          onPressed: load,
                          child: const Text('Try again'),
                        ),
                      ],
                    ),
                  ),
              ],
            );
          }
          if (receipts.isEmpty) {
            return Padding(
              padding: const EdgeInsets.all(32),
              child: Column(
                children: [
                  Icon(
                    busy ? Icons.history : Icons.receipt_long_outlined,
                    size: 40,
                  ),
                  const SizedBox(height: 12),
                  Text(
                    busy
                        ? 'Getting your activity…'
                        : error != null
                        ? 'Your activity is unavailable right now'
                        : 'No activity found',
                    style: const TextStyle(fontSize: 18),
                  ),
                  if (!busy && error == null)
                    const Padding(
                      padding: EdgeInsets.only(top: 8),
                      child: Text('Try another app or result filter.'),
                    ),
                ],
              ),
            );
          }
          return Padding(
            padding: const EdgeInsets.symmetric(horizontal: 16),
            child: _receiptTile(receipts[index - 1]),
          );
        },
      ),
    ),
  );

  Widget _filters() => Padding(
    padding: const EdgeInsets.fromLTRB(16, 4, 16, 12),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Text(
          'See what Amara has done',
          style: TextStyle(fontSize: 22, fontWeight: FontWeight.w700),
        ),
        const SizedBox(height: 6),
        const Text(
          'Check what was sent, what is waiting, and what needs your help.',
        ),
        const SizedBox(height: 16),
        LayoutBuilder(
          builder: (context, box) {
            final app = _appFilter();
            final result = _resultFilter();
            return box.maxWidth < 420 ||
                    MediaQuery.textScalerOf(context).scale(1) > 1.3
                ? Column(children: [app, const SizedBox(height: 10), result])
                : Row(
                    children: [
                      Expanded(child: app),
                      const SizedBox(width: 10),
                      Expanded(child: result),
                    ],
                  );
          },
        ),
        const SizedBox(height: 10),
        TextField(
          controller: _search,
          decoration: const InputDecoration(
            hintText: 'Search a name or activity',
            prefixIcon: Icon(Icons.search),
            border: OutlineInputBorder(),
          ),
          onChanged: (value) {
            _debounce?.cancel();
            _debounce = Timer(const Duration(milliseconds: 300), () {
              query = value.trim();
              load();
            });
          },
          onSubmitted: (value) {
            _debounce?.cancel();
            query = value.trim();
            load();
          },
        ),
      ],
    ),
  );

  Widget _appFilter() => DropdownButtonFormField<String>(
    initialValue: module,
    isExpanded: true,
    decoration: const InputDecoration(
      labelText: 'App',
      border: OutlineInputBorder(),
    ),
    items: modules
        .map((m) => DropdownMenuItem(value: m, child: Text(m)))
        .toList(),
    onChanged: (value) {
      if (value != null) {
        module = value;
        load();
      }
    },
  );

  Widget _resultFilter() => DropdownButtonFormField<String>(
    initialValue: outcome,
    isExpanded: true,
    decoration: const InputDecoration(
      labelText: 'Result',
      border: OutlineInputBorder(),
    ),
    items: outcomeLabels.entries
        .where((entry) => entry.key != 'BLOCKED_POLICY')
        .map(
          (entry) => DropdownMenuItem(
            value: entry.key,
            child: Text(
              entry.value,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
            ),
          ),
        )
        .toList(),
    onChanged: (value) {
      if (value != null) {
        outcome = value;
        load();
      }
    },
  );

  Widget _receiptTile(Map<dynamic, dynamic> row) {
    final status = '${row['outcome'] ?? ''}';
    final key = '${row['idempotency_key'] ?? ''}';
    final target = '${row['target'] ?? ''}';
    final color = colorFor(status);
    return Card(
      margin: const EdgeInsets.only(bottom: 12),
      child: Padding(
        padding: const EdgeInsets.fromLTRB(16, 16, 16, 4),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Icon(iconFor(status), color: color),
                const SizedBox(width: 10),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        outcomeLabels[status] ?? 'Result not confirmed',
                        style: TextStyle(
                          color: color,
                          fontSize: 17,
                          fontWeight: FontWeight.w700,
                        ),
                      ),
                      const SizedBox(height: 4),
                      Text(
                        actionName(row),
                        style: const TextStyle(fontSize: 16),
                      ),
                    ],
                  ),
                ),
              ],
            ),
            if (target.isNotEmpty)
              Padding(
                padding: const EdgeInsets.only(top: 10),
                child: Text('To: $target'),
              ),
            Padding(
              padding: const EdgeInsets.symmetric(vertical: 8),
              child: Text(
                explanation(status),
                style: const TextStyle(height: 1.4),
              ),
            ),
            Text(
              when(row['updated_at']),
              style: Theme.of(context).textTheme.bodySmall,
            ),
            ExpansionTile(
              tilePadding: EdgeInsets.zero,
              title: const Text('More details'),
              onExpansionChanged: (open) {
                setState(() {
                  if (open) {
                    _expanded.add(key);
                    if (key.isNotEmpty) {
                      _history.putIfAbsent(key, () => history(key));
                    }
                  } else {
                    _expanded.remove(key);
                  }
                });
              },
              children: [
                for (final entry in {
                  'What happened': row['evidence'],
                  'App': row['platform'],
                  'Recorded action': row['capability'],
                  'Last step': row['stage'],
                  'Send confirmation': row['dispatch_certainty'],
                  'Attempt': row['attempt'] is num
                      ? (row['attempt'] as num).toInt() + 1
                      : null,
                  'Planned time': when(row['intended_at']),
                  'Prepared': when(row['prepared_at']),
                  'Sent': when(row['dispatched_at']),
                  'Finished': when(row['settled_at']),
                  'App reference': row['platform_ref'],
                  'Shop/account': row['shop_scope'],
                  'Content reference': row['content_hash'],
                  'Media reference': row['media_digest'],
                  'App version': row['app_version'],
                }.entries)
                  if (entry.value != null && '${entry.value}'.isNotEmpty)
                    Padding(
                      padding: const EdgeInsets.only(bottom: 10),
                      child: Align(
                        alignment: Alignment.centerLeft,
                        child: SelectableText(
                          '${entry.key}: ${entry.value}',
                          style: const TextStyle(fontSize: 14),
                        ),
                      ),
                    ),
                if (_expanded.contains(key) && _history.containsKey(key))
                  FutureBuilder<List<Map<dynamic, dynamic>>>(
                    future: _history[key],
                    builder: (context, snapshot) {
                      if (snapshot.hasError) {
                        return TextButton(
                          onPressed: () =>
                              setState(() => _history[key] = history(key)),
                          child: const Text('Try loading history again'),
                        );
                      }
                      if (!snapshot.hasData) {
                        return const Padding(
                          padding: EdgeInsets.all(12),
                          child: Text('Loading earlier updates…'),
                        );
                      }
                      return Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          for (final event in snapshot.data!)
                            Padding(
                              padding: const EdgeInsets.only(bottom: 10),
                              child: Text(
                                '${when(event['at'])} · ${outcomeLabels[event['outcome']] ?? 'Result not confirmed'}\n${event['evidence'] ?? ''}',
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
