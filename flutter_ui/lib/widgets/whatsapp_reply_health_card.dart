import 'package:flutter/material.dart';
import '../bridge/agent_channel.dart';

/// Mounted only when the WhatsApp panel is expanded. Refreshes independently
/// from the slower statistics for other modules.
class WhatsAppReplyHealthSection extends StatefulWidget {
  const WhatsAppReplyHealthSection({super.key});

  @override
  State<WhatsAppReplyHealthSection> createState() =>
      _WhatsAppReplyHealthSectionState();
}

class _WhatsAppReplyHealthSectionState
    extends State<WhatsAppReplyHealthSection> {
  Map? _snapshot;
  bool _loading = false;

  @override
  void initState() {
    super.initState();
    _refresh();
  }

  Future<void> _refresh() async {
    if (_loading) return;
    setState(() => _loading = true);
    try {
      final snapshot = await AgentChannel.whatsAppReplyHealth().timeout(
        const Duration(seconds: 10),
      );
      if (mounted) setState(() => _snapshot = snapshot);
    } catch (_) {
      if (mounted) setState(() => _snapshot = const {'available': false});
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  @override
  Widget build(BuildContext context) => Column(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      WhatsAppReplyHealthCard(snapshot: _snapshot, loading: _loading),
      TextButton.icon(
        onPressed: _loading ? null : _refresh,
        icon: const Icon(Icons.refresh),
        label: const Text('Refresh reply health'),
      ),
    ],
  );
}

class WhatsAppReplyHealthCard extends StatelessWidget {
  const WhatsAppReplyHealthCard({
    super.key,
    this.snapshot,
    this.loading = false,
  });

  final Map? snapshot;
  final bool loading;

  int _count(String key) => (snapshot?[key] as num?)?.toInt() ?? 0;

  String _duration(int millis) {
    if (millis < 60000) return '${(millis / 1000).toStringAsFixed(1)} sec';
    return '${(millis / 60000).toStringAsFixed(1)} min';
  }

  @override
  Widget build(BuildContext context) {
    final available = snapshot?['available'] == true;
    final sampledAt = _count('sampledAt');
    final time = sampledAt > 0
        ? TimeOfDay.fromDateTime(
            DateTime.fromMillisecondsSinceEpoch(sampledAt),
          ).format(context)
        : null;
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 12),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text(
            'Reply health · last 24 hours',
            style: TextStyle(fontSize: 16, fontWeight: FontWeight.w600),
          ),
          const SizedBox(height: 8),
          if (!available)
            Text(
              loading ? 'Loading reply history…' : 'Reply history unavailable.',
            ),
          if (available) ...[
            Text('${_count('observed')} direct messages observed'),
            const SizedBox(height: 8),
            Wrap(
              spacing: 16,
              runSpacing: 8,
              children: [
                Text('Replies verified: ${_count('verifiedReplies')}'),
                Text('Already answered: ${_count('alreadyAnswered')}'),
                Text('Waiting: ${_count('waiting')}'),
                Text('Need review: ${_count('needsReview')}'),
                Text('Held by settings: ${_count('policyHeld')}'),
                Text('No reply needed: ${_count('noReplyNeeded')}'),
                Text('Archived: ${_count('ownerArchived')}'),
              ],
            ),
            if (_count('overdueWaiting') > 0) ...[
              const SizedBox(height: 8),
              Text(
                '${_count('overdueWaiting')} waiting over a minute · '
                'oldest ${_duration(_count('oldestWaitingMs'))}',
                style: const TextStyle(color: Colors.amber),
              ),
            ],
            if (_count('unreadableNotices') > 0) ...[
              const SizedBox(height: 8),
              Text(
                '${_count('unreadableNotices')} unreadable notifications need review',
              ),
            ],
            const SizedBox(height: 8),
            Text(
              _count('latencySamples') > 0 &&
                      snapshot?['medianReplyMs'] is num &&
                      _count('medianReplyMs') >= 0
                  ? 'Median verified reply: ${_duration(_count('medianReplyMs'))} '
                        'from ${_count('latencySamples')} replies'
                  : 'No verified reply-time samples in this window.',
            ),
            const SizedBox(height: 6),
            Text(
              'Direct messages on this phone; groups, calls and manager requests excluded. '
              'Times run from receipt on this phone to verified reply.'
              '${time == null ? '' : ' Updated $time.'}',
              style: const TextStyle(color: Colors.white70, fontSize: 12),
            ),
          ],
        ],
      ),
    );
  }
}
