import '../../widgets/device_blocker_cards.dart';
import '../../widgets/attention_card.dart';
import '../doctor/doctor_screen.dart';
import '../commercial/commercial_screen.dart';
import 'dart:async';

import 'package:flutter/material.dart';
import '../../main.dart';
import '../../bridge/agent_channel.dart';

class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key, this.active = true});
  final bool active;
  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen>
    with SingleTickerProviderStateMixin, WidgetsBindingObserver {
  late final AnimationController _pulse;
  Timer? _refreshTimer;
  bool _refreshing = false;
  Map<String, dynamic> _autonomy = const {},
      _market = const {},
      _revenue = const {};
  Map<String, dynamic> _operational = const {};
  Map<String, bool> _health = const {};
  bool _loading = true;
  bool _dataUnavailable = false;
  bool _revenueUnavailable = true;
  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _pulse = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 2600),
    );
    if (widget.active) _pulse.repeat(reverse: true);
    _refresh();
    _refreshTimer = Timer.periodic(
      const Duration(seconds: 15),
      (_) => _refresh(),
    );
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (!widget.active ||
        (WidgetsBinding.instance.lifecycleState != null &&
            WidgetsBinding.instance.lifecycleState !=
                AppLifecycleState.resumed) ||
        MediaQuery.disableAnimationsOf(context)) {
      _pulse.stop();
      _pulse.value = .5;
    } else if (!_pulse.isAnimating) {
      _pulse.repeat(reverse: true);
    }
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      if (widget.active && !MediaQuery.disableAnimationsOf(context))
        _pulse.repeat(reverse: true);
      _refresh();
    } else {
      _pulse.stop();
    }
  }

  @override
  void didUpdateWidget(covariant HomeScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (!widget.active) _pulse.stop();
    if (widget.active && !oldWidget.active) {
      if (!MediaQuery.disableAnimationsOf(context) &&
          (WidgetsBinding.instance.lifecycleState == null ||
              WidgetsBinding.instance.lifecycleState ==
                  AppLifecycleState.resumed))
        _pulse.repeat(reverse: true);
      _refresh();
    }
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _refreshTimer?.cancel();
    _pulse.dispose();
    super.dispose();
  }

  List<Map<String, dynamic>> _maps(dynamic v) => (v as List? ?? const [])
      .whereType<Map>()
      .map((e) => e.cast<String, dynamic>())
      .toList();
  bool _healthUnavailable = true;
  bool _operationalUnavailable = true;

  Future<void> _refresh() async {
    if (!widget.active ||
        !mounted ||
        _refreshing ||
        (WidgetsBinding.instance.lifecycleState != null &&
            WidgetsBinding.instance.lifecycleState !=
                AppLifecycleState.resumed))
      return;
    _refreshing = true;
    try {
      await Future.wait([
        AgentChannel.autonomousDashboard(overviewOnly: true)
            .timeout(const Duration(seconds: 10))
            .then((value) {
              if (value.isEmpty) throw StateError('Overview unavailable');
              if (mounted)
                setState(() {
                  _autonomy = value;
                  _dataUnavailable = false;
                  _loading = false;
                });
            })
            .catchError((_) {
              if (mounted)
                setState(() {
                  _dataUnavailable = true;
                  _loading = false;
                });
            }),
        AgentChannel.marketDashboard(summaryOnly: true)
            .timeout(const Duration(seconds: 10))
            .then((value) {
              if (mounted) setState(() => _market = value);
            })
            .catchError((_) {}),
        AgentChannel.capabilityHealth()
            .timeout(const Duration(seconds: 10))
            .then((value) {
              if (mounted)
                setState(() {
                  _health = value;
                  _healthUnavailable = value.isEmpty;
                });
            })
            .catchError((_) {
              if (mounted) setState(() => _healthUnavailable = true);
            }),
        AgentChannel.revenueDashboard()
            .timeout(const Duration(seconds: 10))
            .then((value) {
              if (mounted)
                setState(() {
                  _revenue = value ?? {};
                  _revenueUnavailable = value == null || value.isEmpty;
                });
            })
            .catchError((_) {
              if (mounted) setState(() => _revenueUnavailable = true);
            }),
        AgentChannel.operationalHealth()
            .timeout(const Duration(seconds: 10))
            .then((value) {
              if (mounted)
                setState(() {
                  _operational = value;
                  _operationalUnavailable = value.isEmpty;
                });
            })
            .catchError((_) {
              if (mounted) setState(() => _operationalUnavailable = true);
            }),
      ]);
    } finally {
      _refreshing = false;
    }
  }

  @override
  Widget build(BuildContext context) {
    final loop =
        (_autonomy['loop'] as Map?)?.cast<String, dynamic>() ?? const {};
    final governor =
        (_autonomy['governor'] as Map?)?.cast<String, dynamic>() ?? const {};
    final learning =
        (_autonomy['learning'] as Map?)?.cast<String, dynamic>() ?? const {};
    final queue =
        (_autonomy['queue'] as Map?)?.cast<String, dynamic>() ?? const {};
    final running = loop['running'] == true;
    final phoneReady = _health['accessibilityBound'] == true;
    final workUnknown = _loading || _dataUnavailable;
    final statusUnknown =
        _loading ||
        _dataUnavailable ||
        _healthUnavailable ||
        _operationalUnavailable;
    final blockers = _maps(loop['blockers']);
    if (_dataUnavailable) {
      blockers.insert(0, {
        'task': 'Live status',
        'reason':
            'Status could not refresh. The last known state may be out of date.',
        'ownerAction': true,
        'action': 'Pull down to retry or open Doctor.',
      });
    }
    for (final reason in (_operational['blockers'] as List? ?? [])) {
      if (!blockers.any(
        (b) =>
            '$reason' == '${b['reason']}' ||
            '$reason' == '${b['task']}: ${b['reason']}',
      )) {
        blockers.add({
          'task': 'Device health',
          'reason': '$reason',
          'ownerAction': true,
          'action': 'Open Doctor for the next step.',
        });
      }
    }
    final queueCount = queue['dueCount'] ?? _maps(queue['items']).length;
    final scheduledCount = queue['scheduledCount'] ?? 0;
    final reviewCount = _maps(queue['needsReview']).length;
    final recent = _maps(learning['recent']);
    return Scaffold(
      body: SafeArea(
        child: RefreshIndicator(
          onRefresh: _refresh,
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.fromLTRB(18, 14, 18, 40),
            children: [
              Row(
                children: [
                  const Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          'Home',
                          style: TextStyle(
                            fontSize: 32,
                            fontWeight: FontWeight.w700,
                            letterSpacing: -.8,
                          ),
                        ),
                        SizedBox(height: 2),
                        Text(
                          'Your business, with Amara.',
                          style: TextStyle(color: Colors.white54, fontSize: 14),
                        ),
                      ],
                    ),
                  ),
                  IconButton(
                    onPressed: _refresh,
                    tooltip: 'Refresh your overview',
                    icon: const Icon(Icons.refresh_rounded),
                  ),
                ],
              ),
              const SizedBox(height: 18),
              DeviceBlockerCards(
                health: _operational,
                statusStale: _dataUnavailable || _operationalUnavailable,
                onRetry: _refresh,
              ),
              Container(
                padding: const EdgeInsets.all(20),
                decoration: _box(accent: running),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        _AmaraPresence(
                          running:
                              running && phoneReady && loop['ownerOn'] != false,
                          needsHelp:
                              blockers.isNotEmpty ||
                              !phoneReady ||
                              _health.values.any((ready) => !ready) ||
                              governor['state'] == 'HALTED' ||
                              governor['state'] == 'DEGRADED',
                          working: loop['state'] == 'EXECUTING',
                          pulse: _pulse,
                        ),
                        const SizedBox(width: 10),
                        Expanded(
                          child: Text(
                            blockers.isNotEmpty && loop['ownerOn'] != false
                                ? 'I need a little help'
                                : statusUnknown
                                ? 'Checking in…'
                                : loop['ownerOn'] == false
                                ? 'Taking a pause'
                                : !phoneReady
                                ? 'I need a little help'
                                : running
                                ? 'Ready for your business'
                                : 'Waiting for a connection',
                            style: const TextStyle(
                              fontSize: 18,
                              fontWeight: FontWeight.w800,
                            ),
                          ),
                        ),
                        _tag(
                          blockers.isNotEmpty
                              ? 'Review'
                              : statusUnknown
                              ? 'Checking'
                              : !phoneReady
                              ? 'Action needed'
                              : loop['state'] == 'EXECUTING'
                              ? 'Working'
                              : running
                              ? 'Ready'
                              : 'Offline',
                        ),
                      ],
                    ),
                    const SizedBox(height: 8),
                    Text(
                      blockers.isNotEmpty && loop['ownerOn'] != false
                          ? 'A few things need your attention.'
                          : statusUnknown
                          ? 'Getting your latest work…'
                          : loop['ownerOn'] == false
                          ? 'Resume when you’re ready. Your work and settings are saved.'
                          : blockers.isNotEmpty
                          ? 'A few things need your attention.'
                          : running
                          ? 'Your latest work is below.'
                          : 'I’ll show current progress once the connection returns.',
                      style: const TextStyle(
                        color: Color(0xFFADB7B5),
                        fontSize: 14,
                        height: 1.35,
                      ),
                    ),
                    if (!statusUnknown && !phoneReady) ...[
                      const SizedBox(height: 10),
                      const Text(
                        'Phone control is disconnected. Publishing will wait until access is restored.',
                        style: TextStyle(
                          color: Color(0xFFFFC68A),
                          fontSize: 13,
                          height: 1.35,
                        ),
                      ),
                      const SizedBox(height: 10),
                      OutlinedButton.icon(
                        onPressed: () => Navigator.push(
                          context,
                          MaterialPageRoute(
                            builder: (_) => const DoctorScreen(),
                          ),
                        ),
                        icon: const Icon(Icons.phonelink_setup_outlined),
                        label: const Text('Restore phone access'),
                      ),
                    ],
                    const SizedBox(height: 16),
                    if ((loop['tikTokPostingLimitMinutes'] as num? ?? 0) >
                        0) ...[
                      Text(
                        'TikTok · ${((loop['tikTokPostingRemainingSeconds'] as num? ?? 0) / 60).floor()} min available today',
                        style: const TextStyle(color: Colors.white60),
                      ),
                      const SizedBox(height: 12),
                    ],
                    FilledButton.icon(
                      onPressed: () => getAppShellState(
                        context,
                      )?.switchTab(AppTab.chat.index),
                      icon: const Icon(Icons.chat_bubble_outline),
                      label: const Text('Talk to Amara'),
                    ),
                    const SizedBox(height: 12),
                    AttentionCard(issues: blockers),
                    Row(
                      children: [
                        Expanded(
                          child: _metric(
                            workUnknown ? '—' : '$queueCount',
                            'Tasks ready',
                          ),
                        ),
                        Expanded(
                          child: _metric(
                            workUnknown ? '—' : '$reviewCount',
                            'Need your review',
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 10),
                    Text(
                      workUnknown
                          ? 'Waiting for the latest work overview'
                          : '$scheduledCount tasks planned for later',
                      style: const TextStyle(color: Colors.white60),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 14),
              Row(
                children: [
                  Expanded(
                    child: _quick(
                      Icons.work_outline,
                      'Work',
                      'Plan & progress',
                      () => getAppShellState(
                        context,
                      )?.switchTab(AppTab.work.index),
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: _quick(
                      Icons.radar,
                      'Market',
                      '${_market['totalListings'] ?? '—'} signals',
                      () => getAppShellState(
                        context,
                      )?.switchTab(AppTab.market.index),
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: _quick(
                      Icons.tune,
                      'Settings',
                      'Your preferences',
                      () => getAppShellState(
                        context,
                      )?.switchTab(AppTab.settings.index),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 22),
              _heading('Your business today'),
              _today(governor),
              if (_maps(_revenue['ownerReviewCases']).isNotEmpty) ...[
                const SizedBox(height: 12),
                ExpansionTile(
                  title: Text(
                    '${_maps(_revenue['ownerReviewCases']).length} conversations need your help',
                  ),
                  subtitle: const Text(
                    'Saved questions and group buying interest',
                  ),
                  children: _maps(_revenue['ownerReviewCases'])
                      .map(
                        (review) => ListTile(
                          isThreeLine: true,
                          title: Text(
                            '${review['conversation'] ?? 'WhatsApp'} · ${review['reference'] ?? ''}',
                          ),
                          subtitle: Text(
                            '${review['question'] ?? ''}\n${review['nextStep'] ?? ''}',
                          ),
                        ),
                      )
                      .toList(),
                ),
              ],
              const SizedBox(height: 22),
              ExpansionTile(
                tilePadding: EdgeInsets.zero,
                title: const Text('Connections & setup'),
                children: [_healthCard()],
              ),
              const SizedBox(height: 22),
              _heading('Opportunities to explore'),
              _marketCard(),
              const SizedBox(height: 22),
              _heading('What I’ve been working on'),
              if (recent.isEmpty)
                _empty(
                  'No recent work to show yet. You can plan a task or ask Amara for help.',
                )
              else
                ...recent.take(6).map(_activity),
              if (_loading)
                const Padding(
                  padding: EdgeInsets.only(top: 16),
                  child: LinearProgressIndicator(),
                ),
            ],
          ),
        ),
      ),
    );
  }

  Widget _today(Map<String, dynamic> g) {
    final setupMissing =
        (_revenue['commercialSetupMissing'] as List?) ?? const [];
    const setupLabels = {
      'APPROVED_PRODUCTS': 'products Amara may sell',
      'APPROVED_CHANNELS': 'approved sales channels',
      'CUSTOMER_AUDIENCE': 'customers she may contact',
      'REPORTING_TIMEZONE': 'your reporting timezone',
    };
    String figure(String key) =>
        _revenueUnavailable || _revenue[key] is! num ? '—' : '${_revenue[key]}';
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: _box(),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: _metric(
                  figure('qualifiedInquiriesToday'),
                  'Inquiries today',
                ),
              ),
              Expanded(
                child: _metric(
                  figure('weeklyVerifiedSales'),
                  'Sales · last 7 days',
                ),
              ),
            ],
          ),
          const SizedBox(height: 12),
          Text(
            _revenueUnavailable
                ? 'Sales information is unavailable right now.'
                : setupMissing.isNotEmpty
                ? 'Sales setup needs attention: ${setupMissing.map((key) => setupLabels[key] ?? 'business settings').join(', ')}. These figures show recorded evidence; missing setup can prevent inquiries from being counted.'
                : 'Qualified inquiries and verified sales, backed by records. Reporting timezone: ${_revenue['reportingZone'] ?? 'unavailable'}.',
            style: const TextStyle(
              color: Colors.white70,
              fontSize: 12,
              height: 1.4,
            ),
          ),
          if (!_revenueUnavailable && setupMissing.isNotEmpty)
            TextButton.icon(
              onPressed: () async {
                await Navigator.of(context).push(
                  MaterialPageRoute<void>(
                    builder: (_) => CommercialScreen(revenue: _revenue),
                  ),
                );
                if (mounted) _refresh();
              },
              icon: const Icon(Icons.tune, size: 18),
              label: const Text('Finish sales setup'),
            ),
        ],
      ),
    );
  }

  Widget _healthCard() {
    final checks = {
      'Phone control': _health['accessibilityBound'] == true,
      'Reply assistance': _health['groqConfigured'] == true,
      'Soko': _health['sokoTerminalInstalled'] == true,
      'Shop access': _health['sokoPinStored'] == true,
      if ((_autonomy['sokoBridge'] as Map?)?['state'] != 'not_checked')
        'Business connection':
            (_autonomy['sokoBridge'] as Map?)?['state'] == 'connected',
    };
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: _box(),
      child: Wrap(
        spacing: 10,
        runSpacing: 10,
        children: checks.entries
            .map(
              (e) => Container(
                padding: const EdgeInsets.symmetric(
                  horizontal: 10,
                  vertical: 8,
                ),
                decoration: BoxDecoration(
                  color: (e.value ? const Color(0xFF50E3C2) : Colors.orange)
                      .withValues(alpha: .1),
                  borderRadius: BorderRadius.circular(12),
                ),
                child: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Icon(
                      e.value ? Icons.check_circle : Icons.warning_amber,
                      color: e.value ? const Color(0xFF50E3C2) : Colors.orange,
                      size: 16,
                    ),
                    const SizedBox(width: 6),
                    Text(e.key),
                  ],
                ),
              ),
            )
            .toList(),
      ),
    );
  }

  Widget _marketCard() {
    final sources = _maps(_market['sources']);
    final opportunities = _maps(_market['opportunities']).length;
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: _box(),
      child: Column(
        children: [
          Row(
            children: sources
                .map(
                  (s) => Expanded(
                    child: _metric(
                      '${s['listings'] ?? 0}',
                      s['source']?.toString() ?? 'source',
                    ),
                  ),
                )
                .toList(),
          ),
          const Divider(height: 24),
          Row(
            children: [
              const Icon(Icons.lightbulb_outline, color: Color(0xFFF97316)),
              const SizedBox(width: 10),
              Expanded(
                child: Text(
                  _market['summaryOnly'] == true
                      ? 'Open Market for evidence and price comparisons'
                      : '$opportunities opportunities to review',
                ),
              ),
              TextButton(
                onPressed: () =>
                    getAppShellState(context)?.switchTab(AppTab.market.index),
                child: const Text('Explore'),
              ),
            ],
          ),
        ],
      ),
    );
  }

  Widget _activity(Map<String, dynamic> a) => Container(
    margin: const EdgeInsets.only(bottom: 8),
    padding: const EdgeInsets.all(13),
    decoration: _box(),
    child: Row(
      children: [
        Icon(
          a['success'] == true ? Icons.check_circle : Icons.error_outline,
          color: a['success'] == true
              ? const Color(0xFF50E3C2)
              : Colors.redAccent,
          size: 18,
        ),
        const SizedBox(width: 10),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                _pretty(a['action']),
                style: const TextStyle(fontWeight: FontWeight.w700),
              ),
              Text(
                a['details']?.toString() ?? '',
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(color: Colors.white70, fontSize: 12),
              ),
            ],
          ),
        ),
        Text(
          _pretty(a['domain']),
          style: const TextStyle(color: Colors.white70, fontSize: 12),
        ),
      ],
    ),
  );
  Widget _quick(
    IconData icon,
    String title,
    String subtitle,
    VoidCallback tap,
  ) => InkWell(
    onTap: tap,
    borderRadius: BorderRadius.circular(16),
    child: Container(
      padding: const EdgeInsets.all(14),
      decoration: _box(),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Icon(icon, color: const Color(0xFF50E3C2)),
          const SizedBox(height: 9),
          Text(title, style: const TextStyle(fontWeight: FontWeight.w700)),
          Text(
            subtitle,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: const TextStyle(color: Colors.white70, fontSize: 12),
          ),
        ],
      ),
    ),
  );
  Widget _heading(String text) => Padding(
    padding: const EdgeInsets.only(bottom: 10),
    child: Text(
      text,
      style: const TextStyle(
        color: Colors.white54,
        fontSize: 16,
        letterSpacing: .1,
        fontWeight: FontWeight.w800,
      ),
    ),
  );
  Widget _metric(String value, String label) => Column(
    children: [
      Text(
        value,
        style: const TextStyle(
          fontSize: 21,
          fontWeight: FontWeight.w800,
          color: Color(0xFF50E3C2),
        ),
      ),
      Text(label, style: const TextStyle(color: Colors.white70, fontSize: 12)),
    ],
  );
  Widget _tag(String text) => Container(
    padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
    decoration: BoxDecoration(
      color: const Color(0xFF50E3C2).withValues(alpha: .12),
      borderRadius: BorderRadius.circular(20),
    ),
    child: Text(
      text,
      style: const TextStyle(
        color: Color(0xFF50E3C2),
        fontSize: 10,
        fontWeight: FontWeight.w700,
      ),
    ),
  );
  Widget _empty(String text) => Container(
    padding: const EdgeInsets.all(16),
    decoration: _box(),
    child: Text(
      text,
      style: TextStyle(color: Colors.white.withValues(alpha: .7)),
    ),
  );
  BoxDecoration _box({bool accent = false}) => BoxDecoration(
    gradient: const LinearGradient(
      begin: Alignment.topLeft,
      end: Alignment.bottomRight,
      colors: [Color(0xFF151818), Color(0xFF0E1111)],
    ),
    borderRadius: BorderRadius.circular(22),
    border: Border.all(
      color: accent
          ? const Color(0xFF65E6C4).withValues(alpha: .3)
          : Colors.white.withValues(alpha: .07),
    ),
    boxShadow: [
      BoxShadow(
        color: Colors.black.withValues(alpha: .18),
        blurRadius: 24,
        offset: const Offset(0, 10),
      ),
    ],
  );
  String _pretty(dynamic value) => (value?.toString() ?? '')
      .replaceAll('_', ' ')
      .toLowerCase()
      .split(' ')
      .where((e) => e.isNotEmpty)
      .map((e) => '${e[0].toUpperCase()}${e.substring(1)}')
      .join(' ');
}

