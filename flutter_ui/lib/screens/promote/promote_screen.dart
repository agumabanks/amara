import 'dart:async';
import 'dart:convert';
import 'uploaded_offer_sheet.dart';
import 'package:flutter/material.dart';
import 'package:flutter/cupertino.dart';
import 'package:flutter/services.dart';
import '../../widgets/inset_settings.dart';
import '../../widgets/friendly_error.dart';
import '../../bridge/agent_channel.dart';

String _adLabel(dynamic count) => '$count ${count == 1 ? "ad" : "ads"}';

class PromoteScreen extends StatefulWidget {
  const PromoteScreen({super.key, this.active = true});

  final bool active;

  @override
  State<PromoteScreen> createState() => _PromoteScreenState();
}

class _PromoteScreenState extends State<PromoteScreen> {
  Timer? _timer;
  final Set<String> _changing = {};
  bool _loading = true;
  bool _refreshing = false;
  bool _overviewLoaded = false;
  bool _catalogueLoaded = false;
  int _loadGeneration = 0;
  DateTime? _lastOverviewLoadedAt;
  String? _error;
  String? _scope;
  Future<List<Map<String, dynamic>>>? _catalogueFuture;
  List<Map<String, dynamic>> _campaigns = [];
  List<Map<String, dynamic>> _listings = [];
  List<Map<String, dynamic>> _targets = [];

  @override
  void initState() {
    super.initState();
    if (widget.active) _load();
    _timer = Timer.periodic(const Duration(seconds: 15), (_) {
      final lifecycle = WidgetsBinding.instance.lifecycleState;
      if (mounted &&
          widget.active &&
          !_loading &&
          !_refreshing &&
          _changing.isEmpty &&
          (lifecycle == null || lifecycle == AppLifecycleState.resumed))
        _load();
    });
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  @override
  void didUpdateWidget(covariant PromoteScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    final lastLoaded = _lastOverviewLoadedAt;
    if (widget.active &&
        !oldWidget.active &&
        (lastLoaded == null ||
            DateTime.now().difference(lastLoaded) >
                const Duration(seconds: 20))) {
      _load();
    }
  }

  Future<void> _loadTargets(int generation) async {
    try {
      final rows = await AgentChannel.promoteTargets(scope: _scope);
      if (mounted && generation == _loadGeneration)
        setState(() => _targets = rows);
    } catch (_) {
      // Campaign history is local. Fetch destinations again when creating a boost.
    }
  }

  Future<void> _load() async {
    final generation = ++_loadGeneration;
    if (mounted)
      setState(() {
        _loading = !_overviewLoaded;
        _refreshing = _overviewLoaded;
        if (!_overviewLoaded) _error = null;
      });
    try {
      final overview = await AgentChannel.promoteOverview();
      if (!mounted || generation != _loadGeneration) return;
      setState(() {
        if (_scope != overview.scope) {
          _resetShopData();
          _scope = overview.scope;
        }
        _campaigns = overview.campaigns;
        _overviewLoaded = true;
        _lastOverviewLoadedAt = DateTime.now();
        _error = null;
      });
      unawaited(_loadTargets(generation));
      unawaited(_ensureCatalogue().then<void>((_) {}, onError: (Object _) {}));
    } catch (error) {
      if (!mounted || generation != _loadGeneration) return;
      if (error is PlatformException && error.code == 'PROMOTE_SCOPE') {
        setState(_resetShopData);
      }
      if (!_overviewLoaded) {
        setState(
          () => _error = friendlyError(
            error,
            fallback: 'Couldn’t load your boosts. Try again.',
          ),
        );
      } else {
        _snack(friendlyError(error, fallback: 'Couldn’t refresh. Try again.'));
      }
    } finally {
      if (mounted && generation == _loadGeneration) {
        setState(() {
          _loading = false;
          _refreshing = false;
        });
      }
    }
  }

  void _resetShopData() {
    _scope = null;
    _campaigns = [];
    _targets = [];
    _listings = [];
    _overviewLoaded = false;
    _catalogueLoaded = false;
    _catalogueFuture = null;
    _lastOverviewLoadedAt = null;
  }

  Future<List<Map<String, dynamic>>> _ensureCatalogue() async {
    if (_catalogueLoaded) return _listings;
    final pending = _catalogueFuture;
    if (pending != null) return pending;
    final scope = _scope;
    if (scope == null) throw StateError('Open your shop to choose a listing.');
    final request = AgentChannel.promoteCatalog(scope: scope);
    _catalogueFuture = request;
    try {
      final rows = await request;
      if (_scope != scope || !identical(_catalogueFuture, request)) {
        throw StateError('Your shop changed. Reopen this boost.');
      }
      if (mounted)
        setState(() {
          _listings = rows;
          _catalogueLoaded = true;
        });
      return rows;
    } catch (_) {
      if (identical(_catalogueFuture, request)) _catalogueFuture = null;
      rethrow;
    }
  }

  Future<void> _newCampaign() async {
    final scope = _scope;
    if (scope == null) return;
    List<Map<String, dynamic>> targets;
    try {
      targets = await AgentChannel.promoteTargets(scope: scope);
    } catch (error) {
      if (mounted)
        _snack(
          friendlyError(
            error,
            fallback: 'Couldn’t load posting destinations. Try again.',
          ),
        );
      return;
    }
    if (!mounted || scope != _scope) return;
    final created = await showModalBottomSheet<bool>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      showDragHandle: true,
      builder: (_) => _CampaignCatalogGate(
        scope: scope,
        targets: targets,
        initialListings: _catalogueLoaded ? _listings : null,
        loadCatalogue: () async {
          if (scope != _scope)
            throw StateError('Your shop changed. Reopen this boost.');
          return _ensureCatalogue();
        },
      ),
    );
    if (created == true) _load();
  }

  Future<void> _openLibrary() async {
    try {
      final result =
          jsonDecode(await AgentChannel.promoteAssetLibrary()) as Map;
      if (!mounted) return;
      await showModalBottomSheet<void>(
        context: context,
        showDragHandle: true,
        builder: (_) => SafeArea(
          child: ListView(
            shrinkWrap: true,
            children: [
              ListTile(
                title: const Text('Saved offers'),
                subtitle: Text(
                  '${(result['used_bytes'] / 1000000).toStringAsFixed(1)} MB used of ${(result['limit_bytes'] / 1000000000).toStringAsFixed(2)} GB',
                ),
              ),
              if ((result['offers'] as List).isEmpty)
                const ListTile(title: Text('No saved offers yet')),
              for (final offer in result['offers'])
                ListTile(
                  title: Text(offer['title']),
                  subtitle: Text("Saved · ${offer['hours']}-hour brief"),
                ),
            ],
          ),
        ),
      );
    } catch (error) {
      if (mounted)
        _snack(
          friendlyError(error, fallback: 'Couldn’t open your saved offers.'),
        );
    }
  }

