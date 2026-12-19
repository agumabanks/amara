import '../../widgets/inset_settings.dart';
import 'manager_updates_section.dart';
import 'ad_studio_screen.dart';
import 'whatsapp_ai_screen.dart';
import 'dart:async';
import 'package:flutter/services.dart';
import 'whatsapp_groups_screen.dart';
import 'daily_posting_screen.dart';
import 'business_setup_screen.dart';
import 'publication_evidence_card.dart';

import 'package:flutter/material.dart';
import 'package:flutter/cupertino.dart';
import '../../widgets/friendly_error.dart';
import '../../bridge/agent_channel.dart';
import '../../widgets/whatsapp_reply_health_card.dart';
import '../../widgets/youtube_policy_review_tile.dart';
import '../../widgets/whatsapp_session_review_tile.dart';
import '../commercial/commercial_screen.dart';
import '../contacts/contact_permissions_screen.dart';
import '../permissions/phone_access_screen.dart';

class SettingsScreen extends StatefulWidget {
  const SettingsScreen({super.key, this.active = true});
  final bool active;

  @override
  State<SettingsScreen> createState() => _SettingsScreenState();
}

class _SettingsScreenState extends State<SettingsScreen>
    with WidgetsBindingObserver {
  Map<String, dynamic> _settings = const {};
  bool _loading = true;
  bool _refreshing = false;
  bool _loadFailed = false;
  bool _detailsRefreshing = false;
  bool _detailsFailed = false;
  bool _youtubeStatusRefreshing = false;
  bool _youtubeStatusUnavailable = false;
  bool _startingFreshStatus = false;
  int? _statusDeliveryHolds;
  bool _statusRecoveryOpen = false;
  int _managerRefreshGeneration = 0;
  DateTime? _lastDetailsAt;
  String _category = 'All';
  String? _panel;
  String _search = '';
  final _sliderDrafts = <String, double>{};
  String? _draggingSlider;
  final _searchController = TextEditingController();
  final _scrollController = ScrollController();
  bool _shows(String category) => _category == category;
  bool _matchesPanel(String title) => _panel == null || _panel == title;

  void _openSection(String category, String panel) {
    setState(() {
      _category = category;
      _panel = panel;
    });
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (_scrollController.hasClients) _scrollController.jumpTo(0);
    });
  }

  void _backToIndex() => setState(() {
    _category = 'All';
    _panel = null;
  });

  bool _checkingUpdate = false;
  Map<String, dynamic> _update = const {};
  Timer? _refreshTimer;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _loadSettings();
    _checkAppUpdate();
    _refreshTimer = Timer.periodic(
      const Duration(seconds: 15),
      (_) => _loadSettings(refreshDetails: false),
    );
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      _loadSettings(refreshDetails: false);
      if (_statusRecoveryOpen) unawaited(_loadWhatsAppStatusRecovery());
    }
  }

  @override
  void didUpdateWidget(covariant SettingsScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.active && !oldWidget.active) {
      _loadSettings(refreshDetails: false);
      _checkAppUpdate();
    }
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _refreshTimer?.cancel();
    _searchController.dispose();
    _scrollController.dispose();
    super.dispose();
  }

  Future<void> _loadSettings({bool refreshDetails = true}) async {
    if (!widget.active ||
        !mounted ||
        _refreshing ||
        (WidgetsBinding.instance.lifecycleState != null &&
            WidgetsBinding.instance.lifecycleState !=
                AppLifecycleState.resumed)) {
      return;
    }
    setState(() => _refreshing = true);
    try {
      final settings = await AgentChannel.amaraSettings(
        summaryOnly: true,
      ).timeout(const Duration(seconds: 10));
      if (mounted) {
        setState(() {
          _settings = {..._settings, ...settings};
          _managerRefreshGeneration++;
          _sliderDrafts.removeWhere((key, _) => key != _draggingSlider);
          _loading = false;
          _loadFailed = false;
        });
        unawaited(_loadYouTubeStatus());
        unawaited(_loadDetails(force: refreshDetails));
      }
    } catch (_) {
      if (mounted) {
        setState(() {
          _loading = false;
          _loadFailed = true;
        });
      }
    } finally {
      if (mounted) setState(() => _refreshing = false);
    }
  }

  Future<void> _loadDetails({required bool force}) async {
    if (!mounted || !widget.active || _detailsRefreshing) return;
    if (!force &&
        _lastDetailsAt != null &&
        DateTime.now().difference(_lastDetailsAt!) <
            const Duration(minutes: 1)) {
      return;
    }
    _lastDetailsAt = DateTime.now();
    setState(() {
      _detailsRefreshing = true;
      _detailsFailed = false;
    });
    try {
      const detailKeys = {
        'publicationEvidence',
        'moduleStats',
        'tiktokCommentInbox',
        'sokoPinStored',
        'terminalShop',
      };
      var unavailable = false;
      await Future.wait(
        detailKeys.map((key) async {
          try {
            final details = await AgentChannel.amaraSettings(
              detailsOnly: true,
              detailKeys: [key],
            ).timeout(const Duration(seconds: 10));
            if (mounted)
              setState(() {
                // A detail read cannot reinstate old owner preferences.
                _settings = {
                  ..._settings,
                  ...Map.fromEntries(
                    details.entries.where(
                      (entry) => detailKeys.contains(entry.key),
                    ),
                  ),
                };
              });
          } catch (_) {
            unavailable = true;
          }
        }),
      );
      if (mounted) setState(() => _detailsFailed = unavailable);
    } catch (_) {
      if (mounted) setState(() => _detailsFailed = true);
    } finally {
      if (mounted) setState(() => _detailsRefreshing = false);
    }
  }

  Future<void> _loadWhatsAppStatusRecovery() async {
    int? holds;
    try {
      holds = await const MethodChannel(
        'com.sanaa.agent/core',
      ).invokeMethod<int>('whatsAppStatusDeliveryHolds');
    } on PlatformException {
      holds = null;
    }
    if (mounted) setState(() => _statusDeliveryHolds = holds);
  }

  Future<void> _startFreshWhatsAppStatus() async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('Start a fresh WhatsApp Status campaign?'),
        content: const Text(
          'Earlier delivery stays marked unknown. Amara will prepare a new ad and check its delivery in WhatsApp.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialogContext, false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(dialogContext, true),
            child: const Text('Start fresh ads'),
          ),
        ],
      ),
    );
    if (confirmed != true || !mounted || _startingFreshStatus) return;
    setState(() => _startingFreshStatus = true);
    var queued = false;
    try {
      queued =
          await const MethodChannel('com.sanaa.agent/core').invokeMethod<bool>(
            'startFreshWhatsappStatus',
            {'acknowledgeUnknown': true},
          ) ==
          true;
    } on PlatformException {
      queued = false;
    } finally {
      if (mounted) setState(() => _startingFreshStatus = false);
    }
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: Text(
          queued
              ? 'Fresh Status campaign queued.'
              : 'Couldn’t queue Status recovery.',
        ),
      ),
    );
    if (queued) await _loadWhatsAppStatusRecovery();
  }

  Future<void> _loadYouTubeStatus() async {
    if (!mounted || !widget.active || _youtubeStatusRefreshing) return;
    _youtubeStatusRefreshing = true;
    try {
      final response = await AgentChannel.youtubeManagement().timeout(
        const Duration(seconds: 10),
      );
      final management = response['youtubeManagement'];
      final queue = response['youtubeQueue'];
      if (mounted) {
        setState(() {
          _youtubeStatusUnavailable = management is! Map;
          _settings = {
            ..._settings,
            'youtubeManagement': management,
            'youtubeQueue': queue,
          };
        });
      }
    } catch (_) {
      if (mounted) setState(() => _youtubeStatusUnavailable = true);
    } finally {
      _youtubeStatusRefreshing = false;
    }
  }

  Future<void> _checkAppUpdate() async {
    if (_checkingUpdate ||
        !mounted ||
        !widget.active ||
        (WidgetsBinding.instance.lifecycleState != null &&
            WidgetsBinding.instance.lifecycleState !=
                AppLifecycleState.resumed))
      return;
    setState(() => _checkingUpdate = true);
    try {
      final result = await AgentChannel.checkAppUpdate();
      if (mounted) setState(() => _update = result);
    } catch (e) {
      if (mounted) {
        setState(() => _update = {'status': 'unavailable', 'message': '$e'});
      }
    } finally {
      if (mounted) setState(() => _checkingUpdate = false);
    }
  }

  Future<void> _youtubeAction(String method) async {
    final messenger = ScaffoldMessenger.of(context);
    try {
      final message = await const MethodChannel(
        'com.sanaa.agent/core',
      ).invokeMethod<String>(method);
      if (!mounted) return;
      if (message != null)
        messenger.showSnackBar(SnackBar(content: Text(message)));
      await _loadSettings();
    } on PlatformException catch (error) {
      if (mounted)
        messenger.showSnackBar(
          SnackBar(
            content: Text(error.message ?? 'Could not check YouTube Shorts'),
          ),
        );
    }
  }

  Widget _youtubeReadiness() {
    final data = _settings['youtubeManagement'];
    final channel = _settings['youtubeChannel'] as String? ?? '';
    final ready = data is Map && data['channel'] == channel;
    final state = ready ? data : const <String, dynamic>{};
    final expires = (state['reviewExpiresAt'] as num?)?.toInt() ?? 0;
    final verified = (state['lastVerifiedAt'] as num?)?.toInt() ?? 0;
    final preparation = state['lastPreparation'] as String? ?? '';
    String date(int milliseconds) => MaterialLocalizations.of(
      context,
    ).formatShortDate(DateTime.fromMillisecondsSinceEpoch(milliseconds));
    final headline = _settings['youtubeEnabled'] != true
        ? 'Shorts posting is off'
        : state['appInstalled'] == false
        ? 'Install YouTube and sign in'
        : channel.isEmpty
        ? 'Choose the destination channel'
        : state['restricted'] == true
        ? 'YouTube reported an upload restriction'
        : _settings['youtubePolicyState'] != 'OWNER_REVIEWED'
        ? 'Upload eligibility needs your review'
        : !ready || _youtubeStatusUnavailable
        ? 'Check YouTube status'
        : state['uploadHeld'] == true
        ? 'An earlier upload needs verification'
        : state['artworkPaused'] == true
        ? 'Posting is paused for artwork review'
        : _settings['youtubeAudioCleared'] != true
        ? 'Confirm soundtrack permission'
        : 'Waiting for the next eligible Short';
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 12, 16, 0),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(headline, style: Theme.of(context).textTheme.titleMedium),
              TextButton.icon(
                onPressed: () async {
                  await _loadSettings();
                },
                icon: const Icon(Icons.refresh),
                label: const Text('Refresh YouTube status'),
              ),
            ],
          ),
        ),
        if (expires > 0)
          ListTile(
            title: const Text('Eligibility reviewed'),
            subtitle: Text(
              'Review expires ${date(expires)} at ${TimeOfDay.fromDateTime(DateTime.fromMillisecondsSinceEpoch(expires)).format(context)}.',
            ),
          ),
        if (state['uploadHeld'] == true)
          ListTile(
            title: const Text('An earlier upload needs verification'),
            subtitle: Text(
              'Check the content list for $channel in YouTube Studio, or ask Amara to check its saved receipt.',
            ),
            onTap: () => _youtubeAction('checkYouTubeReceipts'),
          ),
        ListTile(
          title: const Text('Last verified upload on this phone'),
          subtitle: Text(
            _youtubeStatusUnavailable
                ? 'Status unavailable. Refresh YouTube status to try again.'
                : !ready
                ? 'Checking upload history…'
                : verified > 0
                ? date(verified)
                : 'No verified upload recorded for this channel',
          ),
        ),
        if (preparation.isNotEmpty)
          ListTile(
            title: const Text('Last preparation check'),
            subtitle: Text(preparation),
          ),
      ],
    );
  }

  Future<void> _setYouTubeChannel() async {
    final input = TextEditingController(
      text: _settings['youtubeChannel'] as String? ?? '',
    );
    final value = await showDialog<String>(
      context: context,
      builder: (dialog) => AlertDialog(
        title: const Text('YouTube channel'),
        content: TextField(
          controller: input,
          decoration: const InputDecoration(labelText: '@channel'),
          autocorrect: false,
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialog),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(dialog, input.text.trim()),
            child: const Text('Save'),
          ),
        ],
      ),
    );
    if (value != null && mounted) await _updateSetting('youtubeChannel', value);
    input.dispose();
  }

  Future<void> _setYouTubeTimezone() async {
    final input = TextEditingController(
      text: _settings['youtubeTimezone'] as String? ?? '',
    );
    final value = await showDialog<String>(
      context: context,
      builder: (dialog) => AlertDialog(
        title: const Text('YouTube posting time zone'),
        content: TextField(
          controller: input,
          decoration: const InputDecoration(
            labelText: 'IANA time zone',
            hintText: 'Africa/Kampala',
          ),
          autocorrect: false,
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialog),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(dialog, input.text.trim()),
            child: const Text('Save'),
          ),
        ],
      ),
    );
    if (value != null && mounted) {
      await _updateSetting('youtubeTimezone', value);
    }
    input.dispose();
  }

  Widget _moduleStats(String module) {
    final all = _settings['moduleStats'] as Map? ?? {};
    if (all[module] is! Map) {
      return ListTile(
        title: Text('$module activity'),
        subtitle: Text(
          _detailsRefreshing
              ? 'Loading recent activity…'
              : 'Activity unavailable. Refresh to try again.',
        ),
      );
    }
    final stats = all[module] as Map? ?? {};
    final recent = (stats['recent'] as List? ?? []).whereType<Map>();
    return ExpansionTile(
      title: Text('$module activity'),
      subtitle: const Text('Last 24 hours'),
      children: [
        ListTile(
          title: Text(
            '${stats['completed'] ?? 0} tasks completed · ${stats['failed'] ?? 0} failed',
          ),
          subtitle: Text(
            '${stats['attempts'] ?? 0} recorded attempts · ${stats['held'] ?? 0} held · ${stats['skipped'] ?? 0} skipped · ${stats['partial'] ?? 0} partial\n${stats['verified'] ?? 0} verified external actions · ${stats['uncertain'] ?? 0} uncertain',
          ),
        ),
        if (recent.isEmpty)
          const ListTile(
            title: Text('No recorded task outcomes in this window'),
          ),
        for (final row in recent)
          ListTile(
            title: Text('${row['kind']} · ${row['status']}'),
            subtitle: Text('${row['detail'] ?? ''}'),
          ),
      ],
    );
  }

  Future<void> _pairDevice() async {
    final deviceId = await AgentChannel.pairingDeviceId();
    if (!mounted) return;
    final controller = TextEditingController();
    final code = await showDialog<String>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('Connect to Cards admin'),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            SelectableText('Device ID: $deviceId'),
            const SizedBox(height: 12),
            const Text(
              'In Cards → Devices, select this exact device and generate a pairing code. Your memories stay on this account.',
            ),
            TextField(
              controller: controller,
              autofocus: true,
              autocorrect: false,
              enableSuggestions: false,
              maxLength: 24,
              decoration: const InputDecoration(labelText: 'Pairing code'),
            ),
          ],
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialogContext),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () =>
                Navigator.pop(dialogContext, controller.text.trim()),
            child: const Text('Connect'),
          ),
        ],
      ),
    );
    await Future<void>.delayed(const Duration(milliseconds: 300));
    controller.dispose();
    if (code == null || code.isEmpty || !mounted) return;
    try {
      final synced = await AgentChannel.pairDevice(code);
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text(
              synced
                  ? 'Connected to Cards. Device settings synced.'
                  : 'Connected to Cards. Settings will retry on the next sync.',
            ),
          ),
        );
      }
    } on PlatformException catch (error) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text(
              error.message ??
                  'Could not connect. Check the device and pairing code.',
            ),
          ),
        );
      }
    }
  }

  Future<void> _updateSetting(String key, dynamic value) async {
    try {
      final saved = await AgentChannel.setAmaraSetting(key, value);
      if (!saved) throw const FormatException('Setting was rejected');
      await _loadSettings();
    } catch (error) {
      if (mounted) setState(() => _sliderDrafts.clear());
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text(
              friendlyError(
                error,
                fallback: 'Couldn’t save. Check the value and try again.',
              ),
            ),
          ),
        );
      }
    }
  }

  Future<void> _setPublicAdWhatsApp({bool manager = false}) async {
    final key = manager ? 'managerWhatsApp' : 'publicAdWhatsApp';
    final controller = TextEditingController(
      text: _settings[key] as String? ?? '',
    );
    final value = await showDialog<String>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(manager ? 'Manager WhatsApp' : 'Public ad WhatsApp'),
        content: TextField(
          controller: controller,
          keyboardType: TextInputType.phone,
          decoration: InputDecoration(
            labelText: 'WhatsApp number',
            helperText: manager
                ? 'Receives inquiries and order updates. Blank disables reports.'
                : 'Shown publicly on ads. Blank uses the item page.',
          ),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context),
            child: const Text('Cancel'),
          ),
          TextButton(
            onPressed: () {
              final raw = controller.text.trim();
              if (raw.isNotEmpty &&
                  !RegExp(r'^\+?[0-9 ()-]{8,22}$').hasMatch(raw)) {
                return;
              }
              Navigator.pop(context, raw);
            },
            child: const Text('Save'),
          ),
        ],
      ),
    );
    if (value != null && mounted) {
      try {
        final saved = await AgentChannel.setAmaraSetting(key, value);
        if (!saved) throw const FormatException('Invalid WhatsApp number');
        await _loadSettings();
      } catch (_) {
        if (mounted) {
          ScaffoldMessenger.of(context).showSnackBar(
            const SnackBar(
              content: Text('Could not save the WhatsApp number.'),
            ),
          );
        }
      }
    }
  }

  Future<void> _setVisionModel() async {
    final controller = TextEditingController(
      text: _settings['groqVisionModel']?.toString() ?? '',
    );
    final model = await showDialog<String>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('Groq vision model'),
        content: TextField(
          controller: controller,
          autocorrect: false,
          decoration: InputDecoration(
            labelText: 'Model ID',
            hintText: 'qwen/qwen3.6-27b',
            helperText: 'Use a vision model available to your Groq account.',
          ),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialogContext),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () =>
                Navigator.pop(dialogContext, controller.text.trim()),
            child: const Text('Save'),
          ),
        ],
      ),
    );
    controller.dispose();
    if (model != null && mounted) {
      await _updateSetting('groqVisionModel', model);
    }
  }

  Future<void> _setSokoPin() async {
    final controller = TextEditingController();
    String? error;
    await showDialog<void>(
      context: context,
      builder: (dialogContext) => StatefulBuilder(
        builder: (context, setDialogState) => AlertDialog(
          title: const Text('Soko Terminal PIN'),
          content: TextField(
            controller: controller,
            obscureText: true,
            enableSuggestions: false,
            autocorrect: false,
            keyboardType: TextInputType.number,
            maxLength: 12,
            decoration: InputDecoration(
              labelText: 'Enter Terminal PIN',
              helperText:
                  'Encrypted on this phone. Saving allows a new login attempt after a local PIN lockout.',
              errorText: error,
            ),
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(dialogContext),
              child: const Text('Cancel'),
            ),
            FilledButton(
              onPressed: () async {
                if (!RegExp(r'^[0-9]{4,12}$').hasMatch(controller.text)) {
                  setDialogState(() => error = 'Enter 4–12 digits');
                  return;
                }
                try {
                  final saved = await AgentChannel.storeSokoPin(
                    controller.text,
                  );
                  if (!dialogContext.mounted) return;
                  if (saved) {
                    controller.clear();
                    Navigator.pop(dialogContext);
                  } else {
                    setDialogState(
                      () => error = 'PIN was not saved. Try again.',
                    );
                  }
                } catch (_) {
                  if (dialogContext.mounted) {
                    setDialogState(
                      () => error = 'PIN was not saved. Try again.',
                    );
                  }
                }
              },
              child: const Text('Save PIN'),
            ),
          ],
        ),
      ),
    );
    controller.clear();
    // Dispose after the dialog's closing animation releases its text field.
    await Future<void>.delayed(const Duration(milliseconds: 300));
    controller.dispose();
    if (mounted) _loadSettings();
  }

  @override
  Widget build(BuildContext context) {
    return PopScope(
      canPop: _category == 'All',
      onPopInvokedWithResult: (didPop, result) {
        if (!didPop) _backToIndex();
      },
      child: Scaffold(
        backgroundColor: Theme.of(context).brightness == Brightness.dark
            ? const Color(0xFF000000)
            : const Color(0xFFF2F2F7),
        appBar: AppBar(
          leading: _category == 'All'
              ? null
              : IconButton(
                  tooltip: 'Back to settings',
                  onPressed: _backToIndex,
                  icon: const Icon(Icons.arrow_back_ios_new, size: 20),
                ),
          backgroundColor: Colors.transparent,
          toolbarHeight: 76,
          title: Text(
            _category == 'All' ? 'Settings' : (_panel ?? _category),
            style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 24),
          ),
          actions: [
            IconButton(
              tooltip: 'Your business information',
              icon: const Icon(Icons.storefront_outlined),
              onPressed: () => Navigator.of(context).push(
                MaterialPageRoute<void>(
                  builder: (_) => const BusinessSetupScreen(),
                ),
              ),
            ),
            IconButton(
              onPressed: _refreshing ? null : _loadSettings,
              tooltip: 'Refresh settings',
              icon: _refreshing
                  ? const CupertinoActivityIndicator()
                  : const Icon(CupertinoIcons.arrow_clockwise),
            ),
          ],
        ),
        body: _loading
            ? const Center(child: CupertinoActivityIndicator())
            : _loadFailed && _settings.isEmpty
            ? Center(
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    const Text('Could not load settings.'),
                    TextButton(
                      onPressed: _loadSettings,
                      child: const Text('Retry'),
                    ),
                  ],
                ),
              )
            : _category == 'All'
            ? _settingsIndex()
            : ListView(
                controller: _scrollController,
                padding: const EdgeInsets.fromLTRB(18, 4, 18, 40),
                children: [
                  if (_shows('Business & system'))
                    SizedBox(
                      height: 64 * MediaQuery.textScalerOf(context).scale(1),
                      child: _detailsRefreshing
                          ? const ListTile(title: Text('Refreshing activity…'))
                          : _detailsFailed
                          ? const ListTile(
                              title: Text('Activity details unavailable'),
                              subtitle: Text(
                                'Settings remain available. Tap refresh to try again.',
                              ),
                            )
                          : const ListTile(
                              title: Text('Activity refresh finished'),
                            ),
                    ),
                  if (_shows('Publishing') && _matchesPanel('Posting plan'))
                    _buildSectionHeader('Posting plan'),
                  if (_shows('Publishing') && _matchesPanel('Posting plan'))
                    Card(
                      child: Column(
                        children: [
                          ListTile(
                            title: const Text('TikTok · posts per day'),
                            subtitle: const Text(
                              'Choose your count. Amara plans varied times.',
                            ),
                            trailing: const Icon(Icons.chevron_right),
                            onTap: () => Navigator.of(context).push(
                              MaterialPageRoute(
                                builder: (_) => const DailyPostingScreen(
                                  platform: 'tiktok',
                                ),
                              ),
                            ),
                          ),
                          ListTile(
                            title: const Text('YouTube · posts per day'),
                            subtitle: const Text(
                              'Daily plan, quiet hours and safety limits.',
                            ),
                            trailing: const Icon(Icons.chevron_right),
                            onTap: () => Navigator.of(context).push(
                              MaterialPageRoute(
                                builder: (_) => const DailyPostingScreen(
                                  platform: 'youtube',
                                ),
                              ),
                            ),
                          ),
                        ],
                      ),
                    ),
                  if (_shows('Business & system') &&
                      _matchesPanel('Device & business'))
                    _buildSectionHeader('Device & business'),
                  if (_shows('Business & system') &&
                      _matchesPanel('Device & business'))
                    Card(
                      child: Padding(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 16,
                          vertical: 4,
                        ),
                        child: Column(
                          children: [
                            SwitchListTile(
                              contentPadding: EdgeInsets.zero,
                              secondary: const Icon(
                                Icons.power_settings_new_rounded,
                              ),
                              title: Text(
                                _settings['amaraOn'] == false
                                    ? 'Amara is off'
                                    : 'Amara is on',
                              ),
                              subtitle: const Text(
                                'Pause new work when off. Actions already sent may still finish.',
                              ),
                              value: _settings['amaraOn'] != false,
                              onChanged: (value) =>
                                  _updateSetting('amaraOn', value),
                            ),
                            ListTile(
                              contentPadding: EdgeInsets.zero,
                              leading: const Icon(
                                CupertinoIcons.device_phone_portrait,
                              ),
                              title: const Text('Phone access'),
                              subtitle: const Text(
                                'Screen lock and permissions',
                              ),
                              trailing: const Icon(
                                CupertinoIcons.chevron_right,
                                size: 16,
                              ),
                              onTap: () => Navigator.of(context).push(
                                MaterialPageRoute<void>(
                                  builder: (_) => const PhoneAccessScreen(),
                                ),
                              ),
                            ),
                            ListTile(
                              contentPadding: EdgeInsets.zero,
                              title: const Text('Connect to Cards admin'),
                              subtitle: const Text(
                                'Pair or reconnect this device.',
                              ),
                              trailing: const Icon(Icons.devices),
                              onTap: _pairDevice,
                            ),
                            ListTile(
                              contentPadding: EdgeInsets.zero,
                              title: const Text('Commercial policy'),
                              subtitle: const Text(
                                'Business timezone, outreach rules and consent.',
                              ),
                              trailing: const Icon(Icons.tune),
                              onTap: () => Navigator.of(context).push(
                                MaterialPageRoute(
                                  settings: const RouteSettings(
                                    name: '/commercial',
                                  ),
                                  builder: (_) => const CommercialScreen(),
                                ),
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),
                  if (_shows('Business & system') &&
                      _matchesPanel('Soko Access'))
                    _SettingsPanel(
                      title: const Text('Soko Access'),
                      icon: Icons.storefront_outlined,
                      description: 'Shop identity & secure access',
                      children: [
                        ListTile(
                          contentPadding: EdgeInsets.zero,
                          title: const Text('Verify logged-in shop'),
                          subtitle: Text(
                            !_settings.containsKey('terminalShop')
                                ? (_detailsRefreshing
                                      ? 'Checking shop identity…'
                                      : 'Shop identity unavailable. Tap to inspect.')
                                : (_settings['terminalShop']
                                          as Map?)?['verified'] ==
                                      true
                                ? 'Verified: ${(_settings['terminalShop'] as Map)['shopName']}. Tap to inspect its catalogue.'
                                : 'Open Terminal to refresh its shop identity. Automation stays held without verification.',
                          ),
                          trailing: const Icon(Icons.verified_user_outlined),
                          onTap: () async {
                            try {
                              final shop =
                                  await AgentChannel.inspectTerminalShop();
                              if (!context.mounted) return;
                              await showDialog<void>(
                                context: context,
                                builder: (c) => AlertDialog(
                                  title: Text(
                                    shop['shop']?.toString() ?? 'Terminal shop',
                                  ),
                                  content: Text(
                                    'Verified shop: ${shop['scope']}\n${shop['listingCount']} active listings returned.\n\n${(shop['sampleTitles'] as List? ?? []).join('\n')}\n\nRead-only check. No post was sent.',
                                  ),
                                  actions: [
                                    TextButton(
                                      onPressed: () => Navigator.pop(c),
                                      child: const Text('Close'),
                                    ),
                                  ],
                                ),
                              );
                            } on PlatformException catch (error) {
                              if (context.mounted) {
                                ScaffoldMessenger.of(context).showSnackBar(
                                  SnackBar(
                                    content: Text(
                                      error.message ??
                                          'Shop identity could not be verified.',
                                    ),
                                  ),
                                );
                              }
                            }
                          },
                        ),
                        ListTile(
                          contentPadding: EdgeInsets.zero,
                          title: const Text('Choose Soko working folder'),
                          subtitle: const Text(
                            'Choose a folder, then open the same folder from Soko Terminal when importing media.',
                          ),
                          trailing: const Icon(Icons.folder_open),
                          onTap: () async {
                            try {
                              final chosen =
                                  await AgentChannel.chooseSokoSharedFolder();
                              if (context.mounted && chosen) {
                                ScaffoldMessenger.of(context).showSnackBar(
                                  const SnackBar(
                                    content: Text('Working folder saved.'),
                                  ),
                                );
                              }
                            } on PlatformException catch (e) {
                              if (context.mounted) {
                                ScaffoldMessenger.of(context).showSnackBar(
                                  SnackBar(
                                    content: Text(
                                      friendlyError(
                                        e,
                                        fallback:
                                            'Couldn’t open folder access. Try again.',
                                      ),
                                    ),
                                  ),
                                );
                              }
                            }
                          },
                        ),
                        ListTile(
                          contentPadding: EdgeInsets.zero,
                          title: const Text(
                            'Export prepared media to working folder',
                          ),
                          subtitle: const Text(
                            'Copies saved photos and videos. Existing exports are skipped.',
                          ),
                          trailing: const Icon(Icons.file_upload_outlined),
                          onTap: () async {
                            try {
                              final count =
                                  await AgentChannel.exportSokoSharedMedia();
                              if (context.mounted) {
                                ScaffoldMessenger.of(context).showSnackBar(
                                  SnackBar(
                                    content: Text(
                                      '$count media files exported.',
                                    ),
                                  ),
                                );
                              }
                            } on PlatformException catch (e) {
                              if (context.mounted) {
                                ScaffoldMessenger.of(context).showSnackBar(
                                  SnackBar(
                                    content: Text(
                                      friendlyError(
                                        e,
                                        fallback:
                                            'Couldn’t export the records. Try again.',
                                      ),
                                    ),
                                  ),
                                );
                              }
                            }
                          },
                        ),
                        ListTile(
                          contentPadding: EdgeInsets.zero,
                          title: const Text('Soko Terminal PIN'),
                          subtitle: Text(
                            !_settings.containsKey('sokoPinStored')
                                ? (_detailsRefreshing
                                      ? 'Checking secure PIN status…'
                                      : 'PIN status unavailable. Tap to manage.')
                                : _settings['sokoPinStored'] == true
                                ? 'Stored securely on this phone'
                                : 'Not configured or locked — enter a working PIN',
                          ),
                          trailing: const Icon(Icons.lock_outline),
                          onTap: _setSokoPin,
                        ),
                        const SizedBox(height: 24),
                      ],
                    ),
                  if (_shows('Publishing') && _matchesPanel('Ad Studio 360'))
                    _SettingsPanel(
                      icon: Icons.image_outlined,
                      description: _settings['adPublishingHold'] == true
                          ? 'Paused for artwork review'
                          : 'Templates, previews and saved artwork',
                      title: InkWell(
                        onTap: () async {
                          await Navigator.of(context).push(
                            MaterialPageRoute<void>(
                              builder: (_) => const AdStudioScreen(),
                            ),
                          );
                          if (mounted) await _loadSettings();
                        },
                        child: const Padding(
                          padding: EdgeInsets.symmetric(vertical: 8),
                          child: Text('Ad Studio 360'),
                        ),
                      ),
                      children: [
                        _buildToggleRow(
                          'Pause ad publishing',
                          _settings['adPublishingHold'] == true,
                          (v) => _updateSetting('adPublishingHold', v),
                        ),
                        const Text(
                          'Customer replies and lead follow-ups stay available. Turn this off after reviewing the artwork to resume scheduled ads.',
                          style: TextStyle(
                            color: Colors.white70,
                            fontSize: 12,
                            height: 1.4,
                          ),
                        ),
                      ],
                    ),
                  if (_shows('Publishing') && _matchesPanel('TikTok'))
                    _SettingsPanel(
                      title: const Text('TikTok'),
                      icon: Icons.play_circle_outline,
                      description: 'Posts, stories & community replies',
                      children: [
                        const ListTile(
                          title: Text('Reusable ad studio'),
                          subtitle: Text(
                            'Videos for galleries and services, designed photos for single items and groups. Saved artwork is reused.',
                          ),
                        ),
                        _buildToggleRow(
                          'Reply to questions on my ads',
                          _settings['tikTokNotificationRepliesEnabled'] == true,
                          (v) => _updateSetting(
                            'tikTokNotificationRepliesEnabled',
                            v,
                          ),
                        ),
                        ListTile(
                          title: const Text('Comment notification inbox'),
                          subtitle: Text(
                            _settings['tiktokCommentInbox'] as String? ??
                                'Loading…',
                          ),
                        ),

                        ListTile(
                          title: const Text('Public ad WhatsApp'),
                          subtitle: Text(
                            (_settings['publicAdWhatsApp'] as String?)
                                        ?.isNotEmpty ==
                                    true
                                ? _settings['publicAdWhatsApp'] as String
                                : 'Use item contact or Soko page',
                          ),
                          trailing: const Icon(Icons.edit_outlined),
                          onTap: _setPublicAdWhatsApp,
                        ),
                        _buildToggleRow(
                          'Enable TikTok posting',
                          _settings['tikTokEnabled'] == true,
                          (v) => _updateSetting('tikTokEnabled', v),
                        ),
                        _buildToggleRow(
                          'Share ads to TikTok Stories (up to 6/day)',
                          _settings['tikTokStoriesEnabled'] == true,
                          (v) => _updateSetting('tikTokStoriesEnabled', v),
                        ),
                        _buildToggleRow(
                          'Run selected cadence all day',
                          _settings['tikTokAlwaysOn'] == true,
                          (v) => _updateSetting('tikTokAlwaysOn', v),
                        ),
                        _buildToggleRow(
                          'Relevant public comments (up to 12 per day)',
                          _settings['tikTokSocialEnabled'] == true,
                          (v) => _updateSetting('tikTokSocialEnabled', v),
                        ),
                        _buildToggleRow(
                          'Monitor comments and analytics',
                          _settings['tikTokCommentsEnabled'] == true,
                          (v) => _updateSetting('tikTokCommentsEnabled', v),
                        ),
                        _buildIntervalRow(
                          'Posting interval',
                          // Kept available while the owner evaluates daily-plan mode.
                          _settings['tikTokIntervalMinutes'] ?? 10,
                          [10, 19, 30, 60, 120, 240, 480],
                          (v) => _updateSetting('tikTokIntervalMinutes', v),
                        ),
                        ListTile(
                          title: const Text('Posting schedule'),
                          subtitle: const Text(
                            'Fixed interval or saved daily plan',
                          ),
                          trailing: const Icon(Icons.chevron_right),
                          onTap: () => Navigator.of(context).push(
                            MaterialPageRoute(
                              builder: (_) =>
                                  const DailyPostingScreen(platform: 'tiktok'),
                            ),
                          ),
                        ),
                        _buildSliderRow(
                          'Daily cap',
                          (_settings['tikTokDailyCap'] ?? 10).toDouble(),
                          1,
                          144,
                          (v) => _updateSetting('tikTokDailyCap', v.toInt()),
                        ),
                        _moduleStats('TikTok'),
                        const SizedBox(height: 24),
                      ],
                    ),
                  if (_shows('Publishing') && _matchesPanel('Instagram'))
                    _SettingsPanel(
                      title: const Text('Instagram'),
                      icon: Icons.photo_camera_outlined,
                      description: 'Public promotional posts & reels',
                      children: [
                        _buildToggleRow(
                          'Enable Instagram',
                          _settings['instagramEnabled'] == true,
                          (v) => _updateSetting('instagramEnabled', v),
                        ),
                        ListTile(
                          title: const Text('Detected account'),
                          subtitle: Text(
                            (_settings['instagramAccount']?.toString() ?? '')
                                    .isEmpty
                                ? 'Detected from the signed-in profile when enabled'
                                : '@${_settings['instagramAccount']}',
                          ),
                          trailing: const Icon(Icons.account_circle_outlined),
                        ),
                        DropdownButtonFormField<String>(
                          isExpanded: true,
                          initialValue:
                              _settings['instagramMode']?.toString() ?? 'auto',
                          decoration: const InputDecoration(
                            labelText: 'Publication format',
                          ),
                          items: const [
                            DropdownMenuItem(
                              value: 'auto',
                              child: Text(
                                'Match source',
                                overflow: TextOverflow.ellipsis,
                              ),
                            ),
                            DropdownMenuItem(
                              value: 'post',
                              child: Text('Photo post'),
                            ),
                            DropdownMenuItem(
                              value: 'reel',
                              child: Text('Reel'),
                            ),
                          ],
                          onChanged: (v) {
                            if (v != null) _updateSetting('instagramMode', v);
                          },
                        ),
                        Padding(
                          padding: const EdgeInsets.all(12),
                          child: Text(
                            _settings['instagramStatus']?.toString() ?? 'Off',
                          ),
                        ),
                        const Padding(
                          padding: EdgeInsets.all(12),
                          child: Text(
                            'Only new verified public TikTok posts and WhatsApp Status ads from this shop are eligible. Private chats and group messages are excluded. The signed-in profile is detected on this phone and rechecked before each publication. An unreadable or changed account is held for review.',
                          ),
                        ),
                      ],
                    ),
                  if (_shows('Publishing') && _matchesPanel('YouTube Shorts'))
                    _SettingsPanel(
                      title: const Text('YouTube Shorts'),
                      icon: Icons.smart_display_outlined,
                      description: 'Channel, uploads & delivery evidence',
                      children: [
                        _buildToggleRow(
                          'Enable YouTube Shorts',
                          _settings['youtubeEnabled'] == true,
                          (v) => _updateSetting('youtubeEnabled', v),
                        ),
                        ListTile(
                          title: const Text('Destination channel'),
                          subtitle: Text(
                            (_settings['youtubeChannel'] as String?)
                                        ?.isNotEmpty ==
                                    true
                                ? _settings['youtubeChannel'] as String
                                : 'Choose your @channel',
                          ),
                          trailing: const Icon(Icons.edit_outlined),
                          onTap: _setYouTubeChannel,
                        ),
                        ListTile(
                          title: const Text(
                            'Use the signed-in YouTube channel',
                          ),
                          subtitle: const Text(
                            'Read the channel from YouTube and use it for Shorts. No typing needed.',
                          ),
                          trailing: const Icon(Icons.person_search_outlined),
                          onTap: () async {
                            final messenger = ScaffoldMessenger.of(context);
                            try {
                              final channel = await const MethodChannel(
                                'com.sanaa.agent/core',
                              ).invokeMethod<String>('detectYouTubeChannel');
                              if (!mounted) return;
                              messenger.showSnackBar(
                                SnackBar(
                                  content: Text('Shorts destination: $channel'),
                                ),
                              );
                              await _loadSettings();
                            } catch (e) {
                              if (!mounted) return;
                              messenger.showSnackBar(
                                SnackBar(content: Text('$e')),
                              );
                            }
                          },
                        ),
                        _youtubeReadiness(),
                        _buildToggleRow(
                          'Our soundtracks are cleared for YouTube',
                          _settings['youtubeAudioCleared'] == true,
                          (v) => _updateSetting('youtubeAudioCleared', v),
                        ),
                        ListTile(
                          title: const Text('Shorts visibility'),
                          trailing: DropdownButton<String>(
                            value:
                                _settings['youtubeVisibility'] as String? ??
                                'Public',
                            items: const ['Public', 'Unlisted', 'Private']
                                .map(
                                  (value) => DropdownMenuItem(
                                    value: value,
                                    child: Text(value),
                                  ),
                                )
                                .toList(),
                            onChanged: (value) {
                              if (value != null) {
                                _updateSetting('youtubeVisibility', value);
                              }
                            },
                          ),
                        ),
                        _buildToggleRow(
                          'Made for kids',
                          _settings['youtubeMadeForKids'] == true,
                          (v) => _updateSetting('youtubeMadeForKids', v),
                        ),
                        if (_settings['businessActivityCycleEnabled'] == true)
                          ListTile(
                            title: const Text('Shared cycle interval'),
                            subtitle: Text(
                              'Follows TikTok: ${_settings['youtubeIntervalMinutes']} min',
                            ),
                          )
                        else
                          _buildIntervalRow(
                            'Posting interval',
                            _settings['youtubeIntervalMinutes'] ?? 240,
                            [10, 30, 60, 120, 240, 480, 1440],
                            (v) => _updateSetting('youtubeIntervalMinutes', v),
                          ),
                        ListTile(
                          title: const Text('Posting schedule'),
                          subtitle: const Text(
                            'Fixed interval or saved daily plan',
                          ),
                          trailing: const Icon(Icons.chevron_right),
                          onTap: () => Navigator.of(context).push(
                            MaterialPageRoute(
                              builder: (_) =>
                                  const DailyPostingScreen(platform: 'youtube'),
                            ),
                          ),
                        ),
                        ListTile(
                          title: const Text('Posting time zone'),
                          subtitle: Text(
                            _settings['youtubeTimezone'] as String? ??
                                'Device time zone',
                          ),
                          trailing: const Icon(Icons.schedule_outlined),
                          onTap: _setYouTubeTimezone,
                        ),
                        ListTile(
                          title: const Text(
                            'Review captured YouTube policy evidence',
                          ),
                          subtitle: const Text(
                            'Owner screen lock required. Viewing does not release the hold.',
                          ),
                          trailing: const Icon(Icons.lock_outline),
                          onTap: () async {
                            try {
                              await AgentChannel.viewYouTubePolicyEvidence();
                            } catch (_) {
                              if (mounted)
                                ScaffoldMessenger.of(context).showSnackBar(
                                  const SnackBar(
                                    content: Text(
                                      'Evidence was not opened. YouTube remains held.',
                                    ),
                                  ),
                                );
                            }
                          },
                        ),
                        YouTubePolicyReviewTile(
                          channel: _settings['youtubeChannel'] as String? ?? '',
                          onReviewed: () => _loadSettings(),
                        ),
                        _buildSliderRow(
                          'Daily Shorts cap',
                          (_settings['youtubeDailyCap'] as num? ?? 2)
                              .toDouble()
                              .clamp(1, 2),
                          1,
                          2,
                          (v) => _updateSetting('youtubeDailyCap', v.toInt()),
                        ),
                        ExpansionTile(
                          title: const Text(
                            'Earlier uploads and queue history',
                          ),
                          subtitle: Text(
                            _youtubeStatusUnavailable
                                ? 'Queue history unavailable. Refresh YouTube status to try again.'
                                : _settings['youtubeQueue'] as String? ??
                                      'Loading queue history',
                          ),
                          children: [
                            ListTile(
                              title: const Text('Check upload receipts again'),
                              subtitle: const Text(
                                'Looks for proof of earlier uploads. It does not upload anything.',
                              ),
                              trailing: const Icon(
                                Icons.manage_search_outlined,
                              ),
                              onTap: () =>
                                  _youtubeAction('checkYouTubeReceipts'),
                            ),
                          ],
                        ),
                        ListTile(
                          title: const Text(
                            'Check preparation without uploading',
                          ),
                          subtitle: const Text(
                            'Builds a new Short from the current shop catalogue and checks the YouTube editor without posting.',
                          ),
                          trailing: const Icon(Icons.fact_check_outlined),
                          onTap: () async {
                            final messenger = ScaffoldMessenger.of(context);
                            try {
                              final message = await const MethodChannel(
                                'com.sanaa.agent/core',
                              ).invokeMethod<String>('checkYouTubePreparation');
                              if (!mounted) return;
                              messenger.showSnackBar(
                                SnackBar(
                                  content: Text(message ?? 'Check queued'),
                                ),
                              );
                            } on PlatformException catch (e) {
                              if (!mounted) return;
                              messenger.showSnackBar(
                                SnackBar(
                                  content: Text(
                                    friendlyError(
                                      e,
                                      fallback:
                                          'Couldn’t queue the check. Try again.',
                                    ),
                                  ),
                                ),
                              );
                            }
                          },
                        ),
                        SwitchListTile(
                          title: const Text('Publication reporting'),
                          value:
                              _settings['publicationReportingEnabled'] != false,
                          onChanged: (enabled) async {
                            await const MethodChannel(
                              'com.sanaa.agent/core',
                            ).invokeMethod<bool>(
                              'setPublicationReportingEnabled',
                              {'enabled': enabled},
                            );
                            await _loadSettings();
                          },
                        ),
                        PublicationEvidenceCard(
                          evidence: _settings['publicationEvidence'] as Map?,
                        ),
                        SwitchListTile(
                          title: const Text(
                            'Capture failed YouTube verification',
                          ),
                          subtitle: const Text(
                            'Off by default. Saves bounded screen text and accessibility details locally for diagnosis. It never retries an upload.',
                          ),
                          value:
                              _settings['youtubeFailureCaptureEnabled'] == true,
                          onChanged:
                              _settings['publicationReportingEnabled'] == false
                              ? null
                              : (enabled) async {
                                  try {
                                    await const MethodChannel(
                                      'com.sanaa.agent/core',
                                    ).invokeMethod<bool>(
                                      'setYouTubeFailureCapture',
                                      {'enabled': enabled},
                                    );
                                    await _loadSettings();
                                  } on PlatformException catch (error) {
                                    if (!mounted) return;
                                    ScaffoldMessenger.of(context).showSnackBar(
                                      SnackBar(
                                        content: Text(
                                          error.message ??
                                              'Could not change capture setting',
                                        ),
                                      ),
                                    );
                                  }
                                },
                        ),
                        _moduleStats('YouTube'),
                      ],
                    ),
                  if (_shows('Business & system') &&
                      _matchesPanel('Module activity and statistics'))
                    _SettingsPanel(
                      title: const Text('Module activity and statistics'),
                      icon: Icons.insights_outlined,
                      description: 'Recorded attempts & verified outcomes',
                      children: [
                        for (final module in [
                          'TikTok',
                          'YouTube',
                          'WhatsApp',
                          'Soko',
                          'Market',
                          'Doctor',
                          'Memory',
                          'General',
                        ])
                          _moduleStats(module),
                      ],
                    ),
                  if (_shows('WhatsApp') && _matchesPanel('WhatsApp Autopilot'))
                    _SettingsPanel(
                      key: ValueKey('whatsapp-$_category'),
                      title: const Text('WhatsApp Autopilot'),
                      icon: Icons.chat_bubble_outline,
                      description:
                          'Autopilot controls replies and follow-ups. Status and group ads have separate switches.',
                      children: [
                        if (_settings['whatsAppSessionHeld'] == true)
                          WhatsAppSessionReviewTile(
                            onReviewed: () => _loadSettings(),
                          ),
                        _buildToggleRow(
                          'Autopilot',
                          _settings['whatsAppEnabled'] == true,
                          (v) => _updateSetting('whatsAppEnabled', v),
                        ),
                        ListTile(
                          contentPadding: EdgeInsets.zero,
                          leading: const Icon(Icons.groups_outlined),
                          title: const Text('WhatsApp groups'),
                          subtitle: const Text(
                            'Discover, add, permissions and posting',
                          ),
                          trailing: const Icon(Icons.chevron_right),
                          onTap: () => Navigator.of(context).push(
                            MaterialPageRoute<void>(
                              builder: (_) => const WhatsAppGroupsScreen(),
                            ),
                          ),
                        ),
                        ExpansionTile(
                          tilePadding: EdgeInsets.zero,
                          leading: const Icon(Icons.forum_outlined),
                          title: const Text('Customer replies and contacts'),
                          children: [
                            _buildToggleRow(
                              'Customer replies',
                              _settings['whatsAppInboundEnabled'] == true,
                              (v) =>
                                  _updateSetting('whatsAppInboundEnabled', v),
                            ),
                            _buildToggleRow(
                              'Follow-ups',
                              _settings['whatsAppFollowUpsEnabled'] == true,
                              (v) =>
                                  _updateSetting('whatsAppFollowUpsEnabled', v),
                            ),
                            _buildToggleRow(
                              '24/7 inbound cover',
                              _settings['whatsAppAlwaysOn'] == true,
                              (v) => _updateSetting('whatsAppAlwaysOn', v),
                            ),
                            _buildReplyDelayRow(),
                            ListTile(
                              contentPadding: EdgeInsets.zero,
                              leading: const Icon(
                                Icons.contacts,
                                color: Color(0xFF50E3C2),
                              ),
                              title: const Text('Contact control'),
                              subtitle: const Text(
                                'Manage contact permissions.',
                              ),
                              trailing: const Icon(Icons.chevron_right),
                              onTap: () => Navigator.of(context).push(
                                MaterialPageRoute(
                                  builder: (_) =>
                                      const ContactPermissionsScreen(),
                                ),
                              ),
                            ),
                            const ListTile(
                              contentPadding: EdgeInsets.zero,
                              title: Text('Client follow-through'),
                              subtitle: Text(
                                'Review unanswered business leads after 4 hours. Owner replies stop Amara. Follow-ups respect quiet hours and contact permissions; unresolved leads stay visible for review.',
                              ),
                            ),
                          ],
                        ),
                        ExpansionTile(
                          tilePadding: EdgeInsets.zero,
                          leading: const Icon(Icons.photo_outlined),
                          title: const Text('Status posts'),
                          onExpansionChanged: (expanded) {
                            _statusRecoveryOpen = expanded;
                            if (expanded)
                              unawaited(_loadWhatsAppStatusRecovery());
                          },
                          children: [
                            if ((_statusDeliveryHolds ?? 0) > 0)
                              ListTile(
                                contentPadding: EdgeInsets.zero,
                                title: const Text(
                                  'Status delivery needs review',
                                ),
                                subtitle: const Text(
                                  'An earlier Status is still unconfirmed.',
                                ),
                                trailing: TextButton(
                                  onPressed:
                                      _startingFreshStatus ||
                                          _settings['whatsAppStatusEnabled'] !=
                                              true
                                      ? null
                                      : _startFreshWhatsAppStatus,
                                  child: const Text('Start fresh ads'),
                                ),
                              ),
                            _buildToggleRow(
                              'Share WhatsApp status',
                              _settings['whatsAppStatusEnabled'] == true,
                              (v) => _updateSetting('whatsAppStatusEnabled', v),
                            ),
                            _buildIntervalRow(
                              'Status interval',
                              _settings['whatsAppStatusIntervalMinutes'] ?? 120,
                              [30, 60, 120, 240, 1440],
                              (v) => _updateSetting(
                                'whatsAppStatusIntervalMinutes',
                                v,
                              ),
                            ),
                          ],
                        ),
                        ExpansionTile(
                          tilePadding: EdgeInsets.zero,
                          leading: const Icon(Icons.summarize_outlined),
                          title: const Text('Manager reports'),
                          children: [
                            ListTile(
                              contentPadding: EdgeInsets.zero,
                              leading: const Icon(Icons.support_agent),
                              title: const Text('Manager WhatsApp'),
                              subtitle: Text(
                                (_settings['managerWhatsApp'] as String?)
                                            ?.isNotEmpty ==
                                        true
                                    ? _settings['managerWhatsApp'] as String
                                    : 'Inquiries and order updates',
                              ),
                              onTap: () => _setPublicAdWhatsApp(manager: true),
                            ),
                            ListTile(
                              contentPadding: EdgeInsets.zero,
                              title: const Text('Manager summary'),
                              trailing: DropdownButton<String>(
                                value:
                                    (_settings['managerReportCadence']
                                        as String?) ??
                                    'daily',
                                items: const [
                                  DropdownMenuItem(
                                    value: 'daily',
                                    child: Text('Daily'),
                                  ),
                                  DropdownMenuItem(
                                    value: 'weekly',
                                    child: Text('Weekly'),
                                  ),
                                  DropdownMenuItem(
                                    value: 'off',
                                    child: Text('Off'),
                                  ),
                                ],
                                onChanged: (value) {
                                  if (value != null)
                                    _updateSetting(
                                      'managerReportCadence',
                                      value,
                                    );
                                },
                              ),
                              subtitle: const Text(
                                'Decisions may arrive sooner; repeated updates are combined.',
                              ),
                            ),
                            ListTile(
                              contentPadding: EdgeInsets.zero,
                              title: const Text('Summary hour'),
                              subtitle: const Text('Phone local time'),
                              trailing: DropdownButton<int>(
                                value:
                                    (_settings['managerReportHour'] as num?)
                                        ?.toInt() ??
                                    18,
                                items: List.generate(
                                  24,
                                  (hour) => DropdownMenuItem(
                                    value: hour,
                                    child: Text(
                                      '${hour.toString().padLeft(2, '0')}:00',
                                    ),
                                  ),
                                ),
                                onChanged: (value) {
                                  if (value != null)
                                    _updateSetting('managerReportHour', value);
                                },
                              ),
                            ),
                            if (_settings['managerReportCadence'] == 'weekly')
                              ListTile(
                                contentPadding: EdgeInsets.zero,
                                title: const Text('Summary day'),
                                trailing: DropdownButton<int>(
                                  value:
                                      (_settings['managerReportDay'] as num?)
                                          ?.toInt() ??
                                      5,
                                  items: List.generate(
                                    7,
                                    (i) => DropdownMenuItem(
                                      value: i + 1,
                                      child: Text(
                                        const [
                                          'Monday',
                                          'Tuesday',
                                          'Wednesday',
                                          'Thursday',
                                          'Friday',
                                          'Saturday',
                                          'Sunday',
                                        ][i],
                                      ),
                                    ),
                                  ),
                                  onChanged: (value) {
                                    if (value != null)
                                      _updateSetting('managerReportDay', value);
                                  },
                                ),
                              ),
                            ManagerUpdatesSection(
                              active: widget.active,
                              scopeHint:
                                  _settings['managerUpdatesScope'] as String?,
                              refreshGeneration: _managerRefreshGeneration,
                            ),
                          ],
                        ),
                        ExpansionTile(
                          tilePadding: EdgeInsets.zero,
                          leading: const Icon(Icons.monitor_heart_outlined),
                          title: const Text('Reply health and AI'),
                          children: [
                            const WhatsAppReplyHealthSection(),
                            ListTile(
                              contentPadding: EdgeInsets.zero,
                              leading: const Icon(Icons.speed_outlined),
                              title: const Text('WhatsApp reply AI'),
                              subtitle: const Text(
                                'Dedicated credentials, model and connection health',
                              ),
                              trailing: const Icon(Icons.chevron_right),
                              onTap: () => Navigator.of(context).push(
                                MaterialPageRoute<void>(
                                  builder: (_) => const WhatsAppAiScreen(),
                                ),
                              ),
                            ),
                          ],
                        ),
                        const SizedBox(height: 24),
                      ],
                    ),
                  if (_shows('Business & system') &&
                      _matchesPanel('Memory & Recovery'))
                    _SettingsPanel(
                      title: const Text('Memory & Recovery'),
                      icon: Icons.cloud_outlined,
                      description: 'Backups, health reporting & recovery',
                      children: [
                        _buildToggleRow(
                          'Share device health with Cards',
                          _settings['operationalReportingEnabled'] == true,
                          (v) =>
                              _updateSetting('operationalReportingEnabled', v),
                        ),
                        const Text(
                          'Sends battery, worker availability and queue count about every five minutes while Amara is on. No conversations or product content are included.',
                        ),
                        _buildToggleRow(
                          'Share work evidence with Cards',
                          _settings['telemetryOptIn'] == true,
                          (v) => _updateSetting('telemetryOptIn', v),
                        ),
                        const Text(
                          'Sends shop-scoped job status, attempt IDs and error categories after reconnect. No customer messages, raw prompts, phone numbers or product content are included.',
                        ),
                        const ListTile(
                          contentPadding: EdgeInsets.zero,
                          title: Text('Cloud memory transfer is paused'),
                          subtitle: Text(
                            'Business-scoped backup and safe restore are not ready in this build. Existing local memory and cloud copies are kept.',
                          ),
                        ),
                        if (_settings['memoryBackupEnabled'] == true)
                          OutlinedButton(
                            onPressed: () =>
                                _updateSetting('memoryBackupEnabled', false),
                            child: const Text(
                              'Turn off previous cloud-memory consent',
                            ),
                          ),
                        const SizedBox(height: 24),
                      ],
                    ),
                  if (_shows('Business & system') &&
                      _matchesPanel('Market Intelligence'))
                    _SettingsPanel(
                      title: const Text('Market Intelligence'),
                      icon: Icons.travel_explore_outlined,
                      description: 'Research sources & review cadence',
                      children: [
                        _buildToggleRow(
                          'Jiji scraping',
                          _settings['jijiScrapingEnabled'] == true,
                          (v) => _updateSetting('jijiScrapingEnabled', v),
                        ),
                        _buildToggleRow(
                          'Jumia intelligence',
                          _settings['jumiaIntelligenceEnabled'] == true,
                          (v) => _updateSetting('jumiaIntelligenceEnabled', v),
                        ),
                        _buildToggleRow(
                          'Allow screenshots for Groq vision',
                          _settings['visionConsent'] == true,
                          (v) => _updateSetting('visionConsent', v),
                        ),
                        const Text(
                          'Jumia has no usable accessibility text on this phone. This separate consent lets Amara send only its public storefront screenshots to the configured vision model.',
                          style: TextStyle(color: Colors.white60, fontSize: 11),
                        ),
                        ListTile(
                          contentPadding: EdgeInsets.zero,
                          title: const Text('Groq vision model'),
                          subtitle: Text(
                            (_settings['groqVisionModel']
                                        ?.toString()
                                        .isNotEmpty ??
                                    false)
                                ? _settings['groqVisionModel'].toString()
                                : 'Not configured',
                          ),
                          trailing: const Icon(Icons.edit_outlined),
                          onTap: _setVisionModel,
                        ),
                        _buildSliderRow(
                          'Scrape interval (hours)',
                          (_settings['jijiScrapeIntervalHours'] ?? 4)
                              .toDouble(),
                          1,
                          24,
                          (v) => _updateSetting(
                            'jijiScrapeIntervalHours',
                            v.toInt(),
                          ),
                        ),
                        const SizedBox(height: 24),
                      ],
                    ),
                  if (_shows('Business & system') && _matchesPanel('General'))
                    _SettingsPanel(
                      title: const Text('General'),
                      icon: Icons.tune_outlined,
                      description: 'Quiet hours, limits & nightly Doctor',
                      children: [
                        _buildSliderRow(
                          'Failure cooldown cap (minutes; 0 = off)',
                          (_settings['maxRetryCooldownMinutes'] ?? 1440)
                              .toDouble(),
                          0,
                          1440,
                          (v) => _updateSetting(
                            'maxRetryCooldownMinutes',
                            v.toInt(),
                          ),
                        ),
                        const Text(
                          'Limits failure cooldowns. Delivery and device protections stay on.',
                        ),
                        _buildToggleRow(
                          'Morning broadcast',
                          _settings['morningBroadcastEnabled'] == true,
                          (v) => _updateSetting('morningBroadcastEnabled', v),
                        ),
                        _buildSliderRow(
                          'Max screen time (min/day)',
                          (_settings['maxScreenMinutesPerDay'] ?? 90)
                              .toDouble(),
                          10,
                          1440,
                          (v) => _updateSetting(
                            'maxScreenMinutesPerDay',
                            v.toInt(),
                          ),
                        ),
                        _buildTimeRow(
                          'Quiet hours start',
                          _settings['quietHoursStart']?.toString() ?? '22:00',
                          (v) => _updateSetting('quietHoursStart', v),
                        ),
                        _buildTimeRow(
                          'Quiet hours end',
                          _settings['quietHoursEnd']?.toString() ?? '08:00',
                          (v) => _updateSetting('quietHoursEnd', v),
                        ),
                        _buildToggleRow(
                          'Nightly Doctor cleanup during quiet hours',
                          _settings['nightlyDoctorEnabled'] == true,
                          (v) => _updateSetting('nightlyDoctorEnabled', v),
                        ),
                        const Text(
                          'Learns from blockers, compacts stale queue entries, and clears only orphaned waits. It never retries uncertain sends or posts.',
                        ),
                      ],
                    ),
                  if (_shows('Business & system') &&
                      _matchesPanel('App updates'))
                    _SettingsPanel(
                      title: const Text('App updates'),
                      icon: Icons.system_update_alt,
                      description: 'Check the stable Amara release channel',
                      children: [
                        ListTile(
                          contentPadding: EdgeInsets.zero,
                          title: Text(
                            _update['latestVersion'] == null
                                ? 'Amara ${_settings['appVersion'] ?? ''}'
                                : 'Latest release: ${_update['latestVersion']}',
                          ),
                          subtitle: Text(
                            _checkingUpdate
                                ? 'Checking for updates…'
                                : (_update['message']?.toString() ??
                                      'Check for a newer app version.'),
                          ),
                          trailing: _checkingUpdate
                              ? const SizedBox(
                                  width: 20,
                                  height: 20,
                                  child: CircularProgressIndicator(
                                    strokeWidth: 2,
                                  ),
                                )
                              : IconButton(
                                  tooltip: _update['updateAvailable'] == true
                                      ? 'Download update'
                                      : 'Check now',
                                  icon: Icon(
                                    _update['updateAvailable'] == true
                                        ? Icons.download_outlined
                                        : Icons.refresh,
                                  ),
                                  onPressed: () async {
                                    if (_update['updateAvailable'] == true &&
                                        _update['releaseUrl'] is String) {
                                      final messenger = ScaffoldMessenger.of(
                                        context,
                                      );
                                      try {
                                        await AgentChannel.openAppUpdate(
                                          _update['releaseUrl'] as String,
                                        );
                                      } catch (e) {
                                        if (mounted) {
                                          messenger.showSnackBar(
                                            SnackBar(content: Text('$e')),
                                          );
                                        }
                                      }
                                    } else {
                                      await _checkAppUpdate();
                                    }
                                  },
                                ),
                        ),
                      ],
                    ),
                  const SizedBox(height: 28),
                  Center(
                    child: Text(
                      'Amara ${_settings['appVersion'] ?? 'Unknown'} '
                      '(build ${_settings['appBuild'] ?? '—'})\n'
                      '${_settings['deviceModel'] ?? 'This device'}',
                      textAlign: TextAlign.center,
                      style: const TextStyle(
                        color: Colors.white60,
                        fontSize: 12,
                        height: 1.5,
                      ),
                    ),
                  ),
                ],
              ),
      ),
    );
  }

  Widget _settingsIndex() {
    final destinations =
        <
          ({
            String title,
            String detail,
            String category,
            IconData icon,
            Color color,
            String terms,
          })
        >[
          (
            title: 'WhatsApp Autopilot',
            detail: 'Replies, follow-ups, Status and manager reports',
            category: 'WhatsApp',
            icon: Icons.chat_bubble,
            color: const Color(0xFF248A3D),
            terms: 'follow ups contacts reply delay',
          ),
          (
            title: 'WhatsApp groups',
            detail: 'Discover, add, manage and post to groups',
            category: 'WhatsApp',
            icon: Icons.groups,
            color: const Color(0xFF248A3D),
            terms:
                'discover scan add management settings broadcast ads duplicates receipts',
          ),
          (
            title: 'WhatsApp reply AI',
            detail: 'Connection, credentials and model',
            category: 'WhatsApp',
            icon: Icons.auto_awesome,
            color: const Color(0xFF5856D6),
            terms: 'groq keys health',
          ),
          (
            title: 'Posting plan',
            detail: 'Daily counts, timing and quiet hours',
            category: 'Publishing',
            icon: Icons.calendar_today,
            color: const Color(0xFFFF9500),
            terms: 'schedule timezone',
          ),
          (
            title: 'Ad Studio 360',
            detail: 'Templates, previews and saved artwork',
            category: 'Publishing',
            icon: Icons.palette,
            color: const Color(0xFFAF52DE),
            terms: 'design image video pause ads',
          ),
          (
            title: 'TikTok',
            detail: 'Posts, stories and community replies',
            category: 'Publishing',
            icon: Icons.play_circle,
            color: const Color(0xFF5856D6),
            terms: 'social comments',
          ),
          (
            title: 'Instagram',
            detail: 'Account and publishing controls',
            category: 'Publishing',
            icon: Icons.camera_alt,
            color: const Color(0xFFAF52DE),
            terms: 'social reels',
          ),
          (
            title: 'YouTube Shorts',
            detail: 'Channel, uploads and eligibility',
            category: 'Publishing',
            icon: Icons.smart_display,
            color: const Color(0xFFFF453A),
            terms: 'audio soundtrack public receipts',
          ),
          (
            title: 'Device & business',
            detail: 'Cards admin connection and commercial policy',
            category: 'Business & system',
            icon: Icons.devices,
            color: const Color(0xFF007AFF),
            terms:
                'phone access screen lock sleep permissions pair copilot consent timezone',
          ),
          (
            title: 'Soko Access',
            detail: 'Logged-in shop, secure PIN and working folder',
            category: 'Business & system',
            icon: Icons.storefront,
            color: const Color(0xFF007AFF),
            terms: 'terminal storage credentials',
          ),
          (
            title: 'Memory & Recovery',
            detail: 'Backups, reporting and recovery',
            category: 'Business & system',
            icon: Icons.cloud,
            color: const Color(0xFF007AFF),
            terms: 'self healing health evidence sync',
          ),
          (
            title: 'Market Intelligence',
            detail: 'Research sources and vision model',
            category: 'Business & system',
            icon: Icons.query_stats,
            color: const Color(0xFF248A3D),
            terms: 'groq prices',
          ),
          (
            title: 'Module activity and statistics',
            detail: 'Recorded attempts and verified outcomes',
            category: 'Business & system',
            icon: Icons.insights,
            color: const Color(0xFFFF9500),
            terms: 'reliability history failures',
          ),
          (
            title: 'General',
            detail: 'Device preferences and working hours',
            category: 'Business & system',
            icon: Icons.settings,
            color: const Color(0xFF8E8E93),
            terms: 'quiet night language',
          ),
          (
            title: 'App updates',
            detail: 'Installed version and available releases',
            category: 'Business & system',
            icon: Icons.system_update,
            color: const Color(0xFF8E8E93),
            terms: 'upgrade build download',
          ),
        ];
    final words = _search
        .toLowerCase()
        .trim()
        .split(RegExp(r'\s+'))
        .where((w) => w.isNotEmpty);
    final visible = destinations
        .where(
          (d) => words.every(
            (word) => '${d.title} ${d.detail} ${d.category} ${d.terms}'
                .toLowerCase()
                .contains(word),
          ),
        )
        .toList();
    return ListView(
      key: const PageStorageKey('settings-index'),
      padding: const EdgeInsets.fromLTRB(16, 8, 16, 40),
      children: [
        TextField(
          controller: _searchController,
          onChanged: (value) => setState(() => _search = value),
          decoration: InputDecoration(
            filled: true,
            fillColor: Theme.of(context).brightness == Brightness.dark
                ? const Color(0xFF1C1C1E)
                : const Color(0xFFE5E5EA),
            border: OutlineInputBorder(
              borderRadius: BorderRadius.circular(12),
              borderSide: BorderSide.none,
            ),
            hintText: 'Search settings',
            prefixIcon: const Icon(Icons.search),
            suffixIcon: _search.isEmpty
                ? null
                : IconButton(
                    tooltip: 'Clear search',
                    icon: const Icon(Icons.cancel),
                    onPressed: () {
                      _searchController.clear();
                      setState(() => _search = '');
                    },
                  ),
          ),
        ),
        if (_search.isEmpty) ...[
          const SizedBox(height: 20),
          InsetGroup(
            children: [
              SwitchListTile.adaptive(
                secondary: const Icon(Icons.power_settings_new),
                title: Text(
                  _settings['amaraOn'] == false
                      ? 'Amara is off'
                      : 'Amara is on',
                ),
                subtitle: const Text('Allow Amara to start new work'),
                value: _settings['amaraOn'] != false,
                onChanged: (v) => _updateSetting('amaraOn', v),
              ),
              SettingsDestinationRow(
                title: 'Your business',
                subtitle: 'Profile, products and contact information',
                icon: Icons.storefront,
                color: const Color(0xFF007AFF),
                onTap: () => Navigator.of(context).push(
                  MaterialPageRoute<void>(
                    builder: (_) => const BusinessSetupScreen(),
                  ),
                ),
              ),
            ],
          ),
          SizedBox(
            height: 40 * MediaQuery.textScalerOf(context).scale(1),
            child: Align(
              alignment: Alignment.centerLeft,
              child: Padding(
                padding: const EdgeInsets.symmetric(horizontal: 16),
                child: Text(
                  _detailsFailed
                      ? 'Activity details unavailable'
                      : _detailsRefreshing
                      ? 'Refreshing activity…'
                      : '',
                  style: Theme.of(context).textTheme.bodySmall,
                ),
              ),
            ),
          ),
        ],
        for (final category in const [
          'WhatsApp',
          'Publishing',
          'Business & system',
        ])
          if (visible.any((d) => d.category == category))
            InsetGroup(
              title: category.toUpperCase(),
              children: [
                if (category == 'Publishing' && _search.isEmpty) ...[
                  SwitchListTile.adaptive(
                    title: const Text('Pause ad publishing'),
                    subtitle: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        if (_settings['adPublishingHold'] == true)
                          const Text('Paused for artwork review'),
                        const Text(
                          'Customer replies and lead follow-ups stay available',
                        ),
                      ],
                    ),
                    value: _settings['adPublishingHold'] == true,
                    onChanged: (v) => _updateSetting('adPublishingHold', v),
                  ),
                ],
                for (final d in visible.where((d) => d.category == category))
                  SettingsDestinationRow(
                    title: d.title,
                    subtitle: _search.isEmpty ? null : d.detail,
                    icon: d.icon,
                    color: d.color,
                    onTap: () async {
                      FocusScope.of(context).unfocus();
                      if (d.title == 'WhatsApp groups') {
                        Navigator.of(context).push(
                          MaterialPageRoute<void>(
                            builder: (_) => const WhatsAppGroupsScreen(),
                          ),
                        );
                      } else if (d.title == 'WhatsApp reply AI') {
                        Navigator.of(context).push(
                          MaterialPageRoute<void>(
                            builder: (_) => const WhatsAppAiScreen(),
                          ),
                        );
                      } else if (d.title == 'Ad Studio 360') {
                        await Navigator.of(context).push(
                          MaterialPageRoute<void>(
                            builder: (_) => const AdStudioScreen(),
                          ),
                        );
                        if (mounted) await _loadSettings();
                      } else {
                        _openSection(d.category, d.title);
                      }
                    },
                  ),
              ],
            ),
        if (visible.isEmpty)
          const Padding(
            padding: EdgeInsets.all(32),
            child: Text(
              'No results. Try another word.',
              textAlign: TextAlign.center,
            ),
          ),
        const SizedBox(height: 24),
        Text(
          'Amara ${_settings['appVersion'] ?? '—'} · Build ${_settings['appBuild'] ?? '—'}',
          textAlign: TextAlign.center,
          style: Theme.of(context).textTheme.bodySmall,
        ),
      ],
    );
  }

  Widget _buildSectionHeader(String title) => Padding(
    padding: const EdgeInsets.only(top: 16, bottom: 10, left: 4),
    child: Text(
      title,
      style: TextStyle(
        color: Theme.of(context).colorScheme.onSurfaceVariant,
        fontSize: 11,
        letterSpacing: 0.3,
        fontWeight: FontWeight.w700,
      ),
    ),
  );

  Widget _buildToggleRow(
    String label,
    bool value,
    ValueChanged<bool> onChanged,
  ) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 8),
      child: Row(
        children: [
          Expanded(child: Text(label, style: const TextStyle(fontSize: 15))),
          CupertinoSwitch(value: value, onChanged: onChanged),
        ],
      ),
    );
  }

  Widget _buildIntervalRow(
    String label,
    dynamic current,
    List<int> options,
    ValueChanged<int> onChanged,
  ) {
    final currentVal = (current as num).toInt();
    final availableOptions = {...options, currentVal}.toList()..sort();
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 8),
      child: Row(
        children: [
          Expanded(child: Text(label, style: const TextStyle(fontSize: 15))),
          DropdownButton<int>(
            underline: const SizedBox.shrink(),
            icon: const Icon(CupertinoIcons.chevron_up_chevron_down, size: 14),
            style: const TextStyle(color: Color(0xFF98989D), fontSize: 15),
            value: currentVal,
            dropdownColor: const Color(0xFF121616),
            items: availableOptions
                .map(
                  (o) => DropdownMenuItem(
                    value: o,
                    child: Text(o < 60 ? '$o min' : '${o ~/ 60} hr'),
                  ),
                )
                .toList(),
            onChanged: (v) => v != null ? onChanged(v) : null,
          ),
        ],
      ),
    );
  }

  Widget _buildReplyDelayRow() {
    final saved = (_settings['whatsAppReplyDelaySeconds'] as num?)?.toInt();
    final currentVal = {0, 30, 60}.contains(saved) ? saved! : 30;
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 8),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Text('Reply wait', style: TextStyle(fontSize: 15)),
                const SizedBox(height: 2),
                Text(
                  'Leave a moment to reply first.',
                  style: TextStyle(
                    fontSize: 12,
                    color: Colors.white.withValues(alpha: 0.54),
                    height: 1.3,
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(width: 12),
          DropdownButton<int>(
            underline: const SizedBox.shrink(),
            icon: const Icon(CupertinoIcons.chevron_up_chevron_down, size: 14),
            style: const TextStyle(color: Color(0xFF98989D), fontSize: 15),
            value: currentVal,
            dropdownColor: const Color(0xFF121616),
            items: const [
              DropdownMenuItem(value: 0, child: Text('Now')),
              DropdownMenuItem(value: 30, child: Text('30 sec')),
              DropdownMenuItem(value: 60, child: Text('1 min')),
            ],
            onChanged: (v) {
              if (v != null) {
                _updateSetting('whatsAppReplyDelaySeconds', v);
              }
            },
          ),
        ],
      ),
    );
  }

  Widget _buildSliderRow(
    String label,
    double value,
    double min,
    double max,
    ValueChanged<double> onChanged,
  ) {
    final current = (_sliderDrafts[label] ?? value).clamp(min, max).toDouble();
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 8),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(label, style: const TextStyle(fontSize: 16)),
              ),
              const SizedBox(width: 12),
              Text(
                current.toInt().toString(),
                style: const TextStyle(color: Color(0xFF98989D), fontSize: 15),
              ),
            ],
          ),
          CupertinoSlider(
            value: current,
            min: min,
            max: max,
            divisions: (max - min).toInt(),
            onChangeStart: (_) => _draggingSlider = label,
            onChanged: (v) => setState(() => _sliderDrafts[label] = v),
            onChangeEnd: (v) {
              _draggingSlider = null;
              onChanged(v);
            },
          ),
        ],
      ),
    );
  }

  Widget _buildTimeRow(
    String label,
    String value,
    ValueChanged<String> onChanged,
  ) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 8),
      child: Row(
        children: [
          Expanded(child: Text(label, style: const TextStyle(fontSize: 15))),
          TextButton(
            onPressed: () async {
              final time = await showSettingsTimePicker(
                context: context,
                initialTime: TimeOfDay(
                  hour: int.tryParse(value.split(':').first) ?? 0,
                  minute: int.tryParse(value.split(':').last) ?? 0,
                ),
              );
              if (time != null) {
                onChanged(
                  '${time.hour.toString().padLeft(2, '0')}:${time.minute.toString().padLeft(2, '0')}',
                );
              }
            },
            child: Container(
              padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
              decoration: BoxDecoration(
                color: const Color(0xFF121616),
                borderRadius: BorderRadius.circular(8),
              ),
              child: Text(
                value,
                style: const TextStyle(color: Color(0xFF50E3C2)),
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _SettingsPanel extends StatelessWidget {
  const _SettingsPanel({
    super.key,
    required this.title,
    required this.icon,
    required this.description,
    required this.children,
  });
  final Widget title;
  final IconData icon;
  final String description;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    final dark = Theme.of(context).brightness == Brightness.dark;
    final iconBackground = Theme.of(
      context,
    ).colorScheme.primary.withValues(alpha: dark ? .16 : .10);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 6),
          child: Row(
            children: [
              Container(
                width: 30,
                height: 30,
                decoration: BoxDecoration(
                  color: iconBackground,
                  borderRadius: BorderRadius.circular(8),
                ),
                child: Icon(
                  icon,
                  size: 17,
                  color: Theme.of(context).colorScheme.primary,
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: DefaultTextStyle(
                  style: Theme.of(context).textTheme.titleMedium!.copyWith(
                    fontWeight: FontWeight.w700,
                  ),
                  child: title,
                ),
              ),
            ],
          ),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 0, 16, 14),
          child: Text(
            description,
            style: TextStyle(
              color: Theme.of(context).colorScheme.onSurfaceVariant,
              fontSize: 13,
              height: 1.4,
            ),
          ),
        ),
        InsetGroup(
          children: [
            for (final child in children)
              Padding(
                padding: const EdgeInsets.symmetric(
                  horizontal: 16,
                  vertical: 6,
                ),
                child: child,
              ),
          ],
        ),
      ],
    );
  }
}