/// A tiny expressive companion. Motion communicates presence, never delivery.
class _AmaraPresence extends StatelessWidget {
  const _AmaraPresence({
    required this.running,
    required this.needsHelp,
    required this.working,
    required this.pulse,
  });
  final bool running, needsHelp, working;
  final Animation<double> pulse;

  @override
  Widget build(BuildContext context) => Semantics(
    label: !running
        ? 'Amara resting'
        : needsHelp
        ? 'Amara needs attention'
        : working
        ? 'Amara working'
        : 'Amara is here',
    child: RepaintBoundary(
      child: AnimatedBuilder(
        animation: pulse,
        builder: (_, __) {
          final reduced = MediaQuery.disableAnimationsOf(context);
          final moving = running && !reduced;
          final t = moving ? Curves.easeInOutSine.transform(pulse.value) : .5;
          return SizedBox(
            width: 34,
            height: 34,
            child: Transform.translate(
              offset: Offset(0, moving ? (t - .5) * (working ? 2.5 : 1.5) : 0),
              child: Transform.rotate(
                angle: moving && !needsHelp ? (t - .5) * .08 : 0,
                child: CustomPaint(
                  painter: _AmaraFace(
                    awake: running,
                    needsHelp: needsHelp,
                    blink: moving && pulse.value > .975,
                    glow: t,
                  ),
                ),
              ),
            ),
          );
        },
      ),
    ),
  );
}

