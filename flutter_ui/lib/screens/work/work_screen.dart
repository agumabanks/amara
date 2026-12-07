import '../doctor/doctor_screen.dart';
import '../../widgets/inset_settings.dart';
import 'task_labels.dart';
import '../../widgets/task_swipe.dart';
import 'dart:async';
import 'package:flutter/services.dart';

import 'package:flutter/material.dart';
import 'package:flutter/cupertino.dart';
import '../../bridge/agent_channel.dart';
import '../receipts/receipts_screen.dart';
import 'meeting_commitments_screen.dart';
import 'jobs_analysis_screen.dart';

class WorkScreen extends StatefulWidget {
  const WorkScreen({super.key, this.active = true});
  final bool active;
  @override
  State<WorkScreen> createState() => _WorkScreenState();
}

class _WorkScreenState extends State<WorkScreen> with WidgetsBindingObserver {
  Map<String, dynamic> _mission = const {};
  Map<String, dynamic> _autonomy = const {};
  bool _loading = true;
  bool _refreshing = false;
  bool _reviewsExpanded = false;
  String _view = 'Today';
  final _workScroll = ScrollController();
  void _selectView(String view) {
    FocusScope.of(context).unfocus();
    setState(() {
      _view = view;
      _search = '';
    });
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (_workScroll.hasClients) _workScroll.jumpTo(0);
    });
  }

  String _search = '';
  bool _loadFailed = false;
  bool _planningUnavailable = false;
  DateTime? _lastUpdated;
  bool _matches(Map<String, dynamic> item) {
    final text =
        '${taskLabel(item['kind'], payload: item['payload'], workKey: item['key']) ?? ''} ${item['conversation'] ?? ''} '
                '${item['title'] ?? ''} ${item['task'] ?? ''} ${item['name'] ?? ''} ${item['rule'] ?? ''} '
                '${item['reason'] ?? ''} ${item['domain'] ?? ''} ${item['status'] ?? ''} ${item['payload'] ?? ''}'
            .toLowerCase();
    return _search
        .toLowerCase()
        .trim()
        .split(RegExp(r'\s+'))
        .where((word) => word.isNotEmpty)
        .every(text.contains);
  }

  Timer? _refreshTimer;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    WidgetsBinding.instance.addPostFrameCallback((_) => _refresh());
    _refreshTimer = Timer.periodic(
      const Duration(seconds: 5),
      (_) => _refresh(),
    );
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) _refresh();
  }

  @override
  void didUpdateWidget(covariant WorkScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.active && !oldWidget.active) {
      WidgetsBinding.instance.addPostFrameCallback((_) => _refresh());
    }
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _refreshTimer?.cancel();
    _workScroll.dispose();
    super.dispose();
  }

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
                  _loading = false;
                  _loadFailed = false;
                  _lastUpdated = DateTime.now();
                });
            })
            .catchError((_) {
              if (mounted)
                setState(() {
                  _loading = false;
                  _loadFailed = true;
                });
            }),
        AgentChannel.missionControl()
            .timeout(const Duration(seconds: 10))
            .then((value) {
              if (mounted)
                setState(() {
                  _mission = value;
                  _planningUnavailable = false;
                });
            })
            .catchError((_) {
              if (mounted) setState(() => _planningUnavailable = true);
            }),
      ]);
    } catch (_) {
      if (mounted)
        setState(() {
          _loading = false;
          _loadFailed = true;
        });
    } finally {
      _refreshing = false;
    }
  }

  Future<void> _bulkClose(List<Map<String, dynamic>> items) async {
    final keys = items.take(1000).map((e) => '${e['key']}').toList();
    final disposition = await showDialog<String>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text('Resolve ${keys.length} holds?'),
        content: const Text(
          'This closes the currently listed holds and retains their history. It will not send messages, verify delivery, or stop pending and running tasks.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context),
            child: const Text('Cancel'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(context, 'no_longer_needed'),
            child: const Text('No longer needed'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(context, 'handled_elsewhere'),
            child: const Text('Handled elsewhere'),
          ),
        ],
      ),
    );
    if (disposition == null || !mounted) return;
    try {
      final count = await const MethodChannel('com.sanaa.agent/core')
          .invokeMethod<int>('closeWorkReviews', {
            'keys': keys,
            'disposition': disposition,
          });
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            '${count ?? 0} holds closed. History retained; no messages sent.',
          ),
        ),
      );
      await _refresh();
    } catch (_) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(
            content: Text(
              'Could not finish bulk resolution. Refresh before retrying.',
            ),
          ),
        );
      }
    }
  }

  Future<void> _closeReview(Map<String, dynamic> item) async {
    final disposition = await showDialog<String>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Resolve this hold?'),
        content: const Text(
          'Check the WhatsApp conversation first. Closing this hold won’t send a message or mark delivery as verified. The review record will be kept.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context),
            child: const Text('Keep waiting'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(context, 'no_longer_needed'),
            child: const Text('No reply needed'),
          ),
          TextButton(
            onPressed: () => Navigator.pop(context, 'handled_elsewhere'),
            child: const Text('I handled it'),
          ),
        ],
      ),
    );
    if (disposition == null || !mounted) return;
    try {
      final closed = await AgentChannel.closeWorkReview(
        item['key'] as String,
        disposition,
      );
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            closed
                ? 'Hold closed. No message was sent.'
                : 'This hold changed. Please check the refreshed list.',
          ),
        ),
      );
      await _refresh();
    } catch (_) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(
            content: Text('I couldn’t close this hold. Please try again.'),
          ),
        );
      }
    }
  }

  List<Map<String, dynamic>> _maps(dynamic value) =>
      (value as List? ?? const [])
          .whereType<Map>()
          .map((e) => e.cast<String, dynamic>())
          .toList();

  @override
  Widget build(BuildContext context) {
    final loop =
        (_autonomy['loop'] as Map?)?.cast<String, dynamic>() ?? const {};
    final queue =
        (_autonomy['queue'] as Map?)?.cast<String, dynamic>() ?? const {};
    final allQueueItems = _maps(queue['items']);
    final queueItems = allQueueItems.where(_matches).toList();
    final allReviewItems = _maps(queue['needsReview']);
    final allBlockers = _maps(loop['blockers'])
      ..sort(
        (a, b) => ((b['observedAt'] as num?) ?? 0).compareTo(
          (a['observedAt'] as num?) ?? 0,
        ),
      );
    final blockers = allBlockers.where(_matches).toList();
    final reviewItems = allReviewItems.where(_matches).toList();
    final admission = (queue['inboundAdmission'] as Map?) ?? const {};
    final waitingInbound = (admission['waiting'] as num?)?.toInt() ?? 0;
    final admissionReviews = _maps(queue['inboundAdmissionReviews']);
    final learning = (_autonomy['learning'] as Map?) ?? const {};
    final errors = _maps(learning['errors']);
    final schedules = [
      ..._maps(_mission['systemSchedules']),
      ..._maps(_mission['schedules']),
    ];
    final templates = _maps(_mission['templates']);
    final learnedSuggestions = _maps(_mission['learnedRoutineSuggestions']);
    final skills = _maps(_mission['skills']);
    final approvals = _maps(_mission['approvals']);
    final findings = _maps(_mission['findings']);
    final hasAttention =
        allBlockers.isNotEmpty ||
        allReviewItems.isNotEmpty ||
        waitingInbound > 0 ||
        admissionReviews.isNotEmpty ||
        approvals.isNotEmpty ||
        findings.isNotEmpty;
    return Scaffold(
      backgroundColor: Theme.of(context).brightness == Brightness.dark
          ? const Color(0xFF000000)
          : const Color(0xFFF2F2F7),
      appBar: AppBar(
        toolbarHeight: 72,
        backgroundColor: Colors.transparent,
        title: const Text(
          'Work',
          style: TextStyle(
            fontWeight: FontWeight.w700,
            fontSize: 32,
            letterSpacing: -.8,
          ),
        ),
        bottom: PreferredSize(
          preferredSize: Size.fromHeight(
            56 * MediaQuery.textScalerOf(context).scale(1),
          ),
          child: Padding(
            padding: const EdgeInsets.fromLTRB(18, 0, 18, 8),
            child: SingleChildScrollView(
              scrollDirection: Axis.horizontal,
              child: SizedBox(
                width: (MediaQuery.sizeOf(context).width - 36).clamp(
                  300 * MediaQuery.textScalerOf(context).scale(1),
                  double.infinity,
                ),
                child: CupertinoSlidingSegmentedControl<String>(
                  groupValue: _view,
                  backgroundColor: const Color(0xFF1C1C1E),
                  thumbColor: const Color(0xFF3A3A3C),
                  onValueChanged: (value) {
                    if (value != null) _selectView(value);
                  },
                  children: {
                    for (final view in const [
                      'Today',
                      'Attention',
                      'Schedules',
                      'Tools',
                    ])
                      view: Padding(
                        padding: const EdgeInsets.symmetric(vertical: 7),
                        child: Text(
                          view,
                          style: const TextStyle(
                            fontSize: 13,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                      ),
                  },
                ),
              ),
            ),
          ),
        ),
        actions: [
          IconButton(
            onPressed: _refresh,
            tooltip: 'Refresh work',
            icon: const Icon(CupertinoIcons.arrow_clockwise),
          ),
          PopupMenuButton<String>(
            tooltip: 'More work actions',
            icon: const Icon(CupertinoIcons.ellipsis_circle),
            onSelected: (value) async {
              if (value == 'jobs') {
                Navigator.push(
                  context,
                  MaterialPageRoute(builder: (_) => const JobsAnalysisScreen()),
                );
              }
              if (value == 'receipts') {
                Navigator.push(
                  context,
                  MaterialPageRoute(builder: (_) => const ReceiptsScreen()),
                );
              }
              if (value == 'wake') {
                try {
                  await AgentChannel.wakeAutonomousLoop();
                  await _refresh();
                } catch (_) {
                  if (mounted)
                    ScaffoldMessenger.of(context).showSnackBar(
                      const SnackBar(
                        content: Text('Couldn’t check work. Try again.'),
                      ),
                    );
                }
              }
            },
            itemBuilder: (_) => const [
              PopupMenuItem(value: 'jobs', child: Text('Jobs and analysis')),
              PopupMenuItem(
                value: 'receipts',
                child: Text('Post and send receipts'),
              ),
              PopupMenuItem(value: 'wake', child: Text('Check for work now')),
            ],
          ),
        ],
      ),
      body: RefreshIndicator(
        onRefresh: _refresh,
        child: ListView(
          controller: _workScroll,
          padding: const EdgeInsets.fromLTRB(18, 4, 18, 40),
          children: [
            if (_loading)
              const LinearProgressIndicator()
            else if (loop.isNotEmpty)
              _loopCard(loop, allQueueItems.length, queue)
            else
              _empty('Work status is unavailable. Pull to refresh.'),
            if (_loadFailed)
              ListTile(
                leading: const Icon(Icons.cloud_off_outlined),
                title: const Text('Could not refresh work'),
                subtitle: Text(
                  _lastUpdated == null
                      ? 'Check your connection and try again.'
                      : 'Showing the last loaded information.',
                ),
                trailing: TextButton(
                  onPressed: _refresh,
                  child: const Text('Retry'),
                ),
              ),
            const SizedBox(height: 16),
            if (_planningUnavailable && _view != 'Today')
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 8),
                child: Text(
                  'Some planning details couldn’t refresh.',
                  style: TextStyle(color: Colors.white54),
                ),
              ),
            if (_view != 'Tools') ...[
              const SizedBox(height: 12),
              TextField(
                key: ValueKey(_view),
                onChanged: (v) => setState(() => _search = v),
                decoration: InputDecoration(
                  prefixIcon: const Icon(Icons.search),
                  hintText: 'Search ${_view.toLowerCase()}',
                  filled: true,
                  fillColor: Theme.of(context).brightness == Brightness.dark
                      ? const Color(0xFF1C1C1E)
                      : const Color(0xFFE5E5EA),
                  border: OutlineInputBorder(
                    borderRadius: BorderRadius.circular(12),
                    borderSide: BorderSide.none,
                  ),
                ),
              ),
            ],
            if (_view == 'Today' && hasAttention)
              Padding(
                padding: const EdgeInsets.only(top: 14),
                child: InsetGroup(
                  children: [
                    SettingsDestinationRow(
                      title: 'Work needs attention',
                      subtitle:
                          '${allBlockers.length} blockers · ${allReviewItems.length} holds · $waitingInbound messages waiting',
                      icon: Icons.priority_high,
                      color: const Color(0xFFFF9500),
                      onTap: () => _selectView('Attention'),
                    ),
                  ],
                ),
              ),
            const SizedBox(height: 20),
            if (_view == 'Attention') ...[
              if (blockers.isNotEmpty)
                InsetGroup(
                  title: 'CURRENT BLOCKERS',
                  children: [
                    for (final blocker in blockers.take(25))
                      ExpansionTile(
                        leading: const Icon(
                          Icons.error_outline,
                          color: Colors.orange,
                        ),
                        title: Text(
                          '${blocker['task'] ?? 'Work needs attention'}',
                        ),
                        subtitle: Text(
                          '${blocker['reason'] ?? 'Inspect the latest work receipt.'}',
                          maxLines: 3,
                          overflow: TextOverflow.ellipsis,
                        ),
                        childrenPadding: const EdgeInsets.fromLTRB(
                          16,
                          0,
                          16,
                          16,
                        ),
                        children: [
                          Text(
                            '${blocker['action'] ?? 'Check device health and the original conversation before retrying.'}',
                          ),
                          TextButton(
                            onPressed: () => Navigator.push(
                              context,
                              MaterialPageRoute(
                                builder: (_) => const DoctorScreen(),
                              ),
                            ),
                            child: const Text('Open device health'),
                          ),
                        ],
                      ),
                    if (blockers.length > 25)
                      ListTile(
                        title: Text(
                          'Showing the latest 25 of ${blockers.length} blockers',
                        ),
                        subtitle: const Text('Search to narrow this list.'),
                      ),
                  ],
                ),
              if (waitingInbound > 0)
                Card(
                  child: ListTile(
                    leading: const Icon(Icons.hourglass_top),
                    title: Text('$waitingInbound incoming messages waiting'),
                    subtitle: const Text(
                      'Saved for when queue space opens. No reply has been sent.',
                    ),
                  ),
                ),
              if (admissionReviews.isNotEmpty)
                ExpansionTile(
                  title: Text(
                    'Older incoming messages (${admissionReviews.length})',
                  ),
                  subtitle: const Text(
                    'Check the conversation. No automatic reply is queued.',
                  ),
                  children: admissionReviews
                      .map(
                        (item) => ListTile(
                          title: Text(
                            '${item['conversation'] ?? 'WhatsApp message'}',
                          ),
                          subtitle: Text(
                            '${item['message'] ?? ''}\n${item['reason'] ?? ''}',
                          ),
                        ),
                      )
                      .toList(),
                ),
              if (reviewItems.isNotEmpty) ...[
                Align(
                  alignment: Alignment.centerRight,
                  child: TextButton.icon(
                    onPressed: () => _bulkClose(reviewItems),
                    icon: const Icon(Icons.done_all),
                    label: Text('Resolve listed holds (${reviewItems.length})'),
                  ),
                ),
                ExpansionTile(
                  title: Text('Needs review (${reviewItems.length})'),
                  subtitle: const Text(
                    'Swipe to resolve a hold. Check the conversation first.',
                  ),
                  onExpansionChanged: (value) =>
                      setState(() => _reviewsExpanded = value),
                  children: !_reviewsExpanded
                      ? const []
                      : reviewItems
                            .map(
                              (item) => TaskSwipe(
                                id: 'review-${item['key']}',
                                onLeft: () => _closeReview(item),
                                onRight: () => _closeReview(item),
                                rightLabel: 'Resolve',
                                child: ExpansionTile(
                                  leading: const Icon(
                                    Icons.info_outline,
                                    color: Colors.orange,
                                  ),
                                  title: Text(
                                    (item['conversation'] as String?)
                                                ?.isNotEmpty ==
                                            true
                                        ? item['conversation'] as String
                                        : taskLabel(
                                                item['kind'],
                                                payload: item['payload'],
                                                workKey: item['key'],
                                              ) ??
                                              _pretty(item['kind']),
                                  ),
                                  subtitle: Text(_dateTime(item['reviewAt'])),
                                  childrenPadding: const EdgeInsets.fromLTRB(
                                    16,
                                    0,
                                    16,
                                    16,
                                  ),
                                  children: [
                                    if ((item['message'] as String?)
                                            ?.isNotEmpty ==
                                        true)
                                      Text(
                                        'Customer message: ${item['message']}',
                                      ),
                                    const SizedBox(height: 8),
                                    Text(
                                      '${item['reason'] ?? 'Check the conversation and delivery status.'}',
                                    ),
                                    const SizedBox(height: 8),
                                    TextButton(
                                      onPressed: () => _closeReview(item),
                                      child: const Text('Resolve this hold'),
                                    ),
                                  ],
                                ),
                              ),
                            )
                            .toList(),
                ),
                const SizedBox(height: 20),
              ],
              if (reviewItems.isEmpty &&
                  admissionReviews.isEmpty &&
                  waitingInbound == 0 &&
                  blockers.isEmpty)
                _empty(
                  _search.isEmpty
                      ? 'No items currently need your review.'
                      : 'No reviews match your search.',
                ),
            ],
            if (_view == 'Today') ...[
              _heading('TASK QUEUE', queueItems.length),
              if (queueItems.isEmpty)
                _empty(
                  _search.isEmpty
                      ? 'No tasks are queued. Amara will check for eligible work automatically.'
                      : 'No tasks match your search.',
                )
              else
                ...queueItems.map(_queueCard),
              const SizedBox(height: 20),
            ],
            if (_view == 'Schedules') ...[
              _heading('SCHEDULED & RECURRING', schedules.length),
              if (schedules.where(_matches).isEmpty)
                _empty('No schedules match this view.'),
              ...schedules.where(_matches).map(_scheduleCard),
              const SizedBox(height: 20),
            ],
            if (_view == 'Tools') ...[
              InsetGroup(
                title: 'HISTORY & INSIGHTS',
                children: [
                  SettingsDestinationRow(
                    title: 'Publication receipts',
                    subtitle: 'Verified, failed and unknown deliveries',
                    icon: Icons.receipt_long,
                    color: const Color(0xFF248A3D),
                    onTap: () => Navigator.push(
                      context,
                      MaterialPageRoute(builder: (_) => const ReceiptsScreen()),
                    ),
                  ),
                  SettingsDestinationRow(
                    title: 'Jobs and analysis',
                    subtitle: 'Review work and recorded results',
                    icon: Icons.analytics,
                    color: const Color(0xFF007AFF),
                    onTap: () => Navigator.push(
                      context,
                      MaterialPageRoute(
                        builder: (_) => const JobsAnalysisScreen(),
                      ),
                    ),
                  ),
                  SettingsDestinationRow(
                    title: 'Meetings and reminders',
                    subtitle: 'Manage commitments and follow-through',
                    icon: Icons.event_note,
                    color: const Color(0xFFAF52DE),
                    onTap: () => Navigator.push(
                      context,
                      MaterialPageRoute(
                        builder: (_) => const MeetingCommitmentsScreen(),
                      ),
                    ),
                  ),
                ],
              ),
              _heading('WORKFLOW TEMPLATES', templates.length),
              ...templates.map(_templateCard),
              const SizedBox(height: 20),
              _heading('SKILLS & COMMANDS', skills.length),
              if (skills.isEmpty)
                _empty('No reusable skills installed')
              else
                ...skills.map(_skillCard),
              const SizedBox(height: 20),
              _heading(
                'LEARNED ROUTINE SUGGESTIONS',
                learnedSuggestions.length,
              ),
              if (learnedSuggestions.isEmpty)
                _empty(
                  'Learning suggestions are unavailable until business-scoped evidence and evaluation are verified. Historical success reports alone are insufficient.',
                )
              else
                ...learnedSuggestions.map(_learnedSuggestionCard),
              const SizedBox(height: 20),
            ],
            if (_view == 'Attention') ...[
              _heading('APPROVALS', approvals.length),
              if (approvals.isEmpty)
                _empty('No pending approvals')
              else
                ...approvals.map(_approvalCard),
              const SizedBox(height: 20),
              _heading('FINDINGS', findings.length),
              if (findings.isEmpty)
                _empty('No open findings')
              else
                ...findings.map(_findingCard),
            ],
            if (_view == 'Tools') ...[
              ExpansionTile(
                title: Text('ERROR HISTORY (${errors.length})'),
                subtitle: const Text(
                  'Persistent failures and repeat counts — not automatically fixed',
                ),
                children: errors
                    .map(
                      (error) => ListTile(
                        title: Text(
                          '${error['action']} · ${error['count']} occurrences',
                        ),
                        subtitle: Text(
                          '${error['error']}\nLast seen: ${DateTime.fromMillisecondsSinceEpoch((error['lastSeen'] as num).toInt()).toLocal()}',
                        ),
                        isThreeLine: true,
                      ),
                    )
                    .toList(),
              ),
            ],
          ],
        ),
      ),
    );
  }

  Widget _loopCard(
    Map<String, dynamic> loop,
    int queued,
    Map<String, dynamic> queue,
  ) {
    final running = loop['running'] == true;
    return Container(
      padding: const EdgeInsets.all(18),
      decoration: _box(accent: running),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(
                running ? Icons.hub : Icons.pause_circle_outline,
                color: running ? const Color(0xFF50E3C2) : Colors.orange,
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Text(
                  running
                      ? (loop['ownerOn'] == false
                            ? 'Amara is off'
                            : 'I’m keeping track of work')
                      : 'Work is paused',
                  style: const TextStyle(fontWeight: FontWeight.w800),
                ),
              ),
              _pill(
                loop['state'] == 'EXECUTING'
                    ? 'Working'
                    : loop['ownerOn'] == false
                    ? 'Paused'
                    : 'Ready',
              ),
            ],
          ),
          const SizedBox(height: 14),
          Row(
            children: [
              Expanded(child: _metric('${queue['dueCount'] ?? 0}', 'Due now')),
              Expanded(child: _metric('$queued', 'Queued')),
              Expanded(
                child: _metric('${queue['scheduledCount'] ?? 0}', 'Later'),
              ),
              Expanded(
                child: _metric(
                  '${_maps(queue['needsReview']).length}',
                  'Review',
                ),
              ),
            ],
          ),
          const SizedBox(height: 12),
          Text(
            '${queue['dueCount'] ?? 0} due now • ${queue['scheduledCount'] ?? 0} scheduled for later',
            style: const TextStyle(color: Colors.white70, fontSize: 12),
          ),
          if ((queue['nextDueAt'] as num? ?? 0) > 0)
            Text(
              'Next scheduled work: ${_dateTime(queue['nextDueAt'])}',
              style: const TextStyle(color: Colors.white60, fontSize: 12),
            ),
          ExpansionTile(
            tilePadding: EdgeInsets.zero,
            dense: true,
            title: const Text(
              'Latest check',
              style: TextStyle(fontSize: 13, color: Colors.white54),
            ),
            children: [
              Align(
                alignment: Alignment.centerLeft,
                child: Text(
                  loop['lastSummary']?.toString() ?? 'No recent check yet.',
                  style: const TextStyle(color: Colors.white54, fontSize: 12),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }

  Future<void> _archivePending(Map<String, dynamic> item) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Archive this task?'),
        content: const Text(
          'Remove this pending task from the queue. Its record stays available. Future scheduled runs are unchanged.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: const Text('Keep task'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(context, true),
            child: const Text('Archive task'),
          ),
        ],
      ),
    );
    if (confirmed != true || !mounted) return;
    try {
      final changed = await AgentChannel.archivePendingWork('${item['key']}');
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            changed
                ? 'Task archived.'
                : 'Task already started or changed. Refresh to review.',
          ),
        ),
      );
      await _refresh();
    } catch (_) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(
            content: Text('Could not archive this task. Try again.'),
          ),
        );
      }
    }
  }

  Widget _queueCard(Map<String, dynamic> item) {
    final requirements = (item['requires'] as List? ?? const []).join(', ');
    final payload = item['payload']?.toString() ?? '{}';
    return TaskSwipe(
      id: 'pending-${item['key']}',
      onLeft: () => _archivePending(item),
      onRight: () => _archivePending(item),
      rightLabel: 'Archive',
      child: Card(
        color: const Color(0xFF1C1C1E),
        margin: const EdgeInsets.only(bottom: 9),
        child: ExpansionTile(
          leading: const Icon(Icons.pending_actions, color: Color(0xFF50E3C2)),
          title: Text(
            taskLabel(
                  item['kind'],
                  payload: item['payload'],
                  workKey: item['key'],
                ) ??
                _pretty(item['kind']),
            style: const TextStyle(fontWeight: FontWeight.w700),
          ),
          subtitle: Text(
            '${item['due'] == true ? 'Ready to start' : 'Scheduled: ${_dateTime(item['notBefore'])}'}',
            style: const TextStyle(color: Colors.white54, fontSize: 12),
          ),
          trailing: const Icon(Icons.expand_more),
          childrenPadding: const EdgeInsets.fromLTRB(16, 0, 16, 16),
          children: [
            _detailRow('Created', _dateTime(item['createdAt'])),
            _detailRow(
              'Timing',
              item['due'] == true
                  ? 'Due now; device and policy checks still apply'
                  : 'Waiting until ${_dateTime(item['notBefore'])}',
            ),
            _detailRow('Deadline', _dateTime(item['deadline'])),
            _detailRow(
              'Expected phone time',
              '${item['estimatedScreenSeconds'] ?? 0} seconds',
            ),
            ExpansionTile(
              tilePadding: EdgeInsets.zero,
              title: const Text('Technical details'),
              children: [
                _detailRow('Queue key', item['key']),
                _detailRow('Scheduling priority', item['valueKes']),
                _detailRow(
                  'Urgency half-life',
                  '${item['urgencyHalfLifeHours'] ?? 0} hours',
                ),
                _detailRow(
                  'Needs',
                  requirements.isEmpty ? 'No special capability' : requirements,
                ),
                _detailRow(
                  'Task input',
                  payload == '{}' ? 'No additional input' : payload,
                ),
                const Text('Scheduling priority is used to order tasks.'),
              ],
            ),
            TextButton.icon(
              onPressed: () => _archivePending(item),
              icon: const Icon(Icons.archive_outlined),
              label: const Text('Archive task'),
            ),
          ],
        ),
      ),
    );
  }

  Widget _detailRow(String label, dynamic value) => Padding(
    padding: const EdgeInsets.only(top: 7),
    child: Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        SizedBox(
          width: 126,
          child: Text(
            label,
            style: const TextStyle(color: Colors.white38, fontSize: 12),
          ),
        ),
        Expanded(
          child: SelectableText(
            value?.toString() ?? 'Not set',
            style: const TextStyle(color: Colors.white70, fontSize: 12),
          ),
        ),
      ],
    ),
  );

  String _dateTime(dynamic millis) {
    final value = millis is num ? millis.toInt() : int.tryParse('$millis');
    if (value == null || value <= 0) return 'Not set';
    final date = DateTime.fromMillisecondsSinceEpoch(value).toLocal();
    return '${date.year}-${date.month.toString().padLeft(2, '0')}-${date.day.toString().padLeft(2, '0')} '
        '${date.hour.toString().padLeft(2, '0')}:${date.minute.toString().padLeft(2, '0')}';
  }

  Widget _scheduleCard(Map<String, dynamic> schedule) {
    final enabled = schedule['enabled'] == true;
    final isOwner = schedule['instruction'] != null;
    return _card(
      Row(
        children: [
          Icon(
            enabled ? Icons.schedule : Icons.event_busy,
            color: enabled ? const Color(0xFF50E3C2) : Colors.white30,
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  (schedule['name'] ??
                          schedule['taskText'] ??
                          schedule['instruction'] ??
                          'Recurring task')
                      .toString(),
                  style: const TextStyle(fontWeight: FontWeight.w700),
                ),
                Text(
                  (schedule['rule'] ?? '').toString(),
                  style: const TextStyle(color: Colors.white54, fontSize: 12),
                ),
                if (schedule['authority'] != null)
                  Text(
                    schedule['authority'].toString(),
                    style: const TextStyle(
                      color: Color(0xFFF97316),
                      fontSize: 11,
                    ),
                  ),
              ],
            ),
          ),
          if (isOwner)
            Switch(
              value: enabled,
              onChanged: (value) async {
                await AgentChannel.setScheduleEnabled(
                  (schedule['id'] as num).toInt(),
                  value,
                );
                _refresh();
              },
            )
          else
            _pill(enabled ? 'ON' : 'OFF'),
        ],
      ),
    );
  }

  Future<void> _runTemplate(Map<String, dynamic> template) async {
    final target = TextEditingController();
    final accepted = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: Text('Run ${template['name']}'),
        content: TextField(
          controller: target,
          decoration: const InputDecoration(
            labelText: 'Target or brief (optional)',
          ),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialogContext, false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(dialogContext, true),
            child: const Text('Start workflow'),
          ),
        ],
      ),
    );
    if (accepted != true || !mounted) return;
    final outcome = await AgentChannel.runDepartmentWorkflow(
      workflowId: template['id']?.toString() ?? '',
      target: target.text.trim(),
    );
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: Text(
          outcome['state'] == 'awaiting_decision'
              ? outcome['question']?.toString() ?? 'Workflow needs a decision'
              : 'Workflow ${outcome['state'] ?? 'finished'}',
        ),
      ),
    );
    _refresh();
  }

  Widget _templateCard(Map<String, dynamic> template) => Card(
    color: const Color(0xFF1C1C1E),
    child: ExpansionTile(
      leading: const Icon(
        Icons.account_tree_outlined,
        color: Color(0xFF50E3C2),
      ),
      title: Text(
        template['name']?.toString() ?? 'Workflow',
        style: const TextStyle(fontWeight: FontWeight.w700),
      ),
      subtitle: Text(
        '${(template['steps'] as List?)?.length ?? 0} steps • ${template['classification']}',
        style: const TextStyle(color: Colors.white54, fontSize: 12),
      ),
      childrenPadding: const EdgeInsets.fromLTRB(16, 0, 16, 16),
      children: [
        Align(
          alignment: Alignment.centerLeft,
          child: Text(
            'Inputs: ${(template['inputs'] as List? ?? const []).join(', ')}',
            style: const TextStyle(color: Colors.white60),
          ),
        ),
        const SizedBox(height: 6),
        Align(
          alignment: Alignment.centerLeft,
          child: Text(
            'Flow: ${(template['steps'] as List? ?? const []).map(_pretty).join(' → ')}',
            style: const TextStyle(color: Colors.white38, fontSize: 12),
          ),
        ),
        if ((template['approvals'] as List? ?? const []).isNotEmpty)
          Padding(
            padding: const EdgeInsets.only(top: 6),
            child: Align(
              alignment: Alignment.centerLeft,
              child: Text(
                'Approval gates: ${(template['approvals'] as List).join(', ')}',
                style: const TextStyle(color: Color(0xFFF97316), fontSize: 12),
              ),
            ),
          ),
        const SizedBox(height: 10),
        Align(
          alignment: Alignment.centerRight,
          child: FilledButton.icon(
            onPressed: () => _runTemplate(template),
            icon: const Icon(Icons.play_arrow),
            label: const Text('Run'),
          ),
        ),
      ],
    ),
  );

  Widget _learnedSuggestionCard(Map<String, dynamic> suggestion) => _card(
    Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Icon(Icons.auto_awesome, color: Color(0xFF50E3C2)),
        const SizedBox(width: 12),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                suggestion['name']?.toString() ?? 'Learned routine',
                style: const TextStyle(fontWeight: FontWeight.w700),
              ),
              Text(
                suggestion['rule']?.toString() ?? '',
                style: const TextStyle(color: Colors.white60, fontSize: 12),
              ),
              Text(
                '${suggestion['evidenceCount'] ?? 0} verified observations • suggestion only',
                style: const TextStyle(color: Color(0xFFF97316), fontSize: 11),
              ),
            ],
          ),
        ),
      ],
    ),
  );

  Widget _skillCard(Map<String, dynamic> skill) => _card(
    Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          children: [
            const Icon(Icons.psychology_alt_outlined, color: Color(0xFF50E3C2)),
            const SizedBox(width: 10),
            Expanded(
              child: Text(
                skill['name']?.toString() ?? 'Reusable skill',
                style: const TextStyle(fontWeight: FontWeight.w700),
              ),
            ),
            _pill('LEARNING'),
          ],
        ),
        const SizedBox(height: 9),
        SelectableText(
          'Say: “${skill['command'] ?? ''}”',
          style: const TextStyle(color: Colors.white70, fontSize: 12),
        ),
        const SizedBox(height: 4),
        Text(
          skill['learning']?.toString() ?? '',
          style: const TextStyle(color: Colors.white38, fontSize: 11),
        ),
      ],
    ),
  );

  Widget _approvalCard(Map<String, dynamic> a) => TaskSwipe(
    id: 'approval-${a['id']}',
    leftLabel: 'Reject',
    rightLabel: 'Approve',
    onLeft: () => _decide(a, false),
    onRight: () => _decide(a, true),
    child: _card(
      Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            a['description']?.toString() ?? 'Approval',
            style: const TextStyle(fontWeight: FontWeight.w600),
          ),
          const SizedBox(height: 10),
          Row(
            children: [
              Expanded(
                child: OutlinedButton(
                  onPressed: () => _decide(a, false),
                  child: const Text('Reject'),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: FilledButton(
                  onPressed: () => _decide(a, true),
                  child: const Text('Approve'),
                ),
              ),
            ],
          ),
        ],
      ),
    ),
  );
  Widget _findingCard(Map<String, dynamic> f) => _card(
    Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          f['subject']?.toString() ?? 'Finding',
          style: const TextStyle(fontWeight: FontWeight.w700),
        ),
        Text(
          f['issue']?.toString() ?? '',
          style: const TextStyle(color: Colors.white60),
        ),
        Text(
          f['recommendation']?.toString() ?? '',
          style: const TextStyle(color: Color(0xFF50E3C2), fontSize: 12),
        ),
      ],
    ),
  );
  Future<void> _decide(Map<String, dynamic> a, bool yes) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(yes ? 'Approve this task?' : 'Reject this task?'),
        content: SingleChildScrollView(
          child: Text('${a['description'] ?? 'Review this task'}'),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(context, true),
            child: Text(yes ? 'Approve task' : 'Reject task'),
          ),
        ],
      ),
    );
    if (confirmed != true || !mounted) return;
    try {
      final changed = await AgentChannel.decideApproval(
        (a['id'] as num).toInt(),
        yes,
      );
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            changed
                ? (yes
                      ? 'Approved. Execution still needs verification.'
                      : 'Rejected. Review record retained.')
                : 'This task changed. Refresh and review it again.',
          ),
        ),
      );
      await _refresh();
    } catch (_) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(
            content: Text('Decision could not be saved. Try again.'),
          ),
        );
      }
    }
  }

  Widget _heading(String text, int count) => Padding(
    padding: const EdgeInsets.only(bottom: 10),
    child: Row(
      children: [
        Expanded(
          child: Text(
            text,
            style: const TextStyle(
              color: Colors.white54,
              fontSize: 11,
              letterSpacing: 1.7,
              fontWeight: FontWeight.w800,
            ),
          ),
        ),
        const SizedBox(width: 8),
        Text('$count', style: const TextStyle(color: Color(0xFF50E3C2))),
      ],
    ),
  );
  Widget _empty(String text) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 8),
    child: Text(text, style: const TextStyle(color: Colors.white38)),
  );
  Widget _card(Widget child) => Container(
    margin: const EdgeInsets.only(bottom: 9),
    padding: const EdgeInsets.all(14),
    decoration: _box(),
    child: child,
  );
  BoxDecoration _box({bool accent = false}) => BoxDecoration(
    color: const Color(0xFF1C1C1E),
    borderRadius: BorderRadius.circular(16),
    border: accent
        ? Border.all(color: const Color(0xFF50E3C2).withValues(alpha: .3))
        : null,
  );
  Widget _metric(String value, String label) => Column(
    children: [
      Text(
        value,
        style: const TextStyle(
          fontSize: 20,
          fontWeight: FontWeight.w800,
          color: Color(0xFF50E3C2),
        ),
      ),
      Text(label, style: const TextStyle(color: Colors.white38, fontSize: 10)),
    ],
  );
  Widget _pill(String text) => Container(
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
  String _pretty(dynamic value) => (value?.toString() ?? '')
      .replaceAll('_', ' ')
      .toLowerCase()
      .split(' ')
      .where((e) => e.isNotEmpty)
      .map((e) => '${e[0].toUpperCase()}${e.substring(1)}')
      .join(' ');
}
