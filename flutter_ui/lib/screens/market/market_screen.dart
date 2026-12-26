import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../../bridge/agent_channel.dart';
import '../doctor/doctor_screen.dart';
import '../settings/settings_screen.dart';
import 'insight_sheet.dart';

class MarketScreen extends StatefulWidget {
  const MarketScreen({super.key, this.active = true});
  final bool active;
  @override
  State<MarketScreen> createState() => _MarketScreenState();
}

class _MarketScreenState extends State<MarketScreen>
    with WidgetsBindingObserver {
  Map<String, dynamic> _data = {};
  bool _loading = true, _refreshing = false, _requesting = false;
  String? _error, _receipt;
  final _query = TextEditingController();
  Timer? _timer;
  static const _mint = Color(0xFF50E3C2);
  List<Map<String, dynamic>> _rows(dynamic value) => (value as List? ?? [])
      .whereType<Map>()
      .map((row) => row.cast<String, dynamic>())
      .toList();
  Map<String, dynamic> _map(dynamic value) =>
      (value as Map? ?? {}).cast<String, dynamic>();
  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _refresh();
    _timer = Timer.periodic(const Duration(seconds: 30), (_) => _refresh());
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) _refresh();
  }

  @override
  void didUpdateWidget(covariant MarketScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.active && !oldWidget.active) _refresh();
  }

  @override
  void dispose() {
    _timer?.cancel();
    _query.dispose();
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  Future<void> _refresh() async {
    if (!mounted ||
        !widget.active ||
        _refreshing ||
        (WidgetsBinding.instance.lifecycleState != null &&
            WidgetsBinding.instance.lifecycleState !=
                AppLifecycleState.resumed))
      return;
    _refreshing = true;
    try {
      final value = await AgentChannel.marketDashboard();
      if (mounted)
        setState(() {
          _data = value;
          _error = null;
          _loading = false;
        });
    } catch (_) {
      if (mounted)
        setState(() {
          _loading = false;
          _error =
              'I couldn’t refresh the market check. Pull down to try again.';
        });
    } finally {
      _refreshing = false;
    }
  }

  Future<void> _research([String? query]) async {
    if (_requesting) return;
    if (query != null) _query.text = query;
    setState(() {
      _requesting = true;
      _receipt = null;
    });
    try {
      final result =
          await const MethodChannel(
            'com.sanaa.agent/core',
          ).invokeMapMethod<String, dynamic>('requestMarketResearch', {
            'query': _query.text.trim(),
          }) ??
          {};
      if (!mounted) return;
      final queued = result['queued'] as List? ?? [];
      final blockers = result['blockers'] as List? ?? [];
      setState(
        () => _receipt = [
          if (queued.isNotEmpty)
            'Research queued. I’ll collect offers when phone time is available; results are not ready yet.',
          ...blockers.map((e) => e.toString()),
          if (queued.isEmpty && blockers.isEmpty)
            'No research was queued. Check the source settings.',
        ].join('\n'),
      );
      await _refresh();
    } catch (_) {
      if (mounted)
        setState(
          () => _receipt =
              'I couldn’t confirm this request. Check Work before trying again.',
        );
    } finally {
      if (mounted) setState(() => _requesting = false);
    }
  }

  String _money(dynamic value) {
    if (value is! num || value <= 0) return 'Not enough evidence';
    final digits = value.round().toString().replaceAllMapped(
      RegExp(r'(\d)(?=(\d{3})+(?!\d))'),
      (m) => '${m[1]},',
    );
    return 'UGX $digits';
  }

  String _date(dynamic value) => value is num && value > 0
      ? DateTime.fromMillisecondsSinceEpoch(
          value.toInt(),
        ).toLocal().toString().substring(0, 16)
      : 'Not recorded';
  Widget _panel(Widget child, {bool accent = false}) => Container(
    margin: const EdgeInsets.only(bottom: 12),
    padding: const EdgeInsets.all(18),
    decoration: BoxDecoration(
      color: accent ? const Color(0xFF112824) : const Color(0xFF121A18),
      borderRadius: BorderRadius.circular(22),
      border: Border.all(
        color: accent ? _mint.withValues(alpha: .35) : Colors.white10,
      ),
    ),
    child: child,
  );
  Widget _heading(String text) => Padding(
    padding: const EdgeInsets.only(top: 14, bottom: 10),
    child: Text(
      text,
      style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w700),
    ),
  );
  void _details(Map<String, dynamic> row, String kind) =>
      showModalBottomSheet<void>(
        context: context,
        showDragHandle: true,
        isScrollControlled: true,
        useSafeArea: true,
        builder: (_) => InsightSheet(item: row, kind: kind),
      );

  @override
  Widget build(BuildContext context) {
    final summary = _map(_data['ownerSummary']);
    final coverage = _map(_data['coverage']);
    final comparisons = _rows(_data['sokoComparisons']);
    final gaps = _rows(_data['researchNextSteps']);
    final sources = _rows(_data['sources']);
    final availability = _rows(_data['researchAvailability']);
    final history = _rows(_data['researchHistory']);
    final growth = _map(_data['growth']);
    final catalogueUnavailable =
        (_data['catalogueBlocker']?.toString() ?? '').isNotEmpty;
    final useful =
        summary['usefulComparisons'] ?? coverage['sufficientComparisons'] ?? 0;
    final fresh =
        summary['freshOffers'] ??
        sources.fold<int>(
          0,
          (sum, row) => sum + ((row['recentListings'] as num?)?.toInt() ?? 0),
        );
    final paused = availability
        .where((s) => s['enabled'] != true)
        .map((s) => s['source'])
        .join(' and ');
    return Scaffold(
      appBar: AppBar(
        title: const Text('Market Intel'),
        actions: [
          IconButton(
            tooltip: 'Refresh market check',
            onPressed: _refresh,
            icon: const Icon(Icons.refresh),
          ),
        ],
      ),
      body: _loading
          ? const Center(child: CircularProgressIndicator())
          : RefreshIndicator(
              onRefresh: _refresh,
              child: ListView(
                padding: const EdgeInsets.fromLTRB(18, 4, 18, 32),
                physics: const AlwaysScrollableScrollPhysics(),
                children: [
                  if (_error != null) _panel(Text(_error!)),
                  if (_data['evidenceStatus'] == 'NO_RECENT_EVIDENCE')
                    _panel(
                      const Text(
                        'No competitor offers observed in the last seven days. Saved observations are historical; current comparisons need fresh research.',
                      ),
                    ),
                  _panel(
                    Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        const Text(
                          'A clearer view of your market',
                          style: TextStyle(
                            color: _mint,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                        const SizedBox(height: 10),
                        Text(
                          catalogueUnavailable
                              ? 'Reconnect your shop for comparisons'
                              : summary['headline']?.toString() ??
                                    (fresh == 0
                                        ? 'Let’s refresh your market picture'
                                        : 'Your latest market check'),
                          style: const TextStyle(
                            fontSize: 25,
                            fontWeight: FontWeight.w800,
                            height: 1.2,
                          ),
                        ),
                        const SizedBox(height: 10),
                        Text(
                          catalogueUnavailable
                              ? 'Catalogue unavailable · $fresh recent market offers'
                              : '$useful of ${coverage['comparedOfferings'] ?? comparisons.length} offerings have usable price comparisons · $fresh recent offers',
                          style: const TextStyle(color: Colors.white70),
                        ),
                        const SizedBox(height: 10),
                        Text(
                          catalogueUnavailable
                              ? 'You can still research a product by name below. Restore shop access before comparing it with your own prices.'
                              : summary['nextAction']?.toString() ??
                                    'Choose a product and collect current matching offers. Your prices stay unchanged.',
                          style: const TextStyle(height: 1.4),
                        ),
                      ],
                    ),
                    accent: true,
                  ),
                  _panel(
                    Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        const Text(
                          'What should I research?',
                          style: TextStyle(
                            fontSize: 19,
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                        const SizedBox(height: 8),
                        TextField(
                          controller: _query,
                          maxLength: 120,
                          decoration: const InputDecoration(
                            hintText: 'Product name, model or service',
                            helperMaxLines: 3,
                            helperText:
                                'Blank: use your catalogue. Jumia currently reads featured offers.',
                          ),
                          onSubmitted: (_) {
                            _research();
                          },
                        ),
                        FilledButton.icon(
                          onPressed: _requesting ? null : () => _research(),
                          icon: const Icon(Icons.search),
                          label: Text(
                            _requesting ? 'Requesting…' : 'Research now',
                          ),
                        ),
                        if (_receipt != null)
                          Padding(
                            padding: const EdgeInsets.only(top: 10),
                            child: Text(
                              _receipt!,
                              style: const TextStyle(color: _mint),
                            ),
                          ),
                        if (paused.isNotEmpty) ...[
                          const SizedBox(height: 10),
                          Text(
                            '$paused automatic research is off. A one-off request does not change that setting.',
                            style: const TextStyle(
                              color: Colors.white60,
                              fontSize: 12,
                            ),
                          ),
                          TextButton(
                            onPressed: () => Navigator.push(
                              context,
                              MaterialPageRoute<void>(
                                builder: (_) => const SettingsScreen(),
                              ),
                            ),
                            child: const Text('Manage automatic research'),
                          ),
                        ],
                      ],
                    ),
                  ),
                  if ((_data['catalogueBlocker']?.toString() ?? '').isNotEmpty)
                    _panel(
                      const Text(
                        'Your shop catalogue could not be refreshed. Restore shop access to compare your actual products.',
                      ),
                    ),
                  if (gaps.isNotEmpty) ...[
                    _heading('Start with a product we know less about'),
                    ...gaps
                        .take(3)
                        .map(
                          (row) => _panel(
                            Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text(
                                  '${row['offering'] ?? ''}',
                                  style: const TextStyle(
                                    fontWeight: FontWeight.w700,
                                  ),
                                ),
                                Text(
                                  '${row['recentComparableOffers'] ?? 0} recent matching offers · more evidence needed',
                                  style: const TextStyle(color: Colors.white60),
                                ),
                                TextButton(
                                  onPressed: () => setState(
                                    () => _query.text =
                                        row['query']?.toString() ?? '',
                                  ),
                                  child: const Text('Use query'),
                                ),
                                TextButton.icon(
                                  onPressed: _requesting
                                      ? null
                                      : () =>
                                            _research(row['query']?.toString()),
                                  icon: const Icon(Icons.travel_explore),
                                  label: const Text('Research this offering'),
                                ),
                              ],
                            ),
                          ),
                        ),
                  ],
                  if (history.isNotEmpty) ...[
                    _heading('Recent research'),
                    ...history.take(4).map((row) {
                      final status = row['status'];
                      final label = switch (status) {
                        'OBSERVED' => '${row['offers']} offers collected',
                        'RUNNING' => 'Research in progress',
                        'INTERRUPTED' => 'Did not finish; needs another check',
                        _ => 'No verified offers collected',
                      };
                      return _panel(
                        Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              '${row['source']} · ${row['query']}',
                              style: const TextStyle(
                                fontWeight: FontWeight.w600,
                              ),
                            ),
                            Text(
                              '$label · ${_date(row['completedAt'] is num && (row['completedAt'] as num) > 0 ? row['completedAt'] : row['startedAt'])}',
                              style: TextStyle(
                                color: status == 'OBSERVED'
                                    ? _mint
                                    : Colors.white60,
                              ),
                            ),
                            if (status != 'OBSERVED' && status != 'RUNNING')
                              const Text(
                                'Open Doctor if the source app or phone access needs attention.',
                                style: TextStyle(
                                  fontSize: 12,
                                  color: Colors.white54,
                                ),
                              ),
                          ],
                        ),
                      );
                    }),
                  ],
                  _heading('Your prices, with evidence'),
                  const Text(
                    'Recent asking prices help you compare offers. They do not prove demand, sales or your profit.',
                    style: TextStyle(color: Colors.white60, height: 1.4),
                  ),
                  const SizedBox(height: 10),
                  if (comparisons.isEmpty)
                    _panel(
                      const Text(
                        'Connect your shop catalogue to compare your own prices.',
                      ),
                    ),
                  ...comparisons.take(12).map((row) {
                    final known = row['position'] != 'UNKNOWN';
                    return InkWell(
                      onTap: () => _details(row, 'comparison'),
                      child: _panel(
                        Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              '${row['product'] ?? ''}',
                              style: const TextStyle(
                                fontSize: 16,
                                fontWeight: FontWeight.w700,
                              ),
                            ),
                            const SizedBox(height: 8),
                            Text('Your price: ${_money(row['ourPriceUgx'])}'),
                            Text(
                              known
                                  ? 'Middle asking price: ${_money(row['marketMedianUgx'] ?? row['marketAverageUgx'])}'
                                  : 'Price comparison needs more evidence',
                              style: TextStyle(
                                color: known ? _mint : Colors.amber,
                              ),
                            ),
                            Text(
                              '${row['competitors'] ?? 0} matching offers · ${row['independentSellers'] ?? 'unverified'} identified sellers',
                              style: const TextStyle(
                                color: Colors.white54,
                                fontSize: 12,
                              ),
                            ),
                            const SizedBox(height: 8),
                            Text(
                              '${row['recommendation'] ?? ''}',
                              style: const TextStyle(height: 1.4),
                            ),
                            const Padding(
                              padding: EdgeInsets.only(top: 8),
                              child: Text(
                                'Review offers & next steps →',
                                style: TextStyle(color: _mint),
                              ),
                            ),
                          ],
                        ),
                      ),
                    );
                  }),
                  if (comparisons.length > 12)
                    _panel(
                      Text(
                        '${comparisons.length - 12} more offerings can be researched by name above.',
                      ),
                    ),
                  if (growth.isNotEmpty)
                    ExpansionTile(
                      title: const Text('Growth & campaign results'),
                      children: [
                        ListTile(
                          title: Text(
                            growth['review']?.toString() ??
                                'Catalogue review not recorded',
                          ),
                          subtitle: Text(
                            '${growth['revenueStatus'] ?? 'Revenue needs confirmed orders and payments.'}',
                          ),
                        ),
                        if (_map(growth['promotionOutcomes']).isNotEmpty)
                          ListTile(
                            title: const Text('Recorded promotion outcomes'),
                            subtitle: Text(
                              _map(growth['promotionOutcomes']).entries
                                  .map((e) => '${e.key}: ${e.value}')
                                  .join(' · '),
                            ),
                          ),
                        ..._rows(growth['replyOutcomes']).map(
                          (row) => ListTile(
                            title: Text(
                              'Replies: ${row['count']} ${row['outcome']}',
                            ),
                            subtitle: Text(
                              row['averageLatencySeconds'] is num
                                  ? 'Average ${((row['averageLatencySeconds'] as num).toDouble()).round()} seconds from notification'
                                  : 'Reply latency not recorded',
                            ),
                          ),
                        ),
                        ..._rows(growth['sourcingBriefs']).map(
                          (row) => ListTile(
                            title: Text(
                              '${row['category'] ?? 'Sourcing brief'}',
                            ),
                            subtitle: Text(
                              '${row['evidence'] ?? ''}\n${row['action'] ?? ''}',
                            ),
                          ),
                        ),
                      ],
                    ),
                  if (_rows(_data['opportunities']).isNotEmpty)
                    ExpansionTile(
                      title: const Text('Market opportunities'),
                      subtitle: const Text(
                        'Research suggestions; not proof of demand or sales',
                      ),
                      children: _rows(_data['opportunities'])
                          .map(
                            (row) => ListTile(
                              title: Text(
                                '${row['type'] ?? 'Opportunity'}'.replaceAll(
                                  '_',
                                  ' ',
                                ),
                              ),
                              subtitle: Text('${row['description'] ?? ''}'),
                              onTap: () => _details(row, 'opportunity'),
                            ),
                          )
                          .toList(),
                    ),
                  if (_rows(growth['listingPlans']).isNotEmpty)
                    ExpansionTile(
                      title: const Text('Improve your listings'),
                      children: _rows(growth['listingPlans'])
                          .take(5)
                          .map(
                            (row) => ListTile(
                              title: Text('${row['title']}'),
                              subtitle: Text('${row['action']}'),
                            ),
                          )
                          .toList(),
                    ),
                  ExpansionTile(
                    title: const Text('Sources & saved observations'),
                    subtitle: Text(
                      '${_data['totalListings'] ?? 0} saved observations; freshness matters',
                    ),
                    children: [
                      ...sources.map(
                        (row) => ListTile(
                          title: Text(
                            '${row['source']} · ${row['recentListings'] ?? 0} recent / ${row['listings'] ?? 0} saved',
                          ),
                          subtitle: Text(
                            'Last observed: ${_date(row['lastObservedAt'])}',
                          ),
                        ),
                      ),
                      ..._rows(_data['recentListings'])
                          .take(8)
                          .map(
                            (row) => ListTile(
                              title: Text('${row['title']}'),
                              subtitle: Text(
                                '${row['source']} · ${_date(row['observedAt'])}',
                              ),
                              trailing: Text(_money(row['priceUgx'])),
                              onTap: () => _details(row, 'listing'),
                            ),
                          ),
                    ],
                  ),
                  TextButton.icon(
                    onPressed: () => Navigator.push(
                      context,
                      MaterialPageRoute<void>(
                        builder: (_) => const DoctorScreen(),
                      ),
                    ),
                    icon: const Icon(Icons.health_and_safety_outlined),
                    label: const Text('Research blocked? Check Doctor'),
                  ),
                ],
              ),
            ),
    );
  }
}