  Future<void> _syncProgress(Map<String, dynamic> campaign) async {
    final id = campaign['id'].toString();
    if (_changing.contains(id)) return;
    setState(() => _changing.add(id));
    try {
      final saved = await AgentChannel.syncPromoteCampaignProgress(
        id,
      ).timeout(const Duration(seconds: 15));
      if (!saved) throw PlatformException(code: 'PROMOTE_SYNC');
      await _load();
      _snack('Latest progress queued for sync.');
    } catch (error) {
      _snack(
        friendlyError(error, fallback: 'Couldn’t sync progress. Try again.'),
      );
    } finally {
      if (mounted) setState(() => _changing.remove(id));
    }
  }

  List<String> _allocationLines(Map<String, dynamic> campaign) {
    final rows = (campaign['allocation'] as List? ?? const []).whereType<Map>();
    String describe(Map row) {
      final support = row['supportId']?.toString();
      final name = support == null
          ? row['label'].toString()
          : 'Supporting item · ${_listingName(support, fallback: 'Item $support')}';
      final count = row['count'];
      return '$name · ${_adLabel(count)}';
    }

    final omitted = rows.where((row) => row['count'] == 0);
    return [
      if (omitted.isNotEmpty) ...[
        'Left out of this plan',
        ...omitted.map(describe),
        '',
      ],
      'Full campaign allocation',
      ...rows.where((row) => row['count'] != 0).map(describe),
    ];
  }

  Future<void> _changeStatus(
    Map<String, dynamic> campaign,
    String status,
  ) async {
    final id = campaign['id'].toString();
    if (_changing.contains(id)) return;
    if (status == 'ACTIVE') {
      final rows = campaign['allocation'];
      if (rows is! List || rows.isEmpty || campaign['reviewKey'] == null) {
        await _load();
        _snack('Refresh the plan and review its destinations before starting.');
        return;
      }
      final accepted = await showCupertinoDialog<bool>(
        context: context,
        builder: (dialogContext) => CupertinoAlertDialog(
          title: const Text('Start this boost?'),
          content: Text(
            [
              campaign['name']?.toString() ?? 'Boost',
              '${_adLabel(campaign['targetAdCount'])} over ${_duration((campaign['durationMillis'] as num?)?.toInt() ?? 0)}.',
              _startForecast(campaign),
              '',
              ..._allocationLines(campaign),
            ].join('\n'),
          ),
          actions: [
            CupertinoDialogAction(
              onPressed: () => Navigator.pop(dialogContext, false),
              child: const Text('Not now'),
            ),
            CupertinoDialogAction(
              isDefaultAction: true,
              onPressed: () => Navigator.pop(dialogContext, true),
              child: const Text('Start boost'),
            ),
          ],
        ),
      );
      if (accepted != true || !mounted) return;
    }
    if (_changing.contains(id)) return;
    setState(() => _changing.add(id));
    try {
      await AgentChannel.setPromoteCampaignStatus(
        id: id,
        status: status,
        reviewKey: campaign['reviewKey'] as String?,
      ).timeout(const Duration(seconds: 45));
      await _load();
      _snack(switch (status) {
        'ACTIVE' => 'Your boost is scheduled.',
        'PAUSED' => 'Boost paused.',
        _ => 'Boost stopped.',
      });
    } catch (error) {
      if (status == 'ACTIVE' && error is PlatformException) await _load();
      _snack(
        friendlyError(
          error,
          fallback: 'Couldn’t update this boost. Try again.',
        ),
      );
    } finally {
      if (mounted) setState(() => _changing.remove(id));
    }
  }

