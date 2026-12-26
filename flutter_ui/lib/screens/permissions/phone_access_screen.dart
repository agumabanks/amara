import 'dart:async';
import 'package:flutter/material.dart';
import '../../bridge/agent_channel.dart';
import '../contacts/contact_permissions_screen.dart';

class PhoneAccessScreen extends StatefulWidget {
  const PhoneAccessScreen({super.key});

  @override
  State<PhoneAccessScreen> createState() => _PhoneAccessScreenState();
}

class _PhoneAccessScreenState extends State<PhoneAccessScreen>
    with WidgetsBindingObserver {
  Map<String, bool> _health = const {};
  bool _loading = true;
  bool _checking = false;
  bool _resting = false;
  String? _error;
  Timer? _poll;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _refresh();
    _startPolling();
  }

  @override
  void dispose() {
    _poll?.cancel();
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      _refresh();
      _startPolling();
    } else {
      _poll?.cancel();
    }
  }

  void _startPolling() {
    _poll?.cancel();
    _poll = Timer.periodic(const Duration(seconds: 2), (_) => _refresh());
  }

  Future<void> _refresh() async {
    if (_checking) return;
    _checking = true;
    try {
      final health = await AgentChannel.capabilityHealth().timeout(
        const Duration(seconds: 10),
      );
      if (!health.containsKey('accessibility') ||
          !health.containsKey('accessibilityBound')) {
        throw StateError('Phone access status unavailable');
      }
      if (mounted) {
        setState(() {
          _health = health;
          _error = null;
          _loading = false;
        });
      }
    } catch (_) {
      if (mounted) {
        setState(() {
          _health = const {};
          _error = 'Could not check phone access. Tap Check again to retry.';
          _loading = false;
        });
      }
    } finally {
      _checking = false;
    }
  }

  Widget _recoveryCard() {
    final enabled = _health['accessibility'] == true;
    final connected = enabled && _health['accessibilityBound'] == true;
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(18),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              _error != null
                  ? 'Phone access check unavailable'
                  : connected
                  ? 'Phone control connected'
                  : enabled
                  ? 'Phone control disconnected'
                  : 'Set up phone control',
              style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 18),
            ),
            const SizedBox(height: 10),
            Text(
              _error ??
                  (connected
                      ? 'Amara can operate phone screens. Scheduled work can continue when the phone is idle and other task requirements are met.'
                      : enabled
                      ? 'Android still shows permission enabled, but Amara is not connected. Screen tasks cannot run until the connection is restored.'
                      : 'Amara needs Accessibility access to operate phone screens. Android requires you to enable it in Settings.'),
            ),
            if (!connected && _error == null) ...[
              const SizedBox(height: 12),
              Text(
                enabled
                    ? '1. Open Accessibility settings.\n2. Select Sanaa Agent (it may be under Downloaded apps or Installed services).\n3. Turn its service off, then on, and confirm Android’s prompt.\n4. Return here. Amara checks the live connection automatically.'
                    : '1. Open Accessibility settings.\n2. Select Sanaa Agent (it may be under Downloaded apps or Installed services).\n3. Turn its service on and confirm Android’s prompt.\n4. Return here to verify the connection.',
              ),
              const SizedBox(height: 10),
              const Text(
                'Still disconnected? Restart the phone and repeat these steps. If this keeps happening, allow background activity for Amara in your phone’s battery settings.',
              ),
              const SizedBox(height: 12),
              FilledButton(
                onPressed: _openRecovery,
                child: const Text('Open Accessibility settings'),
              ),
            ],
            TextButton(onPressed: _refresh, child: const Text('Check again')),
          ],
        ),
      ),
    );
  }

  Future<void> _restScreen() async {
    if (_resting) return;
    setState(() => _resting = true);
    String outcome;
    try {
      outcome = await AgentChannel.restScreen().timeout(
        const Duration(seconds: 5),
      );
    } catch (_) {
      outcome = 'unconfirmed';
    }
    if (!mounted) return;
    setState(() => _resting = false);
    if (outcome != 'asleep') {
      final message = switch (outcome) {
        'busy' => 'Amara is using the screen. Try again after this task.',
        'unavailable' => 'Check phone control and turn Amara on.',
        _ => 'Android could not confirm the screen went to sleep.',
      };
      ScaffoldMessenger.of(
        context,
      ).showSnackBar(SnackBar(content: Text(message)));
    }
  }

  Future<void> _openRecovery() async {
    try {
      await AgentChannel.openAccessibility();
    } catch (_) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text(
            'Open your phone Settings, then Accessibility, then Sanaa Agent.',
          ),
        ),
      );
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(
      title: const Text('Phone access'),
      actions: [
        IconButton(onPressed: _refresh, icon: const Icon(Icons.refresh)),
      ],
    ),
    body: _loading
        ? const Center(child: CircularProgressIndicator())
        : ListView(
            padding: const EdgeInsets.fromLTRB(20, 12, 20, 40),
            children: [
              if (_health.containsKey('screenAwake'))
                Card(
                  child: ListTile(
                    leading: const Icon(Icons.bedtime_outlined),
                    title: const Text('Lock & sleep'),
                    subtitle: Text(
                      _health['screenAwake'] == true
                          ? 'Screen awake · Scheduled work can wake it again.'
                          : 'Screen asleep',
                    ),
                    onTap: _health['screenRestAvailable'] == true && !_resting
                        ? _restScreen
                        : null,
                  ),
                ),
              _recoveryCard(),
              const SizedBox(height: 12),
              _item(
                'Accessibility permission',
                'accessibility',
                'Allows Amara to read and operate phone screens.',
                _openRecovery,
              ),
              _item(
                'Phone control connection',
                'accessibilityBound',
                'Android has connected Amara’s live phone-control service.',
                _openRecovery,
              ),
              _item(
                'Unrestricted battery use',
                'battery',
                'Keeps scheduled and monitoring work alive on ColorOS.',
                AgentChannel.openBattery,
              ),
              _item(
                'Notification access',
                'notificationAccess',
                'Lets Amara notice incoming customer messages.',
                AgentChannel.openNotificationAccess,
              ),
              _item(
                'Notification permission',
                'notifications',
                'Lets Amara report completed work and blockers.',
                AgentChannel.requestNotifications,
              ),
              _item(
                'Display over other apps',
                'overlay',
                'Supports visible recovery and owner prompts while another app is open.',
                AgentChannel.openOverlay,
              ),
              _item(
                'Groq intelligence',
                'groqConfigured',
                'Required for analysis and natural replies; the key is stored securely.',
                null,
              ),
              _item(
                'Soko Seller Terminal',
                'sokoTerminalInstalled',
                'Installed app Amara uses for shop operations.',
                null,
              ),
              _item(
                'Soko Buyer app',
                'sokoBuyerInstalled',
                'Installed app Amara uses to inspect the buyer experience.',
                null,
              ),
              _item(
                'Terminal PIN remembered',
                'sokoPinStored',
                'Stored encrypted for future staff unlocks and never shown here.',
                _storeSokoPin,
                allowWhenReady: true,
              ),
              _item(
                'Contacts access',
                'contactsAccess',
                'Allows unified discovery from the phone address book and WhatsApp. Discovery never grants send permission.',
                AgentChannel.requestContactsPermission,
              ),
              _item(
                'Accessibility screenshots',
                'screenshotSupported',
                'Enables private visual evidence on Android 11 or newer; older Android versions require an owner-approved capture fallback.',
                null,
              ),
              const SizedBox(height: 18),
              Material(
                color: const Color(0xFF121616),
                borderRadius: BorderRadius.circular(18),
                child: InkWell(
                  borderRadius: BorderRadius.circular(18),
                  onTap: () => Navigator.of(context).push(
                    MaterialPageRoute(
                      builder: (_) => const ContactPermissionsScreen(),
                    ),
                  ),
                  child: const Padding(
                    padding: EdgeInsets.all(18),
                    child: Row(
                      children: [
                        Icon(Icons.people_outline, color: Color(0xFF50E3C2)),
                        SizedBox(width: 14),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                'Contact permissions',
                                style: TextStyle(fontWeight: FontWeight.w800),
                              ),
                              SizedBox(height: 3),
                              Text(
                                'Choose which contacts and groups Amara can message',
                                style: TextStyle(
                                  color: Colors.white54,
                                  fontSize: 13,
                                ),
                              ),
                            ],
                          ),
                        ),
                        Icon(Icons.chevron_right, color: Colors.white38),
                      ],
                    ),
                  ),
                ),
              ),
            ],
          ),
  );

  Widget _item(
    String title,
    String key,
    String detail,
    Future<void> Function()? repair, {
    bool allowWhenReady = false,
  }) {
    final ready = _health[key] == true;
    return Card(
      margin: const EdgeInsets.only(bottom: 10),
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Icon(
              ready ? Icons.check_circle : Icons.error_outline,
              color: ready ? const Color(0xFF50E3C2) : const Color(0xFFF97316),
            ),
            const SizedBox(width: 13),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    title,
                    style: const TextStyle(fontWeight: FontWeight.w800),
                  ),
                  const SizedBox(height: 4),
                  Text(
                    ready ? 'Ready · $detail' : 'Needs attention · $detail',
                    style: const TextStyle(color: Colors.white54, height: 1.35),
                  ),
                ],
              ),
            ),
            if (repair != null && (!ready || allowWhenReady))
              TextButton(
                onPressed: repair,
                child: Text(ready ? 'Update' : 'Fix'),
              ),
          ],
        ),
      ),
    );
  }

  Future<void> _storeSokoPin() async {
    final controller = TextEditingController();
    try {
      final submitted = await showDialog<String>(
        context: context,
        barrierDismissible: false,
        builder: (dialogContext) => AlertDialog(
          title: const Text('Remember Terminal PIN'),
          content: TextField(
            controller: controller,
            autofocus: true,
            obscureText: true,
            enableSuggestions: false,
            autocorrect: false,
            keyboardType: TextInputType.number,
            maxLength: 12,
            decoration: const InputDecoration(
              labelText: 'Soko staff PIN',
              helperText:
                  'Encrypted on this phone; never sent to Amara’s brain.',
            ),
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(dialogContext),
              child: const Text('Cancel'),
            ),
            FilledButton(
              onPressed: () {
                final value = controller.text;
                if (RegExp(r'^\d{4,12}$').hasMatch(value)) {
                  Navigator.pop(dialogContext, value);
                }
              },
              child: const Text('Save securely'),
            ),
          ],
        ),
      );
      if (submitted == null) return;
      final saved = await AgentChannel.storeSokoPin(submitted);
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            saved
                ? 'Terminal PIN encrypted and remembered.'
                : 'Terminal PIN was not saved. Please retry.',
          ),
        ),
      );
      await _refresh();
    } catch (_) {
      if (mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          const SnackBar(
            content: Text('Terminal PIN was not saved. Please retry.'),
          ),
        );
      }
    } finally {
      controller.clear();
      controller.dispose();
    }
  }
}