class _AmaraFace extends CustomPainter {
  const _AmaraFace({
    required this.awake,
    required this.needsHelp,
    required this.blink,
    required this.glow,
  });
  final bool awake, needsHelp, blink;
  final double glow;

  @override
  void paint(Canvas canvas, Size size) {
    final c = Offset(size.width / 2, size.height / 2);
    final accent = !awake
        ? const Color(0xFF82908E)
        : needsHelp
        ? const Color(0xFFFFBE82)
        : const Color(0xFF50E3C2);
    canvas.drawCircle(
      c,
      16,
      Paint()..color = accent.withValues(alpha: awake ? .09 + glow * .06 : .07),
    );
    canvas.drawCircle(c, 12.5, Paint()..color = const Color(0xFF253B38));
    canvas.drawCircle(
      c,
      12.5,
      Paint()
        ..color = accent.withValues(alpha: .7)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.2,
    );
    final ink = Paint()
      ..color = awake ? const Color(0xFFFFF1E9) : accent
      ..strokeWidth = 1.7
      ..strokeCap = StrokeCap.round
      ..style = PaintingStyle.stroke;
    for (final x in [-4.3, 4.3]) {
      final eye = c + Offset(x, -1.5);
      if (!awake || blink) {
        canvas.drawLine(
          eye + const Offset(-1.3, 0),
          eye + const Offset(1.3, 0),
          ink,
        );
      } else {
        canvas.drawLine(
          eye + const Offset(0, -1),
          eye + const Offset(0, 1),
          ink,
        );
        canvas.drawLine(eye + Offset(x < 0 ? -1.4 : 1.4, -1.8), eye, ink);
      }
    }
    final mouth = Path()..moveTo(c.dx - 2.5, c.dy + 4);
    mouth.quadraticBezierTo(
      c.dx,
      c.dy + (needsHelp && awake ? 2.8 : 6.7),
      c.dx + 2.5,
      c.dy + 4,
    );
    canvas.drawPath(mouth, ink..strokeWidth = 1.2);
    final blush = Paint()
      ..color = const Color(0xFFFFA8BE).withValues(alpha: awake ? .65 : .2);
    canvas.drawOval(
      Rect.fromCenter(center: c + const Offset(-7, 2.5), width: 3.5, height: 2),
      blush,
    );
    canvas.drawOval(
      Rect.fromCenter(center: c + const Offset(7, 2.5), width: 3.5, height: 2),
      blush,
    );
    // A small rose hair clip gives Amara a consistent feminine detail.
    canvas.drawCircle(
      c + const Offset(8, -9),
      2.3,
      Paint()..color = const Color(0xFFF4A6BF),
    );
  }

  @override
  bool shouldRepaint(_AmaraFace old) =>
      awake != old.awake ||
      needsHelp != old.needsHelp ||
      blink != old.blink ||
      glow != old.glow;
}