  void _snack(String value) {
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(value)));
  }

  Future<void> _openUpload([String? copyId]) async {
    final scope = _scope;
    final saved = await showModalBottomSheet<Map<String, dynamic>>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      showDragHandle: true,
      builder: (_) => UploadedOfferSheet(copyId: copyId),
    );
    if (saved == null || !mounted) return;
    await _load();
    if (!mounted || scope != _scope) return;
    final draft = _campaigns.where((c) => c['id'] == saved['id']).firstOrNull;
    if (draft != null &&
        draft['status'] == 'DRAFT' &&
        (draft['activationBlocker'] ?? '') == '') {
      await _changeStatus(draft, 'ACTIVE');
    } else {
      _snack(
        saved['active'] == true
            ? 'This boost is already active.'
            : 'Offer saved. Check your boost for scheduling details.',
      );
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    backgroundColor: Theme.of(context).brightness == Brightness.dark
        ? Colors.black
        : const Color(0xFFF2F2F7),
    appBar: AppBar(
      backgroundColor: Colors.transparent,
      toolbarHeight: 84,
      centerTitle: false,
      title: const Text(
        'Promote',
        style: TextStyle(
          fontSize: 32,
          fontWeight: FontWeight.w700,
          letterSpacing: -1,
        ),
      ),
      actions: [
        IconButton(
          icon: const Icon(CupertinoIcons.folder),
          tooltip: 'Saved offers',
          onPressed: _openLibrary,
        ),
        if (_overviewLoaded && _campaigns.isNotEmpty)
          IconButton(
            onPressed: _newCampaign,
            icon: const Icon(CupertinoIcons.add_circled_solid),
            tooltip: 'New boost',
          ),
        IconButton(
          onPressed: _refreshing ? null : _load,
          icon: _refreshing
              ? const CupertinoActivityIndicator()
              : const Icon(CupertinoIcons.arrow_clockwise),
          tooltip: 'Refresh',
        ),
        const SizedBox(width: 8),
      ],
    ),
    body: RefreshIndicator(
      onRefresh: _load,
      child: ListView(
        physics: const AlwaysScrollableScrollPhysics(),
        padding: const EdgeInsets.fromLTRB(16, 8, 16, 32),
        children: [
          ListTile(
            leading: const Icon(CupertinoIcons.photo_on_rectangle),
            title: const Text('Create an ad'),
            subtitle: const Text('Let AI create it, or use your finished ad'),
            trailing: const Icon(CupertinoIcons.chevron_right),
            onTap: _openUpload,
          ),
          if (_loading) const _LoadingCard(message: 'Getting your boosts…'),
          if (_error != null && !_overviewLoaded)
            _stateMessage(
              'Couldn’t load Promote',
              _error!,
              CupertinoIcons.wifi_exclamationmark,
              onRetry: _load,
            ),
          if (_overviewLoaded && _campaigns.isEmpty) ...[
            const SizedBox(height: 52),
            _stateMessage(
              'Give a favourite a boost',
              'Choose a product or service to get started.',
              CupertinoIcons.sparkles,
            ),
            Center(
              child: FilledButton(
                onPressed: _newCampaign,
                child: const Text('Choose an item'),
              ),
            ),
          ] else if (_overviewLoaded) ...[
            Padding(
              padding: const EdgeInsets.symmetric(vertical: 12),
              child: Text(
                'Verified posts on this phone · ${_campaigns.fold<int>(0, (total, campaign) => total + ((campaign['verified'] as num?)?.toInt() ?? 0))}',
                style: Theme.of(context).textTheme.titleMedium,
              ),
            ),
            ..._campaigns.map(_campaignCard),
          ],
        ],
      ),
    ),
  );

  Widget _campaignCard(Map<String, dynamic> campaign) {
    final state = campaign['status']?.toString() ?? 'DRAFT';
    final id = campaign['id'].toString();
    final busy = _changing.contains(id);
    final verified = (campaign['verified'] as num?)?.toInt() ?? 0;
    final planned = (campaign['targetAdCount'] as num?)?.toInt() ?? 0;
    final uncertain = (campaign['uncertain'] as num?)?.toInt() ?? 0;
    final failed = (campaign['failed'] as num?)?.toInt() ?? 0;
    final held = (campaign['held'] as num?)?.toInt() ?? 0;
    final missed = (campaign['missed'] as num?)?.toInt() ?? 0;
    final blocker = campaign['activationBlocker']?.toString().trim() ?? '';
    final neededAccount = campaign['neededTikTokAccount']?.toString() ?? '';
    final receipts = (campaign['receipts'] as List? ?? const []).cast<Map>();
    final listing = _listings
        .where(
          (row) =>
              row['id']?.toString() == campaign['primaryListingId']?.toString(),
        )
        .firstOrNull;
    final start = DateTime.fromMillisecondsSinceEpoch(
      ((state == 'DRAFT' && campaign['startOnActivation'] == true
                      ? campaign['activationStartAt']
                      : campaign['startsAtMillis'])
                  as num?)
              ?.toInt() ??
          0,
    ).toLocal();
    final end = DateTime.fromMillisecondsSinceEpoch(
      state == 'DRAFT' && campaign['startOnActivation'] == true
          ? start.millisecondsSinceEpoch +
                ((campaign['durationMillis'] as num?)?.toInt() ?? 0)
          : (campaign['endsAtMillis'] as num?)?.toInt() ?? 0,
    ).toLocal();
    return Container(
      margin: const EdgeInsets.only(bottom: 16),
      padding: const EdgeInsets.all(18),
      decoration: BoxDecoration(
        color: Theme.of(context).brightness == Brightness.dark
            ? const Color(0xFF1C1C1E)
            : Colors.white,
        borderRadius: BorderRadius.circular(20),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              _CataloguePhoto(
                url:
                    listing?['imageUrl']?.toString() ??
                    campaign['primaryImageUrl']?.toString(),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      campaign['name']?.toString() ?? 'Boost',
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                        fontWeight: FontWeight.w700,
                        fontSize: 18,
                      ),
                    ),
                    const SizedBox(height: 4),
                    Text(
                      (campaign['uploadedDestinations'] is List &&
                                  (campaign['uploadedDestinations'] as List)
                                      .isNotEmpty
                              ? (campaign['uploadedDestinations'] as List).join(
                                  ' · ',
                                )
                              : null) ??
                          listing?['title']?.toString() ??
                          (campaign['primaryTitle']?.toString().isNotEmpty ==
                                  true
                              ? campaign['primaryTitle'].toString()
                              : _listingName(
                                  campaign['primaryListingId']?.toString() ??
                                      '',
                                )),
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                  ],
                ),
              ),
              const SizedBox(width: 8),
              _status(
                state == 'ACTIVE' && start.isAfter(DateTime.now())
                    ? 'SCHEDULED'
                    : state,
              ),
            ],
          ),
          const SizedBox(height: 20),
          if (campaign['canCopyDesign'] == true)
            TextButton(
              onPressed: () => _openUpload(campaign['id'].toString()),
              child: const Text('Create a copy'),
            ),
          Text(
            '$verified of $planned verified',
            style: const TextStyle(
              fontSize: 23,
              fontWeight: FontWeight.w600,
              letterSpacing: -.5,
            ),
          ),
          const SizedBox(height: 10),
          ClipRRect(
            borderRadius: BorderRadius.circular(4),
            child: LinearProgressIndicator(
              value: planned > 0 ? (verified / planned).clamp(0, 1) : 0,
              minHeight: 5,
              color: const Color(0xFF30D158),
              backgroundColor: Theme.of(
                context,
              ).colorScheme.onSurface.withValues(alpha: .08),
            ),
          ),
          const SizedBox(height: 12),
          Text(
            '${_duration((campaign['durationMillis'] as num?)?.toInt() ?? 0)} · ${_date(start)} – ${_date(end)}',
            style: Theme.of(context).textTheme.bodySmall,
          ),
          if (state == 'DRAFT' && blocker.isEmpty) ...[
            const SizedBox(height: 8),
            Text(
              _startForecast(campaign),
              style: Theme.of(context).textTheme.bodySmall,
            ),
            if (campaign['remainingToday'] is num)
              Text(
                '${campaign['remainingToday']} TikTok ads available today',
                style: const TextStyle(color: Colors.white54, fontSize: 12),
              ),
          ],
          if (state == 'ACTIVE' && neededAccount.isNotEmpty) ...[
            const SizedBox(height: 8),
            Text(
              'Switch TikTok to $neededAccount to continue this boost.',
              style: const TextStyle(color: Colors.orangeAccent, fontSize: 13),
            ),
          ] else if (state == 'ACTIVE' && campaign['nextAdAt'] is num) ...[
            const SizedBox(height: 8),
            Text(
              (campaign['nextAdAt'] as num) <=
                      DateTime.now().millisecondsSinceEpoch
                  ? 'Ad due now'
                  : 'Next ad ${_date(DateTime.fromMillisecondsSinceEpoch((campaign['nextAdAt'] as num).toInt()).toLocal())}',
              style: const TextStyle(color: Colors.white60, fontSize: 13),
            ),
          ],
          if (failed + held + uncertain + missed > 0) ...[
            const SizedBox(height: 10),
            Text(
              [
                if (uncertain > 0) '$uncertain to check',
                if (failed > 0) '$failed couldn’t post',
                if (held > 0) '$held held',
                if (missed > 0) '$missed missed',
              ].join(' · '),
              style: const TextStyle(color: Colors.orangeAccent, fontSize: 13),
            ),
          ],
          if ((state == 'DRAFT' || state == 'PAUSED') &&
              blocker.isNotEmpty) ...[
            const SizedBox(height: 12),
            Text(
              friendlyError(
                PlatformException(code: 'PROMOTE_STATUS', message: blocker),
                fallback: 'Check the plan before starting.',
              ),
              style: TextStyle(color: Colors.orangeAccent, fontSize: 13),
            ),
          ],
          if (campaign['allocation'] case final List rows when rows.isNotEmpty)
            ExpansionTile(
              tilePadding: EdgeInsets.zero,
              title: const Text('Planned ads'),
              subtitle: rows.whereType<Map>().any((row) => row['count'] == 0)
                  ? const Text('Some selections have 0 ads')
                  : null,
              children: [
                Align(
                  alignment: AlignmentDirectional.centerStart,
                  child: Text(_allocationLines(campaign).join('\n')),
                ),
              ],
            ),
          if (receipts.isNotEmpty)
            ExpansionTile(
              tilePadding: EdgeInsets.zero,
              title: const Text(
                'Activity',
                style: TextStyle(fontSize: 14, fontWeight: FontWeight.w500),
              ),
              children: [
                ...receipts.map((receipt) {
                  final outcome = receipt['outcome']?.toString() ?? '';
                  return ListTile(
                    dense: true,
                    contentPadding: EdgeInsets.zero,
                    leading: Icon(
                      outcome == 'VERIFIED'
                          ? CupertinoIcons.check_mark_circled_solid
                          : CupertinoIcons.clock,
                      color: outcome == 'VERIFIED'
                          ? const Color(0xFF30D158)
                          : Colors.orangeAccent,
                      size: 20,
                    ),
                    title: Text(
                      'Ad ${((receipt['index'] as num?)?.toInt() ?? 0) + 1}',
                    ),
                    subtitle: Text(
                      [
                        _targetName(
                          receipt['destination']?.toString() ?? '',
                          receipt['targetId']?.toString() ?? '',
                        ),
                        if (_receiptMessage(receipt) case final String message)
                          message,
                      ].join('\n'),
                    ),
                    trailing: Text(switch (outcome) {
                      'VERIFIED' => 'Live',
                      'FAILED' => 'Couldn’t post',
                      'HELD' => 'Held',
                      'UNCERTAIN' => 'Check',
                      'MISSED' => 'Missed',
                      _ => 'Preparing',
                    }, style: Theme.of(context).textTheme.bodySmall),
                  );
                }),
                TextButton.icon(
                  onPressed: _changing.contains(id)
                      ? null
                      : () => _syncProgress(campaign),
                  icon: const Icon(CupertinoIcons.arrow_clockwise, size: 16),
                  label: const Text('Sync progress'),
                ),
              ],
            ),
          if (state == 'DRAFT' || state == 'PAUSED' || state == 'ACTIVE') ...[
            const SizedBox(height: 16),
            Row(
              children: [
                Expanded(
                  child: FilledButton(
                    onPressed: busy || (state != 'ACTIVE' && blocker.isNotEmpty)
                        ? null
                        : () => _changeStatus(
                            campaign,
                            state == 'ACTIVE' ? 'PAUSED' : 'ACTIVE',
                          ),
                    child: busy
                        ? const CupertinoActivityIndicator()
                        : Text(
                            state == 'ACTIVE'
                                ? 'Pause'
                                : state == 'PAUSED'
                                ? 'Resume'
                                : 'Start boost',
                          ),
                  ),
                ),
                const SizedBox(width: 8),
                IconButton(
                  onPressed: busy
                      ? null
                      : () => _changeStatus(campaign, 'CANCELLED'),
                  icon: const Icon(CupertinoIcons.stop_circle),
                  tooltip: 'Stop boost',
                ),
              ],
            ),
          ],
        ],
      ),
    );
  }

  String? _receiptMessage(Map receipt) {
    final outcome = receipt['outcome']?.toString();
    final detail = receipt['detail']?.toString() ?? '';
    if (outcome == 'UNCERTAIN') return 'Check the original post.';
    if (outcome == 'MISSED') return 'The posting window ended.';
    if (outcome != 'HELD' && outcome != 'FAILED') return null;
    if (detail.toLowerCase().contains('minimum account post interval'))
      return 'Held by the account’s posting interval.';
    return friendlyError(
      PlatformException(code: 'PROMOTE_RECEIPT', message: detail),
      fallback: outcome == 'HELD'
          ? 'Held by account or owner controls.'
          : 'This ad couldn’t be posted.',
    );
  }

  String _listingName(String id, {String fallback = 'Catalogue item'}) {
    for (final item in _listings) {
      if (item['id'] == id) return item['title'].toString();
    }
    return fallback;
  }

  String _targetName(String destination, String id) {
    if (destination == 'TIKTOK') return 'TikTok $id';
    return _targets
        .firstWhere(
          (target) => target['id'] == id,
          orElse: () => {'name': id},
        )['name']
        .toString();
  }

  String _startForecast(Map<String, dynamic> campaign) {
    final at = (campaign['activationStartAt'] as num?)?.toInt();
    if (at == null) return 'Posting limits are checked before starting.';
    if (at <=
        DateTime.now().add(const Duration(minutes: 1)).millisecondsSinceEpoch)
      return 'Ready to start.';
    return 'Starts ${_date(DateTime.fromMillisecondsSinceEpoch(at).toLocal())}.';
  }

  Widget _status(String value) => Container(
    padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 5),
    decoration: BoxDecoration(
      color: _statusColor(value).withValues(alpha: .12),
      borderRadius: BorderRadius.circular(30),
    ),
    child: Text(
      switch (value) {
        'ACTIVE' => 'Boosting',
        'SCHEDULED' => 'Scheduled',
        'DRAFT' => 'Draft',
        'COMPLETED' => 'Finished',
        'CANCELLED' => 'Stopped',
        _ => 'Paused',
      },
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
            style: TextStyle(
              color: Theme.of(context).colorScheme.onSurfaceVariant,
            ),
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

class _CataloguePhoto extends StatelessWidget {
  const _CataloguePhoto({this.url});
  final String? url;
  @override
  Widget build(BuildContext context) => ClipRRect(
    borderRadius: BorderRadius.circular(12),
    child: SizedBox.square(
      dimension: 56,
      child: url == null || url!.isEmpty
          ? const ColoredBox(
              color: Color(0xFF303036),
              child: Icon(CupertinoIcons.cube_box, color: Colors.white70),
            )
          : Image.network(
              url!,
              fit: BoxFit.cover,
              cacheWidth: 160,
              errorBuilder: (_, _, _) => const ColoredBox(
                color: Color(0xFF303036),
                child: Icon(CupertinoIcons.cube_box, color: Colors.white70),
              ),
            ),
    ),
  );
}

class _LoadingCard extends StatelessWidget {
  const _LoadingCard({required this.message});
  final String message;

  @override
  Widget build(BuildContext context) => Container(
    margin: const EdgeInsets.only(bottom: 12),
    padding: const EdgeInsets.all(16),
    decoration: BoxDecoration(
      color: const Color(0xFF111515),
      borderRadius: BorderRadius.circular(16),
    ),
    child: Row(
      children: [
        const SizedBox.square(
          dimension: 18,
          child: CircularProgressIndicator(strokeWidth: 2),
        ),
        const SizedBox(width: 12),
        Expanded(
          child: Text(message, style: const TextStyle(color: Colors.white70)),
        ),
      ],
    ),
  );
}

class _CampaignCatalogGate extends StatefulWidget {
  final String scope;
  const _CampaignCatalogGate({
    required this.scope,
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
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      _listings = await widget.loadCatalogue();
    } catch (error) {
      _error = friendlyError(
        error,
        fallback: 'Couldn’t load your catalogue. Try again.',
      );
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    if (_loading) {
      return Padding(
        padding: EdgeInsets.fromLTRB(
          24,
          36,
          24,
          MediaQuery.of(context).viewInsets.bottom + 36,
        ),
        child: const Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            CircularProgressIndicator(),
            SizedBox(height: 16),
            Text(
              'Loading your catalogue',
              style: TextStyle(fontWeight: FontWeight.w700, fontSize: 17),
            ),
            SizedBox(height: 6),
            Text(
              '',
              textAlign: TextAlign.center,
              style: TextStyle(color: Colors.white60),
            ),
          ],
        ),
      );
    }
    if (_error != null) {
      return Padding(
        padding: EdgeInsets.fromLTRB(
          24,
          24,
          24,
          MediaQuery.of(context).viewInsets.bottom + 24,
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            const Icon(
              Icons.cloud_off_outlined,
              size: 32,
              color: Colors.orangeAccent,
            ),
            const SizedBox(height: 10),
            const Text(
              'Couldn’t load your catalogue',
              style: TextStyle(fontWeight: FontWeight.w700, fontSize: 17),
            ),
            const SizedBox(height: 6),
            Text(
              _error!,
              textAlign: TextAlign.center,
              maxLines: 3,
              overflow: TextOverflow.ellipsis,
              style: const TextStyle(color: Colors.white60),
            ),
            const SizedBox(height: 12),
            FilledButton.icon(
              onPressed: _load,
              icon: const Icon(Icons.refresh),
              label: const Text('Try again'),
            ),
          ],
        ),
      );
    }
    final listings = _listings ?? const <Map<String, dynamic>>[];
    if (!listings.any((item) => item['imageAvailable'] == true)) {
      return Padding(
        padding: EdgeInsets.fromLTRB(
          24,
          24,
          24,
          MediaQuery.of(context).viewInsets.bottom + 24,
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            const Icon(
              Icons.image_not_supported_outlined,
              size: 32,
              color: Colors.white54,
            ),
            const SizedBox(height: 10),
            Text(
              listings.isEmpty
                  ? 'Your catalogue is empty'
                  : 'Add a photo to get started',
              style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 17),
            ),
            const SizedBox(height: 6),
            Text(
              listings.isEmpty
                  ? 'Refresh your catalogue and try again.'
                  : 'Add a usable photo to at least one product or service before creating a campaign.',
              textAlign: TextAlign.center,
              style: const TextStyle(color: Colors.white60),
            ),
            const SizedBox(height: 12),
            TextButton(
              onPressed: () => Navigator.pop(context),
              child: const Text('Close'),
            ),
          ],
        ),
      );
    }
    return _CampaignForm(
      scope: widget.scope,
      listings: listings,
      targets: widget.targets,
    );
  }
}

