import 'package:flutter/material.dart';

/// Uses observed device blockers; missing status is never treated as offline.
class DeviceBlockerCards extends StatelessWidget {
  const DeviceBlockerCards({
    super.key,
    required this.health,
    required this.onRetry,
    this.statusStale = false,
  });
  final Map<String, dynamic> health;
  final VoidCallback onRetry;
  final bool statusStale;

  @override
  Widget build(BuildContext context) {
    final network = health['network'];
    final percent = (health['batteryPercent'] as num?)?.toInt();
    final batteryHeld = health['batteryPaused'] == true;
    final offline = network == 'OFFLINE';
    final limited = network == 'LIMITED';
    final charging = health['charging'] == true;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (offline || limited)
          _notice(
            key: const ValueKey('internet-blocker'),
            icon: Icons.wifi_off_rounded,
            title: offline
                ? 'I have no internet connection'
                : 'My internet connection is limited',
            detail: offline
                ? 'Online work is waiting. Connect this phone to Wi-Fi or turn on mobile data.'
                : 'This connection cannot reach the internet reliably. Check Wi-Fi or mobile data, and complete any network sign-in.',
            badge: 'Internet needed',
          ),
        if (batteryHeld)
          _notice(
            key: const ValueKey('battery-blocker'),
            icon: charging
                ? Icons.battery_charging_full_rounded
                : Icons.battery_alert_rounded,
            title: 'My battery is low',
            badge: percent != null && percent >= 0 && percent <= 100
                ? '$percent% battery'
                : 'Battery pause',
            detail: charging
                ? 'Charging now. Work is paused and resumes automatically above 15%.'
                : 'Work is paused. Plug this phone into a charger. I resume automatically above 15%.',
          ),
      ],
    );
  }

  Widget _notice({
    required Key key,
    required IconData icon,
    required String title,
    required String detail,
    required String badge,
  }) {
    const accent = Color(0xFFFFC06A);
    return Semantics(
      liveRegion: true,
      child: Container(
        key: key,
        margin: const EdgeInsets.only(bottom: 16),
        padding: const EdgeInsets.all(22),
        decoration: BoxDecoration(
          color: const Color(0xFF302113),
          borderRadius: BorderRadius.circular(26),
          border: Border.all(color: accent, width: 2),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                Icon(icon, color: accent, size: 42),
                const SizedBox(width: 14),
                Expanded(
                  child: Text(
                    badge,
                    style: const TextStyle(
                      color: accent,
                      fontSize: 16,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 18),
            Text(
              title,
              style: const TextStyle(
                color: Colors.white,
                fontSize: 28,
                height: 1.15,
                fontWeight: FontWeight.w800,
              ),
            ),
            const SizedBox(height: 12),
            Text(
              detail,
              style: const TextStyle(
                color: Color(0xFFFFE4BF),
                fontSize: 16,
                height: 1.45,
              ),
            ),
            if (statusStale) ...[
              const SizedBox(height: 10),
              const Text(
                'Last known status. Refresh to check again.',
                style: TextStyle(color: Color(0xFFFFE4BF), fontSize: 14),
              ),
            ],
            const SizedBox(height: 14),
            OutlinedButton.icon(
              onPressed: onRetry,
              style: OutlinedButton.styleFrom(
                foregroundColor: accent,
                side: const BorderSide(color: accent),
                minimumSize: const Size(0, 48),
              ),
              icon: const Icon(Icons.refresh_rounded),
              label: const Text('Check again'),
            ),
          ],
        ),
      ),
    );
  }
}
