import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../../bridge/agent_channel.dart';
import '../dashboard/dashboard_screen.dart';

class OnboardingScreen extends StatefulWidget {
  const OnboardingScreen({super.key});
  @override
  State<OnboardingScreen> createState() => _OnboardingScreenState();
}

class _OnboardingScreenState extends State<OnboardingScreen>
    with WidgetsBindingObserver {
  PermissionState? _permissions;
  String? _error;
  bool _starting = false;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    unawaited(_syncConfig());
    _refresh();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) _refresh();
  }

  Future<void> _refresh() async {
    try {
      final permissionState = await AgentChannel.permissionStatus();
      if (mounted) {
        setState(() {
          _permissions = permissionState;
          _error = null;
        });
      }
    } on MissingPluginException {
      /* Android host is absent in widget previews. */
    } catch (_) {
      if (mounted) {
        setState(() {
          _permissions = null;
          _error = 'Could not check permissions. Tap Check again to retry.';
        });
      }
    }
  }

  Future<void> _syncConfig() async {
    try {
      await AgentChannel.syncConfig();
    } catch (_) {
      // Background sync retries later. Local setup never waits for the network.
    }
  }

  Future<void> _openPermission(Future<void> Function() action) async {
    try {
      await action();
      await _refresh();
    } catch (_) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text(
            'This setting could not be opened. Optional permissions can be skipped. '
            'For Accessibility, open your phone Settings → Accessibility → Sanaa Agent.',
          ),
        ),
      );
    }
  }

  Future<void> _launch() async {
    if (_starting) return;
    setState(() => _starting = true);
    try {
      // Recheck after returning from Settings or a permission being revoked.
      final permissions = await AgentChannel.permissionStatus();
      if (!mounted) return;
      setState(() => _permissions = permissions);
      if (!permissions.ready) return;
      await AgentChannel.startAgent();
      if (!mounted) return;
      Navigator.of(context).pushReplacement(
        MaterialPageRoute(builder: (_) => const DashboardScreen()),
      );
    } catch (_) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text('Could not start Amara. Please try again.'),
        ),
      );
    } finally {
      if (mounted) setState(() => _starting = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final p = _permissions;
    final ready = p?.ready == true;
    return Scaffold(
      body: SafeArea(
        child: Center(
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 620),
            child: ListView(
              padding: const EdgeInsets.fromLTRB(24, 32, 24, 40),
              children: [
                const _Brand(),
                const SizedBox(height: 36),
                Text(
                  'Let’s get Amara ready.',
                  style: Theme.of(context).textTheme.headlineMedium?.copyWith(
                    fontWeight: FontWeight.w800,
                  ),
                ),
                const SizedBox(height: 10),
                const Text(
                  'Enable Accessibility so Amara can operate your phone. '
                  'The other permissions are optional and can be enabled later in Phone access.',
                  style: TextStyle(
                    color: Colors.white60,
                    height: 1.5,
                    fontSize: 16,
                  ),
                ),
                const SizedBox(height: 28),
                _PermissionCard(
                  number: '01',
                  title: 'Accessibility',
                  detail:
                      'Open Settings → Accessibility → Downloaded apps or Installed services → Sanaa Agent.',
                  enabled: p?.accessibility ?? false,
                  action: AgentChannel.openAccessibility,
                  requiredForSetup: true,
                  open: _openPermission,
                ),
                const Padding(
                  padding: EdgeInsets.symmetric(vertical: 12),
                  child: Text(
                    'Optional enhancements — skip any your phone does not support.',
                  ),
                ),
                _PermissionCard(
                  number: '02',
                  title: 'Keep alive',
                  detail:
                      'Recommended for background work. Allow unrestricted battery use if available; otherwise Android may pause Amara.',
                  enabled: p?.battery ?? false,
                  action: AgentChannel.openBattery,
                  open: _openPermission,
                ),
                _PermissionCard(
                  number: '03',
                  title: 'Display over apps',
                  detail:
                      'Shows the floating status widget. You can use Amara without it if your phone does not support display over apps.',
                  enabled: p?.overlay ?? false,
                  action: AgentChannel.openOverlay,
                  open: _openPermission,
                ),
                _PermissionCard(
                  number: '04',
                  title: 'Notification access',
                  detail:
                      'Enables incoming-message alerts. Without it, notification-based message detection is unavailable; other phone tasks can still run.',
                  enabled: p?.notificationAccess ?? false,
                  action: AgentChannel.openNotificationAccess,
                  open: _openPermission,
                ),
                _PermissionCard(
                  number: '05',
                  title: 'Send notifications',
                  detail:
                      'Shows work updates and requests for your help. Without it, check progress and requests inside Amara.',
                  enabled: p?.notifications ?? false,
                  action: AgentChannel.requestNotifications,
                  open: _openPermission,
                ),
                if (_error != null) Text(_error!),
                TextButton(
                  onPressed: _refresh,
                  child: const Text('Check again'),
                ),
                const SizedBox(height: 24),
                FilledButton(
                  onPressed: ready && !_starting ? _launch : null,
                  style: FilledButton.styleFrom(
                    backgroundColor: const Color(0xFFF97316),
                    foregroundColor: Colors.white,
                    disabledBackgroundColor: Colors.white12,
                    padding: const EdgeInsets.symmetric(vertical: 18),
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.circular(14),
                    ),
                  ),
                  child: Text(
                    _starting
                        ? 'Starting Amara…'
                        : ready
                        ? 'Start Amara'
                        : 'Enable Accessibility to continue',
                    style: const TextStyle(
                      fontSize: 16,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _Brand extends StatelessWidget {
  const _Brand();
  @override
  Widget build(BuildContext context) => Row(
    children: [
      Container(
        width: 44,
        height: 44,
        decoration: BoxDecoration(
          color: const Color(0xFF50E3C2),
          borderRadius: BorderRadius.circular(13),
        ),
        child: const Icon(Icons.auto_awesome, color: Color(0xFF080A0A)),
      ),
      const SizedBox(width: 12),
      const Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            'SANAA',
            style: TextStyle(
              fontSize: 18,
              fontWeight: FontWeight.w900,
              letterSpacing: 2,
            ),
          ),
          Text(
            'AGENT',
            style: TextStyle(
              color: Colors.white54,
              fontSize: 11,
              letterSpacing: 3,
            ),
          ),
        ],
      ),
    ],
  );
}

class _PermissionCard extends StatelessWidget {
  const _PermissionCard({
    required this.number,
    required this.title,
    required this.detail,
    required this.enabled,
    required this.action,
    this.requiredForSetup = false,
    required this.open,
  });
  final String number, title, detail;
  final bool enabled, requiredForSetup;
  final Future<void> Function() action;
  final Future<void> Function(Future<void> Function()) open;
  @override
  Widget build(BuildContext context) => Container(
    margin: const EdgeInsets.only(bottom: 12),
    padding: const EdgeInsets.all(18),
    decoration: BoxDecoration(
      color: const Color(0xFF121616),
      borderRadius: BorderRadius.circular(18),
      border: Border.all(
        color: enabled
            ? const Color(0xFF50E3C2).withValues(alpha: .35)
            : Colors.white10,
      ),
    ),
    child: Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          number,
          style: TextStyle(
            color: enabled ? const Color(0xFF50E3C2) : Colors.white30,
            fontWeight: FontWeight.w800,
          ),
        ),
        const SizedBox(width: 16),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  Expanded(
                    child: Text(
                      title,
                      style: const TextStyle(
                        fontWeight: FontWeight.w700,
                        fontSize: 16,
                      ),
                    ),
                  ),
                  Text(
                    requiredForSetup ? 'REQUIRED' : 'OPTIONAL',
                    style: TextStyle(
                      color: requiredForSetup
                          ? const Color(0xFFF97316)
                          : Colors.white54,
                      fontSize: 10,
                      fontWeight: FontWeight.w800,
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 6),
              Text(
                detail,
                style: const TextStyle(
                  color: Colors.white54,
                  height: 1.35,
                  fontSize: 13,
                ),
              ),
            ],
          ),
        ),
        const SizedBox(width: 10),
        IconButton(
          onPressed: enabled ? null : () => open(action),
          icon: Icon(
            enabled ? Icons.check_circle : Icons.arrow_forward,
            color: enabled ? const Color(0xFF50E3C2) : Colors.white,
          ),
        ),
      ],
    ),
  );
}