class _CampaignForm extends StatefulWidget {
  final String scope;
  const _CampaignForm({
    required this.scope,
    required this.listings,
    required this.targets,
  });
  final List<Map<String, dynamic>> listings;
  final List<Map<String, dynamic>> targets;

  @override
  State<_CampaignForm> createState() => _CampaignFormState();
}

class _CampaignFormState extends State<_CampaignForm> {
  final _formKey = GlobalKey<FormState>();
  final _name = TextEditingController();
  final _count = TextEditingController(text: '6');
  final _discountLabel = TextEditingController();
  final _discountAmount = TextEditingController();
  final _cta = TextEditingController();
  final _feature = TextEditingController();
  final _location = TextEditingController();
  final _contact = TextEditingController();
  String? _primaryId;
  final Set<String> _supportIds = {};
  final Set<String> _targetIds = {};
  int _durationHours = 3;
  bool _saving = false;

  @override
  void initState() {
    super.initState();
    final eligible = widget.listings
        .where((item) => item['imageAvailable'] == true)
        .toList();
    if (eligible.isNotEmpty) _primaryId = eligible.first['id']?.toString();
    _targetIds.addAll(
      widget.targets
          .where(
            (target) =>
                target['ready'] == true &&
                target['allowed'] == true &&
                target['paused'] != true,
          )
          .map((target) => target['id'].toString()),
    );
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

  String get _campaignName {
    if (_name.text.trim().isNotEmpty) return _name.text.trim();
    final name = StringBuffer();
    for (final character in '${_primaryListing['title']} boost'.characters) {
      if (name.length + character.length > 90) break;
      name.write(character);
    }
    return name.isEmpty ? 'My boost' : name.toString().trim();
  }

  Future<void> _save() async {
    if (_saving) return;
    if (!_formKey.currentState!.validate()) return;
    if (_primaryId == null) {
      _message('Choose a primary listing.');
      return;
    }
    setState(() => _saving = true);
    try {
      await AgentChannel.createPromoteCampaign({
        'scope': widget.scope,
        'name': _campaignName,
        'primaryListingId': _primaryId,
        'supportingListingIds': _supportIds.toList(),
        'targetIds': _targetIds.toList(),
        'startsAtMillis': DateTime.now().millisecondsSinceEpoch,
        'startOnActivation': true,
        'durationHours': _durationHours,
        'targetAdCount': int.parse(_count.text),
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
      });
      if (mounted) Navigator.pop(context, true);
    } catch (error) {
      _message(
        friendlyError(error, fallback: 'Couldn’t save your boost. Try again.'),
      );
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  void _message(String text) =>
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(text)));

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

  Future<void> _pickDuration() async {
    await showCupertinoModalPopup<void>(
      context: context,
      builder: (sheetContext) => CupertinoActionSheet(
        title: const Text('Duration'),
        actions: [
          for (final hours in [1, 3, 6, 12, 24, 72, 168])
            CupertinoActionSheetAction(
              onPressed: () {
                setState(() => _durationHours = hours);
                Navigator.pop(sheetContext);
              },
              child: Text(
                hours < 24
                    ? '$hours ${hours == 1 ? 'hour' : 'hours'}'
                    : '${hours ~/ 24} ${hours == 24 ? 'day' : 'days'}',
              ),
            ),
        ],
        cancelButton: CupertinoActionSheetAction(
          onPressed: () => Navigator.pop(sheetContext),
          child: const Text('Cancel'),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    backgroundColor: Theme.of(context).brightness == Brightness.dark
        ? Colors.black
        : const Color(0xFFF2F2F7),
    resizeToAvoidBottomInset: true,
    appBar: AppBar(
      backgroundColor: Colors.transparent,
      title: const Text('New boost'),
      centerTitle: true,
      leading: IconButton(
        onPressed: _saving ? null : () => Navigator.pop(context),
        icon: const Icon(CupertinoIcons.xmark),
        tooltip: 'Close',
      ),
    ),
    body: Form(
      key: _formKey,
      child: ListView(
        padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
        children: [
          _selectedListingTile(_primaryListing, onTap: _pickPrimary),
          if (_primaryListing['groupIdea'] case final Map idea)
            InsetGroup(
              title: 'Amara’s WhatsApp idea',
              children: [
                ExpansionTile(
                  title: Text(idea['idea'].toString()),
                  subtitle: Text(idea['reason'].toString()),
                  childrenPadding: const EdgeInsets.fromLTRB(16, 0, 16, 16),
                  expandedCrossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(idea['check'].toString()),
                    const SizedBox(height: 12),
                    Text(
                      'Suggested messages for repeat visits to a group',
                      style: Theme.of(context).textTheme.labelLarge,
                    ),
                    for (final angle
                        in (idea['angles'] as List).whereType<Map>())
                      ListTile(
                        contentPadding: EdgeInsets.zero,
                        title: Text(angle['opening'].toString()),
                        subtitle: Text(angle['reply'].toString()),
                      ),
                    const Text('These ideas don’t add posts or select groups.'),
                  ],
                ),
              ],
            ),
          InsetGroup(
            title: 'Plan',
            children: [
              ListTile(
                title: const Text('Duration'),
                trailing: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Text(
                      _durationHours < 24
                          ? '$_durationHours hours'
                          : '${_durationHours ~/ 24} days',
                    ),
                    const SizedBox(width: 6),
                    const Icon(CupertinoIcons.chevron_right, size: 15),
                  ],
                ),
                onTap: _pickDuration,
              ),
              Padding(
                padding: const EdgeInsets.symmetric(
                  horizontal: 16,
                  vertical: 8,
                ),
                child: TextFormField(
                  controller: _count,
                  onChanged: (_) => setState(() {}),
                  keyboardType: TextInputType.number,
                  inputFormatters: [FilteringTextInputFormatter.digitsOnly],
                  decoration: const InputDecoration(
                    labelText: 'Ads',
                    hintText: '6',
                    border: InputBorder.none,
                  ),
                  validator: (value) {
                    final count = int.tryParse(value ?? '');
                    return count == null || count < 1 || count > 100
                        ? 'Choose 1–100 ads'
                        : null;
                  },
                ),
              ),
            ],
          ),
          InsetGroup(
            title: 'Share on',
            children: [
              if (widget.targets.isEmpty)
                const ListTile(title: Text('Connect a channel in Settings')),
              if (_targetIds.length > _adCount)
                ListTile(
                  leading: const Icon(Icons.info_outline),
                  title: Text(
                    _targetIds.length > 100
                        ? 'A boost can have up to 100 ads. Select fewer destinations to reach them all.'
                        : 'Choose at least ${_targetIds.length} ads to reach every selected destination.',
                  ),
                ),
              ...widget.targets.map(_targetTile),
            ],
          ),
          const SizedBox(height: 20),
          InsetGroup(
            children: [
              ExpansionTile(
                title: const Text(
                  'Make it yours',
                  style: TextStyle(fontSize: 16),
                ),
                childrenPadding: const EdgeInsets.fromLTRB(16, 0, 16, 16),
                children: [
                  TextFormField(
                    controller: _name,
                    decoration: const InputDecoration(
                      labelText: 'Name (optional)',
                    ),
                  ),
                  const SizedBox(height: 12),
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    title: const Text('Supporting items'),
                    subtitle: _supportIds.isEmpty
                        ? null
                        : Text('${_supportIds.length} selected'),
                    trailing: const Icon(CupertinoIcons.add_circled),
                    onTap: _pickSupporting,
                  ),
                  if (_supportIds.isNotEmpty &&
                      (_targetIds.isEmpty ||
                          _adCount ~/ 4 < _supportIds.length))
                    const Text(
                      'Every fourth ad can feature one supporting item. Items with 0 ads are left out.',
                    ),
                  if (_supportIds.isNotEmpty)
                    Wrap(
                      spacing: 6,
                      children: widget.listings
                          .where(
                            (item) =>
                                _supportIds.contains(item['id']?.toString()),
                          )
                          .map(
                            (item) => InputChip(
                              label: Text(
                                "${_adLabel(_supportCount(item['id'].toString()))} · ${item['title']}",
                                overflow: TextOverflow.ellipsis,
                              ),
                              onDeleted: () => setState(
                                () => _supportIds.remove(item['id'].toString()),
                              ),
                            ),
                          )
                          .toList(),
                    ),
                  TextFormField(
                    controller: _discountLabel,
                    decoration: const InputDecoration(
                      labelText: 'Offer',
                      hintText: 'Weekend offer',
                    ),
                  ),
                  TextFormField(
                    controller: _discountAmount,
                    decoration: const InputDecoration(
                      labelText: 'Amount',
                      hintText: '10% off',
                    ),
                  ),
                  TextFormField(
                    controller: _cta,
                    maxLength: 100,
                    decoration: const InputDecoration(
                      labelText: 'Call to action',
                      hintText: 'Message us to order',
                    ),
                  ),
                  TextFormField(
                    controller: _feature,
                    maxLength: 180,
                    decoration: const InputDecoration(labelText: 'Highlight'),
                  ),
                  TextFormField(
                    controller: _location,
                    maxLength: 100,
                    decoration: const InputDecoration(labelText: 'Location'),
                  ),
                  TextFormField(
                    controller: _contact,
                    maxLength: 32,
                    decoration: const InputDecoration(labelText: 'WhatsApp'),
                  ),
                ],
              ),
            ],
          ),
        ],
      ),
    ),
    bottomNavigationBar: SafeArea(
      top: false,
      child: Padding(
        padding: const EdgeInsets.fromLTRB(16, 10, 16, 12),
        child: FilledButton(
          onPressed: _saving ? null : _save,
          child: Padding(
            padding: const EdgeInsets.symmetric(vertical: 4),
            child: _saving
                ? const CupertinoActivityIndicator()
                : const Text('Create boost'),
          ),
        ),
      ),
    ),
  );

  int get _adCount => (int.tryParse(_count.text) ?? 0).clamp(0, 100);

  int _visits(List<String> ids, String id, int slots) {
    final index = ids.indexOf(id);
    return index < 0
        ? 0
        : slots ~/ ids.length + (index < slots % ids.length ? 1 : 0);
  }

  int _supportCount(String id) =>
      _targetIds.isEmpty ? 0 : _visits(_supportIds.toList(), id, _adCount ~/ 4);

  Widget _targetTile(Map<String, dynamic> target) {
    final ready =
        target['ready'] == true &&
        target['allowed'] == true &&
        target['paused'] != true;
    final id = target['id'].toString();
    // Android preserves group selection order and appends TikTok last.
    final ordered = [
      ..._targetIds.where((v) => v != 'tiktok'),
      if (_targetIds.contains('tiktok')) 'tiktok',
    ];
    final count = _visits(ordered, id, _adCount);
    return ListTile(
      title: Text(target['name']?.toString() ?? 'Channel'),
      subtitle: Text(
        ready
            ? _targetIds.contains(id)
                  ? '${_adLabel(count)} · ${target['intervalMinutes']} min minimum gap'
                  : '${target['intervalMinutes']} min minimum gap'
            : target['paused'] == true
            ? 'Paused'
            : 'Check in Settings',
      ),
      trailing: CupertinoSwitch(
        value: ready && _targetIds.contains(id),
        onChanged: ready
            ? (selected) => setState(
                () => selected ? _targetIds.add(id) : _targetIds.remove(id),
              )
            : null,
      ),
    );
  }

  Widget _selectedListingTile(
    Map<String, dynamic> item, {
    required VoidCallback onTap,
  }) {
    final type = item['type']?.toString().toUpperCase() == 'SERVICE'
        ? 'Service'
        : 'Product';
    final description = _plainListingDescription(item['description']);
    return Material(
      color: Theme.of(context).brightness == Brightness.dark
          ? const Color(0xFF1C1C1E)
          : Colors.white,
      borderRadius: BorderRadius.circular(14),
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(14),
        child: Container(
          padding: const EdgeInsets.all(13),
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(14),
            border: Border.all(
              color: Theme.of(
                context,
              ).colorScheme.onSurface.withValues(alpha: .08),
            ),
          ),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              _CataloguePhoto(url: item['imageUrl']?.toString()),
              const SizedBox(width: 11),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      item['title']?.toString() ?? 'Catalogue item',
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(fontWeight: FontWeight.w700),
                    ),
                    const SizedBox(height: 4),
                    Text(
                      '$type · ${_priceLabel(item['priceUgx'])}',
                      style: const TextStyle(
                        color: Color(0xFF65E6C4),
                        fontSize: 12,
                      ),
                    ),
                    if (description.isNotEmpty) ...[
                      const SizedBox(height: 4),
                      Text(
                        description,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(
                          color: Colors.white60,
                          fontSize: 12,
                        ),
                      ),
                    ],
                  ],
                ),
              ),
              const SizedBox(width: 7),
              const Icon(Icons.search, color: Colors.white60),
            ],
          ),
        ),
      ),
    );
  }
}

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
    _entries = widget.listings
        .map(_PromoteListingEntry.new)
        .toList(growable: false);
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
      return suggestions
          .take(30)
          .map((entry) => _PromoteSearchResult(entry, 0))
          .toList(growable: false);
    }

    final tokens = query
        .split(' ')
        .where((token) => token.isNotEmpty)
        .toList(growable: false);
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
    final selected = _entries
        .where((entry) => _selected.contains(entry.listing['id']?.toString()))
        .map((entry) => entry.listing)
        .toList(growable: false);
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
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            TextField(
              controller: _search,
              autofocus: true,
              onChanged: _searchChanged,
              textInputAction: TextInputAction.search,
              decoration: InputDecoration(
                hintText: 'Search a product, brand, model, or service',
                prefixIcon: const Icon(Icons.search),
                suffixIcon: _search.text.isEmpty
                    ? null
                    : IconButton(
                        tooltip: 'Clear search',
                        onPressed: () {
                          _searchTimer?.cancel();
                          _search.clear();
                          setState(() {});
                        },
                        icon: const Icon(Icons.close),
                      ),
                border: const OutlineInputBorder(),
              ),
            ),
            const SizedBox(height: 10),
            Wrap(
              spacing: 7,
              children: [
                _filterChip('ALL', 'All ${widget.listings.length}'),
                _filterChip('PRODUCT', 'Products $_productCount'),
                _filterChip('SERVICE', 'Services $_serviceCount'),
              ],
            ),
            const SizedBox(height: 7),
            Text(
              query.isEmpty
                  ? '${_entries.any((entry) => entry.viewCount > 0) ? 'Most viewed' : 'Suggested items'} · ${results.length} shown · $_photoCount with usable photos'
                  : '${results.length} ranked matches · $_photoCount with usable photos in the catalogue',
              style: const TextStyle(color: Colors.white54, fontSize: 12),
            ),
            const SizedBox(height: 4),
            Expanded(
              child: results.isEmpty
                  ? const Center(
                      child: Text(
                        'No matching catalogue items. Try another search.',
                        textAlign: TextAlign.center,
                        style: TextStyle(color: Colors.white60),
                      ),
                    )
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
                        final description = _plainListingDescription(
                          item['description'],
                        );
                        final category = entry.category.isEmpty
                            ? ''
                            : ' · ${entry.category}';
                        final views = entry.viewCount > 0
                            ? ' · ${entry.viewCount} views'
                            : '';
                        final detail =
                            '$type$category · ${_price(item['priceUgx'])}$views${hasPhoto ? '' : ' · Needs a usable photo'}${description.isEmpty ? '' : ' · $description'}';
                        return ListTile(
                          key: ValueKey('promote-listing-$id'),
                          contentPadding: const EdgeInsets.symmetric(
                            horizontal: 3,
                            vertical: 3,
                          ),
                          leading: _CataloguePhoto(
                            url: item['imageUrl']?.toString(),
                          ),
                          enabled: hasPhoto,
                          title: Text(
                            item['title']?.toString() ?? 'Catalogue item',
                            maxLines: 2,
                            overflow: TextOverflow.ellipsis,
                          ),
                          subtitle: Text(
                            detail,
                            maxLines: 2,
                            overflow: TextOverflow.ellipsis,
                            style: const TextStyle(
                              color: Colors.white60,
                              fontSize: 12,
                            ),
                          ),
                          trailing: !hasPhoto
                              ? const Icon(
                                  Icons.image_not_supported_outlined,
                                  color: Colors.white38,
                                )
                              : widget.multiSelect
                              ? Checkbox(
                                  value: selected,
                                  onChanged: (_) => _toggle(id),
                                )
                              : selected
                              ? const Icon(
                                  Icons.check_circle,
                                  color: Color(0xFF65E6C4),
                                )
                              : const Icon(Icons.chevron_right),
                          onTap: !hasPhoto
                              ? null
                              : () {
                                  if (widget.multiSelect) {
                                    _toggle(id);
                                  } else {
                                    Navigator.pop(
                                      context,
                                      <Map<String, dynamic>>[item],
                                    );
                                  }
                                },
                        );
                      },
                    ),
            ),
          ],
        ),
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: const Text('Cancel'),
        ),
        if (widget.multiSelect)
          FilledButton(
            onPressed: _finish,
            child: Text('Use selected (${_selected.length})'),
          ),
      ],
    );
  }

  Widget _filterChip(String value, String label) => ChoiceChip(
    label: Text(label),
    selected: _kind == value,
    onSelected: (_) => setState(() => _kind = value),
  );

  void _toggle(String id) => setState(
    () => _selected.contains(id) ? _selected.remove(id) : _selected.add(id),
  );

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
      viewCount = listing['viewCount'] is num
          ? (listing['viewCount'] as num).toInt()
          : 0,
      normalizedTitle = _normalizeListingQuery(
        listing['title']?.toString() ?? '',
      ),
      normalizedCategory = _normalizeListingQuery(
        listing['category']?.toString() ?? '',
      ),
      normalizedDescription = _normalizeListingQuery(
        _plainListingDescription(listing['description']),
      ),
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
  late final List<String> _descriptionWords = _listingWords(
    normalizedDescription,
  );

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
      } else if (_categoryWords.any(
        (word) => word == token || word.startsWith(token),
      )) {
        matched++;
        score += 1200;
      } else if (_descriptionWords.any(
        (word) => word == token || word.startsWith(token),
      )) {
        matched++;
        score += 500;
      } else if (token.length >= 4 &&
          _titleWords.any((word) => _isCloseSpelling(token, word))) {
        matched++;
        score += 2400;
        if (_titleWords.isNotEmpty &&
            _isCloseSpelling(token, _titleWords.first)) {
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
    '&nbsp;': ' ',
    '&#160;': ' ',
    '&amp;': '&',
    '&lt;': '<',
    '&gt;': '>',
    '&quot;': '"',
    '&#39;': String.fromCharCode(39),
    '&#x27;': String.fromCharCode(39),
  };
  for (final entry in entities.entries) {
    text = text.replaceAll(
      RegExp(entry.key, caseSensitive: false),
      entry.value,
    );
  }
  return text.replaceAll(RegExp(r'\s+'), ' ').trim();
}

String _normalizeListingQuery(String value) => value
    .toLowerCase()
    .replaceAll(RegExp(r'[^a-z0-9]+'), ' ')
    .trim()
    .replaceAll(RegExp(r'\s+'), ' ');

List<String> _listingWords(String value) =>
    value.split(' ').where((word) => word.isNotEmpty).toList(growable: false);

bool _isCloseSpelling(String query, String candidate) {
  final maxDistance = query.length >= 6 ? 2 : 1;
  if ((query.length - candidate.length).abs() > maxDistance) return false;
  var previous = List<int>.generate(candidate.length + 1, (index) => index);
  for (var row = 1; row <= query.length; row++) {
    final current = List<int>.filled(candidate.length + 1, row);
    var rowMinimum = current[0];
    for (var column = 1; column <= candidate.length; column++) {
      final substitutionCost =
          query.codeUnitAt(row - 1) == candidate.codeUnitAt(column - 1) ? 0 : 1;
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
